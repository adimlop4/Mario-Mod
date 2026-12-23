package net.mario.mario_overworld.mixin;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.mario.mario_overworld.item.PottedPiranhaItem;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Environment(EnvType.CLIENT)
@Mixin(HumanoidModel.class)
public abstract class HumanoidModelMixin<T extends LivingEntity> {

    @Shadow
    public ModelPart rightArm;

    @Shadow
    public ModelPart leftArm;

    @Inject(
            method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V",
            at = @At("TAIL")
    )
    private void mario_overworld$posePortablePiranhaArm(
            T entity,
            float limbSwing,
            float limbSwingAmount,
            float ageInTicks,
            float netHeadYaw,
            float headPitch,
            CallbackInfo ci
    ) {
        if (entity == null) {
            return;
        }
        HumanoidArm mainArm = entity.getMainArm();
        if (entity.getMainHandItem().getItem() instanceof PottedPiranhaItem) {
            mario_overworld$extendArmForward(mainArm == HumanoidArm.RIGHT ? rightArm : leftArm);
        }
        if (entity.getOffhandItem().getItem() instanceof PottedPiranhaItem) {
            mario_overworld$extendArmForward(mainArm == HumanoidArm.RIGHT ? leftArm : rightArm);
        }
    }

    @Unique
    private static void mario_overworld$extendArmForward(ModelPart arm) {
        arm.xRot = -Mth.HALF_PI;
        arm.yRot = 0.0F;
        arm.zRot = 0.0F;
    }
}
