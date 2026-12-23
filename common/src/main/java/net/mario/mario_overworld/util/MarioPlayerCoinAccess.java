package net.mario.mario_overworld.util;

/**
 * Interface implémentée par PlayerMixin pour stocker les pièces et les vies 1-Up
 * directement sur l'instance du joueur propre à chaque monde / serveur.
 */
public interface MarioPlayerCoinAccess {
    int mario_overworld$getCoins();

    void mario_overworld$setCoins(int coins);

    int mario_overworld$getLives();

    void mario_overworld$setLives(int lives);

    int mario_overworld$getOneUpProgress();

    void mario_overworld$setOneUpProgress(int progress);

    default boolean mario_overworld$isGroundPounding() {
        return false;
    }

    default void mario_overworld$resetGroundPoundPeakY(double y) {
    }

    default double mario_overworld$getPrevY() {
        return 0.0D;
    }

    default int mario_overworld$getStompGraceTicks() {
        return 0;
    }

    default void mario_overworld$setStompGraceTicks(int ticks) {
    }
}
