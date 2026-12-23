package net.mario.mario_overworld.util;

import dev.architectury.event.events.client.ClientPlayerEvent;
import dev.architectury.event.events.common.PlayerEvent;
import dev.architectury.networking.NetworkManager;
import io.netty.buffer.Unpooled;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.mario.mario_overworld.Mario_overworld;
import net.mario.mario_overworld.registry.ModItems;
import net.mario.mario_overworld.registry.ModSounds;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Gère :
 * 1. Le compteur de pièces Mario et de Vies 1-Up propre à chaque monde / serveur (stocké sur le Player du monde).
 * 2. Le palier de 100 pièces -> +1 Vie (1-Up) automatique.
 * 3. Le système de Totem 1-Up automatique à la mort + cœurs bonus façon Mario Odyssey/Galaxy.
 * 4. L'éjection de 5 pièces en cercle façon Super Mario Odyssey lorsque le joueur subit des dégâts.
 */
public final class MarioCoinData {
    public static final ResourceLocation SYNC_COINS_PACKET = Mario_overworld.id("sync_coins");
    public static final String PLAYER_DROPPED_COIN_TAG = "mario_dropped_by_player";
    public static final int COINS_LOST_ON_DAMAGE = 5;
    public static final int COINS_LOST_ON_DEATH = 100;
    public static final int COINS_FOR_ONE_UP = 100;

    public static int clientProgress() { return clientProgress; }
    private static volatile int clientProgress;
    private static volatile int clientCoins = 0;
    private static volatile int clientLives = 0;
    private static volatile long lastClientChangeTick = 0L;
    private static volatile int lastClientDelta = 0;
    private static volatile long lastClientOneUpTimeMs = 0L;

    private MarioCoinData() {
    }

    public static void initCommon() {
        PlayerEvent.PLAYER_JOIN.register(MarioCoinData::syncToClient);
        PlayerEvent.CHANGE_DIMENSION.register((player, oldLevel, newLevel) -> syncToClient(player));
        PlayerEvent.PLAYER_RESPAWN.register((newPlayer, conqueredEnd) -> {
            syncToClient(newPlayer, 0, false);
        });
        PlayerEvent.PLAYER_CLONE.register((oldPlayer, newPlayer, wonGame) -> {
            if (newPlayer instanceof MarioPlayerCoinAccess access) {
                access.mario_overworld$setCoins(getCoins(oldPlayer));
                access.mario_overworld$setLives(getLives(oldPlayer));
                access.mario_overworld$setOneUpProgress(getOneUpProgress(oldPlayer));
            }
        });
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
            // Réinitialise l'affichage client uniquement à la déconnexion pour éviter d'effacer
            // des paquets S2C initiaux déjà arrivés avant CLIENT_PLAYER_JOIN sur serveur dédié.
            ClientPlayerEvent.CLIENT_PLAYER_QUIT.register(player -> resetClientState());

            NetworkManager.registerReceiver(NetworkManager.Side.S2C, SYNC_COINS_PACKET, (buf, context) -> {
                int newCoins = buf.readVarInt();
                int deltaCoins = buf.readVarInt();
                int newLives = buf.readVarInt();
                boolean triggeredOneUp = buf.readBoolean();
                int progress = buf.isReadable() ? buf.readVarInt() : 0;
                context.queue(() -> {
                    clientCoins = Math.max(0, newCoins);
                    clientLives = Math.max(0, newLives);
                    clientProgress = Math.max(0, Math.min(99, progress));
                    if (deltaCoins != 0) {
                        lastClientDelta = deltaCoins;
                        lastClientChangeTick = System.currentTimeMillis();
                    }
                    if (triggeredOneUp) {
                        lastClientOneUpTimeMs = System.currentTimeMillis();
                    }
                });
            });
        }

        private static void resetClientState() {
            clientCoins = 0;
            clientLives = 0;
            clientProgress = 0;
            lastClientDelta = 0;
            lastClientChangeTick = 0L;
            lastClientOneUpTimeMs = 0L;
        }

