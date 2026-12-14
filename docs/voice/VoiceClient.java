package dev.cloudmc.voice;

import dev.cloudmc.Cloud;
import dev.cloudmc.Limyrx;
import dev.cloudmc.cosmetic.CapeBackend;
import dev.cloudmc.worldlan.WorldLanBackend;
import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.SocketTimeoutException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.SourceDataLine;
import javax.sound.sampled.TargetDataLine;
import javax.sound.sampled.DataLine.Info;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.class_1132;
import net.minecraft.class_1937;
import net.minecraft.class_2338;
import net.minecraft.class_243;
import net.minecraft.class_310;
import net.minecraft.class_3675;
import net.minecraft.class_3959;
import net.minecraft.class_3965;
import net.minecraft.class_634;
import net.minecraft.class_642;
import net.minecraft.class_742;
import net.minecraft.class_746;
import net.minecraft.class_239.class_240;
import net.minecraft.class_3959.class_242;
import net.minecraft.class_3959.class_3960;

@Environment(EnvType.CLIENT)
public final class VoiceClient {
   public static final String RELAY_HOST = "77.67.1.135";
   public static final int RELAY_PORT = 18200;
   private static final VoiceClient INSTANCE = new VoiceClient();
   private static final byte[] MAGIC = new byte[]{76, 88, 86, 49};
   private static final int C_JOIN = 1;
   private static final int C_AUDIO = 2;
   private static final int C_PING = 3;
   private static final int C_LEAVE = 4;
   private static final int C_STATE = 5;
   private static final int S_JOINED = 10;
   private static final int S_AUDIO = 11;
   private static final int S_ERROR = 12;
   private static final int S_PONG = 13;
   private static final int S_STATE = 14;
   private static final int SAMPLE_RATE = 16000;
   private static final int FRAME_MS = 20;
   private static final int FRAME_SAMPLES = 320;
   private static final int FRAME_BYTES = 640;
   private static final String DEBUG_VOICE = System.getProperty("limyrx.debug.voice", "");
   private static final boolean DEBUG_TRANSMIT = DEBUG_VOICE.contains("tx");
   private static final boolean DEBUG_RECEIVE = DEBUG_VOICE.contains("rx");
   private static final boolean DEBUG_LEVEL = DEBUG_VOICE.contains("level");
   private static final int MAX_PACKET = 1200;
   private static final int MAX_AUDIO_BYTES = 512;
   private static final int MAX_JITTER_FRAMES = 5;
   private volatile boolean enabled;
   private volatile boolean running;
   private volatile String room;
   private volatile String status = "Off";
   private volatile int token;
   private volatile boolean joined;
   private volatile long lastJoinSent;
   private volatile long lastPing;
   private volatile long lastPong;
   private volatile int memberCount;
   private volatile boolean micEnabled = true;
   private volatile boolean muted;
   private volatile boolean deafened;
   private volatile boolean pushToTalk = true;
   private volatile float inputGain = 1.0F;
   private volatile float outputGain = 1.0F;
   private volatile float range = 48.0F;
   private volatile boolean proximity = true;
   private volatile float gate = 0.0056F;
   private volatile float gateDb = -45.0F;
   private volatile int pttKey = 86;
   private volatile int muteKey = 77;
   private volatile int deafenKey = 78;
   private volatile boolean pttHeld;
   private volatile boolean localTalking;
   private volatile Map<UUID, VoiceClient.Audience> nearby = Map.of();
   private volatile Set<UUID> online = Set.of();
   private volatile float reverbMix = 0.0F;
   private volatile String roomPass = "";
   private volatile long passExpires;
   private volatile boolean passFetching;
   private volatile long lastPassTry;
   private final Map<UUID, VoiceClient.Speaker> speakers = new ConcurrentHashMap<>();
   private final Set<UUID> rxLogged = ConcurrentHashMap.newKeySet();
   private final Map<UUID, Long> lastHeardLog = new ConcurrentHashMap<>();
   private final Map<UUID, Integer> remoteFlags = new ConcurrentHashMap<>();
   private volatile UUID selfId;
   private volatile int sentFlags = -1;
   private final AtomicInteger sequence = new AtomicInteger();
   private long tonePhase;
   private boolean identified;
   private DatagramSocket socket;
   private InetAddress relayAddress;
   private Thread captureThread;
   private Thread receiveThread;
   private Thread playbackThread;
   private TargetDataLine micLine;
   private SourceDataLine outLine;
   private boolean lastMuteDown;
   private boolean lastDeafenDown;
   private boolean wasJoined;

   public static VoiceClient get() {
      return INSTANCE;
   }

   private VoiceClient() {
   }

   public void setEnabled(boolean var1) {
      this.enabled = var1;
      if (!var1) {
         this.stop();
         this.status = "Off";
      }
   }

   public boolean isEnabled() {
      return this.enabled;
   }

   public boolean isRunning() {
      return this.running;
   }

   public boolean isJoined() {
      return this.joined;
   }

   public String getStatus() {
      return this.status;
   }

   public String getRoom() {
      return this.room;
   }

   public int getMemberCount() {
      return this.memberCount;
   }

