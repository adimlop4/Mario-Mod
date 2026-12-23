package net.mario.mario_overworld.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.mario.mario_overworld.Mario_overworld;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import software.bernie.geckolib.cache.GeckoLibCache;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.cache.object.GeoCube;
import software.bernie.geckolib.cache.object.GeoQuad;
import software.bernie.geckolib.cache.object.GeoVertex;

/**
 * Affiche le modèle 3D Blockbench/GeckoLib du WalkPhone ({@code geo/armor/walkphone.geo.json})
 * directement sur la tête du joueur ou du mob qui le porte.
 */
@Environment(EnvType.CLIENT)
public final class WalkPhoneHeadRenderer {
    public static final ResourceLocation MODEL_LOCATION = Mario_overworld.id("geo/armor/walkphone.geo.json");
    private static final ResourceLocation TEXTURE_LOCATION = Mario_overworld.id("textures/armor/walkphone.png");

    private WalkPhoneHeadRenderer() {
    }

    public static boolean hasBakedModel() {
        return GeckoLibCache.getBakedModels().get(MODEL_LOCATION) != null;
    }

    public static void render(
            PoseStack poseStack,
            MultiBufferSource buffer,
            int packedLight,
            ModelPart head,
            LivingEntity entity
    ) {
        BakedGeoModel model = GeckoLibCache.getBakedModels().get(MODEL_LOCATION);
        if (model == null) {
            return;
        }

        poseStack.pushPose();
        if (entity.isBaby()) {
            poseStack.translate(0.0F, 0.03125F, 0.0F);
            poseStack.scale(0.7F, 0.7F, 0.7F);
            poseStack.translate(0.0F, 1.0F, 0.0F);
        }

        head.translateAndRotate(poseStack);
        // Convertit le repère tête Minecraft (-Y = haut) vers le repère Bedrock/GeckoLib (+Y = haut, pivot cou = y=24px=1.5)
        poseStack.mulPose(Axis.XP.rotationDegrees(180.0F));
        poseStack.translate(0.0F, -1.5F, 0.0F);

        RenderType renderType = RenderType.entityCutoutNoCull(TEXTURE_LOCATION);
        VertexConsumer consumer = buffer.getBuffer(renderType);
        for (GeoBone bone : model.topLevelBones()) {
            renderBone(poseStack, bone, consumer, packedLight);
        }

        poseStack.popPose();
    }

    private static void renderBone(PoseStack poseStack, GeoBone bone, VertexConsumer consumer, int packedLight) {
        if (Boolean.TRUE.equals(bone.isHidden())) {
            return;
        }
        poseStack.pushPose();
        software.bernie.geckolib.util.RenderUtils.prepMatrixForBone(poseStack, bone);
        Matrix4f poseMat = poseStack.last().pose();
        Matrix3f normalMat = poseStack.last().normal();

        Vector4f posTmp = new Vector4f();
        Vector3f normTmp = new Vector3f();

        for (GeoCube cube : bone.getCubes()) {
            poseStack.pushPose();
            if (cube.rotation() != null) {
                if (cube.rotation().x() != 0.0D || cube.rotation().y() != 0.0D || cube.rotation().z() != 0.0D) {
                    float px = (float) (cube.pivot().x() / 16.0D);
                    float py = (float) (cube.pivot().y() / 16.0D);
                    float pz = (float) (cube.pivot().z() / 16.0D);
                    poseStack.translate(px, py, pz);
                    poseStack.mulPose(Axis.ZP.rotation((float) cube.rotation().z()));
                    poseStack.mulPose(Axis.YP.rotation((float) cube.rotation().y()));
                    poseStack.mulPose(Axis.XP.rotation((float) cube.rotation().x()));
                    poseStack.translate(-px, -py, -pz);
                }
            }
            poseMat = poseStack.last().pose();
            normalMat = poseStack.last().normal();

            for (GeoQuad quad : cube.quads()) {
                if (quad == null) {
                    continue;
                }
                normTmp.set(quad.normal());
                normalMat.transform(normTmp);
                for (GeoVertex vertex : quad.vertices()) {
                    posTmp.set(vertex.position().x(), vertex.position().y(), vertex.position().z(), 1.0F);
                    poseMat.transform(posTmp);
                    consumer.vertex(
                            posTmp.x(), posTmp.y(), posTmp.z(),
                            1.0F, 1.0F, 1.0F, 1.0F,
                            vertex.texU(), vertex.texV(),
                            OverlayTexture.NO_OVERLAY,
                            packedLight,
                            normTmp.x(), normTmp.y(), normTmp.z()
                    );
                }
            }
            poseStack.popPose();
        }

        for (GeoBone child : bone.getChildBones()) {
            renderBone(poseStack, child, consumer, packedLight);
        }
        poseStack.popPose();
    }
}
