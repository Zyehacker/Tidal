"""Windows GSMTC adapter. Spotify metadata is exposed; other sources are status-only."""
import asyncio
import base64
import logging

LOG = logging.getLogger(__name__)
MAX_ART_BYTES = 2 * 1024 * 1024
PLAYBACK_STATUS_BY_VALUE = {4: "PLAYING", 5: "PAUSED"}


def playback_status_name(value) -> str:
    name = getattr(value, "name", None)
    if name:
        return str(name).upper()
    if isinstance(value, str):
        normalized = value.strip().upper()
        if normalized in {"PLAYING", "PAUSED"}:
            return normalized
        if normalized.isdecimal():
            return PLAYBACK_STATUS_BY_VALUE.get(int(normalized), "")
        return ""
    try:
        return PLAYBACK_STATUS_BY_VALUE.get(int(value), "")
    except (TypeError, ValueError):
        return ""

def is_spotify_source(source: str) -> bool:
    normalized = source.strip().lower()
    return normalized in {"spotify.exe", "spotify"} or (
        normalized.startswith("spotifyab.spotifymusic_") and normalized.endswith("!spotify")
    )


async def list_sources():
    from winrt.windows.media.control import GlobalSystemMediaTransportControlsSessionManager
    manager = await GlobalSystemMediaTransportControlsSessionManager.request_async()
    return [str(session.source_app_user_model_id) for session in manager.get_sessions()]


async def sessions():
    from winrt.windows.media.control import GlobalSystemMediaTransportControlsSessionManager
    manager = await GlobalSystemMediaTransportControlsSessionManager.request_async()
    paused_spotify = None
    paused_spotify_art = ""
    other_source = None
    for session in manager.get_sessions():
        source_id = str(session.source_app_user_model_id or "").strip()
        source = source_id.lower()
        LOG.debug("GSMTC source identifier: %s", source)
        try:
            playback = playback_status_name(
                session.get_playback_info().playback_status)
            if playback not in {"PLAYING", "PAUSED"}:
                continue
            properties = await session.try_get_media_properties_async()
            if not properties.title:
                continue
            if not is_spotify_source(source):
                if other_source is None:
                    other_source = {
                        "player": "unsupported",
                        "app": source_id,
                        "title": "Unsupported source",
                        "artist": "",
                        "album": "",
                        "duration_ms": 0,
                        "position_ms": 0,
                        "playing": playback == "PLAYING",
                    }
                continue
            timeline = session.get_timeline_properties()
            duration = max(0, int(
                (timeline.end_time - timeline.start_time).total_seconds() * 1000))
            position = max(0, int(timeline.position.total_seconds() * 1000))
            if duration:
                position = min(position, duration)
            track = {
                "player": "spotify",
                "app": source_id,
                "title": properties.title or "",
                "artist": properties.artist or "",
                "album": properties.album_title or "",
                "duration_ms": duration,
                "position_ms": position,
                "status": playback,
            }
            if playback == "PLAYING":
                track["art"] = await read_artwork(properties)
                yield track
                return
            if paused_spotify is None:
                paused_spotify = track
                paused_spotify_art = await read_artwork(properties)
        except Exception as exc:
            LOG.debug("GSMTC session unavailable: %s", exc)
    if other_source is not None:
        yield other_source
    elif paused_spotify is not None:
        paused_spotify["art"] = paused_spotify_art
        yield paused_spotify


async def read_artwork(properties) -> str:
    thumbnail = properties.thumbnail
    if thumbnail is None:
        return ""
    stream = None
    reader = None
    try:
        stream = await thumbnail.open_read_async()
        length = int(stream.size)
        if length <= 0 or length > MAX_ART_BYTES:
            return ""
        from winrt.windows.storage.streams import DataReader
        reader = DataReader(stream.get_input_stream_at(0))
        await reader.load_async(length)
        return base64.b64encode(reader.read_bytes(length)).decode("ascii")
    except Exception as exc:
        LOG.debug("Could not read Spotify album artwork: %s", exc)
        return ""
    finally:
        if reader is not None:
            reader.close()
        if stream is not None:
            stream.close()


async def poll():
    while True:
        found = False
        try:
            async for track in sessions():
                found = True
                yield track
        except Exception as exc:
            LOG.debug("GSMTC unavailable: %s", exc)
        if not found: yield None
        await asyncio.sleep(1.0)
