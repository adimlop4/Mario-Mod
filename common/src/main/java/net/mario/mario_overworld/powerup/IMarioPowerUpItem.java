package net.mario.mario_overworld.powerup;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * Interface pour tout Item de Power-Up Mario capable de transformer le joueur
 * et de restituer son ancien power-up dans son inventaire façon New Super Mario Bros 2 !
 */
public interface IMarioPowerUpItem {

    /**
     * Le type de power-up conféré par cet objet.
     */
    MarioPowerUpType getPowerUpType();

    /**
     * Applique les attributs / effets / apparences du power-up au joueur.
     */
    default void onApplied(Player player) {
    }

    /**
     * Retire les attributs / effets quand le power-up est remplacé ou perdu.
     */
    default void onRemoved(Player player) {
    }

    /**
     * Crée l'item à renvoyer dans l'inventaire lorsque ce power-up est remplacé par un nouveau.
     */
    default ItemStack createReserveStack() {
        return ItemStack.EMPTY;
    }
}
