package net.mario.mario_overworld.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.mario.mario_overworld.Mario_overworld;
import net.mario.mario_overworld.client.model.MarioGeoModel;
import net.mario.mario_overworld.client.render.layer.MarioEmissiveGeoLayer;
import net.mario.mario_overworld.client.render.layer.ToadBackpackGeoLayer;
import net.mario.mario_overworld.entity.custom.DataDrivenMarioEntity;
import net.mario.mario_overworld.entity.custom.PiranhaPlantEntity;
import net.mario.mario_overworld.entity.custom.ToadEntity;
import net.mario.mario_overworld.registry.ModItems;
import net.mario.mario_overworld.util.MarioFreezeManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.model.DefaultedEntityGeoModel;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.util.RenderUtils;

/**
 * Système de rendu automatisé "Plug & Play" basé sur GeckoLib 4.
 * Gère aussi automatiquement l'échelle de taille aléatoire (min_scale / max_scale de mobs.json),
 * le chaînage matriciel direct du groupe "goomba" de chaque passager sur le bone "locator_head_top" du Goomba inférieur,
 * ainsi que l'affichage des sprites d'alerte Mario ("?" question.png et "!" exclamation.png) au-dessus du modèle !
 */
@Environment(EnvType.CLIENT)
public class AutoGeckoRenderer<T extends LivingEntity & GeoEntity> extends GeoEntityRenderer<T> {
    private static final ResourceLocation QUESTION_SPRITE = Mario_overworld.id("textures/sprite/question.png");
    private static final ResourceLocation EXCLAMATION_SPRITE = Mario_overworld.id("textures/sprite/exclamation.png");
    private static final ResourceLocation SWEAT_SPRITE = Mario_overworld.id("textures/sprite/sweat.png");

    private static ItemStack cachedSpikeBallRenderStack;
    private boolean renderingTowerPassenger = false;
    private @Nullable Matrix4f pendingSpikePose;
    private @Nullable Matrix3f pendingSpikeNormal;
    private int pendingSpikeLight;
    private @Nullable Matrix4f pendingChargePose;
    private @Nullable Matrix3f pendingChargeNormal;
    private @Nullable DataDrivenMarioEntity pendingTowerRider;
    private @Nullable Matrix4f pendingRiderPose;
    private @Nullable Matrix3f pendingRiderNormal;

    public AutoGeckoRenderer(EntityRendererProvider.Context renderManager, String entityName) {
        this(renderManager, entityName, false, 0.5f, false);
    }

    public AutoGeckoRenderer(
            EntityRendererProvider.Context renderManager,
            String entityName,
            boolean turnsHead,
            float shadowRadius
    ) {
        this(renderManager, entityName, turnsHead, shadowRadius, false);
    }

    public AutoGeckoRenderer(
            EntityRendererProvider.Context renderManager,
            String entityName,
            boolean turnsHead,
            float shadowRadius,
            boolean hasEmissiveLayer
    ) {
        super(renderManager, new MarioGeoModel<>(Mario_overworld.id(entityName), turnsHead));
        this.shadowRadius = shadowRadius;
        if (hasEmissiveLayer) {
            this.addRenderLayer(new MarioEmissiveGeoLayer<>(this));
        }
        if ("toad".equalsIgnoreCase(entityName)) {
            this.addRenderLayer(new ToadBackpackGeoLayer<>(this));
        }
    }

    @Override
    public float getMotionAnimThreshold(T animatable) {
        return 0.0008F;
    }