        public static boolean isLocalPlayer(Player player) {
            return player != null && player == net.minecraft.client.Minecraft.getInstance().player;
        }
    }

    public static int getCoins(Player player) {
        if (player.level().isClientSide()) {
            return ClientHandler.isLocalPlayer(player) ? clientCoins : 0;
        }
        if (player instanceof MarioPlayerCoinAccess access) {
            return access.mario_overworld$getCoins();
        }
        return 0;
    }

    public static int getLives(Player player) {
        if (player.level().isClientSide()) {
            return ClientHandler.isLocalPlayer(player) ? clientLives : 0;
        }
        if (player instanceof MarioPlayerCoinAccess access) {
            return access.mario_overworld$getLives();
        }
        return 0;
    }

    public static void setCoins(Player player, int amount) {
        int clamped = Math.max(0, amount);
        if (player.level().isClientSide()) {
            if (ClientHandler.isLocalPlayer(player)) {
                clientCoins = clamped;
            }
            return;
        }
        int previous = getCoins(player);
        if (player instanceof MarioPlayerCoinAccess access) {
            access.mario_overworld$setCoins(clamped);
        }
        if (player instanceof ServerPlayer serverPlayer) {
            syncToClient(serverPlayer, clamped - previous, false);
        }
    }

    public static void setLives(Player player, int lives) {
        int clamped = Math.max(0, lives);
        if (player.level().isClientSide()) {
            if (ClientHandler.isLocalPlayer(player)) {
                clientLives = clamped;
            }
            return;
        }
        if (player instanceof MarioPlayerCoinAccess access) {
            access.mario_overworld$setLives(clamped);
        }
        if (player instanceof ServerPlayer serverPlayer) {
            syncToClient(serverPlayer, 0, false);
        }
    }

    public static int getOneUpProgress(Player player) {
        if (player == null || player.level().isClientSide()) {
            return 0;
        }
        if (player instanceof MarioPlayerCoinAccess access) {
            return access.mario_overworld$getOneUpProgress();
        }
        return 0;
    }

    public static void setOneUpProgress(Player player, int progress) {
        if (player == null || player.level().isClientSide()) {
            return;
        }
        if (player instanceof MarioPlayerCoinAccess access) {
            access.mario_overworld$setOneUpProgress(Math.max(0, progress));
        }
    }

    public static void markCoinEntityAsPlayerDropped(ItemEntity coinEntity) {
        if (coinEntity != null) {
            coinEntity.addTag(PLAYER_DROPPED_COIN_TAG);
        }
    }

    public static boolean isPlayerDroppedCoin(ItemEntity coinEntity) {
        if (coinEntity == null) {
            return false;
        }
        if (coinEntity.getTags().contains(PLAYER_DROPPED_COIN_TAG)) {
            return true;
        }
        ItemStack stack = coinEntity.getItem();
        return !stack.isEmpty() && stack.hasTag() && stack.getTag().getBoolean(PLAYER_DROPPED_COIN_TAG);
    }

    public static void addCoins(Player player, int delta) {
        addCoins(player, delta, true);
    }

    public static void addCoins(Player player, int delta, boolean countsForOneUp) {
        if (delta == 0) {
            return;
        }
        int previous = getCoins(player);
        int total = Math.max(0, previous + delta);

        // Double compteur : le portefeuille `coins` reste illimité pour commercer avec les Toads,
        // tandis que la jauge cachée `oneUpProgress` déclenche +1 Vie tous les 100 points légitimes.
        if (!player.level().isClientSide() && player instanceof ServerPlayer serverPlayer) {
            if (player instanceof MarioPlayerCoinAccess access) {
                access.mario_overworld$setCoins(total);
            }
            boolean triggeredOneUp = false;
            if (delta > 0 && countsForOneUp) {
                net.mario.mario_overworld.adventure.Journal.collect(serverPlayer,delta);
                int progress = getOneUpProgress(serverPlayer) + delta;
                while (progress >= COINS_FOR_ONE_UP) {
                    progress -= COINS_FOR_ONE_UP;
                    triggeredOneUp = true;
                    grantOneUp(serverPlayer);
                }
                setOneUpProgress(serverPlayer, progress);
            }
            syncToClient(serverPlayer, total - previous, triggeredOneUp);
            return;
        }
        setCoins(player, total);
    }

    public static void grantOneUp(ServerPlayer player) {
        int newLives = getLives(player) + 1;
        if (player instanceof MarioPlayerCoinAccess access) {
            access.mario_overworld$setLives(newLives);
        }

        SoundEvent oneUpSound = ModSounds.getOrNull("item.one_up.collect");
        if (oneUpSound != null) {
            player.level().playSound(null, player.blockPosition(), oneUpSound, SoundSource.PLAYERS, 0.35F, 1.0F);
        }

        // Soigne et ajoute +4 cœurs dorés bonus (Absorption II) façon Life-Up Mushroom de Mario Odyssey / Galaxy !
        player.heal(6.0F);
        player.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 2400, 1, false, true, true));

        if (player.level() instanceof ServerLevel serverLevel) {
            serverLevel.sendParticles(
                    ParticleTypes.HAPPY_VILLAGER,
                    player.getX(),
                    player.getY() + 1.1D,
                    player.getZ(),
                    18,
                    0.45D,
                    0.5D,
                    0.45D,
                    0.05D
            );
        }

        syncToClient(player, 0, true);
    }

    public static boolean tryUseOneUpTotemOnDeath(ServerPlayer player) {
        int lives = getLives(player);
        if (lives <= 0) {
            return false;
        }

        if (player instanceof MarioPlayerCoinAccess access) {
            access.mario_overworld$setLives(lives - 1);
        }

        player.setHealth(Math.max(10.0F, player.getMaxHealth() * 0.6F));
        player.removeAllEffects();
        player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 200, 1));
        player.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 600, 1));
        player.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 300, 0));

        SoundEvent oneUpSound = ModSounds.getOrNull("item.one_up.collect");
        if (oneUpSound != null) {
            player.level().playSound(null, player.blockPosition(), oneUpSound, SoundSource.PLAYERS, 0.40F, 1.0F);
        }

        if (player.level() instanceof ServerLevel serverLevel) {
            serverLevel.sendParticles(
                    ParticleTypes.TOTEM_OF_UNDYING,
                    player.getX(),
                    player.getY() + 1.0D,
                    player.getZ(),
                    45,
                    0.5D,
                    0.6D,
                    0.5D,
                    0.25D
            );
            serverLevel.sendParticles(
                    ParticleTypes.HAPPY_VILLAGER,
                    player.getX(),
                    player.getY() + 1.0D,
                    player.getZ(),
                    20,
                    0.5D,
                    0.5D,
                    0.5D,
                    0.05D
            );
        }

        syncToClient(player, 0, true);
        return true;
    }

    public static void syncToClient(ServerPlayer player) {
        syncToClient(player, 0, false);
    }

    public static void syncToClient(ServerPlayer player, int deltaCoins, boolean triggeredOneUp) {
        // Sécurité indispensable : pendant le chargement NBT initial du joueur (PlayerList#load) ou le clonage,
        // player.connection est encore null. Envoyer un paquet à ce moment provoquait "Données de joueur non valides" !
        if (player == null || player.connection == null) {
            return;
        }
        int currentCoins = getCoins(player);
        int currentLives = getLives(player);
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        buf.writeVarInt(currentCoins);
        buf.writeVarInt(deltaCoins);
        buf.writeVarInt(currentLives);
        buf.writeBoolean(triggeredOneUp);
        buf.writeVarInt(getOneUpProgress(player));
        NetworkManager.sendToPlayer(player, SYNC_COINS_PACKET, buf);
    }

    public static int getClientCoins() {
        return clientCoins;
    }

    public static int getClientLives() {
        return clientLives;
    }

    public static long getLastClientChangeTimeMs() {
        return lastClientChangeTick;
    }

    public static int getLastClientDelta() {
        return lastClientDelta;
    }

    public static long getLastClientOneUpTimeMs() {
        return lastClientOneUpTimeMs;
    }

    public static void onPlayerKilled(ServerPlayer player) {
        int currentCoins = getCoins(player);
        int newCoins = Math.max(0, currentCoins - COINS_LOST_ON_DEATH);
        if (player instanceof MarioPlayerCoinAccess access) {
            access.mario_overworld$setCoins(newCoins);
        }
        syncToClient(player, newCoins - currentCoins, false);
    }

    public static void onPlayerDamaged(ServerPlayer player) {
        int currentCoins = getCoins(player);
        int coinsToDrop = Math.min(COINS_LOST_ON_DAMAGE, currentCoins);
        if (coinsToDrop <= 0) {
            return;
        }

        setCoins(player, currentCoins - coinsToDrop);

        ServerLevel level = player.serverLevel();
        double originX = player.getX();
        double originY = player.getY() + 0.75D;
        double originZ = player.getZ();

        double baseAngle = Math.toRadians(player.getYRot());

        for (int i = 0; i < coinsToDrop; i++) {
            double angle = baseAngle + (2.0D * Math.PI * i) / coinsToDrop;
            double horizontalSpeed = 0.24D;
            double vx = Math.cos(angle) * horizontalSpeed;
            double vy = 0.34D;
            double vz = Math.sin(angle) * horizontalSpeed;

            ItemStack singleCoin = new ItemStack(ModItems.COIN.get(), 1);
            ItemEntity coinEntity = new ItemEntity(level, originX, originY, originZ, singleCoin);
            markCoinEntityAsPlayerDropped(coinEntity);
            coinEntity.setDeltaMovement(vx, vy, vz);
            coinEntity.setPickUpDelay(28);
            level.addFreshEntity(coinEntity);
        }
    }

    /**
     * Fait apparaître une ou plusieurs pièces Mario au sol avec une impulsion ascendante.
     */
    public static void spawnDroppedCoin(Level level, Vec3 pos, int count) {
        if (level.isClientSide() || count <= 0) {
            return;
        }
        for (int i = 0; i < count; i++) {
            ItemStack singleCoin = new ItemStack(ModItems.COIN.get(), 1);
            ItemEntity coinEntity = new ItemEntity(level, pos.x, pos.y + 0.3D, pos.z, singleCoin);
            double vx = (level.random.nextDouble() - 0.5D) * 0.18D;
            double vy = 0.32D;
            double vz = (level.random.nextDouble() - 0.5D) * 0.18D;
            coinEntity.setDeltaMovement(vx, vy, vz);
            coinEntity.setPickUpDelay(10);
            level.addFreshEntity(coinEntity);
        }
    }
}
