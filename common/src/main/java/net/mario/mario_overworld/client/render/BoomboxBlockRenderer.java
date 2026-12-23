package net.mario.mario_overworld.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.mario.mario_overworld.Mario_overworld;
import net.mario.mario_overworld.block.entity.BoomboxBlockEntity;
import net.mario.mario_overworld.client.model.BlockbenchLocator;
import net.mario.mario_overworld.client.model.BlockbenchLocatorLoader;
import net.mario.mario_overworld.client.particle.snowstorm.SnowstormParticleManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.model.DefaultedBlockGeoModel;
import software.bernie.geckolib.renderer.GeoBlockRenderer;

import java.util.List;

/**
 * Renderer de la Boombox : modèle GeckoLib animé + notes de musique RGB (Snowstorm)
 * émises depuis les locators Blockbench "music_notes_left" et "music_notes_right".
 */
@Environment(EnvType.CLIENT)
public class BoomboxBlockRenderer extends GeoBlockRenderer<BoomboxBlockEntity> {
    private static final ResourceLocation TEXTURE = Mario_overworld.id("textures/block/boombox.png");

    public BoomboxBlockRenderer() {
        super(new DefaultedBlockGeoModel<>(Mario_overworld.id("boombox")));
    }

    @Override
    public ResourceLocation getTextureLocation(BoomboxBlockEntity animatable) {
        return TEXTURE;
    }

    @Override
    public RenderType getRenderType(
            BoomboxBlockEntity animatable,
            ResourceLocation texture,
            @Nullable MultiBufferSource bufferSource,
            float partialTick
    ) {
        return RenderType.entityCutoutNoCull(texture);
    }

    @Override
    public void renderRecursively(
            PoseStack poseStack,
            BoomboxBlockEntity animatable,
            GeoBone bone,
            RenderType renderType,
            MultiBufferSource bufferSource,
            VertexConsumer buffer,
            boolean isReRender,
            float partialTick,
            int packedLight,
            int packedOverlay,
            float red,
            float green,
            float blue,
            float alpha
    ) {
        super.renderRecursively(poseStack, animatable, bone, renderType, bufferSource, buffer, isReRender, partialTick, packedLight, packedOverlay, red, green, blue, alpha);

        if (isReRender || !animatable.isMusicActive()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.isPaused() || mc.level == null) {
            return;
        }

        List<BlockbenchLocator> locators = BlockbenchLocatorLoader.getLocatorsForBone(
                this.getGeoModel().getModelResource(animatable),
                bone.getName()
        );
        if (locators.isEmpty()) {
            return;
        }

        for (BlockbenchLocator locator : locators) {
            String locName = locator.name();
            boolean isLeft = "music_notes_left".equals(locName);
            boolean isRight = "music_notes_right".equals(locName);
            if (!isLeft && !isRight) {
                continue;
            }

            Matrix4f localMatrix = locator.computeBlockLocalMatrix(this.blockRenderTranslations, poseStack, bone);
            Vec3 worldPos = locator.toWorldPosition(localMatrix, animatable.getBlockPos());
            if (!Double.isFinite(worldPos.x) || !Double.isFinite(worldPos.y) || !Double.isFinite(worldPos.z)) {
                continue;
            }
            float lateral = isLeft ? -0.22F : 0.22F;
            Vector3f dir = locator.toWorldDirection(localMatrix, lateral, 0.28F, -1.0F);

            SnowstormParticleManager.updateDirectionalRgbEmitter(
                    "boombox:" + animatable.getBlockPos().asLong() + ":" + locName,
                    SnowstormParticleManager.BOOMBOX_NOTE_ID,
                    worldPos.x, worldPos.y, worldPos.z,
                    dir.x(), dir.y(), dir.z(),
                    0.30F
            );
        }
    }
}
