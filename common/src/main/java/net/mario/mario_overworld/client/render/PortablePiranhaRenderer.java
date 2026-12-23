package net.mario.mario_overworld.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.mario.mario_overworld.entity.custom.DataDrivenMarioEntity;
import net.mario.mario_overworld.entity.custom.PiranhaPlantEntity;
import net.mario.mario_overworld.item.PottedPiranhaItem;
import net.mario.mario_overworld.powerup.PortablePiranhaManager;
import net.mario.mario_overworld.registry.ModEntities;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

/**
 * Rendu 3D temps réel de la Plante Piranha en Pot Portative à sa taille réelle au sol :
 * - Utilise une instance proxy cliente de {@link PiranhaPlantEntity} rendue directement par son vrai
 *   {@link AutoGeckoRenderer} / {@link net.mario.mario_overworld.client.model.MarioGeoModel},
 *   héritant fidèlement de l'animation "idle", de l'ouverture de bouche "bite", du gonflement Big/Putrid,
 *   de la boule à piques Ptooie sur locator_power_up et du suivi de cible en temps réel.
 */
@Environment(EnvType.CLIENT)
public final class PortablePiranhaRenderer {
    private record ProxyKey(int holderId, boolean offhand) {
    }

    private static final Map<ProxyKey, PiranhaPlantEntity> PROXIES = new HashMap<>();
    private static @Nullable ClientLevel lastLevel = null;
    private static int nextProxyId = -100000;

    private PortablePiranhaRenderer() {
    }

    public static void clearProxies() {
        PROXIES.clear();
        lastLevel = null;
    }

    public static void tickProxies(Minecraft mc) {
        if (mc.level == null) {
            clearProxies();
            return;
        }
        if (mc.level != lastLevel) {
            PROXIES.clear();
            lastLevel = mc.level;
        }
        PROXIES.entrySet().removeIf(entry -> {
            ProxyKey key = entry.getKey();
            PiranhaPlantEntity proxy = entry.getValue();
            if (proxy == null || proxy.level() != mc.level) {
                return true;
            }
            if (key.holderId() != Integer.MIN_VALUE) {
                var holder = mc.level.getEntity(key.holderId());
                return holder == null || holder.isRemoved();
            }
            return false;
        });
        for (PiranhaPlantEntity proxy : PROXIES.values()) {
            proxy.tickCount++;
            proxy.yBodyRotO = proxy.yBodyRot;
            proxy.yHeadRotO = proxy.yHeadRot;
            proxy.xRotO = proxy.getXRot();
        }
    }

    public static void renderFirstPerson(
            AbstractClientPlayer player,
            float partialTicks,
            HumanoidArm arm,
            float equippedProgress,
            float swingProgress,
            ItemStack stack,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight,
            int packedOverlay
    ) {
        PiranhaPlantEntity.EvolutionType evo = PottedPiranhaItem.getEvolutionType(stack);
        boolean isBig = evo == PiranhaPlantEntity.EvolutionType.BIG;
        int armSign = arm == HumanoidArm.RIGHT ? 1 : -1;
        boolean offhand = arm != player.getMainArm();

        float swingSqrt = Mth.sqrt(swingProgress);
        float swingDrop = -0.18F * Mth.sin(swingSqrt * (float) Math.PI);
        float offsetX = armSign * 0.54F;
        float offsetY = -0.49F - equippedProgress * 0.60F + swingDrop;
        float offsetZ = -1.12F;

        poseStack.pushPose();
        try {
            poseStack.translate(offsetX, offsetY, offsetZ);

            // Bras du joueur tendu à 90° devant lui sous le pot de fleur
            EntityRenderer<? super AbstractClientPlayer> entityRenderer =
                    Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(player);
            if (!player.isInvisible() && entityRenderer instanceof PlayerRenderer playerRenderer) {
                poseStack.pushPose();
                try {
                    poseStack.translate(0.0F, -0.12F, 0.56F);
                    poseStack.mulPose(Axis.XP.rotationDegrees(-90.0F));
                    poseStack.translate(armSign * 0.3125F, -0.125F, 0.0F);
                    if (arm == HumanoidArm.RIGHT) {
                        playerRenderer.renderRightHand(poseStack, bufferSource, packedLight, player);
                    } else {
                        playerRenderer.renderLeftHand(poseStack, bufferSource, packedLight, player);
                    }
                } finally {
                    poseStack.popPose();
                }
            }

            // Garder le pot sur la paume et la tête hors du viseur, même pour Big.
            float scale = isBig ? 0.34F : 0.52F;
            poseStack.scale(scale, scale, scale);
            poseStack.translate(-0.5F, -0.02F, -0.5F);
            renderPotAndPlant(
                    player,
                    offhand,
                    stack,
                    partialTicks,
                    poseStack,
                    bufferSource,
                    packedLight,
                    packedOverlay,
                    true
            );
        } finally {
            poseStack.popPose();
        }
    }

