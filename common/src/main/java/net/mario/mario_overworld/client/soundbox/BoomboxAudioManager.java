package net.mario.mario_overworld.client.soundbox;

import com.mojang.blaze3d.audio.Channel;
import dev.architectury.event.events.client.ClientPlayerEvent;
import dev.architectury.event.events.client.ClientTickEvent;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.mario.mario_overworld.block.BoomboxBlock;
import net.mario.mario_overworld.block.entity.BoomboxBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.ChannelAccess;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.AL11;
import org.lwjgl.openal.ALC10;
import org.lwjgl.openal.EXTEfx;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Gère la lecture 3D des musiques des Boomboxes (catalogue {@link BoomboxTrack}) :
 * - une {@link BoomboxSoundInstance} en boucle continue ({@code looping = true}) par Boombox active ;
 * - relance automatique si le canal OpenAL est interrompu (ex: F3+T ou sortie/retour de portée) ;
 * - simulation physique de haut-parleur portable via OpenAL EFX :
 *   - égaliseur paramétrique 4 bandes (coupe sub-graves < 180 Hz, bosse haut-parleur ~320 Hz & ~2.1 kHz, roll-off aigus > 5.5 kHz),
 *   - directivité avant / arrière du caisson,
 *   - occlusion lorsqu'un bloc solide sépare la Boombox du joueur ;
 * - spatialisation forcée des sources stéréo (OpenAL Soft) pour que le son vienne bien de la Boombox ;
 * - calcule le facteur de crossfade appliqué à la SoundBox du joueur.
 */
@Environment(EnvType.CLIENT)
public final class BoomboxAudioManager {
    enum AcousticMode {
        FRONT,
        REAR,
        OCCLUDED
    }

    /** Rayon d'audition de la Boombox (portée 3D OpenAL équilibrée). */
    public static final double AUDIBLE_RADIUS = 20.0D;
    /** En dessous de cette distance la SoundBox est coupée au profit de la Boombox. */
    private static final double FULL_TAKEOVER_RADIUS = 8.0D;
    /** Distance à l'intérieur de laquelle la Boombox joue à volume plein (sans atténuation). */
    private static final float REFERENCE_DISTANCE = 3.5F;

    private static final int AL_SOURCE_SPATIALIZE_SOFT = 0x1214;

    private static final Map<BlockPos, BoomboxSoundInstance> ACTIVE = new HashMap<>();
    private static final List<BoomboxSoundInstance> FADING = new ArrayList<>();
    private static int efxDirectFrontFilterId = -1;
    private static int efxDirectRearFilterId = -1;
    private static int efxDirectOccludedFilterId = -1;
    private static int efxSendFrontFilterId = -1;
    private static int efxEqEffectId = -1;
    private static int efxEqSlotId = -1;
    private static Boolean efxSupported = null;
    private static @Nullable ResourceKey<Level> lastDimension = null;

    private BoomboxAudioManager() {
    }

    public static void initClient() {
        ClientTickEvent.CLIENT_POST.register(BoomboxAudioManager::tickClient);
        ClientPlayerEvent.CLIENT_PLAYER_QUIT.register(player -> clearAll());
    }

    public static void syncBoomboxState(BlockPos pos, String trackId, boolean playing) {
        Minecraft mc = Minecraft.getInstance();
        BoomboxSoundInstance current = ACTIVE.get(pos);

        if (!playing || trackId == null || trackId.isEmpty()) {
            if (current != null) {
                stopBoombox(pos);
            }
            return;
        }

        if (current != null && !current.isStopped() && !current.isFadingOut() && current.getTrackId().equals(trackId)) {
            return;
        }
        if (mc.getSoundManager() == null) {
            return;
        }

        BoomboxTrack track = findTrack(trackId);
        if (track == null) {
            return;
        }

        if (current != null && !current.isStopped()) {
            current.startFadeOut();
            FADING.add(current);
        }
        BoomboxSoundInstance instance = new BoomboxSoundInstance(
                pos.immutable(),
                trackId,
                track.getSoundEvent(),
                BoomboxSoundInstance.DEFAULT_FADE_IN_TICKS
        );
        ACTIVE.put(pos.immutable(), instance);
        mc.getSoundManager().play(instance);
    }

