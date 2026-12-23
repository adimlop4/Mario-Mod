package net.mario.mario_overworld.block;

import net.mario.mario_overworld.registry.ModItems;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * Contenu d'un Bloc ? ou d'un Bloc de Briques.
 * Il est tiré au sort UNE SEULE FOIS (à la génération du monde ou à la pose du bloc) et stocké
 * dans l'état du bloc : taper le bloc plusieurs fois ne relance jamais le tirage !
 */
public enum MarioBlockContent implements StringRepresentable {
    NONE("none"),
    COIN("coin"),
    COINS_2("coins_2"),
    COINS_3("coins_3"),
    COINS_10("coins_10"),
    SUPER_MUSHROOM("super_mushroom"),
    FIRE_FLOWER("fire_flower"),
    ICE_FLOWER("ice_flower"),
    ONE_UP("one_up"),
    BLUE_MUSHROOM("blue_mushroom"),
    GOLDEN_MUSHROOM("golden_mushroom"),
    STAR("star"),
    POW("pow");

    private record WeightedDrop(MarioBlockContent content, int weight) {
    }

    /**
     * Pool dynamique des Power-Ups de palier 2 (Fleurs, Mini Champignon, futurs Power-Ups...).
     * Pour ajouter un nouveau Power-Up aux boîtes à objets, il suffit d'ajouter une entrée ici :
     * le budget global de la catégorie reste constant afin de préserver les probabilités Mario
     * (Pièces, Super Champignon, 1-Up, Étoile, Champignon Doré, POW).
     */
    private static final List<WeightedDrop> TIER2_POWERUP_POOL = List.of(
            new WeightedDrop(FIRE_FLOWER, 10),
            new WeightedDrop(ICE_FLOWER, 10),
            new WeightedDrop(BLUE_MUSHROOM, 8)
    );

    private static final int TIER2_POOL_TOTAL_WEIGHT = TIER2_POWERUP_POOL.stream()
            .mapToInt(WeightedDrop::weight)
            .sum();

    private final String serializedName;

    MarioBlockContent(String serializedName) {
        this.serializedName = serializedName;
    }

    @Override
    public String getSerializedName() {
        return this.serializedName;
    }

    private static MarioBlockContent rollTier2PowerUp(RandomSource random) {
        int roll = random.nextInt(TIER2_POOL_TOTAL_WEIGHT);
        int acc = 0;
        for (WeightedDrop entry : TIER2_POWERUP_POOL) {
            acc += entry.weight();
            if (roll < acc) {
                return entry.content();
            }
        }
        return TIER2_POWERUP_POOL.get(0).content();
    }

    /**
     * Tirage pondéré du pool d'objets/power-ups selon les budgets Mario :
     * - Super Champignon : superWeight % (base principale)
     * - Pool Power-Ups Palier 2 (Fleur de Feu, Fleur de Glace, Mini Champi, ...) : tier2Weight %
     * - 1-Up : oneUpWeight %
     * - Super Étoile : starWeight %
     * - Champignon Doré : goldenWeight %
     * - Bloc POW : powWeight %
     */
    private static MarioBlockContent rollPowerUpPool(
            RandomSource random,
            int superWeight,
            int tier2Weight,
            int oneUpWeight,
            int starWeight,
            int goldenWeight,
            int powWeight
    ) {
        int total = superWeight + tier2Weight + oneUpWeight + starWeight + goldenWeight + powWeight;
        int roll = random.nextInt(total);
        int cursor = powWeight;
        if (roll < cursor) {
            return POW;
        }
        cursor += goldenWeight;
        if (roll < cursor) {
            return GOLDEN_MUSHROOM;
        }
        cursor += starWeight;
        if (roll < cursor) {
            return STAR;
        }
        cursor += oneUpWeight;
        if (roll < cursor) {
            return ONE_UP;
        }
        cursor += tier2Weight;
        if (roll < cursor) {
            return rollTier2PowerUp(random);
        }
        return SUPER_MUSHROOM;
    }

