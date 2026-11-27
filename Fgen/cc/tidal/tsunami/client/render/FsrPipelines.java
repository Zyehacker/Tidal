package cc.tidal.tsunami.client.render;

import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.BindGroupLayout;
import com.mojang.blaze3d.pipeline.DepthStencilState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.PrimitiveTopology;
import com.mojang.blaze3d.platform.CompareOp;
import com.mojang.blaze3d.platform.PolygonMode;
import com.mojang.blaze3d.shaders.UniformType;
import net.minecraft.resources.Identifier;

public final class FsrPipelines {
   private static final DepthStencilState NO_DEPTH;
   public static final RenderPipeline EASU;
   public static final RenderPipeline RCAS;
   public static final RenderPipeline FRAME_GEN_WARP;
   public static final RenderPipeline FRAME_GEN_MVEC;
   public static final RenderPipeline FRAME_GEN_WARP_MV;

   private FsrPipelines() {
   }

   private static RenderPipeline create(String name, String uniform, String... samplers) {
      BindGroupLayout.Builder layout = BindGroupLayout.builder();
      for (String sampler : samplers) {
         layout.withSampler(sampler);
      }
      layout.withUniform(uniform, UniformType.UNIFORM_BUFFER);

      Identifier id = Identifier.fromNamespaceAndPath("tsunami", name);
      return RenderPipeline.builder(new RenderPipeline.Snippet[0])
            .withLocation(id)
            .withVertexShader("core/screenquad")
            .withFragmentShader(id)
            .withBindGroupLayout(layout.build())
            .withPolygonMode(PolygonMode.FILL)
            .withCull(false)
            .withColorTargetState(ColorTargetState.DEFAULT)
            .withDepthStencilState(NO_DEPTH)
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .build();
   }

   static {
      NO_DEPTH = new DepthStencilState(CompareOp.ALWAYS_PASS, false);
      EASU = create("fsr_easu", "FsrConfig", "InSampler");
      RCAS = create("fsr_rcas", "FsrConfig", "InSampler");
      FRAME_GEN_WARP = create("fg_warp", "FgParams", "InSampler", "HudSampler", "DepthSampler", "PrevHudSampler", "WorldDstSampler", "HandDepthSampler");
      FRAME_GEN_MVEC = create("fg_mvec", "FgConfig", "DepthSampler");
      FRAME_GEN_WARP_MV = create("fg_warp_mv", "FgParams", "InSampler", "HudSampler", "MvSampler", "PrevHudSampler", "WorldDstSampler", "HandDepthSampler", "CurrentHandDepthSampler");
   }
}
