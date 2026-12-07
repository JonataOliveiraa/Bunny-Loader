import argparse
import hashlib
import io
import json
import os
import re
import shlex
import subprocess
import sys
import tarfile
import threading
import time
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
TESTS = ROOT / "tests"
OUT = TESTS / "out" / "mp"
MUMU = Path(r"C:\Program Files\Netease\MuMuPlayer\nx_main\MuMuManager.exe")
PKG = os.environ.get("BL_PKG", "com.bunnyloader.potatolabs")
DATA = f"/sdcard/Android/data/{PKG}"
SAMPLE = ROOT / "samples" / "ExampleMod"
SKIP_DIRS = {"src", "obj", "bin"}
SKIP_FILES = {"BunnyLoader.Compiler.dll"}
HOST_PLAYER, CLIENT_PLAYER, WORLD = "BagTest", "MPCliente", "QA_B1_Sonda"
PORT = 7777
CRASH = re.compile(r"Fatal signal|FATAL EXCEPTION|Forwarding signal|>>> " + re.escape(PKG))


def log(text):
    print(time.strftime("%H:%M:%S"), text, flush=True)


def run(args, timeout=120, check=False, text=True, data=None):
    p = subprocess.run(args, capture_output=True, text=text, timeout=timeout, input=data,
                       encoding="utf-8" if text else None, errors="replace" if text else None)
    if check and p.returncode != 0:
        raise RuntimeError(f"{' '.join(map(str, args))} failed: {p.stderr or p.stdout}")
    return p


def adb(dev, *args, timeout=120, check=False, text=True):
    for attempt in range(3):
        try:
            return run(["adb", "-s", dev, *args], timeout=timeout if attempt == 0 else min(timeout, 60), check=check, text=text)
        except subprocess.TimeoutExpired:
            log(f"{dev}: adb {' '.join(map(str, args))[:80]} timed out (attempt {attempt + 1}); reconnecting")
            run(["adb", "disconnect", dev], timeout=20)
            run(["adb", "connect", dev], timeout=20)
    raise RuntimeError(f"{dev}: adb kept timing out")


def sh(dev, command, timeout=120, check=False):
    return adb(dev, "shell", command, timeout=timeout, check=check).stdout


def su(dev, command, timeout=120):
    return sh(dev, f"su -c {shlex.quote(command)}", timeout=timeout)


class Lock:
    def __init__(self):
        OUT.mkdir(parents=True, exist_ok=True)
        self.path = OUT / ".lock"

    def __enter__(self):
        if self.path.exists():
            pid = self.path.read_text().strip()
            alive = run(["powershell", "-NoProfile", "-Command", f"Get-Process -Id {pid} -ErrorAction SilentlyContinue"]).stdout.strip()
            if pid and alive:
                raise SystemExit(f"another mp.py run holds {self.path} (pid {pid}); stop it with 'mp.py kill'")
        self.path.write_text(str(os.getpid()))
        return self

    def __exit__(self, *exc):
        try:
            self.path.unlink()
        except FileNotFoundError:
            pass


def mumu_info():
    p = run([str(MUMU), "info", "-v", "all"], timeout=60)
    data = json.loads(p.stdout)
    if "index" in data:
        data = {str(data["index"]): data}
    return data


def env(indices=(0, 1)):
    info = mumu_info()
    devices = []
    for index in indices:
        item = info.get(str(index), {})
        if not item.get("is_android_started"):
            log(f"starting MuMu {index}")
            run([str(MUMU), "control", "-v", str(index), "launch"], timeout=60)
            for _ in range(90):
                time.sleep(2)
                item = mumu_info().get(str(index), {})
                if item.get("is_android_started") and item.get("adb_port"):
                    break
        port = item.get("adb_port")
        if not port:
            raise SystemExit(f"MuMu {index} has no adb port")
        dev = f"127.0.0.1:{port}"
        run(["adb", "connect", dev], timeout=30)
        for _ in range(60):
            if sh(dev, "getprop sys.boot_completed", timeout=20).strip() == "1":
                break
            time.sleep(2)
        version = re.search(r"versionCode=(\d+)", sh(dev, f"dumpsys package {PKG}"))
        game = "versionName" in sh(dev, "dumpsys package com.and.games505.TerrariaPaid")
        if not version or not game:
            raise SystemExit(f"{dev}: {PKG} or Terraria missing")
        devices.append((dev, int(version.group(1))))
    return devices


