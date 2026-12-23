import base64
import json
import os
import re
import select
import shutil
import subprocess
import sys
import time
import urllib.parse

MAX_ART_BYTES = 2 * 1024 * 1024
MAX_DURATION_MS = 86_400_000
TEXT_LIMIT = 512
PLAYERCTL = shutil.which("playerctl")
GDBUS = shutil.which("gdbus")
last_signature = None
last_identity = None
last_art = ""


def run_process(arguments, timeout=2):
    try:
        return subprocess.run(arguments, stdout=subprocess.PIPE,
                              stderr=subprocess.DEVNULL, text=True,
                              timeout=timeout, check=False).stdout.strip()
    except (OSError, subprocess.SubprocessError):
        return ""


def clean_text(value):
    value = str(value or "")
    value = "".join(" " if ord(char) < 32 or ord(char) == 127 else char
                    for char in value)
    return " ".join(value.split())[:TEXT_LIMIT]


def clamp_number(value, maximum=MAX_DURATION_MS):
    try:
        number = int(float(value))
    except (TypeError, ValueError, OverflowError):
        return 0
    return max(0, min(maximum, number))


def safe_float(value):
    try:
        return float(value)
    except (TypeError, ValueError, OverflowError):
        return 0.0


def read_local_art(url):
    try:
        parsed = urllib.parse.urlsplit(url)
        if parsed.scheme != "file" or parsed.netloc not in ("", "localhost"):
            return ""
        path = urllib.parse.unquote(parsed.path)
        with open(path, "rb") as artwork:
            data = artwork.read(MAX_ART_BYTES + 1)
        if len(data) > MAX_ART_BYTES:
            return ""
        return base64.b64encode(data).decode("ascii")
    except (OSError, ValueError):
        return ""


def playerctl_value(player, field):
    return run_process([PLAYERCTL, "--player", player, "metadata", "--format",
                        "{{" + field + "}}"])


def playerctl_state():
    if not PLAYERCTL:
        return None
    players = run_process([PLAYERCTL, "--list-all"]).splitlines()
    if not players:
        return None
    candidates = []
    for player in players[:32]:
        title = playerctl_value(player, "title")
        if not title:
            continue
        status = run_process([PLAYERCTL, "--player", player, "status"])
        metadata = {
            "title": title,
            "artist": playerctl_value(player, "artist"),
            "album": playerctl_value(player, "album"),
            "duration": playerctl_value(player, "mpris:length"),
            "art": playerctl_value(player, "mpris:artUrl"),
            "position": run_process([PLAYERCTL, "--player", player, "position"]),
        }
        state = {
            "title": clean_text(metadata["title"]),
            "artist": clean_text(metadata["artist"]),
            "album": clean_text(metadata["album"]),
            "app": clean_text(player),
            "playing": status.strip().lower() == "playing",
            "position_ms": clamp_number(safe_float(metadata["position"]) * 1000),
            "duration_ms": clamp_number(safe_float(metadata["duration"]) / 1000),
            "_player": player,
            "_track_id": "",
            "_art_url": metadata["art"],
        }
        if state["title"]:
            candidates.append(state)
            if state["playing"]:
                break
    return candidates[0] if candidates else None


def gdbus_get(player, property_name):
    return run_process([GDBUS, "call", "--session", "--dest", player,
                        "--object-path", "/org/mpris/MediaPlayer2",
                        "--method", "org.freedesktop.DBus.Properties.Get",
                        "org.mpris.MediaPlayer2.Player", property_name])


def gdbus_scalar(output):
    match = re.search(r"<(?:u?int\d+|double)\s+(-?\d+(?:\.\d+)?)>", output)
    if match:
        return match.group(1)
    match = re.search(r"<'((?:\\.|[^'])*)'>", output)
    return match.group(1).replace("\\'", "'") if match else ""


def gdbus_metadata_string(output, key):
    match = re.search(r"'" + re.escape(key)
                      + r"':\s*<(?:\['((?:\\.|[^'])*)'(?:,.*?)?\]|(?:[a-z]+ )?'((?:\\.|[^'])*)')>",
                      output)
    if not match:
        return ""
    value = match.group(1) or match.group(2) or ""
    return value.replace("\\'", "'")


def gdbus_metadata_number(output, key):
    match = re.search(r"'" + re.escape(key)
                      + r"':\s*<(?:u?int\d+)\s+(-?\d+)>", output)
    return match.group(1) if match else ""


