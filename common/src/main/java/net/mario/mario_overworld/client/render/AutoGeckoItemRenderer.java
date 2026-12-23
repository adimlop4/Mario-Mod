package net.mario.mario_overworld.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.mario.mario_overworld.Mario_overworld;
import net.mario.mario_overworld.client.render.layer.MarioEmissiveGeoLayer;
import net.mario.mario_overworld.item.MarioCoinItem;
import net.mario.mario_overworld.item.MarioFlowerItem;
import net.mario.mario_overworld.item.MarioMushroomItem;
import net.mario.mario_overworld.item.MarioSpawnEggItem;
import net.mario.mario_overworld.item.MarioStarItem;
import net.mario.mario_overworld.item.PowBlockItem;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import software.bernie.geckolib.core.animatable.GeoAnimatable;
import software.bernie.geckolib.model.DefaultedItemGeoModel;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoItemRenderer;

import java.util.HashMap;
import java.util.Map;

/**
 * Renderer automatisé "Plug & Play" pour les Items 3D animés (Œufs 3D en main et Pièces 3D au sol/dans les airs).
 */
@Environment(EnvType.CLIENT)
public class AutoGeckoItemRenderer<T extends Item & GeoAnimatable> extends GeoItemRenderer<T> {
    private static final Map<String, AutoGeckoItemRenderer<MarioSpawnEggItem>> HAND_EGG_RENDERERS = new HashMap<>();
    private static final Map<String, AutoGeckoItemRenderer<MarioCoinItem>> COIN_RENDERERS = new HashMap<>();
    private static final Map<String, AutoGeckoItemRenderer<MarioMushroomItem>> MUSHROOM_RENDERERS = new HashMap<>();
    private static final Map<String, AutoGeckoItemRenderer<MarioFlowerItem>> FLOWER_RENDERERS = new HashMap<>();
    private static AutoGeckoItemRenderer<MarioStarItem> starRenderer;
    private static AutoGeckoItemRenderer<PowBlockItem> powRenderer;

    public AutoGeckoItemRenderer(GeoModel<T> model, boolean emissiveLayer) {
        super(model);
        if (emissiveLayer) {
            this.addRenderLayer(new MarioEmissiveGeoLayer<>(this));
        }
    }

    @Override
    public long getInstanceId(T animatable) {
        long contextId = CoinRenderContext.getCurrentInstanceId();
        if (contextId != -1L) {
            return contextId & 31L;
        }
        return (long) System.identityHashCode(animatable);
    }

    private static <T extends Item & GeoAnimatable> DefaultedItemGeoModel<T> createEggModel(
            String itemName,
            boolean use3dTextureSuffix
    ) {
        DefaultedItemGeoModel<T> model = new DefaultedItemGeoModel<>(Mario_overworld.id(itemName));
        if (use3dTextureSuffix) {
            model = model.withAltTexture(Mario_overworld.id(itemName + "_3d"));
        }
        return model;
    }

    /**
     * Crée le modèle 3D pour les pièces ("coin", "red_coin", "blue_coin") qui partagent toutes
     * geo/item/coin.geo.json et animations/item/coin.animation.json, et utilisent leur texture 3D
     * dédiée (textures/item/<coinId>_3d.png) tandis que textures/item/<coinId>.png sert au sprite 2D d'inventaire !
     */
    private static DefaultedItemGeoModel<MarioCoinItem> createCoinModel(String coinId) {
        DefaultedItemGeoModel<MarioCoinItem> model = new DefaultedItemGeoModel<>(Mario_overworld.id("coin"));
        return model.withAltTexture(Mario_overworld.id(coinId + "_3d"));
    }

    public static void renderEggInHand(
            MarioSpawnEggItem eggItem,
            ItemStack stack,
            ItemDisplayContext displayContext,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight,
            int packedOverlay
    ) {
        AutoGeckoItemRenderer<MarioSpawnEggItem> renderer = HAND_EGG_RENDERERS.computeIfAbsent(
                eggItem.getEggId(),
                id -> new AutoGeckoItemRenderer<>(createEggModel(id, true), eggItem.hasGlowLayer())
        );
        renderer.renderByItem(stack, displayContext, poseStack, bufferSource, packedLight, packedOverlay);
    }

    public static void renderCoin3D(
            MarioCoinItem coinItem,
            ItemStack stack,
            ItemDisplayContext displayContext,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight,
            int packedOverlay
    ) {
        AutoGeckoItemRenderer<MarioCoinItem> renderer = COIN_RENDERERS.computeIfAbsent(
                coinItem.getCoinId(),
                id -> new AutoGeckoItemRenderer<>(createCoinModel(id), true)
        );
        renderer.renderByItem(stack, displayContext, poseStack, bufferSource, packedLight, packedOverlay);
    }

