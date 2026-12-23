package net.mario.mario_overworld.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;
import software.bernie.geckolib.core.animation.AnimatableManager;

@Mixin(value = AnimatableManager.class, remap = false)
public interface AnimatableManagerAccessor {

    @Invoker("finishFirstTick")
    void mario_overworld$finishFirstTick();
}
