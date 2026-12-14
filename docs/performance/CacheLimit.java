package dev.cloudmc.performance;

import java.util.Iterator;
import java.util.Map;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;

@Environment(EnvType.CLIENT)
public final class CacheLimit {
   private CacheLimit() {
   }

   public static <K, V> V put(Map<K, V> var0, K var1, V var2, int var3) {
      if (var3 > 0 && var0.size() >= var3 && !var0.containsKey(var1)) {
         try {
            Iterator var4 = var0.keySet().iterator();

            while (var4.hasNext()) {
               Object var5 = var4.next();
               if (!var5.equals(var1)) {
                  var4.remove();
                  break;
               }
            }
         } catch (RuntimeException var6) {
         }
      }

      return (V)var0.put(var1, var2);
   }
}