   public boolean isMuted() {
      return this.muted;
   }

   public boolean isDeafened() {
      return this.deafened;
   }

   public boolean isPushToTalk() {
      return this.pushToTalk;
   }

   public boolean isTalking() {
      return this.localTalking;
   }

   public boolean isPlayerMuted(UUID var1) {
      if (var1 == null) {
         return false;
      }

      if (var1.equals(this.selfId)) {
         return this.muted;
      }

      Integer var2 = this.remoteFlags.get(var1);
      return var2 != null && (var2 & 1) != 0;
   }

   public boolean isPlayerDeafened(UUID var1) {
      if (var1 == null) {
         return false;
      }

      if (var1.equals(this.selfId)) {
         return this.deafened;
      }

      Integer var2 = this.remoteFlags.get(var1);
      return var2 != null && (var2 & 2) != 0;
   }

   public boolean isPlayerTalking(UUID var1) {
      if (var1 == null) {
         return false;
      }

      if (var1.equals(this.selfId)) {
         return this.localTalking;
      }

      VoiceClient.Speaker var2 = this.speakers.get(var1);
      return var2 != null && System.currentTimeMillis() - var2.lastPacket <= 400L;
   }

   private int localFlags() {
      return (this.muted ? 1 : 0) | (this.deafened ? 2 : 0);
   }

   public List<String> activeSpeakers() {
      class_310 var1 = class_310.method_1551();
      if (var1.field_1687 == null) {
         return List.of();
      }

      ArrayList var2 = new ArrayList();
      long var3 = System.currentTimeMillis();

      for (VoiceClient.Speaker var6 : this.speakers.values()) {
         if (var3 - var6.lastPacket <= 400L) {
            class_742 var7 = findPlayer(var1, var6.id);
            var2.add(var7 != null ? var7.method_5477().getString() : var6.id.toString().substring(0, 8));
            if (var2.size() >= 4) {
               break;
            }
         }
      }

      return var2;
   }

   public void tick() {
      class_310 var1 = class_310.method_1551();
      boolean var2 = VoiceChatMod.isEnabled();
      if (var2 != this.enabled) {
         this.setEnabled(var2);
      }

      if (!this.enabled) {
         if (this.running) {
            this.stop();
         }
      } else {
         this.applySettings();
         if (var1.field_1724 != null) {
            this.selfId = var1.field_1724.method_5667();
            int var3 = this.localFlags();
            if (var3 != this.sentFlags) {
               this.sentFlags = var3;
               this.sendState(var3);
            }
         }

         if (var1.field_1724 != null && var1.field_1687 != null) {
            this.refreshAudience(var1);
            this.handleKeys(var1);
            this.pruneSpeakers();
            String var6 = currentRoom(var1);
            if (var6 == null) {
               if (this.running) {
                  this.stop();
               }

               this.status = "Singleplayer";
            } else {
               if (!this.running || !var6.equals(this.room)) {
                  this.stop();
                  this.start(var6);
               }

               if (this.running) {
                  this.ensurePass(var1);
                  long var4 = System.currentTimeMillis();
                  if (this.joined) {
                     if (var4 - this.lastPing > 5000L) {
                        this.sendPing();
                     }

                     if (var4 - this.lastPong > 20000L) {
                        this.joined = false;
                        this.status = "Reconnecting";
                     }
                  }

                  if (!this.joined && var4 - this.lastJoinSent > 2000L) {
                     this.sendJoin(var1);
                  }

                  if (this.joined && !this.wasJoined) {
                     this.wasJoined = true;
                     toast("Connected", this.memberCount <= 1 ? "Waiting for other Limyrx players" : this.memberCount + " in voice");
                  }

                  this.wasJoined = this.joined;
               }
            }
         } else {
            if (this.running) {
               this.stop();
            }

            this.status = "Singleplayer";
         }
      }
   }

   private void ensurePass(class_310 var1) {
      String var2 = this.room;
      if (var2 != null && var1.field_1724 != null) {
         long var3 = System.currentTimeMillis();
         if (!this.passFetching) {
            if (this.roomPass.isEmpty() || var3 >= this.passExpires - 60000L) {
               if (var3 - this.lastPassTry >= 15000L) {
                  this.lastPassTry = var3;
                  this.passFetching = true;
                  UUID var5 = var1.field_1724.method_5667();
                  CapeBackend.requestVoicePass(var2, var5).whenComplete((var2x, var3x) -> {
                     this.passFetching = false;
                     if (var2x != null && var2.equals(this.room)) {
                        this.roomPass = var2x.token();
                        this.passExpires = var2x.expires() * 1000L;
                     }
                  });
               }
            }
         }
      }
   }

   private void pruneSpeakers() {
      if (!this.speakers.isEmpty()) {
         long var1 = System.currentTimeMillis() - 10000L;
         this.speakers.entrySet().removeIf(var2 -> var2.getValue().lastPacket < var1);
      }
   }

