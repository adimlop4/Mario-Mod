package net.mario.mario_overworld.entity.custom;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import net.mario.mario_overworld.entity.custom.GoombaEntity.LedgeJumpTrajectory;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Queue;
import java.util.Set;

final class GoombaTowerAI {
    private GoombaTowerAI() {}

    record Landing(Vec3 spot, LedgeJumpTrajectory trajectory) {}
    private record Candidate(Vec3 spot, BlockPos feet, double score) {}
    private static final double MAX_JUMP = 2.85D;

    static Landing findLanding(GoombaEntity top, LivingEntity target) {
        var candidates = new java.util.ArrayList<Candidate>();
        BlockPos origin = top.blockPosition();
        double baseY = top.getTowerBottomGoomba().getY();
        double reach = (target.getBbWidth() + top.getBbWidth()) * 0.5D;
        BlockPos targetFeet = target.blockPosition();

        for (int x = origin.getX() - 3; x <= origin.getX() + 3; x++) {
            for (int z = origin.getZ() - 3; z <= origin.getZ() + 3; z++) {
                double dx = x + 0.5D - top.getX(), dz = z + 0.5D - top.getZ();
                if (dx * dx + dz * dz > MAX_JUMP * MAX_JUMP) continue;
                for (int dy = -2; dy <= 2; dy++) {
                    int fy = target.getBlockY() + dy;
                    double y = GoombaTerrain.findStandSurfaceY(top.level(), x, fy, z, top);
                    if (!Double.isFinite(y) || y <= baseY || Math.abs(y - target.getY()) > 1.25D) continue;
                    Vec3 spot = new Vec3(x + 0.5D, y, z + 0.5D);
                    double score = top.distanceToSqr(spot) + target.distanceToSqr(spot) * 0.25D;
                    double ox = Math.abs(spot.x - target.getX()), oz = Math.abs(spot.z - target.getZ());
                    if (ox < reach && oz < reach) score += ox + oz < 0.5D ? 8.0D : 3.0D;
                    candidates.add(new Candidate(spot, new BlockPos(x, (int) Math.floor(y + 0.05D), z), score));
                    break;
                }
            }
        }
        candidates.sort(java.util.Comparator.comparingDouble(Candidate::score));
        for (var candidate : candidates) {
            if (!isLocallyConnectedToTarget(top, candidate.feet(), targetFeet)) continue;
            var trajectory = calculateLedgeJumpTrajectory(top, top.position(), candidate.spot());
            if (trajectory != null) return new Landing(candidate.spot(), trajectory);
        }
        return null;
    }

    private static boolean isLocallyConnectedToTarget(GoombaEntity self, BlockPos start, BlockPos targetPos) {
        if (start.distManhattan(targetPos) <= 1) return true;
        Queue<BlockPos> queue = new ArrayDeque<>();
        Set<BlockPos> visited = new HashSet<>();
        queue.add(start);
        visited.add(start);
        int maxNodes = 24;
        while (!queue.isEmpty() && visited.size() < maxNodes) {
            BlockPos cur = queue.poll();
            if (cur.distManhattan(targetPos) <= 1 && Math.abs(cur.getY() - targetPos.getY()) <= 1) {
                return true;
            }
            for (Direction dir : Direction.Plane.HORIZONTAL) {
                BlockPos nextH = cur.relative(dir);
                for (int dy = -1; dy <= 1; dy++) {
                    BlockPos cand = nextH.above(dy);
                    if (visited.contains(cand)) continue;
                    double topY = GoombaTerrain.findStandSurfaceY(self.level(), cand.getX(), cand.getY(), cand.getZ(), self);
                    if (Double.isFinite(topY) && Math.abs(topY - cand.getY()) <= 1.05D) {
                        visited.add(cand);
                        queue.add(cand);
                        break;
                    }
                }
            }
        }
        // If platform is small or target slightly offset on edge, accept close direct spots
        return start.distSqr(targetPos) <= 4.0D && Math.abs(start.getY() - targetPos.getY()) <= 1;
    }