def stage(pack, extra=None):
    pack = Path(pack)
    files = []
    for path in sorted(pack.rglob("*")):
        rel = path.relative_to(pack)
        if path.is_dir() or rel.parts[0] in SKIP_DIRS or path.name in SKIP_FILES or path.suffix in (".csproj", ".pdb"):
            continue
        files.append((rel.as_posix(), path.read_bytes()))
    for name, content in (extra or {}).items():
        files = [f for f in files if f[0] != name] + [(name, content.encode())]
    digest = hashlib.sha256()
    buffer = io.BytesIO()
    with tarfile.open(fileobj=buffer, mode="w", format=tarfile.USTAR_FORMAT) as tar:
        for name, content in files:
            digest.update(name.encode() + b"\0" + hashlib.sha256(content).digest())
            info = tarfile.TarInfo(name)
            info.size = len(content)
            info.mode = 0o777
            tar.addfile(info, io.BytesIO(content))
    manifest = json.loads(dict(files)["manifest.json"])
    return manifest["uid"], digest.hexdigest(), buffer.getvalue()


UID = re.compile(r"^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$")


def deploy_pack(dev, pack, extra=None, scratch=None):
    uid, digest, blob = stage(pack, extra)
    if not UID.match(uid):
        raise SystemExit(f"{pack}: bad uid '{uid}'")
    target = f"{DATA}/bunny_packs/{uid}"
    remote = sh(dev, f"cat /data/local/tmp/mpdeploy/{uid} 2>/dev/null; ls {target}/manifest.json 2>/dev/null").split()
    if len(remote) == 2 and remote[0] == digest:
        return uid, False
    local = Path(scratch) / f"{uid}.tar"
    local.write_bytes(blob)
    adb(dev, "push", str(local), f"/data/local/tmp/mp-{uid}.tar", check=True, timeout=600)
    su(dev, f"rm -rf {target}; mkdir -p {target} && tar -xf /data/local/tmp/mp-{uid}.tar -C {target} && chmod -R 777 {target}; "
            f"rm -f /data/local/tmp/mp-{uid}.tar; mkdir -p /data/local/tmp/mpdeploy; echo {digest} > /data/local/tmp/mpdeploy/{uid}", timeout=300)
    check = sh(dev, f"ls {target}/manifest.json 2>/dev/null").strip()
    if not check:
        raise SystemExit(f"{dev}: {pack} did not land in {target}")
    local.unlink()
    return uid, True


LOCAL_DLL = ROOT / "app" / "src" / "main" / "csharp" / "BunnyLoader" / "bin" / "Release" / "net10.0" / "BunnyLoader.dll"


def push_dll(dev):
    local = hashlib.sha256(LOCAL_DLL.read_bytes()).hexdigest()
    remote = sh(dev, f"run-as {PKG} sha256sum files/dotnet/BunnyLoader.dll").split()
    if remote and remote[0] == local:
        return False
    adb(dev, "shell", "am", "force-stop", PKG)
    adb(dev, "push", str(LOCAL_DLL), "/data/local/tmp/BunnyLoader.dll", check=True, timeout=600)
    sh(dev, f"chmod 644 /data/local/tmp/BunnyLoader.dll; run-as {PKG} cp /data/local/tmp/BunnyLoader.dll files/dotnet/BunnyLoader.dll; rm -f /data/local/tmp/BunnyLoader.dll")
    after = sh(dev, f"run-as {PKG} sha256sum files/dotnet/BunnyLoader.dll").split()
    if not after or after[0] != local:
        raise SystemExit(f"{dev}: BunnyLoader.dll did not land")
    return True


def prefs_xml(entries):
    lines = ["<?xml version='1.0' encoding='utf-8' standalone='yes' ?>", "<map>"]
    lines += entries
    lines.append("</map>")
    return "\n".join(lines) + "\n"


