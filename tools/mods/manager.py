#!/usr/bin/env python3
"""Gerenciador do catálogo online, no navegador.

    python tools/mods/manager.py          (ou dois cliques em gerenciar.bat)

Sobe uma página em http://127.0.0.1:8770 e a abre no navegador. Tudo que ela
faz passa pelo publish.py e pelo pack.py, com as mesmas regras e conferências
da linha de comando: a página é só outro jeito de chamar os dois.

O servidor só atende este computador (127.0.0.1) e só aceita pedido que traga
a chave sorteada nesta execução, que vai embutida na página. Um site aberto em
outra aba não consegue publicar nada em seu nome. O token do GitHub vem de
bunnyloadermodstoken.txt em ~/.bunnyloader (ou do antigo _token.txt, ou de
bl.catalogToken=... no local.properties), todos fora do Git e o mesmo que o APK
do catálogo embute, ou de BL_GITHUB_TOKEN; nunca passa pela página.
"""
from __future__ import annotations

import base64
import contextlib
import datetime
import io
import json
import mimetypes
import os
import re
import secrets
import sys
import threading
import traceback
import webbrowser
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import unquote, urlparse

sys.path.insert(0, str(Path(__file__).resolve().parent))
import pack  # noqa: E402
import publish  # noqa: E402
import discord_updates  # noqa: E402

PORT = int(os.environ.get("BL_MANAGER_PORT") or 8770)
# O ícone do cartão: o animado, se o pacote tiver (o navegador anima sozinho).
ICONS = ("icon.gif", "icon.png")
HERE = Path(__file__).resolve().parent
SAMPLES = publish.ROOT / "samples"
UPLOADS = publish.ROOT / "build" / "mods-uploads"
# As imagens e a fonte do launcher, para a página ter a cara do app.
ART = publish.ROOT / "app" / "src" / "main" / "res" / "drawable-nodpi"
FONTS = publish.ROOT / "app" / "src" / "main" / "res" / "font"
# A Andy fica fora do Git; sem ela, a Comic Neue do app (ver app/build.gradle.kts).
if not (FONTS / "bunny.ttf").is_file():
    FONTS = publish.ROOT / "app" / "src" / "fontFallback" / "res" / "font"
# Fica no APK, não no catálogo (BUNDLED_SAMPLES no app/build.gradle.kts).
BUNDLED = {"ExampleMod"}
KEY = secrets.token_urlsafe(24)
LOCK = threading.Lock()
TOKEN_INFO: dict | None = None
VERSION_FIELD = re.compile(r'("version"\s*:\s*")([^"]*)(")')
UPDATED_FIELD = re.compile(r'("updated"\s*:\s*")([^"]*)(")')

publish.INTERACTIVE = False


def version_key(v: str) -> list[int]:
    return [int(x) if x.isdigit() else 0 for x in re.split(r"[.\-+]", v.removeprefix("v"))]


def compare(a: str, b: str) -> int:
    ka, kb = version_key(a), version_key(b)
    n = max(len(ka), len(kb))
    ka += [0] * (n - len(ka))
    kb += [0] * (n - len(kb))
    return (ka > kb) - (ka < kb)


def run(action) -> dict:
    """Roda uma operação do publish.py e devolve o que ela escreveu.

    Uma de cada vez: todas mexem no mesmo worktree e no mesmo índice.
    """
    out = io.StringIO()
    with LOCK, contextlib.redirect_stdout(out), contextlib.redirect_stderr(out):
        try:
            result = action()
            return {"ok": True, "log": out.getvalue(), "result": result}
        except publish.Fail as e:
            return {"ok": False, "log": out.getvalue(), "error": str(e)}
        except discord_updates.NotificationError as e:
            return {"ok": False, "log": out.getvalue(), "error": str(e)}
        except Exception as e:  # noqa: BLE001 — a página mostra; o servidor segue de pé
            traceback.print_exc()
            return {"ok": False, "log": out.getvalue(), "error": f"{type(e).__name__}: {e}"}


# ------------------------------------------------------------------ estado

