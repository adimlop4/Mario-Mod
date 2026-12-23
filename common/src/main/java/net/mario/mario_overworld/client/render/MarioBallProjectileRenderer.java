package net.mario.mario_overworld.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.mario.mario_overworld.Mario_overworld;
import net.mario.mario_overworld.entity.projectile.BouncingMarioProjectileEntity;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.model.DefaultedEntityGeoModel;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

/**
 * Renderer GeckoLib 4 pour les projectiles Mario (Boule de Feu & Boule de Glace)
 * utilisant le modèle partagé ball.geo.json + ball.animation.json.
 */
@Environment(EnvType.CLIENT)
public class MarioBallProjectileRenderer<T extends BouncingMarioProjectileEntity> extends GeoEntityRenderer<T> {
    private static final ResourceLocation FIREBALL_TEXTURE = Mario_overworld.id("textures/entity/fireball.png");
    private static final ResourceLocation ICEBALL_TEXTURE = Mario_overworld.id("textures/entity/iceball.png");

    public MarioBallProjectileRenderer(EntityRendererProvider.Context renderManager) {
        super(renderManager, new DefaultedEntityGeoModel<T>(Mario_overworld.id("ball"), false) {
            @Override
            public ResourceLocation getTextureResource(T animatable) {
                return animatable.isIceType() ? ICEBALL_TEXTURE : FIREBALL_TEXTURE;
            }
        });
        this.shadowRadius = 0.25F;
    }

    @Override
    public RenderType getRenderType(
            T animatable,
            ResourceLocation texture,
            @Nullable MultiBufferSource bufferSource,
            float partialTick
    ) {
        // Cutout écrit la profondeur et garde le backface culling :
        // les couches négatives (layer2/layer3) ne montrent que leurs parois arrière derrière le noyau intérieur.
        return RenderType.entityCutout(texture);
    }

    @Override
    public ResourceLocation getTextureLocation(T animatable) {
        return animatable.isIceType() ? ICEBALL_TEXTURE : FIREBALL_TEXTURE;
    }

    @Override
    public void render(
            T entity,
            float entityYaw,
            float partialTick,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight
    ) {
        poseStack.pushPose();
        poseStack.scale(0.68F, 0.68F, 0.68F);
        super.render(entity, entityYaw, partialTick, poseStack, bufferSource, LightTexture.FULL_BRIGHT);
        poseStack.popPose();
    }
}