def set_pref(xml, name, value):
    if f'name="{name}"' in xml:
        return re.sub(rf'<boolean name="{name}" value="[a-z]*" />', f'<boolean name="{name}" value="{value}" />', xml)
    return xml.replace("</map>", f'    <boolean name="{name}" value="{value}" />\n</map>')


def write_pref(dev, name, content, scratch):
    local = Path(scratch) / f"{dev.replace(':', '_')}-{name}"
    clean = chr(10).join(line for line in content.replace(chr(13), "").split(chr(10)) if line.strip()) + chr(10)
    local.write_text(clean, encoding="utf-8", newline=chr(10))
    adb(dev, "push", str(local), f"/data/local/tmp/mp-{name}", check=True)
    sh(dev, f"chmod 644 /data/local/tmp/mp-{name}; run-as {PKG} cp /data/local/tmp/mp-{name} shared_prefs/{name}; rm -f /data/local/tmp/mp-{name}")


def restore_saves(dev, role):
    if role == "host":
        su(dev, f"rm -f {DATA}/Players/{HOST_PLAYER}.plr* {DATA}/Worlds/{WORLD}.wld*; "
                f"cp /data/local/tmp/plrbak/* {DATA}/Players/ && cp /data/local/tmp/{os.environ.get('MP_WORLD', 'wldflat')}/* {DATA}/Worlds/ && "
                f"chmod 666 {DATA}/Players/{HOST_PLAYER}.plr* {DATA}/Worlds/{WORLD}.wld*")
    else:
        su(dev, f"rm -f {DATA}/Players/{CLIENT_PLAYER}.plr*; cp /data/local/tmp/mpclient/* {DATA}/Players/ && chmod 666 {DATA}/Players/{CLIENT_PLAYER}.plr*")


def prepare(dev, role, packs, scratch, role_line, keep_saves=False, extras=None, disabled=()):
    adb(dev, "shell", "am", "force-stop", PKG)
    sh(dev, f"run-as {PKG} rm -f shared_prefs/bunny_powers.xml")
    su(dev, f"rm -rf {DATA}/ModConfigs/*")
    if not keep_saves:
        restore_saves(dev, role)
    uids, pushed, off = [], [], set()
    for pack in list(packs) + list(disabled):
        uid, sent = deploy_pack(dev, pack, (extras or {}).get(str(pack)), scratch=scratch)
        uids.append(uid)
        if pack in disabled:
            off.add(uid)
        if sent:
            pushed.append(tag(pack))
    uid, sent = deploy_pack(dev, TESTS / "harness" / "auto", {"role.txt": role_line + "\n"}, scratch)
    uids.append(uid)
    if sent:
        pushed.append("csauto")
    write_pref(dev, "mods.xml", prefs_xml([f'    <boolean name="{u}" value="{"false" if u in off else "true"}" />' for u in uids]), scratch)
    order = ",".join(f"&quot;{u}&quot;" for u in uids)
    write_pref(dev, "mod_order.xml", prefs_xml([f'    <string name="uids">[{order}]</string>']), scratch)
    size = sh(dev, f"run-as {PKG} stat -c %s shared_prefs/settings.xml").strip()
    if not size.isdigit() or int(size) > 65536:
        raise SystemExit(f"{dev}: shared_prefs/settings.xml has size '{size}'; fix it before running")
    settings = sh(dev, f"run-as {PKG} cat shared_prefs/settings.xml") or prefs_xml([])
    for name, value in (("enableOnInstall", "false"), ("quickStart", "false")):
        settings = set_pref(settings, name, value)
    write_pref(dev, "settings.xml", settings, scratch)
    adb(dev, "logcat", "-G", "16M")
    adb(dev, "logcat", "-c")
    return pushed


