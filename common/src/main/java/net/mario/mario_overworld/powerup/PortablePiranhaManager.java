package net.mario.mario_overworld.powerup;

import dev.architectury.event.events.common.LifecycleEvent;
import dev.architectury.event.events.common.PlayerEvent;
import dev.architectury.event.events.common.TickEvent;
import dev.architectury.networking.NetworkManager;
import io.netty.buffer.Unpooled;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.mario.mario_overworld.Mario_overworld;
import net.mario.mario_overworld.client.render.PortablePiranhaRenderer;
import net.mario.mario_overworld.entity.custom.PiranhaPlantEntity;
import net.mario.mario_overworld.entity.projectile.FireballProjectileEntity;
import net.mario.mario_overworld.entity.projectile.IceballProjectileEntity;
import net.mario.mario_overworld.entity.projectile.PiranhaPoisonCloudEntity;
import net.mario.mario_overworld.entity.projectile.SpikeBallProjectileEntity;
import net.mario.mario_overworld.item.PottedPiranhaItem;
import net.mario.mario_overworld.registry.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.mario.mario_overworld.adventure.PlantOrders;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Gestionnaire serveur/client de la Plante Piranha en Pot Portative :
 * - Fait fonctionner la plante en temps réel comme si elle était au sol
 *   (ciblage à 360° jusqu'à 15 blocs, orientation de la tête, morsure, avalement Big,
 *    tir de Feu / Glace / Boule à piques Ptooie, Nuage Poison Putrid, Jet d'encre Inky).
 * - Synchronise l'état transitoire vers les clients sans toucher au NBT à chaque tick
 *   (aucune animation de ré-équipement en 1ère personne).
 */
public final class PortablePiranhaManager {
    public static final ResourceLocation SYNC_PORTABLE_PIRANHA_PACKET =
            Mario_overworld.id("sync_portable_piranha");

    private record HandKey(UUID playerUuid, boolean offhand) {
    }

    @Environment(EnvType.CLIENT)
    private record ClientHandKey(int entityId, boolean offhand) {
    }

    private static final class ServerHandState {
        boolean active = false;
        long nextIdleScan;
        int biteCooldown = 0;
        int chewingTicks = 0;
        int inhaleTicks = 0;
        int spikeReloadTicks = 0;
        boolean hasSpikeBall = false;
        int biteSeq = 0;
        float yaw = 0.0F;
        float pitch = 0.0F;
        boolean hasTarget = false;
        final List<ItemStack> swallowedDrops = new ArrayList<>();
        int swallowedXp = 0;
        String lastSignature = "";
    }

    @Environment(EnvType.CLIENT)
    public static final class ClientHandState {
        public boolean active;
        public int biteSeq;
        public int lastTriggeredBiteSeq;
        public float targetYaw;
        public float targetPitch;
        public int chewingTicks;
        public int inhaleTicks;
        public boolean hasSpikeBall;
        public boolean hasTarget;
    }

    private static final Map<HandKey, ServerHandState> SERVER_STATES = new ConcurrentHashMap<>();

    private PortablePiranhaManager() {
    }

    public static void initCommon() {
        LifecycleEvent.SERVER_STOPPED.register(server -> SERVER_STATES.clear());
        TickEvent.SERVER_POST.register(PortablePiranhaManager::tickServer);
        PlayerEvent.PLAYER_QUIT.register(player -> {
            dropSwallowedOnReset(player, new HandKey(player.getUUID(), false));
            dropSwallowedOnReset(player, new HandKey(player.getUUID(), true));
            sendClearPacket(player, false);
            sendClearPacket(player, true);
        });
        PlayerEvent.PLAYER_JOIN.register(PortablePiranhaManager::syncAllActiveToPlayer);
        PlayerEvent.CHANGE_DIMENSION.register((player, oldDim, newDim) -> {
            if (player.server != null) {
                ServerLevel oldLevel = player.server.getLevel(oldDim);
                if (oldLevel != null) {
                    sendClearPacketToLevel(oldLevel, player.getId(), false);
                    sendClearPacketToLevel(oldLevel, player.getId(), true);
                }
            }
            syncAllActiveToPlayer(player);
        });
    }

    private static void syncAllActiveToPlayer(ServerPlayer joining) {
        if (joining == null || !(joining.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        for (ServerPlayer other : serverLevel.players()) {
            if (other == joining) continue;
            syncExistingToPlayer(other, false, joining);
            syncExistingToPlayer(other, true, joining);
        }
    }

    private static void syncExistingToPlayer(ServerPlayer owner, boolean offhand, ServerPlayer target) {
        ServerHandState st = SERVER_STATES.get(new HandKey(owner.getUUID(), offhand));
        if (st == null) return;
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        buf.writeVarInt(owner.getId());
        buf.writeBoolean(offhand);
        buf.writeBoolean(true);
        buf.writeVarInt(st.biteSeq);
        buf.writeFloat(st.yaw);
        buf.writeFloat(st.pitch);
        buf.writeVarInt(st.chewingTicks);
        buf.writeVarInt(st.inhaleTicks);
        buf.writeBoolean(st.hasSpikeBall);
        buf.writeBoolean(st.hasTarget);
        NetworkManager.sendToPlayer(target, SYNC_PORTABLE_PIRANHA_PACKET, buf);
    }

    @Environment(EnvType.CLIENT)
    public static void initClient() {
        ClientHandler.initClient();
    }

    @Environment(EnvType.CLIENT)
    public static ClientHandState getClientState(int entityId, boolean offhand) {
        return ClientHandler.getClientState(entityId, offhand);
    }

    @Environment(EnvType.CLIENT)
    public static void clearClient() {
        ClientHandler.clearClient();
    }

    @Environment(EnvType.CLIENT)
    public static void tickClient(Minecraft mc) {
        ClientHandler.tickClient(mc);
    }

    @Environment(EnvType.CLIENT)
    public static final class ClientHandler {
        private static final Map<ClientHandKey, ClientHandState> CLIENT_STATES = new ConcurrentHashMap<>();

        private ClientHandler() {
        }

        public static void initClient() {
            NetworkManager.registerReceiver(NetworkManager.Side.S2C, SYNC_PORTABLE_PIRANHA_PACKET, (buf, context) -> {
                int entityId = buf.readVarInt();
                boolean offhand = buf.readBoolean();
                boolean active = buf.readBoolean();
                int biteSeq = buf.readVarInt();
                float targetYaw = buf.readFloat();
                float targetPitch = buf.readFloat();
                int chewingTicks = buf.readVarInt();
                int inhaleTicks = buf.readVarInt();
                boolean hasSpikeBall = buf.readBoolean();
                boolean hasTarget = buf.readBoolean();

                context.queue(() -> {
                    ClientHandKey key = new ClientHandKey(entityId, offhand);
                    if (!active) {
                        CLIENT_STATES.remove(key);
                        return;
                    }
                    ClientHandState st = CLIENT_STATES.computeIfAbsent(key, k -> {
                        ClientHandState fresh = new ClientHandState();
                        fresh.lastTriggeredBiteSeq = biteSeq;
                        return fresh;
                    });
                    st.active = true;
                    st.biteSeq = biteSeq;
                    st.targetYaw = targetYaw;
                    st.targetPitch = targetPitch;
                    st.chewingTicks = chewingTicks;
                    st.inhaleTicks = inhaleTicks;
                    st.hasSpikeBall = hasSpikeBall;
                    st.hasTarget = hasTarget;
                });
            });
        }

        public static ClientHandState getClientState(int entityId, boolean offhand) {
            return CLIENT_STATES.get(new ClientHandKey(entityId, offhand));
        }

        public static void clearClient() {
            CLIENT_STATES.clear();
            PortablePiranhaRenderer.clearProxies();
        }

        public static void tickClient(Minecraft mc) {
            if (mc.level == null) {
                clearClient();
                return;
            }
            if (mc.isPaused()) {
                return;
            }

            PortablePiranhaRenderer.tickProxies(mc);

            for (Player player : mc.level.players()) {
                if (!player.isAlive() || player.isSpectator() || player.isInvisible()) {
                    continue;
                }
                for (boolean offhand : new boolean[]{false, true}) {
                    ItemStack stack = offhand ? player.getOffhandItem() : player.getMainHandItem();
                    if (!(stack.getItem() instanceof PottedPiranhaItem)) {
                        continue;
                    }
                    PiranhaPlantEntity.EvolutionType evo = PottedPiranhaItem.getEvolutionType(stack);
                    ParticleOptions ambientParticle = switch (evo) {
                        case FIRE -> player.tickCount % 12 == 0 ? ParticleTypes.FLAME : null;
                        case ICE -> player.tickCount % 14 == 0 ? ParticleTypes.SNOWFLAKE : null;
                        case PUTRID -> player.tickCount % 16 == 0 ? ParticleTypes.WITCH : null;
                        default -> null;
                    };
                    if (ambientParticle != null) {
                        ClientHandState synced = getClientState(player.getId(), offhand);
                        float yaw = synced != null && synced.hasTarget ? synced.targetYaw : player.yBodyRot;
                        Vec3 mouth = computeMouthWorldPos(player, offhand, evo, yaw);
                        mc.level.addParticle(
                                ambientParticle,
                                mouth.x + (player.getRandom().nextDouble() - 0.5D) * 0.45D,
                                mouth.y + (player.getRandom().nextDouble() - 0.5D) * 0.25D,
                                mouth.z + (player.getRandom().nextDouble() - 0.5D) * 0.45D,
                                0.0D, 0.018D, 0.0D
                        );
                    }
                }
            }
        }
    }

    public static void transferStateOnPlace(@Nullable Player player, ItemStack stack, PiranhaPlantEntity placed) {
        if (player == null) {
            return;
        }
        for (boolean offhand : new boolean[]{false, true}) {
            ItemStack handStack = offhand ? player.getOffhandItem() : player.getMainHandItem();
            if (handStack == stack) {
                HandKey key = new HandKey(player.getUUID(), offhand);
                ServerHandState st = SERVER_STATES.remove(key);
                if (st != null) {
                    if (!st.swallowedDrops.isEmpty() || st.swallowedXp > 0 || st.chewingTicks > 0) {
                        placed.transferSwallowedLoot(st.swallowedDrops, st.swallowedXp, st.chewingTicks, st.biteCooldown);
                    }
                    if (placed.getEvolutionType() == PiranhaPlantEntity.EvolutionType.PTOOIE) {
                        placed.setHasSpikeBall(st.hasSpikeBall);
                    }
                    if (player instanceof ServerPlayer sp) {
                        sendClearPacket(sp, offhand);
                    }
                }
                return;
            }
        }
    }

    public static Vec3 computePotWorldPos(Player player, boolean offhand) {
        double bodyYawRad = Math.toRadians(player.yBodyRot);
        double rightX = -Math.cos(bodyYawRad);
        double rightZ = -Math.sin(bodyYawRad);
        double forwardX = -Math.sin(bodyYawRad);
        double forwardZ = Math.cos(bodyYawRad);
        boolean isRightArm = (player.getMainArm() == HumanoidArm.RIGHT) != offhand;
        int armSign = isRightArm ? 1 : -1;
        double potX = player.getX() + rightX * (0.35D * armSign) + forwardX * 0.72D;
        double potY = player.getY() + (player.isCrouching() ? 0.92D : 1.15D);
        double potZ = player.getZ() + rightZ * (0.35D * armSign) + forwardZ * 0.72D;
        return new Vec3(potX, potY, potZ);
    }

    public static Vec3 computeMouthWorldPos(
            Player player,
            boolean offhand,
            PiranhaPlantEntity.EvolutionType evo,
            float yawDeg
    ) {
        Vec3 potPos = computePotWorldPos(player, offhand);
        double scale = evo == PiranhaPlantEntity.EvolutionType.BIG ? 2.0D : 1.0D;
        Vec3 forward = Vec3.directionFromRotation(0.0F, yawDeg).normalize();
        return new Vec3(
                potPos.x + forward.x * (0.48D * scale),
                potPos.y + 0.375D + (1.28D * scale),
                potPos.z + forward.z * (0.48D * scale)
        );
    }

    private static void tickServer(MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            for (boolean offhand : new boolean[]{false, true}) {
                tickPlayerHand(player, offhand);
            }
        }
    }

    private static void tickPlayerHand(ServerPlayer player, boolean offhand) {
        HandKey key = new HandKey(player.getUUID(), offhand);
        ItemStack stack = offhand ? player.getOffhandItem() : player.getMainHandItem();
        if (!player.isAlive() || player.isSpectator() || !(stack.getItem() instanceof PottedPiranhaItem)) {
            ServerHandState removed = SERVER_STATES.get(key);
            if (removed != null && removed.active) {
                dropSwallowedOnReset(player, key);
                sendClearPacket(player, offhand);
            }
            return;
        }

        ServerHandState st = SERVER_STATES.computeIfAbsent(key, k -> {
            ServerHandState fresh = new ServerHandState();
            fresh.yaw = player.yBodyRot;
            return fresh;
        });

        PiranhaPlantEntity.EvolutionType evo = PottedPiranhaItem.getEvolutionType(stack);
        if (!st.active) {
            st.active = true;
            st.yaw = player.yBodyRot;
            st.hasSpikeBall = evo == PiranhaPlantEntity.EvolutionType.PTOOIE;
            st.spikeReloadTicks = 0;
        }

        if (st.biteCooldown > 0) {
            st.biteCooldown--;
        }

        if (evo == PiranhaPlantEntity.EvolutionType.PTOOIE) {
            if (!st.hasSpikeBall) {
                if (st.spikeReloadTicks > 0) {
                    st.spikeReloadTicks--;
                }
                if (st.spikeReloadTicks <= 0) {
                    st.hasSpikeBall = true;
                }
            }
        } else {
            st.hasSpikeBall = false;
        }

        ServerLevel serverLevel = player.serverLevel();
        Vec3 potPos = computePotWorldPos(player, offhand);
        PlantOrders order = PlantOrders.mode(stack);
        // State belongs to the hand. A different pot must not inherit a pending poison cloud.
        if (order == PlantOrders.PASSIVE || evo != PiranhaPlantEntity.EvolutionType.PUTRID) {
            st.inhaleTicks = 0;
        }

        // 1. Big Piranha en train de mâcher un monstre avalé
        if (st.chewingTicks > 0) {
            st.chewingTicks--;
            st.hasTarget = false;
            st.yaw = Mth.approachDegrees(st.yaw, player.yBodyRot, 20.0F);
            st.pitch = Mth.approachDegrees(st.pitch, 0.0F, 15.0F);
            if (st.chewingTicks > 0 && st.chewingTicks % 25 == 0) {
                serverLevel.playSound(null, player.blockPosition(), SoundEvents.GENERIC_EAT, SoundSource.PLAYERS, 0.75F, 0.85F + serverLevel.random.nextFloat() * 0.2F);
                Vec3 mouth = computeMouthWorldPos(player, offhand, evo, st.yaw);
                serverLevel.sendParticles(ParticleTypes.ITEM_SLIME, mouth.x, mouth.y, mouth.z, 3, 0.2D, 0.15D, 0.2D, 0.02D);
            }
            if (st.chewingTicks <= 0) {
                spitSwallowedLoot(serverLevel, player, offhand, evo, st);
            }
            syncStateIfNeeded(player, offhand, st);
            return;
        }

        int stamina = PottedPiranhaItem.getStamina(stack);
        LivingEntity bestTarget = null;
        if (order != PlantOrders.PASSIVE && stamina > 0 && (st.hasTarget || st.inhaleTicks > 0
                || player.getLastHurtByMobTimestamp() == player.tickCount
                || serverLevel.getGameTime() >= st.nextIdleScan)) {
            bestTarget = findNearestTarget(player, potPos, evo, stack);
            if (bestTarget == null) st.nextIdleScan = serverLevel.getGameTime() + 4;
        }

        // 2. Putrid en phase d'inspiration avant de souffler son nuage toxique
        if (st.inhaleTicks > 0) {
            st.inhaleTicks--;
            if (bestTarget != null) {
                aimToward(potPos, evo, bestTarget, st, 35.0F);
                st.hasTarget = true;
            } else {
                st.yaw = Mth.approachDegrees(st.yaw, player.yBodyRot, 25.0F);
                st.pitch = Mth.approachDegrees(st.pitch, 0.0F, 15.0F);
                st.hasTarget = false;
            }
            if (st.inhaleTicks <= 0) {
                releasePutridPoisonCloud(serverLevel, player, offhand, evo, bestTarget, st, stack);
            }
            syncStateIfNeeded(player, offhand, st);
            return;
        }

        // 3. Gobage automatique des pièces Mario proches (toute évolution, sans consommer de stamina)
        Vec3 mouthPos = computeMouthWorldPos(player, offhand, evo, st.yaw);
        double coinSearchRange = evo == PiranhaPlantEntity.EvolutionType.BIG ? 7.0D : 5.5D;
        double coinGobbleRange = evo == PiranhaPlantEntity.EvolutionType.BIG ? 2.6D : 1.85D;
        PiranhaPlantEntity.CoinGobbleResult coinResult = PiranhaPlantEntity.tryGobbleNearbyCoins(
                serverLevel, potPos, mouthPos, coinSearchRange, coinGobbleRange, player
        );
        if (coinResult.gobbled()) {
            st.biteSeq++;
        }

        if (bestTarget != null) {
            st.hasTarget = true;
            aimToward(potPos, evo, bestTarget, st, evo == PiranhaPlantEntity.EvolutionType.FIRE ? 45.0F : 32.0F);

            boolean canSeeOrArea = evo == PiranhaPlantEntity.EvolutionType.PUTRID || player.hasLineOfSight(bestTarget);
            if (isWithinAttackRange(player, potPos, evo, bestTarget) && canSeeOrArea && st.biteCooldown <= 0) {
                performEvolutionAttack(serverLevel, player, offhand, stack, evo, bestTarget, st);
            }
        } else if (coinResult.focusCoinPos() != null) {
            st.hasTarget = true;
            aimTowardPos(potPos, evo, coinResult.focusCoinPos(), st, 42.0F);
        } else {
            st.hasTarget = false;
            st.yaw = Mth.approachDegrees(st.yaw, player.yBodyRot, 24.0F);
            st.pitch = Mth.approachDegrees(st.pitch, 0.0F, 18.0F);
        }

        syncStateIfNeeded(player, offhand, st);
    }

    @Nullable
    private static LivingEntity findNearestTarget(
            Player player,
            Vec3 potPos,
            PiranhaPlantEntity.EvolutionType evo, ItemStack stack
    ) {
        PlantOrders order = PlantOrders.mode(stack);
        UUID owner = PottedPiranhaItem.getOwnerUuid(stack);
        boolean mayDefend = owner == null || owner.equals(player.getUUID());
        double maxRange = PiranhaPlantEntity.SLEEP_DETECTION_RANGE;
        double maxRangeSq = maxRange * maxRange;
        AABB searchBox = new AABB(potPos, potPos).inflate(maxRange, 6.0D, maxRange);
        List<LivingEntity> candidates = player.level().getEntitiesOfClass(
                LivingEntity.class,
                searchBox,
                candidate -> {
                    if (candidate instanceof Player && !mayDefend) return false;
                    if (!PottedPiranhaItem.isValidPortableTarget(player, candidate)) {
                        return false;
                    }
                    double distSq = potPos.distanceToSqr(candidate.getBoundingBox().getCenter());
                    if (distSq > maxRangeSq || !order.allows(player,candidate,distSq)) {
                        return false;
                    }
                    if (evo == PiranhaPlantEntity.EvolutionType.PUTRID
                            && distSq <= PiranhaPlantEntity.PUTRID_CLOUD_RANGE * PiranhaPlantEntity.PUTRID_CLOUD_RANGE) {
                        return true;
                    }
                    return distSq <= 4.0D * 4.0D || player.hasLineOfSight(candidate);
                }
        );
        return candidates.stream()
                .min(Comparator.comparingDouble(c -> order.score(player,c,potPos.distanceToSqr(c.getBoundingBox().getCenter()))))
                .orElse(null);
    }

    private static boolean isWithinAttackRange(
            Player player,
            Vec3 potPos,
            PiranhaPlantEntity.EvolutionType evo,
            LivingEntity target
    ) {
        double range = evo == PiranhaPlantEntity.EvolutionType.CLASSIC
                ? 2.6D
                : PiranhaPlantEntity.getAttackRangeFor(evo);
        double rangeSq = range * range;
        Vec3 targetCenter = target.getBoundingBox().getCenter();
        Vec3 plantCenter = potPos.add(0.0D, 0.9D, 0.0D);
        return plantCenter.distanceToSqr(targetCenter) <= rangeSq
                || potPos.distanceToSqr(targetCenter) <= rangeSq
                || player.distanceToSqr(target) <= rangeSq;
    }

    private static void aimToward(
            Vec3 potPos,
            PiranhaPlantEntity.EvolutionType evo,
            LivingEntity target,
            ServerHandState st,
            float maxTurnDeg
    ) {
        aimTowardPos(potPos, evo, target.getBoundingBox().getCenter(), st, maxTurnDeg);
    }

    private static void aimTowardPos(
            Vec3 potPos,
            PiranhaPlantEntity.EvolutionType evo,
            Vec3 targetCenter,
            ServerHandState st,
            float maxTurnDeg
    ) {
        double mouthY = potPos.y + 0.375D + (evo == PiranhaPlantEntity.EvolutionType.BIG ? 2.1D : 1.25D);
        double dx = targetCenter.x - potPos.x;
        double dz = targetCenter.z - potPos.z;
        double dy = targetCenter.y - mouthY;
        double horiz = Math.sqrt(dx * dx + dz * dz);
        float targetYaw = (float) (Mth.atan2(dz, dx) * (180.0D / Math.PI)) - 90.0F;
        float targetPitch = (float) -(Mth.atan2(dy, horiz) * (180.0D / Math.PI));

        st.yaw = Mth.approachDegrees(st.yaw, targetYaw, maxTurnDeg);
        st.pitch = Mth.clamp(Mth.approachDegrees(st.pitch, targetPitch, maxTurnDeg), -55.0F, 55.0F);
    }

    private static void performEvolutionAttack(
            ServerLevel serverLevel,
            ServerPlayer player,
            boolean offhand,
            ItemStack stack,
            PiranhaPlantEntity.EvolutionType evo,
            LivingEntity target,
            ServerHandState st
    ) {
        switch (evo) {
            case BIG -> performBigBiteOrSwallow(serverLevel, player, offhand, stack, target, st);
            case FIRE -> performFireShoot(serverLevel, player, offhand, stack, target, st);
            case ICE -> performIceShoot(serverLevel, player, offhand, stack, target, st);
            case PTOOIE -> performPtooieShoot(serverLevel, player, offhand, stack, target, st);
            case PUTRID -> startPutridInhale(serverLevel, player, target, st);
            case BONE -> performMeleeBite(serverLevel, player, stack, target, PiranhaPlantEntity.BONE_BITE_DAMAGE, 18, 0.42D, SoundEvents.SKELETON_HURT, st);
            case INKY -> performInkySpit(serverLevel, player, offhand, stack, target, st);
            case CLASSIC -> {
                float dmg = PiranhaPlantEntity.CLASSIC_BITE_DAMAGE;
                if (player.getAttribute(Attributes.ATTACK_DAMAGE) != null) {
                    dmg = Math.max(PiranhaPlantEntity.CLASSIC_BITE_DAMAGE, (float) player.getAttributeValue(Attributes.ATTACK_DAMAGE));
                }
                performMeleeBite(serverLevel, player, stack, target, dmg, PiranhaPlantEntity.BITE_COOLDOWN_TICKS, 0.35D, null, st);
            }
        }
    }

    private static void consumeStaminaAndBoost(ServerLevel serverLevel, ServerPlayer player, ItemStack stack) {
        int remaining = Math.max(0, PottedPiranhaItem.getStamina(stack) - 1);
        PottedPiranhaItem.setStamina(stack, remaining);
        if (remaining == 0) player.displayClientMessage(net.minecraft.network.chat.Component.translatable("plant.mario_overworld.hungry"),true);
        player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, PottedPiranhaItem.SPEED_BOOST_TICKS, 1, false, true, true));
        serverLevel.sendParticles(ParticleTypes.CLOUD, player.getX(), player.getY() + 0.15D, player.getZ(), 4, 0.28D, 0.05D, 0.28D, 0.03D);
    }

    private static void performMeleeBite(
            ServerLevel serverLevel,
            ServerPlayer player,
            ItemStack stack,
            LivingEntity target,
            float damage,
            int cooldownTicks,
            double knockback,
            @Nullable SoundEvent extraSound,
            ServerHandState st
    ) {
        if (target.hurt(player.damageSources().playerAttack(player), damage)) {
            Vec3 away = target.position().subtract(player.position()).multiply(1.0D, 0.0D, 1.0D);
            if (away.lengthSqr() > 1.0E-4D) {
                Vec3 knock = away.normalize().scale(knockback);
                target.push(knock.x, 0.16D, knock.z);
            }
            consumeStaminaAndBoost(serverLevel, player, stack);
            Vec3 center = target.getBoundingBox().getCenter();
            serverLevel.sendParticles(ParticleTypes.CRIT, center.x, center.y, center.z, 8, 0.25D, 0.25D, 0.25D, 0.05D);
        }
        st.biteCooldown = cooldownTicks;
        st.biteSeq++;
        SoundEvent biteSound = ModSounds.getOrNull("entity.piranha_plant.bite");
        if (biteSound == null) {
            biteSound = SoundEvents.PHANTOM_BITE;
        }
        serverLevel.playSound(null, player.blockPosition(), biteSound, SoundSource.PLAYERS, 0.95F, 0.95F + serverLevel.random.nextFloat() * 0.15F);
        if (extraSound != null) {
            serverLevel.playSound(null, player.blockPosition(), extraSound, SoundSource.PLAYERS, 0.65F, 1.15F);
        }
    }

    private static void performBigBiteOrSwallow(
            ServerLevel serverLevel,
            ServerPlayer player,
            boolean offhand,
            ItemStack stack,
            LivingEntity target,
            ServerHandState st
    ) {
        if (target instanceof Player victim) {
            if (PiranhaPlantEntity.shouldDefendOwner(player, victim)
                    && PiranhaPlantEntity.bitePlayer(victim, player.damageSources().playerAttack(player))) {
                finishBigBite(serverLevel, player, stack, st, victim.position());
            }
            return;
        }
        if (PiranhaPlantEntity.canSwallowTarget(target)) {
            swallowTarget(serverLevel, player, stack, target, st);
            return;
        }
        performMeleeBite(serverLevel, player, stack, target, PiranhaPlantEntity.BIG_BITE_DAMAGE, 28, 0.55D, SoundEvents.RAVAGER_ROAR, st);
    }

    private static void swallowTarget(
            ServerLevel serverLevel,
            ServerPlayer player,
            ItemStack stack,
            LivingEntity target,
            ServerHandState st
    ) {
        AABB searchArea = target.getBoundingBox().inflate(3.0D);
        Set<Integer> preExistingIds = new HashSet<>();
        for (Entity entity : serverLevel.getEntities(target, searchArea)) {
            preExistingIds.add(entity.getId());
        }

        Vec3 targetPos = target.position();
        target.hurt(player.damageSources().playerAttack(player), Math.max(1000.0F, target.getMaxHealth() * 20.0F));
        if (target.isAlive()) {
            target.kill();
        }

        List<ItemEntity> spawnedItems = serverLevel.getEntitiesOfClass(ItemEntity.class, searchArea);
        for (ItemEntity itemEntity : spawnedItems) {
            if (!preExistingIds.contains(itemEntity.getId()) && !itemEntity.getItem().isEmpty()) {
                st.swallowedDrops.add(itemEntity.getItem().copy());
                itemEntity.discard();
            }
        }

        int capturedXp = 0;
        List<ExperienceOrb> spawnedOrbs = serverLevel.getEntitiesOfClass(ExperienceOrb.class, searchArea);
        for (ExperienceOrb orb : spawnedOrbs) {
            if (!preExistingIds.contains(orb.getId())) {
                capturedXp += orb.getValue();
                orb.discard();
            }
        }
        if (capturedXp <= 0) {
            capturedXp = target instanceof Enemy ? 5 : 3;
        }
        st.swallowedXp += capturedXp;

        if (!target.isRemoved()) {
            target.discard();
        }

        finishBigBite(serverLevel, player, stack, st, targetPos);
    }

    private static void finishBigBite(ServerLevel serverLevel, ServerPlayer player, ItemStack stack,
                                      ServerHandState st, Vec3 targetPos) {
        serverLevel.sendParticles(ParticleTypes.CLOUD, targetPos.x, targetPos.y + 0.6D, targetPos.z, 10, 0.35D, 0.35D, 0.35D, 0.03D);
        serverLevel.playSound(null, player.blockPosition(), SoundEvents.GENERIC_EAT, SoundSource.PLAYERS, 1.0F, 0.75F);

        consumeStaminaAndBoost(serverLevel, player, stack);
        st.chewingTicks = PiranhaPlantEntity.BIG_CHEWING_DURATION_TICKS;
        st.biteCooldown = PiranhaPlantEntity.BIG_CHEWING_DURATION_TICKS + 12;
        st.biteSeq++;
    }

    private static void spitSwallowedLoot(
            ServerLevel serverLevel,
            Player player,
            boolean offhand,
            PiranhaPlantEntity.EvolutionType evo,
            ServerHandState st
    ) {
        Vec3 mouthPos = computeMouthWorldPos(player, offhand, evo, st.yaw);
        Vec3 forward = Vec3.directionFromRotation(0.0F, st.yaw).normalize();

        for (ItemStack drop : st.swallowedDrops) {
            if (drop.isEmpty()) {
                continue;
            }
            ItemEntity spitItem = new ItemEntity(serverLevel, mouthPos.x, mouthPos.y, mouthPos.z, drop.copy());
            spitItem.setDeltaMovement(
                    forward.x * 0.34D + (serverLevel.random.nextDouble() - 0.5D) * 0.1D,
                    0.22D,
                    forward.z * 0.34D + (serverLevel.random.nextDouble() - 0.5D) * 0.1D
            );
            spitItem.setPickUpDelay(10);
            serverLevel.addFreshEntity(spitItem);
        }
        st.swallowedDrops.clear();

        if (st.swallowedXp > 0) {
            ExperienceOrb.award(serverLevel, mouthPos.add(forward.scale(0.5D)), st.swallowedXp);
            st.swallowedXp = 0;
        }

        serverLevel.playSound(null, player.blockPosition(), SoundEvents.LLAMA_SPIT, SoundSource.PLAYERS, 1.0F, 0.8F);
        serverLevel.sendParticles(ParticleTypes.POOF, mouthPos.x, mouthPos.y, mouthPos.z, 8, 0.2D, 0.2D, 0.2D, 0.04D);
        st.biteSeq++;
    }

    private static void performFireShoot(
            ServerLevel serverLevel,
            ServerPlayer player,
            boolean offhand,
            ItemStack stack,
            LivingEntity target,
            ServerHandState st
    ) {
        Vec3 mouthPos = computeMouthWorldPos(player, offhand, PiranhaPlantEntity.EvolutionType.FIRE, st.yaw);
        Vec3 dir = target.getBoundingBox().getCenter().subtract(mouthPos);
        if (dir.lengthSqr() <= 1.0E-5D) {
            dir = Vec3.directionFromRotation(0.0F, st.yaw);
        }

        FireballProjectileEntity fireball = new FireballProjectileEntity(serverLevel, player);
        fireball.setPortableTamedFilter(true);
        fireball.setPos(mouthPos.x, mouthPos.y, mouthPos.z);
        fireball.launchFrom(player, dir.normalize(), 0.82F);
        serverLevel.addFreshEntity(fireball);

        serverLevel.playSound(null, player.blockPosition(), ModSounds.getFireballShootSound(), SoundSource.PLAYERS, 0.85F, 1.0F + serverLevel.random.nextFloat() * 0.12F);
        consumeStaminaAndBoost(serverLevel, player, stack);
        st.biteCooldown = 34;
        st.biteSeq++;
    }

    private static void performIceShoot(
            ServerLevel serverLevel,
            ServerPlayer player,
            boolean offhand,
            ItemStack stack,
            LivingEntity target,
            ServerHandState st
    ) {
        Vec3 mouthPos = computeMouthWorldPos(player, offhand, PiranhaPlantEntity.EvolutionType.ICE, st.yaw);
        Vec3 dir = target.getBoundingBox().getCenter().subtract(mouthPos);
        if (dir.lengthSqr() <= 1.0E-5D) {
            dir = Vec3.directionFromRotation(0.0F, st.yaw);
        }

        IceballProjectileEntity iceball = new IceballProjectileEntity(serverLevel, player);
        iceball.setPortableTamedFilter(true);
        iceball.setPos(mouthPos.x, mouthPos.y, mouthPos.z);
        iceball.launchFrom(player, dir.normalize(), 0.82F);
        serverLevel.addFreshEntity(iceball);

        serverLevel.playSound(null, player.blockPosition(), ModSounds.getIceballShootSound(), SoundSource.PLAYERS, 0.85F, 1.0F + serverLevel.random.nextFloat() * 0.12F);
        consumeStaminaAndBoost(serverLevel, player, stack);
        st.biteCooldown = 36;
        st.biteSeq++;
    }

    private static void performPtooieShoot(
            ServerLevel serverLevel,
            ServerPlayer player,
            boolean offhand,
            ItemStack stack,
            LivingEntity target,
            ServerHandState st
    ) {
        Vec3 potPos = computePotWorldPos(player, offhand);
        Vec3 dir = target.position().subtract(potPos);
        SpikeBallProjectileEntity spikeBall = new SpikeBallProjectileEntity(serverLevel, player);
        spikeBall.setPortableTamedFilter(true);
        spikeBall.setPos(potPos.x, potPos.y + 0.65D, potPos.z);
        spikeBall.launchAlongDirection(player, dir);
        serverLevel.addFreshEntity(spikeBall);

        st.hasSpikeBall = false;
        st.spikeReloadTicks = 22;
        st.biteCooldown = 44;
        st.biteSeq++;
        consumeStaminaAndBoost(serverLevel, player, stack);
        serverLevel.playSound(null, player.blockPosition(), SoundEvents.PUFFER_FISH_BLOW_OUT, SoundSource.PLAYERS, 0.9F, 0.95F);
    }

    private static void startPutridInhale(
            ServerLevel serverLevel,
            ServerPlayer player,
            LivingEntity target,
            ServerHandState st
    ) {
        st.inhaleTicks = PiranhaPlantEntity.PUTRID_INHALE_DURATION_TICKS;
        st.biteCooldown = 75;
        st.hasTarget = true;
        serverLevel.playSound(null, player.blockPosition(), SoundEvents.PUFFER_FISH_BLOW_OUT, SoundSource.PLAYERS, 0.75F, 0.65F);
    }

    private static void releasePutridPoisonCloud(
            ServerLevel serverLevel,
            ServerPlayer player,
            boolean offhand,
            PiranhaPlantEntity.EvolutionType evo,
            @Nullable LivingEntity target,
            ServerHandState st,
            ItemStack stack
    ) {
        Vec3 potPos = computePotWorldPos(player, offhand);
        Vec3 mouth = computeMouthWorldPos(player, offhand, evo, st.yaw);
        Vec3 forward = target != null
                ? target.position().subtract(potPos)
                : Vec3.directionFromRotation(0.0F, st.yaw);
        double horizLen = Math.sqrt(forward.x * forward.x + forward.z * forward.z);
        Vec3 dir = horizLen > 1.0E-4D
                ? new Vec3(forward.x / horizLen, 0.0D, forward.z / horizLen)
                : Vec3.directionFromRotation(0.0F, st.yaw).normalize();

        PiranhaPoisonCloudEntity cloud = new PiranhaPoisonCloudEntity(serverLevel, player);
        cloud.setPos(potPos.x + dir.x * 0.75D, player.getY() + 0.35D, potPos.z + dir.z * 0.75D);
        cloud.launchToward(dir);
        serverLevel.addFreshEntity(cloud);

        st.biteSeq++;
        consumeStaminaAndBoost(serverLevel, player, stack);
        serverLevel.playSound(null, player.blockPosition(), SoundEvents.LLAMA_SPIT, SoundSource.PLAYERS, 0.85F, 0.7F);
        serverLevel.sendParticles(ParticleTypes.SNEEZE, mouth.x, mouth.y, mouth.z, 8, 0.25D, 0.25D, 0.25D, 0.04D);
    }

    private static void performInkySpit(
            ServerLevel serverLevel,
            ServerPlayer player,
            boolean offhand,
            ItemStack stack,
            LivingEntity target,
            ServerHandState st
    ) {
        Vec3 mouthPos = computeMouthWorldPos(player, offhand, PiranhaPlantEntity.EvolutionType.INKY, st.yaw);
        Vec3 targetCenter = target.getBoundingBox().getCenter();
        AABB splashBox = target.getBoundingBox().inflate(2.0D);
        List<LivingEntity> victims = serverLevel.getEntitiesOfClass(
                LivingEntity.class,
                splashBox,
                v -> PottedPiranhaItem.isValidPortableTarget(player, v)
        );
        if (!victims.contains(target) && PottedPiranhaItem.isValidPortableTarget(player, target)) {
            victims.add(target);
        }
        for (LivingEntity victim : victims) {
            victim.hurt(player.damageSources().playerAttack(player), PiranhaPlantEntity.INKY_SPIT_DAMAGE);
            victim.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 100, 0, false, true));
            victim.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 100, 0, false, true));
            victim.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 100, 1, false, true));
        }

        for (int i = 1; i <= 8; i++) {
            double t = i / 8.0D;
            Vec3 pt = mouthPos.lerp(targetCenter, t);
            serverLevel.sendParticles(ParticleTypes.SQUID_INK, pt.x, pt.y, pt.z, 3, 0.18D, 0.18D, 0.18D, 0.02D);
        }
        serverLevel.sendParticles(ParticleTypes.SQUID_INK, targetCenter.x, targetCenter.y, targetCenter.z, 18, 0.55D, 0.45D, 0.55D, 0.05D);

        serverLevel.playSound(null, player.blockPosition(), SoundEvents.SQUID_SQUIRT, SoundSource.PLAYERS, 0.95F, 0.95F);
        consumeStaminaAndBoost(serverLevel, player, stack);
        st.biteCooldown = 48;
        st.biteSeq++;
    }

    private static void dropSwallowedOnReset(Player player, HandKey key) {
        ServerHandState st = SERVER_STATES.remove(key);
        if (st == null || !(player.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        if (!st.swallowedDrops.isEmpty() || st.swallowedXp > 0) {
            for (ItemStack drop : st.swallowedDrops) {
                if (!drop.isEmpty()) {
                    ItemEntity item = new ItemEntity(serverLevel, player.getX(), player.getEyeY(), player.getZ(), drop.copy());
                    item.setPickUpDelay(10);
                    serverLevel.addFreshEntity(item);
                }
            }
            if (st.swallowedXp > 0) {
                ExperienceOrb.award(serverLevel, player.position(), st.swallowedXp);
            }
        }
    }

    private static void syncStateIfNeeded(ServerPlayer player, boolean offhand, ServerHandState st) {
        int qYaw = Math.round(st.yaw * 2.0F);
        int qPitch = Math.round(st.pitch * 2.0F);
        String sig = st.biteSeq + ":" + qYaw + ":" + qPitch + ":" + st.chewingTicks + ":" + st.inhaleTicks + ":" + st.hasSpikeBall + ":" + st.hasTarget;
        if (sig.equals(st.lastSignature)) {
            return;
        }
        st.lastSignature = sig;
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        buf.writeVarInt(player.getId());
        buf.writeBoolean(offhand);
        buf.writeBoolean(true);
        buf.writeVarInt(st.biteSeq);
        buf.writeFloat(st.yaw);
        buf.writeFloat(st.pitch);
        buf.writeVarInt(st.chewingTicks);
        buf.writeVarInt(st.inhaleTicks);
        buf.writeBoolean(st.hasSpikeBall);
        buf.writeBoolean(st.hasTarget);
        NetworkManager.sendToPlayers(player.serverLevel().players(), SYNC_PORTABLE_PIRANHA_PACKET, buf);
    }

    private static void sendClearPacket(ServerPlayer player, boolean offhand) {
        if (player == null || !(player.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        sendClearPacketToLevel(serverLevel, player.getId(), offhand);
    }

    private static void sendClearPacketToLevel(ServerLevel serverLevel, int entityId, boolean offhand) {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        buf.writeVarInt(entityId);
        buf.writeBoolean(offhand);
        buf.writeBoolean(false);
        buf.writeVarInt(0);
        buf.writeFloat(0.0F);
        buf.writeFloat(0.0F);
        buf.writeVarInt(0);
        buf.writeVarInt(0);
        buf.writeBoolean(false);
        buf.writeBoolean(false);
        NetworkManager.sendToPlayers(serverLevel.players(), SYNC_PORTABLE_PIRANHA_PACKET, buf);
    }
}
