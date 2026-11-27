package dev.tidal.framegen.client.gui;

import dev.tidal.framegen.config.TidalFrameGenConfig;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.class_1144;
import net.minecraft.class_2561;
import net.minecraft.class_310;
import net.minecraft.class_332;
import net.minecraft.class_339;
import net.minecraft.class_342;
import net.minecraft.class_3532;
import net.minecraft.class_357;
import net.minecraft.class_4185;
import net.minecraft.class_4286;
import net.minecraft.class_437;
import net.minecraft.class_5244;
import net.minecraft.class_6382;

public final class TidalFrameGenScreen extends class_437 {
   private static final int MAX_COLUMN_WIDTH = 310;
   private static final int CONTENT_TOP = 34;
   private static final int CONTENT_HEIGHT = 264;
   private static final int FOOTER_HEIGHT = 52;
   private final class_437 parent;
   private final List<class_339> contentWidgets = new ArrayList();
   private final List<Integer> contentWidgetY = new ArrayList();
   private class_4185 frameGenModeButton;
   private FrameGenMultiplierSlider frameGenMultSlider;
   private class_342 widthBox;
   private class_342 heightBox;
   private boolean syncingFields;
   private int columnLeft;
   private int columnWidth;
   private int scrollOffset;
   private int viewportBottom;

   public TidalFrameGenScreen(class_437 parent) {
      super(class_2561.method_43471("tidal.framegen.config.title"));
      this.parent = parent;
   }

   protected void method_25426() {
      super.method_25426();
      this.contentWidgets.clear();
      this.contentWidgetY.clear();
      this.scrollOffset = 0;
      this.columnWidth = Math.max(1, Math.min(310, this.field_22789 - 24));
      this.columnLeft = (this.field_22789 - this.columnWidth) / 2;
      this.viewportBottom = Math.max(35, this.field_22790 - 52);
      this.addContentWidget(class_4286.method_54787(class_2561.method_43471("tidal.framegen.config.enabled"), this.field_22793).method_54789(this.columnLeft, 38).method_54794(TidalFrameGenConfig.enabled()).method_54791((box, value) -> TidalFrameGenConfig.setEnabled(value)).method_54788(), 4);
      this.addContentWidget(class_4286.method_54787(class_2561.method_43471("tidal.framegen.config.framegen"), this.field_22793).method_54789(this.columnLeft, 60).method_54794(TidalFrameGenConfig.frameGeneration()).method_54791((box, value) -> TidalFrameGenConfig.setFrameGeneration(value)).method_54788(), 26);
      this.frameGenModeButton = (class_4185)this.addContentWidget(class_4185.method_46430(class_2561.method_43473(), (b) -> this.onFrameGenModeClicked()).method_46434(this.columnLeft + 20, 82, Math.max(1, this.columnWidth - 20), 18).method_46431(), 48);
      this.updateFrameGenModeButton();
      this.frameGenMultSlider = (FrameGenMultiplierSlider)this.addContentWidget(new FrameGenMultiplierSlider(this.columnLeft, 104, this.columnWidth, 18), 70);
      this.addContentWidget(new ScaleSlider(this.columnLeft, 130, this.columnWidth, 18), 96);
      this.addContentWidget(new Label(this.columnLeft, 154, this.columnWidth, class_2561.method_43471("tidal.framegen.config.resolution_label")), 120);
      int fieldGap = 24;
      int fieldWidth = Math.max(1, (this.columnWidth - fieldGap) / 2);
      this.addContentWidget(new Label(this.columnLeft, 168, fieldWidth, class_2561.method_43471("tidal.framegen.config.width")), 134);
      this.addContentWidget(new Label(this.columnLeft + fieldWidth + fieldGap, 168, fieldWidth, class_2561.method_43471("tidal.framegen.config.height")), 134);
      this.widthBox = (class_342)this.addContentWidget(this.createSizeBox(this.columnLeft, 182, fieldWidth), 148);
      this.heightBox = (class_342)this.addContentWidget(this.createSizeBox(this.columnLeft + fieldWidth + fieldGap, 182, fieldWidth), 148);
      this.widthBox.method_1852(TidalFrameGenConfig.overrideWidth() > 0 ? Integer.toString(TidalFrameGenConfig.overrideWidth()) : "");
      this.heightBox.method_1852(TidalFrameGenConfig.overrideHeight() > 0 ? Integer.toString(TidalFrameGenConfig.overrideHeight()) : "");
      this.addContentWidget(new Label(this.columnLeft + fieldWidth + 4, 186, fieldGap - 8, class_2561.method_43470("×")), 152);
      this.addContentWidget(new Label(this.columnLeft, 204, this.columnWidth, class_2561.method_43471("tidal.framegen.config.resolution_hint")), 170);
      this.addContentWidget(class_4286.method_54787(class_2561.method_43471("tidal.framegen.config.aspect_lock"), this.field_22793).method_54789(this.columnLeft, 220).method_54794(TidalFrameGenConfig.lockAspectRatio()).method_54791((box, value) -> TidalFrameGenConfig.setLockAspectRatio(value)).method_54788(), 186);
      this.addContentWidget(new Label(this.columnLeft, 248, this.columnWidth, class_2561.method_43471("tidal.framegen.config.sharpness_label")), 214);
      this.addContentWidget(new SharpnessSlider(this.columnLeft, 262, this.columnWidth, 18), 228);
      this.addContentWidget(new Label(this.columnLeft, 288, this.columnWidth, class_2561.method_43471("tidal.framegen.config.note")), 254);
      this.method_37063(class_4185.method_46430(class_5244.field_24334, (b) -> this.method_25419()).method_46434(this.field_22789 / 2 - 100, this.field_22790 - 28, 200, 20).method_46431());
      this.updateContentPositions();
   }

