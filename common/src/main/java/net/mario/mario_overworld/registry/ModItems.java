package net.mario.mario_overworld.registry;

import dev.architectury.registry.registries.DeferredRegister;
import dev.architectury.registry.registries.RegistrySupplier;
import net.mario.mario_overworld.Mario_overworld;
import net.mario.mario_overworld.data.MobCatalogLoader;
import net.mario.mario_overworld.data.MobDefinition;
import net.mario.mario_overworld.entity.custom.DataDrivenMarioEntity;
import net.mario.mario_overworld.item.MarioCoinItem;
import net.mario.mario_overworld.item.MarioFlowerItem;
import net.mario.mario_overworld.item.MarioMushroomItem;
import net.mario.mario_overworld.item.MarioOneUpItem;
import net.mario.mario_overworld.item.MarioSpawnEggItem;
import net.mario.mario_overworld.item.MarioStarItem;
import net.mario.mario_overworld.item.KoopaShellItem;
import net.mario.mario_overworld.item.PiranhaSeedItem;
import net.mario.mario_overworld.item.PottedPiranhaItem;
import net.mario.mario_overworld.item.WalkPhoneItem;
import net.mario.mario_overworld.powerup.MarioPowerUpType;
import net.mario.mario_overworld.powerup.PlayerPowerUpData;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Equipable;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Registre d'items : inclut les Pièces 3D (Dorée, Rouge, Bleue) et génère automatiquement les Spawn Eggs.
 */
public final class ModItems {
    public static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(Mario_overworld.MOD_ID, Registries.ITEM);

    // =========================================================================
    // PIÈCES MARIO 3D (Dorée = 1, Rouge = 2, Bleue = 5)
    // =========================================================================
    public static final RegistrySupplier<MarioCoinItem> COIN = registerItem(
            "coin",
            () -> new MarioCoinItem("coin", 1, defaultProperties())
    );

    public static final RegistrySupplier<MarioCoinItem> RED_COIN = registerItem(
            "red_coin",
            () -> new MarioCoinItem("red_coin", 2, defaultProperties())
    );

    public static final RegistrySupplier<MarioCoinItem> BLUE_COIN = registerItem(
            "blue_coin",
            () -> new MarioCoinItem("blue_coin", 5, defaultProperties())
    );

    // =========================================================================
    // CHAMPIGNONS MARIO 3D & POWER-UPS
    // =========================================================================
    public static final RegistrySupplier<MarioMushroomItem> SUPER_MUSHROOM = registerItem(
            "super_mushroom",
            () -> new MarioMushroomItem(MarioMushroomItem.MushroomType.SUPER, defaultProperties())
    );

    public static final RegistrySupplier<MarioOneUpItem> ONE_UP_MUSHROOM = registerItem(
            "one_up_mushroom",
            () -> new MarioOneUpItem(defaultProperties())
    );

    public static final RegistrySupplier<MarioMushroomItem> BLUE_MUSHROOM = registerItem(
            "blue_mushroom",
            () -> new MarioMushroomItem(MarioMushroomItem.MushroomType.BLUE, defaultProperties())
    );

    public static final RegistrySupplier<MarioMushroomItem> GOLDEN_MUSHROOM = registerItem(
            "golden_mushroom",
            () -> new MarioMushroomItem(MarioMushroomItem.MushroomType.GOLDEN, defaultProperties())
    );

    public static final RegistrySupplier<MarioStarItem> SUPER_STAR = registerItem(
            "super_star",
            () -> new MarioStarItem(defaultProperties())
    );

    public static final RegistrySupplier<KoopaShellItem> KOOPA_SHELL = registerItem(
            "koopa_shell",
            () -> new KoopaShellItem(defaultProperties().stacksTo(16))
    );

    // =========================================================================
    // FLEURS POWER-UP (Feu & Glace - Option A)
    // =========================================================================
    public static final RegistrySupplier<MarioFlowerItem> FIRE_FLOWER = registerItem(
            "fire_flower",
            () -> new MarioFlowerItem(PlayerPowerUpData.PowerUpType.FIRE, MarioPowerUpType.FIRE_FLOWER, defaultProperties())
    );

    public static final RegistrySupplier<MarioFlowerItem> ICE_FLOWER = registerItem(
            "ice_flower",
            () -> new MarioFlowerItem(PlayerPowerUpData.PowerUpType.ICE, MarioPowerUpType.ICE_FLOWER, defaultProperties())
    );

