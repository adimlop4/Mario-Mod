package net.mario.mario_overworld.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Bloc de tuyau Mario classique pouvant accueillir une Plante Piranha
 * et transmettre l'alimentation Redstone à la plante ancrée dessus.
 */
public class WarpPipeBlock extends Block {
    private static final VoxelShape PIPE_STEM = Block.box(1.0D, 0.0D, 1.0D, 15.0D, 11.0D, 15.0D);
    private static final VoxelShape PIPE_RIM = Block.box(0.0D, 11.0D, 0.0D, 16.0D, 16.0D, 16.0D);
    private static final VoxelShape SHAPE = Shapes.or(PIPE_STEM, PIPE_RIM);

    public WarpPipeBlock() {
        this(BlockBehaviour.Properties.of()
                .mapColor(MapColor.EMERALD)
                .strength(2.0F, 6.0F)
                .sound(SoundType.METAL)
                .noOcclusion());
    }

    public WarpPipeBlock(Properties properties) {
        super(properties);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    /**
     * Vérifie si ce tuyau (ou le bloc immédiatement en dessous) est alimenté en Redstone.
     */
    public static boolean isPipeRedstonePowered(Level level, BlockPos pipePos) {
        return level.hasNeighborSignal(pipePos) || level.hasNeighborSignal(pipePos.below());
    }
}
