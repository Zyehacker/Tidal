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

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.BiConsumer;

public final class NowPlayingBridge implements AutoCloseable {
    private static final Logger LOGGER = LoggerFactory.getLogger("Tidal");
    private static final int MAX_LINE_LENGTH = 3 * 1024 * 1024;
    private static final List<String> COMMANDS = List.of("playpause", "next", "prev");
    private final Path configDirectory;
    private final Consumer<NowPlayingTrack> trackConsumer;
    private final BiConsumer<String, SyncedLyrics> lyricsConsumer;
    private final ArrayBlockingQueue<String> commands = new ArrayBlockingQueue<>(32);
    private final Object lifecycleLock = new Object();
    private volatile Process process;
    private volatile Thread supervisor;
    private volatile boolean enabled;
    private volatile boolean closed;
    private volatile NowPlayingTrack track = NowPlayingTrack.empty();

    public NowPlayingBridge(Path configDirectory, Consumer<NowPlayingTrack> trackConsumer,
                            BiConsumer<String, SyncedLyrics> lyricsConsumer) {
        this.configDirectory = configDirectory.resolve("tidal").resolve("now-playing");
        this.trackConsumer = trackConsumer;
        this.lyricsConsumer = lyricsConsumer;
    }

    public static boolean isSupported() {
        return NowPlayingPlatform.supported();
    }

    public static boolean isValidCommand(String command) {
        if (command == null) return false;
        if (command.equals("shutdown") || command.equals("refresh")
                || command.equals("module:on") || command.equals("module:off")) return true;
        if (COMMANDS.contains(command)) return true;
        if (!command.startsWith("seek:")) return false;
        String milliseconds = command.substring("seek:".length());
        if (milliseconds.isEmpty() || milliseconds.length() > 9) return false;
        for (int i = 0; i < milliseconds.length(); i++) {
            if (milliseconds.charAt(i) < '0' || milliseconds.charAt(i) > '9') return false;
        }
        try {
            return Long.parseLong(milliseconds) <= NowPlayingTrack.MAX_DURATION_MS;
        } catch (NumberFormatException exception) {
            return false;
        }
    }

    public NowPlayingTrack track() {
        return track;
    }

    public void start() {
        synchronized (lifecycleLock) {
            if (closed || !isSupported()) return;
            enabled = true;
            if (supervisor != null && supervisor.isAlive()) return;
            commands.offer("module:on");
            supervisor = new Thread(this::supervise, "Tidal-NowPlaying");
            supervisor.setDaemon(true);
            supervisor.start();
        }
    }

    public void stop() {
        synchronized (lifecycleLock) {
            enabled = false;
            commands.clear();
            Process active = process;
            process = null;
            if (active != null && active.isAlive()) commands.offer("shutdown");
            Thread worker = supervisor;
            if (worker != null) worker.interrupt();
        }
        publish(NowPlayingTrack.empty());
    }

    @Override
    public void close() {
        synchronized (lifecycleLock) {
            closed = true;
        }
        stop();
    }

    public boolean send(String command) {
        if (!(isValidCommand(command) || "refresh".equals(command)) || !enabled) return false;
        Process active = process;
        return active != null && active.isAlive() && commands.offer(command);
    }

