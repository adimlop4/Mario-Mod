package net.mario.mario_overworld.entity.custom;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Per-tick shared caches for Goomba packs and related mob AI.
 * Strictly isolated per ServerLevel and cleared at SERVER_POST and SERVER_STOPPED.
 */
public final class GoombaTickCache {
    private static final Map<ServerLevel, LevelCache> LEVEL_CACHES = new IdentityHashMap<>();

    private static final class LevelCache {
        List<Player> airbornePlayers;
        final Map<Long, List<LivingEntity>> sectionNonGoombaLiving = new HashMap<>();
        final Map<Long, List<ItemEntity>> sectionItems = new HashMap<>();
        final Map<Integer, GoombaEntity> activeJumpersByBase = new HashMap<>();
        final Map<Integer, GoombaEntity> authorizedClimberByBase = new HashMap<>();
        final Set<Integer> activeStrandedIds = new HashSet<>();
        final Map<Integer, GoombaEntity> siegeBaseByTarget = new HashMap<>();
        final Set<Integer> siegeBaseComputed = new HashSet<>();
        final Map<Integer, Long> lastRelayGameTime = new HashMap<>();
        final Map<Integer, BlockPos> lastRelayPos = new HashMap<>();
        final Map<Long, BlockPos> stagingCache = new HashMap<>();
        final Map<Long, Long> stagingExpiry = new HashMap<>();
        final Map<Long, BlockPos> powerUpBlockCache = new HashMap<>();
        final Map<Long, Long> powerUpBlockExpiry = new HashMap<>();
        long lastPruneGameTime = Long.MIN_VALUE;

        void clearPerTick() {
            airbornePlayers = null;
            sectionNonGoombaLiving.clear();
            sectionItems.clear();
            activeJumpersByBase.clear();
            authorizedClimberByBase.clear();
            activeStrandedIds.clear();
            siegeBaseByTarget.clear();
            siegeBaseComputed.clear();
        }

        void pruneLongLived(long gameTime) {
            if (gameTime - lastPruneGameTime < 100L) return;
            lastPruneGameTime = gameTime;
            stagingExpiry.entrySet().removeIf(e -> {
                if (e.getValue() <= gameTime) {
                    stagingCache.remove(e.getKey());
                    return true;
                }
                return false;
            });
            powerUpBlockExpiry.entrySet().removeIf(e -> {
                if (e.getValue() <= gameTime) {
                    powerUpBlockCache.remove(e.getKey());
                    return true;
                }
                return false;
            });
            if (lastRelayGameTime.size() > 64) {
                lastRelayGameTime.entrySet().removeIf(e -> gameTime - e.getValue() > 100L);
                lastRelayPos.keySet().retainAll(lastRelayGameTime.keySet());
            }
        }
    }

    private GoombaTickCache() {}

    private static LevelCache cache(ServerLevel level) {
        return LEVEL_CACHES.computeIfAbsent(level, k -> new LevelCache());
    }

    public static void endTick() {
        for (var entry : LEVEL_CACHES.entrySet()) {
            LevelCache lc = entry.getValue();
            lc.clearPerTick();
            lc.pruneLongLived(entry.getKey().getGameTime());
        }
    }

    public static void clearAll() {
        LEVEL_CACHES.clear();
    }

    public static void invalidatePowerUpBlocks(Level level, BlockPos pos) {
        if (!(level instanceof ServerLevel serverLevel)) return;
        LevelCache lc = LEVEL_CACHES.get(serverLevel);
        if (lc == null) return;
        long secKey = SectionPos.asLong(pos.getX() >> 4, pos.getY() >> 4, pos.getZ() >> 4);
        lc.powerUpBlockCache.remove(secKey);
        lc.powerUpBlockExpiry.remove(secKey);
    }

    public static List<Player> getAirbornePlayers(ServerLevel level) {
        LevelCache lc = cache(level);
        if (lc.airbornePlayers != null) return lc.airbornePlayers;
        List<ServerPlayer> players = level.players();
        if (players.isEmpty()) {
            lc.airbornePlayers = Collections.emptyList();
            return lc.airbornePlayers;
        }
        List<Player> result = null;
        for (ServerPlayer p : players) {
            if (!p.isAlive() || p.isSpectator() || p.isPassenger()) continue;
            if (p.fallDistance > 0.0F || p.getDeltaMovement().y < -0.05D
                    || (p instanceof net.mario.mario_overworld.util.MarioPlayerCoinAccess coinAccess
                    && (coinAccess.mario_overworld$isGroundPounding() || coinAccess.mario_overworld$getStompGraceTicks() > 0))) {
                if (result == null) result = new ArrayList<>(2);
                result.add(p);
            }
        }
        lc.airbornePlayers = result == null ? Collections.emptyList() : result;
        return lc.airbornePlayers;
    }