   private <T extends class_339> T addContentWidget(T widget, int y) {
      this.method_37063(widget);
      this.contentWidgets.add(widget);
      this.contentWidgetY.add(y);
      return widget;
   }

   private int maxScroll() {
      return Math.max(0, 264 - (this.viewportBottom - 34));
   }

   private void updateContentPositions() {
      boolean motionVectors = TidalFrameGenConfig.frameGenMode() == TidalFrameGenConfig.FrameGenMode.MOTION_VECTORS;

      for(int i = 0; i < this.contentWidgets.size(); ++i) {
         class_339 widget = (class_339)this.contentWidgets.get(i);
         int y = 34 + (Integer)this.contentWidgetY.get(i) - this.scrollOffset;
         widget.method_46419(y);
         boolean modeVisible = widget != this.frameGenMultSlider || motionVectors;
         boolean inViewport = y >= 34 && y + widget.method_25364() <= this.viewportBottom;
         widget.field_22764 = modeVisible && inViewport;
      }

   }

   public boolean method_25401(double mouseX, double mouseY, double scrollX, double scrollY) {
      if (mouseY >= (double)34.0F && mouseY < (double)this.viewportBottom && this.maxScroll() > 0) {
         int previous = this.scrollOffset;
         this.scrollOffset = class_3532.method_15340(this.scrollOffset - (int)Math.signum(scrollY) * 18, 0, this.maxScroll());
         if (this.scrollOffset != previous) {
            this.updateContentPositions();
            return true;
         }
      }

      return super.method_25401(mouseX, mouseY, scrollX, scrollY);
   }

   private void onFrameGenModeClicked() {
      TidalFrameGenConfig.FrameGenMode next = TidalFrameGenConfig.frameGenMode() == TidalFrameGenConfig.FrameGenMode.DEPTH_REPROJECT ? TidalFrameGenConfig.FrameGenMode.MOTION_VECTORS : TidalFrameGenConfig.FrameGenMode.DEPTH_REPROJECT;
      TidalFrameGenConfig.setFrameGenMode(next);
      this.updateContentPositions();
      this.updateFrameGenModeButton();
   }

   private void updateFrameGenModeButton() {
      String key = TidalFrameGenConfig.frameGenMode() == TidalFrameGenConfig.FrameGenMode.MOTION_VECTORS ? "tidal.framegen.config.mode.motion_vectors" : "tidal.framegen.config.mode.depth_reprojection";
      this.frameGenModeButton.method_25355(class_2561.method_43471(key));
   }

   public void method_25394(class_332 graphics, int mouseX, int mouseY, float partialTick) {
      super.method_25394(graphics, mouseX, mouseY, partialTick);
      graphics.method_27534(this.field_22793, this.field_22785, this.field_22789 / 2, 14, 16777215);
      if (this.maxScroll() > 0) {
         graphics.method_27534(this.field_22793, class_2561.method_43471("tidal.framegen.config.scroll_hint"), this.field_22789 / 2, this.viewportBottom + 2, 10526880);
      }

   }

   public void method_25419() {
      TidalFrameGenConfig.save();
      this.field_22787.method_1507(this.parent);
   }

   private class_342 createSizeBox(int x, int y, int w) {
      class_342 box = new class_342(this.field_22793, x, y, w, 18, class_2561.method_43473());
      box.method_1880(4);
      box.method_1890((s) -> s.isEmpty() || s.chars().allMatch(Character::isDigit));
      box.method_1863((s) -> this.onSizeBoxChanged(box, s));
      return box;
   }

