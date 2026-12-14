package dev.cloudmc.discord;

import dev.cloudmc.Limyrx;
import java.io.RandomAccessFile;
import java.net.StandardProtocolFamily;
import java.net.UnixDomainSocketAddress;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ConcurrentLinkedQueue;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;

@Environment(EnvType.CLIENT)
public class LimyrxDiscordRPC {
   private static final int OP_HANDSHAKE = 0;
   private static final int OP_FRAME = 1;
   private final String clientId;
   private final LimyrxDiscordRPC.DiscordEventHandler handler;
   private final ConcurrentLinkedQueue<String> pendingPresences = new ConcurrentLinkedQueue<>();
   private volatile String latestPresenceJson;
   private Thread ioThread;
   private volatile boolean running;
   private volatile boolean ready;
   private volatile boolean warnedNoSocket;

   public LimyrxDiscordRPC(String var1, LimyrxDiscordRPC.DiscordEventHandler var2) {
      this.clientId = var1;
      this.handler = var2;
   }

   public void start() {
      if (!this.running) {
         this.running = true;
         this.ioThread = new Thread(this::runLoop, "Limyrx-Discord-IO");
         this.ioThread.setDaemon(true);
         this.ioThread.start();
      }
   }

   public void stop() {
      this.running = false;
      this.ready = false;
      if (this.ioThread != null) {
         try {
            this.ioThread.join(2000L);
         } catch (InterruptedException var2) {
         }
      }

      this.ioThread = null;
   }

   public boolean isReady() {
      return this.ready;
   }

   public void updatePresence(String var1) {
      this.latestPresenceJson = var1;

      while (this.pendingPresences.size() >= 3) {
         this.pendingPresences.poll();
      }

      this.pendingPresences.offer(var1);
   }

   private void runLoop() {
      while (this.running) {
         LimyrxDiscordRPC.Pipe var1 = null;

         try {
            var1 = this.openPipe();
            if (var1 == null) {
               Thread.sleep(3000L);
               continue;
            }

            byte[] var2 = encodeFrame(0, ("{\"v\":1,\"client_id\":\"" + this.clientId + "\"}").getBytes(StandardCharsets.UTF_8));
            var1.write(var2);
            LimyrxDiscordRPC.Frame var3 = this.readFrameBlocking(var1, 5000L);
            if (var3 == null || var3.opcode != 1) {
               if (this.handler != null) {
                  this.handler.disconnected(0, "No READY from Discord");
               }

               Thread.sleep(3000L);
               continue;
            }

            this.ready = true;
            if (this.handler != null) {
               this.handler.ready();
            }

            final LimyrxDiscordRPC.Pipe pipe = var1;
            Thread var4 = new Thread(() -> {
               while (this.running) {
                  LimyrxDiscordRPC.Frame frame;
                  try {
                     frame = this.readFrameBlocking(pipe, 0L);
                  } catch (Exception var5y) {
                     return;
                  }

                  if (frame == null) {
                     return;
                  }

                  this.handleFrame(frame);
               }
            }, "Limyrx-Discord-Reader");
            var4.setDaemon(true);
            var4.start();

            while (this.running && var4.isAlive()) {
               String var4x = this.pendingPresences.poll();
               if (var4x != null) {
                  try {
                     var1.write(encodeFrame(1, var4x.getBytes(StandardCharsets.UTF_8)));
                  } catch (Exception var20) {
                     if (this.handler != null) {
                        this.handler.disconnected(0, "write failed: " + var20.getMessage());
                     }
                     break;
                  }
               }

               Thread.sleep(500L);
            }
         } catch (Exception var21) {
            if (this.handler != null) {
               this.handler.disconnected(0, var21.getMessage());
            }
         } finally {
            if (var1 != null) {
               try {
                  var1.close();
               } catch (Exception var18) {
               }
            }
         }

         this.ready = false;
         if (this.handler != null) {
            this.handler.disconnected(0, "Closed");
         }

         if (this.running) {
            try {
               Thread.sleep(3000L);
            } catch (InterruptedException var19) {
            }
         }
      }

      this.ready = false;
   }

   private void handleFrame(LimyrxDiscordRPC.Frame var1) {
      try {
         if (var1.opcode == 3) {
         }
      } catch (Exception var3) {
      }
   }

   /**
    * Discord uses Windows named pipes on Windows and Unix domain sockets on
    * Linux/macOS. Opening the literal path \\.\pipe\discord-ipc-0 on Linux
    * just creates an empty file in the game directory and never connects.
    */
   private LimyrxDiscordRPC.Pipe openPipe() {
      boolean var1 = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");

      if (!var1) {
         for (String var2 : socketCandidates()) {
            for (int var3 = 0; var3 < 10; var3++) {
               SocketChannel var4 = null;

               try {
                  var4 = SocketChannel.open(StandardProtocolFamily.UNIX);
                  var4.configureBlocking(false);
                  var4.connect(UnixDomainSocketAddress.of(String.format(var2, var3)));
                  while (!var4.finishConnect()) {
                     Thread.sleep(5L);
                  }

                  // Keep it non-blocking. readFrameBlocking polls, so a silent
                  // Discord still times out and the reader thread can exit.
                  this.warnedNoSocket = false;
                  return new LimyrxDiscordRPC.SocketPipe(var4);
               } catch (Throwable var5) {
                  if (var4 != null) {
                     try {
                        var4.close();
                     } catch (Throwable var6) {
                     }
                  }
               }
            }
         }

         if (!this.warnedNoSocket) {
            this.warnedNoSocket = true;
            Limyrx.LOGGER.warn("Discord IPC: no live Unix socket found (check the Limyrx Discord relay service)");
         }
         return null;
      }

      for (int var7 = 0; var7 < 10; var7++) {
         try {
            return new LimyrxDiscordRPC.FilePipe(new RandomAccessFile("\\\\.\\pipe\\discord-ipc-" + var7, "rw"));
         } catch (Exception var8) {
         }
      }

      return null;
   }