   private void applySettings() {
      this.micEnabled = VoiceChatMod.isMicEnabled();
      this.muted = VoiceChatMod.isMuted();
      this.deafened = VoiceChatMod.isDeafened();
      this.pushToTalk = VoiceChatMod.isPushToTalk();
      this.inputGain = Math.max(0.0F, VoiceChatMod.inputVolume() / 100.0F);
      this.outputGain = Math.max(0.0F, VoiceChatMod.outputVolume() / 100.0F);
      this.range = Math.max(4.0F, VoiceChatMod.voiceRange());
      this.proximity = VoiceChatMod.isProximity();
      float var1 = Math.max(0.0F, Math.min(100.0F, VoiceChatMod.noiseGate()));
      this.gateDb = -65.0F + var1 * 0.5F;
      this.gate = (float)Math.pow(10.0, this.gateDb / 20.0);
      this.pttKey = VoiceChatMod.pushToTalkKey();
      this.muteKey = VoiceChatMod.muteKey();
      this.deafenKey = VoiceChatMod.deafenKey();
   }

   private void handleKeys(class_310 var1) {
      if (var1.field_1755 != null) {
         this.pttHeld = false;
         this.lastMuteDown = false;
         this.lastDeafenDown = false;
      } else {
         this.pttHeld = this.pushToTalk && isDown(this.pttKey);
         boolean var2 = isDown(this.muteKey);
         if (var2 && !this.lastMuteDown) {
            VoiceChatMod.setMuted(!this.muted);
         }

         this.lastMuteDown = var2;
         boolean var3 = isDown(this.deafenKey);
         if (var3 && !this.lastDeafenDown) {
            VoiceChatMod.setDeafened(!this.deafened);
         }

         this.lastDeafenDown = var3;
      }
   }

   private static boolean isDown(int var0) {
      if (var0 <= 0) {
         return false;
      }

      try {
         return class_3675.method_15987(class_310.method_1551().method_22683(), var0);
      } catch (Throwable var2) {
         return false;
      }
   }

   private void refreshAudience(class_310 var1) {
      class_746 var2 = var1.field_1724;
      if (var2 != null && var1.field_1687 != null) {
         HashMap var3 = new HashMap();

         for (class_742 var5 : var1.field_1687.method_18456()) {
            if (var5 != var2) {
               double var6 = var2.method_5739(var5);
               boolean var8 = var6 <= this.range && occluded(var1, var2, var5);
               var3.put(var5.method_5667(), new VoiceClient.Audience(var6, var8));
            }
         }

         this.nearby = var3;
         boolean var9 = !var1.field_1687.method_8311(var2.method_24515()) && hasRoof(var1.field_1687, var2.method_24515());
         float var10 = var9 ? 0.45F : 0.0F;
         this.reverbMix = this.reverbMix + (var10 - this.reverbMix) * 0.12F;
         if (this.reverbMix < 0.002F) {
            this.reverbMix = 0.0F;
         }

         class_634 var11 = var1.method_1562();
         if (var11 != null) {
            Collection var7 = var11.method_31363();
            this.online = var7.isEmpty() ? Set.of() : new HashSet<>(var7);
         } else {
            this.online = Set.of();
         }
      } else {
         this.nearby = Map.of();
         this.online = Set.of();
         this.reverbMix = 0.0F;
      }
   }

   private static boolean occluded(class_310 var0, class_746 var1, class_742 var2) {
      try {
         class_243 var3 = var1.method_33571();
         class_243 var4 = var2.method_33571();
         class_3965 var5 = var0.field_1687.method_17742(new class_3959(var3, var4, class_3960.field_17558, class_242.field_1348, var1));
         return var5.method_17783() == class_240.field_1332;
      } catch (Throwable var6) {
         return false;
      }
   }

   private static boolean hasRoof(class_1937 var0, class_2338 var1) {
      for (int var2 = 1; var2 <= 8; var2++) {
         if (!var0.method_8320(var1.method_10086(var2)).method_26215()) {
            return true;
         }
      }

      return false;
   }

   private static String currentRoom(class_310 var0) {
      class_642 var1 = var0.method_1558();
      if (var1 != null) {
         if (var1.method_2994()) {
            String var2 = lanLabel(var1.field_3752);
            if (!var2.isEmpty()) {
               return "lan:" + var2;
            }
         }

         String var5 = normalizeAddress(var1.field_3761);
         if (!var5.isEmpty()) {
            return "srv:" + var5;
         }
      }

      if (var0.method_1496()) {
         try {
            if (WorldLanBackend.isHosting()) {
               String var6 = normalizeAddress(WorldLanBackend.getPublicAddress());
               if (!var6.isEmpty()) {
                  return "srv:" + var6;
               }
            }
         } catch (Throwable var4) {
         }

         class_1132 var7 = var0.method_1576();
         if (var7 != null) {
            String var3 = lanLabel(var7.method_27728().method_150());
            if (!var3.isEmpty()) {
               return "lan:" + var3;
            }
         }
      }

      return null;
   }

   static String normalizeAddress(String var0) {
      if (var0 == null) {
         return "";
      }

      String var1 = var0.trim().toLowerCase(Locale.ROOT);
      if (var1.endsWith(":25565")) {
         var1 = var1.substring(0, var1.length() - 6);
      }

      return var1;
   }

