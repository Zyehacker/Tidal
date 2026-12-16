/*
 * tidal — proprietary source-viewing license
 * maintained by graphine studios
 * see LICENSE and CREDITS.md for licensing and attribution.
 *
 * provided here for inspection only.
 * this notice does not claim ownership of other contributors' material.
 * no general permission is granted by graphine studios to reuse, copy,
 * modify, redistribute or create derivative works from this file.
 */

package cc.tidal.tidal;

import com.google.gson.JsonObject;
import org.freedesktop.dbus.annotations.DBusInterfaceName;
import org.freedesktop.dbus.connections.impl.DBusConnection;
import org.freedesktop.dbus.connections.impl.DBusConnectionBuilder;
import org.freedesktop.dbus.exceptions.DBusException;
import org.freedesktop.dbus.interfaces.DBusInterface;
import org.freedesktop.dbus.interfaces.Properties;
import org.freedesktop.dbus.types.Variant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

final class NowPlayingLinuxBridge implements AutoCloseable {
    private static final Logger LOGGER = LoggerFactory.getLogger("Tidal");
    private static final String PLAYER_PREFIX = "org.mpris.MediaPlayer2.";
    private static final String PLAYER_PATH = "/org/mpris/MediaPlayer2";
    private static final String PLAYER_INTERFACE = "org.mpris.MediaPlayer2.Player";
    private static final String MAX_ART_BYTES = "2097152";

    @DBusInterfaceName(PLAYER_INTERFACE)
    public interface Player extends DBusInterface {
        void PlayPause();
        void Next();
        void Previous();
    }

    private final Consumer<NowPlayingTrack> trackConsumer;
    private final ArrayBlockingQueue<String> commands = new ArrayBlockingQueue<>(32);
    private volatile boolean running;
    private volatile Thread worker;
    private volatile DBusConnection connection;
    private volatile String activePlayer;
    private NowPlayingTrack previous = NowPlayingTrack.empty();

    NowPlayingLinuxBridge(Consumer<NowPlayingTrack> trackConsumer) {
        this.trackConsumer = trackConsumer;
    }

    synchronized void start() {
        if (running) return;
        running = true;
        worker = new Thread(this::poll, "Tidal-MPRIS");
        worker.setDaemon(true);
        worker.start();
    }

    boolean send(String command) {
        return running && NowPlayingBridge.isValidCommand(command) && commands.offer(command);
    }

    @Override
    public void close() {
        running = false;
        Thread current = worker;
        if (current != null) current.interrupt();
        commands.clear();
    }

