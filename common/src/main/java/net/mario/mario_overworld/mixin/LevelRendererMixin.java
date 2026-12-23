package net.mario.mario_overworld.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.mario.mario_overworld.client.compat.DynamicLightTracker;
import net.mario.mario_overworld.client.particle.snowstorm.SnowstormParticleManager;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Map;

/**
 * Moteur de Dynamic Lights natif 100 % Thread-Safe (compatible Vanilla, Iris, Oculus, Sodium, Embeddium et tous les Shaders).
 */
@Mixin(LevelRenderer.class)
public abstract class LevelRendererMixin {

    @Inject(
            method = "getLightColor(Lnet/minecraft/world/level/BlockAndTintGetter;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;)I",
            at = @At("RETURN"),
            cancellable = true
    )
    private static void mario_overworld$applyUniversalDynamicLight(
            BlockAndTintGetter level,
            BlockState state,
            BlockPos pos,
            CallbackInfoReturnable<Integer> cir
    ) {
        DynamicLightTracker.LightSource heldLight = DynamicLightTracker.getHeldPlayerLight();
        Map<Integer, DynamicLightTracker.LightSource> sources = DynamicLightTracker.getActiveSources();
        if (heldLight == null && sources.isEmpty()) {
            return;
        }

        int packed = cir.getReturnValue();
        int currentBlockLight = LightTexture.block(packed);
        if (currentBlockLight >= 15) {
            return;
        }

        int maxDynamicLight = 0;
        double bx = pos.getX() + 0.5D;
        double by = pos.getY() + 0.5D;
        double bz = pos.getZ() + 0.5D;
        long gameTime = DynamicLightTracker.getLastGameTime();

        // 1. Snapshot volatile de la lumière tenue par le joueur local (aucun accès à mc.player depuis le thread worker)
        if (heldLight != null && heldLight.luminance() > currentBlockLight) {
            double dx = heldLight.x() - bx;
            double dy = heldLight.y() - by;
            double dz = heldLight.z() - bz;
            double distSq = dx * dx + dy * dy + dz * dz;
            if (distSq <= 64.0D) {
                int attenuated = (int) Math.round(heldLight.luminance() - (Math.sqrt(distSq) * 1.75D));
                if (attenuated > maxDynamicLight) {
                    maxDynamicLight = attenuated;
                }
            }
        }

        // 2. Vérifie les entités lumineuses actives dans le cache ConcurrentHashMap (100 % thread-safe)
        if (!sources.isEmpty()) {
            for (DynamicLightTracker.LightSource src : sources.values()) {
                if (src == null || gameTime > src.expireGameTime() || src.expireGameTime() - gameTime > 20L) {
                    continue;
                }
                if (src.luminance() > currentBlockLight) {
                    double dx = src.x() - bx;
                    double dy = src.y() - by;
                    double dz = src.z() - bz;
                    double distSq = dx * dx + dy * dy + dz * dz;
                    if (distSq <= 64.0D) {
                        int attenuated = (int) Math.round(src.luminance() - (Math.sqrt(distSq) * 1.75D));
                        if (attenuated > maxDynamicLight) {
                            maxDynamicLight = attenuated;
                        }
                    }
                }
            }
        }

        if (maxDynamicLight > currentBlockLight) {
            int skyLight = LightTexture.sky(packed);
            cir.setReturnValue(LightTexture.pack(Math.min(15, maxDynamicLight), skyLight));
        }
    }

    @Inject(
            method = "renderLevel(Lcom/mojang/blaze3d/vertex/PoseStack;FJZLnet/minecraft/client/Camera;Lnet/minecraft/client/renderer/GameRenderer;Lnet/minecraft/client/renderer/LightTexture;Lorg/joml/Matrix4f;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/LevelRenderer;renderDebug(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/client/Camera;)V"
            )
    )
    private void mario_overworld$renderSnowstormParticles(
            PoseStack poseStack,
            float partialTick,
            long finishNanoTime,
            boolean renderBlockOutline,
            Camera camera,
            GameRenderer gameRenderer,
            LightTexture lightTexture,
            Matrix4f projectionMatrix,
            CallbackInfo ci
    ) {
        SnowstormParticleManager.renderWorld(poseStack, camera, partialTick);
    }
}