    @Override
    public boolean shouldRender(T livingEntity, Frustum camera, double camX, double camY, double camZ) {
        if (livingEntity instanceof DataDrivenMarioEntity marioMob && marioMob.isPassenger() && marioMob.getVehicle() instanceof DataDrivenMarioEntity) {
            return false;
        }
        if (livingEntity instanceof DataDrivenMarioEntity marioMob && marioMob.isVehicle()) {
            // Étend la boîte de visibilité jusqu'au sommet de la tour (même pour une tour de 20 Goombas !)
            // afin que toute la tour reste rendue même quand la caméra regarde uniquement le haut de la pile.
            AABB towerBox = marioMob.getBoundingBoxForCulling()
                    .expandTowards(0.0D, marioMob.getTowerTotalHeight() + 1.5D, 0.0D)
                    .inflate(2.5D);
            if (camera.isVisible(towerBox)) {
                return true;
            }
        }
        return super.shouldRender(livingEntity, camera, camX, camY, camZ);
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
        // Les Goombas passagers d'une tour ne sont JAMAIS rendus séparément par LevelRenderer :
        // ils sont rendus directement à la suite du Goomba du bas de façon strictement verticale.
        if (!this.renderingTowerPassenger
                && entity instanceof DataDrivenMarioEntity stacked
                && stacked.isPassenger()
                && stacked.getVehicle() instanceof DataDrivenMarioEntity) {
            return;
        }

        super.render(entity, entityYaw, partialTick, poseStack, bufferSource, packedLight);

        if (MarioFreezeManager.isFrozen(entity)) {
            MarioFreezeRenderer.renderFrozenIceBlock(entity, poseStack, bufferSource, packedLight);
        }

        // Seul un Goomba au sol (!isPassenger()) affiche le sprite "?" ou "!".
        // Le PoseStack est ici 100 % à l'origine du Goomba, parfaitement stable dans le monde.
        if (!this.renderingTowerPassenger
                && entity instanceof DataDrivenMarioEntity marioMob
                && marioMob.isAlive()
                && !marioMob.isCrushed()
                && !marioMob.isPassenger()) {
            int alertState = marioMob.getAlertState();
            int alertTicks = marioMob.getAlertTicks();
            boolean isChasing = marioMob.isChasing();

            // PRIORITÉ ABSOLUE : exclamation.png prime TOUJOURS sur question.png !
            // Si le Goomba a pris l'aggro (isChasing) ou est en ALERT_EXCLAMATION,
            // c'est OBLIGATOIREMENT le sprite exclamation.png qui est affiché.
            int effectiveAlertState = alertState;
            if (isChasing && alertTicks > 0) {
                effectiveAlertState = DataDrivenMarioEntity.ALERT_EXCLAMATION;
            }

            if ((effectiveAlertState == DataDrivenMarioEntity.ALERT_QUESTION
                    || effectiveAlertState == DataDrivenMarioEntity.ALERT_EXCLAMATION)
                    && alertTicks > 0) {
                this.renderAlertSprite(marioMob, effectiveAlertState, alertTicks, partialTick, poseStack, bufferSource);
            }

            boolean isStressedMob = (marioMob instanceof ToadEntity toad && toad.isStressed())
                    || (marioMob.isGoomba() && marioMob.getGoombaState() == DataDrivenMarioEntity.GOOMBA_STATE_PANIC);
            if (isStressedMob) {
                this.renderSweatSprite(marioMob, partialTick, poseStack, bufferSource);
            }
        }
    }