def index_entries() -> list[dict]:
    wt = publish.WORKTREE
    if not (wt / ".git").exists():
        return []
    index = publish.load_index(wt)
    featured = index.get("featured", [])
    try:
        downloads = json.loads((wt / "stats.json").read_text(encoding="utf-8")).get("downloads", {})
    except (OSError, ValueError):
        downloads = {}
    entries = []
    for m in index.get("mods", []):
        manifest = {}
        f = wt / "mods" / m["uid"] / "manifest.json"
        if f.exists():
            manifest = json.loads(f.read_text(encoding="utf-8-sig"))
        tag = m["download"]["url"].split("/releases/download/")[1].split("/")[0]
        entries.append({
            **m,
            "authors": author_line(manifest),
            "category": manifest.get("category", ""),
            "summary": manifest.get("summary", ""),
            "icon": next((f"/store/{m['uid']}/{n}" for n in ICONS if n in m.get("files", [])), None),
            "release": f"https://github.com/{publish.OWNER}/{publish.REPO}/releases/tag/{tag}",
            "featured": m["uid"] in featured,
            "downloads": downloads.get(m["uid"]),
        })
    return entries


def author_line(manifest: dict) -> str:
    names = []
    for a in manifest.get("authors") or []:
        names.append(a if isinstance(a, str) else a.get("name", ""))
    if not names and manifest.get("author"):
        names = [manifest["author"]]
    return ", ".join(n for n in names if n)


def status_against(index: dict[str, dict], uid: str, version: str, sha: str) -> tuple[str, str]:
    """(código, frase) do pacote local comparado com o publicado."""
    pub = index.get(uid)
    if not pub:
        return "new", "Ainda não publicado"
    if pub["download"]["sha256"] == sha:
        return "same", "Em dia"
    c = compare(version, pub["version"])
    if c > 0:
        return "newer", f"Versão nova pronta (publicado: v{pub['version']})"
    if c == 0:
        return "changed", "Mudou, mas a versão é a mesma: suba a versão"
    return "older", f"Local é mais velho que o publicado (v{pub['version']})"


def samples_state(index: dict[str, dict]) -> list[dict]:
    out = []
    for folder in sorted(p for p in SAMPLES.iterdir() if (p / "manifest.json").is_file()):
        if folder.name in BUNDLED:
            continue
        try:
            m = json.loads((folder / "manifest.json").read_text(encoding="utf-8-sig"))
            data = pack.pack_bytes(folder)
        except Exception as e:  # noqa: BLE001
            out.append({"folder": folder.name, "name": folder.name, "status": "error",
                        "statusText": f"manifest.json ilegível: {e}"})
            continue
        sha = publish.hashlib.sha256(data).hexdigest()
        code, text = status_against(index, m.get("uid", ""), m.get("version", ""), sha)
        out.append({
            "folder": folder.name,
            "uid": m.get("uid", ""),
            "name": m.get("name", folder.name),
            "version": m.get("version", ""),
            "authors": author_line(m),
            "size": len(data),
            "icon": next((f"/sample/{folder.name}/{n}" for n in ICONS if (folder / n).is_file()), None),
            "status": code,
            "statusText": text,
        })
    return out


def local_token() -> str:
    if publish.file_token():
        return publish.file_token()
    f = publish.ROOT / "local.properties"
    if not f.is_file():
        return ""
    for line in f.read_text(encoding="utf-8").splitlines():
        key, sep, value = line.partition("=")
        if sep and key.strip() == "bl.catalogToken":
            return value.strip()
    return ""


TOKEN_SOURCE = "env"


def token_info() -> dict:
    """Quem é o dono do token, perguntado ao GitHub uma vez por token."""
    global TOKEN_INFO
    if not publish.has_token():
        TOKEN_INFO = None
        return {"set": False, "hint": f"ponha o token em {publish.SECRETS / 'bunnyloadermodstoken.txt'} e reabra"}
    if TOKEN_INFO is None:
        source = TOKEN_SOURCE
        try:
            user = publish.gh("GET", "https://api.github.com/user") or {}
            TOKEN_INFO = {"set": True, "source": source, "login": user.get("login"),
                          "avatar": user.get("avatar_url")}
        except publish.Fail as e:
            if " 401 " not in str(e):
                return {"set": True, "source": source, "error": str(e)}
            return {"set": True, "rejected": True,
                    "error": "o GitHub recusou o token (vencido ou revogado?)"}
        except OSError as e:
            return {"set": True, "source": source, "offline": True, "error": str(e)}
    return TOKEN_INFO


def state() -> dict:
    entries = index_entries()
    by_uid = {e["uid"]: e for e in entries}
    return {
        "token": token_info(),
        "worktree": (publish.WORKTREE / ".git").exists(),
        "catalog": entries,
        "samples": samples_state(by_uid),
        "discord": discord_updates.status(),
    }


# ------------------------------------------------------------------ ações

def sync() -> None:
    publish.worktree()
    discord_updates.flush()
    print("Catálogo sincronizado com o GitHub.")


