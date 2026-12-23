package net.mario.mario_overworld.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.mario.mario_overworld.entity.projectile.SpikeBallProjectileEntity;
import net.mario.mario_overworld.registry.ModItems;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * Rendu de la Boule à Piques roulante (Ptooie) : roule et tourne sur elle-même.
 */
@Environment(EnvType.CLIENT)
public class SpikeBallProjectileRenderer extends EntityRenderer<SpikeBallProjectileEntity> {
    private final ItemRenderer itemRenderer;
    private ItemStack spikeBallStack;

    public SpikeBallProjectileRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.itemRenderer = context.getItemRenderer();
        this.shadowRadius = 0.35F;
    }

    @Override
    public void render(
            SpikeBallProjectileEntity entity,
            float entityYaw,
            float partialTicks,
            PoseStack poseStack,
            MultiBufferSource buffer,
            int packedLight
    ) {
        if (this.spikeBallStack == null || this.spikeBallStack.isEmpty()) {
            this.spikeBallStack = new ItemStack(ModItems.SPIKE_BALL.get());
        }
        poseStack.pushPose();
        poseStack.translate(0.0D, 0.42D, 0.0D);
        poseStack.scale(1.45F, 1.45F, 1.45F);

        Vec3 motion = entity.getDeltaMovement();
        float moveYaw = (float) (Mth.atan2(motion.x, motion.z) * (180.0D / Math.PI));
        poseStack.mulPose(Axis.YP.rotationDegrees(moveYaw));
        poseStack.mulPose(Axis.XP.rotationDegrees((entity.tickCount + partialTicks) * 28.0F));

        this.itemRenderer.renderStatic(
                this.spikeBallStack,
                ItemDisplayContext.GROUND,
                packedLight,
                OverlayTexture.NO_OVERLAY,
                poseStack,
                buffer,
                entity.level(),
                entity.getId()
        );

        poseStack.popPose();
        super.render(entity, entityYaw, partialTicks, poseStack, buffer, packedLight);
    }

    @Override
    public ResourceLocation getTextureLocation(SpikeBallProjectileEntity entity) {
        return TextureAtlas.LOCATION_BLOCKS;
    }
}
