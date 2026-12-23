package net.mario.mario_overworld.client.render;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.mario.mario_overworld.Mario_overworld;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.level.block.entity.BlockEntity;
import software.bernie.geckolib.animatable.GeoBlockEntity;
import software.bernie.geckolib.model.DefaultedBlockGeoModel;
import software.bernie.geckolib.renderer.GeoBlockRenderer;

/**
 * Renderer automatisé "Plug & Play" pour les Blocs 3D animés (GeckoLib 4).
 * Charge automatiquement :
 * - Modèle 3D  : assets/mario_overworld/geo/block/<blockName>.geo.json
 * - Animations : assets/mario_overworld/animations/block/<blockName>.animation.json
 * - Texture    : assets/mario_overworld/textures/block/<blockName>.png
 */
@Environment(EnvType.CLIENT)
public class AutoGeckoBlockRenderer<T extends BlockEntity & GeoBlockEntity> extends GeoBlockRenderer<T> {

    public AutoGeckoBlockRenderer(String blockName) {
        super(new DefaultedBlockGeoModel<>(Mario_overworld.id(blockName)));
    }

    public static <T extends BlockEntity & GeoBlockEntity> BlockEntityRendererProvider<T> of(String blockName) {
        return context -> new AutoGeckoBlockRenderer<>(blockName);
    }
}