    public static void renderThirdPerson(
            LivingEntity holder,
            boolean isOffhand,
            ItemStack stack,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight,
            int packedOverlay
    ) {
        Minecraft mc = Minecraft.getInstance();
        poseStack.pushPose();
        try {
            // L'avant-bras du joueur est déjà orienté à 90° vers l'avant par HumanoidModelMixin :
            poseStack.translate(-0.5F, -0.05F, -0.5F);
            PiranhaPlantEntity.EvolutionType heldEvo = PottedPiranhaItem.getEvolutionType(stack);
            if (heldEvo == PiranhaPlantEntity.EvolutionType.BIG) {
                poseStack.translate(0.5F, 0.0F, 0.5F);
                poseStack.scale(0.65F, 0.65F, 0.65F);
                poseStack.translate(-0.5F, 0.0F, -0.5F);
            }
            renderPotAndPlant(
                    holder,
                    isOffhand,
                    stack,
                    mc.getFrameTime(),
                    poseStack,
                    bufferSource,
                    packedLight,
                    packedOverlay,
                    true
            );
        } finally {
            poseStack.popPose();
        }
    }

    public static void renderStandalone(
            ItemStack stack,
            ItemDisplayContext displayContext,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight,
            int packedOverlay
    ) {
        Minecraft mc = Minecraft.getInstance();
        poseStack.pushPose();
        try {
            if (displayContext == ItemDisplayContext.FIXED) {
                poseStack.scale(0.45F, 0.45F, 0.45F);
            } else if (displayContext == ItemDisplayContext.GROUND) {
                poseStack.scale(0.55F, 0.55F, 0.55F);
            }
            if (PottedPiranhaItem.getEvolutionType(stack) == PiranhaPlantEntity.EvolutionType.BIG) {
                poseStack.scale(0.65F, 0.65F, 0.65F);
            }
            poseStack.translate(-0.5F, -0.5F, -0.5F);
            renderPotAndPlant(
                    null,
                    false,
                    stack,
                    mc.getFrameTime(),
                    poseStack,
                    bufferSource,
                    packedLight,
                    packedOverlay,
                    false
            );
        } finally {
            poseStack.popPose();
        }
    }

