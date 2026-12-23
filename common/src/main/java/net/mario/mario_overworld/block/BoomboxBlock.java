package net.mario.mario_overworld.block;

import net.mario.mario_overworld.block.entity.BoomboxBlockEntity;
import net.mario.mario_overworld.item.CassetteItem;
import net.mario.mario_overworld.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * Boombox (radio-cassette de Mario Odyssey) :
 * - Clic droit avec une Cassette : l'insère et lance la musique (ré-éjecte l'éventuelle ancienne cassette).
 * - Clic droit à vide : éjecte la cassette et coupe la musique.
 */
public class BoomboxBlock extends BaseEntityBlock {
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;

    private static final VoxelShape SHAPE_NS = Block.box(0.0D, 0.0D, 5.5D, 16.0D, 12.0D, 10.5D);
    private static final VoxelShape SHAPE_EW = Block.box(5.5D, 0.0D, 0.0D, 10.5D, 12.0D, 16.0D);

    public BoomboxBlock() {
        super(BlockBehaviour.Properties.of()
                .strength(1.0F, 3.0F)
                .sound(SoundType.METAL)
                .noOcclusion());
        this.registerDefaultState(this.stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return this.defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        Direction facing = state.getValue(FACING);
        return facing.getAxis() == Direction.Axis.Z ? SHAPE_NS : SHAPE_EW;
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.ENTITYBLOCK_ANIMATED;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new BoomboxBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (!level.isClientSide()) {
            return null;
        }
        return createTickerHelper(type, ModBlockEntities.BOOMBOX.get(), BoomboxBlockEntity::clientTick);
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        BlockEntity be = level.getBlockEntity(pos);
        if (!(be instanceof BoomboxBlockEntity boombox)) {
            return InteractionResult.PASS;
        }

        ItemStack held = player.getItemInHand(hand);
        String heldTrackId = CassetteItem.getTrackId(held);

        if (heldTrackId != null) {
            if (!level.isClientSide()) {
                String oldTrack = boombox.insertCassette(heldTrackId);
                if (oldTrack != null) {
                    giveOrDrop(player, CassetteItem.createStack(oldTrack));
                }
                if (!player.getAbilities().instabuild) {
                    held.shrink(1);
                }
                level.playSound(null, pos, SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.BLOCKS, 0.8F, 0.75F);
                player.displayClientMessage(
                        Component.translatable("message.mario_overworld.boombox.now_playing", CassetteItem.getTrackTitleComponent(heldTrackId)),
                        true
                );
            }
            return InteractionResult.sidedSuccess(level.isClientSide());
        }

        if (boombox.hasCassette()) {
            if (!level.isClientSide()) {
                String oldTrack = boombox.ejectCassette();
                if (oldTrack != null) {
                    giveOrDrop(player, CassetteItem.createStack(oldTrack));
                }
                level.playSound(null, pos, SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.BLOCKS, 0.8F, 0.55F);
                player.displayClientMessage(Component.translatable("message.mario_overworld.boombox.ejected"), true);
            }
            return InteractionResult.sidedSuccess(level.isClientSide());
        }

        return InteractionResult.PASS;
    }

    private static void giveOrDrop(Player player, ItemStack stack) {
        if (!player.getInventory().add(stack)) {
            player.drop(stack, false);
        }
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && !level.isClientSide()) {
            BlockEntity be = level.getBlockEntity(pos);
            if (be instanceof BoomboxBlockEntity boombox) {
                String track = boombox.ejectCassette();
                if (track != null) {
                    popResource(level, pos, CassetteItem.createStack(track));
                }
            }
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }
}
