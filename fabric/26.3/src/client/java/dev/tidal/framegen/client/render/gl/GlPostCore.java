package dev.tidal.framegen.client.render.gl;

import com.mojang.renderpearl.backend.opengl.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import dev.tidal.framegen.TidalFrameGen;
import java.util.HashSet;
import java.util.Set;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.function.IntConsumer;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL31;
import org.lwjgl.opengl.GL33;

public final class GlPostCore {
   public static final int FSR_UBO_SIZE = 32;
   public static final int RCAS_UBO_SIZE = 16;
   public static final int FG_UBO_SIZE = 128;
   private static final int UBO_BINDING = 4;
   private static GlPostCore instance;
   private final Map<String, Integer> programs = new HashMap();
   private static final IntBuffer VIEWPORT_SCRATCH = BufferUtils.createIntBuffer(4);
   private static final ByteBuffer COLOR_MASK_SCRATCH = BufferUtils.createByteBuffer(4);
   private int vao = GL30.glGenVertexArrays();
   private int ubo;
   private int linearSampler;
   private int nearestSampler;
   private final FloatBuffer uboScratch = BufferUtils.createFloatBuffer(40);
   public static GlPostCore get() {
      if (instance == null) {
         instance = new GlPostCore();
      }

      return instance;
   }

   private GlPostCore() {
      GL30.glBindVertexArray(this.vao);
      GL30.glBindVertexArray(0);
      this.ubo = GL15.glGenBuffers();
      GL15.glBindBuffer(35345, this.ubo);
      GL15.glBufferData(35345, 160L, 35048);
      GL15.glBindBuffer(35345, 0);
      this.linearSampler = this.createSampler(GL11.GL_LINEAR);
      this.nearestSampler = this.createSampler(GL11.GL_NEAREST);
   }

