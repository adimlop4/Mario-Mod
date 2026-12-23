package net.mario.mario_overworld.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.mario.mario_overworld.Mario_overworld;
import net.mario.mario_overworld.entity.projectile.PiranhaPoisonCloudEntity;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/**
 * Rendu 3D volumétrique translucide du Nuage Toxique Piranha (Smash Bros).
 */
@Environment(EnvType.CLIENT)
public class PiranhaPoisonCloudRenderer extends EntityRenderer<PiranhaPoisonCloudEntity> {
    private static final ResourceLocation CLOUD_TEXTURE = Mario_overworld.id("textures/entity/piranha_poison_cloud.png");

    public PiranhaPoisonCloudRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.shadowRadius = 0.0F;
    }

    @Override
    public void render(
            PiranhaPoisonCloudEntity entity,
            float entityYaw,
            float partialTick,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight
    ) {
        float age = entity.tickCount + partialTick;
        float lifeFrac = Math.min(1.0F, age / PiranhaPoisonCloudEntity.MAX_LIFETIME_TICKS);
        float alphaFade = lifeFrac > 0.78F ? Math.max(0.0F, (1.0F - lifeFrac) / 0.22F) : Math.min(1.0F, age / 6.0F);
        float radius = entity.getRadius();
        int baseAlpha = Mth.clamp((int) (140.0F * alphaFade), 10, 170);

        VertexConsumer consumer = bufferSource.getBuffer(RenderType.entityTranslucent(CLOUD_TEXTURE));

        for (int layer = 0; layer < 4; layer++) {
            float yOffset = 0.55F + layer * 0.65F;
            float orbitAngle = age * 0.08F + layer * 1.57F;
            float ox = Mth.cos(orbitAngle) * radius * 0.28F;
            float oz = Mth.sin(orbitAngle) * radius * 0.28F;
            float quadSize = radius * (0.85F + 0.14F * Mth.sin(age * 0.2F + layer));

            poseStack.pushPose();
            poseStack.translate(ox, yOffset, oz);
            poseStack.mulPose(this.entityRenderDispatcher.cameraOrientation());
            poseStack.mulPose(Axis.YP.rotationDegrees(180.0F));

            PoseStack.Pose lastPose = poseStack.last();
            Matrix4f poseMat = lastPose.pose();
            Matrix3f normMat = lastPose.normal();

            int red = layer % 2 == 0 ? 155 : 105;
            int green = layer % 2 == 0 ? 60 : 175;
            int blue = layer % 2 == 0 ? 210 : 85;

            putQuadVertex(consumer, poseMat, normMat, -quadSize, -quadSize, 0.0F, 0.0F, 1.0F, red, green, blue, baseAlpha);
            putQuadVertex(consumer, poseMat, normMat, quadSize, -quadSize, 0.0F, 1.0F, 1.0F, red, green, blue, baseAlpha);
            putQuadVertex(consumer, poseMat, normMat, quadSize, quadSize, 0.0F, 1.0F, 0.0F, red, green, blue, baseAlpha);
            putQuadVertex(consumer, poseMat, normMat, -quadSize, quadSize, 0.0F, 0.0F, 0.0F, red, green, blue, baseAlpha);

            poseStack.popPose();
        }

        super.render(entity, entityYaw, partialTick, poseStack, bufferSource, packedLight);
    }

    private static void putQuadVertex(
            VertexConsumer consumer,
            Matrix4f poseMat,
            Matrix3f normMat,
            float x,
            float y,
            float z,
            float u,
            float v,
            int r,
            int g,
            int b,
            int a
    ) {
        consumer.vertex(poseMat, x, y, z)
                .color(r, g, b, a)
                .uv(u, v)
                .overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT)
                .normal(normMat, 0.0F, 1.0F, 0.0F)
                .endVertex();
    }

    @Override
    public ResourceLocation getTextureLocation(PiranhaPoisonCloudEntity entity) {
        return CLOUD_TEXTURE;
    }
}
