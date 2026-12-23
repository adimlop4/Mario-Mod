package net.mario.mario_overworld.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.mario.mario_overworld.entity.projectile.KoopaShellEntity;
import net.mario.mario_overworld.registry.ModItems;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/**
 * Rendu du projectile Carapace de Koopa :
 * - Tournoie au sol sur l'axe Y à toute vitesse
 */
@Environment(EnvType.CLIENT)
public class KoopaShellRenderer extends EntityRenderer<KoopaShellEntity> {
    private final ItemRenderer itemRenderer;
    private ItemStack shellStack;

    public KoopaShellRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.itemRenderer = context.getItemRenderer();
    }

    @Override
    public void render(KoopaShellEntity entity, float entityYaw, float partialTicks, PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
        if (this.shellStack == null || this.shellStack.isEmpty()) {
            this.shellStack = new ItemStack(ModItems.KOOPA_SHELL.get());
        }
        poseStack.pushPose();
        poseStack.translate(0.0D, 0.22D, 0.0D);
        poseStack.scale(1.35F, 1.35F, 1.35F);

        // Tournoiement rapide de la carapace en mouvement
        float spinAngle = (entity.tickCount + partialTicks) * 42.0F;
        poseStack.mulPose(Axis.YP.rotationDegrees(spinAngle));

        this.itemRenderer.renderStatic(
                this.shellStack,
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
    public ResourceLocation getTextureLocation(KoopaShellEntity entity) {
        return TextureAtlas.LOCATION_BLOCKS;
    }
}
