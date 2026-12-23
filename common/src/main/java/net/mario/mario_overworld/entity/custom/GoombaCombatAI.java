package net.mario.mario_overworld.entity.custom;

import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

final class GoombaCombatAI {
    private GoombaCombatAI() {}

    static void steerAroundDropToward(GoombaEntity self, double targetX, double targetY, double targetZ, double speedMod, double toX, double toZ) {
        if (!self.getNavigation().isInProgress() || self.getNavigation().isDone() || self.tickCount % 30 == 0) {
            self.moveGoombaNavigationTo(targetX, targetY, targetZ, speedMod);
        }

        double nodeDx = 0.0D;
        double nodeDz = 0.0D;
        boolean hasNodeDir = false;

        net.minecraft.world.level.pathfinder.Path path = self.getNavigation().getPath();
        if (path != null && !self.getNavigation().isDone()) {
            Vec3 nextPos = path.getNextEntityPos(self);
            if (self.distanceToSqr(nextPos.x, self.getY(), nextPos.z) < 0.30D
                    && path.getNextNodeIndex() + 1 < path.getNodeCount()) {
                path.advance();
                nextPos = path.getNextEntityPos(self);
            }
            nodeDx = nextPos.x - self.getX();
            nodeDz = nextPos.z - self.getZ();
            hasNodeDir = (nodeDx * nodeDx + nodeDz * nodeDz) > 0.001D;
            if (hasNodeDir && !self.isDangerousDropAhead(nodeDx, nodeDz, GoombaEntity.SAFE_GOOMBA_DROP_HEIGHT)) {
                self.getMoveControl().setWantedPosition(nextPos.x, nextPos.y, nextPos.z, speedMod);
                return;
            }
        }

        double safeX = 0.0D;
        double safeZ = 0.0D;
        boolean foundSafe = false;

        if (hasNodeDir) {
            double[][] orthCandidates = Math.abs(nodeDx) >= Math.abs(nodeDz)
                    ? new double[][]{{Math.signum(nodeDx), 0.0D}, {0.0D, Math.signum(nodeDz)}}
                    : new double[][]{{0.0D, Math.signum(nodeDz)}, {Math.signum(nodeDx), 0.0D}};
            for (double[] cand : orthCandidates) {
                if ((cand[0] != 0.0D || cand[1] != 0.0D)
                        && !self.isDangerousDropAhead(cand[0], cand[1], GoombaEntity.SAFE_GOOMBA_DROP_HEIGHT)) {
                    safeX = cand[0];
                    safeZ = cand[1];
                    foundSafe = true;
                    break;
                }
            }
        }

        if (!foundSafe) {
            double wantX = hasNodeDir ? nodeDx : toX;
            double wantZ = hasNodeDir ? nodeDz : toZ;
            if ((wantX * wantX + wantZ * wantZ) < 1.0E-6D) {
                self.getNavigation().stop();
                return;
            }
            double baseAngle = Math.atan2(wantZ, wantX);
            for (double deg : new double[]{35.0D, -35.0D, 65.0D, -65.0D, 90.0D, -90.0D, 120.0D, -120.0D, 150.0D, -150.0D}) {
                double angle = baseAngle + Math.toRadians(deg);
                double dirX = Math.cos(angle);
                double dirZ = Math.sin(angle);
                if (!self.isDangerousDropAhead(dirX, dirZ, GoombaEntity.SAFE_GOOMBA_DROP_HEIGHT)) {
                    safeX = dirX;
                    safeZ = dirZ;
                    foundSafe = true;
                    break;
                }
            }
        }

        if (foundSafe) {
            self.getMoveControl().setWantedPosition(
                    self.getX() + safeX * 0.85D,
                    self.getY(),
                    self.getZ() + safeZ * 0.85D,
                    speedMod
            );
            float moveYaw = (float) (Math.atan2(safeZ, safeX) * (180.0D / Math.PI)) - 90.0F;
            self.setYRot(moveYaw);
            self.yBodyRot = moveYaw;
            self.yHeadRot = moveYaw;
            if (self.onGround()) {
                self.setDeltaMovement(safeX * 0.14D, self.getDeltaMovement().y, safeZ * 0.14D);
            }
            return;
        }

        self.getNavigation().stop();
        self.setDeltaMovement(0.0D, self.getDeltaMovement().y, 0.0D);
    }

    static boolean isHazardousBlockOrFluid(BlockState state) {
        return GoombaTerrain.isAvoidedForGoomba(state);
    }
}
