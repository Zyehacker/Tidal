import asyncio
import io
import unittest
import json
import threading
import urllib.error
from datetime import timedelta
from unittest.mock import AsyncMock, patch

from lyrics.lrc_parser import parse_lrc
from lyrics.lrclib import LyricsClient
from protocol import decode, encode
from media.windows import is_spotify_source, playback_status_name, sessions
from main import read_commands


class Response:
    status = 200
    headers = {"Content-Type": "application/json"}
    def __init__(self, obj): self.body = io.BytesIO(__import__('json').dumps(obj).encode())
    def read(self, size): return self.body.read(size)
    def __enter__(self): return self
    def __exit__(self, *args): pass


async def _collect_sessions():
    return [track async for track in sessions()]


class ServiceTests(unittest.TestCase):
    def test_command_stream_eof_stops_service(self):
        stopping = threading.Event()
        enabled = threading.Event()
        enabled.set()

        read_commands(io.StringIO(""), stopping, enabled)

        self.assertTrue(stopping.is_set())
        self.assertTrue(enabled.is_set())

    def test_shutdown_command_stops_service(self):
        stopping = threading.Event()
        enabled = threading.Event()

        read_commands(
            io.StringIO('{"version":1,"type":"shutdown"}\n'),
            stopping,
            enabled,
        )

        self.assertTrue(stopping.is_set())

    def test_lrc_timestamps_offset_multiple_and_unicode_rtl(self):
        cues = parse_lrc("[offset:-100]\n[00:01.2][00:02:34] مرحبا 世界\n[00:03.00]", 200000)
        self.assertEqual([c["time_ms"] for c in cues], [1100, 2240])
        self.assertEqual(cues[0]["text"], "مرحبا 世界")

    def test_protocol_versioned_unicode(self):
        msg = {"type":"lyrics","track_key":"x","cues":[{"time_ms":1,"text":"हैलो 🎵"}]}
        self.assertEqual(decode(encode(msg))["cues"][0]["text"], "हैलो 🎵")

    def test_exact_then_search_and_cache(self):
        item = {"trackName":"Song","artistName":"Artist","albumName":"Record","duration":120,"syncedLyrics":"[00:01.00]line"}
        client = LyricsClient(opener=lambda *a, **k: Response(item))
        track = {"title":"Song","artist":"Artist","album":"Record","duration_ms":120000}
        self.assertTrue(client.lookup(track)["synced"])
        self.assertEqual(client.lookup(track)["cues"][0]["text"], "line")
        self.assertEqual(len(client.cache), 1)

    def test_no_match_returns_no_cues(self):
        client = LyricsClient(opener=lambda *a, **k: Response({"trackName":"Different","artistName":"No","duration":0}))
        result = client.lookup({"title":"Song","artist":"Artist"})
        self.assertEqual(result["cues"], [])

    def test_spotify_identity_filter(self):
        self.assertTrue(is_spotify_source("SpotifyAB.SpotifyMusic_1.0.0.0_x64__zpdnekdrzrea0!Spotify"))
        self.assertTrue(is_spotify_source("Spotify.exe"))
        for other in ("com.google.chrome", "org.mpris.MediaPlayer2.vlc", "Discord.exe", "spotifyab.fake!notspotify"):
            self.assertFalse(is_spotify_source(other))

    def test_numeric_gsmtc_playback_status(self):
        self.assertEqual(playback_status_name(4), "PLAYING")
        self.assertEqual(playback_status_name(5), "PAUSED")
        self.assertEqual(playback_status_name(3), "")

    def test_active_non_spotify_source_overrides_paused_spotify(self):
        class FakeSession:
            def __init__(self, source, status):
                self.source_app_user_model_id = source
                self.status = status

            def get_playback_info(self):
                return type("Playback", (), {"playback_status": self.status})()

            async def try_get_media_properties_async(self):
                return type("Properties", (), {
                    "title": "Track",
                    "artist": "Artist",
                    "album_title": "Album",
                    "thumbnail": None,
                })()

            def get_timeline_properties(self):
                timeline = type("Timeline", (), {
                    "start_time": timedelta(),
                    "end_time": timedelta(seconds=120),
                    "position": timedelta(seconds=30),
                })
                return timeline()

        manager = type("Manager", (), {
            "get_sessions": lambda self: [
                FakeSession("Spotify.exe", 5),
                FakeSession("com.example.player", 4),
            ],
        })()
        manager_type = type("ManagerType", (), {
            "request_async": AsyncMock(return_value=manager),
        })
        with patch(
                "winrt.windows.media.control.GlobalSystemMediaTransportControlsSessionManager",
                manager_type):
            tracks = asyncio.run(_collect_sessions())
        self.assertEqual(len(tracks), 1)
        self.assertEqual(tracks[0]["player"], "unsupported")
        self.assertEqual(tracks[0]["title"], "Unsupported source")

    def test_search_fallback_after_exact_miss(self):
        item = {"trackName":"Song","artistName":"Artist","albumName":"Record","duration":120,"syncedLyrics":"[00:01.00]line"}
        calls = []
        def opener(request, **kwargs):
            calls.append(request.full_url)
            return Response(None if len(calls) == 1 else [item])
        result = LyricsClient(opener=opener).lookup({"title":"Song","artist":"Artist","album":"Record","duration_ms":120000})
        self.assertTrue(result["synced"])
        self.assertIn("/api/get?", calls[0]); self.assertIn("/api/search?", calls[1])

    def test_invalid_json_is_rejected(self):
        class Bad(Response):
            headers = {"Content-Type":"application/json"}
            def read(self, size): return b"not-json"
        with self.assertRaises(json.JSONDecodeError):
            LyricsClient(opener=lambda *a, **k: Bad({}))._get("get", {})

    def test_timeout_propagates(self):
        with self.assertRaises(TimeoutError):
            LyricsClient(opener=lambda *a, **k: (_ for _ in ()).throw(TimeoutError()))._get("get", {})

    def test_rate_limit_retries_after_header(self):
        responses = [urllib.error.HTTPError("https://lrclib.net", 429, "rate", {"Retry-After":"0"}, None), Response({"ok":True})]
        client = LyricsClient(opener=lambda *a, **k: responses.pop(0))
        with patch("lyrics.lrclib.time.sleep"):
            self.assertEqual(client._get("search", {}), {"ok":True})


if __name__ == "__main__": unittest.main()
