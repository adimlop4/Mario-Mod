package net.mario.mario_overworld.registry;

import dev.architectury.registry.level.biome.BiomeModifications;
import dev.architectury.registry.level.entity.EntityAttributeRegistry;
import dev.architectury.registry.level.entity.SpawnPlacementsRegistry;
import dev.architectury.registry.registries.DeferredRegister;
import dev.architectury.registry.registries.RegistrySupplier;
import net.mario.mario_overworld.Mario_overworld;
import net.mario.mario_overworld.data.MobCatalogLoader;
import net.mario.mario_overworld.data.MobDefinition;
import net.mario.mario_overworld.entity.custom.DataDrivenMarioEntity;
import net.mario.mario_overworld.entity.custom.HostileMarioEntity;
import net.mario.mario_overworld.entity.custom.GoombaEntity;
import net.mario.mario_overworld.entity.custom.PiranhaPlantEntity;
import net.mario.mario_overworld.entity.custom.ToadEntity;
import net.mario.mario_overworld.entity.projectile.FireballProjectileEntity;
import net.mario.mario_overworld.entity.projectile.IceballProjectileEntity;
import net.mario.mario_overworld.entity.projectile.KoopaShellEntity;
import net.mario.mario_overworld.entity.projectile.PiranhaPoisonCloudEntity;
import net.mario.mario_overworld.entity.projectile.SpikeBallProjectileEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.level.biome.MobSpawnSettings;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Registre d'entités 100 % automatisé via assets/mario_overworld/mobs.json.
 */
public final class ModEntities {
    public static final DeferredRegister<EntityType<?>> ENTITY_TYPES =
            DeferredRegister.create(Mario_overworld.MOD_ID, Registries.ENTITY_TYPE);

    public static final RegistrySupplier<EntityType<KoopaShellEntity>> KOOPA_SHELL = registerEntity(
            "koopa_shell",
            () -> EntityType.Builder.<KoopaShellEntity>of(KoopaShellEntity::new, MobCategory.MISC)
                    .sized(0.7F, 0.45F)
                    .clientTrackingRange(8)
                    .updateInterval(2)
    );

    public static final RegistrySupplier<EntityType<FireballProjectileEntity>> FIREBALL_PROJECTILE = registerEntity(
            "fireball_projectile",
            () -> EntityType.Builder.<FireballProjectileEntity>of(FireballProjectileEntity::new, MobCategory.MISC)
                    .sized(0.45F, 0.45F)
                    .clientTrackingRange(8)
                    .updateInterval(2)
    );

    public static final RegistrySupplier<EntityType<IceballProjectileEntity>> ICEBALL_PROJECTILE = registerEntity(
            "iceball_projectile",
            () -> EntityType.Builder.<IceballProjectileEntity>of(IceballProjectileEntity::new, MobCategory.MISC)
                    .sized(0.45F, 0.45F)
                    .clientTrackingRange(8)
                    .updateInterval(2)
    );

    public static final RegistrySupplier<EntityType<SpikeBallProjectileEntity>> SPIKE_BALL_PROJECTILE = registerEntity(
            "spike_ball_projectile",
            () -> EntityType.Builder.<SpikeBallProjectileEntity>of(SpikeBallProjectileEntity::new, MobCategory.MISC)
                    .sized(0.7F, 0.7F)
                    .clientTrackingRange(8)
                    .updateInterval(2)
    );

    public static final RegistrySupplier<EntityType<PiranhaPoisonCloudEntity>> PIRANHA_POISON_CLOUD = registerEntity(
            "piranha_poison_cloud",
            () -> EntityType.Builder.<PiranhaPoisonCloudEntity>of(PiranhaPoisonCloudEntity::new, MobCategory.MISC)
                    .sized(1.8F, 3.0F)
                    .clientTrackingRange(8)
                    .updateInterval(2)
    );

    private static final Map<String, RegistrySupplier<EntityType<DataDrivenMarioEntity>>> DATA_DRIVEN_ENTITIES =
            new LinkedHashMap<>();

    private ModEntities() {
    }

    public static <T extends Entity> RegistrySupplier<EntityType<T>> registerEntity(
            String name,
            Supplier<EntityType.Builder<T>> builderSupplier
    ) {
        return ENTITY_TYPES.register(name, () -> builderSupplier.get().build(Mario_overworld.id(name).toString()));
    }

    public static Map<String, RegistrySupplier<EntityType<DataDrivenMarioEntity>>> getDataDrivenEntities() {
        return Collections.unmodifiableMap(DATA_DRIVEN_ENTITIES);
    }

