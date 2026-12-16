"""Spotify-only GSMTC adapter. Import is deferred on unsupported hosts."""
import asyncio
import logging

LOG = logging.getLogger(__name__)
SPOTIFY_IDS = {"spotify.exe", "spotify", "spotifyab.spotifymusic_1.0.0.0_xxxxx!spotify"}

def is_spotify_source(source: str) -> bool:
    normalized = source.strip().lower()
    return normalized in SPOTIFY_IDS or (
        normalized.startswith("spotifyab.spotifymusic_") and normalized.endswith("!spotify")
    )


async def list_sources():
    from winrt.windows.media.control import GlobalSystemMediaTransportControlsSessionManager
    manager = await GlobalSystemMediaTransportControlsSessionManager.request_async()
    return [str(session.source_app_user_model_id) for session in manager.get_sessions()]


async def sessions():
    from winrt.windows.media.control import GlobalSystemMediaTransportControlsSessionManager
    manager = await GlobalSystemMediaTransportControlsSessionManager.request_async()
    for session in manager.get_sessions():
        source = str(session.source_app_user_model_id).strip().lower()
        LOG.debug("GSMTC source identifier: %s", source)
        if not is_spotify_source(source):
            continue
        props = await session.try_get_media_properties_async()
        playback = session.get_playback_info().playback_status
        timeline = session.get_timeline_properties()
        yield {"player":"spotify", "title":props.title or "", "artist":props.artist or "", "album":props.album_title or "", "duration_ms":max(0, int((timeline.end_time - timeline.start_time).total_seconds()*1000)), "position_ms":max(0,int(timeline.position.total_seconds()*1000)), "status":"PLAYING" if str(playback).endswith("PLAYING") else "PAUSED"}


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
