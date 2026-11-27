package cc.tidal.tidal;

import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import org.slf4j.Logger;

import java.io.EOFException;
import java.io.IOException;
import java.net.StandardProtocolFamily;
import java.net.UnixDomainSocketAddress;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

final class TidalDiscordPresence {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String APPLICATION_ID = "1575909372620447764";
    private static final long UPDATE_INTERVAL_MILLIS = 2500;
    private static final int MAX_PACKET_SIZE = 1024 * 1024;
    private static volatile boolean enabled;
    private static volatile boolean clientReady;
    private static volatile Activity desired = new Activity(
            "Playing Minecraft", "With Tidal", null, 0);
    private static volatile Connection connection;
    private static volatile Activity published;
    private static volatile ScheduledExecutorService worker;
    private static volatile long lastConnectionLogNanos;
    private static String sessionKey;
    private static long sessionStartedAt;

    private TidalDiscordPresence() {}

    static synchronized void start(boolean isEnabled) {
        enabled = isEnabled;
        if (worker != null) return;
        worker = Executors.newSingleThreadScheduledExecutor(task -> {
            Thread thread = new Thread(task, "Tidal Discord Presence");
            thread.setDaemon(true);
            return thread;
        });
        worker.scheduleWithFixedDelay(TidalDiscordPresence::publish, 0,
                UPDATE_INTERVAL_MILLIS, TimeUnit.MILLISECONDS);
    }

    static void update(Minecraft client) {
        if (client == null) return;

        String state = "With Tidal";
        String nextSessionKey = null;
        if (client.level != null) {
            if (client.isLocalServer()) {
                state = "Singleplayer • With Tidal";
                nextSessionKey = "singleplayer";
            } else if (client.getConnection() != null) {
                String address = client.getCurrentServer() == null
                        ? null : serverAddress(client.getCurrentServer().ip);
                if (address == null) {
                    state = "Multiplayer • With Tidal";
                    nextSessionKey = "multiplayer";
                } else {
                    state = address + " • With Tidal";
                    nextSessionKey = "multiplayer:" + address;
                }
            }
        }

        long startTimestamp = 0;
        synchronized (TidalDiscordPresence.class) {
            if (nextSessionKey == null) {
                sessionKey = null;
                sessionStartedAt = 0;
            } else if (!nextSessionKey.equals(sessionKey)) {
                sessionKey = nextSessionKey;
                sessionStartedAt = System.currentTimeMillis() / 1000;
            }
            if (nextSessionKey != null) startTimestamp = sessionStartedAt;
            desired = new Activity("Playing Minecraft", state,
                    nextSessionKey, startTimestamp);
        }
    }

    static void clientStarted(Minecraft client) {
        update(client);
        clientReady = true;
    }

    static void disconnected() {
        synchronized (TidalDiscordPresence.class) {
            sessionKey = null;
            sessionStartedAt = 0;
            desired = new Activity("Playing Minecraft", "With Tidal", null, 0);
        }
    }

    static void setEnabled(boolean isEnabled) {
        enabled = isEnabled;
        ScheduledExecutorService currentWorker = worker;
        if (currentWorker == null) return;
        currentWorker.execute(() -> {
            if (enabled) {
                publish();
            } else {
                disconnect(true);
            }
        });
    }

    static synchronized void close() {
        enabled = false;
        clientReady = false;
        ScheduledExecutorService currentWorker = worker;
        worker = null;
        if (currentWorker != null) {
            currentWorker.execute(() -> {
                disconnect(true);
                currentWorker.shutdown();
            });
        }
    }

    private static void publish() {
        if (!enabled || !clientReady) {
            disconnect(true);
            return;
        }

        Connection current = connection;
        if (current == null || !current.isOpen()) {
            if (current != null) disconnect(false);
            try {
                current = Connection.connect();
                connection = current;
                published = null;
                current.startReader();
            } catch (IOException | RuntimeException exception) {
                long now = System.nanoTime();
                if (now - lastConnectionLogNanos > TimeUnit.SECONDS.toNanos(30)) {
                    LOGGER.debug("Discord IPC is unavailable", exception);
                    lastConnectionLogNanos = now;
                }
                return;
            }
        }

        Activity activity = desired;
        if (activity.equals(published)) return;
        try {
            current.sendActivity(activity);
            published = activity;
        } catch (IOException | RuntimeException exception) {
            LOGGER.debug("Discord IPC connection was lost", exception);
            disconnect(false);
        }
    }

