package net.mario.mario_overworld.block.entity;

import net.mario.mario_overworld.registry.ModBlockEntities;
import net.mario.mario_overworld.registry.ModBlocks;
import net.mario.mario_overworld.registry.ModItems;
import net.mario.mario_overworld.registry.ModSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;

/**
 * BlockEntity de la Boîte à Objet Mario Kart :
 * gère la roulette sonore ("item_roll"), l'obtention ("item_obtain") et la réapparition après cooldown.
 */
public class MarioKartItemBoxBlockEntity extends BlockEntity {
    public static final int STATE_READY = 0;
    public static final int STATE_ROLLING = 1;
    public static final int STATE_COOLDOWN = 2;

    public static final int ROLL_DURATION_TICKS = 54;
    public static final int COOLDOWN_DURATION_TICKS = 160;

    private int boxState = STATE_READY;
    private int stateTicks = 0;
    private int rewardIndex = 0;
    private int burstSequence = 0;
    private int lastClientBurstSequence = 0;
    @Nullable
    private UUID rollingPlayerUuid = null;

    public MarioKartItemBoxBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.MARIO_KART_ITEM_BOX.get(), pos, state);
    }

    public static List<ItemStack> getPrizePool() {
        return List.of(
                new ItemStack(ModItems.SUPER_MUSHROOM.get(), 1),
                new ItemStack(ModItems.FIRE_FLOWER.get(), 1),
                new ItemStack(ModItems.ICE_FLOWER.get(), 1),
                new ItemStack(ModItems.SUPER_STAR.get(), 1),
                new ItemStack(ModItems.ONE_UP_MUSHROOM.get(), 1),
                new ItemStack(ModItems.GOLDEN_MUSHROOM.get(), 1),
                new ItemStack(ModItems.BLUE_MUSHROOM.get(), 1),
                new ItemStack(ModBlocks.POW_BLOCK.get(), 1),
                new ItemStack(ModItems.PIRANHA_SEED.get(), 1),
                new ItemStack(ModItems.COIN.get(), 10)
        );
    }

    public int getBoxState() {
        return this.boxState;
    }

    public int getStateTicks() {
        return this.stateTicks;
    }

    public int getRewardIndex() {
        return this.rewardIndex;
    }

    public boolean consumeClientBurstTrigger() {
        if (this.burstSequence != this.lastClientBurstSequence) {
            this.lastClientBurstSequence = this.burstSequence;
            return true;
        }
        return false;
    }

    public ItemStack getDisplayedRollStack(long gameTime) {
        List<ItemStack> pool = getPrizePool();
        if (pool.isEmpty()) {
            return ItemStack.EMPTY;
        }
        if (this.boxState == STATE_ROLLING) {
            int idx = (int) ((gameTime / 3L) % pool.size());
            return pool.get(idx);
        }
        return pool.get(Math.floorMod(this.rewardIndex, pool.size()));
    }

    public boolean tryStartRoll(Player player) {
        if (this.level == null || this.level.isClientSide() || this.boxState != STATE_READY) {
            return false;
        }
        List<ItemStack> pool = getPrizePool();
        RandomSource random = this.level.getRandom();
        this.rewardIndex = pickWeightedPrizeIndex(random, pool.size());
        this.boxState = STATE_ROLLING;
        this.stateTicks = ROLL_DURATION_TICKS;
        this.rollingPlayerUuid = player.getUUID();
        this.burstSequence++;

        SoundEvent rollSound = ModSounds.ITEM_BOX_ROLL != null && ModSounds.ITEM_BOX_ROLL.getOrNull() != null
                ? ModSounds.ITEM_BOX_ROLL.get()
                : SoundEvents.NOTE_BLOCK_CHIME.value();
        this.level.playSound(null, this.worldPosition, rollSound, SoundSource.BLOCKS, 1.0F, 1.0F);
        player.displayClientMessage(Component.translatable("message.mario_overworld.item_box.rolling"), true);
        this.syncToClient();
        return true;
    }

    private static int pickWeightedPrizeIndex(RandomSource random, int poolSize) {
        if (poolSize <= 0) {
            return 0;
        }
        // Pondération façon Mario Kart / Maison Toad Rouge
        int roll = random.nextInt(100);
        if (roll < 20) return 0; // Super Champignon
        if (roll < 36) return 1; // Fleur de Feu
        if (roll < 52) return 2; // Fleur de Glace
        if (roll < 60) return 3; // Super Étoile
        if (roll < 68) return 4; // Champignon 1-Up
        if (roll < 74) return 5; // Champignon Doré
        if (roll < 80) return 6; // Mini Champignon
        if (roll < 87) return 7; // Bloc POW
        if (roll < 93) return 8; // Graine de Plante Piranha
        return Math.min(9, poolSize - 1); // 10 Pièces Mario
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, MarioKartItemBoxBlockEntity be) {
        if (be.boxState == STATE_ROLLING) {
            be.stateTicks--;
            if (be.stateTicks <= 0) {
                be.finishRoll((ServerLevel) level, pos);
            }
        } else if (be.boxState == STATE_COOLDOWN) {
            be.stateTicks--;
            if (be.stateTicks <= 0) {
                be.boxState = STATE_READY;
                be.stateTicks = 0;
                be.syncToClient();
            }
        }
    }

    public static void clientTick(Level level, BlockPos pos, BlockState state, MarioKartItemBoxBlockEntity be) {
        if (be.stateTicks > 0) {
            be.stateTicks--;
        }
    }

    private void finishRoll(ServerLevel level, BlockPos pos) {
        List<ItemStack> pool = getPrizePool();
        ItemStack prize = pool.isEmpty()
                ? ItemStack.EMPTY
                : pool.get(Math.floorMod(this.rewardIndex, pool.size())).copy();

        Player targetPlayer = this.rollingPlayerUuid != null ? level.getPlayerByUUID(this.rollingPlayerUuid) : null;
        if (!prize.isEmpty()) {
            if (targetPlayer != null && targetPlayer.isAlive() && targetPlayer.distanceToSqr(pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D) <= 144.0D) {
                ItemStack remainder = prize.copy();
                targetPlayer.getInventory().add(remainder);
                if (!remainder.isEmpty()) {
                    targetPlayer.drop(remainder, false);
                }
                targetPlayer.displayClientMessage(
                        Component.translatable("message.mario_overworld.item_box.reward", prize.getHoverName()),
                        true
                );
            } else {
                ItemEntity drop = new ItemEntity(level, pos.getX() + 0.5D, pos.getY() + 0.65D, pos.getZ() + 0.5D, prize);
                drop.setDeltaMovement(0.0D, 0.25D, 0.0D);
                level.addFreshEntity(drop);
            }
        }

        SoundEvent obtainSound = ModSounds.ITEM_BOX_OBTAIN != null && ModSounds.ITEM_BOX_OBTAIN.getOrNull() != null
                ? ModSounds.ITEM_BOX_OBTAIN.get()
                : SoundEvents.PLAYER_LEVELUP;
        level.playSound(null, pos, obtainSound, SoundSource.BLOCKS, 1.0F, 1.0F);

        this.boxState = STATE_COOLDOWN;
        this.stateTicks = COOLDOWN_DURATION_TICKS;
        this.rollingPlayerUuid = null;
        this.burstSequence++;
        this.syncToClient();
    }

    private void syncToClient() {
        this.setChanged();
        if (this.level != null && !this.level.isClientSide()) {
            BlockState state = this.getBlockState();
            this.level.sendBlockUpdated(this.worldPosition, state, state, Block.UPDATE_ALL);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putInt("BoxState", this.boxState);
        tag.putInt("StateTicks", this.stateTicks);
        tag.putInt("RewardIndex", this.rewardIndex);
        tag.putInt("BurstSeq", this.burstSequence);
        if (this.rollingPlayerUuid != null) {
            tag.putUUID("RollingPlayer", this.rollingPlayerUuid);
        }
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        this.boxState = tag.getInt("BoxState");
        this.stateTicks = tag.getInt("StateTicks");
        this.rewardIndex = tag.getInt("RewardIndex");
        this.burstSequence = tag.getInt("BurstSeq");
        this.rollingPlayerUuid = tag.hasUUID("RollingPlayer") ? tag.getUUID("RollingPlayer") : null;
    }

    @Override
    public CompoundTag getUpdateTag() {
        CompoundTag tag = new CompoundTag();
        this.saveAdditional(tag);
        return tag;
    }

    @Override
    @Nullable
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
