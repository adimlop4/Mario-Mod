package net.mario.mario_overworld.powerup;

import net.mario.mario_overworld.registry.ModItems;
import net.minecraft.world.item.ItemStack;

/**
 * Catalogue des types de Power-Ups Mario persistants (costumes/formes)
 * gérant le système de réserve et d'échange façon New Super Mario Bros 2 !
 */
public enum MarioPowerUpType {
    NONE("none"),
    SUPER_MUSHROOM("super_mushroom"),
    BLUE_MUSHROOM("blue_mushroom"),
    FIRE_FLOWER("fire_flower"),
    ICE_FLOWER("ice_flower"),
    SUPER_LEAF("super_leaf"),
    TANOOKI("tanooki"),
    PENGUIN_SUIT("penguin_suit"),
    PROPELLER_MUSHROOM("propeller_mushroom"),
    BOOMERANG_FLOWER("boomerang_flower"),
    CAT_BELL("cat_bell");

    private final String id;

    MarioPowerUpType(String id) {
        this.id = id;
    }

    public String getId() {
        return this.id;
    }

    public static MarioPowerUpType fromId(String id) {
        if (id == null) return NONE;
        for (MarioPowerUpType type : values()) {
            if (type.id.equalsIgnoreCase(id.trim())) {
                return type;
            }
        }
        return NONE;
    }

    /**
     * Crée l'ItemStack correspondant pour restituer le power-up dans l'inventaire du joueur.
     */
    public ItemStack createItemStack() {
        return switch (this) {
            case SUPER_MUSHROOM -> new ItemStack(ModItems.SUPER_MUSHROOM.get());
            case BLUE_MUSHROOM -> new ItemStack(ModItems.BLUE_MUSHROOM.get());
            case FIRE_FLOWER -> new ItemStack(ModItems.FIRE_FLOWER.get());
            case ICE_FLOWER -> new ItemStack(ModItems.ICE_FLOWER.get());
            default -> ItemStack.EMPTY;
        };
    }

    public boolean isActive() {
        return this != NONE;
    }
}
