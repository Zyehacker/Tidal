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
    private static SoundInstance notificationSound;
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
}
