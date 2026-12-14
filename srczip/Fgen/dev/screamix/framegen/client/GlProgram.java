package dev.screamix.framegen.client;

import java.nio.FloatBuffer;
import java.util.HashMap;
import java.util.Map;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryStack;

public final class GlProgram implements AutoCloseable {
   private final String name;
   private final int id;
   private final Map<String, Integer> uniformCache = new HashMap();

   private GlProgram(String name, int id) {
      this.name = name;
      this.id = id;
   }

   public static GlProgram compile(String name, String vertexSource, String fragmentSource, String... fragDataNames) {
      int vs = compileStage(35633, vertexSource, name + " (vertex)");

      int fs;
      try {
         fs = compileStage(35632, fragmentSource, name + " (fragment)");
      } catch (RuntimeException e) {
         GL20.glDeleteShader(vs);
         throw e;
      }

      int program = GL20.glCreateProgram();
      GL20.glAttachShader(program, vs);
      GL20.glAttachShader(program, fs);

      for(int i = 0; i < fragDataNames.length; ++i) {
         GL30.glBindFragDataLocation(program, i, fragDataNames[i]);
      }

      GL20.glLinkProgram(program);
      boolean linked = GL20.glGetProgrami(program, 35714) != 0;
      String log = GL20.glGetProgramInfoLog(program);
      GL20.glDetachShader(program, vs);
      GL20.glDetachShader(program, fs);
      GL20.glDeleteShader(vs);
      GL20.glDeleteShader(fs);
      if (!linked) {
         GL20.glDeleteProgram(program);
         throw new IllegalStateException("FrameGen: failed to link program '" + name + "':\n" + log);
      } else {
         return new GlProgram(name, program);
      }
   }

   private static int compileStage(int type, String source, String what) {
      int shader = GL20.glCreateShader(type);
      GL20.glShaderSource(shader, source);
      GL20.glCompileShader(shader);
      if (GL20.glGetShaderi(shader, 35713) == 0) {
         String log = GL20.glGetShaderInfoLog(shader);
         GL20.glDeleteShader(shader);
         throw new IllegalStateException("FrameGen: failed to compile " + what + ":\n" + log);
      } else {
         return shader;
      }
   }

   public void use() {
      GL20.glUseProgram(this.id);
   }

   private int uniform(String uniformName) {
      return (Integer)this.uniformCache.computeIfAbsent(uniformName, (n) -> GL20.glGetUniformLocation(this.id, n));
   }

   public void setInt(String uniformName, int value) {
      int loc = this.uniform(uniformName);
      if (loc >= 0) {
         GL20.glUniform1i(loc, value);
      }

   }

   public void setFloat(String uniformName, float value) {
      int loc = this.uniform(uniformName);
      if (loc >= 0) {
         GL20.glUniform1f(loc, value);
      }

   }

   public void setVec2(String uniformName, float x, float y) {
      int loc = this.uniform(uniformName);
      if (loc >= 0) {
         GL20.glUniform2f(loc, x, y);
      }

   }

   public void setVec3(String uniformName, float x, float y, float z) {
      int loc = this.uniform(uniformName);
      if (loc >= 0) {
         GL20.glUniform3f(loc, x, y, z);
      }

   }

   public void setIVec2(String uniformName, int x, int y) {
      int loc = this.uniform(uniformName);
      if (loc >= 0) {
         GL20.glUniform2i(loc, x, y);
      }

   }

   public void setMatrix(String uniformName, Matrix4f matrix) {
      int loc = this.uniform(uniformName);
      if (loc >= 0) {
         MemoryStack stack = MemoryStack.stackPush();

         try {
            FloatBuffer buffer = stack.mallocFloat(16);
            matrix.get(buffer);
            GL20.glUniformMatrix4fv(loc, false, buffer);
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

      }
   }

   public String getName() {
      return this.name;
   }

   public void close() {
      GL20.glDeleteProgram(this.id);
      this.uniformCache.clear();
   }
}
