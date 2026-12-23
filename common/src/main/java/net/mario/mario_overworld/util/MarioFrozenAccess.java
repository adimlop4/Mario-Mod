package net.mario.mario_overworld.util;

/**
 * Accès à l'état gelé (Glaçon - Ice Flower / Ice Piranha) sur LivingEntity via Mixin.
 */
public interface MarioFrozenAccess {
    int mario_overworld$getFrozenTicks();

    void mario_overworld$setFrozenTicks(int ticks);
}