class Capture:
    def __init__(self, dev, path):
        self.dev, self.path = dev, path
        self.lines = []
        self.lock = threading.Lock()
        self.file = open(path, "w", encoding="utf-8", errors="replace")
        self.proc = subprocess.Popen(["adb", "-s", dev, "logcat", "-v", "time"], stdout=subprocess.PIPE,
                                     stderr=subprocess.DEVNULL, text=True, encoding="utf-8", errors="replace")
        self.thread = threading.Thread(target=self.pump, daemon=True)
        self.thread.start()

    def pump(self):
        for line in self.proc.stdout:
            if "TimeStats" in line or "RenderEngine" in line:
                continue
            self.file.write(line)
            if "BunnyLoader" in line or CRASH.search(line) or "DEBUG" in line[:24] or "libc" in line[:30]:
                with self.lock:
                    self.lines.append(line.rstrip("\n"))

    def grep(self, pattern, start=0):
        rx = re.compile(pattern)
        with self.lock:
            return [l for l in self.lines[start:] if rx.search(l)]

    def count(self):
        with self.lock:
            return len(self.lines)

    def stop(self):
        try:
            self.proc.kill()
        except Exception:
            pass
        self.thread.join(timeout=3)
        self.file.close()


def launch(dev, attempts=6):
    adb(dev, "shell", "monkey", "-p", PKG, "-c", "android.intent.category.LAUNCHER", "1")
    time.sleep(4)
    for _ in range(attempts):
        adb(dev, "shell", "input", "tap", "800", "805")
        for _ in range(8):
            time.sleep(1)
            if sh(dev, f"pidof {PKG}:game || pidof {PKG}:compile").strip():
                return True
    return False


def screenshot(dev, path):
    data = adb(dev, "exec-out", "screencap", "-p", text=False, timeout=60).stdout
    if data:
        Path(path).write_bytes(data)
        return str(path)
    return ""


def tombstones(dev, since, folder):
    found = []
    names = su(dev, "ls -t /data/tombstones 2>/dev/null").split()
    for name in names[:3]:
        stamp = su(dev, f"stat -c %Y /data/tombstones/{name}").strip()
        if stamp.isdigit() and int(stamp) >= since:
            text = su(dev, f"cat /data/tombstones/{name}")
            path = Path(folder) / f"{dev.split(':')[-1]}-{name}.txt"
            path.write_text(text, encoding="utf-8", errors="replace")
            found.append(str(path))
    return found


def parse_actions(spec):
    actions = []
    for item in spec or []:
        pattern, _, action = item.rpartition("=>")
        actions.append({"pattern": re.compile(pattern), "action": action.strip(), "done": False})
    return actions


class Run:
    def __init__(self, name, packs, host_extra=(), client_extra=(), sample=False, env_pack="env", wait=300,
                 ends=None, late=None, actions=None, relay=None, keep_saves=False, password="", keep=False,
                 host_setprops=None, kit=True, expect_refusal=None, select=None, client_role=None, host_role=None,
                 kitfiles=None, envfiles=None, expect_host=None, expect_client=None, reject_host=None, reject_client=None,
                 result_sides=("host", "client"), client_disabled=()):
        self.name, self.packs = name, list(packs)
        self.host_extra, self.client_extra = list(host_extra), list(client_extra)
        self.sample, self.env_pack, self.wait = sample, env_pack, wait
        self.ends, self.late = ends, late
        self.actions = parse_actions(actions)
        self.relay, self.keep_saves, self.password, self.keep = relay, keep_saves, password, keep
        self.host_setprops = host_setprops or {}
        self.kit = kit
        self.expect_refusal = expect_refusal
        self.select, self.client_role, self.host_role = select, client_role, host_role
        self.kitfiles, self.envfiles = kitfiles or [], envfiles or []
        self.expect = {"host": expect_host or [], "client": expect_client or []}
        self.reject = {"host": reject_host or [], "client": reject_client or []}
        self.result_sides = tuple(result_sides)
        self.client_disabled = list(client_disabled)


def resolve(pack):
    if pack == "sample":
        return SAMPLE
    p = Path(pack)
    if p.is_absolute():
        return p
    for base in (TESTS / "mp", TESTS):
        if (base / pack / "manifest.json").exists():
            return base / pack
    for manifest in TESTS.glob("*/*/manifest.json"):
        if json.loads(manifest.read_text(encoding="utf-8"))["id"].lower() == pack.lower():
            return manifest.parent
    raise SystemExit(f"pack not found: {pack}")


def tag(pack):
    return json.loads((resolve(str(pack)) / "manifest.json").read_text(encoding="utf-8"))["id"].lower()


