from __future__ import annotations

import hashlib
import json
import logging
import time
import urllib.error
import urllib.parse
import urllib.request

LOG = logging.getLogger(__name__)
BASE = "https://lrclib.net/api"
UA = "TidalMediaService/1.0 (https://github.com/Zyehacker/Tidal)"


class LyricsClient:
    def __init__(self, timeout: float = 5.0, opener=urllib.request.urlopen):
        self.timeout, self.opener = timeout, opener
        self.cache: dict[str, dict] = {}
        self.last_request = 0.0

    @staticmethod
    def key(track: dict) -> str:
        raw = "\0".join(str(track.get(k, "")).casefold().strip() for k in ("title", "artist", "album", "duration_ms"))
        return hashlib.sha256(raw.encode()).hexdigest()[:24]

    def _get(self, endpoint: str, params: dict) -> object:
        delay = max(0.0, 1.0 - (time.monotonic() - self.last_request))
        if delay: time.sleep(delay)
        query = urllib.parse.urlencode(params)
        request = urllib.request.Request(f"{BASE}/{endpoint}?{query}", headers={"User-Agent": UA, "Accept": "application/json"})
        for attempt in range(3):
            self.last_request = time.monotonic()
            try:
                with self.opener(request, timeout=self.timeout) as response:
                    status = response.status
                    content_type = response.headers.get("Content-Type", "")
                    body = response.read(1_000_001)
                    retry = response.headers.get("Retry-After", "1")
                if status == 404: return None
                if status in (429, 503):
                    if attempt < 2: time.sleep(min(10, max(1, int(retry))))
                    continue
                if not 200 <= status < 300: raise RuntimeError(f"LRCLIB HTTP {status}")
                if "json" not in content_type.lower() or len(body) > 1_000_000: raise ValueError("invalid LRCLIB response")
                return json.loads(body)
            except urllib.error.HTTPError as exc:
                if exc.code == 404: return None
                if exc.code in (429, 503) and attempt < 2:
                    time.sleep(min(10, max(1, int(exc.headers.get("Retry-After", "1"))))); continue
                raise
        return None

    def lookup(self, track: dict) -> dict:
        key = self.key(track)
        if key in self.cache: return self.cache[key]
        name, artist = track.get("title", ""), track.get("artist", "")
        duration = max(0, round(int(track.get("duration_ms", 0)) / 1000))
        params = {"track_name": name, "artist_name": artist}
        if track.get("album"): params["album_name"] = track["album"]
        if duration: params["duration"] = duration
        result = self._get("get", params)
        if not self._matches(result, track):
            results = self._get("search", {"track_name": name, "artist_name": artist})
            result = next((item for item in results if self._matches(item, track)), None) if isinstance(results, list) else None
        lyrics = result.get("syncedLyrics") or result.get("plainLyrics") if isinstance(result, dict) else None
        answer = {"track_key": key, "source": "lrclib", "synced": bool(result and result.get("syncedLyrics")), "cues": []}
        if lyrics:
            if answer["synced"]:
                from .lrc_parser import parse_lrc
                answer["cues"] = parse_lrc(lyrics, int(track.get("duration_ms", 0)))
            else:
                answer["plain_text"] = lyrics
        self.cache[key] = answer
        return answer

    @staticmethod
    def _matches(item: object, track: dict) -> bool:
        if not isinstance(item, dict): return False
        norm = lambda s: " ".join(str(s or "").casefold().split())
        if norm(item.get("trackName")) != norm(track.get("title")): return False
        wanted = {norm(x) for x in str(track.get("artist", "")).split(",")}
        got = norm(item.get("artistName"))
        if got not in wanted and not any(x and x in got for x in wanted): return False
        if track.get("album") and item.get("albumName") and norm(item["albumName"]) != norm(track["album"]): return False
        wanted_duration = int(track.get("duration_ms", 0))
        got_duration = int(float(item.get("duration", 0) or 0) * 1000)
        return not wanted_duration or not got_duration or abs(wanted_duration - got_duration) <= 5000
