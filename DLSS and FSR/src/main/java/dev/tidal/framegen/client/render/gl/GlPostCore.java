package dev.tidal.framegen.client.render.gl;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.tidal.framegen.TidalFrameGen;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL31;

public final class GlPostCore {
   public static final int FSR_UBO_SIZE = 32;
   public static final int RCAS_UBO_SIZE = 16;
   public static final int FG_UBO_SIZE = 128;
   private static final int UBO_BINDING = 4;
   private static GlPostCore instance;
   private final Map<String, Integer> programs = new HashMap();
   private static final IntBuffer VIEWPORT_SCRATCH = BufferUtils.createIntBuffer(4);
   private int vao = GL30.glGenVertexArrays();
   private int ubo;
   private final FloatBuffer uboScratch = BufferUtils.createFloatBuffer(32);
   private static final String VS_SRC = "#version 330\nout vec2 texCoord;\nvoid main() {\n    vec2 pos = vec2(float((gl_VertexID << 1) & 2), float(gl_VertexID & 2)) * 2.0 - 1.0;\n    texCoord = pos * 0.5 + 0.5;\n    gl_Position = vec4(pos, 0.0, 1.0);\n}\n";

   public static GlPostCore get() {
      if (instance == null) {
         instance = new GlPostCore();
      }

      return instance;
   }

   private GlPostCore() {
      GL30.glBindVertexArray(this.vao);
      int vbo = GL15.glGenBuffers();
      GL15.glBindBuffer(34962, vbo);
      GL15.glBufferData(34962, new float[]{0.0F, 0.0F, 0.0F}, 35044);
      GL15.glBindBuffer(34962, 0);
      GL30.glBindVertexArray(0);
      this.ubo = GL15.glGenBuffers();
      GL15.glBindBuffer(35345, this.ubo);
      GL15.glBufferData(35345, 128L, 35048);
      GL15.glBindBuffer(35345, 0);
   }

   public static int createColorTexture(int w, int h, boolean linear) {
      int tex = GL11.glGenTextures();
      GL11.glBindTexture(3553, tex);
      GL11.glTexImage2D(3553, 0, 32856, w, h, 0, 6408, 5121, (ByteBuffer)null);
      GL11.glTexParameteri(3553, 10241, linear ? 9729 : 9728);
      GL11.glTexParameteri(3553, 10240, linear ? 9729 : 9728);
      GL11.glTexParameteri(3553, 10242, 33071);
      GL11.glTexParameteri(3553, 10243, 33071);
      GlStateManager._bindTexture(0);
      return tex;
   }

   public static int createDepthTexture(int w, int h) {
      int tex = GL11.glGenTextures();
      GlStateManager._bindTexture(tex);
      GL11.glTexImage2D(3553, 0, 33190, w, h, 0, 6402, 5126, (ByteBuffer)null);
      GL11.glTexParameteri(3553, 10241, 9728);
      GL11.glTexParameteri(3553, 10240, 9728);
      GL11.glTexParameteri(3553, 10242, 33071);
      GL11.glTexParameteri(3553, 10243, 33071);
      GlStateManager._bindTexture(0);
      return tex;
   }

   public static void copyDepthFromCurrentFb(int depthTex, int w, int h) {
      GlStateManager._bindTexture(depthTex);
      GL11.glCopyTexSubImage2D(3553, 0, 0, 0, 0, 0, w, h);
      GlStateManager._bindTexture(0);
   }

   public static void attachDepthTexture(int fbo, int depthTex) {
      GlStateManager._glBindFramebuffer(36160, fbo);
      GL30.glFramebufferTexture2D(36160, 36096, 3553, depthTex, 0);
      GlStateManager._glBindFramebuffer(36160, 0);
   }

   public static void detachDepthTexture(int fbo) {
      GlStateManager._glBindFramebuffer(36160, fbo);
      GL30.glFramebufferTexture2D(36160, 36096, 3553, 0, 0);
      GlStateManager._glBindFramebuffer(36160, 0);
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
      GL15.glBindBuffer(35345, this.ubo);
      GL15.glBufferSubData(35345, 0L, this.uboScratch);
            GL15.glBindBuffer(35345, 0);
   }

   public void bindUbo() {
      GL31.glBindBufferBase(35345, 4, this.ubo);
   }

   private static GlState captureState() {
      VIEWPORT_SCRATCH.clear();
      GL11.glGetIntegerv(2978, VIEWPORT_SCRATCH);
      return new GlState(GL11.glGetInteger(36006), VIEWPORT_SCRATCH.get(0), VIEWPORT_SCRATCH.get(1), VIEWPORT_SCRATCH.get(2), VIEWPORT_SCRATCH.get(3), GL11.glIsEnabled(3042), GL11.glIsEnabled(2929), GL11.glGetBoolean(2930), GL11.glIsEnabled(2884));
   }

