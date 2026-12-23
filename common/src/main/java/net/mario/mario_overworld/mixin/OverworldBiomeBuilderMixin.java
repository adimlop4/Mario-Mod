package net.mario.mario_overworld.mixin;

import net.mario.mario_overworld.registry.ModBiomes;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.OverworldBiomeBuilder;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Injecte naturellement le biome Wild Woods dans la génération Overworld vanilla
 * en occupant les emplacements de variante inutilisés [2][4] (climat tempéré-humide).
 */
@Mixin(OverworldBiomeBuilder.class)
public abstract class OverworldBiomeBuilderMixin {

    @Shadow
    @Final
    private ResourceKey<Biome>[][] MIDDLE_BIOMES_VARIANT;

    @Shadow
    @Final
    private ResourceKey<Biome>[][] PLATEAU_BIOMES_VARIANT;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void mario_overworld$injectWildWoodsBiome(CallbackInfo ci) {
        this.MIDDLE_BIOMES_VARIANT[2][4] = ModBiomes.WILD_WOODS;
        this.PLATEAU_BIOMES_VARIANT[2][4] = ModBiomes.WILD_WOODS;
    }
}
