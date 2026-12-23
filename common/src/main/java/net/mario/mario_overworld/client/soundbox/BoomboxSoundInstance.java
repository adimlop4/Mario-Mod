package net.mario.mario_overworld.client.soundbox;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;

/**
 * Musique d'une Boombox : son 3D positionné sur le bloc (non relatif au joueur),
 * lu en boucle continue native ({@code this.looping = true}) avec fondu d'entrée / de sortie.
 */
@Environment(EnvType.CLIENT)
public class BoomboxSoundInstance extends AbstractTickableSoundInstance {
    private static final float BASE_VOLUME = 1.0F;
    public static final float OPENAL_GAIN_BOOST = 1.10F;
    public static final int DEFAULT_FADE_IN_TICKS = 15;
    public static final int DEFAULT_FADE_OUT_TICKS = 15;

    private final BlockPos pos;
    private final String trackId;
    private final int fadeInTicks;

    private int ticks = 0;
    private float currentFadeFactor = 0.01F;
    private boolean fadingOut = false;
    private int fadeOutTotal = DEFAULT_FADE_OUT_TICKS;
    private int fadeOutRemaining = DEFAULT_FADE_OUT_TICKS;

    // Dernière source OpenAL sur laquelle le DSP "haut-parleur" a été appliqué
    int filteredSourceId = -1;
    // Vrai si OpenAL Soft a accepté AL_SOURCE_SPATIALIZE_SOFT (sinon on applique une atténuation de secours)
    boolean spatializeApplied = false;
    // Dernier profil acoustique appliqué (face / arrière / derrière un mur)
    BoomboxAudioManager.AcousticMode lastAcousticMode = null;
    boolean eqAuxAttached = false;

    public BoomboxSoundInstance(BlockPos pos, String trackId, SoundEvent soundEvent, int fadeInTicks) {
        super(soundEvent, SoundSource.RECORDS, SoundInstance.createUnseededRandom());
        this.pos = pos.immutable();
        this.trackId = trackId;
        this.fadeInTicks = Math.max(1, fadeInTicks);
        this.looping = true;
        this.delay = 0;
        this.volume = 0.01F;
        this.pitch = 1.0F;
        this.relative = false;
        this.attenuation = Attenuation.LINEAR;
        this.x = pos.getX() + 0.5D;
        this.y = pos.getY() + 0.5D;
        this.z = pos.getZ() + 0.5D;
    }

    @Override
    public boolean canStartSilent() {
        return true;
    }

    public BlockPos getPos() {
        return pos;
    }

    public String getTrackId() {
        return trackId;
    }

    public int getTicksElapsed() {
        return ticks;
    }

    public boolean isFadingOut() {
        return fadingOut;
    }

    public void startFadeOut() {
        this.startFadeOut(DEFAULT_FADE_OUT_TICKS);
    }

    public void startFadeOut(int durationTicks) {
        if (this.fadingOut) {
            return;
        }
        this.fadingOut = true;
        this.fadeOutTotal = Math.max(1, durationTicks);
        this.fadeOutRemaining = this.fadeOutTotal;
    }

    public double getDistanceTo(double px, double py, double pz) {
        double dx = this.x - px;
        double dy = this.y - py;
        double dz = this.z - pz;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    @Override
    public void tick() {
        if (this.isStopped()) {
            return;
        }
        this.ticks++;
        this.pitch = 1.0F;

        float fallbackAttenuation = computeFallbackDistanceAttenuation();

        if (this.fadingOut) {
            this.fadeOutRemaining--;
            if (this.fadeOutRemaining <= 0) {
                this.currentFadeFactor = 0.0F;
                this.volume = 0.0F;
                this.stop();
                return;
            }
            this.currentFadeFactor = (float) this.fadeOutRemaining / (float) this.fadeOutTotal;
            this.volume = Math.max(0.001F, BASE_VOLUME * this.currentFadeFactor * fallbackAttenuation);
            return;
        }

        this.currentFadeFactor = Math.min(1.0F, (float) this.ticks / (float) this.fadeInTicks);
        this.volume = Math.max(0.001F, BASE_VOLUME * this.currentFadeFactor * fallbackAttenuation);
    }

    public float getTargetOpenAlGain() {
        if (this.isStopped()) {
            return 0.0F;
        }
        return Math.min(1.3F, OPENAL_GAIN_BOOST * this.currentFadeFactor * computeFallbackDistanceAttenuation());
    }

    private float computeFallbackDistanceAttenuation() {
        if (this.spatializeApplied) {
            return 1.0F;
        }
        Player player = Minecraft.getInstance().player;
        if (player == null) {
            return 1.0F;
        }
        double dist = this.getDistanceTo(player.getX(), player.getEyeY(), player.getZ());
        if (dist <= 3.5D) {
            return 1.0F;
        }
        if (dist >= BoomboxAudioManager.AUDIBLE_RADIUS) {
            return 0.0F;
        }
        return (float) (1.0D - (dist - 3.5D) / (BoomboxAudioManager.AUDIBLE_RADIUS - 3.5D));
    }
}
