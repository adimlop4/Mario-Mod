package net.mario.mario_overworld.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.mario.mario_overworld.client.compat.DynamicLightTracker;
import net.mario.mario_overworld.client.render.AutoGeckoItemRenderer;
import net.mario.mario_overworld.client.render.CoinRenderContext;
import net.mario.mario_overworld.item.MarioCoinItem;
import net.mario.mario_overworld.item.MarioFlowerItem;
import net.mario.mario_overworld.item.MarioMushroomItem;
import net.mario.mario_overworld.item.MarioStarItem;
import net.mario.mario_overworld.item.PowBlockItem;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.ItemEntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Mixin sur ItemEntityRenderer pour les Pièces Mario (coin, red_coin, blue_coin) jetées dans le monde :
 * - Supprime la rotation/flottement Vanilla des items au sol pour laisser 100 % du contrôle
 *   aux animations MoLang Blockbench ("spawn" quand la pièce est dans les airs, "idle" quand elle est au sol) !
 */
@Mixin(ItemEntityRenderer.class)
public abstract class ItemEntityRendererMixin {

    @Inject(
            method = "render(Lnet/minecraft/world/entity/item/ItemEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void mario_overworld$renderDropped3dCoin(
            ItemEntity itemEntity,
            float entityYaw,
            float partialTicks,
            PoseStack poseStack,
            MultiBufferSource buffer,
            int packedLight,
            CallbackInfo ci
    ) {
        ItemStack stack = itemEntity.getItem();
        if (stack.isEmpty()) {
            return;
        }

        boolean isCoin = stack.getItem() instanceof MarioCoinItem;
        boolean isStar = stack.getItem() instanceof MarioStarItem;
        boolean isMushroom = stack.getItem() instanceof MarioMushroomItem;
        boolean isFlower = stack.getItem() instanceof MarioFlowerItem;
        boolean isPow = stack.getItem() instanceof PowBlockItem || stack.getItem() instanceof net.mario.mario_overworld.item.BoomboxBlockItem;
        if (!isCoin && !isStar && !isMushroom && !isFlower && !isPow) {
            return;
        }

        if (isStar && itemEntity.level().isClientSide()) {
            DynamicLightTracker.updateEntityLight(
                    itemEntity.getId(),
                    itemEntity.getX(),
                    itemEntity.getY() + 0.4D,
                    itemEntity.getZ(),
                    14,
                    itemEntity.level().getGameTime()
            );
        }

        // Détermine si la pièce / l'étoile / le champignon est actuellement dans les airs ou posé au sol
        boolean inAir = !itemEntity.onGround();
        // Chaque ItemEntity utilise son propre âge + son décalage unique (bobOffs) pour que deux pièces
        // posées à des moments différents aient chacune leur propre cycle d'animation indépendant !
        double independentTick = (double) itemEntity.getAge() + partialTicks + (itemEntity.bobOffs * 12.0F);

        CoinRenderContext.beginEntityRender(itemEntity.getId(), inAir, independentTick);
        poseStack.pushPose();
        try {
            if (isMushroom) {
                MarioMushroomItem mushroomItem = (MarioMushroomItem) stack.getItem();
                // Le champignon bleu a 30/100 la taille d'un champignon normal (0.15F vs 0.50F)
                float scale = MarioMushroomItem.getMushroomScale(mushroomItem);
                poseStack.scale(scale, scale, scale);
                // Annule la translation par défaut de GeckoLib (+0.51F sur Y) pour que la base du champignon
                // touche directement et parfaitement le sol sans flotter au-dessus !
                poseStack.translate(-0.5F, -0.51F, -0.5F);
                AutoGeckoItemRenderer.renderMushroom3D(
                        mushroomItem,
                        stack,
                        ItemDisplayContext.GROUND,
                        poseStack,
                        buffer,
                        packedLight,
                        OverlayTexture.NO_OVERLAY
                );
            } else if (isFlower) {
                MarioFlowerItem flowerItem = (MarioFlowerItem) stack.getItem();
                float scale = MarioFlowerItem.getFlowerScale();
                poseStack.scale(scale, scale, scale);
                poseStack.translate(-0.5F, -0.51F, -0.5F);
                AutoGeckoItemRenderer.renderFlower3D(
                        flowerItem,
                        stack,
                        ItemDisplayContext.GROUND,
                        poseStack,
                        buffer,
                        packedLight,
                        OverlayTexture.NO_OVERLAY
                );
            } else {
                // Centre le modèle 3D GeckoLib sur la position exacte de l'entité au sol/dans les airs
                poseStack.scale(0.85F, 0.85F, 0.85F);
                poseStack.translate(-0.5F, 0.0F, -0.5F);
                if (isCoin) {
                    AutoGeckoItemRenderer.renderCoin3D(
                            (MarioCoinItem) stack.getItem(),
                            stack,
                            ItemDisplayContext.GROUND,
                            poseStack,
                            buffer,
                            packedLight,
                            OverlayTexture.NO_OVERLAY
                    );
                } else if (isStar) {
                    AutoGeckoItemRenderer.renderStar3D(
                            stack,
                            ItemDisplayContext.GROUND,
                            poseStack,
                            buffer,
                            packedLight,
                            OverlayTexture.NO_OVERLAY
                    );
                } else {
                    AutoGeckoItemRenderer.renderPowOrBoombox3D(
                            stack,
                            ItemDisplayContext.GROUND,
                            poseStack,
                            buffer,
                            packedLight,
                            OverlayTexture.NO_OVERLAY
                    );
                }
            }
        } finally {
            poseStack.popPose();
            CoinRenderContext.endEntityRender();
        }

        ci.cancel();
    }
}