   private static void restoreState(GlState s) {
      GlStateManager._glBindFramebuffer(36160, s.fbo());
      GlStateManager._viewport(s.vpX(), s.vpY(), s.vpW(), s.vpH());
      if (s.blend()) {
         GlStateManager._enableBlend();
      } else {
         GlStateManager._disableBlend();
      }

      if (s.depthTest()) {
         GlStateManager._enableDepthTest();
      } else {
         GlStateManager._disableDepthTest();
      }

      GlStateManager._depthMask(s.depthMask());
      if (s.cull()) {
         GlStateManager._enableCull();
      } else {
         GlStateManager._disableCull();
      }

   }

   public void runPass(int program, int dstFbo, int w, int h, String[] samplers, int[] textures, boolean linear) {
      GlState prev = captureState();
      GlStateManager._glBindFramebuffer(36160, dstFbo);
      if (dstFbo != 0) {
         GL20.glDrawBuffers(36064);
      }

      GlStateManager._viewport(0, 0, w, h);
      GlStateManager._disableBlend();
      GlStateManager._disableDepthTest();
      GlStateManager._depthMask(false);
      GlStateManager._disableCull();
      this.bindUbo();
      GlStateManager._glUseProgram(program);

      for(int i = 0; i < samplers.length; ++i) {
         int loc = GL20.glGetUniformLocation(program, samplers[i]);
         if (loc >= 0) {
            GL13.glActiveTexture('蓀' + i);
            GlStateManager._bindTexture(textures[i]);
            int filter = linear ? 9729 : 9728;
            GL11.glTexParameteri(3553, 10241, filter);
            GL11.glTexParameteri(3553, 10240, filter);
            GL20.glUniform1i(loc, i);
         }
      }

      GL30.glBindVertexArray(this.vao);
      GL11.glDrawArrays(4, 0, 3);
      GL30.glBindVertexArray(0);
      GlStateManager._glUseProgram(0);

      for(int i = samplers.length - 1; i >= 0; --i) {
         GL13.glActiveTexture('蓀' + i);
         GlStateManager._bindTexture(0);
      }

      GL13.glActiveTexture(33984);
      restoreState(prev);
   }

   public static void clearColorAndDepth(int fbo, boolean depth) {
      GlStateManager._glBindFramebuffer(36160, fbo);
      GlStateManager._clearColor(0.0F, 0.0F, 0.0F, 1.0F);
      GL11.glClear(16384 | (depth ? 256 : 0));
      GlStateManager._glBindFramebuffer(36160, 0);
   }

   public static void readColor(int fbo, int w, int h, ByteBuffer into) {
      int prev = GL11.glGetInteger(36010);
      GlStateManager._glBindFramebuffer(36008, fbo);
      GL11.glReadPixels(0, 0, w, h, 6408, 5121, into);
      GlStateManager._glBindFramebuffer(36008, prev);
   }

   public static void blitColor(int srcFbo, int dstFbo, int w, int h) {
      GlStateManager._glBindFramebuffer(36008, srcFbo);
      GlStateManager._glBindFramebuffer(36009, dstFbo);
      GL30.glBlitFramebuffer(0, 0, w, h, 0, 0, w, h, 16384, 9728);
      GlStateManager._glBindFramebuffer(36008, 0);
      GlStateManager._glBindFramebuffer(36009, 0);
   }

   public static void blitDepth(int srcFbo, int dstFbo, int w, int h) {
      GlStateManager._glBindFramebuffer(36008, srcFbo);
      GlStateManager._glBindFramebuffer(36009, dstFbo);
      GL30.glBlitFramebuffer(0, 0, w, h, 0, 0, w, h, 256, 9728);
      GlStateManager._glBindFramebuffer(36008, 0);
      GlStateManager._glBindFramebuffer(36009, 0);
   }

   public static void bindRead(int fbo) {
      GlStateManager._glBindFramebuffer(36008, fbo);
   }

   public static int tempColorFbo(int colorTexture) {
      int fbo = GL30.glGenFramebuffers();
      GlStateManager._glBindFramebuffer(36160, fbo);
      GL30.glFramebufferTexture2D(36160, 36064, 3553, colorTexture, 0);
      GlStateManager._glBindFramebuffer(36160, 0);
      return fbo;
   }

   public static void releaseTempFbo(int fbo) {
      GlStateManager._glDeleteFramebuffers(fbo);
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

   }

   private static record GlState(int fbo, int vpX, int vpY, int vpW, int vpH, boolean blend, boolean depthTest, boolean depthMask, boolean cull) {
   }
}
