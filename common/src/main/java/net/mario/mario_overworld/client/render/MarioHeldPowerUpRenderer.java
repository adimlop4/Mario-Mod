package net.mario.mario_overworld.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.mario.mario_overworld.Mario_overworld;
import net.mario.mario_overworld.client.particle.snowstorm.SnowstormEmitter;
import net.mario.mario_overworld.client.particle.snowstorm.SnowstormParticleDefinition;
import net.mario.mario_overworld.client.particle.snowstorm.SnowstormParticleLoader;
import net.mario.mario_overworld.client.particle.snowstorm.SnowstormParticleManager;
import net.mario.mario_overworld.powerup.PlayerPowerUpData;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import software.bernie.geckolib.core.animatable.GeoAnimatable;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoObjectRenderer;
import software.bernie.geckolib.util.GeckoLibUtil;
import software.bernie.geckolib.util.RenderUtils;

/**
 * Affiche la Boule de Feu ou la Boule de Glace (ball.geo.json + ball.animation.json)
 * flottant et tournoyant au-dessus de la main vide du joueur (1ère et 3ème personne).
 * Permet notamment d'utiliser la Boule de Feu comme torche stylée dans le noir !
 */
@Environment(EnvType.CLIENT)
public final class MarioHeldPowerUpRenderer {
    private static final ResourceLocation BALL_MODEL = Mario_overworld.id("geo/entity/ball.geo.json");
    private static final ResourceLocation BALL_ANIMATION = Mario_overworld.id("animations/entity/ball.animation.json");
    private static final ResourceLocation FIREBALL_TEXTURE = Mario_overworld.id("textures/entity/fireball.png");
    private static final ResourceLocation ICEBALL_TEXTURE = Mario_overworld.id("textures/entity/iceball.png");
    private static final RawAnimation FLOAT_ANIM = RawAnimation.begin().thenLoop("float");

    private static final HeldBallAnimatable FIRE_ANIMATABLE = new HeldBallAnimatable(false);
    private static final HeldBallAnimatable ICE_ANIMATABLE = new HeldBallAnimatable(true);
    private static final HeldBallRenderer RENDERER = new HeldBallRenderer();
    private static final ResourceLocation[] FIRE_EFFECTS = {
            SnowstormParticleManager.FIREBALL_FLAME_ID,
            SnowstormParticleManager.FIREBALL_EMBER_ID
    };
    private static final ResourceLocation[] ICE_EFFECTS = {
            SnowstormParticleManager.ICEBALL_MIST_ID,
            SnowstormParticleManager.ICEBALL_CRYSTAL_ID,
            SnowstormParticleManager.ICEBALL_FROST_ID
    };

    private static PlayerPowerUpData.PowerUpType activeFirstPersonType = PlayerPowerUpData.PowerUpType.NONE;
    private static final java.util.List<SnowstormEmitter> heldEmitters = new java.util.ArrayList<>();

    private MarioHeldPowerUpRenderer() {
    }

    public static void clearFirstPersonCache() {
        activeFirstPersonType = PlayerPowerUpData.PowerUpType.NONE;
        heldEmitters.clear();
    }

    public static void tickFirstPersonSnowstorm(PlayerPowerUpData.PowerUpType type) {
        if (type == null || !type.isActive()) {
            activeFirstPersonType = PlayerPowerUpData.PowerUpType.NONE;
            heldEmitters.clear();
            return;
        }
        if (activeFirstPersonType != type) {
            activeFirstPersonType = type;
            heldEmitters.clear();
        }
        ResourceLocation[] effects = type == PlayerPowerUpData.PowerUpType.ICE ? ICE_EFFECTS : FIRE_EFFECTS;
        if (heldEmitters.isEmpty()) {
            for (ResourceLocation id : effects) {
                SnowstormParticleDefinition def = SnowstormParticleLoader.get(id);
                if (def != null) {
                    SnowstormEmitter emitter = new SnowstormEmitter(def, 0.5D, 0.376D, 0.5D);
                    emitter.setScale(1.65F, 1.35F);
                    heldEmitters.add(emitter);
                }
            }
        }
        for (SnowstormEmitter emitter : heldEmitters) {
            emitter.tick(0.05F);
        }
    }

