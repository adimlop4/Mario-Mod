package net.mario.mario_overworld.item;

/**
 * Champignon 1-Up (Champignon Vert Mario) propulsé par GeckoLib 4.
 * Fait partie intégrante de la famille {@link MarioMushroomItem}.
 * - Dans l'inventaire (GUI) et en main : sprite 2D (textures/item/one_up_mushroom.png).
 * - Jeté dans le monde : modèle 3D animé (textures/item/one_up_mushroom_3d.png).
 * - Utilisé ou ramassé : donne +1 Vie permanente (Totem Mario) + soin de 6 cœurs !
 */
public class MarioOneUpItem extends MarioMushroomItem {
    public MarioOneUpItem(Properties properties) {
        super(MushroomType.ONE_UP, properties);
    }
}