   static String lanLabel(String var0) {
      if (var0 == null) {
         return "";
      }

      String var1 = var0;
      int var2 = var1.lastIndexOf(" - ");
      if (var2 >= 0 && var2 + 3 < var1.length()) {
         var1 = var1.substring(var2 + 3);
      }

      StringBuilder var3 = new StringBuilder(var1.length());

      for (int var4 = 0; var4 < var1.length(); var4++) {
         char var5 = Character.toLowerCase(var1.charAt(var4));
         if (var5 >= 'a' && var5 <= 'z' || var5 >= '0' && var5 <= '9' || var5 == ' ' || var5 == '_' || var5 == '-') {
            var3.append(var5);
         }
      }

      return var3.toString().trim();
   }

   private void start(String var1) {
      this.room = var1;
      this.status = "Connecting";
      this.roomPass = "";
      this.passExpires = 0L;
      this.passFetching = false;
      this.lastPassTry = 0L;
      Limyrx.LOGGER.info("[Voice] joining room={} relay={}:{}", new Object[]{var1, "77.67.1.135", 18200});
      this.token = 0;
      this.joined = false;
      this.wasJoined = false;
      this.memberCount = 0;
      this.lastJoinSent = 0L;
      this.lastPing = 0L;
      this.lastPong = System.currentTimeMillis();
      this.sequence.set(0);
      this.speakers.clear();
      this.lastHeardLog.clear();
      this.remoteFlags.clear();
      this.rxLogged.clear();
      this.identified = false;
      this.sentFlags = -1;

      try {
         this.socket = new DatagramSocket();
         this.socket.setSoTimeout(1000);
         this.socket.setSendBufferSize(65536);
         this.relayAddress = InetAddress.getByName("77.67.1.135");
      } catch (Exception var3) {
         Limyrx.LOGGER.error("Voice relay socket failed", var3);
         this.status = "Relay unavailable";
         this.closeSocket();
         return;
      }

      this.running = true;
      this.captureThread = daemon("LimyrxVoiceCapture", this::captureLoop);
      this.receiveThread = daemon("LimyrxVoiceReceive", this::receiveLoop);
      this.playbackThread = daemon("LimyrxVoicePlayback", this::playbackLoop);
      this.captureThread.start();
      this.receiveThread.start();
      this.playbackThread.start();
   }

   private static Thread daemon(String var0, Runnable var1) {
      Thread var2 = new Thread(var1, var0);
      var2.setDaemon(true);
      return var2;
   }

   public void stop() {
      boolean var1 = this.running;
      this.sendLeave();
      this.running = false;
      this.joined = false;
      this.wasJoined = false;
      this.room = null;
      this.token = 0;
      this.memberCount = 0;
      this.pttHeld = false;
      this.localTalking = false;
      this.closeSocket();
      this.closeMic();
      this.closeOutput();
      this.speakers.clear();
      this.remoteFlags.clear();
      this.nearby = Map.of();
      this.online = Set.of();
      this.selfId = null;
      this.sentFlags = -1;
      if (var1) {
         this.status = this.enabled ? "Idle" : "Off";
      } else if (!this.enabled) {
         this.status = "Off";
      }
   }

   private void closeSocket() {
      DatagramSocket var1 = this.socket;
      this.socket = null;
      if (var1 != null) {
         try {
            var1.close();
         } catch (Throwable var3) {
         }
      }
   }

   private void closeMic() {
      TargetDataLine var1 = this.micLine;
      this.micLine = null;
      if (var1 != null) {
         try {
            var1.stop();
            var1.close();
         } catch (Throwable var3) {
         }
      }
   }

   private void closeOutput() {
      SourceDataLine var1 = this.outLine;
      this.outLine = null;
      if (var1 != null) {
         try {
            var1.stop();
            var1.close();
         } catch (Throwable var3) {
         }
      }
   }

   private void sendJoin(class_310 var1) {
      DatagramSocket var2 = this.socket;
      if (var2 != null && this.room != null && var1.field_1724 != null) {
         this.lastJoinSent = System.currentTimeMillis();
         byte[] var3 = trimBytes(this.room, 64);
         String var4 = var1.field_1724.method_5477().getString();
         if (!this.identified) {
            this.identified = true;
            Limyrx.LOGGER.info("[Voice] identify name={} id={}", var4, var1.field_1724.method_5667());
         }

         byte[] var5 = trimBytes(var4 == null ? "player" : var4, 20);
         byte[] var6 = trimBytes(this.roomPass, 120);
         UUID var7 = var1.field_1724.method_5667();
         ByteBuffer var8 = ByteBuffer.allocate(6 + var3.length + 16 + 1 + var5.length + 2 + var6.length).order(ByteOrder.BIG_ENDIAN);
         var8.put(MAGIC);
         var8.put((byte)1);
         var8.put((byte)var3.length);
         var8.put(var3);
         var8.putLong(var7.getMostSignificantBits());
         var8.putLong(var7.getLeastSignificantBits());
         var8.put((byte)var5.length);
         var8.put(var5);
         var8.putShort((short)var6.length);
         var8.put(var6);
         this.send(var8.array());
      }
   }

