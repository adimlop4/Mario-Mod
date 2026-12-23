package net.mario.mario_overworld.registry;

import dev.architectury.registry.level.biome.BiomeModifications;
import dev.architectury.registry.registries.DeferredRegister;
import dev.architectury.registry.registries.RegistrySupplier;
import net.mario.mario_overworld.Mario_overworld;
import net.mario.mario_overworld.worldgen.MarioBlockFormationFeature;
import net.mario.mario_overworld.worldgen.wildwoods.WildWoodsClearingTreeFeature;
import net.mario.mario_overworld.worldgen.wildwoods.WildWoodsCottageFeature;
import net.mario.mario_overworld.worldgen.wildwoods.WildWoodsFloorPatchesFeature;
import net.mario.mario_overworld.worldgen.wildwoods.WildWoodsGiantTreeFeature;
import net.mario.mario_overworld.worldgen.wildwoods.WildWoodsHollowLogFeature;
import net.mario.mario_overworld.worldgen.wildwoods.WildWoodsPondFeature;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;

public final class ModFeatures {
    public static final DeferredRegister<Feature<?>> FEATURES =
            DeferredRegister.create(Mario_overworld.MOD_ID, Registries.FEATURE);

    public static final RegistrySupplier<Feature<NoneFeatureConfiguration>> MARIO_BLOCK_FORMATION =
            FEATURES.register("mario_block_formation", () -> new MarioBlockFormationFeature(NoneFeatureConfiguration.CODEC));

    public static final RegistrySupplier<Feature<NoneFeatureConfiguration>> WILD_WOODS_FLOOR_PATCHES =
            FEATURES.register("wild_woods_floor_patches", () -> new WildWoodsFloorPatchesFeature(NoneFeatureConfiguration.CODEC));

    public static final RegistrySupplier<Feature<NoneFeatureConfiguration>> WILD_WOODS_POND =
            FEATURES.register("wild_woods_pond", () -> new WildWoodsPondFeature(NoneFeatureConfiguration.CODEC));

    public static final RegistrySupplier<Feature<NoneFeatureConfiguration>> WILD_WOODS_HOLLOW_LOG =
            FEATURES.register("wild_woods_hollow_log", () -> new WildWoodsHollowLogFeature(NoneFeatureConfiguration.CODEC));

    public static final RegistrySupplier<Feature<NoneFeatureConfiguration>> WILD_WOODS_COTTAGE =
            FEATURES.register("wild_woods_cottage", () -> new WildWoodsCottageFeature(NoneFeatureConfiguration.CODEC));

    public static final RegistrySupplier<Feature<NoneFeatureConfiguration>> WILD_WOODS_GIANT_TREE =
            FEATURES.register("wild_woods_giant_tree", () -> new WildWoodsGiantTreeFeature(NoneFeatureConfiguration.CODEC));

    public static final RegistrySupplier<Feature<NoneFeatureConfiguration>> WILD_WOODS_CLEARING_TREE =
            FEATURES.register("wild_woods_clearing_tree", () -> new WildWoodsClearingTreeFeature(NoneFeatureConfiguration.CODEC));

    public static final ResourceKey<PlacedFeature> MARIO_BLOCK_FORMATION_KEY =
            ResourceKey.create(Registries.PLACED_FEATURE, Mario_overworld.id("mario_block_formation"));

    private ModFeatures() {
    }

    public static void register() {
        FEATURES.register();

        // Ajoute la génération des structures de blocs Mario dans tous les biomes de l'Overworld !
        BiomeModifications.addProperties(
                ctx -> ctx.hasTag(BiomeTags.IS_OVERWORLD),
                (ctx, mutable) -> mutable.getGenerationProperties().addFeature(
                        GenerationStep.Decoration.SURFACE_STRUCTURES,
                        MARIO_BLOCK_FORMATION_KEY
                )
        );
    }
}
