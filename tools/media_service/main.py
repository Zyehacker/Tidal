from __future__ import annotations
import asyncio, json, logging, platform, sys, threading
import argparse
from lyrics.lrclib import LyricsClient
from protocol import encode

logging.basicConfig(stream=sys.stderr, level=logging.INFO, format="%(levelname)s %(message)s")

async def run():
    parser = argparse.ArgumentParser()
    parser.add_argument("--diagnose-sessions", action="store_true")
    args = parser.parse_args()
    client = LyricsClient()
    previous = None
    request_id = 0
    lookup_task = None
    enabled = threading.Event(); enabled.set()
    stopping = threading.Event()
    loop = asyncio.get_running_loop()
    def read_commands():
        for line in sys.stdin:
            try:
                command = json.loads(line)
                if not isinstance(command, dict) or command.get("version") != 1: continue
                if command.get("type") == "shutdown":
                    loop.call_soon_threadsafe(stopping.set); return
                if command.get("type") == "module":
                    (enabled.set if command.get("enabled") else enabled.clear)()
            except Exception: logging.warning("Ignored malformed command")
    threading.Thread(target=read_commands, name="commands", daemon=True).start()
    adapter = "windows" if platform.system() == "Windows" else "linux" if platform.system() == "Linux" else None
    if adapter is None:
        print(encode({"type":"error","code":"UNSUPPORTED_OS","message":"Media detection is unsupported on this operating system"}), flush=True); return
    print(encode({"type":"ready","protocol":1}), flush=True)
    module = __import__(f"media.{adapter}", fromlist=["poll"])
    if args.diagnose_sessions:
        if adapter == "windows":
            for identity in await module.list_sources(): logging.info("GSMTC source identifier: %s", identity)
        else:
            logging.info("Spotify MPRIS identity: org.mpris.MediaPlayer2.spotify")
        return
    async for track in module.poll():
        if stopping.is_set(): break
        if not enabled.is_set():
            if previous is not None:
                previous = None
                print(encode({"type":"track","player":"spotify","title":"","artist":"","album":"","duration_ms":0,"position_ms":0,"status":"STOPPED"}), flush=True)
            previous = None
            continue
        if track is None:
            if previous is not None:
                previous = None
                print(encode({"type":"track","player":"spotify","title":"","artist":"","album":"","duration_ms":0,"position_ms":0,"status":"STOPPED"}), flush=True)
            continue
        key = client.key(track)
        changed = key != previous and bool(track["title"] and track["artist"])
        if changed:
            request_id += 1
            previous = key
        track["track_id"] = key
        track["request_id"] = request_id
        print(encode({"type":"track",**track}), flush=True)
        if changed:
            if lookup_task and not lookup_task.done(): lookup_task.cancel()
            async def fetch_lyrics(snapshot, identity, rid):
                try:
                    lyrics = await asyncio.to_thread(client.lookup, snapshot)
                    print(encode({"type":"lyrics","request_id":rid,"track_id":identity,**lyrics}), flush=True)
                except asyncio.CancelledError: pass
                except Exception as exc:
                    logging.warning("Lyrics lookup failed: %s", exc)
                    print(encode({"type":"error","code":"LYRICS_UNAVAILABLE","message":str(exc)[:240]}), flush=True)
            lookup_task = asyncio.create_task(fetch_lyrics(dict(track), key, request_id))

if __name__ == "__main__":
    try: asyncio.run(run())
    except (KeyboardInterrupt, BrokenPipeError): pass
