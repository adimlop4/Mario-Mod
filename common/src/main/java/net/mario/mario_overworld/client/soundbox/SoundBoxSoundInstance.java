package net.mario.mario_overworld.client.soundbox;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;

/**
 * Instance audio pour la SoundBox Mario :
 * - Diffusé sur la catégorie MUSIC pour respecter le réglage de volume "Musique" du joueur.
 * - Non spatialisé (head-relative) et sans atténuation de distance.
 * - Démarrage direct et net au volume nominal (AUCUN fade-in au début du morceau selon les souhaits).
 * - Volume de base équilibré à 0.40F (n'écrase pas les autres sons de Minecraft).
 * - Effet Sidechain Ducking automatique (atténuation intelligente et douce lorsque des SFX Mario sont joués).
 * - Support de la mise en pause / reprise transparente lors de l'utilisation de la Super Étoile,
 *   avec un fondu d'entrée doux d'1 seconde à la reprise exacte de la lecture.
 */
@Environment(EnvType.CLIENT)
public class SoundBoxSoundInstance extends AbstractTickableSoundInstance {
    public static final float DEFAULT_BASE_VOLUME = 0.40F; // Volume nominal confortable
    private static final int RESUME_FADE_IN_TICKS = 20; // 1.0 seconde de fondu de reprise (Super Étoile)
    private static final int FADE_OUT_TICKS = 30; // 1.5 seconde de fondu de sortie naturel en fin de piste

    private final SoundBoxTrack track;
    private final float baseVolume;
    private int ticksElapsed = 0;

    private boolean paused = false;
    private boolean channelPaused = false;

    private boolean fadingOut = false;
    private int fadeOutRemaining = FADE_OUT_TICKS;

    private int resumeFadeInRemaining = 0;
    private int resumeFadeInTotal = RESUME_FADE_IN_TICKS;

    public SoundBoxSoundInstance(SoundBoxTrack track, SoundEvent soundEvent) {
        this(track, soundEvent, DEFAULT_BASE_VOLUME);
    }

    public SoundBoxSoundInstance(SoundBoxTrack track, SoundEvent soundEvent, float baseVolume) {
        super(soundEvent, SoundSource.MUSIC, SoundInstance.createUnseededRandom());
        this.track = track;
        this.baseVolume = Math.max(0.05F, Math.min(1.0F, baseVolume));
        this.looping = false;
        this.delay = 0;
        // Démarrage direct à volume plein (aucun fade-in initial)
        this.volume = this.baseVolume;
        this.pitch = 1.0F;
        this.relative = true;
        this.attenuation = Attenuation.NONE;
        this.x = 0.0D;
        this.y = 0.0D;
        this.z = 0.0D;
    }

    @Override
    public boolean canStartSilent() {
        // Empêche le moteur audio de Minecraft de rejeter la SoundBox au démarrage si le curseur de musique est bas
        return true;
    }

    public SoundBoxTrack getTrack() {
        return track;
    }

    public int getTicksElapsed() {
        return ticksElapsed;
    }

    public void startFadeOut() {
        this.fadingOut = true;
    }

    public boolean isFadingOut() {
        return fadingOut;
    }

    public void pausePlayback() {
        this.paused = true;
        this.volume = 0.0F;
    }

    public void resumePlayback() {
        this.paused = false;
        this.channelPaused = false;
    }

    public boolean isPaused() {
        return paused;
    }

    public void startResumeFadeIn(int durationTicks) {
        this.resumeFadeInTotal = Math.max(1, durationTicks);
        this.resumeFadeInRemaining = this.resumeFadeInTotal;
    }

    @Override
    public void tick() {
        if (this.isStopped()) {
            return;
        }

        // Si la piste est en pause (ex: Super Étoile active)
        if (this.paused) {
            this.volume = 0.0F;
            if (!this.channelPaused) {
                SoundBoxManager.pauseActiveSoundChannel();
                this.channelPaused = true;
            }
            return;
        }

        this.ticksElapsed++;

        float modulationFactor = SoundBoxManager.getSidechainFactor() * SoundBoxManager.getUnderwaterVolumeFactor() * SoundBoxManager.getBoomboxFadeFactor();

        // 1. Fondu de sortie (fin naturelle du morceau)
        if (this.fadingOut) {
            this.fadeOutRemaining--;
            if (this.fadeOutRemaining <= 0) {
                this.volume = 0.0F;
                this.stop();
                return;
            }
            float progress = (float) this.fadeOutRemaining / (float) FADE_OUT_TICKS;
            this.volume = this.baseVolume * progress * modulationFactor;
            return;
        }

        // 2. Fondu d'entrée de reprise (uniquement après l'Étoile Mario : ~1 seconde)
        if (this.resumeFadeInRemaining > 0) {
            this.resumeFadeInRemaining--;
            float progress = 1.0F - ((float) this.resumeFadeInRemaining / (float) this.resumeFadeInTotal);
            this.volume = Math.max(0.01F, this.baseVolume * progress * modulationFactor);
            return;
        }

        // 3. Volume nominal immédiat modulé par le Sidechain Ducking et l'immersion (AUCUN fade-in initial)
        this.volume = this.baseVolume * modulationFactor;
    }
}