    /**
     * Bloc de Briques :
     * - 78 % : Vide (se brise au coup de tête / charge au sol)
     * - 18 % : 1 Pièce
     * - 2 % : Fontaine de 10 Pièces en cercle (jackpot de pièces)
     * - 2 % : Power-up secret (40 % Super Champi, 40 % Pool Palier 2, 10 % 1-Up, 5 % Étoile, 3 % Champi Doré, 2 % POW)
     */
    public static MarioBlockContent rollBrick(RandomSource random) {
        float roll = random.nextFloat();
        if (roll < 0.78F) {
            return NONE;
        }
        if (roll < 0.96F) {
            return COIN;
        }
        if (roll < 0.98F) {
            return COINS_10;
        }
        return rollPowerUpPool(random, 40, 40, 10, 5, 3, 2);
    }

    /**
     * Bloc ? (Boîte à objets) - Équilibrage authentique Mario :
     * - 65 % : Pièces
     *     - 70 % : 1 Pièce (~45.5 % total)
     *     - 20 % : 2 Pièces (~13.0 % total)
     *     - 10 % : 3 Pièces (~6.5 % total)
     * - 35 % : Objets & Power-ups (budgets fixes préservés à chaque ajout de Power-Up)
     *     - 38 % : Super Champignon (~13.3 % total)
     *     - 44 % : Pool Palier 2 (Fleur de Feu, Fleur de Glace, Mini Champignon, etc. ~15.4 % total)
     *     - 8 % : 1-Up vert (~2.8 % total)
     *     - 5 % : Super Étoile (~1.75 % total)
     *     - 3 % : Champignon Doré (~1.05 % total)
     *     - 2 % : Bloc POW (~0.70 % total)
     */
    public static MarioBlockContent rollQuestion(RandomSource random) {
        float roll = random.nextFloat();

        // 65 % Pièces
        if (roll < 0.65F) {
            float coinRoll = random.nextFloat();
            if (coinRoll < 0.70F) {
                return COIN;
            }
            if (coinRoll < 0.90F) {
                return COINS_2;
            }
            return COINS_3;
        }

        // 35 % Power-ups & objets spéciaux
        return rollPowerUpPool(random, 38, 44, 8, 5, 3, 2);
    }

    /**
     * Liste des items à faire jaillir du bloc (une entité par pièce pour l'effet fontaine).
     */
    public List<ItemStack> createDrops() {
        List<ItemStack> drops = new ArrayList<>();
        switch (this) {
            case COIN -> drops.add(new ItemStack(ModItems.COIN.get()));
            case COINS_2 -> addCoins(drops, 2);
            case COINS_3 -> addCoins(drops, 3);
            case COINS_10 -> addCoins(drops, 10);
            case SUPER_MUSHROOM -> drops.add(new ItemStack(ModItems.SUPER_MUSHROOM.get()));
            case FIRE_FLOWER -> drops.add(new ItemStack(ModItems.FIRE_FLOWER.get()));
            case ICE_FLOWER -> drops.add(new ItemStack(ModItems.ICE_FLOWER.get()));
            case ONE_UP -> drops.add(new ItemStack(ModItems.ONE_UP_MUSHROOM.get()));
            case BLUE_MUSHROOM -> drops.add(new ItemStack(ModItems.BLUE_MUSHROOM.get()));
            case GOLDEN_MUSHROOM -> drops.add(new ItemStack(ModItems.GOLDEN_MUSHROOM.get()));
            case STAR -> drops.add(new ItemStack(ModItems.SUPER_STAR.get()));
            case POW -> drops.add(new ItemStack(net.mario.mario_overworld.registry.ModBlocks.POW_BLOCK.get()));
            default -> {
            }
        }
        return drops;
    }

    private static void addCoins(List<ItemStack> drops, int count) {
        for (int i = 0; i < count; i++) {
            drops.add(new ItemStack(ModItems.COIN.get()));
        }
    }
}
