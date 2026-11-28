import argparse
import asyncio
import random
import time

state = {"delay": 0.0, "jitter": 0.0, "stall": 0.0, "stallms": 300.0, "cut_until": 0.0, "bytes_up": 0, "bytes_down": 0, "conns": 0}
writers = set()
log_file = None


def log(text):
    line = f"{time.strftime('%H:%M:%S')} {text}"
    if log_file:
        with open(log_file, "a", encoding="utf-8") as f:
            f.write(line + "\n")


async def pump(reader, writer, key):
    last = 0.0
    queue = asyncio.Queue()

    async def sender():
        while True:
            when, data = await queue.get()
            if data is None:
                break
            wait = when - time.monotonic()
            if wait > 0:
                await asyncio.sleep(wait)
            try:
                writer.write(data)
                await writer.drain()
            except (ConnectionError, OSError):
                break

    task = asyncio.create_task(sender())
    try:
        while True:
            data = await reader.read(65536)
            if not data:
                break
            state[key] += len(data)
            d = state["delay"] / 1000 + random.uniform(-state["jitter"], state["jitter"]) / 1000
            if state["stall"] > 0 and random.random() < state["stall"]:
                d += state["stallms"] / 1000
            when = max(last, time.monotonic() + max(0.0, d))
            last = when
            await queue.put((when, data))
    except (ConnectionError, OSError):
        pass
    finally:
        await queue.put((0, None))
        await task
        try:
            writer.close()
        except Exception:
            pass


async def handle(client_reader, client_writer, target):
    if time.monotonic() < state["cut_until"]:
        client_writer.close()
        log("refused a connection during a cut")
        return
    try:
        up_reader, up_writer = await asyncio.open_connection("127.0.0.1", target)
    except OSError as e:
        log(f"upstream failed: {e}")
        client_writer.close()
        return
    state["conns"] += 1
    writers.add(client_writer)
    writers.add(up_writer)
    log(f"connection {state['conns']} open")
    await asyncio.gather(pump(client_reader, up_writer, "bytes_up"), pump(up_reader, client_writer, "bytes_down"))
    writers.discard(client_writer)
    writers.discard(up_writer)
    log("connection closed")


def cut(seconds):
    state["cut_until"] = time.monotonic() + seconds
    for w in list(writers):
        try:
            w.close()
        except Exception:
            pass
    writers.clear()
    log(f"cut for {seconds}s")


async def control(reader, writer):
    line = (await reader.readline()).decode().strip()
    parts = line.split()
    reply = "ok"
    if parts and parts[0] in ("delay", "jitter", "stall", "stallms"):
        state[parts[0]] = float(parts[1])
    elif parts and parts[0] == "cut":
        cut(float(parts[1]) if len(parts) > 1 else 10)
    elif parts and parts[0] == "stats":
        reply = " ".join(f"{k}={v}" for k, v in state.items())
    else:
        reply = "unknown"
    log(f"control: {line} -> {reply}")
    writer.write((reply + "\n").encode())
    await writer.drain()
    writer.close()


async def main():
    global log_file
    ap = argparse.ArgumentParser()
    ap.add_argument("--listen", type=int, default=7777)
    ap.add_argument("--target", type=int, default=7778)
    ap.add_argument("--control", type=int, default=7779)
    ap.add_argument("--delay", type=float, default=0)
    ap.add_argument("--jitter", type=float, default=0)
    ap.add_argument("--stall", type=float, default=0)
    ap.add_argument("--stallms", type=float, default=300)
    ap.add_argument("--cut", default="")
    ap.add_argument("--log", default="")
    a = ap.parse_args()
    log_file = a.log or None
    for k in ("delay", "jitter", "stall", "stallms"):
        state[k] = getattr(a, k)
    server = await asyncio.start_server(lambda r, w: handle(r, w, a.target), "127.0.0.1", a.listen)
    ctl = await asyncio.start_server(control, "127.0.0.1", a.control)
    log(f"relay {a.listen} -> {a.target} delay={a.delay} jitter={a.jitter} stall={a.stall}")
    if a.cut:
        at, _, length = a.cut.partition(":")

        async def later():
            await asyncio.sleep(float(at))
            cut(float(length or 10))

        asyncio.create_task(later())
    async with server, ctl:
        await asyncio.gather(server.serve_forever(), ctl.serve_forever())


if __name__ == "__main__":
    asyncio.run(main())
