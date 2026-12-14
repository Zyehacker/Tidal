package dev.cloudmc.voice;

import dev.cloudmc.Cloud;
import dev.cloudmc.feature.mod.Mod;
import dev.cloudmc.feature.mod.Type;
import dev.cloudmc.feature.setting.Setting;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;

@Environment(EnvType.CLIENT)
public class VoiceChatMod extends Mod {
   public static final String NAME = "Voice Chat";
   private static VoiceChatMod instance;

   public VoiceChatMod() {
      super("Voice Chat", "Proximity voice on any server, in a LAN world or through World LAN. Only Limyrx clients can hear each other.", Type.Mechanic);
      Cloud.INSTANCE.settingManager.addSetting(new Setting("Microphone", this, true));
      Cloud.INSTANCE.settingManager.addSetting(new Setting("Mute Microphone", this, true));
      Cloud.INSTANCE.settingManager.addSetting(new Setting("Deafen", this, false));
      Cloud.INSTANCE.settingManager.addSetting(new Setting("Push To Talk", this, false));
      Cloud.INSTANCE.settingManager.addSetting(new Setting("Push To Talk Key", this, 66));
      Cloud.INSTANCE.settingManager.addSetting(new Setting("Mute Key", this, 86));
      Cloud.INSTANCE.settingManager.addSetting(new Setting("Deafen Key", this, 78));
      Cloud.INSTANCE.settingManager.addSetting(new Setting("Input Volume", this, 200.0F, 100.0F));
      Cloud.INSTANCE.settingManager.addSetting(new Setting("Output Volume", this, 200.0F, 100.0F));
      Cloud.INSTANCE.settingManager.addSetting(new Setting("Voice Range", this, 96.0F, 48.0F));
      Cloud.INSTANCE.settingManager.addSetting(new Setting("Noise Gate", this, 40.0F, 6.0F));
      Cloud.INSTANCE.settingManager.addSetting(new Setting("Voice Mode", this, "Proximity", 0, new String[]{"Proximity", "Party"}));
      Cloud.INSTANCE.settingManager.addSetting(new Setting("Show Status HUD", this, true));
      this.setToggled(true);
      migrateKey("Push To Talk Key", 86, 66);
      migrateKey("Mute Key", 77, 86);
      instance = this;
   }

   @Override
   public void onEnable() {
      VoiceClient.get().setEnabled(true);
   }

   @Override
   public void onDisable() {
      VoiceClient.get().setEnabled(false);
   }

   public static boolean isEnabled() {
      return instance != null && instance.isToggled();
   }

   private static void migrateKey(String var0, int var1, int var2) {
      Setting var3 = setting(var0);
      if (var3 != null && var3.getKey() == var1) {
         var3.setKey(var2);
      }
   }

   private static Setting setting(String var0) {
      try {
         return Cloud.INSTANCE.settingManager.getSettingByModAndName("Voice Chat", var0);
      } catch (Throwable var2) {
         return null;
      }
   }

   public static boolean isMicEnabled() {
      Setting var0 = setting("Microphone");
      return var0 == null || var0.isCheckToggled();
   }

   public static boolean isMuted() {
      Setting var0 = setting("Mute Microphone");
      return var0 != null && var0.isCheckToggled();
   }

   public static void setMuted(boolean var0) {
      Setting var1 = setting("Mute Microphone");
      if (var1 != null) {
         var1.setCheckToggled(var0);
      }
   }

   public static boolean isDeafened() {
      Setting var0 = setting("Deafen");
      return var0 != null && var0.isCheckToggled();
   }

   public static void setDeafened(boolean var0) {
      Setting var1 = setting("Deafen");
      if (var1 != null) {
         var1.setCheckToggled(var0);
      }
   }

   public static boolean isPushToTalk() {
      Setting var0 = setting("Push To Talk");
      return var0 == null || var0.isCheckToggled();
   }

   public static int pushToTalkKey() {
      Setting var0 = setting("Push To Talk Key");
      return var0 == null ? 66 : var0.getKey();
   }

   public static int muteKey() {
      Setting var0 = setting("Mute Key");
      return var0 == null ? 86 : var0.getKey();
   }

   public static int deafenKey() {
      Setting var0 = setting("Deafen Key");
      return var0 == null ? 78 : var0.getKey();
   }

   public static float inputVolume() {
      Setting var0 = setting("Input Volume");
      return var0 == null ? 100.0F : var0.getCurrentNumber();
   }

   public static float outputVolume() {
      Setting var0 = setting("Output Volume");
      return var0 == null ? 100.0F : var0.getCurrentNumber();
   }

   public static float voiceRange() {
      Setting var0 = setting("Voice Range");
      return var0 == null ? 48.0F : var0.getCurrentNumber();
   }

   public static float noiseGate() {
      Setting var0 = setting("Noise Gate");
      return var0 == null ? 6.0F : var0.getCurrentNumber();
   }

   public static boolean isProximity() {
      Setting var0 = setting("Voice Mode");
      return var0 == null || var0.getModeIndex() == 0;
   }

   public static boolean showHud() {
      Setting var0 = setting("Show Status HUD");
      return var0 == null || var0.isCheckToggled();
   }
}
