package net.mario.mario_overworld.mixin;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.sounds.MusicManager;
import net.minecraft.sounds.Music;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Désactive intégralement les musiques de fond de Minecraft vanilla (C418, Lena Raine, musiques de biomes,
 * musique de menu vanilla, etc.) pour garantir une immersion 100 % Mario grâce à la SoundBox !
 */
@Environment(EnvType.CLIENT)
@Mixin(MusicManager.class)
public abstract class MusicManagerMixin {

    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void mario_overworld$disableVanillaMusicTick(CallbackInfo ci) {
        ci.cancel();
    }

    @Inject(method = "startPlaying", at = @At("HEAD"), cancellable = true)
    private void mario_overworld$disableVanillaMusicStart(Music music, CallbackInfo ci) {
        ci.cancel();
    }
}
