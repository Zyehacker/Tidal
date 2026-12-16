/*
 * tidal — proprietary source-viewing license
 * maintained by graphine studios
 * see LICENSE and CREDITS.md for licensing and attribution.
 *
 * provided here for inspection only.
 * this notice does not claim ownership of other contributors' material.
 * no general permission is granted by graphine studios to reuse, copy,
 * modify, redistribute or create derivative works from this file.
 */

package cc.tidal.tidal;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

final class TidalSounds {
    private static final Logger LOGGER = LoggerFactory.getLogger("Tidal Sounds");
    private static final long HOVER_THROTTLE_NANOS = 60_000_000L;
    private static AmbientSound ambientSound;
    private static SoundInstance notificationSound;
    private static boolean ambientWanted;
    private static long lastHoverNanos;
    private static long lastNotificationNanos;

    private TidalSounds() {}

    static void playClick(AbstractWidget widget) {
        String label = widget.getMessage().getString();
        String context = widget.getClass().getSimpleName()
                + (label.isBlank() ? "" : "[" + label + "]");
        playClick(context);
    }

    static void playClick(String widget) {
        LOGGER.debug("Tidal click: widget={} sound={} category={}",
                widget, TidalSoundEvents.UI_CLICK_ID, SoundSource.UI);
        playUiSound(TidalSoundEvents.UI_CLICK, 1.0f, 1.0f);
    }

    static void playHover() {
        if (!uiSoundsAllowed()) return;
        long now = System.nanoTime();
        if (now - lastHoverNanos < HOVER_THROTTLE_NANOS) return;
        lastHoverNanos = now;
        float pitch = 0.97f + RandomSource.create().nextFloat() * 0.06f;
        playUiSound(TidalSoundEvents.UI_CLICK, pitch, 0.25f);
    }

    static void playOpen() {
        playUiSound(TidalSoundEvents.UI_OPEN, 1.0f, 0.7f);
    }

    static void playClose() {
        playUiSound(TidalSoundEvents.UI_CLOSE, 0.7f, 1.0f);
    }

    static void playToggle(boolean on) {
        playUiSound(TidalSoundEvents.UI_CLICK, on ? 1.15f : 0.9f, 0.8f);
    }

    static void playError() {
        playUiSound(TidalSoundEvents.UI_CLICK, 0.6f, 1.0f);
    }

    static void playNotification() {
        if (!notificationSoundsAllowed()) return;
        long now = System.nanoTime();
        if (now - lastNotificationNanos < 120_000_000L) return;
        lastNotificationNanos = now;
        SoundManager soundManager = Minecraft.getInstance().getSoundManager();
        if (notificationSound != null) soundManager.stop(notificationSound);
        float volume = TidalConfig.notificationSoundVolume / 100.0f * 0.75f;
        if (volume <= 0.001f) return;
        LOGGER.debug("Playing Tidal sound {} on {}", TidalSoundEvents.UI_NOTIFICATION_ID,
                SoundSource.UI);
        notificationSound = SimpleSoundInstance.forUI(
                TidalSoundEvents.UI_NOTIFICATION, 1.0f, volume);
        soundManager.play(notificationSound);
    }

    static void stopNotification() {
        SoundInstance sound = notificationSound;
        notificationSound = null;
        if (sound != null) Minecraft.getInstance().getSoundManager().stop(sound);
    }

    static void startAmbient() {
        ambientWanted = true;
        if (!TidalConfig.ambientEnabled || TidalConfig.ambientVolume <= 0) {
            stopAmbient();
            return;
        }
        SoundManager soundManager = Minecraft.getInstance().getSoundManager();
        if (ambientSound != null && soundManager.isActive(ambientSound)) return;
        ambientSound = new AmbientSound();
        soundManager.play(ambientSound);
        LOGGER.debug("Playing Tidal ambient loop");
    }

    static void stopAmbient() {
        ambientWanted = false;
        if (ambientSound == null) return;
        if (ambientSound.fadedOut()) {
            stopAmbientNow();
            return;
        }
        ambientSound.fadingOut = true;
    }

    private static void stopAmbientNow() {
        SoundInstance sound = ambientSound;
        ambientSound = null;
        if (sound != null) Minecraft.getInstance().getSoundManager().stop(sound);
    }

    static void tick() {
        if (ambientSound == null) return;
        if (!ambientWanted || !TidalConfig.ambientEnabled || TidalConfig.ambientVolume <= 0) {
            ambientSound.fadingOut = true;
        }
        if (ambientSound.isStopped()) {
            ambientSound = null;
            return;
        }
        if (ambientSound.fadingOut && ambientSound.fadedOut()) {
            stopAmbientNow();
        }
    }

    private static boolean uiSoundsAllowed() {
        return TidalConfig.uiSoundsEnabled && TidalConfig.uiSoundVolume > 0;
    }

    private static boolean notificationSoundsAllowed() {
        return TidalConfig.notificationSoundsEnabled
                && TidalConfig.notificationSoundVolume > 0;
    }

    private static void playUiSound(SoundEvent event, float pitch, float gain) {
        if (!uiSoundsAllowed()) return;
        float volume = TidalConfig.uiSoundVolume / 100.0f * gain;
        if (volume <= 0.001f) return;
        Minecraft.getInstance().getSoundManager().play(
                SimpleSoundInstance.forUI(event, pitch, volume));
    }

    private static final class AmbientSound extends AbstractTickableSoundInstance {
        private boolean fadingOut;

        private boolean fadedOut() {
            return volume <= 0.001f;
        }

        private AmbientSound() {
            super(TidalSoundEvents.UI_AMBIENT, SoundSource.MUSIC, RandomSource.create());
            looping = true;
            volume = 0.0f;
            pitch = 1.0f;
            relative = true;
            attenuation = SoundInstance.Attenuation.NONE;
        }

        @Override
        public void tick() {
            float target = fadingOut || !ambientWanted
                    ? 0.0f : TidalConfig.ambientVolume / 100.0f;
            float step = Math.max(0.02f, target) / 12.0f;
            if (volume < target) {
                volume = Math.min(target, volume + step);
            } else if (volume > target) {
                volume = Math.max(target, volume - step);
            }
            if (fadingOut && volume <= 0.001f) {
                volume = 0.0f;
                stop();
            }
        }
    }
}
