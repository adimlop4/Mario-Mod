package net.mario.mario_overworld.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.mario.mario_overworld.Mario_overworld;
import net.mario.mario_overworld.block.entity.MarioKartItemBoxBlockEntity;
import net.mario.mario_overworld.client.particle.snowstorm.SnowstormParticleManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/**
 * Renderer 3D de la Boîte à Objet Mario Kart :
 * - Cube cristallin arc-en-ciel flottant et tournoyant avec "?" lumineux au centre
 * - Étincelles Snowstorm en continu + burst arc-en-ciel à l'activation / obtention
 * - Pendant la roulette ("STATE_ROLLING"), affiche l'objet en train de défiler au-dessus du socle
 */
@Environment(EnvType.CLIENT)
public class MarioKartItemBoxRenderer implements BlockEntityRenderer<MarioKartItemBoxBlockEntity> {
    private static final ResourceLocation QUESTION_SPRITE = Mario_overworld.id("textures/sprite/question.png");
    private static final ResourceLocation WHITE_TEX = new ResourceLocation("minecraft", "textures/misc/white.png");

    public MarioKartItemBoxRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(
            MarioKartItemBoxBlockEntity be,
            float partialTick,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight,
            int packedOverlay
    ) {
        Level level = be.getLevel();
        long gameTime = level != null ? level.getGameTime() : 0L;
        float time = gameTime + partialTick;
        int state = be.getBoxState();

        double cx = be.getBlockPos().getX() + 0.5D;
        double cy = be.getBlockPos().getY() + 0.55D;
        double cz = be.getBlockPos().getZ() + 0.5D;

        if (be.consumeClientBurstTrigger()) {
            SnowstormParticleManager.spawnBurst(SnowstormParticleManager.ITEM_BOX_BURST_ID, cx, cy, cz, 22);
        }

        if (state == MarioKartItemBoxBlockEntity.STATE_READY) {
            SnowstormParticleManager.updateEmitter(
                    "itembox:" + be.getBlockPos().asLong(),
                    SnowstormParticleManager.ITEM_BOX_SPARKLE_ID,
                    cx, cy, cz,
                    1.0F, 1.0F
            );
            this.renderCrystalCube(poseStack, bufferSource, time, 1.0F, 0.72F);
        } else if (state == MarioKartItemBoxBlockEntity.STATE_ROLLING) {
            SnowstormParticleManager.updateEmitter(
                    "itembox:" + be.getBlockPos().asLong(),
                    SnowstormParticleManager.ITEM_BOX_SPARKLE_ID,
                    cx, cy + 0.15D, cz,
                    1.25F, 1.2F
            );
            this.renderCrystalCube(poseStack, bufferSource, time * 3.0F, 0.55F, 0.35F);

            ItemStack rollingStack = be.getDisplayedRollStack(gameTime);
            if (!rollingStack.isEmpty()) {
                poseStack.pushPose();
                float bob = Mth.sin(time * 0.35F) * 0.08F;
                poseStack.translate(0.5D, 0.62D + bob, 0.5D);
                poseStack.mulPose(Axis.YP.rotationDegrees(time * 14.0F));
                poseStack.scale(0.85F, 0.85F, 0.85F);
                Minecraft.getInstance().getItemRenderer().renderStatic(
                        rollingStack,
                        ItemDisplayContext.GROUND,
                        LightTexture.FULL_BRIGHT,
                        OverlayTexture.NO_OVERLAY,
                        poseStack,
                        bufferSource,
                        level,
                        0
                );
                poseStack.popPose();
            }
        } else {
            // Cooldown : petit cristal translucide qui se reforme doucement avant la réapparition
            float progress = 1.0F - Mth.clamp(be.getStateTicks() / (float) MarioKartItemBoxBlockEntity.COOLDOWN_DURATION_TICKS, 0.0F, 1.0F);
            if (progress > 0.65F) {
                float reform = (progress - 0.65F) / 0.35F;
                this.renderCrystalCube(poseStack, bufferSource, time, 0.25F + 0.75F * reform, 0.32F * reform);
            }
        }
    }

