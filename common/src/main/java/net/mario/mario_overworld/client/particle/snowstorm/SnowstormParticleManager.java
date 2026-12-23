package net.mario.mario_overworld.client.particle.snowstorm;

import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.mario.mario_overworld.Mario_overworld;
import net.mario.mario_overworld.client.render.MarioHeldPowerUpRenderer;
import net.mario.mario_overworld.entity.custom.DataDrivenMarioEntity;
import net.mario.mario_overworld.entity.custom.ToadEntity;
import net.mario.mario_overworld.entity.projectile.BouncingMarioProjectileEntity;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Gestionnaire global client des émetteurs Snowstorm (.particle.json) dans le monde.
 * Permet aux objets, projectiles et mobs d'attacher ou de déclencher n'importe quel effet Snowstorm.
 */
@Environment(EnvType.CLIENT)
public final class SnowstormParticleManager {
    public static final ResourceLocation FIREBALL_FLAME_ID = Mario_overworld.id("fireball_flame");
    public static final ResourceLocation FIREBALL_EMBER_ID = Mario_overworld.id("fireball_ember");
    public static final ResourceLocation ICEBALL_MIST_ID = Mario_overworld.id("iceball_mist");
    public static final ResourceLocation ICEBALL_CRYSTAL_ID = Mario_overworld.id("iceball_crystal");
    public static final ResourceLocation ICEBALL_FROST_ID = Mario_overworld.id("iceball_frost");
    public static final ResourceLocation STRESS_SWEAT_ID = Mario_overworld.id("stress_sweat");
    public static final ResourceLocation TOAD_HAPPY_ID = Mario_overworld.id("toad_happy");
    public static final ResourceLocation ITEM_BOX_SPARKLE_ID = Mario_overworld.id("item_box_sparkle");
    public static final ResourceLocation ITEM_BOX_BURST_ID = Mario_overworld.id("item_box_burst");
    public static final ResourceLocation BOOMBOX_NOTE_ID = Mario_overworld.id("boombox_music_note");

    private static final float TICK_DT = 0.05F;
    private static final long STALE_HEARTBEAT_TICKS = 6L;
    private static final int MAX_GLOBAL_EMITTERS = 256;
    private static final int MAX_GLOBAL_PARTICLES = 4096;

    private record TrackedProjectile(Vec3 pos, boolean ice) {
    }

    private static final Map<String, SnowstormEmitter> KEYED_EMITTERS = new ConcurrentHashMap<>();
    private static final Map<Integer, TrackedProjectile> TRACKED_PROJECTILES = new ConcurrentHashMap<>();
    private static final AtomicLong BURST_SEQUENCE = new AtomicLong();
    private static @Nullable ResourceKey<Level> lastDimension = null;

    private SnowstormParticleManager() {
    }

    public static void updateFireOrIceEmitters(
            String keyPrefix,
            boolean ice,
            double x,
            double y,
            double z,
            float radiusScale,
            float sizeScale
    ) {
        if (ice) {
            updateEmitter(keyPrefix + ":mist", ICEBALL_MIST_ID, x, y, z, radiusScale, sizeScale);
            updateEmitter(keyPrefix + ":crystal", ICEBALL_CRYSTAL_ID, x, y, z, radiusScale, sizeScale);
            updateEmitter(keyPrefix + ":frost", ICEBALL_FROST_ID, x, y, z, radiusScale, sizeScale);
        } else {
            updateEmitter(keyPrefix + ":flame", FIREBALL_FLAME_ID, x, y, z, radiusScale, sizeScale);
            updateEmitter(keyPrefix + ":ember", FIREBALL_EMBER_ID, x, y, z, radiusScale, sizeScale);
        }
    }

    public static void updateEmitter(String key, ResourceLocation particleId, double x, double y, double z) {
        updateEmitter(key, particleId, x, y, z, 1.0F, 1.0F);
    }

    public static void updateDirectionalRgbEmitter(
            String key,
            ResourceLocation particleId,
            double x,
            double y,
            double z,
            float dirX,
            float dirY,
            float dirZ,
            float spread
    ) {
        updateEmitter(key, particleId, x, y, z, 1.0F, 1.0F);
        SnowstormEmitter emitter = KEYED_EMITTERS.get(key);
        if (emitter != null) {
            emitter.setEmissionDirection(dirX, dirY, dirZ, spread);
            emitter.setRgbRainbow(true);
        }
    }

    private static int getTotalParticleCount() {
        int total = 0;
        for (SnowstormEmitter e : KEYED_EMITTERS.values()) {
            total += e.getParticleCount();
        }
        return total;
    }

