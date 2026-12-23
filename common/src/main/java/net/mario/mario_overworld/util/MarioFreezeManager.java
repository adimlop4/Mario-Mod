package net.mario.mario_overworld.util;

import dev.architectury.event.events.common.LifecycleEvent;
import dev.architectury.event.events.common.PlayerEvent;
import dev.architectury.networking.NetworkManager;
import io.netty.buffer.Unpooled;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.mario.mario_overworld.Mario_overworld;
import net.mario.mario_overworld.registry.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Gestionnaire de l'effet Glaçon (FROZEN) causé par les Boules de Glace :
 * - Immobilise les mobs standards pendant 80 ticks (4s)
 * - Synchronise l'état gelé vers le client pour afficher le bloc de glace 3D
 * - Fait éclater le glaçon avec +4.0f dégâts bonus lorsque la cible gelée est frappée ou écrasée (Stomp)
 */
public final class MarioFreezeManager {
    public static final ResourceLocation SYNC_ENTITY_FROZEN_PACKET = Mario_overworld.id("sync_entity_frozen");
    public static final int DEFAULT_FREEZE_TICKS = 80;
    public static final float SHATTER_BONUS_DAMAGE = 4.0F;
    private static final Map<ResourceKey<Level>, Set<Integer>> ACTIVE_FROZEN = new ConcurrentHashMap<>();

    private MarioFreezeManager() {
    }

    public static void initCommon() {
        LifecycleEvent.SERVER_STOPPED.register(server -> ACTIVE_FROZEN.clear());
        PlayerEvent.PLAYER_JOIN.register(player -> syncActiveFrozenToPlayer(player));
        PlayerEvent.CHANGE_DIMENSION.register((player, oldLevel, newLevel) -> syncActiveFrozenToPlayer(player));
    }

    public static void trackFrozen(ServerLevel level, int entityId, int frozenTicks) {
        if (frozenTicks > 0) {
            ACTIVE_FROZEN.computeIfAbsent(level.dimension(), k -> ConcurrentHashMap.newKeySet()).add(entityId);
        } else {
            Set<Integer> ids = ACTIVE_FROZEN.get(level.dimension());
            if (ids != null) {
                ids.remove(entityId);
                if (ids.isEmpty()) {
                    ACTIVE_FROZEN.remove(level.dimension());
                }
            }
        }
    }