    private void renderAlertSprite(
            DataDrivenMarioEntity marioMob,
            int alertState,
            int alertTicks,
            float partialTick,
            PoseStack poseStack,
            MultiBufferSource bufferSource
    ) {
        ResourceLocation spriteTexture = alertState == DataDrivenMarioEntity.ALERT_QUESTION
                ? QUESTION_SPRITE
                : EXCLAMATION_SPRITE;
        int maxDuration = alertState == DataDrivenMarioEntity.ALERT_QUESTION
                ? DataDrivenMarioEntity.QUESTION_DURATION_TICKS
                : DataDrivenMarioEntity.EXCLAMATION_DURATION_TICKS;

        float elapsed = Math.max(0.0F, (maxDuration - alertTicks) + partialTick);
        float popScale;
        if (elapsed < 3.0F) {
            popScale = Mth.lerp(elapsed / 3.0F, 0.45F, 1.25F);
        } else if (elapsed < 6.0F) {
            popScale = Mth.lerp((elapsed - 3.0F) / 3.0F, 1.25F, 1.0F);
        } else {
            popScale = 1.0F + 0.03F * Mth.sin(elapsed * 0.35F);
        }

        // Position 100 % statique et flottante par rapport au mob (centrée au-dessus de la tête/tour) :
        // parfaitement visible dans le monde 3D, même à grande distance !
        float hoverBob = 0.035F * Mth.sin(elapsed * 0.35F);
        poseStack.pushPose();
        try {
            poseStack.translate(0.0D, marioMob.getTowerTotalHeight() + 0.62D + hoverBob, 0.0D);
            poseStack.mulPose(this.entityRenderDispatcher.cameraOrientation());
            poseStack.mulPose(Axis.YP.rotationDegrees(180.0F));

            float size = 0.46F * popScale;
            PoseStack.Pose lastPose = poseStack.last();
            Matrix4f poseMatrix = lastPose.pose();
            Matrix3f normalMatrix = lastPose.normal();

            VertexConsumer vertexConsumer = bufferSource.getBuffer(RenderType.entityCutoutNoCull(spriteTexture));
            int fullBright = LightTexture.FULL_BRIGHT;

            // Quad billboard centré face à la caméra (non inversé pour que le "?" soit à l'endroit !)
            vertex(vertexConsumer, poseMatrix, normalMatrix, -size, -size, 0.0F, 0.0F, 1.0F, fullBright);
            vertex(vertexConsumer, poseMatrix, normalMatrix, size, -size, 0.0F, 1.0F, 1.0F, fullBright);
            vertex(vertexConsumer, poseMatrix, normalMatrix, size, size, 0.0F, 1.0F, 0.0F, fullBright);
            vertex(vertexConsumer, poseMatrix, normalMatrix, -size, size, 0.0F, 0.0F, 0.0F, fullBright);
        } finally {
            poseStack.popPose();
        }
    }

    private void renderSweatSprite(
            LivingEntity mob,
            float partialTick,
            PoseStack poseStack,
            MultiBufferSource bufferSource
    ) {
        float age = mob.tickCount + partialTick;
        float pulse = 0.5F + 0.5F * Mth.sin(age * 0.55F);
        float scale = 0.30F * (0.86F + 0.22F * pulse);
        float drift = 0.045F * pulse;

        poseStack.pushPose();
        try {
            // Placé au sommet de la hitbox (ou de la tour complète)
            double sweatHeight = mob instanceof DataDrivenMarioEntity dm ? dm.getTowerTotalHeight() : mob.getBbHeight();
            poseStack.translate(0.0D, sweatHeight + 0.08D, 0.0D);
            poseStack.mulPose(this.entityRenderDispatcher.cameraOrientation());
            poseStack.mulPose(Axis.YP.rotationDegrees(180.0F));
            poseStack.translate(0.30F + drift, 0.08F + drift, 0.0F);

            PoseStack.Pose lastPose = poseStack.last();
            Matrix4f poseMatrix = lastPose.pose();
            Matrix3f normalMatrix = lastPose.normal();

            VertexConsumer vertexConsumer = bufferSource.getBuffer(RenderType.entityCutoutNoCull(SWEAT_SPRITE));
            int fullBright = LightTexture.FULL_BRIGHT;

            vertex(vertexConsumer, poseMatrix, normalMatrix, -scale, -scale, 0.0F, 0.0F, 1.0F, fullBright);
            vertex(vertexConsumer, poseMatrix, normalMatrix, scale, -scale, 0.0F, 1.0F, 1.0F, fullBright);
            vertex(vertexConsumer, poseMatrix, normalMatrix, scale, scale, 0.0F, 1.0F, 0.0F, fullBright);
            vertex(vertexConsumer, poseMatrix, normalMatrix, -scale, scale, 0.0F, 0.0F, 0.0F, fullBright);
        } finally {
            poseStack.popPose();
        }
    }

