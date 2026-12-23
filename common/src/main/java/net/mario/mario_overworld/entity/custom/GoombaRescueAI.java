package net.mario.mario_overworld.entity.custom;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import net.mario.mario_overworld.entity.custom.GoombaEntity.PlatformEdge;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

final class GoombaRescueAI {
    private GoombaRescueAI() {}

    record DescentLane(Vec3 pos, double groundY) {}

    // Select a clear, hazard-free vertical lane alongside the tower, expanding for wide riders.
    static Vec3 descentAxis(GoombaEntity rider, GoombaEntity base) {
        DescentLane lane = findDescentLane(rider, base, 0.0D);
        return lane.pos();
    }

    static DescentLane findDescentLane(GoombaEntity rider, GoombaEntity base, double extraRadius) {
        Vec3 origin = base.position();
        double columnHeight = Math.max(0.0D, rider.getY() - origin.y);
        AABB baseColumn = rider.getBoundingBox().move(origin.subtract(rider.position()))
                .expandTowards(0, columnHeight, 0).deflate(1.0E-5D);
        double originGround = GoombaTerrain.findStandSurfaceY(rider.level(), Mth.floor(origin.x), Mth.floor(origin.y + 0.1D), Mth.floor(origin.z), rider);
        if (rider.level().noCollision(null, baseColumn)
                && !GoombaTerrain.touchesAvoided(rider.level(), baseColumn)
                && Double.isFinite(originGround)) {
            return new DescentLane(new Vec3(origin.x, originGround, origin.z), originGround);
        }

        double maxRadius = Math.max(0.75D, (rider.getBbWidth() - base.getBbWidth()) * 0.5D + 0.50D) + extraRadius;
        List<Vec3> offsets = new ArrayList<>();
        int steps = Math.max(3, (int) Math.ceil(maxRadius / 0.22D));
        for (int ix = -steps; ix <= steps; ix++) {
            for (int iz = -steps; iz <= steps; iz++) {
                if (ix == 0 && iz == 0) continue;
                double ox = ix * 0.22D;
                double oz = iz * 0.22D;
                if (ox * ox + oz * oz <= maxRadius * maxRadius) {
                    offsets.add(new Vec3(ox, 0.0D, oz));
                }
            }
        }
        offsets.sort(Comparator.comparingDouble(Vec3::lengthSqr));

        for (Vec3 offset : offsets) {
            Vec3 exit = origin.add(offset);
            AABB lane = baseColumn.move(offset);
            if (!rider.level().noCollision(null, lane) || GoombaTerrain.touchesAvoided(rider.level(), lane)) {
                continue;
            }
            double groundY = GoombaTerrain.findStandSurfaceY(
                    rider.level(), Mth.floor(exit.x), Mth.floor(origin.y + 0.1D), Mth.floor(exit.z), rider);
            if (Double.isFinite(groundY)) {
                return new DescentLane(new Vec3(exit.x, groundY, exit.z), groundY);
            }
        }
        double fallbackGround = Double.isFinite(originGround) ? originGround : origin.y;
        return new DescentLane(new Vec3(origin.x, fallbackGround, origin.z), fallbackGround);
    }