    static LedgeJumpTrajectory calculateLedgeJumpTrajectory(GoombaEntity self, Vec3 startPos, Vec3 targetPos) {
        double dx = targetPos.x - startPos.x;
        double dz = targetPos.z - startPos.z;
        double horizDist = Math.sqrt(dx * dx + dz * dz);
        double dy = targetPos.y - startPos.y;

        if (horizDist > MAX_JUMP) {
            return null;
        }
        if (dy > 1.85D || dy < -6.0D) {
            return null;
        }

        double normX = horizDist == 0 ? 0 : dx / horizDist;
        double normZ = horizDist == 0 ? 0 : dz / horizDist;

        LedgeJumpTrajectory bestTraj = null;
        double bestScore = Double.MAX_VALUE;

        for (int T = 7; T <= 16; T++) {
            double vh0 = horizDist * (0.09D / (1.0D - Math.pow(0.91D, T)));
            if (vh0 > 0.58D) {
                continue;
            }

            double sumMu = 0.0D;
            double muK = 1.0D;
            double gravityDrop = 0.0D;
            double currentGravTerm = 0.0D;

            for (int k = 0; k < T; k++) {
                sumMu += muK;
                if (k > 0) {
                    currentGravTerm = (currentGravTerm + 0.08D) * 0.98D;
                    gravityDrop += currentGravTerm;
                }
                muK *= 0.98D;
            }

            double vy0 = (dy + gravityDrop) / sumMu;
            if (dy <= 0.2D ? (vy0 < 0.24D || vy0 > 0.38D) : (vy0 < 0.18D || vy0 > 0.62D)) {
                continue;
            }
            double score = Math.abs(vy0 - 0.42D) + (Math.abs(vh0 - 0.32D) * 0.5D);
            if (score >= bestScore) continue;

            double simX = startPos.x;
            double simY = startPos.y;
            double simZ = startPos.z;
            double simVx = normX * vh0;
            double simVy = vy0;
            double simVz = normZ * vh0;
            boolean collisionDetected = false;
            double maxY = simY;

            Vec3 prev = startPos;
            for (int step = 0; step < T; step++) {
                simX += simVx;
                simY += simVy;
                simZ += simVz;
                if (simY > maxY) {
                    maxY = simY;
                }

                Vec3 cur = new Vec3(simX, simY, simZ);
                if (!GoombaTerrain.hasSweptClearance(self.level(), self, prev, cur)) {
                    collisionDetected = true;
                    break;
                }
                prev = cur;

                simVy = (simVy - 0.08D) * 0.98D;
                simVx *= 0.91D;
                simVz *= 0.91D;
            }

            if (collisionDetected) {
                continue;
            }

            double minRequiredPeak = Math.max(startPos.y, targetPos.y) + 0.10D;
            if (maxY < minRequiredPeak) {
                continue;
            }

            bestScore = score;
            bestTraj = new LedgeJumpTrajectory(new Vec3(normX * vh0, vy0, normZ * vh0), T);
        }

        return bestTraj;
    }

    static boolean touchesHazard(GoombaEntity self, AABB body) {
        return GoombaTerrain.touchesAvoided(self.level(), body);
    }