def check_upload(path: Path) -> dict:
    try:
        csharp = publish.csharp_build.prepare(path)
    except publish.csharp_build.BuildError as e:
        raise publish.Fail(f"{path.name}: {e}") from None
    pkg = publish.Package(path)
    index = {e["uid"]: e for e in index_entries()}
    code, text = status_against(index, pkg.uid, pkg.version, pkg.sha256)
    return {
        "file": path.name,
        "uid": pkg.uid,
        "id": pkg.id,
        "name": pkg.name,
        "version": pkg.version,
        "authors": author_line(pkg.manifest),
        "category": pkg.manifest.get("category", ""),
        "summary": pkg.manifest.get("summary", ""),
        "size": pkg.size,
        "sha256": pkg.sha256,
        "store": pkg.store_files(),
        # Ainda não está no worktree para servir por /store: vai junto.
        "icon": next((f"data:image/{n[5:]};base64," + base64.b64encode(pkg.zip.read(n)).decode()
                      for n in ICONS if n in pkg.names), None),
        "status": code,
        "statusText": text,
        "csharp": csharp and {k: csharp[k] for k in ("status", "files", "lines", "ms", "dll", "warnings")},
    }


def require_token() -> None:
    if not publish.has_token():
        raise publish.Fail(f"sem token: ponha o token em {publish.SECRETS / 'bunnyloadermodstoken.txt'} e reabra")


def publish_sample(folder: str) -> None:
    require_token()
    path = sample_dir(folder)
    out = pack.pack(path)
    print(f"Empacotado: {out.name}")
    publish.publish([out], dry=False)


def publish_upload(name: str) -> None:
    require_token()
    path = upload_path(name)
    if not path.is_file():
        raise publish.Fail("o arquivo enviado não está mais aqui; envie de novo")
    publish.publish([path], dry=False)


def remove(uid: str) -> None:
    if not publish.UID.match(uid):
        raise publish.Fail("uid inválido")
    publish.remove(uid, dry=False)


def toggle_featured(uid: str, on: bool) -> None:
    """Põe ou tira um mod do "Em destaque" do Início, mantendo os outros."""
    if not publish.UID.match(uid):
        raise publish.Fail("uid inválido")
    current = publish.load_index(publish.worktree()).get("featured", [])
    publish.feature([u for u in current if u != uid] + ([uid] if on else []), dry=False)


def bump(folder: str, part: str) -> str:
    """Sobe a versão no manifest.json do sample (e a data de `updated`)."""
    f = sample_dir(folder) / "manifest.json"
    text = f.read_text(encoding="utf-8")
    match = VERSION_FIELD.search(text)
    if not match:
        raise publish.Fail("manifest.json sem \"version\"")
    nums = (version_key(match.group(2)) + [0, 0, 0])[:3]
    i = {"major": 0, "minor": 1, "patch": 2}.get(part)
    if i is None:
        raise publish.Fail("parte de versão inválida")
    nums[i] += 1
    for j in range(i + 1, 3):
        nums[j] = 0
    new = ".".join(map(str, nums))
    text = VERSION_FIELD.sub(lambda m: m.group(1) + new + m.group(3), text, count=1)
    today = datetime.date.today().isoformat()
    text = UPDATED_FIELD.sub(lambda m: m.group(1) + today + m.group(3), text, count=1)
    f.write_text(text, encoding="utf-8", newline="\n")
    print(f"{folder}: v{match.group(2)} -> v{new}. Lembre de anotar no changelog.md.")
    return new


def sample_dir(folder: str) -> Path:
    path = (SAMPLES / folder).resolve()
    if path.parent != SAMPLES.resolve() or not (path / "manifest.json").is_file():
        raise publish.Fail(f"não achei samples/{folder}")
    if folder in BUNDLED:
        raise publish.Fail(f"{folder} vai dentro do APK, não no catálogo")
    return path


def upload_path(name: str) -> Path:
    clean = re.sub(r"[^A-Za-z0-9._ -]", "_", Path(name).name)
    if not clean.lower().endswith((".bl", ".bmod", ".zip")):
        raise publish.Fail("o arquivo precisa ser .bl, .bmod ou .zip")
    return UPLOADS / clean


# ------------------------------------------------------------------ HTTP

class Server(ThreadingHTTPServer):
    # No Windows, SO_REUSEADDR deixa um segundo processo abrir a mesma porta, e
    # os pedidos continuam indo para o primeiro: melhor falhar e avisar.
    allow_reuse_address = os.name != "nt"


