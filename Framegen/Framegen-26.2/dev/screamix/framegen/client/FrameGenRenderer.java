package dev.screamix.framegen.client;

import com.mojang.blaze3d.opengl.GlStateManager;
import com.mojang.blaze3d.opengl.GlTexture;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.textures.GpuTexture;
import dev.screamix.framegen.FrameGen;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL31;
import org.lwjgl.opengl.GL33;
import org.lwjgl.system.MemoryStack;

public final class FrameGenRenderer {
   private static final int UNIT_COLOR = 0;
   private static final int UNIT_DEPTH = 1;
   private boolean initialised;
   private boolean broken;
   private GlProgram captureProgram;
   private GlProgram backgroundProgram;
   private GlProgram warpProgram;
   private int emptyVao;
   private final int[] savedViewport = new int[4];
   private int savedDrawFbo;
   private int savedVao;
   private int savedProgram;
   private int savedActiveTexture;
   private int savedColorTexture;
   private int savedDepthTexture;
   private int savedColorSampler;
   private int savedDepthSampler;
   private int outputFbo;
   private int historyFbo;
   private int historyColorTex;
   private int historyDepthTex;
   private int width;
   private int height;
   private final int[] timerQueries = new int[2];
   private final boolean[] timerPending = new boolean[2];
   private boolean timerSupported;
   private boolean timerRunning;
   private int timerIndex;
   private double lastWarpMillis = (double)-1.0F;

