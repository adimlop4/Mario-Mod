package net.mario.mario_overworld.client.soundbox;

import com.mojang.blaze3d.audio.Channel;
import dev.architectury.event.events.client.ClientPlayerEvent;
import dev.architectury.event.events.client.ClientTickEvent;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.mario.mario_overworld.util.MarioStarPowerManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.GenericDirtMessageScreen;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.ProgressScreen;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.ChannelAccess;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FogType;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.AL11;
import org.lwjgl.openal.ALC10;
import org.lwjgl.openal.EXTEfx;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Gestionnaire central du système SoundBox :
 * - Sélectionne et joue les musiques selon l'heure (jour/nuit), la météo, le biome (plage/océan) et l'état menu/jeu.
 * - RÈGLE STRICTE : Ne change JAMAIS de musique tant que la piste en cours ne s'est pas jouée jusqu'à la dernière seconde.
 * - Intervalle de 1 à 3 secondes (20 à 60 ticks aléatoires) entre la fin d'un morceau et le lancement du suivant.
 * - Démarrage direct à volume plein (AUCUN fade-in initial).
 * - Gère l'affichage du toast visuel Vintage (titre, jeu, auteur Nintendo, vinyle blanc qui tourne).
 * - Effet Sidechain Ducking : atténue automatiquement la musique lorsque des sons du mod sont joués.
 * - Système de priorité Super Étoile : met la SoundBox en pause muette exacte au lieu de la couper,
 *   et reprend avec un fondu d'entrée doux d'1 seconde dès que l'invulnérabilité se termine.
 */
@Environment(EnvType.CLIENT)
public final class SoundBoxManager {
    public static final int TOAST_TOTAL_TICKS = 220; // 11 secondes d'affichage au démarrage
    public static final int TOAST_FADE_IN_TICKS = 20; // 1 seconde de glissement d'entrée
    public static final int TOAST_FADE_OUT_TICKS = 30; // 1.5 seconde de fondu de sortie

    private static final Random RANDOM = new Random();

    private static SoundBoxTrack currentTrack = null;
    private static SoundBoxSoundInstance activeSound = null;
    private static SoundBoxTrack lastPlayedTrack = null;
    private static SoundBoxTrack lastMenuTrack = null;
    private static float boomboxFadeFactor = 1.0F; // 1 = SoundBox audible, 0 = coupée au profit d'une Boombox proche

    private static int cooldownTicks = 0; // Se lance immédiatement dès que OpenAL est prêt
    private static int soundStartupWatchdog = 0;
    private static int toastTicks = 0;
    private static long clientClock = 0;

    // État d'override et de mise en pause par la Super Étoile
    private static boolean starOverrideActive = false;

    // Gestion du Sidechain Ducking (atténuation dynamique lors des bruitages Mario)
    private static int sidechainHoldTicks = 0;
    private static float sidechainFactor = 1.0F;

    // Historique glissant des dernières pistes jouées pour interdire catégoriquement toute répétition immédiate
    private static final int MAX_RECENT_HISTORY = 4;
    private static final List<SoundBoxTrack> recentTracksHistory = new ArrayList<>();

    // Gestion du filtre aquatique (Low-Pass Filter OpenAL EFX lorsque le joueur est sous l'eau)
    private static float underwaterMuffle = 0.0F;
    private static float lastAppliedUnderwaterMuffle = 0.0F;
    private static volatile int efxLowPassFilterId = -1;
    private static volatile int lastFilteredSourceId = -1;

    // Gestion de la réverbération environnementale (OpenAL EFX Reverb en grotte / souterrain)
    private static float caveReverbAmount = 0.0F;
    private static float lastAppliedCaveReverb = -1.0F;
    private static volatile int efxReverbEffectId = -1;
    private static volatile int efxAuxiliarySlotId = -1;
    private static volatile int lastReverbedSourceId = -1;
    private static volatile Boolean efxSupportedCache = null;

    private SoundBoxManager() {
    }

    public static void initClient() {
        ClientTickEvent.CLIENT_POST.register(SoundBoxManager::tickClient);

        ClientPlayerEvent.CLIENT_PLAYER_QUIT.register(player -> {
            stopWorldMusicImmediately();
        });
    }

    public static @Nullable SoundBoxTrack getCurrentTrack() {
        return currentTrack;
    }

    public static boolean isPlaying() {
        return activeSound != null && !activeSound.isStopped();
    }

    public static int getToastTicks() {
        return toastTicks;
    }

    /**
     * Crossfade SoundBox / Boombox : la SoundBox s'estompe (fade-out ~1.5s) quand une Boombox joue près du joueur,
     * et revient en fondu (fade-in ~1.5s) quand elle s'arrête ou que le joueur s'éloigne.
     */
    private static void updateBoomboxCrossfade(Minecraft mc) {
        float target = WalkPhoneAudioManager.isPlaying() ? 0.0F : BoomboxAudioManager.getSoundBoxTargetFactor(mc);
        float step = 1.0F / 30.0F;
        if (boomboxFadeFactor > target) {
            boomboxFadeFactor = Math.max(target, boomboxFadeFactor - step);
        } else if (boomboxFadeFactor < target) {
            boomboxFadeFactor = Math.min(target, boomboxFadeFactor + step);
        }
    }

    public static float getBoomboxFadeFactor() {
        return boomboxFadeFactor;
    }

    public static float getSidechainFactor() {
        return sidechainFactor;
    }

    public static float getUnderwaterVolumeFactor() {
        return 1.0F - (underwaterMuffle * 0.15F);
    }

    public static boolean isStarOverrideActive() {
        return starOverrideActive;
    }

    /**
     * Calcule un intervalle aléatoire de respiration entre 1 et 3 secondes (20 à 60 ticks).
     */
    public static int getRandomCooldownTicks() {
        return 20 + RANDOM.nextInt(41); // 20 à 60 ticks (1.0 à 3.0 secondes)
    }

    public static void showCurrentTrackToast() {
        if (WalkPhoneAudioManager.isPlaying()) {
            WalkPhoneAudioManager.showCurrentTrackToast();
            return;
        }
        if (currentTrack != null) {
            toastTicks = Math.max(toastTicks, 180);
        }
    }

    public static float getToastAlpha(float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.screen instanceof PauseScreen) {
            return 1.0F;
        }

