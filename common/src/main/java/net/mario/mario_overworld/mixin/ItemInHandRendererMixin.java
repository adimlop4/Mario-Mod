package net.mario.mario_overworld.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.mario.mario_overworld.client.render.MarioHeldPowerUpRenderer;
import net.mario.mario_overworld.client.render.PortablePiranhaRenderer;
import net.mario.mario_overworld.item.PottedPiranhaItem;
import net.mario.mario_overworld.powerup.PlayerPowerUpData;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Gère le rendu en 1ère personne :
 * - Boule de Feu / Boule de Glace 3D flottant au-dessus de la main vide
 * - Plante Piranha en Pot Portative (bras tendu à 90°, taille réelle, animations/rotation temps réel)
 * ainsi que le rendu en 3ème personne sans compression ni rotation du modèle item/generated.
 */
@Environment(EnvType.CLIENT)
// Prendre la main avant les animations génériques des autres mods pour le pot uniquement.
@Mixin(value = ItemInHandRenderer.class, priority = 1200)
public abstract class ItemInHandRendererMixin {

    @Shadow
    private ItemStack mainHandItem;

    @Shadow
    private ItemStack offHandItem;

    @Inject(method = "tick()V", at = @At("HEAD"))
    private void mario_overworld$preventPottedPiranhaReequipDip(CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return;
        }
        ItemStack currentMain = mc.player.getMainHandItem();
        if (!mainHandItem.isEmpty()
                && mainHandItem.getItem() instanceof PottedPiranhaItem
                && currentMain.getItem() instanceof PottedPiranhaItem
                && PottedPiranhaItem.getEvolutionType(mainHandItem) == PottedPiranhaItem.getEvolutionType(currentMain)) {
            mainHandItem = currentMain;
        }
        ItemStack currentOff = mc.player.getOffhandItem();
        if (!offHandItem.isEmpty()
                && offHandItem.getItem() instanceof PottedPiranhaItem
                && currentOff.getItem() instanceof PottedPiranhaItem
                && PottedPiranhaItem.getEvolutionType(offHandItem) == PottedPiranhaItem.getEvolutionType(currentOff)) {
            offHandItem = currentOff;
        }
    }

    @Shadow private float mainHandHeight;
    @Shadow private float oMainHandHeight;
    @Shadow private float offHandHeight;
    @Shadow private float oOffHandHeight;

    @Shadow
    private void renderArmWithItem(AbstractClientPlayer player, float partialTicks, float pitch,
                                   InteractionHand hand, float swing, ItemStack stack, float equip,
                                   PoseStack pose, MultiBufferSource buffer, int light) {
        throw new AssertionError();
    }

    @Unique
    private void mario_overworld$renderHand(LocalPlayer player, InteractionHand hand, float partialTicks,
                                            PoseStack poseStack, MultiBufferSource buffer, int combinedLight) {
        boolean main = hand == InteractionHand.MAIN_HAND;
        ItemStack stack = main ? mainHandItem : offHandItem;
        float equippedProgress = 1.0F - (main
                ? Mth.lerp(partialTicks, oMainHandHeight, mainHandHeight)
                : Mth.lerp(partialTicks, oOffHandHeight, offHandHeight));
        float swingProgress = main == (player.swingingArm != InteractionHand.OFF_HAND)
                ? player.getAttackAnim(partialTicks) : 0.0F;
        if (stack.getItem() instanceof PottedPiranhaItem) {
            HumanoidArm arm = main ? player.getMainArm() : player.getMainArm().getOpposite();
            PortablePiranhaRenderer.renderFirstPerson(
                    player, partialTicks, arm, equippedProgress, swingProgress, stack,
                    poseStack, buffer, combinedLight,
                    OverlayTexture.NO_OVERLAY
            );
        } else {
            // L'autre main garde son rendu normal et ses éventuelles animations personnalisées.
            renderArmWithItem(player, partialTicks, player.getViewXRot(partialTicks), hand,
                    swingProgress, stack, equippedProgress, poseStack, buffer, combinedLight);
        }
    }

    @Inject(
            method = "renderItem(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;ZLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void mario_overworld$renderPortablePiranhaThirdPerson(
            LivingEntity entity,
            ItemStack stack,
            ItemDisplayContext displayContext,
            boolean leftHand,
            PoseStack poseStack,
            MultiBufferSource buffer,
            int combinedLight,
            CallbackInfo ci
    ) {
        if (stack.getItem() instanceof PottedPiranhaItem
                && (displayContext == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND
                || displayContext == ItemDisplayContext.THIRD_PERSON_LEFT_HAND)) {
            boolean isOffhand = (entity.getMainArm() == HumanoidArm.RIGHT) ? leftHand : !leftHand;
            PortablePiranhaRenderer.renderThirdPerson(
                    entity,
                    isOffhand,
                    stack,
                    poseStack,
                    buffer,
                    combinedLight,
                    OverlayTexture.NO_OVERLAY
            );
            ci.cancel();
        }
    }

    // Le rendu par bras peut être annulé par un mod de première personne.
    // La boule dépend du joueur, pas de la pile mise en cache par le moteur.
    @Inject(method = "renderHandsWithItems", at = @At("HEAD"), cancellable = true)
    private void mario_overworld$renderHeldItems(
            float partialTicks, PoseStack poseStack, MultiBufferSource.BufferSource buffer,
            LocalPlayer player, int combinedLight, CallbackInfo ci
    ) {
        if (player.isScoping()) return;
        if (!player.isInvisible() && PlayerPowerUpData.isHoldingBallInHand(player)) {
            float swing = player.swingingArm == InteractionHand.OFF_HAND ? 0.0F : player.getAttackAnim(partialTicks);
            MarioHeldPowerUpRenderer.renderFirstPersonHeldBall(
                    player, partialTicks, 0.0F, swing, player.getMainArm(), poseStack, buffer);
        }

        // Certains moteurs remplacent toute la passe, d'autres seulement le rendu par bras.
        // Intercepter le pot une seule fois, avant les transformations génériques des objets.
        if (mainHandItem.getItem() instanceof PottedPiranhaItem || offHandItem.getItem() instanceof PottedPiranhaItem) {
            mario_overworld$renderHand(player, InteractionHand.MAIN_HAND, partialTicks, poseStack, buffer, combinedLight);
            mario_overworld$renderHand(player, InteractionHand.OFF_HAND, partialTicks, poseStack, buffer, combinedLight);
            buffer.endBatch();
            ci.cancel();
        }
    }
}