    private static void disconnect(boolean clear) {
        Connection old = connection;
        connection = null;
        published = null;
        if (old == null) return;
        if (clear && old.isOpen()) {
            try {
                old.clearActivity();
            } catch (IOException | RuntimeException exception) {
                LOGGER.debug("Could not clear Discord activity", exception);
            }
        }
        old.close();
    }

    private static String serverAddress(String rawAddress) {
        if (rawAddress == null) return null;
        String address = rawAddress.trim();
        return address.isEmpty() ? null : address;
    }

    private record Activity(String details, String state, String sessionKey,
                            long startTimestamp) {
        private JsonObject toJson() {
            JsonObject activity = new JsonObject();
            activity.addProperty("type", 0);
            activity.addProperty("details", details);
            activity.addProperty("state", state);
            JsonObject assets = new JsonObject();
            assets.addProperty("large_image", "icon");
            assets.addProperty("large_text", "Tidal");
            activity.add("assets", assets);
            if (startTimestamp > 0) {
                JsonObject timestamps = new JsonObject();
                timestamps.addProperty("start", startTimestamp);
                activity.add("timestamps", timestamps);
            }
            activity.addProperty("instance", false);
            return activity;
        }
    }

    private interface DuplexChannel extends AutoCloseable {
        int read(ByteBuffer buffer) throws IOException;
        int write(ByteBuffer buffer) throws IOException;
        boolean isOpen();
        @Override
        void close() throws IOException;
    }

    private record Packet(int opcode, byte[] payload) {}

    private static final class Connection {
        private final DuplexChannel channel;
        private volatile boolean open = true;

        private Connection(DuplexChannel channel) {
            this.channel = channel;
        }

        private static Connection connect() throws IOException {
            IOException lastFailure = new IOException("No Discord IPC socket found");
            for (Path path : ipcPaths()) {
                DuplexChannel channel = null;
                try {
                    channel = openChannel(path);
                    Connection candidate = new Connection(channel);
                    JsonObject handshake = new JsonObject();
                    handshake.addProperty("v", 1);
                    handshake.addProperty("client_id", APPLICATION_ID);
                    candidate.sendPacket(0, handshake.toString());
                    Packet response = candidate.readPacket();
                    JsonObject ready = JsonParser.parseString(
                            new String(response.payload(), StandardCharsets.UTF_8))
                            .getAsJsonObject();
                    if (response.opcode() != 1 || !ready.has("evt")
                            || !"READY".equals(ready.get("evt").getAsString())) {
                        throw new IOException("Discord IPC handshake was rejected");
                    }
                    return candidate;
                } catch (IOException | RuntimeException exception) {
                    if (channel != null) {
                        try {
                            channel.close();
                        } catch (IOException ignored) {
                            // The connection attempt has already failed.
                        }
                    }
                    lastFailure = exception instanceof IOException ioException
                            ? ioException : new IOException("Invalid Discord IPC response",
                                    exception);
                }
            }
            throw lastFailure;
        }

        private void startReader() {
            Thread reader = new Thread(() -> {
                try {
                    while (open) {
                        Packet packet = readPacket();
                        if (packet.opcode() == 2) break;
                    }
                } catch (IOException | RuntimeException exception) {
                    // Closing Discord's IPC pipe is a normal disconnect.
                } finally {
                    close();
                    if (connection == this) {
                        connection = null;
                        published = null;
                    }
                }
            }, "Tidal Discord IPC Reader");
            reader.setDaemon(true);
            reader.start();
        }

        private synchronized void sendActivity(Activity activity) throws IOException {
            JsonObject command = commandEnvelope();
            JsonObject args = new JsonObject();
            args.addProperty("pid", ProcessHandle.current().pid());
            args.add("activity", activity.toJson());
            command.add("args", args);
            command.addProperty("nonce", UUID.randomUUID().toString());
            sendPacket(1, command.toString());
        }

        private synchronized void clearActivity() throws IOException {
            JsonObject command = commandEnvelope();
            JsonObject args = new JsonObject();
            args.addProperty("pid", ProcessHandle.current().pid());
            args.add("activity", JsonNull.INSTANCE);
            command.add("args", args);
            command.addProperty("nonce", UUID.randomUUID().toString());
            sendPacket(1, command.toString());
        }