   private void sendPing() {
      this.lastPing = System.currentTimeMillis();
      if (this.joined) {
         ByteBuffer var1 = ByteBuffer.allocate(9).order(ByteOrder.BIG_ENDIAN);
         var1.put(MAGIC);
         var1.put((byte)3);
         var1.putInt(this.token);
         this.send(var1.array());
      }
   }

   private void sendState(int var1) {
      if (this.joined) {
         ByteBuffer var2 = ByteBuffer.allocate(10).order(ByteOrder.BIG_ENDIAN);
         var2.put(MAGIC);
         var2.put((byte)5);
         var2.putInt(this.token);
         var2.put((byte)var1);
         this.send(var2.array());
      }
   }

   private void sendLeave() {
      if (this.joined) {
         ByteBuffer var1 = ByteBuffer.allocate(9).order(ByteOrder.BIG_ENDIAN);
         var1.put(MAGIC);
         var1.put((byte)4);
         var1.putInt(this.token);
         this.send(var1.array());
      }
   }

   private void sendAudio(byte[] var1) {
      DatagramSocket var2 = this.socket;
      if (var2 != null && this.joined && var1.length <= 512) {
         ByteBuffer var3 = ByteBuffer.allocate(16 + var1.length).order(ByteOrder.BIG_ENDIAN);
         var3.put(MAGIC);
         var3.put((byte)2);
         var3.putInt(this.token);
         var3.putInt(this.sequence.getAndIncrement());
         var3.put((byte)1);
         var3.putShort((short)var1.length);
         var3.put(var1);
         this.send(var3.array());
      }
   }

   private void send(byte[] var1) {
      DatagramSocket var2 = this.socket;
      InetAddress var3 = this.relayAddress;
      if (var2 != null && var3 != null && !var2.isClosed()) {
         try {
            var2.send(new DatagramPacket(var1, var1.length, var3, 18200));
         } catch (IOException var5) {
         }
      }
   }

   private void receiveLoop() {
      byte[] var1 = new byte[1200];
      DatagramPacket var2 = new DatagramPacket(var1, var1.length);

      while (this.running) {
         DatagramSocket var3 = this.socket;
         if (var3 == null) {
            break;
         }

         try {
            var3.receive(var2);
         } catch (SocketTimeoutException var6) {
            continue;
         } catch (IOException var7) {
            break;
         }

         try {
            this.handlePacket(var2.getData(), var2.getLength());
         } catch (Throwable var5) {
            Limyrx.LOGGER.error("Voice packet failed", var5);
         }
      }
   }

   private void handlePacket(byte[] var1, int var2) {
      if (var2 >= 5) {
         for (int var3 = 0; var3 < MAGIC.length; var3++) {
            if (var1[var3] != MAGIC[var3]) {
               return;
            }
         }

         ByteBuffer var7 = ByteBuffer.wrap(var1, 0, var2).order(ByteOrder.BIG_ENDIAN);
         var7.position(4);
         int var4 = var7.get() & 255;
         switch (var4) {
            case 10:
               if (var7.remaining() < 5) {
                  return;
               }

               this.token = var7.getInt();
               int var9 = var7.get() & 255;
               if (var7.remaining() < var9 + 2) {
                  return;
               }

               var7.position(var7.position() + var9);
               this.memberCount = var7.getShort() & '\uffff';
               this.joined = true;
               this.lastPong = System.currentTimeMillis();
               this.status = "Connected";
               this.sentFlags = -1;
               Limyrx.LOGGER.info("[Voice] joined room={} members={}", this.room, this.memberCount);
               break;
            case 11:
               this.handleAudio(var7);
               break;
            case 12:
               int var8 = var7.remaining() > 0 ? var7.get() & 0xFF : 0;
               if (var8 > 0 && var7.remaining() >= var8) {
                  byte[] var6 = new byte[var8];
                  var7.get(var6);
                  this.status = new String(var6, StandardCharsets.UTF_8);
               } else {
                  this.status = "Relay error";
               }

               if (this.status.contains("sign-in") || this.status.contains("pass")) {
                  this.roomPass = "";
                  this.passExpires = 0L;
               }

               this.joined = false;
               break;
            case 13:
               if (var7.remaining() >= 4) {
                  var7.getInt();
               }

               if (var7.remaining() >= 2) {
                  this.memberCount = var7.getShort() & '\uffff';
               }

               this.lastPong = System.currentTimeMillis();
               this.joined = true;
               break;
            case 14:
               if (var7.remaining() >= 17) {
                  UUID var5 = new UUID(var7.getLong(), var7.getLong());
                  this.remoteFlags.put(var5, var7.get() & 255);
               }
         }
      }
   }

