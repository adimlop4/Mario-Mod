package net.mario.mario_overworld.client.render.layer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.mario.mario_overworld.Mario_overworld;
import net.mario.mario_overworld.entity.custom.ToadEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.core.animatable.GeoAnimatable;
import software.bernie.geckolib.renderer.GeoRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;

/**
 * Couche superposée pour le sac à dos du Toad Marchand (toad_backpack.png).
 * Ne s'affiche que lorsque toad.isTrader() est vrai.
 */
@Environment(EnvType.CLIENT)
public class ToadBackpackGeoLayer<T extends GeoAnimatable> extends GeoRenderLayer<T> {
    private static final ResourceLocation BACKPACK_TEXTURE =
            Mario_overworld.id("textures/entity/toad/toad_backpack.png");

    public ToadBackpackGeoLayer(GeoRenderer<T> entityRendererIn) {
        super(entityRendererIn);
    }

    @Override
    public void render(
            PoseStack poseStack,
            T animatable,
            BakedGeoModel bakedModel,
            RenderType renderType,
            MultiBufferSource bufferSource,
            VertexConsumer buffer,
            float partialTick,
            int packedLight,
            int packedOverlay
    ) {
        if (!(animatable instanceof ToadEntity toad) || !toad.isTrader()) {
            return;
        }
        RenderType overlayType = RenderType.entityCutoutNoCull(BACKPACK_TEXTURE);
        this.getRenderer().reRender(
                bakedModel,
                poseStack,
                bufferSource,
                animatable,
                overlayType,
                bufferSource.getBuffer(overlayType),
                partialTick,
                packedLight,
                OverlayTexture.NO_OVERLAY,
                1.0F,
                1.0F,
                1.0F,
                1.0F
        );
    }
}
