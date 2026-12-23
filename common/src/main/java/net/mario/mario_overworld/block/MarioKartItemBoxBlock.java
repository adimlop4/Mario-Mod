package net.mario.mario_overworld.block;

import net.mario.mario_overworld.block.entity.MarioKartItemBoxBlockEntity;
import net.mario.mario_overworld.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * Boîte à Objet Mario Kart (utilisée notamment dans les Maisons Toad Rouges) :
 * - Flotte et tourne sur elle-même avec des reflets arc-en-ciel et des étincelles Snowstorm.
 * - Traverser la boîte ou faire Clic Droit déclenche la roulette ("item_roll") puis remet l'objet ("item_obtain").
 */
public class MarioKartItemBoxBlock extends BaseEntityBlock {
    private static final VoxelShape OUTLINE_SHAPE = box(2.0D, 2.0D, 2.0D, 14.0D, 14.0D, 14.0D);

    public MarioKartItemBoxBlock() {
        super(BlockBehaviour.Properties.of()
                .mapColor(MapColor.COLOR_MAGENTA)
                .strength(1.5F, 6.0F)
                .sound(SoundType.AMETHYST)
                .noOcclusion()
                .noCollission()
                .lightLevel(state -> 11));
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.ENTITYBLOCK_ANIMATED;
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return OUTLINE_SHAPE;
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Shapes.empty();
    }

    @Override
    public void entityInside(BlockState state, Level level, BlockPos pos, Entity entity) {
        super.entityInside(state, level, pos, entity);
        if (!level.isClientSide() && entity instanceof Player player && !player.isSpectator()) {
            BlockEntity be = level.getBlockEntity(pos);
            if (be instanceof MarioKartItemBoxBlockEntity itemBox) {
                itemBox.tryStartRoll(player);
            }
        }
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide()) {
            BlockEntity be = level.getBlockEntity(pos);
            if (be instanceof MarioKartItemBoxBlockEntity itemBox) {
                itemBox.tryStartRoll(player);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide());
    }

    @Override
    @Nullable
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new MarioKartItemBoxBlockEntity(pos, state);
    }

    @Override
    @Nullable
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return createTickerHelper(type, ModBlockEntities.MARIO_KART_ITEM_BOX.get(),
                level.isClientSide() ? MarioKartItemBoxBlockEntity::clientTick : MarioKartItemBoxBlockEntity::serverTick);
    }
}