    static BlockPos findGroundStagingPos(GoombaEntity self, LivingEntity target) {
        BlockPos targetPos = target.blockPosition();
        int targetY = targetPos.getY();
        int minY = Math.max(self.level().getMinBuildHeight(), self.blockPosition().getY() - 6);

        GoombaEntity base = self.findSiegeBase(target);
        if (base != null && base != self) return base.blockPosition();

        // 1. Open-air ground adjacent to the platform ledge (never water/hazards)
        BlockPos bestOpenGround = null;
        double bestScore = Double.MAX_VALUE;
        BlockPos.MutableBlockPos check = new BlockPos.MutableBlockPos();

        for (int r = 1; r <= 22; r++) {
            boolean foundLedgeAtThisRadius = false;
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.abs(dx) != r && Math.abs(dz) != r) {
                        continue;
                    }
                    int colX = targetPos.getX() + dx;
                    int colZ = targetPos.getZ() + dz;

                    for (int y = targetY; y >= minY; y--) {
                        check.set(colX, y, colZ);
                        double topY = GoombaTerrain.supportTopY(self.level(), check);
                        if (Double.isFinite(topY)) {
                            int standY = (int) Math.floor(topY + 0.05D);
                            BlockPos standPos = new BlockPos(colX, standY, colZ);
                            if (topY < target.getY() - 0.5D && Double.isFinite(GoombaTerrain.findStandSurfaceY(self.level(), colX, standY, colZ, self))) {
                                if (GoombaTerrain.hasVerticalClearanceFromY(self.level(), colX, topY, targetY + 1, colZ, 0.35D)) {
                                    if (self.siegeAttemptPhase == 1 && self.failedStagingPos != null
                                            && standPos.distSqr(self.failedStagingPos) < 16.0D) {
                                        break;
                                    }
                                    boolean nearLedge = isAdjacentToPlatformLedge(self, standPos, targetY);
                                    double distToPlayerSq = (dx * dx) + (dz * dz);
                                    double tieBreaker = (Math.atan2(dz, dx) + Math.PI) * 0.05D;
                                    double score = distToPlayerSq + (nearLedge ? 0.0D : 400.0D) + tieBreaker;
                                    if (score < bestScore) {
                                        bestScore = score;
                                        bestOpenGround = standPos;
                                        if (nearLedge) {
                                            foundLedgeAtThisRadius = true;
                                        }
                                    }
                                }
                            }
                            break;
                        }
                    }
                }
            }
            if (bestOpenGround != null && foundLedgeAtThisRadius) {
                return bestOpenGround;
            }
        }

        if (bestOpenGround != null) {
            return bestOpenGround;
        }

        // 2. Cave / low-ceiling / overhang fallback: skip downward through roof blocks at targetY before finding the floor.
        BlockPos bestCaveGround = null;
        double bestCaveScore = Double.MAX_VALUE;
        int maxClearanceFound = 0;

        for (int dx = -8; dx <= 8; dx++) {
            for (int dz = -8; dz <= 8; dz++) {
                int colX = targetPos.getX() + dx;
                int colZ = targetPos.getZ() + dz;
                int y = targetY - 1;
                // Descend past any roof/overhang blocks to find open cave air
                while (y >= minY && !isClear(self, check.set(colX, y, colZ))) {
                    y--;
                }
                // Now descend through air to find the cave floor
                for (; y >= minY; y--) {
                    check.set(colX, y, colZ);
                    double topY = GoombaTerrain.supportTopY(self.level(), check);
                    if (Double.isFinite(topY)) {
                        int standY = (int) Math.floor(topY + 0.05D);
                        BlockPos standPos = new BlockPos(colX, standY, colZ);
                        if (topY < target.getY() - 0.5D
                                && Double.isFinite(GoombaTerrain.findStandSurfaceY(self.level(), colX, standY, colZ, self))) {
                            if (self.siegeAttemptPhase == 1 && self.failedStagingPos != null
                                    && standPos.distSqr(self.failedStagingPos) < 16.0D) {
                                break;
                            }
                            int clearance = getColumnClearanceHeight(self, standPos, targetY + 1);
                            boolean nearLedge = isAdjacentToPlatformLedge(self, standPos, targetY);
                            double distSq = self.distanceToSqr(colX + 0.5D, topY, colZ + 0.5D);
                            double score = distSq + (nearLedge ? 0.0D : 200.0D);
                            if (clearance > maxClearanceFound || (clearance == maxClearanceFound && score < bestCaveScore)) {
                                maxClearanceFound = clearance;
                                bestCaveScore = score;
                                bestCaveGround = standPos;
                            }
                        }
                        break;
                    }
                }
            }
        }

        return bestCaveGround != null ? bestCaveGround : self.blockPosition();
    }

    static boolean isAdjacentToPlatformLedge(GoombaEntity self, BlockPos standPos, int playerY) {
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                if (dx == 0 && dz == 0) continue;
                for (int dy = -2; dy <= 2; dy++) {
                    BlockPos candidate = new BlockPos(standPos.getX() + dx, playerY + dy, standPos.getZ() + dz);
                    if (candidate.getY() > standPos.getY() && self.isWalkableLedge(candidate)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    static boolean hasVerticalClearance(GoombaEntity self, BlockPos groundPos, int targetY) {
        return GoombaTerrain.hasVerticalClearanceFromY(
                self.level(), groundPos.getX(), groundPos.getY(), targetY, groundPos.getZ(), 0.35D);
    }

    static int getColumnClearanceHeight(GoombaEntity self, BlockPos groundPos, int maxY) {
        int count = 0;
        BlockPos.MutableBlockPos check = new BlockPos.MutableBlockPos();
        for (int y = groundPos.getY(); y <= maxY; y++) {
            check.set(groundPos.getX(), y, groundPos.getZ());
            if (!isClear(self, check)) {
                break;
            }
            count++;
        }
        return count;
    }

    static boolean isClear(GoombaEntity self, BlockPos pos) {
        BlockState state = self.level().getBlockState(pos);
        return !GoombaTerrain.isAvoidedForGoomba(state) && state.getCollisionShape(self.level(), pos).isEmpty();
    }
}