    public static void updateEmitter(
            String key,
            ResourceLocation particleId,
            double x,
            double y,
            double z,
            float radiusScale,
            float sizeScale
    ) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        SnowstormParticleDefinition def = SnowstormParticleLoader.get(particleId);
        if (def == null) {
            return;
        }
        SnowstormEmitter emitter = KEYED_EMITTERS.get(key);
        if (emitter == null) {
            if (KEYED_EMITTERS.size() >= MAX_GLOBAL_EMITTERS) {
                return;
            }
            emitter = KEYED_EMITTERS.computeIfAbsent(key, k -> new SnowstormEmitter(def, x, y, z));
        }
        emitter.setScale(radiusScale, sizeScale);
        emitter.moveTo(x, y, z, mc.level.getGameTime());
    }

    public static void spawnBurst(ResourceLocation particleId, double x, double y, double z, int count) {
        if (KEYED_EMITTERS.size() >= MAX_GLOBAL_EMITTERS) {
            return;
        }
        int remainingSlots = MAX_GLOBAL_PARTICLES - getTotalParticleCount();
        if (remainingSlots <= 0) {
            return;
        }
        SnowstormParticleDefinition def = SnowstormParticleLoader.get(particleId);
        if (def == null) {
            return;
        }
        String key = "burst:" + particleId + ":" + BURST_SEQUENCE.incrementAndGet();
        SnowstormEmitter emitter = new SnowstormEmitter(def, x, y, z);
        emitter.spawnBurst(count, remainingSlots);
        emitter.stopEmitting();
        KEYED_EMITTERS.put(key, emitter);
    }

    public static void tickClient(Minecraft mc) {
        if (mc.level == null) {
            clearAll();
            return;
        }
        ResourceKey<Level> currentDim = mc.level.dimension();
        if (lastDimension != null && lastDimension != currentDim) {
            KEYED_EMITTERS.clear();
            TRACKED_PROJECTILES.clear();
            MarioHeldPowerUpRenderer.clearFirstPersonCache();
        }
        lastDimension = currentDim;

        if (mc.isPaused()) {
            return;
        }

        // Met à jour les émetteurs Snowstorm sur toutes les boules de feu & de glace actives dans le monde
        Set<Integer> aliveProjectiles = new HashSet<>();
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (entity instanceof BouncingMarioProjectileEntity proj && proj.isAlive()) {
                int id = proj.getId();
                boolean ice = proj.isIceType();
                aliveProjectiles.add(id);
                double px = proj.getX();
                double py = proj.getY() + 0.2D;
                double pz = proj.getZ();
                TRACKED_PROJECTILES.put(id, new TrackedProjectile(new Vec3(px, py, pz), ice));
                updateFireOrIceEmitters("proj:" + id, ice, px, py, pz, 1.0F, 1.0F);
            } else if (entity instanceof ToadEntity toad && toad.isAlive()) {
                if (toad.isStressed()) {
                    updateEmitter(
                            "stress:" + toad.getId(),
                            STRESS_SWEAT_ID,
                            toad.getX(),
                            toad.getY() + toad.getBbHeight() + 0.05D,
                            toad.getZ(),
                            1.0F,
                            1.0F
                    );
                } else if (toad.getHappyTicks() > 0) {
                    updateEmitter(
                            "toad_happy:" + toad.getId(),
                            TOAD_HAPPY_ID,
                            toad.getX(),
                            toad.getY() + toad.getBbHeight() * 0.75D,
                            toad.getZ(),
                            1.0F,
                            1.0F
                    );
                }
            } else if (entity instanceof DataDrivenMarioEntity marioMob
                    && marioMob.isAlive()
                    && marioMob.isGoomba()
                    && marioMob.getGoombaState() == DataDrivenMarioEntity.GOOMBA_STATE_PANIC) {
                updateEmitter(
                        "stress:" + marioMob.getId(),
                        STRESS_SWEAT_ID,
                        marioMob.getX(),
                        marioMob.getY() + marioMob.getBbHeight() + 0.05D,
                        marioMob.getZ(),
                        0.9F,
                        0.9F
                );
            }
        }
        Iterator<Map.Entry<Integer, TrackedProjectile>> projIt = TRACKED_PROJECTILES.entrySet().iterator();
        while (projIt.hasNext()) {
            Map.Entry<Integer, TrackedProjectile> entry = projIt.next();
            if (!aliveProjectiles.contains(entry.getKey())) {
                TrackedProjectile last = entry.getValue();
                if (last.ice()) {
                    spawnBurst(ICEBALL_MIST_ID, last.pos.x, last.pos.y, last.pos.z, 9);
                    spawnBurst(ICEBALL_CRYSTAL_ID, last.pos.x, last.pos.y, last.pos.z, 10);
                    spawnBurst(ICEBALL_FROST_ID, last.pos.x, last.pos.y, last.pos.z, 12);
                } else {
                    spawnBurst(FIREBALL_FLAME_ID, last.pos.x, last.pos.y, last.pos.z, 10);
                    spawnBurst(FIREBALL_EMBER_ID, last.pos.x, last.pos.y, last.pos.z, 6);
                }
                projIt.remove();
            }
        }

        long gameTime = mc.level.getGameTime();
        int totalParticles = getTotalParticleCount();
        Iterator<Map.Entry<String, SnowstormEmitter>> it = KEYED_EMITTERS.entrySet().iterator();
        while (it.hasNext()) {
            SnowstormEmitter emitter = it.next().getValue();
            long hb = emitter.getLastHeartbeatGameTime();
            if (hb >= 0L && (gameTime - hb > STALE_HEARTBEAT_TICKS || gameTime < hb)) {
                emitter.stopEmitting();
            }
            int before = emitter.getParticleCount();
            emitter.tick(TICK_DT, Math.max(0, MAX_GLOBAL_PARTICLES - totalParticles));
            totalParticles += (emitter.getParticleCount() - before);
            if (emitter.isFinished()) {
                it.remove();
            }
        }
    }

    public static void renderWorld(PoseStack poseStack, Camera camera, float partialTicks) {
        if (KEYED_EMITTERS.isEmpty()) {
            return;
        }
        for (SnowstormEmitter emitter : KEYED_EMITTERS.values()) {
            emitter.renderWorld(poseStack, camera, partialTicks);
        }
    }

    public static boolean hasEmitterWithPrefix(String prefix) {
        for (String key : KEYED_EMITTERS.keySet()) {
            if (key.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    public static void clearAll() {
        KEYED_EMITTERS.clear();
        TRACKED_PROJECTILES.clear();
        lastDimension = null;
        MarioHeldPowerUpRenderer.clearFirstPersonCache();
    }
}
