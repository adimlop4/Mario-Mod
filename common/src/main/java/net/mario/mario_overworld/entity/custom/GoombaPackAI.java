package net.mario.mario_overworld.entity.custom;

import dev.architectury.event.events.common.TickEvent;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.*;
import java.util.function.Predicate;

/** Flanking groups last one tick. Alert candidates last one synchronous broadcast. */
public final class GoombaPackAI {
    private GoombaPackAI() {}

    private static final class FlankingGroup {
        final GoombaEntity leader;
        final int count;
        final Map<Integer, Integer> ranks;
        final double axis;

        FlankingGroup(GoombaEntity leader, int count, Map<Integer, Integer> ranks, double axis) {
            this.leader = leader;
            this.count = count;
            this.ranks = ranks;
            this.axis = axis;
        }
    }

    private static final Map<LivingEntity, Map<Integer, FlankingGroup>> groups = new IdentityHashMap<>();

    public static void init() {
        TickEvent.SERVER_POST.register(server -> {
            groups.clear();
            GoombaTickCache.endTick();
        });
        dev.architectury.event.events.common.LifecycleEvent.SERVER_STOPPED.register(server -> {
            groups.clear();
            GoombaTickCache.clearAll();
        });
    }

    /**
     * Reuse the same spatial query for consecutive nearby senders. The padded area
     * is only a broad phase: every hop must still intersect its original 20/12/20
     * box. Keep the traversal order, including the first spotter and the 64-hop budget.
     */
    static void relay(GoombaEntity root, LivingEntity target, Vec3 pos, Vec3 velocity,
                      Predicate<DataDrivenMarioEntity> sameSpecies) {
        if (root.level() instanceof net.minecraft.server.level.ServerLevel serverLevel) {
            boolean firstAggro = root.getTarget() != target || root.packIntelTargetId != target.getId();
            if (!GoombaTickCache.shouldRelay(serverLevel, target.getId(), target.blockPosition(), firstAggro)) {
                return;
            }
        }
        var queue = new ArrayDeque<DataDrivenMarioEntity>();
        Set<DataDrivenMarioEntity> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        queue.add(root);
        visited.add(root);
        AABB region = null;
        DataDrivenMarioEntity[] candidates = new DataDrivenMarioEntity[0];
        int size = 0;
        int remaining = 64;
        while (!queue.isEmpty()) {
            DataDrivenMarioEntity sender = queue.removeFirst();
            AABB reach = sender.getBoundingBox().inflate(20, 12, 20);
            if (region == null || !contains(region, reach)) {
                region = reach.inflate(12, 6, 12);
                var nearby = root.level().getEntitiesOfClass(DataDrivenMarioEntity.class, region, sameSpecies);
                candidates = nearby.toArray(candidates);
                size = nearby.size();
            }
            // Compact in place. A recipient reached by an earlier sender cannot
            // forward twice, so dense groups usually exhaust this list in one pass.
            int keep = 0;
            for (int i = 0; i < size; i++) {
                var ally = candidates[i];
                if (!reach.intersects(ally.getBoundingBox())) {
                    candidates[keep++] = ally;
                    continue;
                }
                var driver = ally.getTowerBottomGoomba();
                if (driver == null || !driver.isAlive() || driver.isCrushed() || !visited.add(driver)
                        || driver.distanceToSqr(pos) > 4096.0D) continue;
                driver.receivePackTargetIntel(target, pos, velocity, sender);
                if (--remaining == 0) return;
                queue.addLast(driver);
            }
            size = keep;
        }
    }

    private static boolean contains(AABB outer, AABB inner) {
        return outer.minX <= inner.minX && outer.minY <= inner.minY && outer.minZ <= inner.minZ
                && outer.maxX >= inner.maxX && outer.maxY >= inner.maxY && outer.maxZ >= inner.maxZ;
    }

    static Vec3 intercept(GoombaEntity self, LivingEntity target, Vec3 prediction, double distance) {
        if (distance > 18 || self.isVehicle()) return prediction;
        Map<Integer, FlankingGroup> byBand = groups.computeIfAbsent(target, t -> buildFlankingBands(t));
        int band = (int) Math.floor(self.getY() / 1.5D);
        FlankingGroup fg = byBand.get(band);
        if (fg == null || fg.count < 2 || fg.leader == self) return prediction;
        Integer rankObj = fg.ranks.get(self.getId());
        if (rankObj == null) return prediction;
        int rank = rankObj;
        double wing = (rank % 2 == 0 ? -1 : 1) * (0.65 + 1.15 * ((rank + 1) / 2) / Math.max(1, fg.count / 2));
        double radius = Math.min(2.2, distance * 0.32);
        return prediction.add(Math.cos(fg.axis + wing) * radius, 0, Math.sin(fg.axis + wing) * radius);
    }

    private static Map<Integer, FlankingGroup> buildFlankingBands(LivingEntity target) {
        List<GoombaEntity> all = target.level().getEntitiesOfClass(GoombaEntity.class, target.getBoundingBox().inflate(12),
                g -> g.isAlive() && !g.isCrushed() && !g.isPassenger() && g.getTarget() == target);
        if (all.size() < 2) return Collections.emptyMap();
        Map<Integer, List<GoombaEntity>> buckets = new HashMap<>();
        for (GoombaEntity g : all) {
            int band = (int) Math.floor(g.getY() / 1.5D);
            buckets.computeIfAbsent(band, k -> new ArrayList<>()).add(g);
        }
        Map<Integer, FlankingGroup> result = new HashMap<>();
        for (var entry : buckets.entrySet()) {
            List<GoombaEntity> list = entry.getValue();
            if (list.size() < 2) continue;
            list.sort(Comparator.comparingInt(GoombaEntity::getId));
            GoombaEntity leader = list.get(0);
            Map<Integer, Integer> ranks = new HashMap<>(list.size() * 2);
            for (int i = 0; i < list.size(); i++) {
                ranks.put(list.get(i).getId(), i);
            }
            double axis = Math.atan2(leader.getZ() - target.getZ(), leader.getX() - target.getX());
            result.put(entry.getKey(), new FlankingGroup(leader, list.size(), ranks, axis));
        }
        return result;
    }

    static void collapse(GoombaEntity base) {
        if (base.isPassenger() || base.getTowerSize() < 3) return;
        for (var ally : base.level().getEntitiesOfClass(GoombaEntity.class, base.getBoundingBox().inflate(7))) {
            if (!ally.isInGoombaTower() && ally.onGround() && !ally.isRescueTowerInService()
                    && ally.getTarget() != null) ally.brain.hesitate(ally.tickCount);
        }
    }
}
