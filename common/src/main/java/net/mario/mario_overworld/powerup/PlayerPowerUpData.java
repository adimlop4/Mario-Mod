package net.mario.mario_overworld.powerup;

import dev.architectury.event.EventResult;
import dev.architectury.event.events.client.ClientPlayerEvent;
import dev.architectury.event.events.client.ClientRawInputEvent;
import dev.architectury.event.events.client.ClientTickEvent;
import dev.architectury.event.events.common.InteractionEvent;
import dev.architectury.event.events.common.LifecycleEvent;
import dev.architectury.event.events.common.PlayerEvent;
import dev.architectury.event.events.common.TickEvent;
import dev.architectury.networking.NetworkManager;
import io.netty.buffer.Unpooled;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.mario.mario_overworld.Mario_overworld;
import net.mario.mario_overworld.client.particle.snowstorm.SnowstormParticleManager;
import net.mario.mario_overworld.client.render.MarioHeldPowerUpRenderer;
import net.mario.mario_overworld.entity.projectile.FireballProjectileEntity;
import net.mario.mario_overworld.entity.projectile.IceballProjectileEntity;
import net.mario.mario_overworld.registry.ModItems;
import net.mario.mario_overworld.registry.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AnvilBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.CraftingTableBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.FlowerPotBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.mario.mario_overworld.client.compat.DynamicLightTracker;
import net.mario.mario_overworld.util.MarioStarPowerManager;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Données Power-Up du Joueur (Option A - Fleurs de Feu & de Glace) :
 * - PowerUpType (NONE, FIRE, ICE)
 * - 15 tirs maximum (remainingShots), recharge automatique d'1 tir toutes les 5s (100 ticks)
 * - 3 points de tolérance aux coups (hitTolerance)
 * - Cooldown de 8 ticks (0.4s) entre deux tirs
 * - Synchronisation Serveur <-> Client + HUD + particules de mains
 */
public final class PlayerPowerUpData {
    public static final int MAX_SHOTS = 15;
    public static final int SHOT_RECHARGE_TICKS = 100;
    public static final int MAX_HIT_TOLERANCE = 3;
    public static final int SHOOT_COOLDOWN_TICKS = 8;

    public static final ResourceLocation SYNC_PLAYER_POWERUP_DATA_PACKET = Mario_overworld.id("sync_player_powerup_data");
    public static final ResourceLocation USE_POWERUP_PACKET = Mario_overworld.id("use_powerup");
    public static final ResourceLocation TOGGLE_HELD_BALL_PACKET = Mario_overworld.id("toggle_held_ball");

    private static final Map<UUID, State> SERVER_STATES = new ConcurrentHashMap<>();

    public enum PowerUpType {
        NONE("none"),
        FIRE("fire"),
        ICE("ice");

        private final String id;

        PowerUpType(String id) {
            this.id = id;
        }

        public String getId() {
            return this.id;
        }

        public boolean isActive() {
            return this != NONE;
        }

        public ItemStack createIconStack() {
            return switch (this) {
                case FIRE -> new ItemStack(ModItems.FIRE_FLOWER.get());
                case ICE -> new ItemStack(ModItems.ICE_FLOWER.get());
                default -> ItemStack.EMPTY;
            };
        }

        public String getMarioPowerUpId() {
            return switch (this) {
                case FIRE -> MarioPowerUpType.FIRE_FLOWER.getId();
                case ICE -> MarioPowerUpType.ICE_FLOWER.getId();
                default -> MarioPowerUpType.NONE.getId();
            };
        }

        public static PowerUpType fromId(@Nullable String id) {
            if (id == null) {
                return NONE;
            }
            for (PowerUpType type : values()) {
                if (type.id.equalsIgnoreCase(id.trim())) {
                    return type;
                }
            }
            return NONE;
        }
    }

    public static final class State {
        private PowerUpType powerUpType = PowerUpType.NONE;
        private int remainingShots = 0;
        private int rechargeTicks = 0;
        private int hitTolerance = 0;
        private int shootCooldown = 0;
        private boolean heldInHand = false;
        private boolean shotsInitialized = false;
        private long lastToggleGameTime = -100L;

        public PowerUpType getPowerUpType() {
            return this.powerUpType;
        }

        public void setPowerUpType(PowerUpType type) {
            this.powerUpType = type != null ? type : PowerUpType.NONE;
        }

        public int getRemainingShots() {
            return this.remainingShots;
        }