   private void handleAudio(ByteBuffer var1) {
      if (var1.remaining() >= 23) {
         UUID var2 = new UUID(var1.getLong(), var1.getLong());
         var1.getInt();
         var1.get();
         int var3 = var1.getShort() & '\uffff';
         if (var3 > 0 && var3 <= 512 && var1.remaining() >= var3) {
            if (this.audible(var2)) {
               if (DEBUG_RECEIVE) {
                  long var4 = System.currentTimeMillis();
                  Long var6 = this.lastHeardLog.get(var2);
                  if (var6 == null || var4 - var6 > 5000L) {
                     this.lastHeardLog.put(var2, var4);
                     Limyrx.LOGGER.info("[Voice] hearing id={} bytes={}", var2, var3);
                  }
               }

               VoiceClient.Speaker var13 = this.speakers.computeIfAbsent(var2, VoiceClient.Speaker::new);
               short[] var5 = new short[320];
               VoiceCodec.decodeFrame(var1.array(), var1.position(), var3, var5);
               if (this.rxLogged.add(var2)) {
                  double var14 = 0.0;
                  int var8 = 0;

                  for (short var12 : var5) {
                     var14 += (double)var12 * var12;
                     var8 = Math.max(var8, Math.abs(var12));
                  }

                  Limyrx.LOGGER
                     .info("[Voice] first frame from {} bytes={} rms={} peak={}", new Object[]{var2, var3, Math.round(Math.sqrt(var14 / 320.0)), var8});
               }

               var13.push(var5);
               var13.lastPacket = System.currentTimeMillis();
            }
         }
      }
   }

   private boolean audible(UUID var1) {
      if (this.deafened) {
         return false;
      }

      if (!this.proximity) {
         return this.online.contains(var1);
      }

      VoiceClient.Audience var2 = this.nearby.get(var1);
      return var2 != null && var2.distance <= this.range;
   }

   private void captureLoop() {
      VoiceClient.Capture var1 = null;

      try {
         var1 = openCapture();
         if (var1 != null) {
            this.micLine = var1.line;
            int var2 = Math.round(var1.rate / 1000.0F * 20.0F);
            byte[] var3 = new byte[var2 * 2];
            short[] var4 = new short[var2];
            short[] var5 = new short[320];
            long var6 = 0L;
            long var8 = 0L;
            boolean var10 = false;

            while (this.running) {
               int var11 = readFully(var1.line, var3, var3.length);
               if (var11 <= 0) {
                  return;
               }

               int var12 = var11 / 2;

               for (int var13 = 0; var13 < var12; var13++) {
                  int var14 = var3[var13 * 2] & 255;
                  byte var15 = var3[var13 * 2 + 1];
                  var4[var13] = (short)(var15 << 8 | var14);
               }

               float var39 = rms(var4, var12);
               float var40 = var39 * this.inputGain;
               long var41 = System.currentTimeMillis();
               boolean var17 = var40 > this.gate;
               if (var17) {
                  var6 = var41;
               }

               if (DEBUG_LEVEL && var41 - var8 > 1000L) {
                  var8 = var41;
                  float var18 = var40 <= 0.0F ? -100.0F : (float)(20.0 * Math.log10(var40));
                  Limyrx.LOGGER
                     .info(
                        "[Voice] level rms={} ({}) dB gate={} dB open={} muted={} deafened={}",
                        new Object[]{String.format("%.4f", var40), Math.round(var18), Math.round(this.gateDb), var17, this.muted, this.deafened}
                     );
               }

               if (DEBUG_TRANSMIT) {
                  for (int var43 = 0; var43 < 320; var43++) {
                     double var44 = (this.tonePhase + var43) / 16000.0;
                     var5[var43] = (short)Math.round(8000.0 * Math.sin(2764.601535159018 * var44));
                  }

                  this.tonePhase = (this.tonePhase + 320L) % 16000L;
                  this.localTalking = true;
                  this.sendAudio(VoiceCodec.encodeFrame(var5));
               } else {
                  boolean var42 = !this.pushToTalk ? var17 || var41 - var6 < 180L : this.pttHeld;
                  boolean var19 = this.micEnabled && !this.muted && !this.deafened && var42;
                  this.localTalking = var19;
                  if (var19) {
                     short[] var20 = var4;
                     if (var12 != 320) {
                        var20 = resample(var4, var12, 320);
                     }

                     for (int var21 = 0; var21 < 320; var21++) {
                        int var22 = Math.round(var20[var21] * this.inputGain);
                        var5[var21] = (short)Math.max(-32768, Math.min(32767, var22));
                     }

                     if (!var10) {
                        var10 = true;
                        double var45 = 0.0;
                        int var23 = 0;

                        for (short var27 : var5) {
                           var45 += (double)var27 * var27;
                           var23 = Math.max(var23, Math.abs(var27));
                        }

                        Limyrx.LOGGER
                           .info(
                              "[Voice] first frame sent device={}Hz gain={} gate={}dB rms={} peak={}",
                              new Object[]{Math.round(var1.rate), this.inputGain, Math.round(this.gateDb), Math.round(Math.sqrt(var45 / 320.0)), var23}
                           );
                     }

                     this.sendAudio(VoiceCodec.encodeFrame(var5));
                  }
               }
            }

            return;
         }

         this.status = "No microphone";
      } catch (Throwable var37) {
         if (this.running) {
            Limyrx.LOGGER.error("Voice capture failed", var37);
            this.status = "Microphone error";
         }

         return;
      } finally {
         this.localTalking = false;
         if (var1 != null) {
            try {
               var1.line.stop();
               var1.line.close();
            } catch (Throwable var36) {
            }
         }
      }
   }