    private static void vertex(
            VertexConsumer consumer,
            Matrix4f poseMatrix,
            Matrix3f normalMatrix,
            float x,
            float y,
            float z,
            float u,
            float v,
            int packedLight
    ) {
        consumer.vertex(poseMatrix, x, y, z)
                .color(255, 255, 255, 255)
                .uv(u, v)
                .overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(packedLight)
                .normal(normalMatrix, 0.0F, 1.0F, 0.0F)
                .endVertex();
    }

    @Override
    public void renderRecursively(
            PoseStack poseStack,
            T animatable,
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
        if ("locator_power_up".equals(bone.getName())
                && !isReRender
                && animatable instanceof PiranhaPlantEntity piranha
                && piranha.getPiranhaState() != PiranhaPlantEntity.STATE_HIDDEN
                && piranha.clientRetraction < 0.05F) {
            boolean renderSpike = piranha.getEvolutionType() == PiranhaPlantEntity.EvolutionType.PTOOIE
                    && piranha.hasSpikeBall()
                    && piranha.getPiranhaState() != PiranhaPlantEntity.STATE_SLEEPING;
            boolean renderBallCharge = piranha.getPowerUpChargeTicks() > 0
                    && (piranha.getEvolutionType() == PiranhaPlantEntity.EvolutionType.FIRE
                    || piranha.getEvolutionType() == PiranhaPlantEntity.EvolutionType.ICE);
            if (renderSpike || renderBallCharge) {
                super.renderRecursively(poseStack, animatable, bone, renderType, bufferSource, buffer, isReRender, partialTick, packedLight, packedOverlay, red, green, blue, alpha);
                this.captureLocatorMatrix(poseStack, bone, (pose, normal) -> {
                    if (renderSpike) {
                        this.pendingSpikePose = pose;
                        this.pendingSpikeNormal = normal;
                        this.pendingSpikeLight = packedLight;
                    }
                    if (renderBallCharge) {
                        this.pendingChargePose = pose;
                        this.pendingChargeNormal = normal;
                    }
                });
                return;
            }
        }

        // Attachement dynamique des Goombas passagers directement au bone "locator_head_top" du Goomba inférieur :
        // capture la matrice pendant renderRecursively et diffère le rendu imbriqué à renderFinal().
        if ("locator_head_top".equals(bone.getName())
                && !isReRender
                && animatable instanceof DataDrivenMarioEntity marioMob
                && !marioMob.getPassengers().isEmpty()) {
            Entity firstPassenger = marioMob.getPassengers().get(0);
            if (firstPassenger instanceof DataDrivenMarioEntity riderGoomba && riderGoomba.isAlive() && !riderGoomba.isCrushed()) {
                super.renderRecursively(poseStack, animatable, bone, renderType, bufferSource, buffer, isReRender, partialTick, packedLight, packedOverlay, red, green, blue, alpha);
                this.captureLocatorMatrix(poseStack, bone, (pose, normal) -> {
                    this.pendingTowerRider = riderGoomba;
                    this.pendingRiderPose = pose;
                    this.pendingRiderNormal = normal;
                });
                return;
            }
        }

        super.renderRecursively(poseStack, animatable, bone, renderType, bufferSource, buffer, isReRender, partialTick, packedLight, packedOverlay, red, green, blue, alpha);
    }

    private void captureLocatorMatrix(
            PoseStack poseStack,
            GeoBone bone,
            java.util.function.BiConsumer<Matrix4f, Matrix3f> consumer
    ) {
        poseStack.pushPose();
        try {
            RenderUtils.prepMatrixForBone(poseStack, bone);
            RenderUtils.translateToPivotPoint(poseStack, bone);
            PoseStack.Pose last = poseStack.last();
            consumer.accept(new Matrix4f(last.pose()), new Matrix3f(last.normal()));
        } finally {
            poseStack.popPose();
        }
    }

    private void clearPendingAttachments() {
        this.pendingSpikePose = null;
        this.pendingSpikeNormal = null;
        this.pendingSpikeLight = 0;
        this.pendingChargePose = null;
        this.pendingChargeNormal = null;
        this.pendingTowerRider = null;
        this.pendingRiderPose = null;
        this.pendingRiderNormal = null;
    }

