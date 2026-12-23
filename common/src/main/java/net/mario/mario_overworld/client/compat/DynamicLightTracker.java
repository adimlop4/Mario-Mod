package net.mario.mario_overworld.client.compat;

import dev.architectury.event.events.client.ClientPlayerEvent;
import dev.architectury.event.events.client.ClientTickEvent;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.mario.mario_overworld.item.MarioSpawnEggItem;
import net.mario.mario_overworld.powerup.PlayerPowerUpData;
import net.mario.mario_overworld.util.MarioStarPowerManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Cache 100 % Thread-Safe des sources de lumière dynamique actives côté Client.
 * Met à jour un snapshot volatile pour le joueur local sur le tick client afin d'éviter
 * toute lecture d'entité/inventaire depuis les threads de rendu de chunks (ForkJoinPool).
 */
@Environment(EnvType.CLIENT)
public final class DynamicLightTracker {

    public record LightSource(double x, double y, double z, int luminance, long expireGameTime) {
    }

    private static final Map<Integer, LightSource> SOURCES_BY_ENTITY_ID = new ConcurrentHashMap<>();
    private static volatile @Nullable LightSource heldPlayerLight = null;
    private static volatile long lastGameTime = 0L;
    private static @Nullable ResourceKey<Level> lastDimension = null;

    private DynamicLightTracker() {
    }

    public static void initClient() {
        ClientTickEvent.CLIENT_POST.register(DynamicLightTracker::tickClient);
        ClientPlayerEvent.CLIENT_PLAYER_JOIN.register(player -> clear());
        ClientPlayerEvent.CLIENT_PLAYER_QUIT.register(player -> clear());
    }

    private static void tickClient(Minecraft mc) {
        if (mc.level == null) {
            clear();
            return;
        }
        ResourceKey<Level> dim = mc.level.dimension();
        if (dim != lastDimension) {
            SOURCES_BY_ENTITY_ID.clear();
            heldPlayerLight = null;
            lastDimension = dim;
        }
        long gameTime = mc.level.getGameTime();
        lastGameTime = gameTime;

        SOURCES_BY_ENTITY_ID.entrySet().removeIf(entry -> {
            LightSource src = entry.getValue();
            return src == null || gameTime > src.expireGameTime() || src.expireGameTime() - gameTime > 20L;
        });

        LocalPlayer player = mc.player;
        if (player == null || !player.isAlive() || player.isSpectator()) {
            heldPlayerLight = null;
            return;
        }
        int heldLight = Math.max(
                Math.max(getHeldEggLight(player.getMainHandItem()), getHeldEggLight(player.getOffhandItem())),
                Math.max(
                        PlayerPowerUpData.getHeldFireballLightLevel(player),
                        MarioStarPowerManager.isStarActive(player) ? 15 : 0
                )
        );
        if (heldLight > 0) {
            heldPlayerLight = new LightSource(player.getX(), player.getEyeY(), player.getZ(), heldLight, gameTime + 5L);
        } else {
            heldPlayerLight = null;
        }
    }

    private static int getHeldEggLight(ItemStack stack) {
        if (!stack.isEmpty() && stack.getItem() instanceof MarioSpawnEggItem eggItem) {
            return eggItem.getDynamicLightLevel();
        }
        return 0;
    }

    public static void updateEntityLight(int entityId, double x, double y, double z, int luminance, long currentGameTime) {
        if (luminance <= 0) {
            SOURCES_BY_ENTITY_ID.remove(entityId);
            return;
        }
        SOURCES_BY_ENTITY_ID.put(entityId, new LightSource(x, y, z, luminance, currentGameTime + 5L));
    }

    public static void removeEntityLight(int entityId) {
        SOURCES_BY_ENTITY_ID.remove(entityId);
    }

    public static void clear() {
        SOURCES_BY_ENTITY_ID.clear();
        heldPlayerLight = null;
        lastGameTime = 0L;
        lastDimension = null;
    }

    public static @Nullable LightSource getHeldPlayerLight() {
        return heldPlayerLight;
    }

    public static long getLastGameTime() {
        return lastGameTime;
    }

    public static Map<Integer, LightSource> getActiveSources() {
        return SOURCES_BY_ENTITY_ID;
    }
}
