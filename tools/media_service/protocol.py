"""Versioned JSON-lines protocol shared with the Tidal Java client."""
from __future__ import annotations

import json
from typing import Any

VERSION = 1
MAX_MESSAGE_BYTES = 3 * 1024 * 1024


def encode(message: dict[str, Any]) -> str:
    validate(message)
    result = json.dumps({"version": VERSION, **message}, ensure_ascii=False,
                        separators=(",", ":"))
    if len(result.encode("utf-8")) > MAX_MESSAGE_BYTES:
        raise ValueError("protocol message too large")
    return result


def validate(message: Any) -> None:
    if not isinstance(message, dict):
        raise ValueError("message must be an object")
    if message.get("type") not in {"ready", "track", "lyrics", "error", "status"}:
        raise ValueError("unknown message type")
    if "version" in message and message["version"] != VERSION:
        raise ValueError("unsupported protocol version")
    if message["type"] == "track":
        for key in ("title", "artist", "album", "player", "status"):
            if not isinstance(message.get(key, ""), str):
                raise ValueError(f"{key} must be text")
        for key in ("position_ms", "duration_ms"):
            if not isinstance(message.get(key, 0), int) or message.get(key, 0) < 0:
                raise ValueError(f"{key} must be a nonnegative integer")
        if not isinstance(message.get("track_id", ""), str):
            raise ValueError("track_id must be text")
    elif message["type"] == "lyrics":
        if not isinstance(message.get("track_key"), str) or not isinstance(message.get("cues"), list):
            raise ValueError("invalid lyrics response")
        if not isinstance(message.get("track_id", ""), str) or not isinstance(message.get("request_id", 0), int):
            raise ValueError("invalid lyrics identity")
        for cue in message["cues"]:
            if not isinstance(cue, dict) or not isinstance(cue.get("time_ms"), int) or not isinstance(cue.get("text"), str):
                raise ValueError("invalid lyric cue")


def decode(line: str) -> dict[str, Any]:
    if len(line.encode("utf-8")) > MAX_MESSAGE_BYTES:
        raise ValueError("protocol message too large")
    message = json.loads(line)
    if not isinstance(message, dict) or message.get("version") != VERSION:
        raise ValueError("unsupported protocol version")
    validate(message)
    return message