        public void setRemainingShots(int remainingShots) {
            this.remainingShots = Math.max(0, Math.min(MAX_SHOTS, remainingShots));
        }

        public int getRechargeTicks() {
            return this.rechargeTicks;
        }

        public void setRechargeTicks(int rechargeTicks) {
            this.rechargeTicks = Math.max(0, rechargeTicks);
        }

        public int getHitTolerance() {
            return this.hitTolerance;
        }

        public void setHitTolerance(int hitTolerance) {
            this.hitTolerance = Math.max(0, hitTolerance);
        }

        public int getShootCooldown() {
            return this.shootCooldown;
        }

        public void setShootCooldown(int shootCooldown) {
            this.shootCooldown = Math.max(0, shootCooldown);
        }

        public boolean isHeldInHand() {
            return this.heldInHand;
        }

        public void setHeldInHand(boolean heldInHand) {
            this.heldInHand = heldInHand;
        }

        public long getLastToggleGameTime() {
            return this.lastToggleGameTime;
        }

        public void setLastToggleGameTime(long lastToggleGameTime) {
            this.lastToggleGameTime = lastToggleGameTime;
        }

        public boolean hasInitializedShots() {
            return this.shotsInitialized;
        }

        public void setShotsInitialized(boolean shotsInitialized) {
            this.shotsInitialized = shotsInitialized;
        }

        public void suspendForSwitch() {
            this.powerUpType = PowerUpType.NONE;
            this.heldInHand = false;
        }

        public void reset() {
            this.powerUpType = PowerUpType.NONE;
            this.remainingShots = 0;
            this.rechargeTicks = 0;
            this.hitTolerance = 0;
            this.shootCooldown = 0;
            this.heldInHand = false;
            this.shotsInitialized = false;
        }

        public void saveToTag(CompoundTag tag) {
            tag.putString("MarioFlowerPowerUpType", this.powerUpType.getId());
            tag.putInt("MarioRemainingShots", this.remainingShots);
            tag.putInt("MarioShotRechargeTicks", this.rechargeTicks);
            tag.putInt("MarioHitTolerance", this.hitTolerance);
            tag.putInt("MarioShootCooldown", this.shootCooldown);
            tag.putBoolean("MarioHeldInHand", this.heldInHand);
            tag.putBoolean("MarioShotsInitialized", this.shotsInitialized);
        }

        public void loadFromTag(CompoundTag tag) {
            this.powerUpType = tag.contains("MarioFlowerPowerUpType")
                    ? PowerUpType.fromId(tag.getString("MarioFlowerPowerUpType"))
                    : PowerUpType.NONE;
            this.remainingShots = tag.contains("MarioRemainingShots")
                    ? Math.min(MAX_SHOTS, Math.max(0, tag.getInt("MarioRemainingShots")))
                    : 0;
            this.rechargeTicks = tag.contains("MarioShotRechargeTicks")
                    ? Math.max(0, tag.getInt("MarioShotRechargeTicks"))
                    : 0;
            this.hitTolerance = tag.contains("MarioHitTolerance") ? Math.max(0, tag.getInt("MarioHitTolerance")) : 0;
            this.shootCooldown = tag.contains("MarioShootCooldown") ? Math.max(0, tag.getInt("MarioShootCooldown")) : 0;
            this.heldInHand = tag.contains("MarioHeldInHand") && tag.getBoolean("MarioHeldInHand");
            this.shotsInitialized = tag.contains("MarioShotsInitialized")
                    ? tag.getBoolean("MarioShotsInitialized")
                    : this.powerUpType.isActive();
            if (this.powerUpType == PowerUpType.NONE || this.hitTolerance <= 0) {
                if (this.shotsInitialized) {
                    this.suspendForSwitch();
                } else {
                    this.reset();
                }
            }
        }
    }

    @Environment(EnvType.CLIENT)
    public record ClientState(
            PowerUpType powerUpType,
            int remainingShots,
            int hitTolerance,
            boolean heldInHand,
            int rechargeTicks,
            long syncGameTick
    ) {
        public static final ClientState EMPTY = new ClientState(PowerUpType.NONE, 0, 0, false, 0, 0L);

        /**
         * Progression (0.0 - 1.0) de la recharge du prochain tir, interpolée côté client sur le temps de jeu
         * (et non l'horloge réelle) : elle se fige donc quand le jeu est en pause.
         */
        public float rechargeProgress() {
            if (this.remainingShots >= MAX_SHOTS) {
                return 1.0F;
            }
            Minecraft mc = Minecraft.getInstance();
            if (mc.level == null) {
                return Math.min(1.0F, this.rechargeTicks / (float) SHOT_RECHARGE_TICKS);
            }
            float elapsedTicks = Math.max(0.0F, (mc.level.getGameTime() - this.syncGameTick) + mc.getFrameTime());
            return Math.min(1.0F, (this.rechargeTicks + elapsedTicks) / (float) SHOT_RECHARGE_TICKS);
        }
    }

