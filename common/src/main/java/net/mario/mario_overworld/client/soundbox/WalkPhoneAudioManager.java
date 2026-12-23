package net.mario.mario_overworld.client.soundbox;

import com.mojang.blaze3d.audio.Channel;
import dev.architectury.event.events.client.ClientPlayerEvent;
import dev.architectury.event.events.client.ClientTickEvent;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.mario.mario_overworld.item.WalkPhoneItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.ChannelAccess;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.AL11;
import org.lwjgl.openal.ALC10;
import org.lwjgl.openal.EXTEfx;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Gestionnaire audio du WalkPhone (casque portable) :
 * - Joue en stéréo Hi-Fi les cassettes de {@link BoomboxTrack} lorsque le joueur porte un WalkPhone sur la tête.
 * - Simule les fréquences d'un vrai casque fermé agréable à écouter (basses profondes, médiums propres, aigus doux),
 *   sans aucun filtre de petit haut-parleur ni mono spatialisé.
 * - Atténue et assourdit les sons extérieurs (SFX, ambiance, mobs, Boombox...) comme un vrai casque isolant IRL.
 * - Fournit l'état du toast visuel en haut à droite identique à la SoundBox.
 */
@Environment(EnvType.CLIENT)
public final class WalkPhoneAudioManager {
    private static BoomboxTrack currentTrack = null;
    private static WalkPhoneSoundInstance activeSound = null;
    private static final List<WalkPhoneSoundInstance> FADING = new ArrayList<>();

    private static float isolationAmount = 0.0F;
    private static int toastTicks = 0;
    private static int startupWatchdog = 0;

    // OpenAL EFX : courbe Hi-Fi de casque fermé (direct + égaliseur 4 bandes auxiliaire)
    private static int efxHeadphoneDirectFilterId = -1;
    private static int efxHeadphoneEqEffectId = -1;
    private static int efxHeadphoneEqSlotId = -1;

    // OpenAL EFX : isolation / assourdissement des sons externes (Low-Pass)
    private static int efxIsolationFilterId = -1;
    private static final Set<Integer> MUFFLED_EXTERNAL_SOURCES = new HashSet<>();
    private static Boolean efxSupported = null;

    private WalkPhoneAudioManager() {
    }

    public static void initClient() {
        ClientTickEvent.CLIENT_POST.register(WalkPhoneAudioManager::tickClient);
        ClientPlayerEvent.CLIENT_PLAYER_QUIT.register(player -> clearAll());
    }

    public static boolean isPlaying() {
        return currentTrack != null && activeSound != null && !activeSound.isStopped();
    }

    public static @Nullable BoomboxTrack getCurrentTrack() {
        return currentTrack;
    }

    public static int getToastTicks() {
        return toastTicks;
    }

    public static void showCurrentTrackToast() {
        if (isPlaying()) {
            toastTicks = Math.max(toastTicks, 180);
        }
    }