def end_patterns(r):
    names = [tag(p) for p in r.packs]
    if r.kit:
        ends = {"host": [r"csmp END "], "client": [r"csmp END "]}
    else:
        ends = {"host": [rf"\[mod\].* {re.escape(n)} END( |$)" for n in names],
                "client": [rf"\[mod\].* {re.escape(n)} END( |$)" for n in names]}
    for side, patterns in (r.ends or {}).items():
        if patterns:
            ends[side] = patterns
    if r.expect_refusal:
        ends["client"] = [r.expect_refusal]
    if not ends["host"]:
        ends["host"] = [r"csauto state world"]
    if not ends["client"]:
        ends["client"] = [r"csauto state world"]
    return ends


def start_relay(spec, folder):
    args = [sys.executable, "-I", str(Path(__file__).with_name("relay.py")), "--listen", str(PORT), "--target", str(PORT + 1),
            "--control", str(PORT + 2), "--log", str(Path(folder) / "relay.log")]
    for part in spec.split(","):
        key, _, value = part.partition(":")
        args += [f"--{key}", value]
    return subprocess.Popen(args, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)


def relay_command(command):
    import socket
    try:
        with socket.create_connection(("127.0.0.1", PORT + 2), timeout=5) as s:
            s.sendall((command + "\n").encode())
            return s.recv(256).decode().strip()
    except OSError as e:
        return f"relay control failed: {e}"


def execute(r, host, client, folder):
    folder.mkdir(parents=True, exist_ok=True)
    for a in r.actions:
        a["done"] = False
    scratch = folder / "stage"
    scratch.mkdir(exist_ok=True)
    started = time.time()
    packs = [resolve(r.env_pack)] if r.env_pack else []
    packs += [resolve(p) for p in r.packs]
    if r.sample:
        packs.append(SAMPLE)
    host_packs = packs + [resolve(p) for p in r.host_extra]
    client_packs = packs + [resolve(p) for p in r.client_extra]
    host_role = r.host_role or (f"host {HOST_PLAYER} {WORLD}" + (f" {r.password}" if r.password else ""))
    client_role = r.client_role or (f"client {CLIENT_PLAYER} 10.0.2.2 {PORT}" + (f" {r.password}" if r.password else ""))
    extras = {}

    def add(pack, name, content):
        extras.setdefault(str(resolve(pack)), {})[name] = content.replace(";", chr(10)) + chr(10)

    for p in r.packs:
        if r.select:
            add(p, "select.txt", r.select)
        for kv in r.kitfiles:
            name, _, content = kv.partition(":")
            add(p, name, content)
    for kv in r.envfiles:
        name, _, content = kv.partition(":")
        if r.env_pack:
            add(r.env_pack, name, content)
    for key, value in r.host_setprops.items():
        sh(host, f"setprop {key} {value}")
    pushed = {
        "host": prepare(host, "host", host_packs, scratch, host_role, r.keep_saves, extras),
        "client": prepare(client, "client", client_packs, scratch, client_role, r.keep_saves, extras, [resolve(p) for p in r.client_disabled]),
    }
    log(f"{r.name}: deployed (sent host={pushed['host'] or '-'} client={pushed['client'] or '-'})")
    relay = None
    if r.relay:
        adb(host, "forward", "--remove-all")
        adb(host, "forward", f"tcp:{PORT + 1}", f"tcp:{PORT}")
        relay = start_relay(r.relay, folder)
        time.sleep(1)
    else:
        adb(host, "forward", "--remove-all")
        adb(host, "forward", f"tcp:{PORT}", f"tcp:{PORT}")
    caps = {"host": Capture(host, folder / "host.log"), "client": Capture(client, folder / "client.log")}
    devs = {"host": host, "client": client}
    result = {"name": r.name, "status": "pass", "notes": [], "shots": [], "tombstones": []}
    try:
        if not launch(host):
            result["status"] = "launch-fail"
            result["notes"].append("host game did not start")
            return result
        client_launched = False
        if not r.late:
            client_launched = launch(client)
            if not client_launched:
                result["status"] = "launch-fail"
                result["notes"].append("client game did not start")
                return result
        ends = end_patterns(r)
        done = {"host": False, "client": False}
        shot_names = set()
        deadline = time.time() + r.wait + 240
        in_world = None
        while time.time() < deadline:
            time.sleep(1)
            if r.late and not client_launched and caps["host"].grep(r.late):
                log(f"{r.name}: late client launch")
                client_launched = launch(client)
            for side in ("host", "client"):
                cap = caps[side]
                for line in cap.grep(r"SHOT [A-Za-z0-9_\-]+"):
                    name = re.search(r"SHOT ([A-Za-z0-9_\-]+)", line).group(1)
                    key = f"{side}-{name}"
                    if key not in shot_names:
                        shot_names.add(key)
                        result["shots"].append(screenshot(devs[side], folder / f"{key}.png"))
                if not done[side] and all(cap.grep(p) for p in ends[side]):
                    done[side] = True
                if cap.grep(CRASH.pattern):
                    result["status"] = "crash"
                    result["notes"].append(f"{side} crashed: {cap.grep(CRASH.pattern)[0][:200]}")
            for a in r.actions:
                if a["done"]:
                    continue
                if caps["host"].grep(a["pattern"].pattern) or caps["client"].grep(a["pattern"].pattern):
                    a["done"] = True
                    perform(a["action"], devs, result)
            if result["status"] == "crash":
                break
            if in_world is None and caps["host"].grep(r"csauto state world") and (r.expect_refusal or caps["client"].grep(r"csauto state world")):
                in_world = time.time()
                deadline = min(deadline, in_world + r.wait)
            if r.expect_refusal and caps["client"].grep(r.expect_refusal):
                done["client"] = True
            if done["host"] and done["client"]:
                break
        else:
            result["status"] = "timeout"
            missing = [s for s in done if not done[s]]
            result["notes"].append(f"no end marker on {', '.join(missing)}")
        time.sleep(2)
        collect(r, caps, result)
        if result["status"] != "pass" or result.get("fail"):
            for side in ("host", "client"):
                result["shots"].append(screenshot(devs[side], folder / f"{side}-end.png"))
        if result["status"] == "crash":
            for side in ("host", "client"):
                result["tombstones"] += tombstones(devs[side], int(started) - 5, folder)
        return result
    finally:
        for c in caps.values():
            c.stop()
        if relay:
            relay.kill()
        for key in r.host_setprops:
            sh(host, f"setprop {key} 0")
        if not r.keep:
            adb(client, "shell", "am", "force-stop", PKG)
            adb(host, "shell", "am", "force-stop", PKG)
        result["seconds"] = round(time.time() - started)
        (folder / "result.json").write_text(json.dumps(result, indent=1), encoding="utf-8")