    private PlayerPowerUpData() {
    }

    public static void initCommon() {
        LifecycleEvent.SERVER_STOPPED.register(server -> SERVER_STATES.clear());

        TickEvent.SERVER_POST.register(PlayerPowerUpData::tickServer);

        PlayerEvent.PLAYER_JOIN.register(player -> {
            if (player.server != null) {
                for (ServerPlayer other : player.server.getPlayerList().getPlayers()) {
                    syncStateTo(other, player);
                }
                syncToAll(player);
            }
        });

        PlayerEvent.PLAYER_QUIT.register(player -> {
            UUID uuid = player.getUUID();
            SERVER_STATES.remove(uuid);
            if (player.server != null) {
                FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
                buf.writeUUID(uuid);
                buf.writeVarInt(PowerUpType.NONE.ordinal());
                buf.writeVarInt(0);
                buf.writeVarInt(0);
                buf.writeBoolean(false);
                buf.writeVarInt(0);
                NetworkManager.sendToPlayers(
                        player.server.getPlayerList().getPlayers().stream().filter(p -> p != player).toList(),
                        SYNC_PLAYER_POWERUP_DATA_PACKET,
                        buf
                );
            }
        });

        PlayerEvent.PLAYER_RESPAWN.register((newPlayer, conqueredEnd) -> {
            if (!conqueredEnd) {
                getState(newPlayer).reset();
            }
            syncToAll(newPlayer);
        });

        PlayerEvent.PLAYER_CLONE.register((oldPlayer, newPlayer, wonGame) -> {
            State oldState = SERVER_STATES.get(oldPlayer.getUUID());
            if (oldState != null) {
                if (wonGame) {
                    SERVER_STATES.put(newPlayer.getUUID(), oldState);
                } else {
                    State fresh = new State();
                    SERVER_STATES.put(newPlayer.getUUID(), fresh);
                }
            }
        });

        PlayerEvent.CHANGE_DIMENSION.register((player, oldLevel, newLevel) -> {
            if (player.server != null) {
                for (ServerPlayer other : player.server.getPlayerList().getPlayers()) {
                    syncStateTo(other, player);
                }
                syncToAll(player);
            }
        });

        // Clic droit à mains nues sur un bloc non interactif -> sort/range la boule stylée dans la main (au lieu de tirer !)
        InteractionEvent.RIGHT_CLICK_BLOCK.register((player, hand, pos, direction) -> {
            if (!player.level().isClientSide()
                    && hand == InteractionHand.MAIN_HAND
                    && player.getMainHandItem().isEmpty()
                    && player instanceof ServerPlayer serverPlayer
                    && isActive(serverPlayer)
                    && !player.isShiftKeyDown()
                    && !isInteractiveBlock(player.level(), pos)) {
                if (toggleHeldInHand(serverPlayer)) {
                    return EventResult.interruptTrue();
                }
            }
            return EventResult.pass();
        });

        NetworkManager.registerReceiver(NetworkManager.Side.C2S, USE_POWERUP_PACKET, (buf, context) -> {
            Player player = context.getPlayer();
            if (player instanceof ServerPlayer serverPlayer) {
                context.queue(() -> tryShoot(serverPlayer));
            }
        });

        NetworkManager.registerReceiver(NetworkManager.Side.C2S, TOGGLE_HELD_BALL_PACKET, (buf, context) -> {
            Player player = context.getPlayer();
            if (player instanceof ServerPlayer serverPlayer) {
                context.queue(() -> toggleHeldInHand(serverPlayer));
            }
        });
    }

    @Environment(EnvType.CLIENT)
    public static void initClient() {
        ClientHandler.initClient();
    }

    @Environment(EnvType.CLIENT)
    public static void requestUsePowerUp() {
        ClientHandler.requestUsePowerUp();
    }

    @Environment(EnvType.CLIENT)
    public static void requestToggleHeldBall() {
        ClientHandler.requestToggleHeldBall();
    }

    @Environment(EnvType.CLIENT)
    public static ClientState getClientLocalState() {
        return ClientHandler.getClientLocalState();
    }

