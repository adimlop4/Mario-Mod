package net.mario.mario_overworld.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.AbstractSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Règle audio Mario :
 * Les SFX d'action Mario (pièces, utilisation/perte de power-up, switch, 1-up, boîtes à objets)
 * sont des sons d'interface / arcade directs pour le joueur local (head-relative, sans atténuation
 * lorsqu'ils sont à proximité <= 4 blocs ou centrés en (0, 0, 0)).
 */
@Mixin(AbstractSoundInstance.class)
public abstract class AbstractSoundInstanceMixin {

    @Shadow
    protected ResourceLocation location;

    @Shadow
    protected double x;

    @Shadow
    protected double y;

    @Shadow
    protected double z;

    @Unique
    private boolean mario_overworld$isDirectMarioActionSfx() {
        if (this.location == null
                || !"mario_overworld".equals(this.location.getNamespace())
                || !this.location.getPath().startsWith("item.")) {
            return false;
        }
        if (Math.abs(this.x) < 1.0E-4D && Math.abs(this.y) < 1.0E-4D && Math.abs(this.z) < 1.0E-4D) {
            return true;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc != null ? mc.player : null;
        return player != null && player.distanceToSqr(this.x, this.y, this.z) <= 16.0D;
    }

    @Inject(method = "isRelative", at = @At("HEAD"), cancellable = true)
    private void mario_overworld$forceHeadRelative(CallbackInfoReturnable<Boolean> cir) {
        if (mario_overworld$isDirectMarioActionSfx()) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "getAttenuation", at = @At("HEAD"), cancellable = true)
    private void mario_overworld$forceNoAttenuation(CallbackInfoReturnable<SoundInstance.Attenuation> cir) {
        if (mario_overworld$isDirectMarioActionSfx()) {
            cir.setReturnValue(SoundInstance.Attenuation.NONE);
        }
    }

    @Inject(method = "getX", at = @At("HEAD"), cancellable = true)
    private void mario_overworld$centerSoundX(CallbackInfoReturnable<Double> cir) {
        if (mario_overworld$isDirectMarioActionSfx()) {
            cir.setReturnValue(0.0D);
        }
    }

    @Inject(method = "getY", at = @At("HEAD"), cancellable = true)
    private void mario_overworld$centerSoundY(CallbackInfoReturnable<Double> cir) {
        if (mario_overworld$isDirectMarioActionSfx()) {
            cir.setReturnValue(0.0D);
        }
    }

    @Inject(method = "getZ", at = @At("HEAD"), cancellable = true)
    private void mario_overworld$centerSoundZ(CallbackInfoReturnable<Double> cir) {
        if (mario_overworld$isDirectMarioActionSfx()) {
            cir.setReturnValue(0.0D);
        }
    }
}
