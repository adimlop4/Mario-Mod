package net.mario.mario_overworld.client;

import dev.architectury.event.events.client.ClientLifecycleEvent;
import dev.architectury.event.events.client.ClientPlayerEvent;
import dev.architectury.registry.ReloadListenerRegistry;
import dev.architectury.registry.client.level.entity.EntityRendererRegistry;
import dev.architectury.registry.client.rendering.BlockEntityRendererRegistry;
import dev.architectury.registry.registries.RegistrySupplier;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.mario.mario_overworld.Mario_overworld;
import net.mario.mario_overworld.block.PowShockwave;
import net.mario.mario_overworld.client.compat.DynamicLightTracker;
import net.mario.mario_overworld.client.compat.DynamicLightsCompat;
import net.mario.mario_overworld.client.gui.CoinHudOverlay;
import net.mario.mario_overworld.client.particle.snowstorm.SnowstormParticleLoader;
import net.mario.mario_overworld.client.particle.snowstorm.SnowstormParticleManager;
import net.mario.mario_overworld.client.render.AutoGeckoBlockRenderer;
import net.mario.mario_overworld.client.render.AutoGeckoRenderer;
import net.mario.mario_overworld.client.render.KoopaShellRenderer;
import net.mario.mario_overworld.client.render.MarioBallProjectileRenderer;
import net.mario.mario_overworld.client.render.PiranhaPoisonCloudRenderer;
import net.mario.mario_overworld.client.render.SpikeBallProjectileRenderer;
import net.mario.mario_overworld.client.render.layer.MarioEmissiveGeoLayer;
import net.mario.mario_overworld.client.soundbox.BoomboxAudioManager;
import net.mario.mario_overworld.client.soundbox.BoomboxTrack;
import net.mario.mario_overworld.client.soundbox.SoundBoxTrack;
import net.mario.mario_overworld.data.BoomboxCatalog;
import net.mario.mario_overworld.data.MobCatalogLoader;
import net.mario.mario_overworld.data.MobDefinition;
import net.mario.mario_overworld.entity.custom.DataDrivenMarioEntity;
import net.mario.mario_overworld.powerup.MarioPowerUpManager;
import net.mario.mario_overworld.powerup.PlayerPowerUpData;
import net.mario.mario_overworld.registry.ModBlockEntities;
import net.mario.mario_overworld.registry.ModEntities;
import net.mario.mario_overworld.util.MarioCoinData;
import net.mario.mario_overworld.util.MarioFreezeManager;
import net.mario.mario_overworld.util.MarioStarPowerManager;
import net.minecraft.server.packs.PackType;
import net.minecraft.world.entity.EntityType;

import java.util.Locale;
import java.util.Map;

@Environment(EnvType.CLIENT)
public final class Mario_overworldClient {

    private Mario_overworldClient() {
    }