    public static void register() {
        List<MobDefinition> definitions = MobCatalogLoader.getDefinitions();

        // 1. On prépare tous les EntityTypes dans le DeferredRegister
        for (MobDefinition def : definitions) {
            String mobId = def.id.trim().toLowerCase(Locale.ROOT);
            MobCategory category = parseCategory(def.category);

            RegistrySupplier<EntityType<DataDrivenMarioEntity>> entitySupplier = registerEntity(
                    mobId,
                    () -> {
                        EntityType.Builder<DataDrivenMarioEntity> builder = EntityType.Builder.<DataDrivenMarioEntity>of(
                                (type, level) -> {
                                    if ("piranha_plant".equals(mobId)) {
                                        return new PiranhaPlantEntity(type, level, def);
                                    }
                                    if ("goomba".equals(mobId)) {
                                        return new GoombaEntity(type, level, def);
                                    }
                                    if ("toad".equals(mobId)) {
                                        return new ToadEntity(type, level, def);
                                    }
                                    if ("monster".equalsIgnoreCase(def.category)) {
                                        return new HostileMarioEntity(type, level, def);
                                    }
                                    return new DataDrivenMarioEntity(type, level, def);
                                },
                                category
                        ).sized(def.width, def.height);

                        if (def.fire_immune) {
                            builder.fireImmune();
                        }
                        return builder;
                    }
            );

            DATA_DRIVEN_ENTITIES.put(mobId, entitySupplier);
        }

        // 2. On enregistre le DeferredRegister (indispensable sur Fabric avant d'enregistrer les attributs !)
        ENTITY_TYPES.register();

        // 3. On enregistre les attributs (PV, vitesse, attaque...) une fois les EntityTypes enregistrés
        for (MobDefinition def : definitions) {
            String mobId = def.id.trim().toLowerCase(Locale.ROOT);
            RegistrySupplier<EntityType<DataDrivenMarioEntity>> entitySupplier = DATA_DRIVEN_ENTITIES.get(mobId);
            if (entitySupplier != null) {
                EntityAttributeRegistry.register(entitySupplier, () -> DataDrivenMarioEntity.createAttributesFromDefinition(def));
            }
        }

        // 4. Configuration du spawn naturel (ex: Boo en forêt la nuit / dans le brouillard)
        registerNaturalSpawns();
    }

    private static void registerNaturalSpawns() {
        RegistrySupplier<EntityType<DataDrivenMarioEntity>> goombaSupplier = DATA_DRIVEN_ENTITIES.get("goomba");
        if (goombaSupplier != null) {
            SpawnPlacementsRegistry.register(
                    goombaSupplier,
                    SpawnPlacements.Type.ON_GROUND,
                    Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                    GoombaEntity::canGoombaNaturalSpawn
            );

            BiomeModifications.addProperties(
                    ctx -> ctx.hasTag(BiomeTags.IS_OVERWORLD),
                    (ctx, mutable) -> mutable.getSpawnProperties().addSpawn(
                            MobCategory.MONSTER,
                            new MobSpawnSettings.SpawnerData(goombaSupplier.get(), 85, 1, 3)
                    )
            );
        }

        RegistrySupplier<EntityType<DataDrivenMarioEntity>> booSupplier = DATA_DRIVEN_ENTITIES.get("boo");
        if (booSupplier != null) {
            SpawnPlacementsRegistry.register(
                    booSupplier,
                    SpawnPlacements.Type.NO_RESTRICTIONS,
                    Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                    DataDrivenMarioEntity::canBooNaturalSpawn
            );

            BiomeModifications.addProperties(
                    ctx -> ctx.hasTag(BiomeTags.IS_FOREST)
                            || ctx.hasTag(BiomeTags.IS_TAIGA),
                    (ctx, mutable) -> mutable.getSpawnProperties().addSpawn(
                            MobCategory.MONSTER,
                            new MobSpawnSettings.SpawnerData(booSupplier.get(), 140, 1, 2)
                    )
            );
        }

        RegistrySupplier<EntityType<DataDrivenMarioEntity>> piranhaSupplier = DATA_DRIVEN_ENTITIES.get("piranha_plant");
        if (piranhaSupplier != null) {
            SpawnPlacementsRegistry.register(
                    piranhaSupplier,
                    SpawnPlacements.Type.ON_GROUND,
                    Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                    PiranhaPlantEntity::canPiranhaNaturalSpawn
            );

            BiomeModifications.addProperties(
                    ctx -> ctx.hasTag(BiomeTags.IS_OVERWORLD),
                    (ctx, mutable) -> mutable.getSpawnProperties().addSpawn(
                            MobCategory.MONSTER,
                            new MobSpawnSettings.SpawnerData(piranhaSupplier.get(), 45, 1, 2)
                    )
            );
        }
    }

    private static MobCategory parseCategory(String categoryName) {
        if (categoryName == null) {
            return MobCategory.MONSTER;
        }
        return switch (categoryName.trim().toLowerCase(Locale.ROOT)) {
            case "creature", "passive" -> MobCategory.CREATURE;
            case "ambient" -> MobCategory.AMBIENT;
            case "water_creature", "water" -> MobCategory.WATER_CREATURE;
            default -> MobCategory.MONSTER;
        };
    }
}
