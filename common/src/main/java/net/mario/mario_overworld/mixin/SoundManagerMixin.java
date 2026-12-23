package net.mario.mario_overworld.mixin;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.mario.mario_overworld.client.soundbox.MarioSoundManagerAccess;
import net.mario.mario_overworld.client.soundbox.SoundBoxManager;
import net.mario.mario_overworld.client.soundbox.SoundBoxSoundInstance;
import net.mario.mario_overworld.client.soundbox.WalkPhoneAudioManager;
import net.mario.mario_overworld.client.soundbox.WalkPhoneSoundInstance;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.sounds.SoundSource;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Mixin Client sur SoundManager pour intercepter les effets sonores du mod Mario :
 * Déclenche un effet Sidechain Ducking (atténuation intelligente et automatique
 * du volume de la musique SoundBox) lorsqu'un SFX Mario proche est joué, permettant aux effets
 * de puncher nettement sans être noyés dans la musique (et sans être parasité par les joueurs lointains en multijoueur).
 */
@Environment(EnvType.CLIENT)
@Mixin(SoundManager.class)
public abstract class SoundManagerMixin implements MarioSoundManagerAccess {

    @Shadow
    @Final
    private SoundEngine soundEngine;

    @Override
    public SoundEngine mario_overworld$getSoundEngine() {
        return this.soundEngine;
    }

    @Inject(method = "play", at = @At("HEAD"))
    private void mario_overworld$onPlaySound(SoundInstance soundInstance, CallbackInfo ci) {
        if (soundInstance == null || soundInstance.getLocation() == null) {
            return;
        }

        if ("mario_overworld".equals(soundInstance.getLocation().getNamespace())) {
            // Seuls les bruitages (SFX) et voix du mod déclenchent le Sidechain (on ignore la musique elle-même)
            if (soundInstance.getSource() != SoundSource.MUSIC
                    && !(soundInstance instanceof SoundBoxSoundInstance)
                    && !(soundInstance instanceof WalkPhoneSoundInstance)
                    && !WalkPhoneAudioManager.isPlaying()) {
                // En multijoueur, n'applique le Sidechain Ducking que si le son est global ou proche du joueur local (<= 16 blocs)
                if (soundInstance.getAttenuation() != SoundInstance.Attenuation.NONE) {
                    Minecraft mc = Minecraft.getInstance();
                    if (mc.player != null && mc.player.distanceToSqr(soundInstance.getX(), soundInstance.getY(), soundInstance.getZ()) > 256.0D) {
                        return;
                    }
                }
                SoundBoxManager.triggerSidechainDucking();
            }
        }
    }
}