    public static List<LivingEntity> getNonGoombaLiving(ServerLevel level, AABB box) {
        LevelCache lc = cache(level);
        int minSx = ((int) Math.floor(box.minX)) >> 4;
        int maxSx = ((int) Math.floor(box.maxX)) >> 4;
        int minSy = ((int) Math.floor(box.minY)) >> 4;
        int maxSy = ((int) Math.floor(box.maxY)) >> 4;
        int minSz = ((int) Math.floor(box.minZ)) >> 4;
        int maxSz = ((int) Math.floor(box.maxZ)) >> 4;
        int sections = (maxSx - minSx + 1) * (maxSy - minSy + 1) * (maxSz - minSz + 1);
        if (sections > 27) {
            return level.getEntitiesOfClass(LivingEntity.class, box,
                    e -> e.isAlive() && !(e instanceof GoombaEntity));
        }
        List<LivingEntity> out = null;
        for (int sx = minSx; sx <= maxSx; sx++) {
            for (int sy = minSy; sy <= maxSy; sy++) {
                for (int sz = minSz; sz <= maxSz; sz++) {
                    long key = SectionPos.asLong(sx, sy, sz);
                    List<LivingEntity> secList = lc.sectionNonGoombaLiving.get(key);
                    if (secList == null) {
                        AABB secBox = new AABB(sx << 4, sy << 4, sz << 4, (sx << 4) + 16, (sy << 4) + 16, (sz << 4) + 16);
                        List<LivingEntity> found = level.getEntitiesOfClass(LivingEntity.class, secBox,
                                e -> e.isAlive() && !(e instanceof GoombaEntity));
                        secList = found.isEmpty() ? Collections.emptyList() : found;
                        lc.sectionNonGoombaLiving.put(key, secList);
                    }
                    if (!secList.isEmpty()) {
                        for (LivingEntity e : secList) {
                            if (e.isAlive() && e.getBoundingBox().intersects(box)) {
                                if (out == null) out = new ArrayList<>(4);
                                if (sections == 1 || !out.contains(e)) out.add(e);
                            }
                        }
                    }
                }
            }
        }
        return out == null ? Collections.emptyList() : out;
    }

    public static List<ItemEntity> getItems(ServerLevel level, AABB box) {
        LevelCache lc = cache(level);
        int minSx = ((int) Math.floor(box.minX)) >> 4;
        int maxSx = ((int) Math.floor(box.maxX)) >> 4;
        int minSy = ((int) Math.floor(box.minY)) >> 4;
        int maxSy = ((int) Math.floor(box.maxY)) >> 4;
        int minSz = ((int) Math.floor(box.minZ)) >> 4;
        int maxSz = ((int) Math.floor(box.maxZ)) >> 4;
        int sections = (maxSx - minSx + 1) * (maxSy - minSy + 1) * (maxSz - minSz + 1);
        if (sections > 27) {
            return level.getEntitiesOfClass(ItemEntity.class, box, Entity::isAlive);
        }
        List<ItemEntity> out = null;
        for (int sx = minSx; sx <= maxSx; sx++) {
            for (int sy = minSy; sy <= maxSy; sy++) {
                for (int sz = minSz; sz <= maxSz; sz++) {
                    long key = SectionPos.asLong(sx, sy, sz);
                    List<ItemEntity> secList = lc.sectionItems.get(key);
                    if (secList == null) {
                        AABB secBox = new AABB(sx << 4, sy << 4, sz << 4, (sx << 4) + 16, (sy << 4) + 16, (sz << 4) + 16);
                        List<ItemEntity> found = level.getEntitiesOfClass(ItemEntity.class, secBox, Entity::isAlive);
                        secList = found.isEmpty() ? Collections.emptyList() : found;
                        lc.sectionItems.put(key, secList);
                    }
                    if (!secList.isEmpty()) {
                        for (ItemEntity item : secList) {
                            if (item.isAlive() && item.getBoundingBox().intersects(box)) {
                                if (out == null) out = new ArrayList<>(4);
                                if (sections == 1 || !out.contains(item)) out.add(item);
                            }
                        }
                    }
                }
            }
        }
        return out == null ? Collections.emptyList() : out;
    }

