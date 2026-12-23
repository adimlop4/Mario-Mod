package net.mario.mario_overworld.entity.custom;

import net.minecraft.core.BlockPos;

/** Short-lived memory belonging to a single Goomba. */
final class GoombaBrain {
    private BlockPos failedGoal;
    private BlockPos lastSuccessGoal;
    private int retryAt, regroupUntil, successThrottleUntil;
    private final int role;

    GoombaBrain(int id) { role = Math.floorMod(id, 3); }

    void hesitate(int now) { regroupUntil = now + 8 + role * 3; }

    boolean regrouping(int now) { return now < regroupUntil; }

    boolean waiting(int now, BlockPos goal) {
        if (now < retryAt && goal.equals(failedGoal)) return true;
        return now < successThrottleUntil && goal.equals(lastSuccessGoal);
    }

    void remember(int now, BlockPos goal, boolean found) {
        if (found) {
            failedGoal = null;
            lastSuccessGoal = goal.immutable();
            successThrottleUntil = now + 5 + role;
        } else {
            lastSuccessGoal = null;
            failedGoal = goal.immutable();
            retryAt = now + 6 + role;
        }
    }
}
