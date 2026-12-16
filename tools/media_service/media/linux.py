"""Spotify-only MPRIS polling adapter."""
import asyncio
import logging

LOG = logging.getLogger(__name__)


async def poll():
    try:
        from dbus_next.aio import MessageBus
        from dbus_next import BusType
        bus = await MessageBus(bus_type=BusType.SESSION).connect()
    except Exception as exc:
        LOG.debug("MPRIS unavailable: %s", exc)
        yield None
        return
    while True:
        try:
            names = await bus.call(__import__('dbus_next').Message(destination='org.freedesktop.DBus', path='/org/freedesktop/DBus', interface='org.freedesktop.DBus', member='ListNames'))
            spotify = next((n for n in names.body[0] if n == 'org.mpris.MediaPlayer2.spotify'), None)
            if not spotify: yield None
            else:
                introspection = await bus.introspect(spotify, '/org/mpris/MediaPlayer2')
                obj = bus.get_proxy_object(spotify, '/org/mpris/MediaPlayer2', introspection)
                props = obj.get_interface('org.freedesktop.DBus.Properties')
                player = obj.get_interface('org.mpris.MediaPlayer2.Player')
                metadata = (await props.call_get('org.mpris.MediaPlayer2.Player','Metadata')).value
                status = (await props.call_get('org.mpris.MediaPlayer2.Player','PlaybackStatus')).value
                position = await props.call_get('org.mpris.MediaPlayer2.Player','Position')
                yield {"player":"spotify","title":metadata.get('xesam:title',{}).value or "","artist":', '.join(metadata.get('xesam:artist',{}).value or []),"album":metadata.get('xesam:album',{}).value or "","duration_ms":max(0,metadata.get('mpris:length',{}).value//1000),"position_ms":max(0,position.value//1000),"status":status.upper()}
        except Exception as exc: LOG.debug("MPRIS poll failed: %s", exc)
        await asyncio.sleep(1)
