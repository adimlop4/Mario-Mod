package net.mario.mario_overworld.registry;

import dev.architectury.registry.registries.DeferredRegister;
import dev.architectury.registry.registries.RegistrySupplier;
import net.mario.mario_overworld.Mario_overworld;
import net.mario.mario_overworld.block.EmptyBlock;
import net.mario.mario_overworld.block.MarioBrickBlock;
import net.mario.mario_overworld.block.MarioKartItemBoxBlock;
import net.mario.mario_overworld.block.PowBlock;
import net.mario.mario_overworld.block.QuestionBlock;
import net.mario.mario_overworld.block.WarpPipeBlock;
import net.mario.mario_overworld.item.PowBlockItem;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;

import java.util.function.Function;
import java.util.function.Supplier;

public final class ModBlocks {
    public static final DeferredRegister<Block> BLOCKS =
            DeferredRegister.create(Mario_overworld.MOD_ID, Registries.BLOCK);

    // =========================================================================
    // BLOCS MARIO INTERACTIFS
    // =========================================================================
    public static final RegistrySupplier<QuestionBlock> QUESTION_BLOCK = registerBlock(
            "question_block",
            QuestionBlock::new
    );

    public static final RegistrySupplier<MarioBrickBlock> BRICK_BLOCK = registerBlock(
            "brick_block",
            MarioBrickBlock::new
    );

    public static final RegistrySupplier<EmptyBlock> EMPTY_BLOCK = registerBlock(
            "empty_block",
            EmptyBlock::new
    );

    public static final RegistrySupplier<PowBlock> POW_BLOCK = registerBlockWithItem(
            "pow_block",
            PowBlock::new,
            block -> new PowBlockItem(block, ModItems.defaultProperties())
    );

    public static final RegistrySupplier<net.mario.mario_overworld.block.BoomboxBlock> BOOMBOX = registerBlockWithItem(
            "boombox",
            net.mario.mario_overworld.block.BoomboxBlock::new,
            block -> new net.mario.mario_overworld.item.BoomboxBlockItem(block, ModItems.defaultProperties())
    );

    public static final RegistrySupplier<WarpPipeBlock> WARP_PIPE = registerBlock(
            "warp_pipe",
            WarpPipeBlock::new
    );

    public static final RegistrySupplier<MarioKartItemBoxBlock> MARIO_KART_ITEM_BOX = registerBlock(
            "mario_kart_item_box",
            MarioKartItemBoxBlock::new
    );

    private ModBlocks() {
    }

    /**
     * Enregistre un bloc ainsi que son BlockItem associé dans l'onglet créatif du mod.
     */
    public static <T extends Block> RegistrySupplier<T> registerBlock(String name, Supplier<T> blockSupplier) {
        RegistrySupplier<T> registeredBlock = BLOCKS.register(name, blockSupplier);
        ModItems.registerItem(name, () -> new BlockItem(registeredBlock.get(), ModItems.defaultProperties()));
        return registeredBlock;
    }

    public static <T extends Block, I extends Item> RegistrySupplier<T> registerBlockWithItem(
            String name,
            Supplier<T> blockSupplier,
            Function<T, I> itemFactory
    ) {
        RegistrySupplier<T> registeredBlock = BLOCKS.register(name, blockSupplier);
        ModItems.registerItem(name, () -> itemFactory.apply(registeredBlock.get()));
        return registeredBlock;
    }

    /**
     * Enregistre un bloc sans BlockItem (ex: blocs techniques ou fluides).
     */
    public static <T extends Block> RegistrySupplier<T> registerBlockOnly(String name, Supplier<T> blockSupplier) {
        return BLOCKS.register(name, blockSupplier);
    }

    public static void register() {
        BLOCKS.register();
    }
}
