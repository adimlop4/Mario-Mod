package net.mario.mario_overworld.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;

/**
 * Rendu client d'un bloc de glace 3D translucide enveloppant une entité gelée par une Boule de Glace.
 */
@Environment(EnvType.CLIENT)
public final class MarioFreezeRenderer {

    private MarioFreezeRenderer() {
    }

    public static void renderFrozenIceBlock(
            LivingEntity entity,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight
    ) {
        float width = Math.max(0.75F, entity.getBbWidth() + 0.28F);
        float height = Math.max(0.85F, entity.getBbHeight() + 0.18F);

        poseStack.pushPose();
        poseStack.translate(-width * 0.5F, -0.02F, -width * 0.5F);
        poseStack.scale(width, height, width);

        BlockRenderDispatcher blockRenderer = Minecraft.getInstance().getBlockRenderer();
        blockRenderer.renderSingleBlock(
                Blocks.ICE.defaultBlockState(),
                poseStack,
                bufferSource,
                packedLight,
                OverlayTexture.NO_OVERLAY
        );

        poseStack.popPose();
    }
}