    public static float getToastAlpha(float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.screen instanceof PauseScreen) {
            return isPlaying() ? 1.0F : 0.0F;
        }
        if (toastTicks <= 0) {
            return 0.0F;
        }
        float current = (float) toastTicks - partialTick;
        if (current <= 0.0F) {
            return 0.0F;
        }
        int fadeInStart = SoundBoxManager.TOAST_TOTAL_TICKS - SoundBoxManager.TOAST_FADE_IN_TICKS;
        if (current > fadeInStart) {
            return Math.max(0.0F, Math.min(1.0F, (SoundBoxManager.TOAST_TOTAL_TICKS - current) / (float) SoundBoxManager.TOAST_FADE_IN_TICKS));
        }
        if (current > SoundBoxManager.TOAST_FADE_OUT_TICKS) {
            return 1.0F;
        }
        return Math.max(0.0F, Math.min(1.0F, current / (float) SoundBoxManager.TOAST_FADE_OUT_TICKS));
    }

    /**
     * Facteur appliqué au volume des sons extérieurs (hors musique du WalkPhone / UI / SoundBox).
     */
    public static float getExternalSoundVolumeFactor(@Nullable SoundInstance sound) {
        if (isolationAmount <= 0.01F || sound == null) {
            return 1.0F;
        }
        if (sound instanceof WalkPhoneSoundInstance || sound instanceof SoundBoxSoundInstance) {
            return 1.0F;
        }
        if (sound instanceof BoomboxSoundInstance) {
            return Math.max(0.0F, 1.0F - isolationAmount);
        }
        if (sound.getSource() == SoundSource.MUSIC) {
            return 1.0F;
        }
        if (sound.getLocation() != null && sound.getLocation().getPath().startsWith("ui.")) {
            return 1.0F;
        }
        return Mth.lerp(isolationAmount, 1.0F, 0.42F);
    }

    public static float getBoomboxFadeFactor() {
        return Math.max(0.0F, 1.0F - isolationAmount);
    }

    public static void unpauseActiveSoundChannel() {
        if (activeSound == null) {
            return;
        }
        try {
            Minecraft mc = Minecraft.getInstance();
            Map<SoundInstance, ChannelAccess.ChannelHandle> instanceToChannel = getInstanceToChannel(mc);
            if (instanceToChannel != null) {
                ChannelAccess.ChannelHandle handle = instanceToChannel.get(activeSound);
                if (handle != null) {
                    handle.execute(Channel::unpause);
                }
            }
        } catch (Throwable ignored) {
        }
    }

    public static void clearAll() {
        Minecraft mc = Minecraft.getInstance();
        Map<SoundInstance, ChannelAccess.ChannelHandle> instanceToChannel = mc != null ? getInstanceToChannel(mc) : null;
        if (mc != null && mc.getSoundManager() != null) {
            if (activeSound != null) {
                if (instanceToChannel != null) {
                    detachHeadphoneChannel(instanceToChannel.get(activeSound));
                }
                mc.getSoundManager().stop(activeSound);
            }
            for (WalkPhoneSoundInstance fading : FADING) {
                if (instanceToChannel != null) {
                    detachHeadphoneChannel(instanceToChannel.get(fading));
                }
                mc.getSoundManager().stop(fading);
            }
            if (instanceToChannel != null && !MUFFLED_EXTERNAL_SOURCES.isEmpty()) {
                for (ChannelAccess.ChannelHandle handle : instanceToChannel.values()) {
                    clearExternalMuffle(handle);
                }
            }
        }
        activeSound = null;
        currentTrack = null;
        FADING.clear();
        MUFFLED_EXTERNAL_SOURCES.clear();
        isolationAmount = 0.0F;
        toastTicks = 0;
        startupWatchdog = 0;
    }

    private static void tickClient(Minecraft mc) {
        if (mc.level == null || mc.player == null) {
            if (activeSound != null || currentTrack != null || !FADING.isEmpty() || isolationAmount > 0.0F) {
                clearAll();
            }
            return;
        }

        boolean isGamePaused = mc.isPaused();
        if (isGamePaused && activeSound != null && !activeSound.isStopped()) {
            unpauseActiveSoundChannel();
            activeSound.tick();
        }

        BoomboxTrack desiredTrack = resolveEquippedTrack(mc);
        boolean musicMuted = mc.options != null
                && (mc.options.getSoundSourceVolume(SoundSource.MUSIC) <= 0.0001F
                || mc.options.getSoundSourceVolume(SoundSource.MASTER) <= 0.0001F);

        if (desiredTrack == null || musicMuted) {
            stopActivePlayback();
        } else {
            ensureTrackPlaying(mc, desiredTrack);
        }

        if (!isGamePaused && toastTicks > 0) {
            toastTicks--;
        }

        // Transition douce de l'isolation phonique IRL
        float targetIso = isPlaying() ? 1.0F : 0.0F;
        if (isolationAmount < targetIso) {
            isolationAmount = Math.min(targetIso, isolationAmount + 0.08F);
        } else if (isolationAmount > targetIso) {
            isolationAmount = Math.max(targetIso, isolationAmount - 0.10F);
        }

        Map<SoundInstance, ChannelAccess.ChannelHandle> instanceToChannel = getInstanceToChannel(mc);
        Iterator<WalkPhoneSoundInstance> fadeIt = FADING.iterator();
        while (fadeIt.hasNext()) {
            WalkPhoneSoundInstance fading = fadeIt.next();
            if (fading.isStopped()) {
                if (instanceToChannel != null) {
                    detachHeadphoneChannel(instanceToChannel.get(fading));
                }
                fadeIt.remove();
            }
        }

        // Watchdog : relance proprement si OpenAL / F3+T a coupé le canal
        if (activeSound != null) {
            if (activeSound.isStopped()) {
                if (instanceToChannel != null) {
                    detachHeadphoneChannel(instanceToChannel.get(activeSound));
                }
                activeSound = null;
                startupWatchdog = 0;
            } else if (!isGamePaused && instanceToChannel != null) {
                ChannelAccess.ChannelHandle handle = instanceToChannel.get(activeSound);
                if (handle == null || handle.isStopped()) {
                    startupWatchdog++;
                    if (startupWatchdog > 20) {
                        if (mc.getSoundManager() != null) {
                            mc.getSoundManager().stop(activeSound);
                        }
                        activeSound = null;
                        startupWatchdog = 0;
                    }
                } else {
                    startupWatchdog = 0;
                }
            }
        }

        if (instanceToChannel != null) {
            if (activeSound != null && !activeSound.isStopped()) {
                applyHeadphoneQuality(instanceToChannel.get(activeSound), activeSound);
            }
            for (WalkPhoneSoundInstance fading : FADING) {
                applyHeadphoneQuality(instanceToChannel.get(fading), fading);
            }
            applyExternalMuffling(instanceToChannel);
        }
    }

    private static @Nullable BoomboxTrack resolveEquippedTrack(Minecraft mc) {
        if (mc.player == null) {
            return null;
        }
        ItemStack head = mc.player.getItemBySlot(EquipmentSlot.HEAD);
        String trackId = WalkPhoneItem.getTrackId(head);
        if (trackId == null) {
            return null;
        }
        return BoomboxTrack.getById(trackId);
    }

    private static void ensureTrackPlaying(Minecraft mc, BoomboxTrack desiredTrack) {
        if (mc.getSoundManager() == null) {
            return;
        }
        boolean sameTrack = currentTrack != null && currentTrack.getId().equals(desiredTrack.getId());
        if (sameTrack && activeSound != null && !activeSound.isStopped() && !activeSound.isFadingOut()) {
            return;
        }

        if (activeSound != null && !activeSound.isStopped()) {
            activeSound.startFadeOut();
            FADING.add(activeSound);
        }

        currentTrack = desiredTrack;
        activeSound = new WalkPhoneSoundInstance(desiredTrack, desiredTrack.getSoundEvent());
        mc.getSoundManager().play(activeSound);
        startupWatchdog = 0;
        if (!sameTrack) {
            toastTicks = SoundBoxManager.TOAST_TOTAL_TICKS;
        }
    }

    private static void stopActivePlayback() {
        if (activeSound != null && !activeSound.isStopped()) {
            activeSound.startFadeOut();
            FADING.add(activeSound);
        }
        activeSound = null;
        currentTrack = null;
        startupWatchdog = 0;
    }

    private static void applyHeadphoneQuality(@Nullable ChannelAccess.ChannelHandle handle, WalkPhoneSoundInstance sound) {
        if (handle == null || handle.isStopped() || !isEfxSupported()) {
            return;
        }
        handle.execute(channel -> {
            try {
                int sourceId = ((MarioChannelAccess) channel).mario_overworld$getSource();
                if (sourceId <= 0 || sound.filteredSourceId == sourceId) {
                    return;
                }
                sound.filteredSourceId = sourceId;
                ensureHeadphoneEfx();
                if (efxHeadphoneDirectFilterId > 0) {
                    AL10.alSourcei(sourceId, EXTEfx.AL_DIRECT_FILTER, efxHeadphoneDirectFilterId);
                }
                if (efxHeadphoneEqSlotId > 0) {
                    AL11.alSource3i(sourceId, EXTEfx.AL_AUXILIARY_SEND_FILTER, efxHeadphoneEqSlotId, 0, EXTEfx.AL_FILTER_NULL);
                }
            } catch (Throwable ignored) {
            }
        });
    }

    private static void detachHeadphoneChannel(@Nullable ChannelAccess.ChannelHandle handle) {
        if (handle == null) {
            return;
        }
        try {
            handle.execute(channel -> {
                try {
                    int sourceId = ((MarioChannelAccess) channel).mario_overworld$getSource();
                    if (sourceId <= 0) {
                        return;
                    }
                    AL10.alSourcei(sourceId, EXTEfx.AL_DIRECT_FILTER, EXTEfx.AL_FILTER_NULL);
                    AL11.alSource3i(sourceId, EXTEfx.AL_AUXILIARY_SEND_FILTER, EXTEfx.AL_EFFECTSLOT_NULL, 0, EXTEfx.AL_FILTER_NULL);
                } catch (Throwable ignored) {
                }
            });
        } catch (Throwable ignored) {
        }
    }

    private static void ensureHeadphoneEfx() {
        if (efxHeadphoneDirectFilterId <= 0 || !EXTEfx.alIsFilter(efxHeadphoneDirectFilterId)) {
            int fid = EXTEfx.alGenFilters();
            if (fid > 0 && EXTEfx.alIsFilter(fid)) {
                // Trajet stéréo direct doux et fidèle (sans dureté numérique)
                EXTEfx.alFilteri(fid, EXTEfx.AL_FILTER_TYPE, EXTEfx.AL_FILTER_LOWPASS);
                EXTEfx.alFilterf(fid, EXTEfx.AL_LOWPASS_GAIN, 0.86F);
                EXTEfx.alFilterf(fid, EXTEfx.AL_LOWPASS_GAINHF, 0.92F);
                efxHeadphoneDirectFilterId = fid;
            }
        }

        if (efxHeadphoneEqEffectId <= 0 || !EXTEfx.alIsEffect(efxHeadphoneEqEffectId)) {
            int eff = EXTEfx.alGenEffects();
            if (eff > 0 && EXTEfx.alIsEffect(eff)) {
                // Courbe Hi-Fi de casque fermé (inspirée Harman) :
                // - Basses profondes et rondes (< 110 Hz)
                // - Bas-médiums propres sans résonance de boîte (~420 Hz)
                // - Clarté naturelle des voix / mélodies (~3 kHz)
                // - Aigus soyeux et agréables sur la durée (> 10 kHz)
                EXTEfx.alEffecti(eff, EXTEfx.AL_EFFECT_TYPE, EXTEfx.AL_EFFECT_EQUALIZER);
                EXTEfx.alEffectf(eff, EXTEfx.AL_EQUALIZER_LOW_CUTOFF, 110.0F);
                EXTEfx.alEffectf(eff, EXTEfx.AL_EQUALIZER_LOW_GAIN, 1.45F);
                EXTEfx.alEffectf(eff, EXTEfx.AL_EQUALIZER_MID1_CENTER, 420.0F);
                EXTEfx.alEffectf(eff, EXTEfx.AL_EQUALIZER_MID1_WIDTH, 0.70F);
                EXTEfx.alEffectf(eff, EXTEfx.AL_EQUALIZER_MID1_GAIN, 0.80F);
                EXTEfx.alEffectf(eff, EXTEfx.AL_EQUALIZER_MID2_CENTER, 3000.0F);
                EXTEfx.alEffectf(eff, EXTEfx.AL_EQUALIZER_MID2_WIDTH, 0.75F);
                EXTEfx.alEffectf(eff, EXTEfx.AL_EQUALIZER_MID2_GAIN, 1.25F);
                EXTEfx.alEffectf(eff, EXTEfx.AL_EQUALIZER_HIGH_CUTOFF, 10000.0F);
                EXTEfx.alEffectf(eff, EXTEfx.AL_EQUALIZER_HIGH_GAIN, 0.85F);
                efxHeadphoneEqEffectId = eff;
            }
        }

        if (efxHeadphoneEqSlotId <= 0 || !EXTEfx.alIsAuxiliaryEffectSlot(efxHeadphoneEqSlotId)) {
            int slot = EXTEfx.alGenAuxiliaryEffectSlots();
            if (slot > 0 && EXTEfx.alIsAuxiliaryEffectSlot(slot)) {
                EXTEfx.alAuxiliaryEffectSlotf(slot, EXTEfx.AL_EFFECTSLOT_GAIN, 0.30F);
                efxHeadphoneEqSlotId = slot;
            }
        }

        if (efxHeadphoneEqSlotId > 0 && efxHeadphoneEqEffectId > 0) {
            EXTEfx.alAuxiliaryEffectSloti(efxHeadphoneEqSlotId, EXTEfx.AL_EFFECTSLOT_EFFECT, efxHeadphoneEqEffectId);
        }
    }

    private static void applyExternalMuffling(Map<SoundInstance, ChannelAccess.ChannelHandle> instanceToChannel) {
        if (!isEfxSupported()) {
            return;
        }
        boolean shouldMuffle = isolationAmount > 0.01F;
        if (!shouldMuffle && MUFFLED_EXTERNAL_SOURCES.isEmpty()) {
            return;
        }

        if (shouldMuffle) {
            if (efxIsolationFilterId <= 0 || !EXTEfx.alIsFilter(efxIsolationFilterId)) {
                int id = EXTEfx.alGenFilters();
                if (id <= 0 || !EXTEfx.alIsFilter(id)) {
                    return;
                }
                EXTEfx.alFilteri(id, EXTEfx.AL_FILTER_TYPE, EXTEfx.AL_FILTER_LOWPASS);
                efxIsolationFilterId = id;
            }
            float gain = Mth.lerp(isolationAmount, 1.0F, 0.78F);
            float gainHf = Mth.lerp(isolationAmount, 1.0F, 0.18F);
            EXTEfx.alFilterf(efxIsolationFilterId, EXTEfx.AL_LOWPASS_GAIN, gain);
            EXTEfx.alFilterf(efxIsolationFilterId, EXTEfx.AL_LOWPASS_GAINHF, gainHf);
        }

        for (Map.Entry<SoundInstance, ChannelAccess.ChannelHandle> entry : instanceToChannel.entrySet()) {
            SoundInstance sound = entry.getKey();
            ChannelAccess.ChannelHandle handle = entry.getValue();
            if (handle == null || handle.isStopped() || !isExternalMuffleTarget(sound)) {
                continue;
            }
            if (shouldMuffle) {
                final int filterId = efxIsolationFilterId;
                handle.execute(channel -> {
                    try {
                        int sourceId = ((MarioChannelAccess) channel).mario_overworld$getSource();
                        if (sourceId > 0 && filterId > 0) {
                            AL10.alSourcei(sourceId, EXTEfx.AL_DIRECT_FILTER, filterId);
                            MUFFLED_EXTERNAL_SOURCES.add(sourceId);
                        }
                    } catch (Throwable ignored) {
                    }
                });
            } else {
                clearExternalMuffle(handle);
            }
        }

        if (!shouldMuffle) {
            MUFFLED_EXTERNAL_SOURCES.clear();
        }
    }

    private static boolean isExternalMuffleTarget(@Nullable SoundInstance sound) {
        if (sound == null
                || sound instanceof WalkPhoneSoundInstance
                || sound instanceof SoundBoxSoundInstance
                || sound instanceof BoomboxSoundInstance) {
            return false;
        }
        if (sound.getSource() == SoundSource.MUSIC) {
            return false;
        }
        return sound.getLocation() == null || !sound.getLocation().getPath().startsWith("ui.");
    }

    private static void clearExternalMuffle(@Nullable ChannelAccess.ChannelHandle handle) {
        if (handle == null) {
            return;
        }
        handle.execute(channel -> {
            try {
                int sourceId = ((MarioChannelAccess) channel).mario_overworld$getSource();
                if (sourceId > 0 && MUFFLED_EXTERNAL_SOURCES.remove(sourceId)) {
                    AL10.alSourcei(sourceId, EXTEfx.AL_DIRECT_FILTER, EXTEfx.AL_FILTER_NULL);
                }
            } catch (Throwable ignored) {
            }
        });
    }

    private static @Nullable Map<SoundInstance, ChannelAccess.ChannelHandle> getInstanceToChannel(Minecraft mc) {
        try {
            if (mc == null || mc.getSoundManager() == null) {
                return null;
            }
            SoundEngine soundEngine = ((MarioSoundManagerAccess) mc.getSoundManager()).mario_overworld$getSoundEngine();
            if (soundEngine == null) {
                return null;
            }
            return ((MarioSoundEngineAccess) soundEngine).mario_overworld$getInstanceToChannel();
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static boolean isEfxSupported() {
        if (efxSupported != null) {
            return efxSupported;
        }
        try {
            long ctx = ALC10.alcGetCurrentContext();
            if (ctx == 0L) {
                return false;
            }
            long device = ALC10.alcGetContextsDevice(ctx);
            efxSupported = device != 0L && ALC10.alcIsExtensionPresent(device, "ALC_EXT_EFX");
        } catch (Throwable t) {
            efxSupported = false;
        }
        return efxSupported;
    }
}
