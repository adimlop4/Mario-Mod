package net.mario.mario_overworld.item;

import dev.architectury.event.EventResult;
import dev.architectury.event.events.common.InteractionEvent;
import net.mario.mario_overworld.block.WarpPipeBlock;
import net.mario.mario_overworld.entity.custom.DataDrivenMarioEntity;
import net.mario.mario_overworld.entity.custom.PiranhaPlantEntity;
import net.mario.mario_overworld.registry.ModEntities;
import net.mario.mario_overworld.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FlowerPotBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Graine de Plante Piranha obtenue sur les Plantes Piranha sauvages (5%).
 * Peut être plantée sur un Tuyau (Warp Pipe) ou dans un Pot de fleurs vide
 * pour créer une Plante Piranha apprivoisée (Tower Defense).
 */
public class PiranhaSeedItem extends Item {
    public PiranhaSeedItem(Properties properties) {
        super(properties);
    }

    /**
     * Intercepte le clic droit sur FlowerPotBlock / WarpPipeBlock avant que vanilla
     * FlowerPotBlock#use ne consomme l'interaction sans appeler Item#useOn.
     */
    public static void initCommon() {
        InteractionEvent.RIGHT_CLICK_BLOCK.register((player, hand, pos, direction) -> {
            ItemStack stack = player.getItemInHand(hand);
            BlockState clickedState = player.level().getBlockState(pos);

            // 1. Shift + Clic Droit à mains nues sur un pot occupé par une Piranha apprivoisée -> récupère l'item portatif
            if ((player.isShiftKeyDown() || player.isCrouching())
                    && stack.isEmpty()
                    && clickedState.getBlock() instanceof FlowerPotBlock) {
                List<PiranhaPlantEntity> anchoredPlants = player.level().getEntitiesOfClass(
                        PiranhaPlantEntity.class,
                        new AABB(pos).inflate(1.5D),
                        plant -> plant.isAlive() && plant.isTamed() && plant.isPlantedInPot() && pos.equals(plant.getAnchorPos())
                );
                for (PiranhaPlantEntity plant : anchoredPlants) {
                    if (plant.tryPickupAsPottedItem(player, hand)) {
                        return EventResult.interruptTrue();
                    }
                }
            }

            boolean isWarpPipe = clickedState.getBlock() instanceof WarpPipeBlock;
            boolean isEmptyPot = clickedState.getBlock() instanceof FlowerPotBlock pot && pot.getContent() == Blocks.AIR;

            // 1bis. Clic Droit sur un pot ou Tuyau Warp déjà occupé par une Plante Piranha apprivoisée avec un Power-Up,
            // nourriture ou pièce -> redirige l'interaction vers la plante au lieu de consommer/refuser sur le joueur
            if (isWarpPipe || isEmptyPot) {
                boolean hasPlantItem = PiranhaPlantEntity.resolveEvolutionForStack(stack) != null
                        || PottedPiranhaItem.isPiranhaFood(stack)
                        || stack.getItem() instanceof MarioCoinItem
                        || stack.is(Items.GOLD_NUGGET);
                if (hasPlantItem) {
                    List<PiranhaPlantEntity> anchoredPlants = player.level().getEntitiesOfClass(
                            PiranhaPlantEntity.class,
                            new AABB(pos).inflate(1.5D),
                            plant -> plant.isAlive() && plant.isTamed() && pos.equals(plant.getAnchorPos())
                    );
                    for (PiranhaPlantEntity plant : anchoredPlants) {
                        InteractionResult res = plant.interact(player, hand);
                        if (res.consumesAction()) {
                            return EventResult.interruptTrue();
                        }
                    }
                }
            }

            // 2. Repositionner une Plante Piranha en Pot Portative dans un pot vide ou sur un Tuyau Warp
            if (stack.is(ModItems.POTTED_PIRANHA_ITEM.get()) && (isWarpPipe || isEmptyPot)) {
                InteractionResult result = PottedPiranhaItem.tryPlaceFromItem(player.level(), player, stack, pos);
                if (result.consumesAction()) {
                    return EventResult.interruptTrue();
                }
                return EventResult.interruptFalse();
            }

            if (!stack.is(ModItems.PIRANHA_SEED.get())) {
                return EventResult.pass();
            }
            if (!isWarpPipe && !isEmptyPot) {
                return EventResult.pass();
            }
            InteractionResult result = tryPlantOnBlock(player.level(), player, stack, pos);
            if (result.consumesAction()) {
                return EventResult.interruptTrue();
            }
            return EventResult.interruptFalse();
        });
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        return tryPlantOnBlock(context.getLevel(), context.getPlayer(), context.getItemInHand(), context.getClickedPos());
    }