    @Environment(EnvType.CLIENT)
    public static final class ClientHandler {
        private static final Map<UUID, ClientState> CLIENT_STATES = new ConcurrentHashMap<>();

        private ClientHandler() {
        }

        public static void initClient() {
            ClientPlayerEvent.CLIENT_PLAYER_QUIT.register(player -> CLIENT_STATES.clear());

            NetworkManager.registerReceiver(NetworkManager.Side.S2C, SYNC_PLAYER_POWERUP_DATA_PACKET, (buf, context) -> {
                UUID uuid = buf.readUUID();
                int typeOrd = buf.readVarInt();
                int remainingShots = buf.readVarInt();
                int hitTolerance = buf.readVarInt();
                boolean heldInHand = buf.readBoolean();
                int rechargeTicks = buf.readVarInt();
                PowerUpType[] values = PowerUpType.values();
                PowerUpType type = (typeOrd >= 0 && typeOrd < values.length) ? values[typeOrd] : PowerUpType.NONE;
                context.queue(() -> {
                    Minecraft syncMc = Minecraft.getInstance();
                    long syncGameTick = syncMc.level != null ? syncMc.level.getGameTime() : 0L;
                    CLIENT_STATES.put(uuid, new ClientState(type, remainingShots, hitTolerance, heldInHand, rechargeTicks, syncGameTick));
                    Minecraft mc = Minecraft.getInstance();
                    if (mc.level != null) {
                        Player p = mc.level.getPlayerByUUID(uuid);
                        if (p != null) {
                            p.refreshDimensions();
                            int starLight = MarioStarPowerManager.isStarActive(p) ? 15 : 0;
                            if (starLight <= 0 && (type != PowerUpType.FIRE || !heldInHand || !p.getMainHandItem().isEmpty() || p.isInWater())) {
                                DynamicLightTracker.removeEntityLight(p.getId());
                            }
                        }
                    }
                });
            });

            // Clic droit à mains nues (dans le vide ou sur bloc non interactif) -> sort/range la boule en main (mode torche pour Feu)
            ClientRawInputEvent.MOUSE_CLICKED_PRE.register((client, button, action, mods) -> {
                if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT
                        && action == GLFW.GLFW_PRESS
                        && client.screen == null
                        && client.player != null
                        && !client.player.isSpectator()
                        && client.player.getMainHandItem().isEmpty()
                        && isActive(client.player)
                        && MarioPowerUpManager.findTargetedPowerUp(client.player, null) == null) {
                    HitResult hit = client.hitResult;
                    if (hit instanceof EntityHitResult) {
                        return EventResult.pass();
                    }
                    if (hit instanceof BlockHitResult blockHit && blockHit.getType() == HitResult.Type.BLOCK) {
                        if (client.player.isShiftKeyDown() || isInteractiveBlock(client.level, blockHit.getBlockPos())) {
                            return EventResult.pass();
                        }
                    }
                    requestToggleHeldBall();
                    client.player.swing(InteractionHand.MAIN_HAND);
                    return EventResult.interruptTrue();
                }
                return EventResult.pass();
            });

            // Particules subtiles autour des mains + lumière dynamique pour la boule de feu tenue en main
            ClientTickEvent.CLIENT_POST.register(ClientHandler::tickClient);
        }