def perform(action, devs, result):
    log(f"action: {action}")
    result["notes"].append(f"action {action}")
    verb, _, arg = action.partition(":")
    if verb in ("kill-client", "kill-host"):
        adb(devs[verb.split("-")[1]], "shell", "am", "force-stop", PKG)
    elif verb in ("bg-client", "bg-host"):
        dev = devs[verb.split("-")[1]]
        adb(dev, "shell", "input", "keyevent", "KEYCODE_HOME")
        time.sleep(float(arg or 10))
        adb(dev, "shell", "monkey", "-p", PKG, "-c", "android.intent.category.LAUNCHER", "1")
    elif verb in ("launch-client", "launch-host"):
        launch(devs[verb.split("-")[1]])
    elif verb == "relay":
        result["notes"].append(relay_command(arg.replace("+", " ")))
    elif verb == "sleep":
        time.sleep(float(arg))


def collect(r, caps, result):
    checks, failures = [], []
    for side in r.result_sides:
        cap = caps[side]
        if r.kit:
            if side == "host":
                for line in cap.grep(r"csmp (CHECK|RESULT) "):
                    m = re.search(r"csmp (CHECK|RESULT) (ok|FAIL|SKIP) (\S+)(.*)", line)
                    if not m:
                        continue
                    kind, status, name, rest = m.groups()
                    if kind == "CHECK":
                        checks.append((status, name))
                        if status == "FAIL":
                            failures.append(f"{name}{rest}")
                    elif status == "FAIL":
                        failures.append(f"[test] {name}{rest}")
        else:
            for name in [tag(p) for p in r.packs]:
                for line in cap.grep(rf"\[mod\].* {re.escape(name)} "):
                    tail = line.split(f"{name} ", 1)[1]
                    if re.search(r": ok\b", tail) or re.search(r"\bok\b:", tail):
                        checks.append(("ok", f"{side}:{name}:{tail[:60]}"))
                    elif "FAIL" in tail:
                        checks.append(("FAIL", f"{side}:{name}:{tail[:60]}"))
                        failures.append(f"{side}: {name} {tail[:240]}")
                for line in cap.grep(rf"\[mod\].* {re.escape(name)} END"):
                    m = re.search(r"pass=(\d+) fail=(\d+)", line)
                    if m and int(m.group(2)) > 0 and not any(f.startswith(side) for f in failures):
                        failures.append(f"{side}: {line.split('[mod]', 1)[1][:200]}")
        for line in cap.grep(r"\[mod\].*(threw|Exception)") + cap.grep(r"BunnyLoader.*\b(E|W)/.*(error|Error|failed)"):
            text = line[:260]
            if text not in result.setdefault("errors", []):
                result["errors"].append(f"{side}: {text}")
    desync = caps["host"].grep(r"csmpdiff MISMATCH ")
    for line in desync:
        text = line.split("csmpdiff MISMATCH ", 1)[1][:300]
        failures.append(f"desync: {text}")
        checks.append(("FAIL", f"desync:{text[:40]}"))
    result["desync"] = len(desync)
    for line in caps["client"].grep(r"csmp LOCAL (ok|FAIL|SKIP) "):
        m = re.search(r"csmp LOCAL (ok|FAIL|SKIP) (\S+)(.*)", line)
        if m:
            checks.append((m.group(1), m.group(2)))
            if m.group(1) == "FAIL":
                failures.append(f"client-local {m.group(2)}{m.group(3)}")
    for side in ("host", "client"):
        for pattern in r.expect[side]:
            found = bool(caps[side].grep(pattern))
            checks.append(("ok" if found else "FAIL", f"expect:{side}:{pattern}"))
            if not found:
                failures.append(f"expected on {side}: {pattern}")
        for pattern in r.reject[side]:
            lines = caps[side].grep(pattern)
            checks.append(("FAIL" if lines else "ok", f"reject:{side}:{pattern}"))
            if lines:
                failures.append(f"unexpected on {side}: {lines[0][:200]}")
    result["checks"] = len(checks)
    result["pass"] = sum(1 for s, _ in checks if s == "ok")
    result["fail"] = sum(1 for s, _ in checks if s == "FAIL")
    result["skip"] = sum(1 for s, _ in checks if s == "SKIP")
    result["failures"] = failures
    if result["status"] == "pass" and failures:
        result["status"] = "fail"
    if result["status"] == "pass" and result["checks"] == 0 and not r.expect_refusal:
        result["status"] = "empty"


