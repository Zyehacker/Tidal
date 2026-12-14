package dev.screamix.framegen.client;

import dev.screamix.framegen.FrameGen;
import dev.screamix.framegen.FrameGenConfig;
import java.nio.IntBuffer;
import net.minecraft.client.Minecraft;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryStack;

public final class GlDiag {
   private static final int FRAMES_TO_LOG = 5;
   private static int remaining;
   private static boolean printedStatic;

   private GlDiag() {
   }

   public static void rearm() {
      remaining = 5;
      printedStatic = false;
   }

   private static boolean active() {
      return remaining > 0 && FrameGenConfig.diagnostics();
   }

   public static void endFrame() {
      if (active()) {
         --remaining;
         if (remaining == 0) {
            FrameGen.LOGGER.info("[FrameGen diag] recording finished -- toggle the setting off and on to record again");
         }

      }
   }

   public static void staticInfo(int width, int height, int colorTex, int depthTex, int historyFbo) {
      if (active() && !printedStatic) {
         printedStatic = true;
         FrameGen.LOGGER.info("[FrameGen diag] GL_VENDOR={} GL_RENDERER={} GL_VERSION={}", new Object[]{GL11.glGetString(7936), GL11.glGetString(7937), GL11.glGetString(7938)});
         FrameGen.LOGGER.info("[FrameGen diag] history {}x{} colorTex={} depthTex={} fbo={}", new Object[]{width, height, colorTex, depthTex, historyFbo});
      }
   }

   public static void state(String stage) {
      if (active()) {
         int fbo = GL11.glGetInteger(36006);
         int status = GL30.glCheckFramebufferStatus(36160);
         int program = GL11.glGetInteger(35725);
         int vao = GL11.glGetInteger(34229);
         int[] viewport = new int[4];
         int[] scissorBox = new int[4];
         MemoryStack stack = MemoryStack.stackPush();

         try {
            IntBuffer buffer = stack.mallocInt(4);
            GL11.glGetIntegerv(2978, buffer);

            for(int i = 0; i < 4; ++i) {
               viewport[i] = buffer.get(i);
            }

            GL11.glGetIntegerv(3088, buffer);

            for(int i = 0; i < 4; ++i) {
               scissorBox[i] = buffer.get(i);
            }
         } catch (Throwable var11) {
            if (stack != null) {
               try {
                  stack.close();
               } catch (Throwable var10) {
                  var11.addSuppressed(var10);
               }
            }

            throw var11;
         }

         if (stack != null) {
            stack.close();
         }

         FrameGen.LOGGER.info("[FrameGen diag] {}: fbo={} status={} program={} vao={} viewport=[{},{},{},{}] scissor={} box=[{},{},{},{}] depthTest={} blend={} cull={}", new Object[]{stage, fbo, statusName(status), program, vao, viewport[0], viewport[1], viewport[2], viewport[3], GL11.glIsEnabled(3089), scissorBox[0], scissorBox[1], scissorBox[2], scissorBox[3], GL11.glIsEnabled(2929), GL11.glIsEnabled(3042), GL11.glIsEnabled(2884)});
      }
   }

   public static void errors(String stage) {
      if (active()) {
         int guard = 0;

         int error;
         while((error = GL11.glGetError()) != 0 && guard++ < 8) {
            FrameGen.LOGGER.error("[FrameGen diag] {}: glGetError = {}", stage, errorName(error));
         }

      }
   }

   public static void frameInfo(int gridX, int gridY, float near, float far, float dx, float dy, float dz, boolean passthrough, boolean debugDepth) {
      if (active()) {
         Minecraft mc = Minecraft.getInstance();
         FrameGen.LOGGER.info("[FrameGen diag] grid={}x{} near={} far={} delta=({},{},{}) passthrough={} depthView={} mainTarget={}x{}", new Object[]{gridX, gridY, near, far, dx, dy, dz, passthrough, debugDepth, mc.gameRenderer.mainRenderTarget().width, mc.gameRenderer.mainRenderTarget().height});
      }
   }

   private static String statusName(int status) {
      String var10000;
      switch (status) {
         case 36053 -> var10000 = "COMPLETE";
         case 36054 -> var10000 = "INCOMPLETE_ATTACHMENT";
         case 36055 -> var10000 = "INCOMPLETE_MISSING_ATTACHMENT";
         case 36059 -> var10000 = "INCOMPLETE_DRAW_BUFFER";
         case 36060 -> var10000 = "INCOMPLETE_READ_BUFFER";
         case 36061 -> var10000 = "UNSUPPORTED";
         case 36182 -> var10000 = "INCOMPLETE_MULTISAMPLE";
         default -> var10000 = "0x" + Integer.toHexString(status);
      }

      return var10000;
   }

   private static String errorName(int error) {
      String var10000;
      switch (error) {
         case 1280:
            var10000 = "GL_INVALID_ENUM";
            break;
         case 1281:
            var10000 = "GL_INVALID_VALUE";
            break;
         case 1282:
            var10000 = "GL_INVALID_OPERATION";
            break;
         case 1283:
         case 1284:
         default:
            var10000 = "0x" + Integer.toHexString(error);
            break;
         case 1285:
            var10000 = "GL_OUT_OF_MEMORY";
            break;
         case 1286:
            var10000 = "GL_INVALID_FRAMEBUFFER_OPERATION";
      }

      return var10000;
   }
}