        public static void requestUsePowerUp() {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null && isActive(mc.player)) {
                NetworkManager.sendToServer(USE_POWERUP_PACKET, new FriendlyByteBuf(Unpooled.buffer()));
            }
        }

        public static void requestToggleHeldBall() {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null && isActive(mc.player)) {
                NetworkManager.sendToServer(TOGGLE_HELD_BALL_PACKET, new FriendlyByteBuf(Unpooled.buffer()));
            }
        }

        public static PowerUpType getPowerUpType(UUID uuid) {
            return CLIENT_STATES.getOrDefault(uuid, ClientState.EMPTY).powerUpType();
        }

        public static int getRemainingShots(UUID uuid) {
            return CLIENT_STATES.getOrDefault(uuid, ClientState.EMPTY).remainingShots();
        }

        public static int getHitTolerance(UUID uuid) {
            return CLIENT_STATES.getOrDefault(uuid, ClientState.EMPTY).hitTolerance();
        }

        public static boolean isHeldInHand(UUID uuid) {
            return CLIENT_STATES.getOrDefault(uuid, ClientState.EMPTY).heldInHand();
        }

        public static ClientState getClientLocalState() {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null) {
                return ClientState.EMPTY;
            }
            return CLIENT_STATES.getOrDefault(mc.player.getUUID(), ClientState.EMPTY);
        }

        private static void tickClient(Minecraft mc) {
            if (mc.level == null) {
                SnowstormParticleManager.tickClient(mc);
                MarioHeldPowerUpRenderer.tickFirstPersonSnowstorm(PowerUpType.NONE);
                return;
            }
            if (mc.isPaused()) {
                return;
            }
            PowerUpType localFirstPersonBall = PowerUpType.NONE;
            long gameTime = mc.level.getGameTime();
            for (Player player : mc.level.players()) {
                int starLight = (player.isAlive() && !player.isSpectator() && MarioStarPowerManager.isStarActive(player)) ? 15 : 0;
                PowerUpType type = PlayerPowerUpData.getPowerUpType(player);
                boolean activeFlower = type.isActive() && player.isAlive() && !player.isSpectator() && !player.isInvisible();
                boolean holdingBall = activeFlower && isHoldingBallInHand(player);
                int fireLight = (holdingBall && type == PowerUpType.FIRE && !player.isInWater()) ? 14 : 0;
                int combinedLight = Math.max(starLight, fireLight);
                if (combinedLight > 0) {
                    DynamicLightTracker.updateEntityLight(
                            player.getId(),
                            player.getX(),
                            player.getY() + player.getEyeHeight() * 0.85D,
                            player.getZ(),
                            combinedLight,
                            gameTime
                    );
                } else {
                    DynamicLightTracker.removeEntityLight(player.getId());
                }

                if (!activeFlower) {
                    continue;
                }

                boolean isFire = type == PowerUpType.FIRE;
                boolean isIce = type == PowerUpType.ICE;
                double yawRad = Math.toRadians(player.yBodyRot);
                double rightX = -Math.cos(yawRad);
                double rightZ = -Math.sin(yawRad);
                double forwardX = -Math.sin(yawRad);
                double forwardZ = Math.cos(yawRad);
                double handY = player.getY() + player.getBbHeight() * (holdingBall ? 0.64D : 0.56D);

                if (holdingBall) {
                    boolean isLocalFirstPerson = player == mc.player && mc.options.getCameraType().isFirstPerson();
                    if (isLocalFirstPerson) {
                        localFirstPersonBall = type;
                    } else {
                        int mainSign = player.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT ? 1 : -1;
                        double bx = player.getX() + rightX * (0.36D * mainSign) + forwardX * 0.32D;
                        double bz = player.getZ() + rightZ * (0.36D * mainSign) + forwardZ * 0.32D;
                        SnowstormParticleManager.updateFireOrIceEmitters(
                                "held_" + type.getId() + ":" + player.getId(),
                                isIce,
                                bx, handY, bz,
                                0.72F, 0.65F
                        );
                    }
                    continue;
                }

                if (player.tickCount % 3 != 0) {
                    continue;
                }
                ParticleOptions particle = isFire ? ParticleTypes.SMALL_FLAME : ParticleTypes.SNOWFLAKE;
                for (int side : new int[]{-1, 1}) {
                    if (player.getRandom().nextFloat() < 0.65F) {
                        double px = player.getX() + rightX * (0.34D * side) + forwardX * 0.22D + (player.getRandom().nextDouble() - 0.5D) * 0.08D;
                        double py = handY + (player.getRandom().nextDouble() - 0.5D) * 0.12D;
                        double pz = player.getZ() + rightZ * (0.34D * side) + forwardZ * 0.22D + (player.getRandom().nextDouble() - 0.5D) * 0.08D;
                        mc.level.addParticle(particle, px, py, pz, 0.0D, 0.015D, 0.0D);
                    }
                }
            }
            MarioHeldPowerUpRenderer.tickFirstPersonSnowstorm(localFirstPersonBall);
            SnowstormParticleManager.tickClient(mc);
        }
    }

    private static void tickServer(MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            State state = getState(player);
            if (state.getShootCooldown() > 0) {
                state.setShootCooldown(state.getShootCooldown() - 1);
            }
            if (state.getPowerUpType().isActive() && state.getRemainingShots() < MAX_SHOTS) {
                int nextRecharge = state.getRechargeTicks() + 1;
                if (nextRecharge >= SHOT_RECHARGE_TICKS) {
                    state.setRechargeTicks(0);
                    state.setRemainingShots(state.getRemainingShots() + 1);
                    syncToAll(player);
                } else {
                    state.setRechargeTicks(nextRecharge);
                }
            } else if (state.getRechargeTicks() != 0) {
                state.setRechargeTicks(0);
            }
        }
    }

    private static boolean isInteractiveBlock(@Nullable Level level, BlockPos pos) {
        if (level == null) {
            return false;
        }
        BlockState state = level.getBlockState(pos);
        if (state.hasBlockEntity()) {
            return true;
        }
        return state.getBlock() instanceof DoorBlock
                || state.getBlock() instanceof TrapDoorBlock
                || state.getBlock() instanceof FenceGateBlock
                || state.getBlock() instanceof ButtonBlock
                || state.getBlock() instanceof LeverBlock
                || state.getBlock() instanceof FlowerPotBlock
                || state.getBlock() instanceof CraftingTableBlock
                || state.getBlock() instanceof AnvilBlock
                || state.getBlock() instanceof BedBlock;
    }

    public static State getState(Player player) {
        return SERVER_STATES.computeIfAbsent(player.getUUID(), u -> new State());
    }

    public static PowerUpType getPowerUpType(Player player) {
        if (player.level().isClientSide()) {
            return ClientHandler.getPowerUpType(player.getUUID());
        }
        return getState(player).getPowerUpType();
    }

    public static int getRemainingShots(Player player) {
        if (player.level().isClientSide()) {
            return ClientHandler.getRemainingShots(player.getUUID());
        }
        return getState(player).getRemainingShots();
    }

    public static int getHitTolerance(Player player) {
        if (player.level().isClientSide()) {
            return ClientHandler.getHitTolerance(player.getUUID());
        }
        return getState(player).getHitTolerance();
    }

    public static boolean consumeFlowerHit(ServerPlayer player) {
        State state = getState(player);
        if (!state.getPowerUpType().isActive() || state.getHitTolerance() <= 1) {
            return false;
        }
        state.setHitTolerance(state.getHitTolerance() - 1);
        player.invulnerableTime = 40;
        player.hurtTime = 10;
        ServerLevel level = player.serverLevel();
        ParticleOptions p = state.getPowerUpType() == PowerUpType.ICE ? ParticleTypes.SNOWFLAKE : ParticleTypes.FLAME;
        level.sendParticles(p, player.getX(), player.getY() + 0.8D, player.getZ(), 12, 0.3D, 0.4D, 0.3D, 0.04D);
        player.level().playSound(null, player.blockPosition(), ModSounds.getPowerDownSound(), SoundSource.PLAYERS, 0.75F, 1.45F);
        syncToAll(player);
        return true;
    }

    public static boolean isHeldInHand(Player player) {
        if (player == null) {
            return false;
        }
        if (player.level().isClientSide()) {
            return ClientHandler.isHeldInHand(player.getUUID());
        }
        return getState(player).isHeldInHand();
    }

    public static boolean isHoldingBallInHand(@Nullable Player player) {
        return player != null
                && player.isAlive()
                && !player.isSpectator()
                && isActive(player)
                && isHeldInHand(player)
                && player.getMainHandItem().isEmpty();
    }

    public static int getHeldFireballLightLevel(@Nullable Player player) {
        return (isHoldingBallInHand(player) && getPowerUpType(player) == PowerUpType.FIRE && !player.isInWater()) ? 14 : 0;
    }

    public static boolean isActive(Player player) {
        return getPowerUpType(player).isActive();
    }

    /**
     * Bascule l'affichage stylé de la Boule de Feu / Glace dans la main vide du joueur (clic droit à mains nues).
     * Une Boule de Feu tenue en main sert de torche dynamique dans le noir !
     */
    public static boolean toggleHeldInHand(ServerPlayer player) {
        if (player == null || player.isSpectator() || !player.isAlive() || !isActive(player)) {
            return false;
        }
        State state = getState(player);
        long now = player.level().getGameTime();
        if (now - state.getLastToggleGameTime() < 3L) {
            return false;
        }
        state.setLastToggleGameTime(now);
        boolean nextHeld = !state.isHeldInHand();
        state.setHeldInHand(nextHeld);

        if (nextHeld) {
            if (state.getPowerUpType() == PowerUpType.FIRE) {
                player.level().playSound(null, player.blockPosition(), ModSounds.getFireballShootSound(), SoundSource.PLAYERS, 0.55F, 1.35F);
            } else {
                player.level().playSound(null, player.blockPosition(), ModSounds.getIceballShootSound(), SoundSource.PLAYERS, 0.55F, 1.35F);
            }
        } else {
            player.level().playSound(null, player.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.45F, 1.4F);
        }

        syncToAll(player);
        return true;
    }

    /**
     * Active un Power-Up Fleur (FIRE ou ICE) sur le joueur :
     * restaure 24 tirs, 3 de tolérance, et joue mario_overworld:power_up.
     */
    public static void activatePowerUp(ServerPlayer player, PowerUpType type, @Nullable ItemStack sourceStack) {
        if (type == null || type == PowerUpType.NONE) {
            return;
        }
        State state = getState(player);
        state.setPowerUpType(type);
        state.setRemainingShots(MAX_SHOTS);
        state.setHitTolerance(MAX_HIT_TOLERANCE);
        state.setShootCooldown(0);
        state.setShotsInitialized(true);

        String targetMarioId = type.getMarioPowerUpId();
        String currentMarioId = MarioPowerUpManager.getPowerUpId(player);
        if (!targetMarioId.equalsIgnoreCase(currentMarioId)) {
            ItemStack stack = (sourceStack != null && !sourceStack.isEmpty()) ? sourceStack : type.createIconStack();
            MarioPowerUpManager.equipPowerUp(player, targetMarioId, stack);
        } else {
            // Déjà dans cette forme de fleur : on restaure 24 tirs / 3 de tolérance + son & particules
            ServerLevel serverLevel = player.serverLevel();
            serverLevel.sendParticles(ParticleTypes.HAPPY_VILLAGER, player.getX(), player.getY() + 0.5D, player.getZ(), 14, 0.4D, 0.5D, 0.4D, 0.05D);
            player.level().playSound(null, player.blockPosition(), ModSounds.getPowerUpFlowerSound(), SoundSource.PLAYERS, 1.0F, 1.0F);
        }

        player.refreshDimensions();
        syncToAll(player);
    }

    /**
     * Appelé lorsque le joueur bascule sur une Fleur depuis sa réserve [G].
     * Préserve les tirs restants et le cooldown de tir existants pour éviter tout contournement via switch.
     */
    public static void activateFromSwitch(ServerPlayer player, PowerUpType type) {
        if (type == null || type == PowerUpType.NONE) {
            suspendOnSwitch(player);
            return;
        }
        State state = getState(player);
        state.setPowerUpType(type);
        if (!state.hasInitializedShots()) {
            state.setRemainingShots(MAX_SHOTS);
            state.setShotsInitialized(true);
        }
        if (state.getHitTolerance() <= 0) {
            state.setHitTolerance(MAX_HIT_TOLERANCE);
        }
        syncToAll(player);
    }

    public static void suspendOnSwitch(ServerPlayer player) {
        State state = getState(player);
        state.suspendForSwitch();
        syncToAll(player);
    }

    public static void clearSilently(ServerPlayer player) {
        State state = getState(player);
        state.reset();
        syncToAll(player);
    }

    /**
     * Tente de tirer une Boule de Feu ou de Glace (touche R).
     */
    public static boolean tryShoot(ServerPlayer player) {
        if (player.isSpectator() || !player.isAlive()) {
            return false;
        }
        State state = getState(player);
        PowerUpType type = state.getPowerUpType();
        if (!type.isActive() || state.getRemainingShots() <= 0 || state.getShootCooldown() > 0) {
            return false;
        }

        Level level = player.level();
        Vec3 look = player.getLookAngle();
        Vec3 spawnPos = new Vec3(
                player.getX() + look.x * 0.55D,
                player.getEyeY() - 0.2D,
                player.getZ() + look.z * 0.55D
        );

        if (type == PowerUpType.FIRE) {
            FireballProjectileEntity fireball = new FireballProjectileEntity(level, player);
            fireball.setPos(spawnPos.x, spawnPos.y, spawnPos.z);
            fireball.launchFrom(player, look, 1.15F);
            level.addFreshEntity(fireball);
            level.playSound(null, player.blockPosition(), ModSounds.getFireballShootSound(), SoundSource.PLAYERS, 0.85F, 1.0F);
        } else {
            IceballProjectileEntity iceball = new IceballProjectileEntity(level, player);
            iceball.setPos(spawnPos.x, spawnPos.y, spawnPos.z);
            iceball.launchFrom(player, look, 1.15F);
            level.addFreshEntity(iceball);
            level.playSound(null, player.blockPosition(), ModSounds.getIceballShootSound(), SoundSource.PLAYERS, 0.85F, 1.0F);
        }

        state.setShootCooldown(SHOOT_COOLDOWN_TICKS);
        int nextShots = Math.max(0, state.getRemainingShots() - 1);
        state.setRemainingShots(nextShots);
        syncToAll(player);
        return true;
    }

    /**
     * Met à jour hitTolerance lorsque le joueur subit des dégâts d'une source hostile.
     * - >= 5.0f (2.5 cœurs) : hitTolerance tombe directement à 0
     * - >= 2.0f (1 cœur) : hitTolerance perd 1
     * - Si hitTolerance <= 0 : perte du Power-Up + son power_down + fumée
     */
    public static void onPlayerDamaged(ServerPlayer player, DamageSource source, float amount) {
        State state = getState(player);
        if (!state.getPowerUpType().isActive()) {
            return;
        }
        if (amount < 2.0F || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return;
        }
        if (!isHostileDamageSource(source, player)) {
            return;
        }

        if (amount >= 5.0F) {
            state.setHitTolerance(0);
        } else {
            state.setHitTolerance(state.getHitTolerance() - 1);
        }

        if (state.getHitTolerance() <= 0) {
            loseFlowerPowerUp(player, true);
        } else {
            syncToAll(player);
        }
    }

    private static boolean isHostileDamageSource(DamageSource source, Player player) {
        if (source.getEntity() == player) {
            return false;
        }
        if (source.getEntity() != null) {
            return true;
        }
        return !source.is(DamageTypeTags.IS_FALL)
                && !source.is(DamageTypeTags.IS_DROWNING)
                && !source.is(DamageTypes.STARVE);
    }

    public static void loseFlowerPowerUp(ServerPlayer player, boolean playPowerDownEffects) {
        State state = getState(player);
        state.reset();

        String marioId = MarioPowerUpManager.getPowerUpId(player);
        if (MarioPowerUpType.FIRE_FLOWER.getId().equalsIgnoreCase(marioId)
                || MarioPowerUpType.ICE_FLOWER.getId().equalsIgnoreCase(marioId)) {
            MarioPowerUpManager.MarioPowerUpState mState = MarioPowerUpManager.getState(player);
            mState.setCurrentPowerUpId(MarioPowerUpType.NONE.getId());
            mState.setStoredItemStack(ItemStack.EMPTY);
            MarioPowerUpManager.clearPowerUpEffects(player);
            MarioPowerUpManager.sanitizeReserve(player);
            MarioPowerUpManager.syncToClient(player);
        }

        if (playPowerDownEffects) {
            ServerLevel serverLevel = player.serverLevel();
            serverLevel.sendParticles(ParticleTypes.SMOKE, player.getX(), player.getY() + 0.6D, player.getZ(), 18, 0.3D, 0.45D, 0.3D, 0.03D);
            serverLevel.sendParticles(ParticleTypes.LARGE_SMOKE, player.getX(), player.getY() + 0.6D, player.getZ(), 8, 0.25D, 0.35D, 0.25D, 0.02D);
            player.level().playSound(null, player.blockPosition(), ModSounds.getPowerDownSound(), SoundSource.PLAYERS, 1.0F, 1.0F);
        }

        player.refreshDimensions();
        syncToAll(player);
    }

    public static void syncToAll(ServerPlayer player) {
        if (player == null || player.connection == null || player.server == null) {
            return;
        }
        FriendlyByteBuf buf = buildSyncPacket(player);
        NetworkManager.sendToPlayers(player.server.getPlayerList().getPlayers(), SYNC_PLAYER_POWERUP_DATA_PACKET, buf);
    }

    public static void syncStateTo(ServerPlayer target, ServerPlayer recipient) {
        if (target == null || recipient == null || recipient.connection == null) {
            return;
        }
        FriendlyByteBuf buf = buildSyncPacket(target);
        NetworkManager.sendToPlayer(recipient, SYNC_PLAYER_POWERUP_DATA_PACKET, buf);
    }

    private static FriendlyByteBuf buildSyncPacket(ServerPlayer player) {
        State state = getState(player);
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        buf.writeUUID(player.getUUID());
        buf.writeVarInt(state.getPowerUpType().ordinal());
        buf.writeVarInt(state.getRemainingShots());
        buf.writeVarInt(state.getHitTolerance());
        buf.writeBoolean(state.isHeldInHand());
        buf.writeVarInt(state.getRechargeTicks());
        return buf;
    }
}