        private static JsonObject commandEnvelope() {
            JsonObject command = new JsonObject();
            command.addProperty("cmd", "SET_ACTIVITY");
            return command;
        }

        private synchronized void sendPacket(int opcode, String json) throws IOException {
            byte[] payload = json.getBytes(StandardCharsets.UTF_8);
            ByteBuffer packet = ByteBuffer.allocate(8 + payload.length)
                    .order(ByteOrder.LITTLE_ENDIAN);
            packet.putInt(opcode).putInt(payload.length).put(payload).flip();
            while (packet.hasRemaining()) {
                if (channel.write(packet) < 0) throw new EOFException();
            }
        }

        private Packet readPacket() throws IOException {
            ByteBuffer header = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN);
            readFully(header);
            header.flip();
            int opcode = header.getInt();
            int size = header.getInt();
            if (size < 0 || size > MAX_PACKET_SIZE) {
                throw new IOException("Invalid Discord IPC packet size");
            }
            ByteBuffer payload = ByteBuffer.allocate(size);
            readFully(payload);
            return new Packet(opcode, payload.array());
        }

        private void readFully(ByteBuffer buffer) throws IOException {
            while (buffer.hasRemaining()) {
                int count = channel.read(buffer);
                if (count < 0) throw new EOFException();
            }
        }

        private boolean isOpen() {
            return open && channel.isOpen();
        }

        private void close() {
            if (!open) return;
            open = false;
            try {
                channel.close();
            } catch (IOException ignored) {
                // Closing an IPC channel is best-effort.
            }
        }
    }

    private static List<Path> ipcPaths() {
        LinkedHashSet<Path> paths = new LinkedHashSet<>();
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (os.contains("win")) {
            for (int i = 0; i < 10; i++) {
                paths.add(Path.of("\\\\?\\pipe\\discord-ipc-" + i));
                paths.add(Path.of("\\\\.\\pipe\\discord-ipc-" + i));
            }
        } else {
            addSocketPaths(paths, System.getenv("XDG_RUNTIME_DIR"));
            addSocketPaths(paths, System.getenv("TMPDIR"));
            addSocketPaths(paths, System.getProperty("java.io.tmpdir"));
            addSocketPaths(paths, "/tmp");
            if (os.contains("linux")) {
                try {
                    Object uid = java.nio.file.Files.getAttribute(
                            Path.of(System.getProperty("user.home")), "unix:uid");
                    addSocketPaths(paths, "/run/user/" + uid);
                } catch (IOException | UnsupportedOperationException
                         | IllegalArgumentException ignored) {
                    // Other candidate locations are still checked.
                }
                addSocketPaths(paths, Path.of(System.getProperty("user.home"),
                        ".var", "app", "com.discordapp.Discord").toString());
            }
        }
        return new ArrayList<>(paths);
    }

    private static void addSocketPaths(LinkedHashSet<Path> paths, String directory) {
        if (directory == null || directory.isBlank()) return;
        for (int i = 0; i < 10; i++) {
            paths.add(Path.of(directory, "discord-ipc-" + i));
        }
    }

    private static DuplexChannel openChannel(Path path) throws IOException {
        if (System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win")) {
            FileChannel file = FileChannel.open(path, StandardOpenOption.READ,
                    StandardOpenOption.WRITE);
            return new DuplexChannel() {
                @Override public int read(ByteBuffer buffer) throws IOException {
                    return file.read(buffer);
                }
                @Override public int write(ByteBuffer buffer) throws IOException {
                    return file.write(buffer);
                }
                @Override public boolean isOpen() { return file.isOpen(); }
                @Override public void close() throws IOException { file.close(); }
            };
        }

        SocketChannel socket = SocketChannel.open(StandardProtocolFamily.UNIX);
        socket.configureBlocking(true);
        socket.connect(UnixDomainSocketAddress.of(path));
        return new DuplexChannel() {
            @Override public int read(ByteBuffer buffer) throws IOException {
                return socket.read(buffer);
            }
            @Override public int write(ByteBuffer buffer) throws IOException {
                return socket.write(buffer);
            }
            @Override public boolean isOpen() { return socket.isOpen(); }
            @Override public void close() throws IOException { socket.close(); }
        };
    }
}
