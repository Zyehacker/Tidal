package dev.cloudmc.music;

import dev.cloudmc.Limyrx;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpClient.Redirect;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;

@Environment(EnvType.CLIENT)
public final class MusicHttp {
   private static final HttpClient CLIENT = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(6L)).followRedirects(Redirect.NORMAL).build();
   private static final String AGENT = "LimyrxClient/" + Limyrx.MOD_VERSION + " (+https://limyrx.dev)";

   private MusicHttp() {
   }

   public static CompletableFuture<byte[]> get(String var0) {
      try {
         HttpRequest var1 = HttpRequest.newBuilder()
            .uri(URI.create(var0))
            .header("User-Agent", AGENT)
            .header("Accept", "*/*")
            .timeout(Duration.ofSeconds(10L))
            .GET()
            .build();
         return CLIENT.sendAsync(var1, BodyHandlers.ofByteArray()).thenApply(var0x -> var0x.statusCode() == 200 ? var0x.body() : null).exceptionally(var1x -> {
            Limyrx.LOGGER.debug("Music HTTP failed ({}): {}", var0, var1x.toString());
            return null;
         });
      } catch (Throwable var2) {
         return CompletableFuture.completedFuture(null);
      }
   }

   public static CompletableFuture<String> getText(String var0) {
      return get(var0).thenApply(var0x -> var0x == null ? null : new String(var0x, StandardCharsets.UTF_8));
   }

   static String encode(String var0) {
      return URLEncoder.encode(var0 == null ? "" : var0, StandardCharsets.UTF_8);
   }
}