        if (toastTicks <= 0) {
            return 0.0F;
        }
        float current = (float) toastTicks - partialTick;
        if (current <= 0.0F) {
            return 0.0F;
        }

        // Glissement / apparition
        int fadeInStart = TOAST_TOTAL_TICKS - TOAST_FADE_IN_TICKS;
        if (current > fadeInStart) {
            return Math.max(0.0F, Math.min(1.0F, (TOAST_TOTAL_TICKS - current) / (float) TOAST_FADE_IN_TICKS));
        }

        // Pleine visibilité
        if (current > TOAST_FADE_OUT_TICKS) {
            return 1.0F;
        }

        // Fondu de sortie (de 30 à 0)
        return Math.max(0.0F, Math.min(1.0F, current / (float) TOAST_FADE_OUT_TICKS));
    }

    public static float getVinylRotationAngle(float partialTick) {
        return ((float) clientClock + partialTick) * 3.6F;
    }

    /**
     * Vérifie si le moteur audio SoundEngine de Minecraft est initialisé et prêt à lire des sons.
     */
    public static boolean isSoundEngineLoaded() {
        try {
            Minecraft mc = Minecraft.getInstance();
            if (mc == null || mc.getSoundManager() == null) {
                return false;
            }
            SoundEngine soundEngine = ((MarioSoundManagerAccess) mc.getSoundManager()).mario_overworld$getSoundEngine();
            if (soundEngine == null) {
                return false;
            }
            return ((MarioSoundEngineAccess) soundEngine).mario_overworld$isLoaded();
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * Vérifie si le volume de la Musique (ou le volume Principal) est coupé ("Non" / 0%) dans les options Minecraft.
     */
    public static boolean isMusicMutedInOptions(@Nullable Minecraft mc) {
        if (mc == null) {
            mc = Minecraft.getInstance();
        }
        if (mc == null || mc.options == null) {
            return false;
        }
        return mc.options.getSoundSourceVolume(SoundSource.MUSIC) <= 0.0001F
                || mc.options.getSoundSourceVolume(SoundSource.MASTER) <= 0.0001F;
    }

    /**
     * Vérifie si le canal OpenAL associé au son est toujours actif et non stoppé dans le SoundEngine.
     */
    private static boolean isChannelAlive(@Nullable Minecraft mc, @Nullable SoundInstance sound) {
        if (mc == null || sound == null || mc.getSoundManager() == null) {
            return false;
        }
        try {
            SoundEngine soundEngine = ((MarioSoundManagerAccess) mc.getSoundManager()).mario_overworld$getSoundEngine();
            if (soundEngine == null) {
                return false;
            }
            Map<SoundInstance, ChannelAccess.ChannelHandle> instanceToChannel =
                    ((MarioSoundEngineAccess) soundEngine).mario_overworld$getInstanceToChannel();
            if (instanceToChannel == null) {
                return false;
            }
            ChannelAccess.ChannelHandle handle = instanceToChannel.get(sound);
            return handle != null && !handle.isStopped();
        } catch (Throwable t) {
            return true;
        }
    }

    /**
     * Appelé immédiatement lorsque le joueur modifie le curseur de volume Musique ou Principal dans les options.
     * Quand la musique passe sur "Non" (0%), Vanilla appelle channel.stop() sans prévenir SoundInstance :
     * on nettoie donc proprement l'état pour que la SoundBox redémarre instantanément dès qu'on remet du volume.
     */
    public static void onMusicVolumeUpdated() {
        Minecraft mc = Minecraft.getInstance();
        if (isMusicMutedInOptions(mc)) {
            if (activeSound != null || currentTrack != null) {
                stopWorldMusicImmediately();
                cooldownTicks = 0;
                toastTicks = 0;
            }
        } else if (activeSound == null || activeSound.isStopped() || !isChannelAlive(mc, activeSound)) {
            stopWorldMusicImmediately();
            cooldownTicks = 0;
        }
    }

    /**
     * Déclenche l'effet de Sidechain Ducking : atténue légèrement la musique SoundBox
     * pendant ~0.7 seconde pour laisser percer le son du mod Mario sans trop baisser la musique.
     * Ignoré lorsque le jeu est en pause.
     */
    public static void triggerSidechainDucking() {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.level != null && mc.isPaused()) {
            return;
        }
        sidechainHoldTicks = 14;
    }

    /**
     * Déclenché quand le joueur active une Super Étoile :
     * Met la SoundBox en pause au niveau matériel (OpenAL) et la rend muette, sans la détruire.
     */
    public static void onStarPowerStarted() {
        if (starOverrideActive) {
            return;
        }
        starOverrideActive = true;
        if (activeSound != null && !activeSound.isStopped()) {
            activeSound.pausePlayback();
            pauseActiveSoundChannel();
            net.mario.mario_overworld.Mario_overworld.LOGGER.info("SoundBox: Paused for Super Star override");
        }
    }

    /**
     * Déclenché quand les effets de la Super Étoile se terminent :
     * Reprend la lecture OpenAL à la position exacte et effectue un fondu d'entrée doux d'1 seconde.
     */
    public static void onStarPowerEnded() {
        if (!starOverrideActive) {
            return;
        }
        starOverrideActive = false;
        if (activeSound != null && !activeSound.isStopped()) {
            activeSound.resumePlayback();
            unpauseActiveSoundChannel();
            activeSound.startResumeFadeIn(20); // 1 seconde de fondu d'entrée doux (20 ticks)
            net.mario.mario_overworld.Mario_overworld.LOGGER.info("SoundBox: Resumed with 1s fade-in from where it stopped");
        } else {
            cooldownTicks = getRandomCooldownTicks();
        }
    }

    /**
     * Met directement en pause le canal audio OpenAL matériel associé à la piste SoundBox en cours.
     */
    public static void pauseActiveSoundChannel() {
        if (activeSound == null) {
            return;
        }
        try {
            Minecraft mc = Minecraft.getInstance();
            SoundEngine soundEngine = ((MarioSoundManagerAccess) mc.getSoundManager()).mario_overworld$getSoundEngine();
            Map<SoundInstance, ChannelAccess.ChannelHandle> instanceToChannel =
                    ((MarioSoundEngineAccess) soundEngine).mario_overworld$getInstanceToChannel();
            if (instanceToChannel != null) {
                ChannelAccess.ChannelHandle handle = instanceToChannel.get(activeSound);
                if (handle != null) {
                    handle.execute(Channel::pause);
                }
            }
        } catch (Throwable t) {
            net.mario.mario_overworld.Mario_overworld.LOGGER.warn("SoundBox: Failed to pause OpenAL channel: {}", t.getMessage());
        }
    }

    /**
     * Rétablit la lecture sur le canal audio OpenAL matériel à l'échantillon exact où il s'était arrêté.
     */
    public static void unpauseActiveSoundChannel() {
        if (activeSound == null || starOverrideActive || activeSound.isPaused()) {
            return;
        }
        try {
            Minecraft mc = Minecraft.getInstance();
            SoundEngine soundEngine = ((MarioSoundManagerAccess) mc.getSoundManager()).mario_overworld$getSoundEngine();
            Map<SoundInstance, ChannelAccess.ChannelHandle> instanceToChannel =
                    ((MarioSoundEngineAccess) soundEngine).mario_overworld$getInstanceToChannel();
            if (instanceToChannel != null) {
                ChannelAccess.ChannelHandle handle = instanceToChannel.get(activeSound);
                if (handle != null) {
                    handle.execute(Channel::unpause);
                }
            }
        } catch (Throwable t) {
            net.mario.mario_overworld.Mario_overworld.LOGGER.warn("SoundBox: Failed to unpause OpenAL channel: {}", t.getMessage());
        }
    }

    /**
     * Synchronise directement le volume OpenAL du canal actif de la SoundBox.
     * Indispensable lorsque le jeu est en pause, car SoundEngine.tick(true) saute tickNonPaused()
     * et ne répercute donc plus les changements de SoundBoxSoundInstance.volume vers OpenAL.
     */
    private static void syncActiveSoundChannelVolume(@Nullable Minecraft mc) {
        if (mc == null || activeSound == null || activeSound.isStopped() || mc.getSoundManager() == null) {
            return;
        }
        try {
            SoundEngine soundEngine = ((MarioSoundManagerAccess) mc.getSoundManager()).mario_overworld$getSoundEngine();
            if (soundEngine == null) {
                return;
            }
            MarioSoundEngineAccess access = (MarioSoundEngineAccess) soundEngine;
            Map<SoundInstance, ChannelAccess.ChannelHandle> instanceToChannel = access.mario_overworld$getInstanceToChannel();
            if (instanceToChannel == null) {
                return;
            }
            ChannelAccess.ChannelHandle handle = instanceToChannel.get(activeSound);
            if (handle != null && !handle.isStopped()) {
                float targetVolume = access.mario_overworld$calculateVolume(activeSound);
                handle.execute(channel -> channel.setVolume(targetVolume));
            }
        } catch (Throwable ignored) {
        }
    }

    /**
     * Applique un filtre passe-bas matériel (OpenAL EFX Low-Pass Filter) sur le canal de la SoundBox
     * lorsque le joueur plonge sous l'eau, étouffant les hautes fréquences tout en conservant les basses chaudes
     * (effet aquatique façon Super Mario Odyssey / Mario Kart).
     */
    private static void updateUnderwaterLowPassFilter(Minecraft mc) {
        boolean isUnderwater = mc.level != null && mc.player != null && (
                mc.player.isUnderWater()
                || (mc.gameRenderer != null && mc.gameRenderer.getMainCamera().getFluidInCamera() == FogType.WATER)
        );

        if (isUnderwater) {
            underwaterMuffle = Math.min(1.0F, underwaterMuffle + 0.12F);
        } else {
            underwaterMuffle = Math.max(0.0F, underwaterMuffle - 0.10F);
        }

        if (activeSound == null || activeSound.isStopped()) {
            return;
        }

        boolean needsUpdate = Math.abs(underwaterMuffle - lastAppliedUnderwaterMuffle) > 0.004F
                || (underwaterMuffle > 0.005F && lastFilteredSourceId == -1);
        if (!needsUpdate) {
            return;
        }

        final float targetMuffle = underwaterMuffle;
        lastAppliedUnderwaterMuffle = targetMuffle;

        try {
            SoundEngine soundEngine = ((MarioSoundManagerAccess) mc.getSoundManager()).mario_overworld$getSoundEngine();
            if (soundEngine == null) {
                return;
            }
            Map<SoundInstance, ChannelAccess.ChannelHandle> instanceToChannel =
                    ((MarioSoundEngineAccess) soundEngine).mario_overworld$getInstanceToChannel();
            if (instanceToChannel == null) {
                return;
            }
            ChannelAccess.ChannelHandle handle = instanceToChannel.get(activeSound);
            if (handle != null) {
                handle.execute(channel -> applyOpenAlLowPass(channel, targetMuffle));
            }
        } catch (Throwable ignored) {
        }
    }

    private static boolean isEfxSupported() {
        Boolean cached = efxSupportedCache;
        if (cached != null) {
            return cached;
        }
        try {
            long ctx = ALC10.alcGetCurrentContext();
            if (ctx == 0L) {
                return false;
            }
            long device = ALC10.alcGetContextsDevice(ctx);
            boolean supported = device != 0L && ALC10.alcIsExtensionPresent(device, "ALC_EXT_EFX");
            efxSupportedCache = supported;
            return supported;
        } catch (Throwable t) {
            efxSupportedCache = false;
            return false;
        }
    }

    private static void applyOpenAlLowPass(Channel channel, float muffle) {
        if (!isEfxSupported()) {
            return;
        }
        try {
            int sourceId = ((MarioChannelAccess) channel).mario_overworld$getSource();
            if (sourceId <= 0) {
                return;
            }

            if (muffle <= 0.005F) {
                if (lastFilteredSourceId == sourceId) {
                    AL10.alSourcei(sourceId, EXTEfx.AL_DIRECT_FILTER, EXTEfx.AL_FILTER_NULL);
                    lastFilteredSourceId = -1;
                }
                return;
            }

            if (efxLowPassFilterId <= 0 || !EXTEfx.alIsFilter(efxLowPassFilterId)) {
                int newId = EXTEfx.alGenFilters();
                if (newId <= 0 || !EXTEfx.alIsFilter(newId)) {
                    return;
                }
                EXTEfx.alFilteri(newId, EXTEfx.AL_FILTER_TYPE, EXTEfx.AL_FILTER_LOWPASS);
                efxLowPassFilterId = newId;
            }
            int filterId = efxLowPassFilterId;
            if (filterId <= 0) {
                return;
            }

            // Garde les basses/médiums (gain ~0.85) mais coupe fortement les aigus (gainHF ~0.003) pour l'effet sous-marin
            float gain = 1.0F - (muffle * 0.15F);
            float gainHF = (float) Math.pow(1.0F - (muffle * 0.95F), 2.0D);
            gainHF = Math.max(0.003F, Math.min(1.0F, gainHF));

            EXTEfx.alFilterf(filterId, EXTEfx.AL_LOWPASS_GAIN, gain);
            EXTEfx.alFilterf(filterId, EXTEfx.AL_LOWPASS_GAINHF, gainHF);
            AL10.alSourcei(sourceId, EXTEfx.AL_DIRECT_FILTER, filterId);
            lastFilteredSourceId = sourceId;
        } catch (Throwable ignored) {
        }
    }

    /**
     * Détermine si le joueur se trouve dans une grotte, un ravin souterrain ou une cavité rocheuse fermée (Overworld uniquement).
     */
    public static boolean isPlayerInCaveOrUnderground(@Nullable Level level, @Nullable Player player) {
        if (level == null || player == null || level.dimension() != Level.OVERWORLD) {
            return false;
        }
        BlockPos pos = player.blockPosition();

        // 1. Si le joueur peut voir le ciel directement ou s'il y a une pleine lumière du ciel : extérieur
        if (level.canSeeSky(pos)) {
            return false;
        }
        if (level.getBrightness(LightLayer.SKY, pos) > 2) {
            return false;
        }

        // 2. Domaine souterrain profond (Y <= 55) sans ciel direct : grottes naturelles, ravins, mines
        if (pos.getY() <= 55) {
            return true;
        }

        // 3. Biomes naturellement souterrains (Lush Caves, Dripstone Caves, Deep Dark)
        Holder<Biome> biomeHolder = level.getBiome(pos);
        if (biomeHolder.unwrapKey().isPresent()) {
            String path = biomeHolder.unwrapKey().get().location().getPath();
            if (path.contains("cave") || path.contains("deep_dark") || path.contains("underground")) {
                return true;
            }
        }

        // 4. À plus haute altitude (sous une montagne, colline ou caverne rocheuse en hauteur) :
        // Vérifie la présence d'air de grotte naturel (minecraft:cave_air)
        if (level.getBlockState(pos).is(Blocks.CAVE_AIR)
                || level.getBlockState(pos.above()).is(Blocks.CAVE_AIR)) {
            return true;
        }

        // Vérifie si le premier plafond solide au-dessus est constitué de roche / minerai naturel
        for (int dy = 1; dy <= 16; dy++) {
            BlockPos checkPos = pos.above(dy);
            BlockState ceilState = level.getBlockState(checkPos);
            if (ceilState.is(BlockTags.BASE_STONE_OVERWORLD)
                    || ceilState.is(BlockTags.STONE_ORE_REPLACEABLES)
                    || ceilState.is(BlockTags.DEEPSLATE_ORE_REPLACEABLES)
                    || ceilState.is(Blocks.DEEPSLATE)
                    || ceilState.is(Blocks.TUFF)
                    || ceilState.is(Blocks.DRIPSTONE_BLOCK)
                    || ceilState.is(Blocks.CALCITE)
                    || ceilState.is(Blocks.AMETHYST_BLOCK)
                    || ceilState.is(Blocks.MOSS_BLOCK)
                    || ceilState.is(Blocks.SCULK)
                    || ceilState.is(Blocks.POINTED_DRIPSTONE)) {
                return true;
            }
            if (!ceilState.isAir() && ceilState.blocksMotion()) {
                return false;
            }
        }

        return false;
    }

    /**
     * Applique un effet de réverbération environnementale OpenAL EFX (Reverb de grotte / caverne)
     * sur le canal de la SoundBox lorsque le joueur explore une grotte ou un espace souterrain.
     */
    private static void updateCaveReverb(Minecraft mc) {
        boolean inCave = mc.level != null && mc.player != null && isPlayerInCaveOrUnderground(mc.level, mc.player);

        if (inCave) {
            caveReverbAmount = Math.min(1.0F, caveReverbAmount + 0.05F);
        } else {
            caveReverbAmount = Math.max(0.0F, caveReverbAmount - 0.05F);
        }

        if (activeSound == null || activeSound.isStopped()) {
            return;
        }

        // Si le joueur est sous l'eau, on atténue la réverb pour donner la priorité au filtre étouffé sous-marin
        float effectiveReverb = caveReverbAmount * Math.max(0.0F, 1.0F - (underwaterMuffle * 1.2F));

        boolean needsUpdate = Math.abs(effectiveReverb - lastAppliedCaveReverb) > 0.005F
                || (effectiveReverb > 0.005F && lastReverbedSourceId == -1);
        if (!needsUpdate) {
            return;
        }

        final float targetReverb = effectiveReverb;
        lastAppliedCaveReverb = targetReverb;

        try {
            SoundEngine soundEngine = ((MarioSoundManagerAccess) mc.getSoundManager()).mario_overworld$getSoundEngine();
            if (soundEngine == null) {
                return;
            }
            Map<SoundInstance, ChannelAccess.ChannelHandle> instanceToChannel =
                    ((MarioSoundEngineAccess) soundEngine).mario_overworld$getInstanceToChannel();
            if (instanceToChannel == null) {
                return;
            }
            ChannelAccess.ChannelHandle handle = instanceToChannel.get(activeSound);
            if (handle != null) {
                handle.execute(channel -> applyOpenAlReverb(channel, targetReverb));
            }
        } catch (Throwable ignored) {
        }
    }

    private static void applyOpenAlReverb(Channel channel, float reverbAmount) {
        if (!isEfxSupported()) {
            return;
        }
        try {
            int sourceId = ((MarioChannelAccess) channel).mario_overworld$getSource();
            if (sourceId <= 0) {
                return;
            }

            if (reverbAmount <= 0.005F) {
                if (lastReverbedSourceId == sourceId) {
                    AL11.alSource3i(sourceId, EXTEfx.AL_AUXILIARY_SEND_FILTER, EXTEfx.AL_EFFECTSLOT_NULL, 0, EXTEfx.AL_FILTER_NULL);
                    lastReverbedSourceId = -1;
                }
                return;
            }

            boolean effectCreated = false;
            if (efxReverbEffectId <= 0 || !EXTEfx.alIsEffect(efxReverbEffectId)) {
                int newEffect = EXTEfx.alGenEffects();
                if (newEffect <= 0 || !EXTEfx.alIsEffect(newEffect)) {
                    return;
                }
                efxReverbEffectId = newEffect;
                effectCreated = true;
            }
            if (efxAuxiliarySlotId <= 0 || !EXTEfx.alIsAuxiliaryEffectSlot(efxAuxiliarySlotId)) {
                int newSlot = EXTEfx.alGenAuxiliaryEffectSlots();
                if (newSlot <= 0 || !EXTEfx.alIsAuxiliaryEffectSlot(newSlot)) {
                    return;
                }
                efxAuxiliarySlotId = newSlot;
            }

            int effectId = efxReverbEffectId;
            int slotId = efxAuxiliarySlotId;
            if (effectCreated) {
                EXTEfx.alEffecti(effectId, EXTEfx.AL_EFFECT_TYPE, EXTEfx.AL_EFFECT_REVERB);
                EXTEfx.alEffectf(effectId, EXTEfx.AL_REVERB_DENSITY, 1.0F);
                EXTEfx.alEffectf(effectId, EXTEfx.AL_REVERB_DIFFUSION, 1.0F);
                EXTEfx.alEffectf(effectId, EXTEfx.AL_REVERB_GAINHF, 0.88F);
                EXTEfx.alEffectf(effectId, EXTEfx.AL_REVERB_DECAY_TIME, 2.4F);
                EXTEfx.alEffectf(effectId, EXTEfx.AL_REVERB_DECAY_HFRATIO, 0.83F);
                EXTEfx.alEffectf(effectId, EXTEfx.AL_REVERB_REFLECTIONS_GAIN, 0.08F);
                EXTEfx.alEffectf(effectId, EXTEfx.AL_REVERB_REFLECTIONS_DELAY, 0.015F);
                EXTEfx.alEffectf(effectId, EXTEfx.AL_REVERB_LATE_REVERB_GAIN, 1.25F);
                EXTEfx.alEffectf(effectId, EXTEfx.AL_REVERB_LATE_REVERB_DELAY, 0.022F);
                EXTEfx.alEffectf(effectId, EXTEfx.AL_REVERB_AIR_ABSORPTION_GAINHF, 0.994F);
                EXTEfx.alEffectf(effectId, EXTEfx.AL_REVERB_ROOM_ROLLOFF_FACTOR, 0.0F);
                EXTEfx.alEffecti(effectId, EXTEfx.AL_REVERB_DECAY_HFLIMIT, AL10.AL_TRUE);
            }

            // Met à jour uniquement le gain de réverbération pendant les transitions
            float gain = Math.min(0.40F, 0.38F * reverbAmount);
            EXTEfx.alEffectf(effectId, EXTEfx.AL_REVERB_GAIN, gain);
            EXTEfx.alAuxiliaryEffectSloti(slotId, EXTEfx.AL_EFFECTSLOT_EFFECT, effectId);

            if (lastReverbedSourceId != sourceId) {
                AL11.alSource3i(sourceId, EXTEfx.AL_AUXILIARY_SEND_FILTER, slotId, 0, EXTEfx.AL_FILTER_NULL);
                lastReverbedSourceId = sourceId;
            }
        } catch (Throwable ignored) {
        }
    }

    /**
     * Enregistre un morceau dans l'historique anti-répétition glissant (les 4 dernières pistes jouées).
     */
    private static void recordPlayedTrack(@Nullable SoundBoxTrack track) {
        if (track == null || track.isMenu()) {
            return;
        }
        lastPlayedTrack = track;
        recentTracksHistory.remove(track);
        recentTracksHistory.add(0, track);
        while (recentTracksHistory.size() > MAX_RECENT_HISTORY) {
            recentTracksHistory.remove(recentTracksHistory.size() - 1);
        }
    }

    private static boolean isLoadingWorld(Minecraft mc) {
        if (mc.getSingleplayerServer() != null && mc.level == null) {
            return true;
        }
        return mc.screen instanceof LevelLoadingScreen
                || mc.screen instanceof ReceivingLevelScreen
                || mc.screen instanceof ProgressScreen
                || mc.screen instanceof GenericDirtMessageScreen
                || mc.screen instanceof ConnectScreen;
    }

    private static void tickClient(Minecraft mc) {
        clientClock++;

        boolean onPauseScreen = mc.screen instanceof PauseScreen;
        boolean isGamePaused = mc.level != null && mc.isPaused();

        if (onPauseScreen || isGamePaused) {
            toastTicks = TOAST_TOTAL_TICKS;
        } else if (toastTicks > 0) {
            toastTicks--;
        }

        // Pendant la pause du jeu, le Sidechain se désactive d'office afin que la musique
        // revienne à son volume d'origine tant que la pause est active.
        if (isGamePaused) {
            sidechainHoldTicks = 0;
        }

        // Met à jour la modulation Sidechain Ducking
        if (sidechainHoldTicks > 0) {
            sidechainHoldTicks--;
            float targetFactor = 0.70F; // Atténuation légère à 70% du volume (baisse de 30% seulement)
            if (sidechainFactor > targetFactor) {
                sidechainFactor = Math.max(targetFactor, sidechainFactor - 0.12F);
            }
        } else {
            float targetFactor = 1.0F; // Retour fluide au volume nominal
            if (sidechainFactor < targetFactor) {
                sidechainFactor = Math.min(targetFactor, sidechainFactor + 0.06F);
            }
        }

        if (isGamePaused) {
            unpauseActiveSoundChannel();
            if (activeSound != null && !activeSound.isStopped()) {
                activeSound.tick();
                syncActiveSoundChannelVolume(mc);
            }
        }

        // Met à jour le filtre passe-bas aquatique (étouffement sous l'eau)
        updateBoomboxCrossfade(mc);
        updateUnderwaterLowPassFilter(mc);

        // Met à jour l'effet de réverbération en grotte / souterrain
        updateCaveReverb(mc);

        // Si le joueur a mis la Musique (ou le Volume Principal) sur "Non" (0%) dans les options,
        // on arrête proprement la SoundBox et on prépare la relance immédiate dès qu'il remet du volume.
        if (isMusicMutedInOptions(mc)) {
            if (activeSound != null || currentTrack != null) {
                stopWorldMusicImmediately();
                cooldownTicks = 0;
                toastTicks = 0;
            }
            return;
        }

        // Pendant un écran de chargement de monde, coupe proprement la musique de menu sans la relancer
        if (mc.level == null && isLoadingWorld(mc)) {
            if (currentTrack != null && currentTrack.isMenu()) {
                stopWorldMusicImmediately();
                cooldownTicks = 5;
            }
            return;
        }

        boolean inMenu = mc.level == null || mc.screen instanceof TitleScreen;

        if (inMenu) {
            tickMenuMusic(mc);
        } else {
            tickWorldMusic(mc);
        }
    }

    /**
     * Gestion de la musique du Menu Principal Minecraft (Overworld Medley - Super Mario World) :
     * Peut être appelé depuis ClientTickEvent ET depuis TitleScreenMixin pour une réactivité absolue.
     */
    public static void tickMenuMusic(@Nullable Minecraft mc) {
        if (mc == null) {
            mc = Minecraft.getInstance();
        }
        if (mc == null) {
            return;
        }

        if (isMusicMutedInOptions(mc)) {
            if (activeSound != null || currentTrack != null) {
                stopWorldMusicImmediately();
                cooldownTicks = 0;
                toastTicks = 0;
            }
            return;
        }

        // Attend impérativement que le moteur audio OpenAL soit démarré et chargé par Minecraft !
        if (!isSoundEngineLoaded()) {
            return;
        }

        // Si une musique du monde était en cours, on l'arrête proprement
        if (currentTrack != null && !currentTrack.isMenu()) {
            stopWorldMusicImmediately();
        }

        // Si la musique du menu tourne déjà
        if (activeSound != null && currentTrack != null && currentTrack.isMenu()) {
            if (activeSound.isStopped()) {
                finishActiveSound(mc, false, getRandomCooldownTicks());
                return;
            }

            int elapsed = activeSound.getTicksElapsed();
            int duration = currentTrack.getDurationTicks();

            // Watchdog : si après 20 ticks le son n'a jamais démarré dans le SoundEngine, réessaie immédiatement
            if (elapsed == 0) {
                soundStartupWatchdog++;
                if (soundStartupWatchdog > 20) {
                    soundStartupWatchdog = 0;
                    finishActiveSound(mc, false, 0);
                    return;
                }
            } else {
                soundStartupWatchdog = 0;
            }

            // Pendant les 30 premiers ticks (1.5s), laisse OpenAL précharger les buffers sans couper prématurément
            if (elapsed < 30) {
                return;
            }

            // Si le canal OpenAL a été coupé en externe (ex: rechargement audio F3+T ou coupure volume), relance proprement
            if (!isChannelAlive(mc, activeSound)) {
                finishActiveSound(mc, false, 0);
                return;
            }

            // Ne coupe JAMAIS la musique du menu tant qu'elle n'est pas allée au bout
            if (duration <= 0) {
                return;
            }
            if (elapsed < duration - 10) {
                if (elapsed >= duration - 30 && !activeSound.isFadingOut()) {
                    activeSound.startFadeOut();
                }
                return;
            }

            // Morceau du menu terminé : intervalle aléatoire de 1 à 3 secondes avant de reboucler
            finishActiveSound(mc, false, getRandomCooldownTicks());
            return;
        }

        // Décompte de l'intervalle avant de lancer Overworld Medley
        if (cooldownTicks > 0) {
            cooldownTicks--;
            return;
        }

        SoundBoxTrack menuTrack = pickRandomMenuTrack();
        if (menuTrack != null) {
            playTrack(mc, menuTrack);
        }
    }

    private static void tickWorldMusic(Minecraft mc) {
        Player player = mc.player;
        Level level = mc.level;
        if (player == null || level == null) {
            return;
        }

        if (isMusicMutedInOptions(mc)) {
            if (activeSound != null || currentTrack != null) {
                stopWorldMusicImmediately();
                cooldownTicks = 0;
                toastTicks = 0;
            }
            return;
        }

        // Si le joueur arrive directement depuis le menu principal, on coupe le thème du menu pour lancer le monde
        if (currentTrack != null && currentTrack.isMenu()) {
            stopWorldMusicImmediately();
            cooldownTicks = 5;
            return;
        }

        // Gestion de la Super Étoile : interruption sans destruction avec reprise exacte
        boolean starActive = MarioStarPowerManager.isStarActive(player) || MarioStarPowerManager.isClientStarMusicPlaying();
        if (starActive) {
            if (!starOverrideActive) {
                onStarPowerStarted();
            }
            return;
        } else if (starOverrideActive) {
            // Watchdog automatique : la Super Étoile s'est terminée en jeu
            onStarPowerEnded();
        }

        // Si une musique est déjà en cours de lecture
        if (activeSound != null && currentTrack != null) {
            // Si la piste est en pause, on ne touche à rien
            if (activeSound.isPaused()) {
                return;
            }

            if (activeSound.isStopped()) {
                finishActiveSound(mc, true, getRandomCooldownTicks());
                return;
            }

            int elapsed = activeSound.getTicksElapsed();
            int duration = currentTrack.getDurationTicks();

            // Watchdog : si après 20 ticks le son n'a jamais démarré dans le SoundEngine, réessaie immédiatement
            if (elapsed == 0) {
                soundStartupWatchdog++;
                if (soundStartupWatchdog > 20) {
                    soundStartupWatchdog = 0;
                    finishActiveSound(mc, true, 0);
                    return;
                }
            } else {
                soundStartupWatchdog = 0;
            }

            // Pendant les 30 premiers ticks (1.5s), laisse OpenAL précharger les buffers sans couper prématurément
            if (elapsed < 30) {
                return;
            }

            // Si le canal OpenAL a été coupé en externe (ex: volume mis sur Non puis remis, ou F3+T), réinitialise immédiatement
            if (!isChannelAlive(mc, activeSound)) {
                finishActiveSound(mc, true, 0);
                return;
            }

            // RÈGLE ABSOLUE : "Ne change pas de musique tant que la musique actuelle ne s'est pas jouée jusqu'à la dernière seconde."
            if (duration <= 0) {
                return;
            }
            if (elapsed < duration - 10) {
                if (elapsed >= duration - 30 && !activeSound.isFadingOut()) {
                    activeSound.startFadeOut();
                }
                return;
            }

            // Le morceau s'est terminé jusqu'à la dernière seconde !
            finishActiveSound(mc, true, getRandomCooldownTicks());
            return;
        }

        // Décompte de la pause entre deux morceaux
        if (cooldownTicks > 0) {
            cooldownTicks--;
            return;
        }

        if (!isSoundEngineLoaded()) {
            return;
        }

        // Une Boombox proche joue : on n'enchaîne pas de nouvelle piste SoundBox (évite un toast hors-sujet)
        if (boomboxFadeFactor <= 0.02F) {
            return;
        }

        // Sélection intelligente selon l'environnement actuel
        SoundBoxTrack trackToPlay = selectTrackForEnvironment(level, player);
        if (trackToPlay != null) {
            playTrack(mc, trackToPlay);
        }
    }

    private static @Nullable SoundBoxTrack selectTrackForEnvironment(Level level, Player player) {
        if (isPlayerInCaveOrUnderground(level, player)) {
            List<SoundBoxTrack> caveTracks = new ArrayList<>(SoundBoxTrack.getTracksByCategory(SoundBoxTrack.Category.CAVE));
            if (!caveTracks.isEmpty()) {
                return pickRandomCaveTrack(caveTracks);
            }
        }

        long dayTime = Math.floorMod(level.getDayTime(), 24000L);
        boolean isNight = (dayTime >= 12500L && dayTime <= 23500L) || level.isThundering();

        // Vérifie si le joueur est dans un biome aquatique (plage, océan, rivière, marais, lac) ou dans l'eau
        Holder<Biome> biomeHolder = level.getBiome(player.blockPosition());
        boolean isWaterBiome = player.isInWater()
                || biomeHolder.is(BiomeTags.IS_BEACH)
                || biomeHolder.is(BiomeTags.IS_OCEAN)
                || biomeHolder.is(BiomeTags.IS_DEEP_OCEAN)
                || biomeHolder.is(BiomeTags.IS_RIVER);

        if (!isWaterBiome && biomeHolder.unwrapKey().isPresent()) {
            String path = biomeHolder.unwrapKey().get().location().getPath();
            if (path.contains("beach") || path.contains("ocean") || path.contains("shore")
                    || path.contains("river") || path.contains("lake") || path.contains("swamp")) {
                isWaterBiome = true;
            }
        }

        // Vérifie si le joueur est dans un biome enneigé / froid propice à la neige
        boolean isSnowBiome = biomeHolder.is(BiomeTags.SPAWNS_SNOW_FOXES)
                || biomeHolder.is(BiomeTags.SPAWNS_WHITE_RABBITS)
                || biomeHolder.value().coldEnoughToSnow(player.blockPosition());

        if (!isSnowBiome && biomeHolder.unwrapKey().isPresent()) {
            String path = biomeHolder.unwrapKey().get().location().getPath();
            if (path.contains("snow") || path.contains("ice") || path.contains("frozen")
                    || path.contains("grove") || path.contains("peaks") || path.contains("slopes")) {
                isSnowBiome = true;
            }
        }

        if (isNight) {
            // NUIT : Vanilla Lake, Frappe Snowland, Rosalina in the Observatory, File Select, Lake Lamode, Music Park, Dire Dire Docks
            // RÈGLE ABSOLUE : Les musiques de jour et de nuit ne doivent JAMAIS se mélanger !
            List<SoundBoxTrack> nightTracks = new ArrayList<>(SoundBoxTrack.getTracksByCategory(SoundBoxTrack.Category.NIGHT));
            return pickRandomExcept(nightTracks, true);
        }

        // JOURNÉE :
        if (isSnowBiome) {
            // BIOME ENNEIGÉ DE JOUR : Shiveria Town (Flocons-en-Flonflonnie)
            List<SoundBoxTrack> snowTracks = new ArrayList<>(SoundBoxTrack.getTracksByCategory(SoundBoxTrack.Category.DAY_SNOW));
            return pickRandomExcept(snowTracks, false);
        } else if (isWaterBiome) {
            // BIOMES AVEC DE L'EAU DE JOUR : Beach BGM
            List<SoundBoxTrack> waterTracks = new ArrayList<>(SoundBoxTrack.getTracksByCategory(SoundBoxTrack.Category.DAY_WATER));
            return pickRandomExcept(waterTracks, false);
        }

        // JOURNÉE SANS AUTRE CONDITION (OU BASCULE DU CYCLE DE JOUR) :
        List<SoundBoxTrack> dayTracks = new ArrayList<>(SoundBoxTrack.getTracksByCategory(SoundBoxTrack.Category.DAY_GENERAL));
        return pickRandomExcept(dayTracks, false);
    }

    private static List<SoundBoxTrack> deduplicateTracks(List<SoundBoxTrack> candidates) {
        List<SoundBoxTrack> unique = new ArrayList<>();
        for (SoundBoxTrack t : candidates) {
            if (!unique.contains(t)) {
                unique.add(t);
            }
        }
        return unique;
    }

    private static List<SoundBoxTrack> filterRecentAndLastTrack(List<SoundBoxTrack> unique) {
        List<SoundBoxTrack> available = new ArrayList<>(unique);
        for (SoundBoxTrack recent : recentTracksHistory) {
            if (available.size() <= 1) {
                break;
            }
            available.remove(recent);
        }

        if (lastPlayedTrack != null && available.contains(lastPlayedTrack)) {
            if (available.size() > 1) {
                available.remove(lastPlayedTrack);
            } else if (unique.size() > 1) {
                available = new ArrayList<>(unique);
                available.remove(lastPlayedTrack);
            }
        }
        return available;
    }

    /**
     * Pool de secours d'un cycle : toutes les pistes de nuit, ou toutes les pistes de jour (générales, eau, neige).
     * Ne mélange jamais jour et nuit.
     */
    private static List<SoundBoxTrack> getCyclePool(boolean isNight) {
        List<SoundBoxTrack> pool = new ArrayList<>();
        if (isNight) {
            pool.addAll(SoundBoxTrack.getTracksByCategory(SoundBoxTrack.Category.NIGHT));
        } else {
            pool.addAll(SoundBoxTrack.getTracksByCategory(SoundBoxTrack.Category.DAY_GENERAL));
            pool.addAll(SoundBoxTrack.getTracksByCategory(SoundBoxTrack.Category.DAY_WATER));
            pool.addAll(SoundBoxTrack.getTracksByCategory(SoundBoxTrack.Category.DAY_SNOW));
        }
        return deduplicateTracks(pool);
    }

    /**
     * Choisit aléatoirement une piste de la catégorie MENU (en évitant de répéter la précédente si possible).
     */
    private static @Nullable SoundBoxTrack pickRandomMenuTrack() {
        List<SoundBoxTrack> menuTracks = new ArrayList<>(SoundBoxTrack.getTracksByCategory(SoundBoxTrack.Category.MENU));
        if (menuTracks.isEmpty()) {
            return null;
        }
        if (menuTracks.size() > 1 && lastMenuTrack != null) {
            menuTracks.remove(lastMenuTrack);
        }
        SoundBoxTrack picked = menuTracks.get(RANDOM.nextInt(menuTracks.size()));
        lastMenuTrack = picked;
        return picked;
    }

    private static @Nullable SoundBoxTrack pickRandomExcept(List<SoundBoxTrack> candidates, boolean isNight) {
        // Catégorie vide : on pioche dans le pool du même cycle (jour ou nuit), jamais en dur par nom de piste
        if (candidates.isEmpty()) {
            candidates = getCyclePool(isNight);
            if (candidates.isEmpty()) {
                return null;
            }
        }

        // 1. Élimine formellement les doublons dans la liste de candidats
        List<SoundBoxTrack> unique = deduplicateTracks(candidates);

        // 2-3. Retire l'historique récent et exclut toujours lastPlayedTrack
        List<SoundBoxTrack> available = filterRecentAndLastTrack(unique);

        // 4. Si après exclusion stricte de lastPlayedTrack, la liste est vide (catégorie à 1 seul morceau ex: DAY_SNOW) :
        // On ne rejoue JAMAIS le même morceau deux fois de suite !
        // On pioche dans le catalogue général du même cycle (Jour ou Nuit) sans JAMAIS mélanger Jour et Nuit !
        if (available.isEmpty() || (available.size() == 1 && java.util.Objects.equals(available.get(0), lastPlayedTrack))) {
            List<SoundBoxTrack> fallbackPool = getCyclePool(isNight);
            List<SoundBoxTrack> uniqueFallback = new ArrayList<>();
            for (SoundBoxTrack t : fallbackPool) {
                if (!uniqueFallback.contains(t) && !java.util.Objects.equals(t, lastPlayedTrack)) {
                    uniqueFallback.add(t);
                }
            }
            if (!uniqueFallback.isEmpty()) {
                List<SoundBoxTrack> fallbackAvailable = new ArrayList<>(uniqueFallback);
                for (SoundBoxTrack recent : recentTracksHistory) {
                    if (fallbackAvailable.size() <= 1) {
                        break;
                    }
                    fallbackAvailable.remove(recent);
                }
                return fallbackAvailable.get(RANDOM.nextInt(fallbackAvailable.size()));
            }
            return unique.get(0);
        }

        return available.get(RANDOM.nextInt(available.size()));
    }

    /**
     * Sélectionne une musique exclusivement dans la catégorie CAVE, sans jamais basculer sur les pistes de surface.
     */
    private static SoundBoxTrack pickRandomCaveTrack(List<SoundBoxTrack> candidates) {
        List<SoundBoxTrack> unique = deduplicateTracks(candidates);
        if (unique.size() <= 1) {
            return unique.get(0);
        }
        List<SoundBoxTrack> available = filterRecentAndLastTrack(unique);
        return available.get(RANDOM.nextInt(available.size()));
    }

    private static void finishActiveSound(@Nullable Minecraft mc, boolean recordTrack, int nextCooldown) {
        if (recordTrack && currentTrack != null) {
            recordPlayedTrack(currentTrack);
        }
        SoundBoxSoundInstance old = activeSound;
        activeSound = null;
        currentTrack = null;
        lastFilteredSourceId = -1;
        lastReverbedSourceId = -1;
        lastAppliedUnderwaterMuffle = -1.0F;
        lastAppliedCaveReverb = -1.0F;
        if (old != null && mc != null && mc.getSoundManager() != null) {
            mc.getSoundManager().stop(old);
        }
        cooldownTicks = nextCooldown;
    }

    private static void playTrack(Minecraft mc, SoundBoxTrack track) {
        SoundEvent soundEvent = track.getSoundEvent();
        if (soundEvent == null) {
            net.mario.mario_overworld.Mario_overworld.LOGGER.warn("SoundBox: SoundEvent is null for track {}", track.getTitle());
            return;
        }
        if (activeSound != null && mc.getSoundManager() != null) {
            mc.getSoundManager().stop(activeSound);
        }

        currentTrack = track;
        recordPlayedTrack(track);
        activeSound = new SoundBoxSoundInstance(track, soundEvent);
        soundStartupWatchdog = 0;
        lastFilteredSourceId = -1;
        lastReverbedSourceId = -1;
        lastAppliedUnderwaterMuffle = -1.0F;
        lastAppliedCaveReverb = -1.0F;
        mc.getSoundManager().play(activeSound);
        toastTicks = TOAST_TOTAL_TICKS;
        net.mario.mario_overworld.Mario_overworld.LOGGER.info(
                "SoundBox: Playing track '{}' ({}) - Composer: {}, Arranger: {}",
                track.getTitle(), track.getGame(), track.getComposer(), track.getProducer()
        );
    }

    public static void stopWorldMusicImmediately() {
        if (currentTrack != null) {
            recordPlayedTrack(currentTrack);
        }
        if (activeSound != null) {
            Minecraft.getInstance().getSoundManager().stop(activeSound);
            activeSound = null;
        }
        currentTrack = null;
        starOverrideActive = false;
        soundStartupWatchdog = 0;
        lastFilteredSourceId = -1;
        lastReverbedSourceId = -1;
        lastAppliedUnderwaterMuffle = -1.0F;
        lastAppliedCaveReverb = -1.0F;
    }
}