    public static void registerActiveJumper(ServerLevel level, int baseId, GoombaEntity jumper) {
        cache(level).activeJumpersByBase.putIfAbsent(baseId, jumper);
    }

    @Nullable
    public static GoombaEntity getActiveJumper(ServerLevel level, int baseId) {
        LevelCache lc = LEVEL_CACHES.get(level);
        if (lc == null) return null;
        GoombaEntity j = lc.activeJumpersByBase.get(baseId);
        return (j != null && j.isAlive() && !j.isCrushed() && j.stackJumpTicks > 0) ? j : null;
    }

    public static void registerStranded(ServerLevel level, int goombaId) {
        cache(level).activeStrandedIds.add(goombaId);
    }

    public static boolean hasAnyStranded(ServerLevel level) {
        LevelCache lc = LEVEL_CACHES.get(level);
        return lc != null && !lc.activeStrandedIds.isEmpty();
    }

    @Nullable
    public static GoombaEntity getCachedAuthorizedClimber(ServerLevel level, int baseId, boolean[] hit) {
        LevelCache lc = cache(level);
        if (lc.authorizedClimberByBase.containsKey(baseId)) {
            hit[0] = true;
            return lc.authorizedClimberByBase.get(baseId);
        }
        hit[0] = false;
        return null;
    }

    public static void putCachedAuthorizedClimber(ServerLevel level, int baseId, @Nullable GoombaEntity climber) {
        cache(level).authorizedClimberByBase.put(baseId, climber);
    }

    @Nullable
    public static GoombaEntity getCachedSiegeBase(ServerLevel level, int targetId, boolean[] hit) {
        LevelCache lc = cache(level);
        if (lc.siegeBaseComputed.contains(targetId)) {
            hit[0] = true;
            return lc.siegeBaseByTarget.get(targetId);
        }
        hit[0] = false;
        return null;
    }

    public static void putCachedSiegeBase(ServerLevel level, int targetId, @Nullable GoombaEntity base) {
        LevelCache lc = cache(level);
        lc.siegeBaseComputed.add(targetId);
        lc.siegeBaseByTarget.put(targetId, base);
    }

    public static boolean shouldRelay(ServerLevel level, int targetId, BlockPos targetPos, boolean forceFirstAggro) {
        LevelCache lc = cache(level);
        long now = level.getGameTime();
        if (forceFirstAggro) {
            lc.lastRelayGameTime.put(targetId, now);
            lc.lastRelayPos.put(targetId, targetPos.immutable());
            return true;
        }
        Long lastTime = lc.lastRelayGameTime.get(targetId);
        BlockPos lastPos = lc.lastRelayPos.get(targetId);
        if (lastTime != null && (now - lastTime) < 10L && lastPos != null && lastPos.distSqr(targetPos) <= 4.0D) {
            return false;
        }
        lc.lastRelayGameTime.put(targetId, now);
        lc.lastRelayPos.put(targetId, targetPos.immutable());
        return true;
    }

    @Nullable
    public static BlockPos getCachedStagingPos(ServerLevel level, long key, long gameTime) {
        LevelCache lc = cache(level);
        Long expiry = lc.stagingExpiry.get(key);
        if (expiry != null && expiry > gameTime) {
            return lc.stagingCache.get(key);
        }
        return null;
    }

    public static void putCachedStagingPos(ServerLevel level, long key, @Nullable BlockPos pos, long gameTime) {
        LevelCache lc = cache(level);
        if (pos != null) {
            lc.stagingCache.put(key, pos.immutable());
            lc.stagingExpiry.put(key, gameTime + 10L);
        }
    }

    public static boolean hasCachedPowerUpBlock(ServerLevel level, BlockPos center, long gameTime, @Nullable BlockPos[] out) {
        LevelCache lc = cache(level);
        long key = SectionPos.asLong(center.getX() >> 4, center.getY() >> 4, center.getZ() >> 4);
        Long expiry = lc.powerUpBlockExpiry.get(key);
        if (expiry != null && expiry > gameTime) {
            out[0] = lc.powerUpBlockCache.get(key);
            return true;
        }
        return false;
    }

    public static void putCachedPowerUpBlock(ServerLevel level, BlockPos center, @Nullable BlockPos found, long gameTime) {
        LevelCache lc = cache(level);
        long key = SectionPos.asLong(center.getX() >> 4, center.getY() >> 4, center.getZ() >> 4);
        lc.powerUpBlockCache.put(key, found != null ? found.immutable() : null);
        lc.powerUpBlockExpiry.put(key, gameTime + 40L);
    }
}