   private void onSizeBoxChanged(class_342 box, String text) {
      if (!this.syncingFields) {
         try {
            int value = text.isEmpty() ? 0 : Integer.parseInt(text);
            if (box == this.widthBox) {
               TidalFrameGenConfig.setOverrideWidth(value);
               this.syncHeightFromWidth();
            } else {
               TidalFrameGenConfig.setOverrideHeight(value);
               this.syncWidthFromHeight();
            }
         } catch (NumberFormatException var4) {
         }

      }
   }

   private void syncHeightFromWidth() {
      class_310 mc = class_310.method_1551();
      int winW = mc.method_22683().method_4489();
      int winH = mc.method_22683().method_4506();
      this.syncingFields = true;
      if (TidalFrameGenConfig.lockAspectRatio() && TidalFrameGenConfig.overrideWidth() > 0) {
         int h = (int)Math.round((double)TidalFrameGenConfig.overrideWidth() * (double)winH / (double)winW);
         TidalFrameGenConfig.setOverrideHeight(h);
         this.heightBox.method_1852(String.valueOf(h));
      }

      this.syncingFields = false;
   }

   private void syncWidthFromHeight() {
      class_310 mc = class_310.method_1551();
      int winW = mc.method_22683().method_4489();
      int winH = mc.method_22683().method_4506();
      this.syncingFields = true;
      if (TidalFrameGenConfig.lockAspectRatio() && TidalFrameGenConfig.overrideHeight() > 0) {
         int w = (int)Math.round((double)TidalFrameGenConfig.overrideHeight() * (double)winW / (double)winH);
         TidalFrameGenConfig.setOverrideWidth(w);
         this.widthBox.method_1852(String.valueOf(w));
      }

      this.syncingFields = false;
   }

   private static class Label extends class_339 {
      protected Label(int x, int y, int w, class_2561 message) {
         super(x, y, w, 10, message);
      }

      protected void method_48579(class_332 graphics, int mouseX, int mouseY, float partialTick) {
         graphics.method_44379(this.method_46426(), this.method_46427(), this.method_46426() + this.field_22758, this.method_46427() + this.field_22759);
         graphics.method_27535(class_310.method_1551().field_1772, this.method_25369(), this.method_46426(), this.method_46427() + 1, 10526880);
         graphics.method_44380();
      }

      public void method_25354(class_1144 soundManager) {
      }

      protected void method_47399(class_6382 output) {
      }
   }

   private class ScaleSlider extends class_357 {
      protected ScaleSlider(int x, int y, int w, int h) {
         super(x, y, w, h, class_2561.method_43473(), (TidalFrameGenConfig.scalePercent() - (double)25.0F) / (double)75.0F);
         this.method_25346();
      }

      protected void method_25346() {
         this.method_25355(class_2561.method_43469("tidal.framegen.config.scale", new Object[]{(int)Math.round(this.field_22753 * (double)75.0F + (double)25.0F)}));
      }

      protected void method_25344() {
         TidalFrameGenConfig.setScalePercent(this.field_22753 * (double)75.0F + (double)25.0F);
      }
   }

   private class FrameGenMultiplierSlider extends class_357 {
      protected FrameGenMultiplierSlider(int x, int y, int w, int h) {
         super(x, y, w, h, class_2561.method_43473(), (double)(TidalFrameGenConfig.frameGenMultiplier() - 2) / (double)4.0F);
         this.method_25346();
      }

      private int selected() {
         return (int)Math.round(this.field_22753 * (double)4.0F + (double)2.0F);
      }

      protected void method_25346() {
         this.method_25355(class_2561.method_43469("tidal.framegen.config.multiplier", new Object[]{this.selected()}));
      }

      protected void method_25344() {
         TidalFrameGenConfig.setFrameGenMultiplier(this.selected());
      }
   }

   private class SharpnessSlider extends class_357 {
      protected SharpnessSlider(int x, int y, int w, int h) {
         super(x, y, w, h, class_2561.method_43473(), TidalFrameGenConfig.rcasSharpening() / (double)100.0F);
         this.method_25346();
      }

      protected void method_25346() {
         this.method_25355(class_2561.method_43469("tidal.framegen.config.sharpness", new Object[]{(int)Math.round(this.field_22753 * (double)100.0F)}));
      }

      protected void method_25344() {
         TidalFrameGenConfig.setRcasSharpening(this.field_22753 * (double)100.0F);
      }
   }
}