    private void supervise() {
        long restartDelayMs = 1000;
        int failures = 0;
        while (enabled && !closed) {
            Process launched = null;
            long startedAt = System.nanoTime();
            try {
                launched = processBuilder().start();
                process = launched;
                drainDiagnostics(launched);
                startCommandWriter(launched);
                boolean invalidLineLogged = false;
                boolean ready = false;
                try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                        launched.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while (enabled && !closed && (line = readBoundedLine(reader)) != null) {
                        try {
                            JsonObject message = JsonParser.parseString(line).getAsJsonObject();
                            if (message.get("version").getAsInt() != 1) throw new IllegalArgumentException("Unsupported media protocol version");
                            String type = message.get("type").getAsString();
                            if ("ready".equals(type)) { ready = message.get("protocol").getAsInt() == 1; continue; }
                            if (!ready) throw new IllegalArgumentException("Service sent data before ready handshake");
                            if ("track".equals(type)) {
                                currentTrackId = message.has("track_id") ? message.get("track_id").getAsString() : "";
                                currentLyricsRequestId = message.has("request_id") ? message.get("request_id").getAsLong() : 0;
                                NowPlayingTrack parsed = NowPlayingTrack.parse(line, System.currentTimeMillis(), track);
                                publish(parsed);
                            } else if ("lyrics".equals(type)) {
                                String id = message.get("track_id").getAsString();
                                long requestId = message.get("request_id").getAsLong();
                                JsonArray cues = message.getAsJsonArray("cues");
                                java.util.ArrayList<SyncedLyrics.Line> lines = new java.util.ArrayList<>();
                                for (var cue : cues) {
                                    JsonObject item = cue.getAsJsonObject();
                                    lines.add(new SyncedLyrics.Line(item.get("time_ms").getAsLong(), item.get("text").getAsString()));
                                }
                                if (id.equals(currentTrackId) && requestId == currentLyricsRequestId) {
                                    String plain = message.has("plain_text") ? message.get("plain_text").getAsString() : "";
                                    lyricsConsumer.accept(id, new SyncedLyrics(lines, plain));
                                }
                            } else if ("error".equals(type)) {
                                LOGGER.warn("Media service error: {}", message.get("code").getAsString());
                            }
                        } catch (RuntimeException exception) {
                            if (!invalidLineLogged) {
                                invalidLineLogged = true;
                                LOGGER.warn("Ignored invalid state from the Now Playing bridge",
                                        exception);
                            }
                        }
                    }
                }
                if (launched.isAlive()) launched.waitFor();
                if (System.nanoTime() - startedAt >= TimeUnit.MINUTES.toNanos(1)) {
                    restartDelayMs = 1000;
                    failures = 0;
                }
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                break;
            } catch (IOException | RuntimeException exception) {
                if (enabled && !closed) {
                    LOGGER.warn("Could not run the Now Playing bridge", exception);
                    failures++;
                }
            } finally {
                if (launched != null) {
                    if (launched.isAlive()) {
                        launched.destroy();
                        try {
                            if (!launched.waitFor(1500, TimeUnit.MILLISECONDS)) launched.destroyForcibly();
                        } catch (InterruptedException interrupted) {
                            Thread.currentThread().interrupt();
                            launched.destroyForcibly();
                        }
                    }
                    if (process == launched) process = null;
                }
                publish(NowPlayingTrack.empty());
                commands.clear();
            }
            if (!enabled || closed) break;
            if (failures >= 6) {
                LOGGER.error("Media sidecar stopped after {} failed starts; check the packaged runtime", failures);
                break;
            }
            try {
                Thread.sleep(restartDelayMs);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                break;
            }
            restartDelayMs = Math.min(30_000, restartDelayMs * 2);
        }
    }

    private void startCommandWriter(Process target) {
        Thread writerThread = new Thread(() -> {
            try (BufferedWriter writer = new BufferedWriter(new java.io.OutputStreamWriter(
                    target.getOutputStream(), StandardCharsets.UTF_8))) {
                while (target.isAlive()) {
                    String command = commands.poll(250, TimeUnit.MILLISECONDS);
                    if (command == null) continue;
                    if (!isValidCommand(command)) continue;
                    if ("shutdown".equals(command)) writer.write("{\"version\":1,\"type\":\"shutdown\"}");
                    else if ("refresh".equals(command)) writer.write("{\"version\":1,\"type\":\"refresh\"}");
                    else if (command.startsWith("module:")) writer.write("{\"version\":1,\"type\":\"module\",\"enabled\":" + command.endsWith("on") + "}");
                    else writer.write("{\"version\":1,\"type\":\"command\",\"command\":\"" + command + "\"}");
                    writer.newLine();
                    writer.flush();
                }
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
            } catch (IOException exception) {
                if (enabled && target.isAlive()) {
                    LOGGER.debug("Could not send a Now Playing control command", exception);
                }
            }
        }, "Tidal-NowPlayingCommands");
        writerThread.setDaemon(true);
        writerThread.start();
    }

    private volatile String currentTrackId = "";
    private volatile long currentLyricsRequestId;

    private ProcessBuilder processBuilder() throws IOException {
        String os = NowPlayingPlatform.isWindows() ? "windows" : NowPlayingPlatform.isLinux() ? "linux" : "unsupported";
        String resource = "/assets/tidal/bridges/" + os + "/x86_64/tidal-media-service" + (NowPlayingPlatform.isWindows() ? ".exe" : "");
        Path executable = extractExecutable(resource);
        return new ProcessBuilder(executable.toString()).redirectErrorStream(false);
    }

    private Path extractExecutable(String resource) throws IOException {
        String name = resource.substring(resource.lastIndexOf('/') + 1);
        byte[] bundled;
        try (var input = NowPlayingBridge.class.getResourceAsStream(resource)) {
            if (input == null) throw new IOException("Packaged media sidecar is missing for " + resource);
            bundled = input.readAllBytes();
        }
        return extractExecutable(configDirectory.resolve("runtime-v1"), name, bundled,
                NowPlayingPlatform.isLinux());
    }

    static Path extractExecutable(Path runtimeDirectory, String name, byte[] bundled,
                                  boolean makeExecutable) throws IOException {
        Files.createDirectories(runtimeDirectory);
        String version = contentHash(bundled);
        Path destination = runtimeDirectory.resolve(version + "-" + name);
        if (Files.exists(destination)) return verifyExtracted(destination, bundled);

        Path temporary = Files.createTempFile(runtimeDirectory, version + "-", ".tmp");
        try {
            Files.write(temporary, bundled);
            if (makeExecutable && !temporary.toFile().setExecutable(true, true)) {
                throw new IOException("Could not mark extracted media sidecar executable");
            }
            try {
                try {
                    Files.move(temporary, destination, StandardCopyOption.ATOMIC_MOVE);
                } catch (AtomicMoveNotSupportedException exception) {
                    Files.move(temporary, destination);
                }
            } catch (FileAlreadyExistsException exception) {
                return verifyExtracted(destination, bundled);
            }
            return destination;
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private static Path verifyExtracted(Path executable, byte[] bundled) throws IOException {
        if (!Files.isRegularFile(executable)
                || !Arrays.equals(Files.readAllBytes(executable), bundled)) {
            throw new IOException("Existing media sidecar does not match its content hash");
        }
        return executable;
    }

    private static String contentHash(byte[] contents) throws IOException {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(contents));
        } catch (NoSuchAlgorithmException exception) {
            throw new IOException("SHA-256 is unavailable for media sidecar extraction", exception);
        }
    }

    private static void drainDiagnostics(Process target) {
        Thread diagnosticThread = new Thread(() -> {
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                    target.getErrorStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = readBoundedLine(reader)) != null) {
                    if (!line.isBlank()) {
                        LOGGER.warn("Now Playing bridge diagnostic: {}",
                                line.length() > 256 ? line.substring(0, 256) : line);
                    }
                }
            } catch (IOException exception) {
                if (target.isAlive()) {
                    LOGGER.debug("Could not read Now Playing bridge diagnostics", exception);
                }
            }
        }, "Tidal-NowPlayingDiagnostics");
        diagnosticThread.setDaemon(true);
        diagnosticThread.start();
    }

    private void publish(NowPlayingTrack updated) {
        track = updated;
        trackConsumer.accept(updated);
    }

    private static String readBoundedLine(BufferedReader reader) throws IOException {
        StringBuilder line = new StringBuilder();
        boolean exceeded = false;
        int next;
        while ((next = reader.read()) != -1) {
            if (next == '\n') return exceeded ? "" : line.toString();
            if (next == '\r') continue;
            if (line.length() < MAX_LINE_LENGTH) line.append((char) next);
            else exceeded = true;
        }
        return line.isEmpty() && !exceeded ? null : exceeded ? "" : line.toString();
    }
}