    public static void renderStar3D(
            ItemStack stack,
            ItemDisplayContext displayContext,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight,
            int packedOverlay
    ) {
        if (starRenderer == null) {
            DefaultedItemGeoModel<MarioStarItem> model = new DefaultedItemGeoModel<>(Mario_overworld.id("super_star"));
            model = model.withAltTexture(Mario_overworld.id("super_star_3d"));
            starRenderer = new AutoGeckoItemRenderer<>(model, true);
        }
        starRenderer.renderByItem(stack, displayContext, poseStack, bufferSource, packedLight, packedOverlay);
    }

    private static DefaultedItemGeoModel<MarioMushroomItem> createMushroomModel(String mushroomId) {
        DefaultedItemGeoModel<MarioMushroomItem> model = new DefaultedItemGeoModel<>(Mario_overworld.id("mushroom"));
        return model.withAltTexture(Mario_overworld.id(mushroomId + "_3d"));
    }

    public static void renderMushroom3D(
            MarioMushroomItem mushroomItem,
            ItemStack stack,
            ItemDisplayContext displayContext,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight,
            int packedOverlay
    ) {
        AutoGeckoItemRenderer<MarioMushroomItem> renderer = MUSHROOM_RENDERERS.computeIfAbsent(
                mushroomItem.getMushroomType().getId(),
                id -> new AutoGeckoItemRenderer<>(createMushroomModel(id), false)
        );
        renderer.renderByItem(stack, displayContext, poseStack, bufferSource, packedLight, packedOverlay);
    }

    private static DefaultedItemGeoModel<MarioFlowerItem> createFlowerModel(String flowerId) {
        DefaultedItemGeoModel<MarioFlowerItem> model = new DefaultedItemGeoModel<>(Mario_overworld.id("flower"));
        return model.withAltTexture(Mario_overworld.id(flowerId + "_3d"));
    }

    public static void renderFlower3D(
            MarioFlowerItem flowerItem,
            ItemStack stack,
            ItemDisplayContext displayContext,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight,
            int packedOverlay
    ) {
        AutoGeckoItemRenderer<MarioFlowerItem> renderer = FLOWER_RENDERERS.computeIfAbsent(
                flowerItem.getFlowerId(),
                id -> new AutoGeckoItemRenderer<>(createFlowerModel(id), false)
        );
        renderer.renderByItem(stack, displayContext, poseStack, bufferSource, packedLight, packedOverlay);
    }

    public static void renderOneUp3D(
            ItemStack stack,
            ItemDisplayContext displayContext,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight,
            int packedOverlay
    ) {
        if (stack.getItem() instanceof MarioMushroomItem mushroomItem) {
            renderMushroom3D(mushroomItem, stack, displayContext, poseStack, bufferSource, packedLight, packedOverlay);
        }
    }

    private static AutoGeckoItemRenderer<net.mario.mario_overworld.item.BoomboxBlockItem> boomboxRenderer;

    public static void renderPowOrBoombox3D(
            ItemStack stack,
            ItemDisplayContext displayContext,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight,
            int packedOverlay
    ) {
        if (stack.getItem() instanceof net.mario.mario_overworld.item.BoomboxBlockItem) {
            if (boomboxRenderer == null) {
                DefaultedItemGeoModel<net.mario.mario_overworld.item.BoomboxBlockItem> model =
                        new DefaultedItemGeoModel<>(Mario_overworld.id("boombox"));
                boomboxRenderer = new AutoGeckoItemRenderer<>(model, false);
            }
            boomboxRenderer.renderByItem(stack, displayContext, poseStack, bufferSource, packedLight, packedOverlay);
            return;
        }
        renderPowBlock3D(stack, displayContext, poseStack, bufferSource, packedLight, packedOverlay);
    }

    public static void renderPowBlock3D(
            ItemStack stack,
            ItemDisplayContext displayContext,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight,
            int packedOverlay
    ) {
        if (powRenderer == null) {
            DefaultedItemGeoModel<PowBlockItem> model = new DefaultedItemGeoModel<>(Mario_overworld.id("pow_block"));
            powRenderer = new AutoGeckoItemRenderer<>(model, false);
        }
        powRenderer.renderByItem(stack, displayContext, poseStack, bufferSource, packedLight, packedOverlay);
    }
}
