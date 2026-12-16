from __future__ import annotations

import re

STAMP = re.compile(r"\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?\]")
OFFSET = re.compile(r"\[offset:([+-]?\d+)\]", re.I)


def parse_lrc(text: str, duration_ms: int = 0) -> list[dict[str, object]]:
    offset = 0
    cues: list[dict[str, object]] = []
    for raw in text.splitlines():
        off = OFFSET.search(raw)
        if off:
            offset = int(off.group(1))
            continue
        stamps = list(STAMP.finditer(raw))
        if not stamps:
            continue
        lyric = STAMP.sub("", raw).strip()
        if not lyric:
            continue
        for stamp in stamps:
            frac = stamp.group(3) or "0"
            millis = int((frac + "00")[:2]) * 10 if len(frac) == 1 else int((frac + "0")[:3])
            time_ms = max(0, int(stamp.group(1)) * 60_000 + int(stamp.group(2)) * 1000 + millis + offset)
            if not duration_ms or time_ms <= duration_ms:
                cues.append({"time_ms": time_ms, "text": lyric})
    return sorted(cues, key=lambda cue: int(cue["time_ms"]))
