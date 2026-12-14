package dev.screamix.framegen.client;

import dev.screamix.framegen.FrameGen;
import java.lang.reflect.Method;

public final class IrisCompat {
   private static final String[] API_CLASSES = new String[]{"net.irisshaders.iris.api.v0.IrisApi", "net.coderbot.iris.api.v0.IrisApi"};
   private static boolean resolved;
   private static Object apiInstance;
   private static Method isShaderPackInUse;
   private static boolean loggedFailure;

   private IrisCompat() {
   }

   private static void resolve() {
      if (!resolved) {
         resolved = true;

         for(String className : API_CLASSES) {
            try {
               Class<?> api = Class.forName(className);
               Object instance = api.getMethod("getInstance").invoke((Object)null);
               Method method = api.getMethod("isShaderPackInUse");
               if (instance != null) {
                  apiInstance = instance;
                  isShaderPackInUse = method;
                  FrameGen.LOGGER.info("FrameGen: shader mod detected via {}", className);
                  return;
               }
            } catch (ClassNotFoundException var7) {
            } catch (Throwable t) {
               FrameGen.LOGGER.warn("FrameGen: found {} but could not use it", className, t);
            }
         }

      }
   }

   public static boolean isShaderModPresent() {
      resolve();
      return isShaderPackInUse != null;
   }

   public static boolean isShaderPackActive() {
      resolve();
      if (isShaderPackInUse == null) {
         return false;
      } else {
         try {
            return (Boolean)isShaderPackInUse.invoke(apiInstance);
         } catch (Throwable t) {
            if (!loggedFailure) {
               loggedFailure = true;
               FrameGen.LOGGER.warn("FrameGen: shader API call failed, assuming no shader pack", t);
            }

            return false;
         }
      }
   }
}