    private static @Nullable BoomboxTrack findTrack(String trackId) {
        return BoomboxTrack.getById(trackId);
    }

    public static void stopBoombox(BlockPos pos) {
        BoomboxSoundInstance current = ACTIVE.remove(pos);
        if (current != null && !current.isStopped()) {
            current.startFadeOut();
            FADING.add(current);
        }
    }

    /** Diagnostic (tests) : nombre de Boomboxes actives, id de source OpenAL filtrée de la première, etc. */
    public static String debugStatus() {
        int count = ACTIVE.size();
        int source = -1;
        boolean stopped = true;
        for (BoomboxSoundInstance s : ACTIVE.values()) {
            source = s.filteredSourceId;
            stopped = s.isStopped();
            break;
        }
        return "active=" + count + " stopped=" + stopped + " filteredSource=" + source;
    }

    public static int getActiveCount() {
        return ACTIVE.size();
    }

    public static void clearAll() {
        Minecraft mc = Minecraft.getInstance();
        Map<SoundInstance, ChannelAccess.ChannelHandle> instanceToChannel = mc != null ? getInstanceToChannel(mc) : null;
        if (mc != null && mc.getSoundManager() != null) {
            for (BoomboxSoundInstance s : ACTIVE.values()) {
                if (instanceToChannel != null) {
                    detachChannel(instanceToChannel.get(s));
                }
                mc.getSoundManager().stop(s);
            }
            for (BoomboxSoundInstance s : FADING) {
                if (instanceToChannel != null) {
                    detachChannel(instanceToChannel.get(s));
                }
                mc.getSoundManager().stop(s);
            }
        }
        ACTIVE.clear();
        FADING.clear();
        lastDimension = null;
    }

    /**
     * Facteur cible (0..1) du volume de la SoundBox : 1 = loin de toute Boombox, 0 = tout près d'une Boombox qui joue.
     */
    public static float getSoundBoxTargetFactor(Minecraft mc) {
        Player player = mc.player;
        if (player == null || ACTIVE.isEmpty()) {
            return 1.0F;
        }
        double nearest = Double.MAX_VALUE;
        for (BoomboxSoundInstance s : ACTIVE.values()) {
            if (s.isStopped() || s.isFadingOut()) {
                continue;
            }
            nearest = Math.min(nearest, s.getDistanceTo(player.getX(), player.getEyeY(), player.getZ()));
        }
        if (nearest >= AUDIBLE_RADIUS) {
            return 1.0F;
        }
        if (nearest <= FULL_TAKEOVER_RADIUS) {
            return 0.0F;
        }
        return (float) ((nearest - FULL_TAKEOVER_RADIUS) / (AUDIBLE_RADIUS - FULL_TAKEOVER_RADIUS));
    }

