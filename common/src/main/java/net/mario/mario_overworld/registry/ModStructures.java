package net.mario.mario_overworld.registry;

import dev.architectury.registry.registries.DeferredRegister;
import dev.architectury.registry.registries.RegistrySupplier;
import net.mario.mario_overworld.Mario_overworld;
import net.mario.mario_overworld.worldgen.structure.ToadVillagePiece;
import net.mario.mario_overworld.worldgen.structure.ToadVillageStructure;
import net.mario.mario_overworld.worldgen.structure.WildWoodsVillagePiece;
import net.mario.mario_overworld.worldgen.structure.WildWoodsVillageStructure;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;

public final class ModStructures {
    public static final DeferredRegister<StructureType<?>> STRUCTURE_TYPES =
            DeferredRegister.create(Mario_overworld.MOD_ID, Registries.STRUCTURE_TYPE);

    public static final DeferredRegister<StructurePieceType> STRUCTURE_PIECES =
            DeferredRegister.create(Mario_overworld.MOD_ID, Registries.STRUCTURE_PIECE);

    public static final RegistrySupplier<StructureType<ToadVillageStructure>> TOAD_VILLAGE_TYPE =
            STRUCTURE_TYPES.register("toad_village", () -> () -> ToadVillageStructure.CODEC);

    public static final RegistrySupplier<StructurePieceType> TOAD_VILLAGE_PIECE =
            STRUCTURE_PIECES.register("toad_village_piece", () -> (StructurePieceType.ContextlessType) ToadVillagePiece::new);

    public static final RegistrySupplier<StructureType<WildWoodsVillageStructure>> WILD_WOODS_VILLAGE_TYPE =
            STRUCTURE_TYPES.register("wild_woods_village", () -> () -> WildWoodsVillageStructure.CODEC);

    public static final RegistrySupplier<StructurePieceType> WILD_WOODS_VILLAGE_PIECE =
            STRUCTURE_PIECES.register("wild_woods_village_piece", () -> (StructurePieceType.ContextlessType) WildWoodsVillagePiece::new);

    private ModStructures() {
    }

    public static void register() {
        STRUCTURE_TYPES.register();
        STRUCTURE_PIECES.register();
    }
}
