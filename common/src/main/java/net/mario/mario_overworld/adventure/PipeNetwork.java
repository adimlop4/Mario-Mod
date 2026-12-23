package net.mario.mario_overworld.adventure;

import dev.architectury.event.events.common.PlayerEvent;
import dev.architectury.event.events.common.TickEvent;
import net.mario.mario_overworld.block.WarpPipeBlock;
import net.mario.mario_overworld.entity.custom.PiranhaPlantEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import java.util.*;

/** One undirected graph per dimension. Only completed links survive a restart. */
public final class PipeNetwork extends SavedData {
    private final Map<BlockPos, BlockPos> links = new HashMap<>();
    private final Map<BlockPos, UUID> owners = new HashMap<>();
    private record Selection(ServerLevel level, BlockPos start, long expires) {}
    private record Transit(BlockPos start, long since) {}
    private static final Map<UUID, Selection> pending = new HashMap<>();
    private static final Map<UUID, Transit> charging = new HashMap<>();
    private static final Set<UUID> releaseRequired = new HashSet<>();

    public static PipeNetwork get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(PipeNetwork::read, PipeNetwork::new, "mario_pipe_links");
    }

    private static PipeNetwork read(CompoundTag tag) {
        PipeNetwork data = new PipeNetwork();
        for (String key : tag.getAllKeys()) {
            CompoundTag row = tag.getCompound(key);
            if (row.hasUUID("owner")) data.connect(BlockPos.of(row.getLong("a")), BlockPos.of(row.getLong("b")), row.getUUID("owner"));
        }
        return data;
    }

    @Override public CompoundTag save(CompoundTag tag) {
        links.forEach((a,b) -> {
            if (a.compareTo(b) >= 0) return;
            CompoundTag row = new CompoundTag();
            row.putLong("a", a.asLong());
            row.putLong("b", b.asLong());
            row.putUUID("owner", owners.get(a));
            tag.put(Long.toString(a.asLong()), row);
        });
        return tag;
    }

    private void connect(BlockPos a, BlockPos b, UUID owner) {
        links.put(a,b);
        links.put(b,a);
        owners.put(a,owner);
        owners.put(b,owner);
    }

    public BlockPos destination(BlockPos pos) { return links.get(pos); }

    public void unlink(BlockPos pos) {
        BlockPos other = links.remove(pos);
        if (other == null) return;
        links.remove(other);
        owners.remove(pos);
        owners.remove(other);
        setDirty();
    }

    public static void init() {
        TickEvent.PLAYER_POST.register(player -> {
            if (player instanceof ServerPlayer p) tick(p);
        });
        PlayerEvent.PLAYER_QUIT.register(PipeNetwork::reset);
        PlayerEvent.CHANGE_DIMENSION.register((player, oldDim, newDim) -> reset(player));
        dev.architectury.event.events.common.LifecycleEvent.SERVER_STOPPED.register(server -> {
            pending.clear();
            charging.clear();
            releaseRequired.clear();
        });
    }

    private static void reset(net.minecraft.world.entity.player.Player p) {
        pending.remove(p.getUUID());
        charging.remove(p.getUUID());
        releaseRequired.remove(p.getUUID());
    }

    public void select(ServerPlayer p, BlockPos pos) {
        UUID id = p.getUUID();
        ServerLevel level = p.serverLevel();
        if (!p.mayBuild() || !level.mayInteract(p,pos)) return;
        if (links.containsKey(pos)) {
            if (p.isShiftKeyDown() && (id.equals(owners.get(pos)) || p.hasPermissions(2))) {
                unlink(pos);
                message(p, "removed");
            } else message(p, "linked", links.get(pos).toShortString());
            return;
        }
        Selection first = pending.remove(id);
        if (first == null || first.level != level || first.expires < level.getGameTime()) {
            pending.put(id, new Selection(level, pos.immutable(), level.getGameTime() + 12000));
            message(p, "first", pos.toShortString());
            return;
        }
        BlockPos a = first.start;
        if (a.equals(pos)) { message(p, "cancel"); return; }
        if (links.containsKey(a) || !level.mayInteract(p,a) || !(level.getBlockState(a).getBlock() instanceof WarpPipeBlock)) {
            message(p, "invalid");
            return;
        }
        connect(a, pos.immutable(), id);
        setDirty();
        Journal.discover(p, a, "pipe");
        Journal.discover(p, pos, "pipe");
        message(p, "linked", a.toShortString());
    }

    private static boolean clear(ServerLevel l, BlockPos pos, ServerPlayer p) {
        if (!l.getWorldBorder().isWithinBounds(pos)) return false;
        if (!(l.getBlockState(pos).getBlock() instanceof WarpPipeBlock)) {
            get(l).unlink(pos);
            return false;
        }
        if (!l.areEntitiesLoaded(net.minecraft.world.level.ChunkPos.asLong(pos))) return false;
        if (WarpPipeBlock.isPipeRedstonePowered(l, pos)) return false;
        AABB exit = p.getDimensions(net.minecraft.world.entity.Pose.STANDING)
                .makeBoundingBox(pos.getX()+0.5, pos.getY()+1, pos.getZ()+0.5);
        if (exit.maxY > l.getMaxBuildHeight() || !l.noCollision(p,exit) || l.containsAnyLiquid(exit)) return false;
        for (BlockPos cell : BlockPos.betweenClosed(BlockPos.containing(exit.minX,exit.minY,exit.minZ), BlockPos.containing(exit.maxX,exit.maxY,exit.maxZ))) {
            var state = l.getBlockState(cell);
            if (state.is(net.minecraft.tags.BlockTags.FIRE) || state.is(Blocks.POWDER_SNOW)
                    || state.is(Blocks.SWEET_BERRY_BUSH) || state.is(Blocks.WITHER_ROSE)) return false;
        }
        return l.getEntitiesOfClass(PiranhaPlantEntity.class, new AABB(pos).inflate(1,3,1),
                plant -> plant.isAlive() && pos.equals(plant.getAnchorPos())).isEmpty();
    }

    private static void tick(ServerPlayer p) {
        UUID id = p.getUUID();
        if (!p.isShiftKeyDown()) { charging.remove(id); releaseRequired.remove(id); return; }
        if (releaseRequired.contains(id)) return;
        if (!p.isAlive() || p.isSpectator() || !p.onGround() || p.isPassenger() || p.isVehicle()) {
            charging.remove(id);
            return;
        }
        ServerLevel l = p.serverLevel();
        BlockPos pos = p.getOnPos();
        if (!(l.getBlockState(pos).getBlock() instanceof WarpPipeBlock)) { charging.remove(id); return; }
        BlockPos target = get(l).links.get(pos);
        if (target == null) { charging.remove(id); return; }
        long now = l.getGameTime();
        Transit state = charging.get(id);
        if (state == null || !state.start.equals(pos)) {
            charging.put(id,new Transit(pos,now));
            l.playSound(null,pos,SoundEvents.BUBBLE_COLUMN_WHIRLPOOL_INSIDE,SoundSource.BLOCKS,0.65F,1.3F);
            return;
        }
        if ((now-state.since)%3 == 0) particles(l,pos);
        if (now-state.since < 14) return;
        charging.remove(id);
        releaseRequired.add(id);
        // Load only the paired chunk, after the player completes the charge.
        if (!clear(l,pos,p) || !clear(l,target,p)) { message(p,"blocked"); return; }
        p.teleportTo(l,target.getX()+0.5,target.getY()+1,target.getZ()+0.5,p.getYRot(),p.getXRot());
        p.fallDistance = 0;
        particles(l,target);
        l.playSound(null,target,SoundEvents.ENDERMAN_TELEPORT,SoundSource.BLOCKS,0.5F,1.5F);
        Journal.travel(p, pos, target);
    }

    private static void particles(ServerLevel l, BlockPos pos) {
        l.sendParticles(ParticleTypes.HAPPY_VILLAGER,pos.getX()+0.5,pos.getY()+1.2,pos.getZ()+0.5,8,0.35,0.25,0.35,0.02);
    }

    private static void message(ServerPlayer p, String key, Object... args) {
        p.displayClientMessage(Component.translatable("pipe.mario_overworld."+key,args),true);
    }
}