    private static void tickClient(Minecraft mc) {
        if (mc.level == null) {
            if (!ACTIVE.isEmpty() || !FADING.isEmpty() || lastDimension != null) {
                clearAll();
            }
            return;
        }
        ResourceKey<Level> currentDim = mc.level.dimension();
        if (lastDimension != null && lastDimension != currentDim) {
            clearAll();
        }
        lastDimension = currentDim;

        Map<SoundInstance, ChannelAccess.ChannelHandle> instanceToChannel = getInstanceToChannel(mc);

        Iterator<BoomboxSoundInstance> fadeIt = FADING.iterator();
        while (fadeIt.hasNext()) {
            BoomboxSoundInstance fadeSound = fadeIt.next();
            if (fadeSound.isStopped()) {
                if (instanceToChannel != null) {
                    detachChannel(instanceToChannel.get(fadeSound));
                }
                fadeIt.remove();
            }
        }

        // Surveillance des canaux actifs (le rebouclage continu est géré nativement par looping = true)
        Iterator<Map.Entry<BlockPos, BoomboxSoundInstance>> it = ACTIVE.entrySet().iterator();
        while (it.hasNext()) {
            BoomboxSoundInstance sound = it.next().getValue();
            if (sound.isStopped()) {
                if (instanceToChannel != null) {
                    detachChannel(instanceToChannel.get(sound));
                }
                it.remove();
                continue;
            }
            // Vérifie que la Boombox existe toujours dans un chunk chargé avec la même piste
            boolean stillValid = mc.level.isLoaded(sound.getPos())
                    && mc.level.getBlockEntity(sound.getPos()) instanceof BoomboxBlockEntity be
                    && be.isMusicActive()
                    && be.getTrackId().equals(sound.getTrackId());
            if (!stillValid) {
                it.remove();
                sound.startFadeOut();
                FADING.add(sound);
                continue;
            }
            int elapsed = sound.getTicksElapsed();

            // Si le canal OpenAL s'est arrêté (ou F3+T), retire l'entrée pour relance au tick suivant
            if (elapsed >= 30 && instanceToChannel != null && !isChannelAlive(instanceToChannel, sound)) {
                detachChannel(instanceToChannel.get(sound));
                it.remove();
            }
        }

        if (instanceToChannel != null) {
            float categoryGain = mc.options.getSoundSourceVolume(SoundSource.RECORDS)
                    * mc.options.getSoundSourceVolume(SoundSource.MASTER)
                    * WalkPhoneAudioManager.getBoomboxFadeFactor();
            for (BoomboxSoundInstance sound : ACTIVE.values()) {
                AcousticMode mode = computeAcousticMode(mc, sound.getPos());
                applyRadioQuality(instanceToChannel.get(sound), sound, categoryGain, mode);
            }
            for (BoomboxSoundInstance sound : FADING) {
                AcousticMode mode = computeAcousticMode(mc, sound.getPos());
                applyRadioQuality(instanceToChannel.get(sound), sound, categoryGain, mode);
            }
        }
    }

    private static AcousticMode computeAcousticMode(Minecraft mc, BlockPos pos) {
        if (mc.level == null || mc.player == null) {
            return AcousticMode.FRONT;
        }
        Vec3 playerEye = mc.player.getEyePosition();
        Vec3 speakerCenter = new Vec3(pos.getX() + 0.5D, pos.getY() + 0.45D, pos.getZ() + 0.5D);
        Vec3 toPlayer = playerEye.subtract(speakerCenter);
        double dist = toPlayer.length();

        // Occlusion : vérifie si un bloc solide sépare la Boombox du joueur
        if (dist > 1.0D && mc.level.isLoaded(pos)) {
            Vec3 rayStart = speakerCenter.add(toPlayer.normalize().scale(0.65D));
            BlockHitResult hit = mc.level.clip(new ClipContext(
                    rayStart,
                    playerEye,
                    ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE,
                    mc.player
            ));
            if (hit.getType() == HitResult.Type.BLOCK && !hit.getBlockPos().equals(pos)) {
                return AcousticMode.OCCLUDED;
            }
        }

        // Directivité du caisson : derrière le haut-parleur les aigus rayonnent moins vers l'auditeur
        double horizSq = toPlayer.x * toPlayer.x + toPlayer.z * toPlayer.z;
        if (horizSq > 1.44D && mc.level.isLoaded(pos)) {
            BlockState state = mc.level.getBlockState(pos);
            if (state.hasProperty(BoomboxBlock.FACING)) {
                Direction facing = state.getValue(BoomboxBlock.FACING);
                double horizLen = Math.sqrt(horizSq);
                double dot = (facing.getStepX() * toPlayer.x + facing.getStepZ() * toPlayer.z) / horizLen;
                if (dot < -0.15D) {
                    return AcousticMode.REAR;
                }
            }
        }

        return AcousticMode.FRONT;
    }

