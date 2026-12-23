package net.mario.mario_overworld.mixin;

import net.mario.mario_overworld.util.MarioFreezeManager;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Rend tout mob gelé par une Boule de Glace solide comme un bloc pour permettre au joueur
 * de monter et marcher sur le glaçon créé.
 */
@Mixin(Entity.class)
public abstract class EntityMixin {

    @Inject(method = "canBeCollidedWith", at = @At("HEAD"), cancellable = true)
    private void mario_overworld$frozenEntityIsSolid(CallbackInfoReturnable<Boolean> cir) {
        Entity self = (Entity) (Object) this;
        if (self.isAlive() && MarioFreezeManager.isFrozen(self)) {
            cir.setReturnValue(true);
        }
    }
}