    static PlatformEdge findNearestPlatformEdge(GoombaEntity self, BlockPos origin) {
        PlatformEdge bestEdge = null;
        double bestDistSq = Double.MAX_VALUE;

        for (int r = 1; r <= 32; r++) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.abs(dx) != r && Math.abs(dz) != r) continue;
                    BlockPos check = origin.offset(dx, 0, dz);
                    if (GoombaTowerAI.isClear(self, check) && GoombaTowerAI.isClear(self, check.below())
                            && GoombaTowerAI.isClear(self, check.above())) {
                        for (Direction dir : Direction.Plane.HORIZONTAL) {
                            BlockPos neighbor = check.relative(dir);
                            double dSq = origin.distSqr(neighbor);
                            if (dSq < bestDistSq && self.isWalkableLedge(neighbor)) {
                                bestDistSq = dSq;
                                bestEdge = new PlatformEdge(neighbor, check);
                            }
                        }
                    }
                }
            }
            if (bestEdge != null && bestDistSq <= r * r) {
                return bestEdge;
            }
        }
        return bestEdge;
    }

    static BlockPos findRescueStagingPosBelow(GoombaEntity self) {
        BlockPos myPos = self.blockPosition();
        int myY = myPos.getY();
        int minY = Math.max(self.level().getMinBuildHeight(), myY - 24);
        BlockPos.MutableBlockPos check = new BlockPos.MutableBlockPos();

        // 1. Direct spot at the foot of the nearest platform edge (dry & hazard-free)
        PlatformEdge edge = self.findNearestPlatformEdge(myPos);
        if (edge != null) {
            for (int y = myY - 1; y >= minY; y--) {
                check.set(edge.dropPos.getX(), y, edge.dropPos.getZ());
                double topY = GoombaTerrain.supportTopY(self.level(), check);
                if (Double.isFinite(topY)) {
                    int standY = (int) Math.floor(topY + 0.05D);
                    BlockPos standPos = new BlockPos(edge.dropPos.getX(), standY, edge.dropPos.getZ());
                    if (myY - topY >= GoombaEntity.SAFE_GOOMBA_DROP_HEIGHT
                            && Double.isFinite(GoombaTerrain.findStandSurfaceY(self.level(), standPos.getX(), standY, standPos.getZ(), self))
                            && GoombaTerrain.hasVerticalClearanceFromY(self.level(), standPos.getX(), topY, myY + 2, standPos.getZ(), 0.35D)) {
                        return standPos;
                    }
                    break;
                }
            }
        }

        // 2. Expanded concentric scan up to 24 blocks
        BlockPos bestSpot = null;
        double bestDistSq = Double.MAX_VALUE;

        for (int r = 1; r <= 24; r++) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.abs(dx) != r && Math.abs(dz) != r) {
                        continue;
                    }
                    int colX = myPos.getX() + dx;
                    int colZ = myPos.getZ() + dz;

                    for (int y = myY - 1; y >= minY; y--) {
                        check.set(colX, y, colZ);
                        double topY = GoombaTerrain.supportTopY(self.level(), check);
                        if (Double.isFinite(topY)) {
                            int standY = (int) Math.floor(topY + 0.05D);
                            if (myY - topY >= GoombaEntity.SAFE_GOOMBA_DROP_HEIGHT
                                    && Double.isFinite(GoombaTerrain.findStandSurfaceY(self.level(), colX, standY, colZ, self))) {
                                if (!GoombaTerrain.hasVerticalClearanceFromY(self.level(), colX, topY, myY + 2, colZ, 0.35D)) {
                                    break;
                                }

                                boolean atCliffBorder = false;
                                for (int nx = -1; nx <= 1 && !atCliffBorder; nx++) {
                                    for (int nz = -1; nz <= 1 && !atCliffBorder; nz++) {
                                        if (nx == 0 && nz == 0) continue;
                                        for (int wy = myY - 1; wy <= myY + 1; wy++) {
                                            BlockPos rim = new BlockPos(colX + nx, wy, colZ + nz);
                                            if (self.isWalkableLedge(rim)) {
                                                atCliffBorder = true;
                                                break;
                                            }
                                        }
                                    }
                                }
                                if (!atCliffBorder) {
                                    break;
                                }

                                double distSq = (dx * dx) + (dz * dz);
                                if (distSq < bestDistSq) {
                                    bestDistSq = distSq;
                                    bestSpot = new BlockPos(colX, standY, colZ);
                                }
                            }
                            break;
                        }
                    }
                }
            }
            if (bestSpot != null && bestDistSq <= (r + 1) * (r + 1)) {
                return bestSpot;
            }
        }
        return bestSpot;
    }

    static BlockPos findPlatformLedgeAdjacentTo(GoombaEntity self, Vec3 towerTop) {
        BlockPos feet = self.blockPosition();
        BlockPos bestPos = null;
        double bestDistSq = Double.MAX_VALUE;
        BlockPos topBlock = BlockPos.containing(towerTop);
        int platformY = feet.getY();

        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                for (int dy = -3; dy <= 3; dy++) {
                    BlockPos candidate = new BlockPos(topBlock.getX() + dx, platformY + dy, topBlock.getZ() + dz);
                    if (self.isWalkableLedge(candidate)) {
                        double dHoriz = (candidate.getX() + 0.5D - towerTop.x) * (candidate.getX() + 0.5D - towerTop.x)
                                + (candidate.getZ() + 0.5D - towerTop.z) * (candidate.getZ() + 0.5D - towerTop.z);
                        double score = dHoriz + dy * dy;
                        if (score < bestDistSq) {
                            bestDistSq = score;
                            bestPos = candidate;
                        }
                    }
                }
            }
        }
        return bestPos;
    }
}