def gdbus_state():
    if not GDBUS:
        return None
    names = run_process([GDBUS, "call", "--session", "--dest",
                        "org.freedesktop.DBus", "--object-path",
                        "/org/freedesktop/DBus", "--method",
                        "org.freedesktop.DBus.ListNames"])
    players = re.findall(r"'(org\.mpris\.MediaPlayer2\.[^']+)'", names)
    candidates = []
    for player in players[:32]:
        status = gdbus_scalar(gdbus_get(player, "PlaybackStatus"))
        raw = gdbus_get(player, "Metadata")
        state = {
            "title": clean_text(gdbus_metadata_string(raw, "xesam:title")),
            "artist": clean_text(gdbus_metadata_string(raw, "xesam:artist")),
            "album": clean_text(gdbus_metadata_string(raw, "xesam:album")),
            "app": clean_text(player.rsplit(".", 1)[-1]),
            "playing": status.lower() == "playing",
            "position_ms": clamp_number(
                safe_float(gdbus_scalar(gdbus_get(player, "Position"))) / 1000),
            "duration_ms": clamp_number(
                safe_float(gdbus_metadata_number(raw, "mpris:length")) / 1000),
            "_player": player,
            "_track_id": gdbus_metadata_string(raw, "mpris:trackid"),
            "_art_url": gdbus_metadata_string(raw, "mpris:artUrl"),
        }
        if state["title"]:
            candidates.append(state)
            if state["playing"]:
                break
    return candidates[0] if candidates else None


def current_state():
    state = playerctl_state()
    return state if state is not None else gdbus_state()


def send_gdbus(player, method, *arguments):
    return run_process([GDBUS, "call", "--session", "--dest", player,
                        "--object-path", "/org/mpris/MediaPlayer2",
                        "--method", "org.mpris.MediaPlayer2.Player." + method,
                        *arguments])


def execute_command(line, state):
    if state is None:
        return
    player = state.get("_player")
    if PLAYERCTL:
        prefix = [PLAYERCTL, "--player", player]
        if line == "playpause":
            run_process(prefix + ["play-pause"])
        elif line == "next":
            run_process(prefix + ["next"])
        elif line == "prev":
            run_process(prefix + ["previous"])
        else:
            match = re.fullmatch(r"seek:([0-9]{1,9})", line)
            if match:
                limit = state["duration_ms"] or MAX_DURATION_MS
                position = min(int(match.group(1)), limit)
                run_process(prefix + ["position", "{:.3f}".format(position / 1000)])
        return
    if not GDBUS:
        return
    if line == "playpause":
        send_gdbus(player, "PlayPause")
    elif line == "next":
        send_gdbus(player, "Next")
    elif line == "prev":
        send_gdbus(player, "Previous")
    else:
        match = re.fullmatch(r"seek:([0-9]{1,9})", line)
        track_id = state.get("_track_id", "")
        if match and track_id.startswith("/") and "'" not in track_id:
            limit = state["duration_ms"] or MAX_DURATION_MS
            position = min(int(match.group(1)), limit) * 1000
            send_gdbus(player, "SetPosition",
                       "<objectpath '" + track_id + "'>", str(position))


def emit(state):
    global last_signature, last_identity, last_art
    if state is None:
        state = {
            "title": "", "artist": "", "album": "", "app": "",
            "playing": False, "position_ms": 0, "duration_ms": 0,
            "_player": None, "_track_id": "", "_art_url": "",
        }
    identity = (state["title"], state["artist"], state["album"], state["app"])
    position = state["position_ms"] // 1000
    signature = identity + (state["playing"], position, state["duration_ms"])
    if signature == last_signature:
        return
    cover = ""
    if identity != last_identity:
        cover = read_local_art(state.get("_art_url", ""))
        last_art = cover
    elif last_art:
        cover = last_art
    result = {
        "title": state["title"],
        "artist": state["artist"],
        "album": state["album"],
        "app": state["app"],
        "playing": state["playing"],
        "position_ms": state["position_ms"],
        "duration_ms": state["duration_ms"],
    }
    if identity != last_identity:
        result["art"] = cover
    last_signature = signature
    last_identity = identity
    print(json.dumps(result, ensure_ascii=True, separators=(",", ":")), flush=True)


def main():
    if not PLAYERCTL and not GDBUS:
        emit(None)
    while True:
        state = current_state()
        emit(state)
        ready, _, _ = select.select([sys.stdin], [], [], 0)
        if ready:
            command = sys.stdin.readline()
            if not command:
                return
            command = command.rstrip("\r\n")
            if command in ("playpause", "next", "prev"):
                execute_command(command, state)
            else:
                match = re.fullmatch(r"seek:([0-9]{1,9})", command)
                if match:
                    execute_command(command, state)
        time.sleep(0.5)


if __name__ == "__main__":
    main()
