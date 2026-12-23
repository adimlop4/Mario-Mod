package net.mario.mario_overworld.client.render;

import software.bernie.geckolib.util.RenderUtils;

/**
 * Contexte Thread-Safe permettant à chaque pièce / power-up jeté au sol ou dans les airs (ItemEntity)
 * d'avoir sa propre instance d'animation GeckoLib et son propre temps ("tick") totalement indépendant
 * afin que les pièces au sol ne se synchronisent jamais entre elles !
 */
public final class CoinRenderContext {
    private static final ThreadLocal<Long> CURRENT_INSTANCE_ID = ThreadLocal.withInitial(() -> -1L);
    private static final ThreadLocal<Boolean> CURRENT_IN_AIR = ThreadLocal.withInitial(() -> false);
    private static final ThreadLocal<Double> CURRENT_ENTITY_TICK = ThreadLocal.withInitial(() -> -1.0D);

    private CoinRenderContext() {
    }

    public static void beginEntityRender(int entityId, boolean inAir, double entityTick) {
        CURRENT_INSTANCE_ID.set((long) entityId);
        CURRENT_IN_AIR.set(inAir);
        CURRENT_ENTITY_TICK.set(entityTick);
    }

    public static void endEntityRender() {
        CURRENT_INSTANCE_ID.set(-1L);
        CURRENT_IN_AIR.set(false);
        CURRENT_ENTITY_TICK.set(-1.0D);
    }

    public static long getCurrentInstanceId() {
        return CURRENT_INSTANCE_ID.get();
    }

    public static boolean isCurrentCoinInAir() {
        return CURRENT_IN_AIR.get();
    }

    public static double getCurrentEntityTick() {
        double tick = CURRENT_ENTITY_TICK.get();
        return tick >= 0.0D ? tick : RenderUtils.getCurrentTick();
    }
}