class Handler(BaseHTTPRequestHandler):
    server_version = "BunnyMods"

    def log_message(self, fmt, *args):  # o console fica para os erros
        pass

    def host_ok(self) -> bool:
        # Contra DNS rebinding: um site que aponte o próprio nome para
        # 127.0.0.1 ainda chega com o Host dele.
        return self.headers.get("Host", "") in (f"127.0.0.1:{PORT}", f"localhost:{PORT}")

    def send(self, code: int, body: bytes, ctype: str) -> None:
        self.send_response(code)
        self.send_header("Content-Type", ctype)
        self.send_header("Content-Length", str(len(body)))
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        self.wfile.write(body)

    def json(self, data, code: int = 200) -> None:
        self.send(code, json.dumps(data, ensure_ascii=False).encode(), "application/json; charset=utf-8")

    def file(self, path: Path, base: Path) -> None:
        path = path.resolve()
        if not path.is_file() or base.resolve() not in path.parents:
            self.send(404, b"", "text/plain")
            return
        ctype = mimetypes.guess_type(path.name)[0] or "application/octet-stream"
        self.send(200, path.read_bytes(), ctype)

    def do_GET(self):
        if not self.host_ok():
            return self.send(403, b"", "text/plain")
        path = unquote(urlparse(self.path).path)
        if path == "/":
            html = (HERE / "manager.html").read_text(encoding="utf-8").replace("__BL_KEY__", KEY)
            return self.send(200, html.encode(), "text/html; charset=utf-8")
        if path.startswith("/store/"):
            return self.file(publish.WORKTREE / "mods" / path[len("/store/"):], publish.WORKTREE / "mods")
        if path.startswith("/sample/"):
            return self.file(SAMPLES / path[len("/sample/"):], SAMPLES)
        if path == "/art/bunny.ttf":
            return self.file(FONTS / "bunny.ttf", FONTS)
        if path.startswith("/art/") and path.endswith(".png"):
            return self.file(ART / path[len("/art/"):], ART)
        self.send(404, b"", "text/plain")

    def do_POST(self):
        if not self.host_ok() or self.headers.get("X-BL-Key") != KEY:
            return self.send(403, b"", "text/plain")
        path = urlparse(self.path).path
        length = int(self.headers.get("Content-Length") or 0)
        if length > 200 << 20:
            return self.json({"ok": False, "error": "arquivo grande demais"}, 413)
        body = self.rfile.read(length)

        if path == "/api/upload":
            name = unquote(self.headers.get("X-Filename", ""))

            def save():
                target = upload_path(name)
                target.parent.mkdir(parents=True, exist_ok=True)
                target.write_bytes(body)
                return check_upload(target)
            return self.json(run(save))

        data = json.loads(body or b"{}")
        if path == "/api/state":
            return self.json(run(state))
        if path == "/api/sync":
            return self.json(run(sync))
        if path == "/api/discord-test":
            return self.json(run(discord_updates.send_test))
        if path == "/api/discord-retry":
            return self.json(run(discord_updates.flush))
        if path == "/api/publish-sample":
            return self.json(run(lambda: publish_sample(data.get("folder", ""))))
        if path == "/api/publish-upload":
            return self.json(run(lambda: publish_upload(data.get("file", ""))))
        if path == "/api/remove":
            return self.json(run(lambda: remove(data.get("uid", ""))))
        if path == "/api/feature":
            return self.json(run(lambda: toggle_featured(data.get("uid", ""), bool(data.get("on")))))
        if path == "/api/bump":
            return self.json(run(lambda: bump(data.get("folder", ""), data.get("part", "patch"))))
        self.send(404, b"", "text/plain")


def main() -> int:
    global TOKEN_SOURCE
    open_browser = "--no-browser" not in sys.argv
    if local_token():
        publish.set_token(local_token())
        TOKEN_SOURCE = "file"
    print("Sincronizando o catálogo com o GitHub...")
    r = run(sync)
    print(r["log"].strip() or r.get("error", ""))
    try:
        server = Server(("127.0.0.1", PORT), Handler)
    except OSError:
        print(f"A porta {PORT} já está em uso: o gerenciador já está aberto? "
              f"Tente http://127.0.0.1:{PORT}")
        if open_browser:
            webbrowser.open(f"http://127.0.0.1:{PORT}")
        return 1
    url = f"http://127.0.0.1:{PORT}"
    print(f"Gerenciador aberto em {url}  (Ctrl+C para fechar)")
    if open_browser:
        webbrowser.open(url)
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        pass
    return 0


if __name__ == "__main__":
    sys.exit(main())