    private void renderCrystalCube(PoseStack poseStack, MultiBufferSource bufferSource, float time, float scale, float alpha) {
        float bob = Mth.sin(time * 0.12F) * 0.10F;
        poseStack.pushPose();
        poseStack.translate(0.5D, 0.55D + bob, 0.5D);
        poseStack.mulPose(Axis.YP.rotationDegrees(time * 2.8F));
        poseStack.mulPose(Axis.XP.rotationDegrees(35.264F));
        poseStack.mulPose(Axis.ZP.rotationDegrees(45.0F));
        poseStack.scale(scale, scale, scale);

        // Couleur arc-en-ciel fluide (HSV -> RGB)
        float hue = (time * 0.015F) % 1.0F;
        int rgb = Mth.hsvToRgb(hue, 0.78F, 1.0F);
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;
        int a = Mth.clamp((int) (alpha * 255.0F), 20, 255);

        VertexConsumer vc = bufferSource.getBuffer(RenderType.entityTranslucent(WHITE_TEX));
        PoseStack.Pose last = poseStack.last();
        Matrix4f pose = last.pose();
        Matrix3f normal = last.normal();
        float s = 0.34F;

        // 6 faces du cube cristallin
        drawQuad(vc, pose, normal, -s, -s,  s,  s, -s,  s,  s,  s,  s, -s,  s,  s, r, g, b, a);
        drawQuad(vc, pose, normal,  s, -s, -s, -s, -s, -s, -s,  s, -s,  s,  s, -s, r, g, b, a);
        drawQuad(vc, pose, normal, -s, -s, -s, -s, -s,  s, -s,  s,  s, -s,  s, -s, r, g, b, a);
        drawQuad(vc, pose, normal,  s, -s,  s,  s, -s, -s,  s,  s, -s,  s,  s,  s, r, g, b, a);
        drawQuad(vc, pose, normal, -s,  s,  s,  s,  s,  s,  s,  s, -s, -s,  s, -s, r, g, b, a);
        drawQuad(vc, pose, normal, -s, -s, -s,  s, -s, -s,  s, -s,  s, -s, -s,  s, r, g, b, a);
        poseStack.popPose();

        // Symbole "?" lumineux au centre face à la caméra
        if (alpha > 0.45F) {
            poseStack.pushPose();
            poseStack.translate(0.5D, 0.55D + bob, 0.5D);
            poseStack.mulPose(Minecraft.getInstance().getEntityRenderDispatcher().cameraOrientation());
            poseStack.mulPose(Axis.YP.rotationDegrees(180.0F));
            float qSize = 0.24F * scale;
            PoseStack.Pose qPose = poseStack.last();
            VertexConsumer qVc = bufferSource.getBuffer(RenderType.entityCutoutNoCull(QUESTION_SPRITE));
            qVertex(qVc, qPose.pose(), qPose.normal(), -qSize, -qSize, 0.0F, 0.0F, 1.0F);
            qVertex(qVc, qPose.pose(), qPose.normal(),  qSize, -qSize, 0.0F, 1.0F, 1.0F);
            qVertex(qVc, qPose.pose(), qPose.normal(),  qSize,  qSize, 0.0F, 1.0F, 0.0F);
            qVertex(qVc, qPose.pose(), qPose.normal(), -qSize,  qSize, 0.0F, 0.0F, 0.0F);
            poseStack.popPose();
        }
    }

    private static void drawQuad(
            VertexConsumer vc, Matrix4f pose, Matrix3f normal,
            float x1, float y1, float z1,
            float x2, float y2, float z2,
            float x3, float y3, float z3,
            float x4, float y4, float z4,
            int r, int g, int b, int a
    ) {
        vc.vertex(pose, x1, y1, z1).color(r, g, b, a).uv(0.0F, 1.0F).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(normal, 0.0F, 1.0F, 0.0F).endVertex();
        vc.vertex(pose, x2, y2, z2).color(r, g, b, a).uv(1.0F, 1.0F).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(normal, 0.0F, 1.0F, 0.0F).endVertex();
        vc.vertex(pose, x3, y3, z3).color(r, g, b, a).uv(1.0F, 0.0F).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(normal, 0.0F, 1.0F, 0.0F).endVertex();
        vc.vertex(pose, x4, y4, z4).color(r, g, b, a).uv(0.0F, 0.0F).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(normal, 0.0F, 1.0F, 0.0F).endVertex();
    }

    private static void qVertex(VertexConsumer vc, Matrix4f pose, Matrix3f normal, float x, float y, float z, float u, float v) {
        vc.vertex(pose, x, y, z)
                .color(255, 255, 255, 255)
                .uv(u, v)
                .overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT)
                .normal(normal, 0.0F, 1.0F, 0.0F)
                .endVertex();
    }
}
