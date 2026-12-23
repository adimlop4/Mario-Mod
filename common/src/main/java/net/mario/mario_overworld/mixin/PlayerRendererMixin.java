package net.mario.mario_overworld.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.mario.mario_overworld.client.render.MarioHeldPowerUpRenderer;
import net.mario.mario_overworld.powerup.MarioPowerUpManager;
import net.mario.mario_overworld.powerup.PlayerPowerUpData;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Environment(EnvType.CLIENT)
@Mixin(PlayerRenderer.class)
public abstract class PlayerRendererMixin {

    @Inject(method = "scale(Lnet/minecraft/client/player/AbstractClientPlayer;Lcom/mojang/blaze3d/vertex/PoseStack;F)V", at = @At("TAIL"))
    private void mario_overworld$applyMarioScale(AbstractClientPlayer player, PoseStack poseStack, float partialTickTime, CallbackInfo ci) {
        float scale = MarioPowerUpManager.getPlayerVisualScale(player);
        if (scale != 1.0F) {
            poseStack.scale(scale, scale, scale);
        }
    }

    @Inject(
            method = "render(Lnet/minecraft/client/player/AbstractClientPlayer;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At("TAIL")
    )
    private void mario_overworld$renderThirdPersonHeldBall(
            AbstractClientPlayer entity,
            float entityYaw,
            float partialTicks,
            PoseStack poseStack,
            MultiBufferSource buffer,
            int packedLight,
            CallbackInfo ci
    ) {
        if (!entity.isInvisible() && PlayerPowerUpData.isHoldingBallInHand(entity)) {
            MarioHeldPowerUpRenderer.renderThirdPersonHeldBall(entity, partialTicks, poseStack, buffer);
        }
    }
}