   public boolean ensureReady(int targetWidth, int targetHeight) {
      if (this.broken) {
         return false;
      } else {
         if (!this.initialised) {
            try {
               this.captureProgram = GlProgram.compile("framegen:capture", "#version 150 core\n\nout vec2 vUv;\n\nvoid main() {\n    vec2 p = vec2(gl_VertexID == 1 ? 2.0 : 0.0,\n                  gl_VertexID == 2 ? 2.0 : 0.0);\n    vUv = p;\n    gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);\n}\n", "#version 150 core\n\nuniform sampler2D uSrcColor;\nuniform sampler2D uSrcDepth;\n\nin vec2 vUv;\n\nout vec4 outColor;\nout vec4 outDepth;\n\nvoid main() {\n    outColor = vec4(texture(uSrcColor, vUv).rgb, 1.0);\n    outDepth = vec4(texture(uSrcDepth, vUv).r, 0.0, 0.0, 1.0);\n}\n", "outColor", "outDepth");
               this.backgroundProgram = GlProgram.compile("framegen:background", "#version 150 core\n\nout vec2 vUv;\n\nvoid main() {\n    vec2 p = vec2(gl_VertexID == 1 ? 2.0 : 0.0,\n                  gl_VertexID == 2 ? 2.0 : 0.0);\n    vUv = p;\n    gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);\n}\n", "#version 150 core\n\nuniform sampler2D uHistColor;\nuniform sampler2D uHistDepth;\nuniform mat4 uNewInvVP;\nuniform mat4 uPrevVP;\nuniform mat4 uPrevInvVP;\nuniform mat4 uNewVP;\nuniform vec3 uDeltaPos;\nuniform float uDebugDepth;\nuniform float uNearLock;\nuniform vec3 uRideCenter;\nuniform float uRideRadius;\nuniform vec2 uNearFar;\nuniform vec2 uDepthToNdc;\nuniform float uPassthrough;\n\nin vec2 vUv;\n\nout vec4 outColor;\n\n// Turning the head exposes a strip of screen the captured frame never\n// covered. Clamping there stretches a single row of pixels across it,\n// which reads as long streaks from the border. Mirroring instead folds\n// the adjacent strip back, which is still wrong but looks like content.\nvec2 edgeSample(vec2 uv) {\n    // Mirror exactly once, then clamp. A plain mod() is periodic: a\n    // pixel whose reprojection lands far outside the frame wraps around\n    // and pulls in unrelated content, which shows up as repeating bands\n    // marching across the screen as the camera turns.\n    vec2 m = abs(uv);\n    m = mix(m, 2.0 - m, step(1.0, m));\n    return clamp(m, 0.0, 1.0);\n}\n\nfloat linearDepth(float depth) {\n    float n = uNearFar.x;\n    float f = uNearFar.y;\n    return (n * f) / (n + depth * (f - n));\n}\n\nvoid main() {\n    if (uDebugDepth > 0.5) {\n        // Diagnostic view of the captured depth buffer.\n        // Red = nothing was ever written there (raw depth still at the\n        // far plane). A fully red screen means depth capture is dead,\n        // which is the one thing that would break the parallax pass.\n        float d = textureLod(uHistDepth, vUv, 0.0).r;\n        outColor = d <= 0.0\n                ? vec4(1.0, 0.0, 0.0, 1.0)\n                : vec4(vec3(pow(d, 0.15)), 1.0);\n        return;\n    }\n\n    if (uPassthrough > 0.5) {\n        // The camera did not move at all, so the previous frame is\n        // already the correct answer. Reprojecting it would resample\n        // between texels and come back very slightly softer than a real\n        // frame -- invisible at 400 fps, but with vsync the two frame\n        // types alternate slowly enough for that difference to read as\n        // a flicker. Hand the pixels back untouched instead.\n        outColor = vec4(texture(uHistColor, vUv).rgb, 1.0);\n        return;\n    }\n\n    vec2 ndc = vUv * 2.0 - 1.0;\n\n    vec4 nearP = uNewInvVP * vec4(ndc, uDepthToNdc.x + uDepthToNdc.y, 1.0);\n    vec4 midP = uNewInvVP * vec4(ndc, 0.5 * uDepthToNdc.x + uDepthToNdc.y, 1.0);\n    vec3 dir = normalize(midP.xyz / midP.w - nearP.xyz / nearP.w);\n\n    vec4 clip = uPrevVP * vec4(dir * 1024.0, 1.0);\n    vec2 uv = clip.w > 0.0001 ? (clip.xy / clip.w) * 0.5 + 0.5 : vUv;\n    uv = edgeSample(uv);\n\n    // The rotation-only guess above treats the whole scene as infinitely\n    // far away. That is exact while the camera only turns, but anything\n    // close -- the player model in third person, four blocks out -- has\n    // enormous parallax, and the guess lands a whole body-width off. The\n    // grid pass then draws the correct copy while this layer shows the\n    // displaced one through the discarded silhouette, which reads as the\n    // character being duplicated.\n    //\n    // So refine the guess: un-project where we landed, shift it by the\n    // camera translation, and see where that point actually belongs on\n    // screen. The difference is the correction. Two steps converge on\n    // any continuous surface.\n    //\n    // Except on whatever the player is riding. A boat carries the camera\n    // with it, so relative to the eye it has not translated at all --\n    // correcting for camera translation would drag it backwards by the\n    // whole distance the boat travelled, once per generated frame, which\n    // is the jitter. The plain rotation-only mapping above is already the\n    // right answer there, so leave it alone.\n    float dRide = textureLod(uHistDepth, uv, 0.0).r;\n    vec4 pRide = uPrevInvVP * vec4(uv * 2.0 - 1.0, max(dRide, 1.0e-7) * uDepthToNdc.x + uDepthToNdc.y, 1.0);\n    bool rideLocked = uRideRadius > 0.0\n            && distance(pRide.xyz / pRide.w, uRideCenter) < uRideRadius;\n\n    for (int i = 0; i < 2 && !rideLocked; i++) {\n        float d = textureLod(uHistDepth, uv, 0.0).r;\n        if (d <= 0.0) break;   // sky has no parallax to correct for\n\n        vec4 p = uPrevInvVP * vec4(uv * 2.0 - 1.0, d * uDepthToNdc.x + uDepthToNdc.y, 1.0);\n        vec4 landedClip = uNewVP * vec4(p.xyz / p.w + uDeltaPos, 1.0);\n        if (landedClip.w <= 0.0001) break;\n\n        vec2 landed = (landedClip.xy / landedClip.w) * 0.5 + 0.5;\n        uv = edgeSample(uv + (vUv - landed));\n    }\n\n    // The held item is camera-locked, so rotating it with the world\n    // drags a smeared copy of it across the screen -- a ghost hand\n    // trailing the real one. Wherever this layer would pull in hand\n    // pixels, take them from the same place on screen instead, which is\n    // exactly where the warp pass pins them.\n    if (uNearLock > 0.0 && linearDepth(textureLod(uHistDepth, uv, 0.0).r) < uNearLock) {\n        uv = vUv;\n    }\n\n    outColor = vec4(texture(uHistColor, uv).rgb, 1.0);\n}\n", "outColor");
               this.warpProgram = GlProgram.compile("framegen:warp", "#version 150 core\n\nuniform sampler2D uHistDepth;\nuniform mat4 uPrevInvVP;\nuniform mat4 uNewVP;\nuniform vec3 uDeltaPos;\nuniform ivec2 uGrid;\nuniform float uEdgeThreshold;\nuniform float uNearLock;\nuniform vec3 uRideCenter;\nuniform float uRideRadius;\nuniform vec2 uNearFar;\nuniform vec2 uDepthToNdc;\n\nout vec2 vUv;\nout float vEdge;\n\n\nvec3 unproject(vec2 uv, float depth) {\n    vec4 p = uPrevInvVP * vec4(uv * 2.0 - 1.0, max(depth, 1.0e-7) * uDepthToNdc.x + uDepthToNdc.y, 1.0);\n    return p.xyz / p.w;\n}\n\n// Silhouette detection only needs relative distances, and a scalar\n// linearisation is a fraction of the cost of un-projecting every\n// neighbour through a full matrix.\nfloat linearDepth(float depth) {\n    float n = uNearFar.x;\n    float f = uNearFar.y;\n    return (n * f) / (n + depth * (f - n));\n}\n\nvoid main() {\n    // One grid row per instance. Deriving the whole grid from a single\n    // gl_VertexID meant counts in the millions, and drivers are free to\n    // split a draw that large into internal batches -- with the vertex\n    // counter restarting in each one, which repeats rows of the grid as\n    // horizontal bands marching down the screen. Per-row instancing keeps\n    // both counters small enough that this cannot happen.\n    int qx = gl_VertexID / 6;\n    int corner = gl_VertexID - qx * 6;\n    int qy = gl_InstanceID;\n\n    vec2 c;\n    if (corner == 0)      c = vec2(0.0, 0.0);\n    else if (corner == 1) c = vec2(1.0, 0.0);\n    else if (corner == 2) c = vec2(0.0, 1.0);\n    else if (corner == 3) c = vec2(1.0, 0.0);\n    else if (corner == 4) c = vec2(1.0, 1.0);\n    else                  c = vec2(0.0, 1.0);\n\n    vec2 uv = (vec2(float(qx), float(qy)) + c) / vec2(uGrid);\n    vUv = uv;\n\n    vec2 texStep = 1.0 / vec2(uGrid);\n    vec2 uvR = min(uv + vec2(texStep.x, 0.0), vec2(1.0));\n    vec2 uvU = min(uv + vec2(0.0, texStep.y), vec2(1.0));\n\n    float d = textureLod(uHistDepth, uv, 0.0).r;\n    float z = linearDepth(d);\n\n    // Camera-locked geometry stays put. Under Iris the held item is\n    // rendered inside renderLevel and is therefore baked into the\n    // captured image; warping it as if it were world geometry makes it\n    // slide across the screen. Anything this close to the eye is the\n    // hand, not the world.\n    if (uNearLock > 0.0 && z < uNearLock) {\n        vEdge = 0.0;\n        gl_Position = vec4(uv * 2.0 - 1.0, d * uDepthToNdc.x + uDepthToNdc.y, 1.0);\n        return;\n    }\n\n    vec3 pos = unproject(uv, d);\n\n    // Whatever the player is riding is the opposite case. It travels\n    // with the camera, so its translation relative to the eye is zero --\n    // but the view still turns freely around it, so rotation must still\n    // be applied. Re-projecting the captured position through the new\n    // view-projection *without* the translation term does exactly that:\n    // the boat turns with the camera and stops being dragged backwards.\n    //\n    // Selected as a sphere around the vehicle in world space, not by\n    // distance from the eye. Depth cannot tell the two apart in third\n    // person: the camera sits several blocks back, so the boat and the\n    // water beside it are the same distance away, and a depth slab that\n    // is tight enough to exclude the lake never reaches the boat at all.\n    // That is why this did nothing except in first person.\n    if (uRideRadius > 0.0 && distance(pos, uRideCenter) < uRideRadius) {\n        vEdge = 0.0;\n        gl_Position = uNewVP * vec4(pos, 1.0);\n        return;\n    }\n\n    float dR = textureLod(uHistDepth, uvR, 0.0).r;\n    float dU = textureLod(uHistDepth, uvU, 0.0).r;\n\n    float rel = max(abs(z - linearDepth(dR)), abs(z - linearDepth(dU)))\n              / max(z, 0.001);\n    vEdge = rel > uEdgeThreshold ? 1.0 : 0.0;\n\n    // Sky pixels carry no meaningful parallax; translating them\n    // would only amplify float error at the far plane.\n    vec3 world = d > 0.0 ? pos + uDeltaPos : pos;\n\n    gl_Position = uNewVP * vec4(world, 1.0);\n}\n", "#version 150 core\n\nuniform sampler2D uHistColor;\nuniform float uTint;\nuniform float uDebugDepth;\nuniform float uSharpen;\nuniform vec2 uTexel;\n\nin vec2 vUv;\nin float vEdge;\n\nout vec4 outColor;\n\nvoid main() {\n    if (uDebugDepth > 0.5) discard;\n    if (vEdge > 0.02) discard;\n\n    vec3 c = texture(uHistColor, vUv).rgb;\n\n    // Reprojection lands on fractional texels, so bilinear filtering\n    // softens every synthesised frame. An unsharp mask puts the edges\n    // back, which matters a lot on Minecraft's hard-edged textures.\n    if (uSharpen > 0.0) {\n        vec3 blur = texture(uHistColor, vUv + vec2(uTexel.x, 0.0)).rgb\n                  + texture(uHistColor, vUv - vec2(uTexel.x, 0.0)).rgb\n                  + texture(uHistColor, vUv + vec2(0.0, uTexel.y)).rgb\n                  + texture(uHistColor, vUv - vec2(0.0, uTexel.y)).rgb;\n        c = clamp(c + (c - blur * 0.25) * uSharpen, 0.0, 1.0);\n    }\n\n    outColor = vec4(mix(c, vec3(1.0, 0.35, 0.35), uTint), 1.0);\n}\n", "outColor");
               this.emptyVao = GL30.glGenVertexArrays();
               this.timerSupported = GL.getCapabilities().OpenGL33;
               if (this.timerSupported) {
                  this.timerQueries[0] = GL15.glGenQueries();
                  this.timerQueries[1] = GL15.glGenQueries();
               }

               this.initialised = true;
            } catch (RuntimeException e) {
               FrameGen.LOGGER.error("FrameGen: shader setup failed, frame generation disabled", e);
               this.disposeInternal();
               this.broken = true;
               return false;
            }
         }

         if (targetWidth > 0 && targetHeight > 0) {
            if (this.historyFbo == 0 || targetWidth != this.width || targetHeight != this.height) {
               try {
                  this.allocateHistory(targetWidth, targetHeight);
               } catch (RuntimeException e) {
                  FrameGen.LOGGER.error("FrameGen: history framebuffer setup failed, frame generation disabled", e);
                  this.disposeInternal();
                  this.broken = true;
                  return false;
               }
            }

            return true;
         } else {
            return false;
         }
      }
   }