    public static void renderFirstPersonHeldBall(
            AbstractClientPlayer player,
            float partialTicks,
            float equipProgress,
            float swingProgress,
            HumanoidArm arm,
            PoseStack poseStack,
            MultiBufferSource bufferSource
    ) {
        PlayerPowerUpData.PowerUpType type = PlayerPowerUpData.getPowerUpType(player);
        if (!type.isActive()) {
            return;
        }
        HeldBallAnimatable animatable = type == PlayerPowerUpData.PowerUpType.ICE ? ICE_ANIMATABLE : FIRE_ANIMATABLE;
        int armSign = arm == HumanoidArm.RIGHT ? 1 : -1;
        float swingSqrt = Mth.sqrt(swingProgress);
        float swingOffset = -0.35F * Mth.sin(swingSqrt * (float) Math.PI);

        poseStack.pushPose();
        // Positionnement stylé au-dessus de la paume en vue subjective (flotte et roule sans tourner sur le côté)
        poseStack.translate(
                armSign * (0.42F - 0.10F * swingSqrt),
                -0.24F + equipProgress * -0.55F + 0.08F * Mth.sin(swingProgress * (float) Math.PI),
                -0.72F + swingOffset * 0.4F
        );
        poseStack.scale(0.26F, 0.26F, 0.26F);
        // Compense le translate(0.5, 0.51, 0.5) interne de GeoObjectRenderer#preRender
        poseStack.translate(-0.5F, -0.51F, -0.5F);
        RENDERER.render(poseStack, animatable, bufferSource, null, null, LightTexture.FULL_BRIGHT);
        if (bufferSource instanceof MultiBufferSource.BufferSource batchSource) {
            batchSource.endBatch();
        }
        if (type == activeFirstPersonType) {
            for (SnowstormEmitter emitter : heldEmitters) {
                emitter.renderLocalViewSpace(poseStack, partialTicks);
            }
        }
        poseStack.popPose();
    }

    public static void renderThirdPersonHeldBall(
            AbstractClientPlayer player,
            float partialTicks,
            PoseStack poseStack,
            MultiBufferSource bufferSource
    ) {
        PlayerPowerUpData.PowerUpType type = PlayerPowerUpData.getPowerUpType(player);
        if (!type.isActive()) {
            return;
        }
        HeldBallAnimatable animatable = type == PlayerPowerUpData.PowerUpType.ICE ? ICE_ANIMATABLE : FIRE_ANIMATABLE;
        int armSign = player.getMainArm() == HumanoidArm.RIGHT ? 1 : -1;
        float bodyYaw = Mth.rotLerp(partialTicks, player.yBodyRotO, player.yBodyRot);
        float handHeight = player.isCrouching() ? 0.78F : 0.98F;

        poseStack.pushPose();
        poseStack.mulPose(Axis.YP.rotationDegrees(-bodyYaw));
        poseStack.translate(-0.37F * armSign, handHeight, 0.36F);
        poseStack.scale(0.46F, 0.46F, 0.46F);
        poseStack.translate(-0.5F, -0.51F, -0.5F);
        RENDERER.render(poseStack, animatable, bufferSource, null, null, LightTexture.FULL_BRIGHT);
        poseStack.popPose();
    }

    public static void renderWorldBall(
            boolean ice,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            float scale
    ) {
        HeldBallAnimatable animatable = ice ? ICE_ANIMATABLE : FIRE_ANIMATABLE;
        poseStack.pushPose();
        poseStack.scale(scale, scale, scale);
        // Compense le translate(0.5, 0.51, 0.5) interne de GeoObjectRenderer#preRender
        poseStack.translate(-0.5F, -0.51F, -0.5F);
        RENDERER.render(poseStack, animatable, bufferSource, null, null, LightTexture.FULL_BRIGHT);
        poseStack.popPose();
    }

    private static final class HeldBallAnimatable implements GeoAnimatable {
        private final boolean ice;
        private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

        private HeldBallAnimatable(boolean ice) {
            this.ice = ice;
        }

        private boolean isIce() {
            return this.ice;
        }

        @Override
        public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
            controllers.add(new AnimationController<>(this, "spin_controller", 0, state -> state.setAndContinue(FLOAT_ANIM)));
        }

        @Override
        public AnimatableInstanceCache getAnimatableInstanceCache() {
            return this.cache;
        }

        @Override
        public double getTick(Object object) {
            return RenderUtils.getCurrentTick();
        }
    }

    private static final class HeldBallModel extends GeoModel<HeldBallAnimatable> {
        @Override
        public ResourceLocation getModelResource(HeldBallAnimatable animatable) {
            return BALL_MODEL;
        }

        @Override
        public ResourceLocation getTextureResource(HeldBallAnimatable animatable) {
            return animatable.isIce() ? ICEBALL_TEXTURE : FIREBALL_TEXTURE;
        }

        @Override
        public ResourceLocation getAnimationResource(HeldBallAnimatable animatable) {
            return BALL_ANIMATION;
        }

        @Override
        public RenderType getRenderType(HeldBallAnimatable animatable, ResourceLocation texture) {
            // Cutout écrit la profondeur et garde le backface culling :
            // les coques négatives (layer2/layer3) montrent l'intérieur avant l'extérieur et occluent les particules.
            return RenderType.entityCutout(texture);
        }
    }

    private static final class HeldBallRenderer extends GeoObjectRenderer<HeldBallAnimatable> {
        private HeldBallRenderer() {
            super(new HeldBallModel());
        }
    }
}