def load_suite(path):
    runs = []
    for raw in Path(path).read_text(encoding="utf-8").splitlines():
        line = raw.split("#", 1)[0].strip()
        if not line:
            continue
        parts = shlex.split(line)
        name, packs, options = parts[0], [], {}
        for part in parts[1:]:
            if "=" in part and not part.startswith("at="):
                key, _, value = part.partition("=")
                options.setdefault(key, []).append(value)
            elif part.startswith("at="):
                options.setdefault("at", []).append(part[3:])
            else:
                packs.append(part)
        one = lambda k, d=None: options[k][-1] if k in options else d
        runs.append(Run(
            name, packs,
            host_extra=options.get("hostonly", []), client_extra=options.get("clientonly", []),
            sample="sample" in packs or one("sample") == "1",
            env_pack=one("env", "env") if one("env", "env") != "none" else None,
            wait=int(one("wait", 300)), late=one("late"), actions=options.get("at"), relay=one("relay"),
            keep_saves=one("keepsaves") == "1", password=one("password", ""), keep=one("keep") == "1",
            host_setprops=dict(kv.split(":", 1) for kv in options.get("setprop", [])),
            kit=one("kit", "1") == "1", expect_refusal=one("refusal"),
            ends=({"host": options.get("endhost", []), "client": options.get("endclient", [])}
                  if "endhost" in options or "endclient" in options else None),
            select=one("select"), client_role=one("clientrole"), host_role=one("hostrole"),
            kitfiles=options.get("kitfile", []), envfiles=options.get("envfile", []),
            expect_host=options.get("expecthost", []), expect_client=options.get("expectclient", []),
            reject_host=options.get("rejecthost", []), reject_client=options.get("rejectclient", []),
            result_sides=tuple(one("results", "host,client").split(",")),
            client_disabled=options.get("clientdisabled", []),
        ))
        runs[-1].packs = [p for p in runs[-1].packs if p != "sample"]
    return runs