    @Override
    public void renderFinal(
            PoseStack poseStack,
            T animatable,
            BakedGeoModel model,
            MultiBufferSource bufferSource,
            VertexConsumer buffer,
            float partialTick,
            int packedLight,
            int packedOverlay,
            float red,
            float green,
            float blue,
            float alpha
    ) {
        super.renderFinal(poseStack, animatable, model, bufferSource, buffer, partialTick, packedLight, packedOverlay, red, green, blue, alpha);

        Matrix4f spikePose = this.pendingSpikePose;
        Matrix3f spikeNormal = this.pendingSpikeNormal;
        int spikeLight = this.pendingSpikeLight;
        Matrix4f chargePose = this.pendingChargePose;
        Matrix3f chargeNormal = this.pendingChargeNormal;
        DataDrivenMarioEntity rider = this.pendingTowerRider;
        Matrix4f riderPose = this.pendingRiderPose;
        Matrix3f riderNormal = this.pendingRiderNormal;
        this.clearPendingAttachments();

        if (spikePose != null && spikeNormal != null && animatable instanceof PiranhaPlantEntity piranha) {
            this.renderPtooieSpikeBallOnLocator(piranha, spikePose, spikeNormal, poseStack, bufferSource, partialTick, spikeLight);
        }

        if (chargePose != null && chargeNormal != null && animatable instanceof PiranhaPlantEntity piranha) {
            this.renderPowerUpChargeOnLocator(piranha, chargePose, chargeNormal, poseStack, bufferSource, partialTick);
        }

        if (rider != null && riderPose != null && riderNormal != null && animatable instanceof DataDrivenMarioEntity parentGoomba) {
            this.renderTowerPassengerOnLocator(parentGoomba, rider, riderPose, riderNormal, poseStack, bufferSource, partialTick);
        }
    }

    @Override
    public void doPostRenderCleanup() {
        this.clearPendingAttachments();
        super.doPostRenderCleanup();
    }

    private void renderPtooieSpikeBallOnLocator(
            PiranhaPlantEntity piranha,
            Matrix4f locatorPose,
            Matrix3f locatorNormal,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            float partialTick,
            int packedLight
    ) {
        if (cachedSpikeBallRenderStack == null || cachedSpikeBallRenderStack.isEmpty()) {
            cachedSpikeBallRenderStack = new ItemStack(ModItems.SPIKE_BALL.get());
        }
        poseStack.pushPose();
        try {
            poseStack.last().pose().set(locatorPose);
            poseStack.last().normal().set(locatorNormal);

            float age = piranha.tickCount + partialTick;
            float hoverOffset = 0.28F + Mth.sin(age * 0.25F) * 0.08F;
            poseStack.translate(0.0F, hoverOffset, 0.0F);
            poseStack.mulPose(Axis.YP.rotationDegrees(age * 6.0F));
            poseStack.mulPose(Axis.XP.rotationDegrees(Mth.sin(age * 0.15F) * 14.0F));
            poseStack.scale(0.85F, 0.85F, 0.85F);

            Minecraft.getInstance().getItemRenderer().renderStatic(
                    cachedSpikeBallRenderStack,
                    ItemDisplayContext.FIXED,
                    packedLight,
                    OverlayTexture.NO_OVERLAY,
                    poseStack,
                    bufferSource,
                    piranha.level(),
                    piranha.getId()
            );
        } finally {
            poseStack.popPose();
        }
    }