    public static void initClient() {
        Mario_overworld.LOGGER.info("Initializing Super Mario: Overworld Client Renderers from mobs.json...");
        registerEntityRenderers();
        EntityRendererRegistry.register(ModEntities.KOOPA_SHELL, KoopaShellRenderer::new);
        EntityRendererRegistry.register(ModEntities.FIREBALL_PROJECTILE, MarioBallProjectileRenderer::new);
        EntityRendererRegistry.register(ModEntities.ICEBALL_PROJECTILE, MarioBallProjectileRenderer::new);
        EntityRendererRegistry.register(ModEntities.SPIKE_BALL_PROJECTILE, SpikeBallProjectileRenderer::new);
        EntityRendererRegistry.register(ModEntities.PIRANHA_POISON_CLOUD, PiranhaPoisonCloudRenderer::new);
        MarioCoinData.initClient();
        MarioStarPowerManager.initClient();
        MarioPowerUpManager.initClient();
        PlayerPowerUpData.initClient();
        net.mario.mario_overworld.powerup.PortablePiranhaManager.initClient();
        MarioFreezeManager.initClient();
        ModKeybinds.initClient();
        PowShockwave.ClientHandler.initClient();
        CoinHudOverlay.initClient();
        net.mario.mario_overworld.client.gui.JournalScreen.initClient();
        net.mario.mario_overworld.shop.ToadShopManager.initClient();
        net.mario.mario_overworld.client.soundbox.SoundBoxManager.initClient();
        net.mario.mario_overworld.client.soundbox.SoundBoxHudOverlay.initClient();
        net.mario.mario_overworld.client.soundbox.BoomboxAudioManager.initClient();
        net.mario.mario_overworld.client.soundbox.WalkPhoneAudioManager.initClient();
        DynamicLightTracker.initClient();
        ReloadListenerRegistry.register(PackType.CLIENT_RESOURCES, SnowstormParticleLoader.INSTANCE);
        ReloadListenerRegistry.register(PackType.CLIENT_RESOURCES, net.mario.mario_overworld.client.model.BlockbenchLocatorLoader.INSTANCE);
        ReloadListenerRegistry.register(
                PackType.CLIENT_RESOURCES,
                (net.minecraft.server.packs.resources.ResourceManagerReloadListener) manager -> {
                    SoundBoxTrack.reload();
                    BoomboxCatalog.reload();
                    BoomboxTrack.reload();
                    BoomboxAudioManager.clearAll();
                    net.mario.mario_overworld.client.soundbox.WalkPhoneAudioManager.clearAll();
                    MarioEmissiveGeoLayer.clearCache();
                    SnowstormParticleManager.clearAll();
                }
        );
        dev.architectury.event.events.client.ClientTickEvent.CLIENT_POST.register(net.mario.mario_overworld.powerup.PortablePiranhaManager::tickClient);
        ClientPlayerEvent.CLIENT_PLAYER_QUIT.register(player -> {
            SnowstormParticleManager.clearAll();
            net.mario.mario_overworld.powerup.PortablePiranhaManager.clearClient();
            net.mario.mario_overworld.client.gui.ToadShopScreen.resetMemory();
            net.mario.mario_overworld.entity.projectile.PiranhaPoisonCloudEntity.clearClient();
        });
        if (dev.architectury.platform.Platform.isFabric()) {
            registerBlockEntityRenderers();
        }
        ClientLifecycleEvent.CLIENT_SETUP.register(client -> {
            if (!dev.architectury.platform.Platform.isFabric()) {
                registerBlockEntityRenderers();
            }
            DynamicLightsCompat.initClient();
        });
    }

    private static void registerBlockEntityRenderers() {
        BlockEntityRendererRegistry.register(ModBlockEntities.POW_BLOCK.get(), AutoGeckoBlockRenderer.of("pow_block"));
        BlockEntityRendererRegistry.register(ModBlockEntities.BOOMBOX.get(), context -> new net.mario.mario_overworld.client.render.BoomboxBlockRenderer());
        BlockEntityRendererRegistry.register(ModBlockEntities.MARIO_KART_ITEM_BOX.get(), net.mario.mario_overworld.client.render.MarioKartItemBoxRenderer::new);
    }

    private static void registerEntityRenderers() {
        Map<String, RegistrySupplier<EntityType<DataDrivenMarioEntity>>> entities = ModEntities.getDataDrivenEntities();

        for (MobDefinition def : MobCatalogLoader.getDefinitions()) {
            String mobId = def.id.trim().toLowerCase(Locale.ROOT);
            RegistrySupplier<EntityType<DataDrivenMarioEntity>> supplier = entities.get(mobId);
            if (supplier != null) {
                if (def.hasEmissiveLayer()) {
                    EntityRendererRegistry.register(
                            supplier,
                            AutoGeckoRenderer.ofEmissive(mobId, def.turns_head, def.shadow_radius)
                    );
                } else {
                    EntityRendererRegistry.register(
                            supplier,
                            AutoGeckoRenderer.of(mobId, def.turns_head, def.shadow_radius)
                    );
                }
            }
        }
    }
}