    private static void renderPotAndPlant(
            @Nullable LivingEntity holder,
            boolean offhand,
            ItemStack stack,
            float partialTicks,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight,
            int packedOverlay,
            boolean useSyncedState
    ) {
        Minecraft mc = Minecraft.getInstance();
        mc.getBlockRenderer().renderSingleBlock(
                Blocks.FLOWER_POT.defaultBlockState(),
                poseStack,
                bufferSource,
                packedLight,
                packedOverlay
        );

        ProxyKey proxyKey = new ProxyKey(holder != null ? holder.getId() : Integer.MIN_VALUE, holder != null && offhand);
        PiranhaPlantEntity proxy = getOrCreateProxy(mc, proxyKey);
        if (proxy == null) {
            return;
        }

        PiranhaPlantEntity.EvolutionType evo = PottedPiranhaItem.getEvolutionType(stack);
        if (proxy.getEvolutionType() != evo) {
            proxy.setEvolutionType(evo);
            proxy.applyEvolutionStats(false);
        }
        // setMobScale recalcule la boîte de collision et les attributs du proxy.
        float scale = evo == PiranhaPlantEntity.EvolutionType.BIG ? 2.0F : 1.0F;
        if (proxy.getMobScale() != scale) proxy.setMobScale(scale);
        proxy.setTamed(true);
        proxy.setPlantedInPot(true);
        proxy.setPiranhaState(PiranhaPlantEntity.STATE_IDLE);

        if (useSyncedState && holder != null) {
            PortablePiranhaManager.ClientHandState synced = PortablePiranhaManager.getClientState(holder.getId(), offhand);
            if (synced != null && synced.active) {
                proxy.setChewingTicks(synced.chewingTicks);
                proxy.setInhaleTicks(synced.inhaleTicks);
                proxy.setHasSpikeBall(synced.hasSpikeBall);

                float holderYaw = Mth.rotLerp(partialTicks, holder.yBodyRotO, holder.yBodyRot);
                float relYaw = synced.hasTarget ? Mth.wrapDegrees(synced.targetYaw - holderYaw) : 0.0F;
                float targetBodyYaw = 180.0F + relYaw;
                proxy.yBodyRotO = proxy.yBodyRot;
                proxy.yHeadRotO = proxy.yHeadRot;
                proxy.yBodyRot = Mth.rotLerp(0.35F, proxy.yBodyRot, targetBodyYaw);
                proxy.yHeadRot = proxy.yBodyRot;
                proxy.setYRot(proxy.yBodyRot);
                proxy.xRotO = proxy.getXRot();
                proxy.setXRot(Mth.lerp(0.35F, proxy.getXRot(), synced.hasTarget ? synced.targetPitch : 0.0F));

                if (synced.lastTriggeredBiteSeq != synced.biteSeq) {
                    synced.lastTriggeredBiteSeq = synced.biteSeq;
                    proxy.triggerAnim("piranha_action", "bite");
                }
            } else {
                resetNeutralProxyState(proxy, evo);
            }
        } else {
            resetNeutralProxyState(proxy, evo);
        }

        EntityRenderer<? super PiranhaPlantEntity> rawRenderer =
                mc.getEntityRenderDispatcher().getRenderer(proxy);
        poseStack.pushPose();
        try {
            // Exactement posée dans le pot (0.375 bloc au-dessus de la base, identique à PiranhaPlantEntity au sol)
            poseStack.translate(0.5F, 0.375F, 0.5F);
            rawRenderer.render(proxy, 0.0F, partialTicks, poseStack, bufferSource, packedLight);
        } finally {
            poseStack.popPose();
        }
    }

    private static void resetNeutralProxyState(
            PiranhaPlantEntity proxy,
            PiranhaPlantEntity.EvolutionType evo
    ) {
        proxy.setChewingTicks(0);
        proxy.setInhaleTicks(0);
        proxy.setHasSpikeBall(evo == PiranhaPlantEntity.EvolutionType.PTOOIE);
        proxy.yBodyRot = 180.0F;
        proxy.yBodyRotO = 180.0F;
        proxy.yHeadRot = 180.0F;
        proxy.yHeadRotO = 180.0F;
        proxy.setYRot(180.0F);
        proxy.setXRot(0.0F);
        proxy.xRotO = 0.0F;
    }

    @Nullable
    private static PiranhaPlantEntity getOrCreateProxy(Minecraft mc, ProxyKey key) {
        if (mc.level == null) {
            return null;
        }
        if (mc.level != lastLevel) {
            PROXIES.clear();
            lastLevel = mc.level;
        }
        PiranhaPlantEntity existing = PROXIES.get(key);
        if (existing != null && existing.level() == mc.level) {
            return existing;
        }
        var supplier = ModEntities.getDataDrivenEntities().get("piranha_plant");
        if (supplier == null) {
            return null;
        }
        EntityType<DataDrivenMarioEntity> type = supplier.get();
        DataDrivenMarioEntity created = type.create(mc.level);
        if (!(created instanceof PiranhaPlantEntity plant)) {
            if (created != null) {
                created.discard();
            }
            return null;
        }
        plant.setId(nextProxyId--);
        plant.setTamed(true);
        plant.setPlantedInPot(true);
        plant.setPiranhaState(PiranhaPlantEntity.STATE_IDLE);
        PROXIES.put(key, plant);
        return plant;
    }
}