    public static InteractionResult tryPlantOnBlock(
            Level level,
            @Nullable Player player,
            ItemStack stack,
            BlockPos anchorPos
    ) {
        BlockState clickedState = level.getBlockState(anchorPos);

        boolean isWarpPipe = clickedState.getBlock() instanceof WarpPipeBlock;
        boolean isEmptyPot = clickedState.getBlock() instanceof FlowerPotBlock pot
                && pot.getContent() == Blocks.AIR;

        if (!isWarpPipe && !isEmptyPot) {
            return InteractionResult.PASS;
        }
        if (player != null && (!player.mayBuild() || !level.mayInteract(player, anchorPos))) {
            return InteractionResult.FAIL;
        }

        BlockPos abovePos = anchorPos.above();
        BlockState aboveState = level.getBlockState(abovePos);
        BlockPos topPos = abovePos.above();
        BlockState topState = level.getBlockState(topPos);
        if ((!aboveState.isAir() && !aboveState.canBeReplaced())
                || (!isEmptyPot && !topState.isAir() && !topState.canBeReplaced())) {
            return InteractionResult.FAIL;
        }

        List<PiranhaPlantEntity> existing = level.getEntitiesOfClass(
                PiranhaPlantEntity.class,
                new AABB(anchorPos).inflate(1.5D),
                plant -> plant.isAlive() && anchorPos.equals(plant.getAnchorPos())
        );
        if (!existing.isEmpty()) {
            return InteractionResult.FAIL;
        }

        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }

        var supplier = ModEntities.getDataDrivenEntities().get("piranha_plant");
        if (supplier == null) {
            return InteractionResult.FAIL;
        }

        EntityType<DataDrivenMarioEntity> entityType = supplier.get();
        DataDrivenMarioEntity spawned = entityType.create(level);
        if (!(spawned instanceof PiranhaPlantEntity piranha)) {
            if (spawned != null) {
                spawned.discard();
            }
            return InteractionResult.FAIL;
        }

        double spawnY = isEmptyPot ? anchorPos.getY() + 0.375D : anchorPos.getY() + 1.0D;
        float facingYaw = player != null ? (player.getYRot() + 180.0F) : 0.0F;

        piranha.moveTo(anchorPos.getX() + 0.5D, spawnY, anchorPos.getZ() + 0.5D, facingYaw, 0.0F);
        piranha.setYBodyRot(facingYaw);
        piranha.setYHeadRot(facingYaw);
        piranha.setPersistenceRequired();
        piranha.setTamed(true);
        if (player != null) {
            piranha.setOwnerUUID(player.getUUID());
        }
        piranha.setAnchorPos(anchorPos);
        piranha.setPlantedInPot(isEmptyPot);
        piranha.setEvolutionType(PiranhaPlantEntity.EvolutionType.CLASSIC);

        level.addFreshEntity(piranha);
        level.playSound(null, anchorPos, SoundEvents.CROP_PLANTED, SoundSource.BLOCKS, 1.0F, 1.0F);

        if (level instanceof ServerLevel serverLevel) {
            serverLevel.sendParticles(
                    ParticleTypes.HAPPY_VILLAGER,
                    anchorPos.getX() + 0.5D,
                    spawnY + 0.6D,
                    anchorPos.getZ() + 0.5D,
                    10,
                    0.25D,
                    0.25D,
                    0.25D,
                    0.02D
            );
        }

        if (player == null || !player.getAbilities().instabuild) {
            stack.shrink(1);
        }
        return InteractionResult.CONSUME;
    }
}
