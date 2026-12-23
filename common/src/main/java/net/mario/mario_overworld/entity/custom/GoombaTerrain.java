package net.mario.mario_overworld.entity.custom;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChainBlock;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Shared terrain geometry and hazard queries for Goomba pathing, staging, towers, landings, and rescue.
 */
final class GoombaTerrain {
    private GoombaTerrain() {}

    static boolean isLethalHazard(BlockState state) {
        if (state == null) return false;
        if (!state.getFluidState().isEmpty() && state.getFluidState().is(FluidTags.LAVA)) {
            return true;
        }
        return state.is(Blocks.LAVA)
                || state.is(Blocks.FIRE)
                || state.is(Blocks.SOUL_FIRE)
                || state.is(Blocks.CAMPFIRE)
                || state.is(Blocks.SOUL_CAMPFIRE)
                || state.is(Blocks.CACTUS)
                || state.is(Blocks.SWEET_BERRY_BUSH)
                || state.is(Blocks.POWDER_SNOW)
                || state.is(Blocks.MAGMA_BLOCK)
                || state.is(Blocks.WITHER_ROSE)
                || state.is(Blocks.POINTED_DRIPSTONE)
                || state.is(Blocks.COBWEB);
    }

    static boolean isAvoidedForGoomba(BlockState state) {
        if (state == null) return false;
        if (!state.getFluidState().isEmpty()) {
            return true;
        }
        return isLethalHazard(state);
    }

