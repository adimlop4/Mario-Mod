package net.mario.mario_overworld.registry;

import dev.architectury.registry.registries.DeferredRegister;
import dev.architectury.registry.registries.RegistrySupplier;
import net.mario.mario_overworld.Mario_overworld;
import net.mario.mario_overworld.block.entity.MarioKartItemBoxBlockEntity;
import net.mario.mario_overworld.block.entity.PowBlockEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.entity.BlockEntityType;

public final class ModBlockEntities {
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Mario_overworld.MOD_ID, Registries.BLOCK_ENTITY_TYPE);

    public static final RegistrySupplier<BlockEntityType<PowBlockEntity>> POW_BLOCK =
            BLOCK_ENTITIES.register("pow_block", () ->
                    BlockEntityType.Builder.of(PowBlockEntity::new, ModBlocks.POW_BLOCK.get()).build(null)
            );

    public static final RegistrySupplier<BlockEntityType<MarioKartItemBoxBlockEntity>> MARIO_KART_ITEM_BOX =
            BLOCK_ENTITIES.register("mario_kart_item_box", () ->
                    BlockEntityType.Builder.of(MarioKartItemBoxBlockEntity::new, ModBlocks.MARIO_KART_ITEM_BOX.get()).build(null)
            );

    public static final RegistrySupplier<BlockEntityType<net.mario.mario_overworld.block.entity.BoomboxBlockEntity>> BOOMBOX =
            BLOCK_ENTITIES.register("boombox", () ->
                    BlockEntityType.Builder.of(net.mario.mario_overworld.block.entity.BoomboxBlockEntity::new, ModBlocks.BOOMBOX.get()).build(null)
            );

    private ModBlockEntities() {
    }

    public static void register() {
        BLOCK_ENTITIES.register();
    }
}