   private void allocateHistory(int newWidth, int newHeight) {
      this.releaseHistory();
      this.width = newWidth;
      this.height = newHeight;
      this.historyColorTex = this.createTexture(32856, 6408, 5121, 9729);
      this.historyDepthTex = this.createTexture(33326, 6403, 5126, 9728);
      int previousFbo = GlStateManager.getFrameBuffer(36009);
      this.historyFbo = GL30.glGenFramebuffers();
      GlStateManager._glBindFramebuffer(36009, this.historyFbo);
      GL30.glFramebufferTexture2D(36009, 36064, 3553, this.historyColorTex, 0);
      GL30.glFramebufferTexture2D(36009, 36065, 3553, this.historyDepthTex, 0);
      MemoryStack stack = MemoryStack.stackPush();

      try {
         IntBuffer targets = stack.ints(36064, 36065);
         GL20.glDrawBuffers(targets);
      } catch (Throwable var8) {
         if (stack != null) {
            try {
               stack.close();
            } catch (Throwable var7) {
               var8.addSuppressed(var7);
            }
         }

         throw var8;
      }

      if (stack != null) {
         stack.close();
      }

      int status = GL30.glCheckFramebufferStatus(36009);
      GlStateManager._glBindFramebuffer(36009, previousFbo);
      if (status != 36053) {
         throw new IllegalStateException("history framebuffer incomplete: 0x" + Integer.toHexString(status));
      }
   }

