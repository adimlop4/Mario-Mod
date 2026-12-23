package net.mario.mario_overworld.registry;

import net.mario.mario_overworld.Mario_overworld;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;

/**
 * Clés de biomes personnalisés ajoutés par Super Mario: Overworld.
 */
public final class ModBiomes {
    public static final ResourceKey<Biome> WILD_WOODS = ResourceKey.create(
            Registries.BIOME,
            Mario_overworld.id("wild_woods")
    );

    private ModBiomes() {
    }
}