    private void poll() {
        try {
            while (running) {
                try {
                    if (connection == null || !connection.isConnected()) {
                        connection = DBusConnectionBuilder.forSessionBus().build();
                    }
                    previous = readTrack();
                    trackConsumer.accept(previous);
                    drainCommands();
                } catch (DBusException | IOException | RuntimeException exception) {
                    closeConnection();
                    previous = NowPlayingTrack.empty();
                    activePlayer = null;
                    trackConsumer.accept(previous);
                    LOGGER.debug("Could not read the Linux media session", exception);
                }
                if (!running) break;
                TimeUnit.SECONDS.sleep(1);
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        } finally {
            closeConnection();
            trackConsumer.accept(NowPlayingTrack.empty());
        }
    }

    private NowPlayingTrack readTrack() throws DBusException, IOException {
        List<String> services = java.util.Arrays.stream(connection.getNames())
                .filter(name -> name.startsWith(PLAYER_PREFIX))
                .limit(32)
                .toList();
        NowPlayingTrack pausedCandidate = NowPlayingTrack.empty();
        String pausedService = null;
        for (String service : services) {
            String app = service.substring(PLAYER_PREFIX.length());
            if (!NowPlayingTrack.isSpotifyApplication(app)) continue;
            try {
                Properties properties = connection.getRemoteObject(
                        service, PLAYER_PATH, Properties.class);
                Map<String, Variant<?>> state = properties.GetAll(PLAYER_INTERFACE);
                Object metadataValue = unwrapped(state.get("Metadata"));
                if (!(metadataValue instanceof Map<?, ?> metadata)) continue;
                String title = text(metadata, "xesam:title");
                if (title.isBlank()) continue;
                String artist = artists(metadata);
                String album = text(metadata, "xesam:album");
                String status = string(unwrapped(state.get("PlaybackStatus")));
                long position = milliseconds(unwrapped(state.get("Position")));
                long duration = milliseconds(value(metadata, "mpris:length"));
                String art = text(metadata, "mpris:artUrl");
                JsonObject json = new JsonObject();
                json.addProperty("title", title);
                json.addProperty("artist", artist);
                json.addProperty("album", album);
                json.addProperty("app", app);
                json.addProperty("playing", "Playing".equalsIgnoreCase(status));
                json.addProperty("position_ms", position);
                json.addProperty("duration_ms", duration);
                if (!previous.sameMedia(NowPlayingTrack.parse(
                        json.toString(), System.currentTimeMillis(), previous))) {
                    byte[] artwork = readArtwork(art);
                    if (artwork.length > 0) {
                        json.addProperty("art", Base64.getEncoder().encodeToString(artwork));
                    }
                }

                NowPlayingTrack candidate = NowPlayingTrack.parse(
                        json.toString(), System.currentTimeMillis(), previous);
                if (candidate.playing()) {
                    activePlayer = service;
                    return candidate;
                }
                if ("Paused".equalsIgnoreCase(status) && !pausedCandidate.hasTrack()) {
                    pausedCandidate = candidate;
                    pausedService = service;
                }
            } catch (DBusException | RuntimeException exception) {
                LOGGER.debug("Ignored unavailable MPRIS player {}", service, exception);
            }
        }
        activePlayer = pausedService;
        return pausedCandidate;
    }

    private void drainCommands() {
        String command;
        while ((command = commands.poll()) != null) {
            String service = activePlayer;
            if (service == null || !running) continue;
            try {
                Player player = connection.getRemoteObject(service, PLAYER_PATH, Player.class);
                switch (command) {
                    case "playpause" -> player.PlayPause();
                    case "next" -> player.Next();
                    case "prev" -> player.Previous();
                    default -> { }
                }
            } catch (DBusException | RuntimeException exception) {
                LOGGER.debug("Could not send a Linux media control command", exception);
            }
        }
    }

    private static Object value(Map<?, ?> values, String key) {
        return unwrapped(values.get(key));
    }

    private static Object unwrapped(Object value) {
        return value instanceof Variant<?> variant ? variant.getValue() : value;
    }

    private static String text(Map<?, ?> metadata, String key) {
        return string(value(metadata, key));
    }

    private static String string(Object value) {
        return value instanceof String text ? text : "";
    }

    private static String artists(Map<?, ?> metadata) {
        Object value = value(metadata, "xesam:artist");
        if (value instanceof List<?> list) {
            return list.stream().filter(String.class::isInstance)
                    .map(String.class::cast).collect(java.util.stream.Collectors.joining(", "));
        }
        return string(value);
    }

    private static long milliseconds(Object value) {
        if (!(value instanceof Number number)) return 0;
        long microseconds = number.longValue();
        if (microseconds <= 0) return 0;
        return Math.min(NowPlayingTrack.MAX_DURATION_MS, microseconds / 1000);
    }

    private static byte[] readArtwork(String value) {
        if (value == null || value.isBlank()) return new byte[0];
        try {
            URI uri = URI.create(value);
            if (!"file".equalsIgnoreCase(uri.getScheme())
                    || (uri.getAuthority() != null && !uri.getAuthority().isBlank()
                    && !"localhost".equalsIgnoreCase(uri.getAuthority()))) {
                return new byte[0];
            }
            Path file = Path.of(uri);
            long size = Files.size(file);
            if (size <= 0 || size > Long.parseLong(MAX_ART_BYTES)) return new byte[0];
            return Files.readAllBytes(file);
        } catch (IOException | IllegalArgumentException | SecurityException exception) {
            LOGGER.debug("Could not read local MPRIS artwork", exception);
            return new byte[0];
        }
    }

    private void closeConnection() {
        DBusConnection current = connection;
        connection = null;
        if (current != null && current.isConnected()) {
            try {
                current.disconnect();
            } catch (RuntimeException exception) {
                LOGGER.debug("Could not disconnect from the Linux session bus", exception);
            }
        }
    }
}