   private int createSampler(int filter) {
      int sampler = GL33.glGenSamplers();
      GL33.glSamplerParameteri(sampler, GL11.GL_TEXTURE_MIN_FILTER, filter);
      GL33.glSamplerParameteri(sampler, GL11.GL_TEXTURE_MAG_FILTER, filter);
      GL33.glSamplerParameteri(sampler, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
      GL33.glSamplerParameteri(sampler, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
      return sampler;
   }

   public static final GpuFormat DEFAULT_DEPTH_FORMAT = GpuFormat.D32_FLOAT;
   private static final boolean GL_CHECK = Boolean.getBoolean("tidal.framegen.glcheck");
   private static final Set<String> REPORTED_GL_ERRORS = new HashSet<>();

   public static boolean isStencilFormat(GpuFormat format) {
      return format.hasStencilAspect();
   }

   public static int depthAttachmentPoint(GpuFormat format) {
      return isStencilFormat(format) ? GL30.GL_DEPTH_STENCIL_ATTACHMENT : GL30.GL_DEPTH_ATTACHMENT;
   }

   /** Debug aid: -Dtidal.framegen.glcheck=true logs each distinct GL error once per call site. */
   public static void drainGlErrors() {
      if (GL_CHECK) {
         while (GL11.glGetError() != 0) {
         }
      }
   }

   public static void checkGlError(String site) {
      if (GL_CHECK) {
         int error;
         while ((error = GL11.glGetError()) != 0) {
            if (REPORTED_GL_ERRORS.add(site + "/" + error)) {
               TidalFrameGen.LOGGER.error("TidalFrameGen: GL error 0x{} at {}", Integer.toHexString(error), site);
            }
         }
      }
   }

   public static void copyDepthFromCurrentFb(int depthTex, int w, int h) {
      GlStateManager._bindTexture(depthTex);
      GL11.glCopyTexSubImage2D(3553, 0, 0, 0, 0, 0, w, h);
      GlStateManager._bindTexture(0);
   }

   public static void attachDepthTexture(int fbo, int depthTex) {
      int[] previous = framebufferBindings();
      GlStateManager._glBindFramebuffer(36160, fbo);
      GL30.glFramebufferTexture2D(36160, 36096, 3553, depthTex, 0);
      restoreFramebufferBindings(previous);
   }

   public static void detachDepthTexture(int fbo) {
      int[] previous = framebufferBindings();
      GlStateManager._glBindFramebuffer(36160, fbo);
      GL30.glFramebufferTexture2D(36160, 36096, 3553, 0, 0);
      restoreFramebufferBindings(previous);
   }

   public int program(String name) {
      Integer cached = (Integer)this.programs.get(name);
      if (cached != null) {
         return cached;
      } else {
         String frag = readShaderSource(name);
                  int vs = compile(35633, "#version 330\nout vec2 texCoord;\nvoid main() {\n    vec2 pos = vec2(float((gl_VertexID << 1) & 2), float(gl_VertexID & 2)) * 2.0 - 1.0;\n    texCoord = pos * 0.5 + 0.5;\n    gl_Position = vec4(pos, 0.0, 1.0);\n}\n", name + "(vsh)");
         int fs = compile(35632, frag, name + ".fsh");
         int id = GL20.glCreateProgram();
         GL20.glAttachShader(id, vs);
         GL20.glAttachShader(id, fs);
         GL20.glLinkProgram(id);
         if (GL20.glGetProgrami(id, 35714) == 0) {
            String log = GL20.glGetProgramInfoLog(id, 8192);
            GL20.glDeleteProgram(id);
            throw new IllegalStateException("TidalFrameGen: link failed for " + name + ": " + log);
         } else {
            GL20.glDeleteShader(vs);
            GL20.glDeleteShader(fs);
            int blockIdx = GL31.glGetUniformBlockIndex(id, "FsrConfig");
            if (blockIdx < 0) {
               blockIdx = GL31.glGetUniformBlockIndex(id, "FgConfig");
            }

            if (blockIdx < 0) {
               blockIdx = GL31.glGetUniformBlockIndex(id, "FgParams");
            }

            if (blockIdx >= 0) {
               GL31.glUniformBlockBinding(id, blockIdx, 4);
            }

            this.programs.put(name, id);
            return id;
         }
      }
   }

   private static String readShaderSource(String name) {
      String path = "/assets/tidal/shaders/" + name + ".fsh";

      try {
         InputStream in = GlPostCore.class.getResourceAsStream(path);

         String var3;
         try {
            if (in == null) {
               throw new IllegalStateException("TidalFrameGen: shader missing: " + path);
            }

            var3 = new String(in.readAllBytes(), StandardCharsets.UTF_8);
         } catch (Throwable var6) {
            if (in != null) {
               try {
                  in.close();
               } catch (Throwable var5) {
                  var6.addSuppressed(var5);
               }
            }

            throw var6;
         }

         if (in != null) {
            in.close();
         }

         return var3;
      } catch (Exception e) {
         throw new IllegalStateException("TidalFrameGen: cannot read shader " + path, e);
      }
   }

   private static int compile(int type, String src, String label) {
      int sh = GL20.glCreateShader(type);
      GL20.glShaderSource(sh, src);
      GL20.glCompileShader(sh);
      if (GL20.glGetShaderi(sh, 35713) == 0) {
         String log = GL20.glGetShaderInfoLog(sh, 8192);
         GL20.glDeleteShader(sh);
         throw new IllegalStateException("TidalFrameGen: compile failed for " + label + ": " + log);
      } else {
         return sh;
      }
   }

   public void uploadUbo(float[] floats) {
      this.uboScratch.clear();
      this.uboScratch.put(floats).flip();
      int previous = GL11.glGetInteger(GL31.GL_UNIFORM_BUFFER_BINDING);
      try {
         GL15.glBindBuffer(GL31.GL_UNIFORM_BUFFER, this.ubo);
         GL15.glBufferSubData(GL31.GL_UNIFORM_BUFFER, 0L, this.uboScratch);
      } finally {
         GL15.glBindBuffer(GL31.GL_UNIFORM_BUFFER, previous);
      }
   }

   public void bindUbo() {
      GL31.glBindBufferBase(35345, 4, this.ubo);
   }

   private static GlState captureState(int textureUnits) {
      VIEWPORT_SCRATCH.clear();
      GL11.glGetIntegerv(2978, VIEWPORT_SCRATCH);
      int activeTexture = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
      COLOR_MASK_SCRATCH.clear();
      GL11.glGetBooleanv(GL11.GL_COLOR_WRITEMASK, COLOR_MASK_SCRATCH);
      int uniformBuffer = GL11.glGetInteger(GL31.GL_UNIFORM_BUFFER_BINDING);
      int indexedUniformBuffer = GL30.glGetIntegeri(GL31.GL_UNIFORM_BUFFER_BINDING, UBO_BINDING);
      int[] textureBindings = new int[textureUnits];
      int[] samplerBindings = new int[textureUnits];
      for (int i = 0; i < textureUnits; i++) {
         GlStateManager._activeTexture(GL13.GL_TEXTURE0 + i);
         textureBindings[i] = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
         samplerBindings[i] = GL30.glGetIntegeri(GL33.GL_SAMPLER_BINDING, i);
      }
      GlStateManager._activeTexture(activeTexture);
      return new GlState(
            GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING),
            GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING),
            VIEWPORT_SCRATCH.get(0), VIEWPORT_SCRATCH.get(1),
            VIEWPORT_SCRATCH.get(2), VIEWPORT_SCRATCH.get(3),
            GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM),
            GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING),
            activeTexture, textureBindings, samplerBindings,
            GL11.glIsEnabled(3042),
            GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB),
            GL11.glGetInteger(GL14.GL_BLEND_DST_RGB),
            GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA),
            GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA),
            GL11.glIsEnabled(2929),
            GL11.glGetBoolean(2930),
            GL11.glIsEnabled(2884),
            GL11.glIsEnabled(GL11.GL_SCISSOR_TEST),
            COLOR_MASK_SCRATCH.get(0) != 0, COLOR_MASK_SCRATCH.get(1) != 0,
            COLOR_MASK_SCRATCH.get(2) != 0, COLOR_MASK_SCRATCH.get(3) != 0,
            uniformBuffer, indexedUniformBuffer);
   }

   private static void restoreState(GlState s) {
      GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, s.drawFbo());
      GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, s.readFbo());
      GlStateManager._viewport(s.vpX(), s.vpY(), s.vpW(), s.vpH());
      if (s.blend()) {
         FrameGenGlState.enableBlend();
         GlStateManager._blendFuncSeparate(s.blendSrcRgb(), s.blendDstRgb(),
               s.blendSrcAlpha(), s.blendDstAlpha());
      } else {
         FrameGenGlState.disableBlend();
      }

      if (s.depthTest()) {
         GlStateManager._enableDepthTest();
      } else {
         GlStateManager._disableDepthTest();
      }

      GlStateManager._depthMask(s.depthMask());
      GL11.glColorMask(s.colorRed(), s.colorGreen(), s.colorBlue(), s.colorAlpha());
      if (s.cull()) {
         GlStateManager._enableCull();
      } else {
         GlStateManager._disableCull();
      }
      if (s.scissor()) {
         GL11.glEnable(GL11.GL_SCISSOR_TEST);
      } else {
         GL11.glDisable(GL11.GL_SCISSOR_TEST);
      }
      GL30.glBindVertexArray(s.vao());
      GlStateManager._glUseProgram(s.program());
      for (int i = 0; i < s.textureBindings().length; i++) {
         GlStateManager._activeTexture(GL13.GL_TEXTURE0 + i);
         GlStateManager._bindTexture(s.textureBindings()[i]);
         GL33.glBindSampler(i, s.samplerBindings()[i]);
      }
      GlStateManager._activeTexture(s.activeTexture());
      GL31.glBindBufferBase(GL31.GL_UNIFORM_BUFFER, UBO_BINDING, s.indexedUniformBuffer());
      GL15.glBindBuffer(GL31.GL_UNIFORM_BUFFER, s.uniformBuffer());
   }

   public void runPass(int program, int dstFbo, int w, int h, String[] samplers, int[] textures, boolean linear) {
      runPass(program, dstFbo, w, h, samplers, textures, linear, false, null);
   }

   /**
    * Runs a fullscreen pass with optional caller-owned uniforms. The existing
    * FrameGen passes use the compact overload above; Glass uses this overload
    * for its per-frame material parameters while sharing the same state guard.
    */
   public void runPass(int program, int dstFbo, int w, int h, String[] samplers,
                       int[] textures, boolean linear, boolean blend,
                       IntConsumer uniformWriter) {
      GlState prev = captureState(samplers.length);
      try {
         GlStateManager._glBindFramebuffer(36160, dstFbo);
         if (dstFbo != 0) {
            GL20.glDrawBuffers(36064);
         }

         GlStateManager._viewport(0, 0, w, h);
         GL11.glDisable(GL11.GL_SCISSOR_TEST);
         GL11.glColorMask(true, true, true, true);
         if (blend) {
            FrameGenGlState.enableBlend();
            GlStateManager._blendFuncSeparate(GL11.GL_SRC_ALPHA,
                  GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE,
                  GL11.GL_ONE_MINUS_SRC_ALPHA);
         } else {
            FrameGenGlState.disableBlend();
         }
         GlStateManager._disableDepthTest();
         GlStateManager._depthMask(false);
         GlStateManager._disableCull();
         this.bindUbo();
         GlStateManager._glUseProgram(program);

         for(int i = 0; i < samplers.length; ++i) {
            int loc = GL20.glGetUniformLocation(program, samplers[i]);
            if (loc >= 0) {
               GlStateManager._activeTexture(GL13.GL_TEXTURE0 + i);
               GL33.glBindSampler(i, linear ? this.linearSampler : this.nearestSampler);
               GlStateManager._bindTexture(textures[i]);
               GL20.glUniform1i(loc, i);
            }
         }

         if (uniformWriter != null) uniformWriter.accept(program);

         GL30.glBindVertexArray(this.vao);
         GL11.glDrawArrays(4, 0, 3);
      } finally {
         restoreState(prev);
      }

   }

   public static void clearColorAndDepth(int fbo, boolean depth) {
      int[] previous = framebufferBindings();
      float[] clearColor = new float[4];
      GL11.glGetFloatv(GL11.GL_COLOR_CLEAR_VALUE, clearColor);
      boolean depthMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
      boolean scissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
      COLOR_MASK_SCRATCH.clear();
      GL11.glGetBooleanv(GL11.GL_COLOR_WRITEMASK, COLOR_MASK_SCRATCH);
      try {
         GlStateManager._glBindFramebuffer(36160, fbo);
         GL11.glDisable(GL11.GL_SCISSOR_TEST);
         GL11.glDepthMask(true);
         GL11.glColorMask(true, true, true, true);
         GL11.glClearColor(0.0F, 0.0F, 0.0F, 1.0F);
         GL11.glClear(16384 | (depth ? 256 : 0));
      } finally {
         GL11.glClearColor(clearColor[0], clearColor[1], clearColor[2], clearColor[3]);
         GL11.glDepthMask(depthMask);
         GL11.glColorMask(COLOR_MASK_SCRATCH.get(0) != 0, COLOR_MASK_SCRATCH.get(1) != 0,
               COLOR_MASK_SCRATCH.get(2) != 0, COLOR_MASK_SCRATCH.get(3) != 0);
         if (scissor) GL11.glEnable(GL11.GL_SCISSOR_TEST);
         restoreFramebufferBindings(previous);
      }
   }

   public static void readColor(int fbo, int w, int h, ByteBuffer into) {
      int[] previous = framebufferBindings();
      try {
         GlStateManager._glBindFramebuffer(36008, fbo);
         GL11.glReadPixels(0, 0, w, h, 6408, 5121, into);
      } finally {
         restoreFramebufferBindings(previous);
      }
   }

   public static void blitColor(int srcFbo, int dstFbo, int w, int h) {
      int[] previous = framebufferBindings();
      try {
         GlStateManager._glBindFramebuffer(36008, srcFbo);
         GlStateManager._glBindFramebuffer(36009, dstFbo);
         drainGlErrors();
         GL30.glBlitFramebuffer(0, 0, w, h, 0, 0, w, h, 16384, 9728);
         checkGlError("blitColor");
      } finally {
         restoreFramebufferBindings(previous);
      }
   }

   public static void blitDepth(int srcFbo, int dstFbo, int w, int h) {
      int[] previous = framebufferBindings();
      try {
         GlStateManager._glBindFramebuffer(36008, srcFbo);
         GlStateManager._glBindFramebuffer(36009, dstFbo);
         drainGlErrors();
         GL30.glBlitFramebuffer(0, 0, w, h, 0, 0, w, h, 256, 9728);
         checkGlError("blitDepth");
      } finally {
         restoreFramebufferBindings(previous);
      }
   }

   public static void bindRead(int fbo) {
      GlStateManager._glBindFramebuffer(36008, fbo);
   }

   public static int tempColorFbo(int colorTexture) {
      int[] previous = framebufferBindings();
      int fbo = GL30.glGenFramebuffers();
      try {
         GlStateManager._glBindFramebuffer(36160, fbo);
         GL30.glFramebufferTexture2D(36160, 36064, 3553, colorTexture, 0);
         return fbo;
      } catch (RuntimeException exception) {
         GL30.glDeleteFramebuffers(fbo);
         throw exception;
      } finally {
         restoreFramebufferBindings(previous);
      }
   }

   public static void releaseTempFbo(int fbo) {
      GlStateManager._glDeleteFramebuffers(fbo);
   }

   private static int[] framebufferBindings() {
      return new int[]{GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING),
            GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING)};
   }

   private static void restoreFramebufferBindings(int[] bindings) {
      GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, bindings[0]);
      GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, bindings[1]);
   }

   public static boolean onRenderThread() {
      return RenderSystem.isOnRenderThread();
   }

   public void destroy() {
      for(int id : this.programs.values()) {
         GL20.glDeleteProgram(id);
      }

      this.programs.clear();
      if (this.ubo != 0) {
         GL15.glDeleteBuffers(this.ubo);
         this.ubo = 0;
      }

      if (this.vao != 0) {
         GL30.glDeleteVertexArrays(this.vao);
         this.vao = 0;
      }
      if (this.linearSampler != 0) {
         GL33.glDeleteSamplers(this.linearSampler);
         this.linearSampler = 0;
      }
      if (this.nearestSampler != 0) {
         GL33.glDeleteSamplers(this.nearestSampler);
         this.nearestSampler = 0;
      }

   }

   public static void destroyInstance() {
      if (instance != null) {
         instance.destroy();
         instance = null;
      }
   }

   private static record GlState(int drawFbo, int readFbo, int vpX, int vpY, int vpW,
                                 int vpH, int program, int vao, int activeTexture,
                                 int[] textureBindings, int[] samplerBindings,
                                 boolean blend, int blendSrcRgb, int blendDstRgb,
                                 int blendSrcAlpha, int blendDstAlpha,
                                 boolean depthTest, boolean depthMask,
                                 boolean cull, boolean scissor, boolean colorRed,
                                 boolean colorGreen, boolean colorBlue, boolean colorAlpha,
                                 int uniformBuffer, int indexedUniformBuffer) {
   }
}
