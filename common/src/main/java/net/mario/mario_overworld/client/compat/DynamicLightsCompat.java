package net.mario.mario_overworld.client.compat;

import dev.architectury.registry.registries.RegistrySupplier;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.mario.mario_overworld.Mario_overworld;
import net.mario.mario_overworld.data.MobCatalogLoader;
import net.mario.mario_overworld.data.MobDefinition;
import net.mario.mario_overworld.entity.custom.DataDrivenMarioEntity;
import net.mario.mario_overworld.entity.custom.PiranhaPlantEntity;
import net.mario.mario_overworld.powerup.PlayerPowerUpData;
import net.mario.mario_overworld.registry.ModEntities;
import net.mario.mario_overworld.util.MarioStarPowerManager;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Locale;
import java.util.Map;
import java.util.function.ToIntFunction;

/**
 * Pont de compatibilité automatique avec les mods Dynamic Lights (LambDynamicLights sur Fabric, RyoamicLights sur Forge).
 * Lit directement "dynamic_light_level" (0 à 15) depuis mobs.json sans nécessiter de dépendance obligatoire.
 */
@Environment(EnvType.CLIENT)
public final class DynamicLightsCompat {

    private DynamicLightsCompat() {
    }

    public static void initClient() {
        try {
            // Détecte si LambDynamicLights ou RyoamicLights est présent au runtime
            Class<?> handlersClass = Class.forName("dev.lambdaurora.lambdynlights.api.DynamicLightHandlers");
            Class<?> handlerInterface = Class.forName("dev.lambdaurora.lambdynlights.api.DynamicLightHandler");
            Method registerMethod = handlersClass.getMethod("registerDynamicLightHandler", EntityType.class, handlerInterface);

            Map<String, RegistrySupplier<EntityType<DataDrivenMarioEntity>>> entities = ModEntities.getDataDrivenEntities();

            for (MobDefinition def : MobCatalogLoader.getDefinitions()) {
                int luminance = Math.max(0, Math.min(15, def.dynamic_light_level));
                String mobId = def.id.trim().toLowerCase(Locale.ROOT);
                boolean isPiranha = "piranha_plant".equals(mobId);
                if (luminance <= 0 && !isPiranha) {
                    continue;
                }

                RegistrySupplier<EntityType<DataDrivenMarioEntity>> supplier = entities.get(mobId);
                if (supplier != null && supplier.isPresent()) {
                    final int baseLuminance = luminance;
                    ToIntFunction<Entity> lumFn = isPiranha
                            ? e -> (e instanceof PiranhaPlantEntity p && p.getEvolutionType() == PiranhaPlantEntity.EvolutionType.FIRE)
                            ? Math.max(baseLuminance, 12) : baseLuminance
                            : e -> baseLuminance;
                    registerMethod.invoke(null, supplier.get(), createDynamicLightHandler(handlerInterface, lumFn, false));
                }
            }

            if (ModEntities.FIREBALL_PROJECTILE.isPresent()) {
                registerMethod.invoke(
                        null,
                        ModEntities.FIREBALL_PROJECTILE.get(),
                        createDynamicLightHandler(handlerInterface, e -> 14, true)
                );
            }

            registerMethod.invoke(
                    null,
                    EntityType.PLAYER,
                    createDynamicLightHandler(
                            handlerInterface,
                            e -> {
                                if (!(e instanceof Player p)) {
                                    return 0;
                                }
                                int starLight = MarioStarPowerManager.isStarActive(p) ? 15 : 0;
                                int fireLight = PlayerPowerUpData.getHeldFireballLightLevel(p);
                                return Math.max(starLight, fireLight);
                            },
                            true
                    )
            );

            Mario_overworld.LOGGER.info("Compatibilité Dynamic Lights activée automatiquement via mobs.json !");
        } catch (ClassNotFoundException ignored) {
            // LambDynamicLights / RyoamicLights non installé : les JSON dynamiclights/ et les Shaders prennent le relais
        } catch (Exception e) {
            Mario_overworld.LOGGER.warn("Impossible d'initialiser le hook Dynamic Lights :", e);
        }
    }

    private static Object createDynamicLightHandler(
            Class<?> handlerInterface,
            ToIntFunction<Entity> luminanceFn,
            boolean waterSensitive
    ) {
        return Proxy.newProxyInstance(
                handlerInterface.getClassLoader(),
                new Class<?>[]{handlerInterface},
                (proxy, method, args) -> {
                    String name = method.getName();
                    if ("getLuminance".equals(name)) {
                        return (args != null && args.length > 0 && args[0] instanceof Entity e) ? luminanceFn.applyAsInt(e) : 0;
                    }
                    if ("isWaterSensitive".equals(name)) {
                        return waterSensitive;
                    }
                    if ("equals".equals(name)) {
                        return args != null && args.length == 1 && proxy == args[0];
                    }
                    if ("hashCode".equals(name)) {
                        return System.identityHashCode(proxy);
                    }
                    if ("toString".equals(name)) {
                        return "MarioDynamicLightHandler@" + Integer.toHexString(System.identityHashCode(proxy));
                    }
                    return 0;
                }
        );
    }
}