    private static @Nullable Map<SoundInstance, ChannelAccess.ChannelHandle> getInstanceToChannel(Minecraft mc) {
        try {
            if (mc.getSoundManager() == null) {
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

    private static boolean isChannelAlive(Map<SoundInstance, ChannelAccess.ChannelHandle> map, SoundInstance sound) {
        ChannelAccess.ChannelHandle handle = map.get(sound);
        return handle != null && !handle.isStopped();
    }

    private static void applyRadioQuality(@Nullable ChannelAccess.ChannelHandle handle, BoomboxSoundInstance sound, float categoryGain, AcousticMode mode) {
        if (handle == null || handle.isStopped()) {
            return;
        }
        handle.execute(channel -> applyToChannel(channel, sound, categoryGain, mode));
    }

    private static void applyToChannel(Channel channel, BoomboxSoundInstance sound, float categoryGain, AcousticMode mode) {
        try {
            int sourceId = ((MarioChannelAccess) channel).mario_overworld$getSource();
            if (sourceId <= 0) {
                return;
            }
            if (sound.filteredSourceId != sourceId) {
                sound.filteredSourceId = sourceId;
                sound.lastAcousticMode = null;
                sound.eqAuxAttached = false;

                // Force la spatialisation 3D des sources stéréo (OpenAL Soft) : le son vient de la Boombox
                try {
                    AL10.alGetError();
                    AL10.alSourcei(sourceId, AL_SOURCE_SPATIALIZE_SOFT, AL10.AL_TRUE);
                    sound.spatializeApplied = (AL10.alGetError() == AL10.AL_NO_ERROR);
                } catch (Throwable ignored) {
                    sound.spatializeApplied = false;
                }

                // Étend la distance pleine puissance + portée 3D et active l'atténuation auto sur le bus EQ
                try {
                    AL10.alSourcef(sourceId, AL10.AL_MAX_GAIN, 1.5F);
                    AL10.alSourcef(sourceId, AL10.AL_REFERENCE_DISTANCE, REFERENCE_DISTANCE);
                    AL10.alSourcef(sourceId, AL10.AL_MAX_DISTANCE, (float) AUDIBLE_RADIUS);
                    AL10.alSourcei(sourceId, EXTEfx.AL_AUXILIARY_SEND_FILTER_GAIN_AUTO, AL10.AL_TRUE);
                } catch (Throwable ignored) {
                }
            }

            // Met à jour la courbe fréquentielle selon la position du joueur (face / arrière / derrière un mur)
            if (sound.lastAcousticMode != mode && isEfxSupported()) {
                ensureSpeakerEfx();
                int directFilter = switch (mode) {
                    case FRONT -> efxDirectFrontFilterId;
                    case REAR -> efxDirectRearFilterId;
                    case OCCLUDED -> efxDirectOccludedFilterId;
                };
                int sendFilter = switch (mode) {
                    case FRONT -> efxSendFrontFilterId;
                    case REAR -> efxDirectRearFilterId;
                    case OCCLUDED -> efxDirectOccludedFilterId;
                };
                if (directFilter > 0) {
                    AL10.alSourcei(sourceId, EXTEfx.AL_DIRECT_FILTER, directFilter);
                }
                if (efxEqSlotId > 0 && sendFilter > 0) {
                    AL11.alSource3i(sourceId, EXTEfx.AL_AUXILIARY_SEND_FILTER, efxEqSlotId, 0, sendFilter);
                    sound.eqAuxAttached = true;
                }
                sound.lastAcousticMode = mode;
            }

            // Applique chaque tick le gain OpenAL équilibré tout en respectant les curseurs Jukebox/Principal
            float gain = Math.max(0.0F, Math.min(1.35F, sound.getTargetOpenAlGain() * categoryGain));
            AL10.alSourcef(sourceId, AL10.AL_GAIN, gain);
        } catch (Throwable ignored) {
        }
    }

    private static void detachChannel(@Nullable ChannelAccess.ChannelHandle handle) {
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
                    AL10.alSourcef(sourceId, AL10.AL_MAX_GAIN, 1.0F);
                    AL10.alSourcef(sourceId, AL10.AL_REFERENCE_DISTANCE, 0.0F);
                } catch (Throwable ignored) {
                }
            });
        } catch (Throwable ignored) {
        }
    }

    private static void ensureSpeakerEfx() {
        efxDirectFrontFilterId = ensureBandpassFilter(efxDirectFrontFilterId, 0.72F, 0.24F, 0.34F);
        efxDirectRearFilterId = ensureBandpassFilter(efxDirectRearFilterId, 0.66F, 0.28F, 0.16F);
        efxDirectOccludedFilterId = ensureBandpassFilter(efxDirectOccludedFilterId, 0.50F, 0.36F, 0.08F);
        efxSendFrontFilterId = ensureBandpassFilter(efxSendFrontFilterId, 1.0F, 0.25F, 0.55F);

        if (efxEqEffectId <= 0 || !EXTEfx.alIsEffect(efxEqEffectId)) {
            int eff = EXTEfx.alGenEffects();
            if (eff > 0 && EXTEfx.alIsEffect(eff)) {
                // Courbe réaliste de haut-parleur portable :
                // - Coupe sub-graves (< 180 Hz) : petite membrane incapable de sortir du 40-100 Hz
                // - Corps chaleureux du coffret (~320 Hz)
                // - Pic de présence médium typique d'un cône papier (~2.1 kHz)
                // - Atténuation des extrêmes aigus (> 5.5 kHz)
                EXTEfx.alEffecti(eff, EXTEfx.AL_EFFECT_TYPE, EXTEfx.AL_EFFECT_EQUALIZER);
                EXTEfx.alEffectf(eff, EXTEfx.AL_EQUALIZER_LOW_CUTOFF, 180.0F);
                EXTEfx.alEffectf(eff, EXTEfx.AL_EQUALIZER_LOW_GAIN, 0.14F);
                EXTEfx.alEffectf(eff, EXTEfx.AL_EQUALIZER_MID1_CENTER, 320.0F);
                EXTEfx.alEffectf(eff, EXTEfx.AL_EQUALIZER_MID1_WIDTH, 0.55F);
                EXTEfx.alEffectf(eff, EXTEfx.AL_EQUALIZER_MID1_GAIN, 1.45F);
                EXTEfx.alEffectf(eff, EXTEfx.AL_EQUALIZER_MID2_CENTER, 2100.0F);
                EXTEfx.alEffectf(eff, EXTEfx.AL_EQUALIZER_MID2_WIDTH, 0.65F);
                EXTEfx.alEffectf(eff, EXTEfx.AL_EQUALIZER_MID2_GAIN, 2.05F);
                EXTEfx.alEffectf(eff, EXTEfx.AL_EQUALIZER_HIGH_CUTOFF, 5500.0F);
                EXTEfx.alEffectf(eff, EXTEfx.AL_EQUALIZER_HIGH_GAIN, 0.20F);
                efxEqEffectId = eff;
            }
        }

        if (efxEqSlotId <= 0 || !EXTEfx.alIsAuxiliaryEffectSlot(efxEqSlotId)) {
            int slot = EXTEfx.alGenAuxiliaryEffectSlots();
            if (slot > 0 && EXTEfx.alIsAuxiliaryEffectSlot(slot)) {
                EXTEfx.alAuxiliaryEffectSlotf(slot, EXTEfx.AL_EFFECTSLOT_GAIN, 0.45F);
                efxEqSlotId = slot;
            }
        }

        if (efxEqSlotId > 0 && efxEqEffectId > 0) {
            EXTEfx.alAuxiliaryEffectSloti(efxEqSlotId, EXTEfx.AL_EFFECTSLOT_EFFECT, efxEqEffectId);
        }
    }

    private static int ensureBandpassFilter(int currentId, float gain, float gainLf, float gainHf) {
        if (currentId > 0 && EXTEfx.alIsFilter(currentId)) {
            return currentId;
        }
        int id = EXTEfx.alGenFilters();
        if (id <= 0 || !EXTEfx.alIsFilter(id)) {
            return -1;
        }
        EXTEfx.alFilteri(id, EXTEfx.AL_FILTER_TYPE, EXTEfx.AL_FILTER_BANDPASS);
        EXTEfx.alFilterf(id, EXTEfx.AL_BANDPASS_GAIN, gain);
        EXTEfx.alFilterf(id, EXTEfx.AL_BANDPASS_GAINLF, gainLf);
        EXTEfx.alFilterf(id, EXTEfx.AL_BANDPASS_GAINHF, gainHf);
        return id;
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