    // =========================================================================
    // ITEMS GOOMBA (Nourriture, Distraction & Masque)
    // =========================================================================
    public static final RegistrySupplier<Item> DRIED_SHROOM = registerItem(
            "dried_shroom",
            () -> new Item(defaultProperties().food(new FoodProperties.Builder().nutrition(3).saturationMod(0.4F).build()))
    );

    public static final RegistrySupplier<Item> ROASTED_SHROOM = registerItem(
            "roasted_shroom",
            () -> new Item(defaultProperties().food(new FoodProperties.Builder().nutrition(6).saturationMod(0.8F).build()))
    );

    public static final RegistrySupplier<Item> GOOMNUT = registerItem(
            "goomnut",
            () -> new Item(defaultProperties().food(new FoodProperties.Builder().nutrition(2).saturationMod(0.3F).build()))
    );

    public static final RegistrySupplier<Item> GOOMBA_MASK = registerItem(
            "goomba_mask",
            () -> new GoombaMaskItem(defaultProperties().stacksTo(1))
    );

    public static final RegistrySupplier<PiranhaSeedItem> PIRANHA_SEED = registerItem(
            "piranha_seed",
            () -> new PiranhaSeedItem(defaultProperties().stacksTo(64))
    );

    public static final RegistrySupplier<PottedPiranhaItem> POTTED_PIRANHA_ITEM = registerItem(
            "potted_piranha_item",
            () -> new PottedPiranhaItem(defaultProperties().stacksTo(1))
    );

    public static final RegistrySupplier<net.mario.mario_overworld.item.CassetteItem> CASSETTE = registerItem(
            "cassette",
            () -> new net.mario.mario_overworld.item.CassetteItem(new Item.Properties().stacksTo(1))
    );

    public static final RegistrySupplier<WalkPhoneItem> WALKPHONE = registerItem(
            "walkphone",
            () -> new WalkPhoneItem(defaultProperties().stacksTo(1))
    );

    public static final RegistrySupplier<Item> SPIKE_BALL = registerItem(
            "spike_ball",
            () -> new Item(defaultProperties().stacksTo(16))
    );

    private static final class GoombaMaskItem extends Item implements Equipable {
        private GoombaMaskItem(Properties properties) {
            super(properties);
        }

        @Override
        public EquipmentSlot getEquipmentSlot() {
            return EquipmentSlot.HEAD;
        }

        @Override
        public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
            return this.swapWithEquipmentSlot(this, level, player, hand);
        }
    }

    private static final Map<String, RegistrySupplier<Item>> SPAWN_EGGS = new LinkedHashMap<>();

    private ModItems() {
    }

    public static <T extends Item> RegistrySupplier<T> registerItem(String name, Supplier<T> itemSupplier) {
        return ITEMS.register(name, itemSupplier);
    }

    public static Item.Properties defaultProperties() {
        return new Item.Properties().arch$tab(ModCreativeTabs.MAIN_TAB);
    }

    public static RegistrySupplier<Item> registerSpawnEgg(
            String eggId,
            RegistrySupplier<? extends EntityType<? extends Mob>> entityType,
            int primaryColor,
            int secondaryColor,
            boolean hand3d,
            boolean glowLayer,
            int dynamicLightLevel
    ) {
        return ITEMS.register(eggId, () -> new MarioSpawnEggItem(
                eggId,
                entityType,
                primaryColor,
                secondaryColor,
                hand3d,
                glowLayer,
                dynamicLightLevel,
                defaultProperties()
        ));
    }

    public static void register() {
        Map<String, RegistrySupplier<EntityType<DataDrivenMarioEntity>>> entities = ModEntities.getDataDrivenEntities();
        for (MobDefinition def : MobCatalogLoader.getDefinitions()) {
            String mobId = def.id.trim().toLowerCase(Locale.ROOT);
            RegistrySupplier<EntityType<DataDrivenMarioEntity>> entitySupplier = entities.get(mobId);

            if (entitySupplier != null && (def.spawn_egg == null || def.spawn_egg.enabled)) {
                int primary = def.spawn_egg != null ? def.spawn_egg.getPrimaryColorInt() : 0x8B4513;
                int secondary = def.spawn_egg != null ? def.spawn_egg.getSecondaryColorInt() : 0xF5DEB3;
                boolean hand3d = def.spawn_egg != null && def.spawn_egg.hand_3d;
                String eggId = mobId + "_spawn_egg";
                SPAWN_EGGS.put(eggId, registerSpawnEgg(
                        eggId,
                        entitySupplier,
                        primary,
                        secondary,
                        hand3d,
                        def.hasEmissiveLayer(),
                        def.dynamic_light_level
                ));
            }
        }

        ITEMS.register();
    }
}