   private static List<String> socketCandidates() {
      List<String> var0 = new ArrayList<>();
      String var1 = System.getenv("XDG_RUNTIME_DIR");
      if (var1 != null && !var1.isBlank()) {
         var0.add(var1 + "/discord-ipc-%d");
         var0.add(var1 + "/app/com.discordapp.Discord/discord-ipc-%d");
         var0.add(var1 + "/app/com.discordapp.DiscordCanary/discord-ipc-%d");
         var0.add(var1 + "/app/dev.vencord.Vesktop/discord-ipc-%d");
         var0.add(var1 + "/snap.discord/discord-ipc-%d");
      }

      var0.add("/run/flatpak/app/com.discordapp.Discord/discord-ipc-%d");
      var0.add("/tmp/discord-ipc-%d");
      String var2 = System.getenv("TMPDIR");
      if (var2 != null && !var2.isBlank()) {
         var0.add(var2 + "/discord-ipc-%d");
      }

      return var0;
   }

   private LimyrxDiscordRPC.Frame readFrameBlocking(LimyrxDiscordRPC.Pipe var1, long var2) throws Exception {
      long var4 = var2 > 0L ? System.currentTimeMillis() + var2 : Long.MAX_VALUE;
      byte[] var6 = new byte[8];
      int var7 = 0;

      while (System.currentTimeMillis() < var4 && var7 < 8) {
         int var8 = var1.read(var6, var7, 8 - var7);
         if (var8 > 0) {
            var7 += var8;
         } else if (var8 < 0) {
            return null;
         } else {
            Thread.sleep(20L);
         }
      }

      if (var7 < 8) {
         return null;
      }

      int var13 = le32(var6, 0);
      int var9 = le32(var6, 4);
      if (var9 > 0 && var9 <= 16777216) {
         byte[] var10 = new byte[var9];
         var7 = 0;

         while (System.currentTimeMillis() < var4 && var7 < var9) {
            int var11 = var1.read(var10, var7, var9 - var7);
            if (var11 > 0) {
               var7 += var11;
            } else if (var11 < 0) {
               return null;
            } else {
               Thread.sleep(20L);
            }
         }

         return var7 < var9 ? null : new LimyrxDiscordRPC.Frame(var13, new String(var10, StandardCharsets.UTF_8));
      } else {
         return new LimyrxDiscordRPC.Frame(var13, "");
      }
   }

   private static byte[] encodeFrame(int var0, byte[] var1) {
      byte[] var2 = new byte[8 + var1.length];
      putLe32(var2, 0, var0);
      putLe32(var2, 4, var1.length);
      System.arraycopy(var1, 0, var2, 8, var1.length);
      return var2;
   }

   private static int le32(byte[] var0, int var1) {
      return var0[var1] & 0xFF | (var0[var1 + 1] & 0xFF) << 8 | (var0[var1 + 2] & 0xFF) << 16 | (var0[var1 + 3] & 0xFF) << 24;
   }

   private static void putLe32(byte[] var0, int var1, int var2) {
      var0[var1] = (byte)(var2 & 0xFF);
      var0[var1 + 1] = (byte)(var2 >> 8 & 0xFF);
      var0[var1 + 2] = (byte)(var2 >> 16 & 0xFF);
      var0[var1 + 3] = (byte)(var2 >> 24 & 0xFF);
   }

   private interface Pipe {
      void write(byte[] var1) throws Exception;

      int read(byte[] var1, int var2, int var3) throws Exception;

      void close();
   }

   private static final class SocketPipe implements LimyrxDiscordRPC.Pipe {
      private final SocketChannel channel;

      SocketPipe(SocketChannel var1) {
         this.channel = var1;
      }

      public void write(byte[] var1) throws Exception {
         java.nio.ByteBuffer var2 = java.nio.ByteBuffer.wrap(var1);
         while (var2.hasRemaining()) {
            if (this.channel.write(var2) == 0) {
               Thread.sleep(5L);
            }
         }
      }

      public int read(byte[] var1, int var2, int var3) throws Exception {
         java.nio.ByteBuffer var4 = java.nio.ByteBuffer.wrap(var1, var2, var3);
         int var5 = this.channel.read(var4);
         return var5 < 0 ? -1 : var5;
      }

      public void close() {
         try {
            this.channel.close();
         } catch (Throwable var2) {
         }
      }
   }

   private static final class FilePipe implements LimyrxDiscordRPC.Pipe {
      private final RandomAccessFile file;

      FilePipe(RandomAccessFile var1) {
         this.file = var1;
      }

      public void write(byte[] var1) throws Exception {
         this.file.write(var1);
      }

      public int read(byte[] var1, int var2, int var3) throws Exception {
         if (this.file.length() - this.file.getFilePointer() < 1L) {
            return 0;
         }

         return this.file.read(var1, var2, var3);
      }

      public void close() {
         try {
            this.file.close();
         } catch (Throwable var2) {
         }
      }
   }

   @Environment(EnvType.CLIENT)
   public interface DiscordEventHandler {
      void ready();

      void disconnected(int var1, String var2);
   }

   @Environment(EnvType.CLIENT)
   public static class DiscordJoinRequest {
      public final String userId;
      public final String username;

      public DiscordJoinRequest(String var1, String var2) {
         this.userId = var1;
         this.username = var2;
      }
   }

   @Environment(EnvType.CLIENT)
   private static class Frame {
      final int opcode;
      final String data;

      Frame(int var1, String var2) {
         this.opcode = var1;
         this.data = var2;
      }
   }
}