   private static int readFully(TargetDataLine var0, byte[] var1, int var2) {
      int var3 = 0;

      while (var3 < var2) {
         int var4 = var0.read(var1, var3, var2 - var3);
         if (var4 <= 0) {
            break;
         }

         var3 += var4;
      }

      return var3;
   }

   private static VoiceClient.Capture openCapture() {
      int[] var0 = new int[]{16000, 48000, 44100};

      for (int var4 : var0) {
         try {
            AudioFormat var5 = new AudioFormat(var4, 16, 1, true, false);
            Info var6 = new Info(TargetDataLine.class, var5);
            if (AudioSystem.isLineSupported(var6)) {
               TargetDataLine var7 = (TargetDataLine)AudioSystem.getLine(var6);
               var7.open(var5, Math.round(var4 / 1000.0F * 20.0F) * 2 * 4);
               var7.start();
               Limyrx.LOGGER.info("[Voice] microphone open at {} Hz", var4);
               return new VoiceClient.Capture(var7, var4);
            }
         } catch (LineUnavailableException | IllegalArgumentException var8) {
         }
      }

      return null;
   }

   private void playbackLoop() {
      VoiceClient.Playback var1 = null;

      try {
         var1 = openPlayback();
         if (var1 != null) {
            this.outLine = var1.line;
            int var2 = Math.round(var1.rate / 1000.0F * 20.0F);
            short[] var3 = new short[320];
            int[] var4 = new int[320];
            byte[] var5 = new byte[var2 * 2];
            VoiceClient.Reverb var6 = new VoiceClient.Reverb();

            while (this.running) {
               Arrays.fill(var4, 0);
               float var7 = this.reverbMix;
               if (this.deafened) {
                  for (VoiceClient.Speaker var29 : this.speakers.values()) {
                     var29.clear();
                  }
               } else {
                  for (VoiceClient.Speaker var9 : this.speakers.values()) {
                     short[] var10 = var9.poll();
                     VoiceClient.Audience var11 = this.nearby.get(var9.id);
                     float var12 = var11 == null ? 0.0F : this.distanceGain(var11.distance);
                     boolean var13 = var11 != null && var11.occluded;
                     if (var13) {
                        var12 *= 0.55F;
                     }

                     var9.gain = var9.gain + (var12 - var9.gain) * 0.22F;
                     var9.lowPass.setCutoff(var13 ? 850.0F : 7600.0F);
                     if (var10 != null) {
                        for (int var14 = 0; var14 < 320; var14++) {
                           var4[var14] += Math.round(var9.lowPass.process(var10[var14]) * var9.gain);
                        }
                     } else if (var9.gain > 0.002F) {
                        for (int var33 = 0; var33 < 320; var33++) {
                           var4[var33] += Math.round(var9.lowPass.process(0.0F) * var9.gain);
                        }
                     }
                  }
               }

               for (int var27 = 0; var27 < 320; var27++) {
                  float var30 = var4[var27] * this.outputGain;
                  if (var7 > 0.0F) {
                     var30 = var6.process(var30, var7);
                  }

                  var3[var27] = (short)Math.max(-32768, Math.min(32767, Math.round(var30)));
               }

               short[] var28 = var2 == 320 ? var3 : resample(var3, 320, var2);

               for (int var31 = 0; var31 < var2; var31++) {
                  short var32 = var28[var31];
                  var5[var31 * 2] = (byte)(var32 & 0xFF);
                  var5[var31 * 2 + 1] = (byte)(var32 >> 8 & 0xFF);
               }

               var1.line.write(var5, 0, var5.length);
            }

            return;
         }

         this.status = "No audio output";
      } catch (Throwable var24) {
         if (this.running) {
            Limyrx.LOGGER.error("Voice playback failed", var24);
            this.status = "Audio output error";
         }

         return;
      } finally {
         if (var1 != null) {
            try {
               var1.line.stop();
               var1.line.close();
            } catch (Throwable var23) {
            }
         }
      }
   }

   private static VoiceClient.Playback openPlayback() {
      int[] var0 = new int[]{16000, 48000, 44100};

      for (int var4 : var0) {
         try {
            AudioFormat var5 = new AudioFormat(var4, 16, 1, true, false);
            Info var6 = new Info(SourceDataLine.class, var5);
            if (AudioSystem.isLineSupported(var6)) {
               SourceDataLine var7 = (SourceDataLine)AudioSystem.getLine(var6);
               var7.open(var5, Math.round(var4 / 1000.0F * 20.0F) * 2 * 6);
               var7.start();
               Limyrx.LOGGER.info("[Voice] playback open at {} Hz", var4);
               return new VoiceClient.Playback(var7, var4);
            }
         } catch (LineUnavailableException | IllegalArgumentException var8) {
         }
      }

      return null;
   }

