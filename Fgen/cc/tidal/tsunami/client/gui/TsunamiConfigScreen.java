package cc.tidal.tsunami.client.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Checkbox;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import cc.tidal.tsunami.config.TsunamiConfig;

public final class TsunamiConfigScreen extends Screen {
   private static final int COLUMN_WIDTH = 320;
   private final Screen parent;
   private Button generatedFramesButton;
   private boolean dirty;

   public TsunamiConfigScreen(Screen parent) {
      super(Component.translatable("tsunami.config.title"));
      this.parent = parent;
   }

   private int left() {
      return this.width / 2 - COLUMN_WIDTH / 2;
   }

   protected void init() {
      super.init();
      int left = this.left();

      this.addRenderableWidget(new Label(left, 44, Component.translatable("tsunami.config.section.framegen")));
      this.addRenderableWidget(Checkbox.builder(Component.translatable("tsunami.config.framegen"), this.font)
            .pos(left, 62)
            .maxWidth(COLUMN_WIDTH)
            .selected(TsunamiConfig.frameGeneration())
            .onValueChange((box, value) -> {
               TsunamiConfig.setFrameGeneration(value);
               this.dirty = true;
            })
            .build());

      this.generatedFramesButton = this.addRenderableWidget(Button.builder(Component.empty(), button -> this.cycleGeneratedFrames())
            .bounds(left, 86, COLUMN_WIDTH, 20)
            .build());
      this.updateGeneratedFramesButton();

      this.addRenderableWidget(Checkbox.builder(Component.translatable("tsunami.config.performance_stats"), this.font)
            .pos(left, 110)
            .maxWidth(COLUMN_WIDTH)
            .selected(TsunamiConfig.showPerformanceStats())
            .onValueChange((box, value) -> {
               TsunamiConfig.setShowPerformanceStats(value);
               this.dirty = true;
            })
            .build());

      this.addRenderableWidget(Button.builder(Component.translatable("gui.done"), button -> this.onClose())
            .bounds(this.width / 2 - 100, this.height - 32, 200, 20)
            .build());
   }

   private void cycleGeneratedFrames() {
      int next = switch (TsunamiConfig.frameGenMultiplier()) {
         case 2 -> 4;
         case 4 -> 6;
         default -> 2;
      };
      TsunamiConfig.setFrameGenMultiplier(next);
      TsunamiConfig.setFrameGenMode(next == 2
            ? TsunamiConfig.FrameGenMode.DEPTH_REPROJECT
            : TsunamiConfig.FrameGenMode.MOTION_VECTORS);
      this.updateGeneratedFramesButton();
      this.dirty = true;
   }

   private void updateGeneratedFramesButton() {
      this.generatedFramesButton.setMessage(Component.translatable(
            "tsunami.config.generated_frames",
            TsunamiConfig.frameGenMultiplier()));
   }

   public void extractRenderState(GuiGraphicsExtractor guiGraphics, int mouseX, int mouseY, float partialTick) {
      super.extractRenderState(guiGraphics, mouseX, mouseY, partialTick);
      guiGraphics.centeredText(this.font, this.title, this.width / 2, 16, 16777215);
   }

   public void onClose() {
      if (this.dirty) {
         TsunamiConfig.save();
         this.dirty = false;
      }
      Minecraft.getInstance().gui.setScreen(this.parent);
   }

   public boolean isPauseScreen() {
      return false;
   }

   private static final class Label extends AbstractWidget {
      private final Component text;

      private Label(int x, int y, Component text) {
         super(x, y, COLUMN_WIDTH, 12, Component.empty());
         this.text = text;
      }

      protected void extractWidgetRenderState(GuiGraphicsExtractor guiGraphics, int mouseX, int mouseY, float partialTick) {
         guiGraphics.text(Minecraft.getInstance().font, this.text, this.getX(), this.getY(), 10526880, false);
      }

      public void updateWidgetNarration(NarrationElementOutput narrationElementOutput) {
      }
   }
}
