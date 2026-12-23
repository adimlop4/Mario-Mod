package net.mario.mario_overworld.client.soundbox;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;

/**
 * Instance audio Hi-Fi du WalkPhone (casque portable stéréo) :
 * - Relative au joueur sans atténuation de distance (son stéréo direct dans les deux oreilles).
 * - Boucle continue native ({@code this.looping = true}) avec fondu d'entrée / sortie doux.
 */
@Environment(EnvType.CLIENT)
public class WalkPhoneSoundInstance extends AbstractTickableSoundInstance {
    public static final float DEFAULT_BASE_VOLUME = 0.52F;
    private static final int FADE_IN_TICKS = 12;
    private static final int FADE_OUT_TICKS = 15;

    private final BoomboxTrack track;
    private int ticks = 0;
    private boolean fadingOut = false;
    private int fadeOutRemaining = FADE_OUT_TICKS;

    int filteredSourceId = -1;

    public WalkPhoneSoundInstance(BoomboxTrack track, SoundEvent soundEvent) {
        super(soundEvent, SoundSource.MUSIC, SoundInstance.createUnseededRandom());
        this.track = track;
        this.looping = true;
        this.delay = 0;
        this.volume = 0.02F;
        this.pitch = 1.0F;
        this.relative = true;
        this.attenuation = Attenuation.NONE;
        this.x = 0.0D;
        this.y = 0.0D;
        this.z = 0.0D;
    }

    @Override
    public boolean canStartSilent() {
        return true;
    }

    public BoomboxTrack getTrack() {
        return this.track;
    }

    public int getTicksElapsed() {
        return this.ticks;
    }

    public boolean isFadingOut() {
        return this.fadingOut;
    }

    public void startFadeOut() {
        if (!this.fadingOut) {
            this.fadingOut = true;
            this.fadeOutRemaining = FADE_OUT_TICKS;
        }
    }

    @Override
    public void tick() {
        if (this.isStopped()) {
            return;
        }
        this.ticks++;
        this.pitch = 1.0F;

        if (this.fadingOut) {
            this.fadeOutRemaining--;
            if (this.fadeOutRemaining <= 0) {
                this.volume = 0.0F;
                this.stop();
                return;
            }
            float progress = (float) this.fadeOutRemaining / (float) FADE_OUT_TICKS;
            this.volume = Math.max(0.001F, DEFAULT_BASE_VOLUME * progress);
            return;
        }

        float fadeIn = Math.min(1.0F, (float) this.ticks / (float) FADE_IN_TICKS);
        this.volume = Math.max(0.001F, DEFAULT_BASE_VOLUME * fadeIn);
    }
}