   private float distanceGain(double var1) {
      if (!this.proximity) {
         return 1.0F;
      }

      if (var1 >= this.range) {
         return 0.0F;
      }

      float var3 = (float)(var1 / Math.max(4.0F, this.range * 0.45F));
      float var4 = 1.0F / (1.0F + var3 * var3);
      float var5 = (float)((this.range - var1) / (this.range * 0.25 + 0.001));
      return var4 * Math.max(0.0F, Math.min(1.0F, var5));
   }

   private static float rms(short[] var0, int var1) {
      if (var1 <= 0) {
         return 0.0F;
      }

      double var2 = 0.0;

      for (int var4 = 0; var4 < var1; var4++) {
         double var5 = var0[var4] / 32768.0;
         var2 += var5 * var5;
      }

      return (float)Math.sqrt(var2 / var1);
   }

   static short[] resample(short[] var0, int var1, int var2) {
      short[] var3 = new short[var2];
      if (var1 <= 0) {
         return var3;
      }

      if (var1 == var2) {
         System.arraycopy(var0, 0, var3, 0, var2);
         return var3;
      }

      double var4 = (double)(var1 - 1) / Math.max(1, var2 - 1);

      for (int var6 = 0; var6 < var2; var6++) {
         double var7 = var6 * var4;
         int var9 = (int)Math.floor(var7);
         int var10 = Math.min(var1 - 1, var9 + 1);
         double var11 = var7 - var9;
         var3[var6] = (short)Math.round(var0[var9] * (1.0 - var11) + var0[var10] * var11);
      }

      return var3;
   }

   private static byte[] trimBytes(String var0, int var1) {
      byte[] var2 = var0.getBytes(StandardCharsets.UTF_8);
      if (var2.length <= var1) {
         return var2;
      }

      byte[] var3 = new byte[var1];
      System.arraycopy(var2, 0, var3, 0, var1);
      return var3;
   }

   private static class_742 findPlayer(class_310 var0, UUID var1) {
      if (var0.field_1687 == null) {
         return null;
      }

      for (class_742 var3 : var0.field_1687.method_18456()) {
         if (var3.method_5667().equals(var1)) {
            return var3;
         }
      }

      return null;
   }

   private static void toast(String var0, String var1) {
      try {
         if (Cloud.INSTANCE != null && Cloud.INSTANCE.messageHelper != null) {
            Cloud.INSTANCE.messageHelper.showMessage(var0, var1);
         }
      } catch (Throwable var3) {
      }
   }

   @Environment(EnvType.CLIENT)
   private record Audience(double distance, boolean occluded) {
   }

   @Environment(EnvType.CLIENT)
   private record Capture(TargetDataLine line, float rate) {
   }

   @Environment(EnvType.CLIENT)
   private static final class LowPass {
      private float z;
      private float a = 1.0F;

      void setCutoff(float var1) {
         this.a = 1.0F - (float)Math.exp((-Math.PI * 2) * var1 / 16000.0);
      }

      float process(float var1) {
         this.z = this.z + this.a * (var1 - this.z);
         return this.z;
      }
   }

   @Environment(EnvType.CLIENT)
   private record Playback(SourceDataLine line, float rate) {
   }

   @Environment(EnvType.CLIENT)
   private static final class Reverb {
      private final float[] c1 = new float[475];
      private final float[] c2 = new float[594];
      private final float[] c3 = new float[658];
      private final float[] ap = new float[80];
      private int i1;
      private int i2;
      private int i3;
      private int ia;

      float process(float var1, float var2) {
         float var3 = var1 * 0.22F;
         float var4 = this.c1[this.i1];
         float var5 = this.c2[this.i2];
         float var6 = this.c3[this.i3];
         this.c1[this.i1] = var3 + var4 * 0.76F;
         this.c2[this.i2] = var3 + var5 * 0.72F;
         this.c3[this.i3] = var3 + var6 * 0.68F;
         this.i1 = (this.i1 + 1) % this.c1.length;
         this.i2 = (this.i2 + 1) % this.c2.length;
         this.i3 = (this.i3 + 1) % this.c3.length;
         float var7 = (var4 + var5 + var6) * 0.33F;
         float var8 = this.ap[this.ia];
         float var9 = var8 - var7;
         this.ap[this.ia] = var7 + var8 * 0.5F;
         this.ia = (this.ia + 1) % this.ap.length;
         return var1 * (1.0F - var2 * 0.35F) + var9 * var2 * 1.4F;
      }
   }

   @Environment(EnvType.CLIENT)
   private static final class Speaker {
      final UUID id;
      final ArrayDeque<short[]> queue = new ArrayDeque<>();
      volatile long lastPacket;
      float gain = 0.0F;
      final VoiceClient.LowPass lowPass = new VoiceClient.LowPass();

      Speaker(UUID var1) {
         this.id = var1;
      }

      synchronized void push(short[] var1) {
         while (this.queue.size() >= 5) {
            this.queue.pollFirst();
         }

         this.queue.addLast(var1);
      }

      synchronized short[] poll() {
         return this.queue.pollFirst();
      }

      synchronized void clear() {
         this.queue.clear();
      }
   }
}
