package dev.cloudmc.voice;

import dev.cloudmc.Cloud;
import dev.cloudmc.gui.hudeditor.impl.HudMod;
import dev.cloudmc.helpers.ResolutionHelper;
import dev.cloudmc.helpers.render.GLHelper;
import dev.cloudmc.helpers.render.Helper2D;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.minecraft.class_332;
import net.minecraft.class_9779;

@Environment(EnvType.CLIENT)
public class VoiceHud extends HudMod implements HudElement {
   private static final int SIZE = 26;
   private static final int MARGIN = 8;
   private int lastGuiWidth = -1;
   private int lastGuiHeight = -1;

   public VoiceHud(String var1, int var2, int var3) {
      super(var1, var2, var3);
      this.setW(26);
      this.setH(26);
   }

   @Override
   public void applyDefaultPosition() {
      int var1 = ResolutionHelper.getHeight();
      if (var1 > 0) {
         this.setX(8);
         this.setY(var1 - this.visualH() - 8);
         this.setPositioned(true);
      }
   }

   public void render(class_332 var1, class_9779 var2) {
      this.updateSize();
      this.ensurePlaced();
      GLHelper.startScale(var1, this.getX(), this.getY(), this.getSize());
      if (Cloud.INSTANCE.modManager.getMod(this.getName()) != null && Cloud.INSTANCE.modManager.getMod(this.getName()).isToggled() && VoiceChatMod.showHud()) {
         this.draw(var1, false);
      }

      GLHelper.endScale(var1);
   }

   @Override
   public void renderMod(class_332 var1, int var2, int var3) {
      this.updateSize();
      this.ensurePlaced();
      GLHelper.startScale(var1, this.getX(), this.getY(), this.getSize());
      if (this.shouldRender()) {
         this.draw(var1, true);
         super.renderMod(var1, var2, var3);
      }

      GLHelper.endScale(var1);
   }

   private void ensurePlaced() {
      int var1 = ResolutionHelper.getWidth();
      int var2 = ResolutionHelper.getHeight();
      if (var1 > 0 && var2 > 0) {
         if (!this.isPositioned()) {
            this.applyDefaultPosition();
         } else if (var1 != this.lastGuiWidth || var2 != this.lastGuiHeight) {
            this.setX(Math.max(0, Math.min(this.getX(), var1 - this.visualW())));
            this.setY(Math.max(0, Math.min(this.getY(), var2 - this.visualH())));
         }

         this.lastGuiWidth = var1;
         this.lastGuiHeight = var2;
      }
   }

   private void updateSize() {
      this.setW(26);
      this.setH(26);
   }

   private void draw(class_332 var1, boolean var2) {
      VoiceIcons.State var3;
      if (var2) {
         var3 = VoiceIcons.State.SPEAKING;
      } else {
         VoiceClient var4 = VoiceClient.get();
         if (var4.isDeafened()) {
            var3 = VoiceIcons.State.DEAFENED;
         } else if (var4.isMuted()) {
            var3 = VoiceIcons.State.MUTED;
         } else {
            if (!var4.isTalking()) {
               return;
            }

            var3 = VoiceIcons.State.SPEAKING;
         }
      }

      Helper2D.drawRoundedRectangle(var1, this.getX() - 2, this.getY() - 2, 30, 30, 5, 1073741824, 0);
      VoiceIcons.draw(var1, var3, this.getX(), this.getY(), 26);
   }
}