    private static void syncActiveFrozenToPlayer(ServerPlayer player) {
        if (player == null || !(player.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        Set<Integer> ids = ACTIVE_FROZEN.get(serverLevel.dimension());
        if (ids == null || ids.isEmpty()) {
            return;
        }
        List<Integer> stale = null;
        for (int entityId : ids) {
            Entity entity = serverLevel.getEntity(entityId);
            if (entity instanceof LivingEntity living && living.isAlive() && isFrozen(living)) {
                int ticks = getFrozenTicks(living);
                FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
                buf.writeVarInt(entityId);
                buf.writeVarInt(ticks);
                NetworkManager.sendToPlayer(player, SYNC_ENTITY_FROZEN_PACKET, buf);
            } else {
                if (stale == null) stale = new ArrayList<>();
                stale.add(entityId);
            }
        }
        if (stale != null) {
            ids.removeAll(stale);
        }
    }

    @Environment(EnvType.CLIENT)
    public static void initClient() {
        ClientHandler.initClient();
    }

    @Environment(EnvType.CLIENT)
    public static final class ClientHandler {
        private ClientHandler() {
        }

        public static void initClient() {
            NetworkManager.registerReceiver(NetworkManager.Side.S2C, SYNC_ENTITY_FROZEN_PACKET, (buf, context) -> {
                int entityId = buf.readVarInt();
                int frozenTicks = buf.readVarInt();
                context.queue(() -> {
                    Minecraft mc = Minecraft.getInstance();
                    if (mc.level != null) {
                        Entity entity = mc.level.getEntity(entityId);
                        if (entity instanceof MarioFrozenAccess access) {
                            access.mario_overworld$setFrozenTicks(frozenTicks);
                        }
                    }
                });
            });
        }
    }

    public static boolean canFreeze(LivingEntity entity) {
        if (entity == null || !entity.isAlive()) {
            return false;
        }
        // Les boss vanilla et les joueurs ne sont pas enfermés dans un glaçon bloquant l'IA de mob standard
        return !(entity instanceof Player) && !(entity instanceof EnderDragon) && !(entity instanceof WitherBoss);
    }

    public static boolean isFrozen(@Nullable Entity entity) {
        return entity instanceof MarioFrozenAccess access && access.mario_overworld$getFrozenTicks() > 0;
    }

    public static int getFrozenTicks(@Nullable Entity entity) {
        return entity instanceof MarioFrozenAccess access ? access.mario_overworld$getFrozenTicks() : 0;
    }

    public static void freezeEntity(LivingEntity entity, int ticks) {
        if (entity.level().isClientSide() || !canFreeze(entity)) {
            return;
        }
        if (entity instanceof MarioFrozenAccess access) {
            access.mario_overworld$setFrozenTicks(ticks);
        }
        entity.clearFire();
        Vec3 motion = entity.getDeltaMovement();
        entity.setDeltaMovement(0.0D, Math.min(0.0D, motion.y), 0.0D);
        entity.hurtMarked = true;
        if (entity instanceof Mob mob) {
            mob.getNavigation().stop();
            mob.setJumping(false);
        }

        entity.level().playSound(
                null,
                entity.blockPosition(),
                ModSounds.getIceFreezeSound(),
                SoundSource.HOSTILE,
                0.9F,
                1.1F
        );

        if (entity.level() instanceof ServerLevel serverLevel) {
            serverLevel.sendParticles(
                    new BlockParticleOption(ParticleTypes.BLOCK, Blocks.ICE.defaultBlockState()),
                    entity.getX(),
                    entity.getY() + entity.getBbHeight() * 0.5D,
                    entity.getZ(),
                    16,
                    0.3D,
                    0.35D,
                    0.3D,
                    0.08D
            );
            serverLevel.sendParticles(
                    ParticleTypes.SNOWFLAKE,
                    entity.getX(),
                    entity.getY() + entity.getBbHeight() * 0.5D,
                    entity.getZ(),
                    10,
                    0.3D,
                    0.3D,
                    0.3D,
                    0.03D
            );
            syncFrozenState(serverLevel, entity, ticks);
        }
    }

    public static void clearFreeze(LivingEntity entity) {
        if (entity instanceof MarioFrozenAccess access && access.mario_overworld$getFrozenTicks() > 0) {
            access.mario_overworld$setFrozenTicks(0);
            if (!entity.level().isClientSide() && entity.level() instanceof ServerLevel serverLevel) {
                syncFrozenState(serverLevel, entity, 0);
            }
        }
    }

    /**
     * Fait éclater le glaçon lorsque le mob gelé est frappé ou écrasé (Stomp) :
     * supprime le gel, joue ice_shatter, projette des éclats de glace et inflige +4.0f dégâts bonus.
     */
    public static boolean shatterFreeze(LivingEntity entity, @Nullable Entity attacker, boolean dealBonusDamage) {
        if (entity.level().isClientSide() || !isFrozen(entity)) {
            return false;
        }

        clearFreeze(entity);

        entity.level().playSound(
                null,
                entity.blockPosition(),
                ModSounds.getIceShatterSound(),
                SoundSource.PLAYERS,
                1.0F,
                1.15F
        );

        if (entity.level() instanceof ServerLevel serverLevel) {
            serverLevel.sendParticles(
                    new BlockParticleOption(ParticleTypes.BLOCK, Blocks.ICE.defaultBlockState()),
                    entity.getX(),
                    entity.getY() + entity.getBbHeight() * 0.5D,
                    entity.getZ(),
                    26,
                    0.35D,
                    0.4D,
                    0.35D,
                    0.15D
            );
            serverLevel.sendParticles(
                    ParticleTypes.SNOWFLAKE,
                    entity.getX(),
                    entity.getY() + entity.getBbHeight() * 0.5D,
                    entity.getZ(),
                    14,
                    0.3D,
                    0.35D,
                    0.3D,
                    0.06D
            );
        }

        if (dealBonusDamage && entity.isAlive()) {
            DamageSource shatterSource;
            if (attacker instanceof Player player) {
                shatterSource = entity.damageSources().playerAttack(player);
            } else if (attacker instanceof LivingEntity livingAttacker) {
                shatterSource = entity.damageSources().mobAttack(livingAttacker);
            } else {
                shatterSource = entity.damageSources().freeze();
            }

            int previousInvul = entity.invulnerableTime;
            entity.invulnerableTime = 0;
            entity.hurt(shatterSource, SHATTER_BONUS_DAMAGE);
            entity.invulnerableTime = previousInvul;
        }

        return true;
    }

    public static void syncFrozenState(ServerLevel serverLevel, LivingEntity entity, int frozenTicks) {
        if (serverLevel.getServer() == null) {
            return;
        }
        int clamped = Math.max(0, frozenTicks);
        trackFrozen(serverLevel, entity.getId(), clamped);
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        buf.writeVarInt(entity.getId());
        buf.writeVarInt(clamped);
        List<ServerPlayer> nearby = new ArrayList<>();
        double maxDistSq = 96.0D * 96.0D;
        for (ServerPlayer player : serverLevel.players()) {
            if (clamped == 0 || player.distanceToSqr(entity) <= maxDistSq) {
                nearby.add(player);
            }
        }
        if (!nearby.isEmpty()) {
            NetworkManager.sendToPlayers(nearby, SYNC_ENTITY_FROZEN_PACKET, buf);
        }
    }
}