   private int createTexture(int internalFormat, int format, int type, int filter) {
      int tex = GlStateManager._genTexture();
      int previousTexture = GL11.glGetInteger(32873);
      GlStateManager._bindTexture(tex);
      GL11.glTexParameteri(3553, 10241, filter);
      GL11.glTexParameteri(3553, 10240, filter);
      GL11.glTexParameteri(3553, 10242, 33071);
      GL11.glTexParameteri(3553, 10243, 33071);
      GL11.glTexParameteri(3553, 33084, 0);
      GL11.glTexParameteri(3553, 33085, 0);
      GL11.glTexImage2D(3553, 0, internalFormat, this.width, this.height, 0, format, type, (ByteBuffer)null);
      GlStateManager._bindTexture(previousTexture);
      return tex;
   }

   private void releaseHistory() {
      if (this.historyFbo != 0) {
         GlStateManager._glDeleteFramebuffers(this.historyFbo);
         this.historyFbo = 0;
      }

      if (this.historyColorTex != 0) {
         GlStateManager._deleteTexture(this.historyColorTex);
         this.historyColorTex = 0;
      }

      if (this.historyDepthTex != 0) {
         GlStateManager._deleteTexture(this.historyDepthTex);
         this.historyDepthTex = 0;
      }

   }

   private void disposeInternal() {
      this.releaseHistory();
      if (this.outputFbo != 0) {
         GlStateManager._glDeleteFramebuffers(this.outputFbo);
         this.outputFbo = 0;
      }

      if (this.captureProgram != null) {
         this.captureProgram.close();
         this.captureProgram = null;
      }

      if (this.backgroundProgram != null) {
         this.backgroundProgram.close();
         this.backgroundProgram = null;
      }

      if (this.warpProgram != null) {
         this.warpProgram.close();
         this.warpProgram = null;
      }

      if (this.emptyVao != 0) {
         GL30.glDeleteVertexArrays(this.emptyVao);
         this.emptyVao = 0;
      }

      if (this.timerSupported) {
         for(int i = 0; i < this.timerQueries.length; ++i) {
            if (this.timerQueries[i] != 0) {
               GL15.glDeleteQueries(this.timerQueries[i]);
            }

            this.timerQueries[i] = 0;
            this.timerPending[i] = false;
         }

         this.timerSupported = false;
         this.timerRunning = false;
      }

      this.initialised = false;
   }