    static boolean touchesAvoided(Level level, AABB body) {
        int minX = Mth.floor(body.minX);
        int minY = Mth.floor(body.minY);
        int minZ = Mth.floor(body.minZ);
        int maxX = Mth.floor(body.maxX);
        int maxY = Mth.floor(body.maxY);
        int maxZ = Mth.floor(body.maxZ);
        BlockPos.MutableBlockPos cell = new BlockPos.MutableBlockPos();
        for (int x = minX; x <= maxX; x++) {
            for (int y = minY; y <= maxY; y++) {
                for (int z = minZ; z <= maxZ; z++) {
                    cell.set(x, y, z);
                    if (isAvoidedForGoomba(level.getBlockState(cell))) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    static boolean isNonWalkablePostOrThinBlock(BlockState state) {
        Block block = state.getBlock();
        if (block instanceof FenceBlock || block instanceof WallBlock
                || block instanceof IronBarsBlock || block instanceof ChainBlock) {
            return true;
        }
        if (block instanceof FenceGateBlock && !state.getValue(FenceGateBlock.OPEN)) {
            return true;
        }
        return block instanceof TrapDoorBlock && state.getValue(TrapDoorBlock.OPEN);
    }

    /**
     * Returns the absolute Y surface of a walkable supporting block at {@code pos},
     * or {@link Double#NaN} if the block cannot safely support a Goomba.
     */
    static double supportTopY(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (isAvoidedForGoomba(state) || isNonWalkablePostOrThinBlock(state)) {
            return Double.NaN;
        }
        VoxelShape shape = state.getCollisionShape(level, pos);
        if (shape.isEmpty()) {
            return Double.NaN;
        }
        double maxY = shape.max(Direction.Axis.Y);
        if (maxY > 1.01D || maxY <= 0.01D) {
            return Double.NaN;
        }
        // Require actual support across a centered pad (rejects open trapdoors, panes, thin edge lips).
        double center = shape.max(Direction.Axis.Y, 0.5D, 0.5D);
        double p1 = shape.max(Direction.Axis.Y, 0.35D, 0.5D);
        double p2 = shape.max(Direction.Axis.Y, 0.65D, 0.5D);
        double p3 = shape.max(Direction.Axis.Y, 0.5D, 0.35D);
        double p4 = shape.max(Direction.Axis.Y, 0.5D, 0.65D);
        double padTop = Math.max(center, Math.max(Math.max(p1, p2), Math.max(p3, p4)));
        if (Double.isInfinite(padTop) || Double.isNaN(padTop) || padTop <= 0.01D) {
            return Double.NaN;
        }
        if (state.getBlock() instanceof StairBlock) {
            // For stairs of all 4 facings, report the full top surface if supported anywhere on the pad.
            return pos.getY() + maxY;
        }
        if (center <= 0.01D && (p1 <= 0.01D || p2 <= 0.01D || p3 <= 0.01D || p4 <= 0.01D)) {
            return Double.NaN;
        }
        return pos.getY() + center;
    }

    /**
     * Finds a valid standing Y surface for {@code mob} centered at (x+0.5, z+0.5) near {@code approxFeetY}.
     * Handles full blocks, slabs, stairs (all 4 facings), dirt paths, farmland, carpets, soul sand, snow layers.
     */
    static double findStandSurfaceY(Level level, int x, int approxFeetY, int z, GoombaEntity mob) {
        BlockPos.MutableBlockPos candidate = new BlockPos.MutableBlockPos(x, approxFeetY, z);
        for (int dy = 0; dy >= -1; dy--) {
            candidate.set(x, approxFeetY + dy, z);
            double topY = supportTopY(level, candidate);
            if (!Double.isFinite(topY)) continue;
            // Ensure no hazard immediately above support
            BlockState above = level.getBlockState(candidate.set(x, Mth.floor(topY + 0.05D), z));
            if (isAvoidedForGoomba(above)) continue;
            Vec3 spot = new Vec3(x + 0.5D, topY, z + 0.5D);
            AABB body = mob.getBoundingBox().move(spot.subtract(mob.position())).deflate(1.0E-5D);
            if (level.noCollision(mob, body) && !touchesAvoided(level, body)) {
                return topY;
            }
        }
        return Double.NaN;
    }

    /**
     * Checks vertical column clearance starting from actual feet Y (+0.05), so non-full floors
     * (dirt paths, farmland, bottom slabs, carpets, stairs, soul sand) never self-collide.
     */
    static boolean hasVerticalClearanceFromY(Level level, int x, double startY, double endY, int z, double halfW) {
        int minBx = Mth.floor(x + 0.5D - halfW + 0.02D);
        int maxBx = Mth.floor(x + 0.5D + halfW - 0.02D);
        int minBz = Mth.floor(z + 0.5D - halfW + 0.02D);
        int maxBz = Mth.floor(z + 0.5D + halfW - 0.02D);
        int y0 = Mth.floor(startY + 0.05D);
        int y1 = Mth.floor(endY);
        AABB box = new AABB(x + 0.5D - halfW, startY + 0.05D, z + 0.5D - halfW,
                x + 0.5D + halfW, Math.max(startY + 1.0D, endY), z + 0.5D + halfW).deflate(1.0E-4D);
        if (!level.noCollision(null, box)) {
            return false;
        }
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int bx = minBx; bx <= maxBx; bx++) {
            for (int bz = minBz; bz <= maxBz; bz++) {
                for (int y = y0; y <= y1; y++) {
                    m.set(bx, y, bz);
                    if (isAvoidedForGoomba(level.getBlockState(m))) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    /**
     * Substepped swept AABB + hazard/water check between {@code from} and {@code to} (step <= 0.25 blocks),
     * preventing jump arcs from tunneling through fences, glass panes, or thin trapdoors.
     */
    static boolean hasSweptClearance(Level level, GoombaEntity mob, Vec3 from, Vec3 to) {
        Vec3 delta = to.subtract(from);
        double dist = delta.length();
        int steps = Math.max(1, (int) Math.ceil(dist / 0.25D));
        AABB baseBox = mob.getBoundingBox().move(from.subtract(mob.position())).deflate(1.0E-5D);
        for (int i = 1; i <= steps; i++) {
            double t = i / (double) steps;
            AABB stepBox = baseBox.move(delta.x * t, delta.y * t, delta.z * t);
            if (!level.noCollision(mob, stepBox) || touchesAvoided(level, stepBox)) {
                return false;
            }
        }
        return true;
    }
}
