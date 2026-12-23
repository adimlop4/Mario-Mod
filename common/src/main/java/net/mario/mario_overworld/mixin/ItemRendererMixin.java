package net.mario.mario_overworld.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.mario.mario_overworld.client.render.AutoGeckoItemRenderer;
import net.mario.mario_overworld.item.MarioCoinItem;
import net.mario.mario_overworld.item.MarioFlowerItem;
import net.mario.mario_overworld.item.MarioMushroomItem;
import net.mario.mario_overworld.item.MarioSpawnEggItem;
import net.mario.mario_overworld.item.MarioStarItem;
import net.mario.mario_overworld.item.PottedPiranhaItem;
import net.mario.mario_overworld.item.PowBlockItem;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Mixin Client gérant :
 * 1. Le rendu 3D intégral des Pièces Mario (coin, red_coin, blue_coin) en main, inventaire et au sol.
 * 2. Le double rendu (2D inventaire / 3D en main) pour les Spawn Eggs avec "hand_3d": true.
 */
@Mixin(ItemRenderer.class)
public abstract class ItemRendererMixin {

    @Inject(
            method = "render(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;ZLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;IILnet/minecraft/client/resources/model/BakedModel;)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void mario_overworld$renderCustom3dItems(
            ItemStack itemStack,
            ItemDisplayContext displayContext,
            boolean leftHand,
            PoseStack poseStack,
            MultiBufferSource buffer,
            int combinedLight,
            int combinedOverlay,
            BakedModel model,
            CallbackInfo ci
    ) {
        if (itemStack.isEmpty()) {
            return;
        }

        // 1. Rendu 3D des Pièces Mario et de la Super Étoile uniquement lorsqu'elles sont au sol (GROUND),
        // laissant le sprite 2D s'afficher dans l'inventaire (GUI) et en main.
        if (itemStack.getItem() instanceof MarioCoinItem coinItem) {
            if (displayContext != ItemDisplayContext.GROUND) {
                return;
            }
            poseStack.pushPose();
            model.getTransforms().getTransform(displayContext).apply(leftHand, poseStack);
            poseStack.translate(-0.5F, -0.5F, -0.5F);
            AutoGeckoItemRenderer.renderCoin3D(
                    coinItem,
                    itemStack,
                    displayContext,
                    poseStack,
                    buffer,
                    combinedLight,
                    combinedOverlay
            );
            poseStack.popPose();
            ci.cancel();
            return;
        }

        if (itemStack.getItem() instanceof MarioStarItem) {
            if (displayContext != ItemDisplayContext.GROUND) {
                return;
            }
            poseStack.pushPose();
            model.getTransforms().getTransform(displayContext).apply(leftHand, poseStack);
            poseStack.translate(-0.5F, -0.5F, -0.5F);
            AutoGeckoItemRenderer.renderStar3D(
                    itemStack,
                    displayContext,
                    poseStack,
                    buffer,
                    combinedLight,
                    combinedOverlay
            );
            poseStack.popPose();
            ci.cancel();
            return;
        }

        if (itemStack.getItem() instanceof MarioMushroomItem) {
            // Le sprite 2D s'affiche UNIQUEMENT dans l'inventaire (GUI).
            // En main (1ère/3ème personne) ou au sol : affiche le modèle 3D GeckoLib avec l'animation Idle !
            if (displayContext == ItemDisplayContext.GUI) {
                return;
            }
            MarioMushroomItem mushroomItem = (MarioMushroomItem) itemStack.getItem();
            poseStack.pushPose();
            model.getTransforms().getTransform(displayContext).apply(leftHand, poseStack);
            boolean isFirstPerson = displayContext == ItemDisplayContext.FIRST_PERSON_RIGHT_HAND
                    || displayContext == ItemDisplayContext.FIRST_PERSON_LEFT_HAND;
            if (isFirstPerson) {
                poseStack.mulPose(Axis.YP.rotationDegrees(180.0F));
            }
            // Le champignon bleu a 30/100 la taille d'un champignon normal (0.15F vs 0.50F)
            float scale = MarioMushroomItem.getMushroomScale(mushroomItem);
            poseStack.scale(scale, scale, scale);
            poseStack.translate(-0.5F, -0.5F, -0.5F);
            AutoGeckoItemRenderer.renderMushroom3D(
                    mushroomItem,
                    itemStack,
                    displayContext,
                    poseStack,
                    buffer,
                    combinedLight,
                    combinedOverlay
            );
            poseStack.popPose();
            ci.cancel();
            return;
        }

        if (itemStack.getItem() instanceof MarioFlowerItem flowerItem) {
            // Le sprite 2D s'affiche UNIQUEMENT dans l'inventaire (GUI).
            // En main (1ère/3ème personne) ou au sol : affiche le modèle 3D GeckoLib avec l'animation Idle !
            if (displayContext == ItemDisplayContext.GUI) {
                return;
            }
            poseStack.pushPose();
            model.getTransforms().getTransform(displayContext).apply(leftHand, poseStack);
            boolean isFirstPerson = displayContext == ItemDisplayContext.FIRST_PERSON_RIGHT_HAND
                    || displayContext == ItemDisplayContext.FIRST_PERSON_LEFT_HAND;
            if (isFirstPerson) {
                poseStack.mulPose(Axis.YP.rotationDegrees(180.0F));
            }
            float scale = MarioFlowerItem.getFlowerScale();
            poseStack.scale(scale, scale, scale);
            poseStack.translate(-0.5F, -0.5F, -0.5F);
            AutoGeckoItemRenderer.renderFlower3D(
                    flowerItem,
                    itemStack,
                    displayContext,
                    poseStack,
                    buffer,
                    combinedLight,
                    combinedOverlay
            );
            poseStack.popPose();
            ci.cancel();
            return;
        }

        // Le Bloc POW est un bloc 3D intégral (pas de sprite 2D séparé) : rendu 3D dans l'inventaire (GUI), en main et au sol !
        if (itemStack.getItem() instanceof PowBlockItem || itemStack.getItem() instanceof net.mario.mario_overworld.item.BoomboxBlockItem) {
            poseStack.pushPose();
            model.getTransforms().getTransform(displayContext).apply(leftHand, poseStack);
            if (displayContext == ItemDisplayContext.GUI) {
                // Centre le modèle 3D dans le cadre d'inventaire 16x16 (Boombox = 12px de haut, POW = 16px)
                float guiOffsetY = itemStack.getItem() instanceof net.mario.mario_overworld.item.BoomboxBlockItem ? -0.82F : -1.01F;
                poseStack.translate(-0.5F, guiOffsetY, -0.5F);
            } else {
                boolean isFirstPerson = displayContext == ItemDisplayContext.FIRST_PERSON_RIGHT_HAND
                        || displayContext == ItemDisplayContext.FIRST_PERSON_LEFT_HAND;
                if (isFirstPerson) {
                    poseStack.mulPose(Axis.YP.rotationDegrees(180.0F));
                }
                poseStack.translate(-0.5F, -0.5F, -0.5F);
            }
            AutoGeckoItemRenderer.renderPowOrBoombox3D(
                    itemStack,
                    displayContext,
                    poseStack,
                    buffer,
                    combinedLight,
                    combinedOverlay
            );
            poseStack.popPose();
            ci.cancel();
            return;
        }

        if (itemStack.getItem() instanceof PottedPiranhaItem) {
            if (displayContext == ItemDisplayContext.GUI) {
                return;
            }
            net.mario.mario_overworld.client.render.PortablePiranhaRenderer.renderStandalone(
                    itemStack,
                    displayContext,
                    poseStack,
                    buffer,
                    combinedLight,
                    combinedOverlay
            );
            ci.cancel();
            return;
        }

        // 2. Rendu 3D en main pour les Œufs d'apparition avec "hand_3d": true
        if (itemStack.getItem() instanceof MarioSpawnEggItem eggItem && eggItem.hasHand3dModel()) {
            boolean isInHandOrHead = displayContext == ItemDisplayContext.FIRST_PERSON_RIGHT_HAND
                    || displayContext == ItemDisplayContext.FIRST_PERSON_LEFT_HAND
                    || displayContext == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND
                    || displayContext == ItemDisplayContext.THIRD_PERSON_LEFT_HAND
                    || displayContext == ItemDisplayContext.HEAD;

            if (!isInHandOrHead) {
                return;
            }

            poseStack.pushPose();
            model.getTransforms().getTransform(displayContext).apply(leftHand, poseStack);
            boolean isFirstPerson = displayContext == ItemDisplayContext.FIRST_PERSON_RIGHT_HAND
                    || displayContext == ItemDisplayContext.FIRST_PERSON_LEFT_HAND;
            if (isFirstPerson) {
                poseStack.mulPose(Axis.YP.rotationDegrees(180.0F));
            }
            poseStack.translate(-0.5F, -0.5F, -0.5F);
            AutoGeckoItemRenderer.renderEggInHand(
                    eggItem,
                    itemStack,
                    displayContext,
                    poseStack,
                    buffer,
                    combinedLight,
                    combinedOverlay
            );
            poseStack.popPose();
            ci.cancel();
        }
    }
}
