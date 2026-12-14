package dev.cloudmc.discord;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import dev.cloudmc.Cloud;
import dev.cloudmc.Limyrx;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.class_310;
import net.minecraft.class_642;

@Environment(EnvType.CLIENT)
public class DiscordRPCHandler {
   private static final String CLIENT_ID = "1479754192032890991";
   private static final long UPDATE_INTERVAL = 15000L;
   private final class_310 mc = class_310.method_1551();
   private LimyrxDiscordRPC rpc;
   private volatile boolean initialized;
   private volatile long lastUpdateTime;
   private volatile boolean wasInWorld;
   private static final String SECRET_PREFIX = "limyrx-";
   private final long startTimestamp = System.currentTimeMillis() / 1000L;
   private static long nonceCounter = 0L;

   public void init() {
      if (!this.initialized) {
         try {
            this.rpc = new LimyrxDiscordRPC("1479754192032890991", new LimyrxDiscordRPC.DiscordEventHandler() {
               @Override
               public void ready() {
                  Limyrx.LOGGER.info("Discord RPC Ready!");
                  DiscordRPCHandler.this.lastUpdateTime = 0L;
               }

               @Override
               public void disconnected(int var1, String var2) {
                  Limyrx.LOGGER.warn("Discord RPC disconnected: {} - {}", var1, var2);
               }
            });
            this.rpc.start();
            this.initialized = true;
            this.lastUpdateTime = 0L;
            Limyrx.LOGGER.info("Discord RPC initialized (minimal pipe).");
         } catch (Throwable var2) {
            Limyrx.LOGGER.warn("Failed to initialize Discord RPC", var2);
         }
      }
   }

   public boolean isConnected() {
      return this.initialized && this.rpc != null && this.rpc.isReady();
   }

   public void reconnect() {
      if (this.rpc != null) {
         try {
            this.rpc.stop();
         } catch (Exception var2) {
         }
      }

      this.rpc = null;
      this.initialized = false;
      this.init();
   }

   public void shutdown() {
      if (this.rpc != null && this.initialized) {
         try {
            this.rpc.stop();
         } catch (Exception var2) {
            Limyrx.LOGGER.warn("Failed to shutdown Discord RPC", var2);
         }
      }

      this.rpc = null;
      this.initialized = false;
   }

   public void tick() {
      if (this.initialized && this.rpc != null) {
         boolean var1 = this.mc.field_1687 != null;
         if (var1 != this.wasInWorld) {
            this.wasInWorld = var1;
            this.lastUpdateTime = 0L;
         }

         long var2 = System.currentTimeMillis();
         if (var2 - this.lastUpdateTime >= 15000L) {
            this.lastUpdateTime = var2;
            this.forceUpdate();
         }
      }
   }

   private void forceUpdate() {
      if (this.initialized && this.rpc != null) {
         try {
            String var1;
            String var2;
            String var3;
            String var4;
            String var5;
            String var6;
            if (this.mc.field_1687 == null) {
               var1 = "In the Main Menu";
               var2 = "Limyrx Client " + Cloud.modVersion;
               var3 = "logo";
               var4 = "Limyrx Client";
               var5 = "";
               var6 = "";
            } else if (this.mc.method_1496()) {
               String var7 = "Singleplayer World";
               if (this.mc.method_1576() != null) {
                  String var8 = this.mc.method_1576().method_27728().method_150();
                  if (var8 != null && !var8.isEmpty()) {
                     var7 = var8;
                  }
               }

               var1 = "Playing Singleplayer";
               var2 = var7;
               var3 = "logo";
               var4 = var7;
               var5 = "";
               var6 = "";
            } else {
               String var16 = "Unknown Server";
               class_642 var18 = this.mc.method_1558();
               if (var18 != null && var18.field_3761 != null && !var18.field_3761.isEmpty()) {
                  var16 = var18.field_3761;
               }

               var1 = "Playing Multiplayer";
               var2 = var16;
               var3 = "https://api.mcsrvstat.us/icon/" + var16;
               var4 = var16;
               var5 = "logo";
               var6 = "Limyrx Client";
            }

            JsonObject var17 = new JsonObject();
            var17.add("cmd", new JsonPrimitive("SET_ACTIVITY"));
            JsonObject var19 = new JsonObject();
            var19.add("pid", new JsonPrimitive(getPid()));
            JsonObject var9 = new JsonObject();
            var9.add("state", new JsonPrimitive(var1));
            var9.add("details", new JsonPrimitive(var2));
            JsonObject var10 = new JsonObject();
            var10.add("start", new JsonPrimitive(this.startTimestamp));
            var9.add("timestamps", var10);
            JsonObject var11 = new JsonObject();
            if (var3 != null && !var3.isEmpty()) {
               var11.add("large_image", new JsonPrimitive(var3));
               var11.add("large_text", new JsonPrimitive(var4));
            }

            if (var5 != null && !var5.isEmpty()) {
               var11.add("small_image", new JsonPrimitive(var5));
               var11.add("small_text", new JsonPrimitive(var6));
            }

            var9.add("assets", var11);
            JsonArray var12 = new JsonArray();
            JsonObject var13 = new JsonObject();
            var13.addProperty("label", "Web");
            var13.addProperty("url", "https://client.limyrx.online");
            var12.add(var13);
            JsonObject var14 = new JsonObject();
            var14.addProperty("label", "Discord");
            var14.addProperty("url", "https://discord.gg/T2qKbFy3UP");
            var12.add(var14);
            var9.add("buttons", var12);
            var19.add("activity", var9);
            var17.add("args", var19);
            var17.add("nonce", new JsonPrimitive(generateNonce()));
            this.rpc.updatePresence(var17.toString());
            Limyrx.LOGGER.debug("Discord RPC: {} | {} | img={}", new Object[]{var1, var2, var3});
         } catch (Exception var15) {
            Limyrx.LOGGER.warn("Discord RPC update error", var15);
         }
      }
   }

   private static String encodeJoinSecret(String var0) {
      try {
         byte[] var1 = ("limyrx-" + var0).getBytes(StandardCharsets.UTF_8);
         return Base64.getUrlEncoder().withoutPadding().encodeToString(var1);
      } catch (Exception var2) {
         Limyrx.LOGGER.warn("Failed to encode join secret", var2);
         return null;
      }
   }

   private static String decodeJoinSecret(String var0) {
      if (var0 != null && !var0.isEmpty()) {
         try {
            byte[] var1 = Base64.getUrlDecoder().decode(var0);
            String var2 = new String(var1, StandardCharsets.UTF_8);
            return !var2.startsWith("limyrx-") ? null : var2.substring("limyrx-".length());
         } catch (Exception var3) {
            return null;
         }
      } else {
         return null;
      }
   }

   private static long getPid() {
      try {
         return ProcessHandle.current().pid();
      } catch (Throwable var1) {
         return 0L;
      }
   }

   private static String generateNonce() {
      return Long.toHexString(System.nanoTime()) + Long.toHexString(++nonceCounter);
   }
}