   public void dispose() {
      this.disposeInternal();
      this.broken = false;
   }

   public static boolean supports(RenderTarget target) {
      GpuTexture var3 = target.getColorTexture();
      boolean var10000;
      if (var3 instanceof GlTexture color) {
         if (!color.isClosed()) {
            var3 = target.getDepthTexture();
            if (var3 instanceof GlTexture) {
               GlTexture depth = (GlTexture)var3;
               if (!depth.isClosed()) {
                  var10000 = true;
                  return var10000;
               }
            }
         }
      }

      var10000 = false;
      return var10000;
   }

   public boolean capture(RenderTarget source) {
      if (!supports(source)) {
         return false;
      } else {
         this.beginOffscreenState(this.historyFbo);

         boolean var2;
         try {
            this.captureProgram.use();
            this.bindTexture(0, ((GlTexture)source.getColorTexture()).glId());
            this.bindTexture(1, ((GlTexture)source.getDepthTexture()).glId());
            this.captureProgram.setInt("uSrcColor", 0);
            this.captureProgram.setInt("uSrcDepth", 1);
            GlDiag.staticInfo(this.width, this.height, this.historyColorTex, this.historyDepthTex, this.historyFbo);
            GlDiag.state("capture");
            GlDiag.errors("capture/before");
            GL11.glDrawArrays(4, 0, 3);
            GlDiag.errors("capture/after");
            var2 = true;
         } finally {
            this.endOffscreenState();
         }

         return var2;
      }
   }

