package net.mario.mario_overworld.client.model;

import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.util.RenderUtils;

/**
 * Représente un Locator Blockbench (.geo.json) rattaché à un bone GeckoLib.
 * Permet de calculer sa position et son orientation exactes dans le monde en suivant
 * l'orientation du bloc et ses animations en cours.
 */
@Environment(EnvType.CLIENT)
public record BlockbenchLocator(
        String name,
        String boneName,
        float x,
        float y,
        float z,
        float rotX,
        float rotY,
        float rotZ
) {
    /**
     * Calcule la matrice locale du bone dans l'espace du bloc (sans la transformation caméra),
     * en utilisant {@code blockRenderTranslations} capturé par {@code GeoBlockRenderer.preRender}.
     */
    public Matrix4f computeBlockLocalMatrix(Matrix4f blockRenderTranslations, PoseStack poseStack, GeoBone bone) {
        poseStack.pushPose();
        try {
            RenderUtils.prepMatrixForBone(poseStack, bone);
            Matrix4f poseState = new Matrix4f(poseStack.last().pose());
            return new Matrix4f(blockRenderTranslations).invert().mul(poseState);
        } finally {
            poseStack.popPose();
        }
    }

    /**
     * Convertit les coordonnées Bedrock du locator (en pixels 1/16, axe X inversé en GeckoLib)
     * vers la position exacte dans le monde Minecraft.
     */
    public Vec3 toWorldPosition(Matrix4f localMatrix, BlockPos blockPos) {
        Vector4f localPoint = new Vector4f(-this.x / 16.0F, this.y / 16.0F, this.z / 16.0F, 1.0F);
        localPoint.mul(localMatrix);
        return new Vec3(
                blockPos.getX() + localPoint.x(),
                blockPos.getY() + localPoint.y(),
                blockPos.getZ() + localPoint.z()
        );
    }

    /**
     * Transforme un vecteur directionnel local (ex: vers l'avant du haut-parleur) en direction monde normalisée.
     */
    public Vector3f toWorldDirection(Matrix4f localMatrix, float localDx, float localDy, float localDz) {
        Vector4f dir = new Vector4f(localDx, localDy, localDz, 0.0F);
        dir.mul(localMatrix);
        Vector3f result = new Vector3f(dir.x(), dir.y(), dir.z());
        if (result.lengthSquared() > 1.0E-6F) {
            result.normalize();
        } else {
            result.set(0.0F, 1.0F, 0.0F);
        }
        return result;
    }
}
