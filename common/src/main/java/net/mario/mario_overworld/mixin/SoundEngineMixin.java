package net.mario.mario_overworld.mixin;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.mario.mario_overworld.client.soundbox.MarioSoundEngineAccess;
import net.mario.mario_overworld.client.soundbox.SoundBoxManager;
import net.mario.mario_overworld.client.soundbox.WalkPhoneAudioManager;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.ChannelAccess;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.sounds.SoundSource;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Map;

/**
 * Mixin sur SoundEngine :
 * 1. Empêche la musique de la SoundBox d'être mise en pause lorsque le jeu est mis en pause (menu Échap).
 * 2. Détecte immédiatement quand le volume Musique ou Principal passe sur "Non" (0%) ou est réactivé dans les options.
 */
@Environment(EnvType.CLIENT)
@Mixin(SoundEngine.class)
public abstract class SoundEngineMixin implements MarioSoundEngineAccess {

    @Shadow
    @Final
    private Map<SoundInstance, ChannelAccess.ChannelHandle> instanceToChannel;

    @Shadow
    private boolean loaded;

    @Shadow
    protected abstract float calculateVolume(SoundInstance sound);

    @Override
    public Map<SoundInstance, ChannelAccess.ChannelHandle> mario_overworld$getInstanceToChannel() {
        return this.instanceToChannel;
    }

    @Override
    public boolean mario_overworld$isLoaded() {
        return this.loaded;
    }

    @Override
    public float mario_overworld$calculateVolume(SoundInstance sound) {
        return this.calculateVolume(sound);
    }

    @Inject(method = "pause", at = @At("TAIL"))
    private void mario_overworld$keepSoundBoxPlayingOnPause(CallbackInfo ci) {
        SoundBoxManager.unpauseActiveSoundChannel();
        WalkPhoneAudioManager.unpauseActiveSoundChannel();
    }

    @Inject(method = "calculateVolume(Lnet/minecraft/client/resources/sounds/SoundInstance;)F", at = @At("RETURN"), cancellable = true)
    private void mario_overworld$applyWalkPhoneIsolationVolume(SoundInstance sound, CallbackInfoReturnable<Float> cir) {
        float factor = WalkPhoneAudioManager.getExternalSoundVolumeFactor(sound);
        if (factor < 0.999F) {
            cir.setReturnValue(cir.getReturnValueF() * factor);
        }
    }

    @Inject(method = "updateCategoryVolume", at = @At("TAIL"))
    private void mario_overworld$onCategoryVolumeUpdated(SoundSource category, float volume, CallbackInfo ci) {
        if (category == SoundSource.MUSIC || category == SoundSource.MASTER) {
            SoundBoxManager.onMusicVolumeUpdated();
        }
    }
}