   public boolean warp(RenderTarget target, Matrix4f prevViewProjection, Matrix4f prevInvViewProjection, Matrix4f viewProjection, Matrix4f invViewProjection, float deltaX, float deltaY, float deltaZ, int gridStep, float edgeThreshold, float nearLock, float rideX, float rideY, float rideZ, float rideRadius, float near, float far, boolean zeroToOne, float sharpen, boolean passthrough, boolean tint, boolean debugDepth) {
      if (!supports(target)) {
         return false;
      } else {
         if (this.outputFbo == 0) {
            this.outputFbo = GL30.glGenFramebuffers();
         }

         this.beginOffscreenState(this.outputFbo);

         int gridX;
         try {
            GL30.glFramebufferTexture2D(36009, 36064, 3553, ((GlTexture)target.getColorTexture()).glId(), 0);
            GL30.glFramebufferTexture2D(36009, 36096, 3553, ((GlTexture)target.getDepthTexture()).glId(), 0);
            if (GL30.glCheckFramebufferStatus(36009) == 36053) {
               this.beginTimer();
               this.bindTexture(0, this.historyColorTex);
               this.bindTexture(1, this.historyDepthTex);
               this.backgroundProgram.use();
               this.backgroundProgram.setInt("uHistColor", 0);
               this.backgroundProgram.setInt("uHistDepth", 1);
               this.backgroundProgram.setMatrix("uNewInvVP", invViewProjection);
               this.backgroundProgram.setMatrix("uPrevVP", prevViewProjection);
               this.backgroundProgram.setMatrix("uPrevInvVP", prevInvViewProjection);
               this.backgroundProgram.setMatrix("uNewVP", viewProjection);
               this.backgroundProgram.setVec3("uDeltaPos", deltaX, deltaY, deltaZ);
               this.backgroundProgram.setFloat("uDebugDepth", debugDepth ? 1.0F : 0.0F);
               this.backgroundProgram.setFloat("uPassthrough", passthrough && !debugDepth ? 1.0F : 0.0F);
               this.backgroundProgram.setFloat("uNearLock", nearLock);
               this.backgroundProgram.setVec3("uRideCenter", rideX, rideY, rideZ);
               this.backgroundProgram.setFloat("uRideRadius", rideRadius);
               this.backgroundProgram.setVec2("uNearFar", near, far);
               this.backgroundProgram.setVec2("uDepthToNdc", zeroToOne ? 1.0F : 2.0F, zeroToOne ? 0.0F : -1.0F);
               GlDiag.state("warp/background");
               GlDiag.errors("warp/background-before");
               GL11.glDrawArrays(4, 0, 3);
               GlDiag.errors("warp/background-after");
               if (passthrough && !debugDepth) {
                  GlDiag.frameInfo(0, 0, near, far, deltaX, deltaY, deltaZ, true, debugDepth);
                  gridX = 1;
                  return (boolean)gridX;
               }

               gridX = Math.max(1, (this.width + gridStep - 1) / gridStep);
               int gridY = Math.max(1, (this.height + gridStep - 1) / gridStep);
               GlStateManager._depthMask(true);
               MemoryStack stack = MemoryStack.stackPush();

               try {
                  GL30.glClearBufferfv(6145, 0, stack.floats(0.0F));
               } catch (Throwable var33) {
                  if (stack != null) {
                     try {
                        stack.close();
                     } catch (Throwable var32) {
                        var33.addSuppressed(var32);
                     }
                  }

                  throw var33;
               }

               if (stack != null) {
                  stack.close();
               }

               GlStateManager._enableDepthTest();
               GlStateManager._depthFunc(516);
               this.warpProgram.use();
               this.warpProgram.setInt("uHistColor", 0);
               this.warpProgram.setInt("uHistDepth", 1);
               this.warpProgram.setMatrix("uPrevInvVP", prevInvViewProjection);
               this.warpProgram.setMatrix("uNewVP", viewProjection);
               this.warpProgram.setVec3("uDeltaPos", deltaX, deltaY, deltaZ);
               this.warpProgram.setIVec2("uGrid", gridX, gridY);
               this.warpProgram.setFloat("uEdgeThreshold", edgeThreshold);
               this.warpProgram.setFloat("uNearLock", nearLock);
               this.warpProgram.setVec3("uRideCenter", rideX, rideY, rideZ);
               this.warpProgram.setFloat("uRideRadius", rideRadius);
               this.warpProgram.setVec2("uNearFar", near, far);
               this.warpProgram.setVec2("uDepthToNdc", zeroToOne ? 1.0F : 2.0F, zeroToOne ? 0.0F : -1.0F);
               this.warpProgram.setFloat("uTint", tint ? 0.35F : 0.0F);
               this.warpProgram.setFloat("uSharpen", sharpen);
               this.warpProgram.setVec2("uTexel", 1.0F / (float)Math.max(1, this.width), 1.0F / (float)Math.max(1, this.height));
               this.warpProgram.setFloat("uDebugDepth", debugDepth ? 1.0F : 0.0F);
               GlDiag.frameInfo(gridX, gridY, near, far, deltaX, deltaY, deltaZ, false, debugDepth);
               GlDiag.state("warp/grid");
               GlDiag.errors("warp/grid-before");
               GL31.glDrawArraysInstanced(4, 0, gridX * 6, gridY);
               GlDiag.errors("warp/grid-after");
               boolean var37 = true;
               return var37;
            }

            gridX = 0;
         } finally {
            this.endTimer();
            this.endOffscreenState();
            GlDiag.endFrame();
         }

         return (boolean)gridX;
      }
   }

