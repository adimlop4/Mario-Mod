package net.mario.mario_overworld.mixin;

import com.google.gson.JsonDeserializationContext;
import com.google.gson.JsonObject;
import net.mario.mario_overworld.animation.BlockbenchAnimationHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import software.bernie.geckolib.core.animation.Animation;
import software.bernie.geckolib.core.keyframe.BoneAnimation;
import software.bernie.geckolib.core.molang.MolangException;
import software.bernie.geckolib.loading.json.typeadapter.BakedAnimationsAdapter;

/**
 * Active la prise en charge exacte des keyframes Blockbench "Smooth" (lerp_mode: "catmullrom")
 * et des keyframes discontinues (pre/post) lors du chargement des animations GeckoLib.
 */
@Mixin(value = BakedAnimationsAdapter.class, remap = false)
public abstract class BakedAnimationsAdapterMixin {

    @Inject(method = "bakeAnimation", at = @At("HEAD"))
    private void mario_overworld$onBakeAnimationHead(
            String name,
            JsonObject animationObj,
            JsonDeserializationContext context,
            CallbackInfoReturnable<Animation> cir
    ) {
        BlockbenchAnimationHelper.clearCurrentAnimationLoop();
        var loopEl = animationObj != null ? animationObj.get("loop") : null;
        Animation.LoopType loopType = (loopEl != null && !loopEl.isJsonNull())
                ? Animation.LoopType.fromJson(loopEl)
                : Animation.LoopType.PLAY_ONCE;
        BlockbenchAnimationHelper.setCurrentAnimationLoop(loopType == Animation.LoopType.LOOP);
    }

    @Inject(method = "bakeAnimation", at = @At("RETURN"))
    private void mario_overworld$onBakeAnimationReturn(
            String name,
            JsonObject animationObj,
            JsonDeserializationContext context,
            CallbackInfoReturnable<Animation> cir
    ) {
        BlockbenchAnimationHelper.clearCurrentAnimationLoop();
    }

    @Inject(method = "bakeBoneAnimations", at = @At("HEAD"), cancellable = true)
    private void mario_overworld$onBakeBoneAnimations(
            JsonObject bonesObj,
            CallbackInfoReturnable<BoneAnimation[]> cir
    ) throws MolangException {
        try {
            cir.setReturnValue(BlockbenchAnimationHelper.bakeBoneAnimations(
                    bonesObj,
                    BlockbenchAnimationHelper.isCurrentAnimationLoop()
            ));
        } finally {
            BlockbenchAnimationHelper.clearCurrentAnimationLoop();
        }
    }
}