    private void renderPowerUpChargeOnLocator(
            PiranhaPlantEntity piranha,
            Matrix4f locatorPose,
            Matrix3f locatorNormal,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            float partialTick
    ) {
        int chargeTicks = piranha.getPowerUpChargeTicks();
        if (chargeTicks <= 0) {
            return;
        }
        float remaining = Math.max(0.0F, chargeTicks - partialTick);
        float progress = Mth.clamp(
                1.0F - (remaining / (float) PiranhaPlantEntity.POWERUP_RELEASE_DELAY_TICKS),
                0.0F,
                1.0F
        );
        // Progression fluide de la gorge (sous locator_power_up) jusqu'au centre exact de locator_power_up à t=0.17s
        float eased = 1.0F - (1.0F - progress) * (1.0F - progress);
        float localY = Mth.lerp(eased, -0.68F, 0.0F);
        float ballScale = Mth.lerp(eased, 0.25F, 0.68F);
        boolean isIce = piranha.getEvolutionType() == PiranhaPlantEntity.EvolutionType.ICE;

        poseStack.pushPose();
        try {
            poseStack.last().pose().set(locatorPose);
            poseStack.last().normal().set(locatorNormal);
            poseStack.translate(0.0F, localY, 0.0F);
            MarioHeldPowerUpRenderer.renderWorldBall(isIce, poseStack, bufferSource, ballScale);
        } finally {
            poseStack.popPose();
        }
    }

    private void renderTowerPassengerOnLocator(
            DataDrivenMarioEntity parentGoomba,
            DataDrivenMarioEntity riderGoomba,
            Matrix4f locatorPose,
            Matrix3f locatorNormal,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            float partialTick
    ) {
        poseStack.pushPose();
        boolean wasRendering = this.renderingTowerPassenger;
        try {
            poseStack.last().pose().set(locatorPose);
            poseStack.last().normal().set(locatorNormal);

            // 2. Annulation de l'échelle du parent pour que le passager ait son échelle propre dans le monde :
            float parentScale = Math.max(0.01F, parentGoomba.getMobScale());
            float cancelParentScale = 1.0F / parentScale;
            if (Math.abs(cancelParentScale - 1.0F) > 0.001F) {
                poseStack.scale(cancelParentScale, cancelParentScale, cancelParentScale);
            }

            // 3. Compensation de la rotation de corps (lerpBodyRot) + léger -0.01f Y anti-dérive GeckoLib actuallyRender.
            float riderYaw = Mth.rotLerp(partialTick, parentGoomba.yBodyRotO, parentGoomba.yBodyRot);
            poseStack.translate(0.0F, -0.01F, 0.0F);
            poseStack.mulPose(Axis.YP.rotationDegrees(riderYaw - 180.0F));

            this.renderingTowerPassenger = true;
            int riderLight = this.entityRenderDispatcher.getPackedLightCoords(riderGoomba, partialTick);
            @SuppressWarnings("unchecked")
            T riderAnimatable = (T) riderGoomba;
            super.render(riderAnimatable, riderYaw, partialTick, poseStack, bufferSource, riderLight);
        } finally {
            this.renderingTowerPassenger = wasRendering;
            poseStack.popPose();
        }
    }

    @Override
    public void preRender(
            PoseStack poseStack,
            T animatable,
            BakedGeoModel model,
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
        if (!isReRender) {
            this.clearPendingAttachments();
        }
        if (!isReRender && animatable instanceof DataDrivenMarioEntity marioMob) {
            float scale = marioMob.getMobScale();
            if (Math.abs(scale - 1.0F) > 0.001F) {
                poseStack.scale(scale, scale, scale);
            }
        }
        super.preRender(poseStack, animatable, model, bufferSource, buffer, isReRender, partialTick, packedLight, packedOverlay, red, green, blue, alpha);
    }

    public static <T extends LivingEntity & GeoEntity> EntityRendererProvider<T> of(String entityName) {
        return context -> new AutoGeckoRenderer<>(context, entityName);
    }

    public static <T extends LivingEntity & GeoEntity> EntityRendererProvider<T> of(
            String entityName,
            boolean turnsHead,
            float shadowRadius
    ) {
        return context -> new AutoGeckoRenderer<>(context, entityName, turnsHead, shadowRadius, false);
    }

    public static <T extends LivingEntity & GeoEntity> EntityRendererProvider<T> ofEmissive(
            String entityName,
            boolean turnsHead,
            float shadowRadius
    ) {
        return context -> new AutoGeckoRenderer<>(context, entityName, turnsHead, shadowRadius, true);
    }
}