   private void beginTimer() {
      if (this.timerSupported) {
         try {
            if (this.timerPending[this.timerIndex]) {
               if (GL15.glGetQueryObjecti(this.timerQueries[this.timerIndex], 34919) == 0) {
                  return;
               }

               long nanos = GL33.glGetQueryObjecti64(this.timerQueries[this.timerIndex], 34918);
               this.lastWarpMillis = (double)nanos / (double)1000000.0F;
               this.timerPending[this.timerIndex] = false;
            }

            GL15.glBeginQuery(35007, this.timerQueries[this.timerIndex]);
            this.timerRunning = true;
         } catch (Throwable var3) {
            this.timerSupported = false;
            this.timerRunning = false;
         }

      }
   }

   private void endTimer() {
      if (this.timerRunning) {
         this.timerRunning = false;

         try {
            GL15.glEndQuery(35007);
            this.timerPending[this.timerIndex] = true;
            this.timerIndex = (this.timerIndex + 1) % this.timerQueries.length;
         } catch (Throwable var2) {
            this.timerSupported = false;
         }

      }
   }

   public double getLastWarpMillis() {
      return this.lastWarpMillis;
   }

   private void beginOffscreenState(int drawFbo) {
      this.savedDrawFbo = GlStateManager.getFrameBuffer(36009);
      this.savedVao = GL11.glGetInteger(34229);
      this.savedProgram = GL11.glGetInteger(35725);
      this.savedActiveTexture = GL11.glGetInteger(34016);
      GL11.glGetIntegerv(2978, this.savedViewport);
      GlStateManager._activeTexture(33984);
      this.savedColorTexture = GL11.glGetInteger(32873);
      this.savedColorSampler = GL11.glGetInteger(35097);
      GlStateManager._activeTexture(33985);
      this.savedDepthTexture = GL11.glGetInteger(32873);
      this.savedDepthSampler = GL11.glGetInteger(35097);
      GL33.glBindSampler(0, 0);
      GL33.glBindSampler(1, 0);
      GlStateManager._glBindFramebuffer(36009, drawFbo);
      GlStateManager._viewport(0, 0, this.width, this.height);
      GlStateManager._glBindVertexArray(this.emptyVao);
      GlStateManager._disableBlend(0);
      GlStateManager._disableBlend(1);
      GlStateManager._disableCull();
      GlStateManager._disableScissorTest();
      GlStateManager._disableDepthTest();
      GlStateManager._disablePolygonOffset();
      GlStateManager._depthMask(false);
      GlStateManager._colorMask(15);
   }

   private void endOffscreenState() {
      GlStateManager._glBindFramebuffer(36009, this.savedDrawFbo);
      GlStateManager._viewport(this.savedViewport[0], this.savedViewport[1], this.savedViewport[2], this.savedViewport[3]);
      GlStateManager._glBindVertexArray(this.savedVao);
      GlStateManager._glUseProgram(this.savedProgram);
      this.bindTexture(0, this.savedColorTexture);
      this.bindTexture(1, this.savedDepthTexture);
      GL33.glBindSampler(0, this.savedColorSampler);
      GL33.glBindSampler(1, this.savedDepthSampler);
      GlStateManager._activeTexture(this.savedActiveTexture);
   }

   private void bindTexture(int unit, int texture) {
      GlStateManager._activeTexture('蓀' + unit);
      GlStateManager._bindTexture(texture);
   }

   public int getWidth() {
      return this.width;
   }

   public int getHeight() {
      return this.height;
   }
}