def summary_table(results):
    lines = ["| Run | Status | Checks | Pass | Fail | Skip | Seconds | Notes |", "|---|---|---|---|---|---|---|---|"]
    for r in results:
        notes = "; ".join(r.get("notes", []) + r.get("failures", [])[:4]).replace("|", "/")
        lines.append(f"| {r['name']} | {r['status']} | {r.get('checks', 0)} | {r.get('pass', 0)} | {r.get('fail', 0)} | {r.get('skip', 0)} | {r.get('seconds', 0)} | {notes[:400]} |")
    return "\n".join(lines) + "\n"


def suite(path, only=None, retries=1, dll=False):
    runs = load_suite(path)
    if only:
        runs = [r for r in runs if any(re.fullmatch(o, r.name) for o in only)]
    stamp = time.strftime("%Y%m%d-%H%M%S")
    base = OUT / f"{Path(path).stem}-{stamp}"
    base.mkdir(parents=True, exist_ok=True)
    (host, _), (client, _) = env()
    if dll:
        for dev in (host, client):
            log(f"{dev}: BunnyLoader.dll {'pushed' if push_dll(dev) else 'already current'}")
    results = []
    for r in runs:
        attempt = 0
        while True:
            attempt += 1
            folder = base / (r.name if attempt == 1 else f"{r.name}-retry")
            log(f"== {r.name} (attempt {attempt})")
            res = execute(r, host, client, folder)
            log(f"{r.name}: {res['status']} checks={res.get('checks', 0)} pass={res.get('pass', 0)} fail={res.get('fail', 0)} {res.get('seconds', 0)}s")
            for f in res.get("failures", [])[:12]:
                log(f"   FAIL {f[:300]}")
            for n in res.get("notes", [])[:6]:
                log(f"   note {n[:300]}")
            if res["status"] in ("crash", "timeout", "launch-fail") and attempt <= retries:
                prev = res["status"]
                continue
            if attempt > 1 and res["status"] in ("pass", "fail"):
                res["notes"].append(f"flake: attempt 1 ended in {prev}")
                res["flake"] = True
            break
        results.append(res)
        (base / "summary.md").write_text(summary_table(results), encoding="utf-8")
    log(f"summary: {base / 'summary.md'}")
    print(summary_table(results))
    return results


def kill():
    me = os.getpid()
    script = ("Get-CimInstance Win32_Process | Where-Object { ($_.CommandLine -match 'mp\\.py (suite|run)|relay\\.py|run-mp\\.sh|run-cs\\.sh') "
              "-and ($_.CommandLine -notmatch 'mp\\.py kill') -and $_.ProcessId -ne %d -and $_.Name -ne 'powershell.exe' } "
              "| ForEach-Object { Stop-Process -Id $_.ProcessId -Force -ErrorAction SilentlyContinue; $_.ProcessId }") % me
    print(run(["powershell", "-NoProfile", "-Command", script]).stdout.strip() or "nothing to stop")
    lock = OUT / ".lock"
    if lock.exists():
        lock.unlink()


def main():
    ap = argparse.ArgumentParser()
    sub = ap.add_subparsers(dest="cmd", required=True)
    sub.add_parser("env")
    p = sub.add_parser("suite")
    p.add_argument("file")
    p.add_argument("--only", nargs="*")
    p.add_argument("--retries", type=int, default=1)
    p.add_argument("--dll", action="store_true")
    sub.add_parser("kill")
    a = ap.parse_args()
    if a.cmd == "env":
        for dev, version in env():
            print(dev, version)
    elif a.cmd == "kill":
        kill()
    elif a.cmd == "suite":
        with Lock():
            suite(a.file, a.only, a.retries, a.dll)


if __name__ == "__main__":
    main()
