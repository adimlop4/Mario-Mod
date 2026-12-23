package net.mario.mario_overworld.util;

import dev.architectury.event.events.client.ClientPlayerEvent;
import dev.architectury.event.events.common.LifecycleEvent;
import dev.architectury.event.events.common.PlayerEvent;
import dev.architectury.event.events.common.TickEvent;
import dev.architectury.networking.NetworkManager;
import io.netty.buffer.Unpooled;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import dev.architectury.utils.Env;
import dev.architectury.utils.EnvExecutor;
import net.mario.mario_overworld.Mario_overworld;
import net.mario.mario_overworld.entity.custom.DataDrivenMarioEntity;
import net.mario.mario_overworld.entity.custom.HostileMarioEntity;
import net.mario.mario_overworld.entity.custom.PiranhaPlantEntity;
import net.mario.mario_overworld.entity.custom.ToadEntity;
import net.mario.mario_overworld.registry.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Gère le Power-Up de la Super Étoile :
 * - Durée exacte calée sur la musique : 13,5 secondes = 270 ticks (13.5 * 20).
 * - Invincibilité totale, bonus de vitesse/saut, élimination au contact des ennemis et musique dédiée.
 */
public final class MarioStarPowerManager {
    public static final ResourceLocation SYNC_STAR_PACKET = Mario_overworld.id("sync_star_power");
    /**
     * 13,5 secondes * 20 ticks/seconde = 270 ticks exactement !
     */
    public static final int STAR_DURATION_TICKS = 270;

    private static final Map<UUID, Integer> SERVER_STAR_TICKS = new ConcurrentHashMap<>();
    private static final Map<UUID, Integer> CLIENT_STAR_TICKS = new ConcurrentHashMap<>();

    private MarioStarPowerManager() {
    }

    public static void initCommon() {
        LifecycleEvent.SERVER_STOPPED.register(server -> SERVER_STAR_TICKS.clear());
        TickEvent.PLAYER_POST.register(MarioStarPowerManager::tickPlayer);
        PlayerEvent.PLAYER_QUIT.register(player -> {
            UUID uuid = player.getUUID();
            SERVER_STAR_TICKS.remove(uuid);
            if (player.server != null) {
                FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
                buf.writeUUID(uuid);
                buf.writeVarInt(0);
                buf.writeBoolean(false);
                NetworkManager.sendToPlayers(
                        player.server.getPlayerList().getPlayers().stream().filter(p -> p != player).toList(),
                        SYNC_STAR_PACKET,
                        buf
                );
            }
        });
        PlayerEvent.PLAYER_RESPAWN.register((newPlayer, conqueredEnd) -> {
            SERVER_STAR_TICKS.remove(newPlayer.getUUID());
            syncStarToClient(newPlayer, 0, false);
        });
        PlayerEvent.PLAYER_JOIN.register(player -> {
            if (player.server != null) {
                for (ServerPlayer other : player.server.getPlayerList().getPlayers()) {
                    int remaining = SERVER_STAR_TICKS.getOrDefault(other.getUUID(), 0);
                    if (remaining > 0) {
                        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
                        buf.writeUUID(other.getUUID());
                        buf.writeVarInt(remaining);
                        buf.writeBoolean(false);
                        NetworkManager.sendToPlayer(player, SYNC_STAR_PACKET, buf);
                    }
                }
            }
        });
        PlayerEvent.CHANGE_DIMENSION.register((player, oldLevel, newLevel) -> {
            if (player.server != null) {
                for (ServerPlayer other : player.server.getPlayerList().getPlayers()) {
                    int remaining = SERVER_STAR_TICKS.getOrDefault(other.getUUID(), 0);
                    if (remaining > 0) {
                        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
                        buf.writeUUID(other.getUUID());
                        buf.writeVarInt(remaining);
                        buf.writeBoolean(false);
                        NetworkManager.sendToPlayer(player, SYNC_STAR_PACKET, buf);
                    }
                }
            }
        });
    }

    @Environment(EnvType.CLIENT)
    public static void initClient() {
        ClientHandler.initClient();
    }

    public static boolean isStarActive(Player player) {
        if (player == null) {
            return false;
        }
        if (player.level().isClientSide()) {
            return CLIENT_STAR_TICKS.getOrDefault(player.getUUID(), 0) > 0;
        }
        return SERVER_STAR_TICKS.getOrDefault(player.getUUID(), 0) > 0;
    }

    @Environment(EnvType.CLIENT)
    public static int getClientStarTicks() {
        return ClientHandler.getClientStarTicks();
    }

    @Environment(EnvType.CLIENT)
    public static boolean isClientStarMusicPlaying() {
        return ClientStarMusicHandler.isStarMusicPlaying();
    }

    @Environment(EnvType.CLIENT)
    public static final class ClientHandler {
        private ClientHandler() {
        }

        public static void initClient() {
            ClientPlayerEvent.CLIENT_PLAYER_QUIT.register(player -> {
                CLIENT_STAR_TICKS.clear();
                net.mario.mario_overworld.client.compat.DynamicLightTracker.clear();
                ClientStarMusicHandler.stopStarMusicImmediately();
            });

            NetworkManager.registerReceiver(NetworkManager.Side.S2C, SYNC_STAR_PACKET, (buf, context) -> {
                UUID playerUuid = buf.readUUID();
                int remainingTicks = buf.readVarInt();
                boolean startMusic = buf.readBoolean();
                context.queue(() -> {
                    if (remainingTicks > 0) {
                        CLIENT_STAR_TICKS.put(playerUuid, remainingTicks);
                    } else {
                        CLIENT_STAR_TICKS.remove(playerUuid);
                    }
                    Minecraft mc = Minecraft.getInstance();
                    boolean isLocal = mc.player != null && mc.player.getUUID().equals(playerUuid);
                    if (isLocal) {
                        if (startMusic && remainingTicks > 0) {
                            ClientStarMusicHandler.startStarMusic(remainingTicks);
                        } else if (remainingTicks <= 0) {
                            // À la fin des 13,5s du power-up, lance le fade-out progressif au lieu de couper d'un coup !
                            ClientStarMusicHandler.fadeOutStarMusic();
                        }
                    }
                });
            });
        }

        public static int getClientStarTicks() {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null) {
                return CLIENT_STAR_TICKS.getOrDefault(mc.player.getUUID(), 0);
            }
            return 0;
        }
    }

    public static void activateStarPower(ServerPlayer player) {
        SERVER_STAR_TICKS.put(player.getUUID(), STAR_DURATION_TICKS);
        // Applique Vitesse II et Saut II exactement pendant les 270 ticks (13,5 secondes)
        player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, STAR_DURATION_TICKS, 1, false, false, true));
        player.addEffect(new MobEffectInstance(MobEffects.JUMP, STAR_DURATION_TICKS, 1, false, false, true));
        syncStarToClient(player, STAR_DURATION_TICKS, true);
    }

    private static void syncStarToClient(ServerPlayer player, int remainingTicks, boolean startMusic) {
        if (player == null || player.connection == null || player.server == null) {
            return;
        }
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        buf.writeUUID(player.getUUID());
        buf.writeVarInt(remainingTicks);
        buf.writeBoolean(startMusic);
        NetworkManager.sendToPlayers(player.server.getPlayerList().getPlayers(), SYNC_STAR_PACKET, buf);
    }

    private static void tickPlayer(Player player) {
        if (player.level().isClientSide()) {
            int ticks = CLIENT_STAR_TICKS.getOrDefault(player.getUUID(), 0);
            if (ticks > 0) {
                int nextTicks = ticks - 1;
                if (nextTicks <= 0) {
                    CLIENT_STAR_TICKS.remove(player.getUUID());
                } else {
                    CLIENT_STAR_TICKS.put(player.getUUID(), nextTicks);
                    int lightId = player.getId();
                    double lx = player.getX();
                    double ly = player.getY() + 1.0D;
                    double lz = player.getZ();
                    long gameTime = player.level().getGameTime();
                    EnvExecutor.runInEnv(Env.CLIENT, () -> () ->
                            net.mario.mario_overworld.client.compat.DynamicLightTracker.updateEntityLight(
                                    lightId, lx, ly, lz, 15, gameTime));
                }
            }
            return;
        }

        UUID uuid = player.getUUID();
        int remaining = SERVER_STAR_TICKS.getOrDefault(uuid, 0);
        if (remaining <= 0) {
            return;
        }

        remaining--;
        if (remaining <= 0) {
            SERVER_STAR_TICKS.remove(uuid);
            if (player instanceof ServerPlayer serverPlayer) {
                syncStarToClient(serverPlayer, 0, false);
            }
            return;
        }
        SERVER_STAR_TICKS.put(uuid, remaining);

        if (player.level() instanceof ServerLevel serverLevel) {
            // Particules d'étoile scintillantes autour du joueur
            serverLevel.sendParticles(
                    ParticleTypes.END_ROD,
                    player.getX(),
                    player.getY() + 1.0D,
                    player.getZ(),
                    2,
                    0.35D,
                    0.5D,
                    0.35D,
                    0.04D
            );
            if (remaining % 2 == 0) {
                serverLevel.sendParticles(
                        ParticleTypes.FIREWORK,
                        player.getX(),
                        player.getY() + 0.8D,
                        player.getZ(),
                        1,
                        0.3D,
                        0.4D,
                        0.3D,
                        0.02D
                );
            }

            // Élimine instantanément les ennemis touchés au corps-à-corps pendant l'effet Super Étoile !
            List<LivingEntity> touchedEnemies = serverLevel.getEntitiesOfClass(
                    LivingEntity.class,
                    player.getBoundingBox().inflate(0.65D),
                    e -> e != player && e.isAlive()
                            && !(e instanceof ToadEntity)
                            && !(e instanceof PiranhaPlantEntity p && p.isTamed())
                            && (e instanceof HostileMarioEntity || e instanceof PiranhaPlantEntity || e instanceof Monster)
            );
            for (LivingEntity enemy : touchedEnemies) {
                Vec3 knockDir = enemy.position().subtract(player.position()).multiply(1.0D, 0.0D, 1.0D).normalize();
                enemy.setDeltaMovement(knockDir.x * 0.8D, 0.55D, knockDir.z * 0.8D);
                enemy.hurt(player.damageSources().playerAttack(player), 100.0F);
            }
        }
    }

    @Environment(EnvType.CLIENT)
    private static final class ClientStarMusicHandler {
        private static StarMusicSoundInstance activeSound;

        public static boolean isStarMusicPlaying() {
            return activeSound != null && !activeSound.isStopped();
        }

        public static void startStarMusic(int durationTicks) {
            stopStarMusicImmediately();
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null) {
                return;
            }
            // Met en pause muette la SoundBox au lieu de l'arrêter, pour reprendre dès la fin de l'effet
            net.mario.mario_overworld.client.soundbox.SoundBoxManager.onStarPowerStarted();

            // Coupe les musiques d'ambiance vanilla
            mc.getMusicManager().stopPlaying();
            mc.getSoundManager().stop(null, SoundSource.AMBIENT);

            SoundEvent starEvent = ModSounds.getOrNull("item.super_star.theme");
            if (starEvent != null) {
                activeSound = new StarMusicSoundInstance(mc.player, starEvent, durationTicks);
                mc.getSoundManager().play(activeSound);
            }
        }

        public static void fadeOutStarMusic() {
            if (activeSound != null) {
                activeSound.beginFadeOut();
            }
        }

        public static void stopStarMusicImmediately() {
            if (activeSound != null) {
                Minecraft.getInstance().getSoundManager().stop(activeSound);
                activeSound = null;
            }
        }
    }

    @Environment(EnvType.CLIENT)
    private static final class StarMusicSoundInstance extends AbstractTickableSoundInstance {
        private static final int FADE_OUT_TICKS = 40; // 2 secondes de fondu sonore doux après les 13,5s
        private static final float MAX_STAR_VOLUME = 0.32F; // Volume adouci pour ne pas saturer au casque
        private final Player player;
        private int powerUpTicksLeft;
        private boolean fadingOut = false;
        private int fadeTicksRemaining = FADE_OUT_TICKS;

        protected StarMusicSoundInstance(Player player, SoundEvent soundEvent, int durationTicks) {
            super(soundEvent, SoundSource.RECORDS, SoundInstance.createUnseededRandom());
            this.player = player;
            this.powerUpTicksLeft = durationTicks;
            this.looping = false;
            this.delay = 0;
            this.volume = MAX_STAR_VOLUME;
            this.pitch = 1.0F;
            this.relative = true;
            this.attenuation = Attenuation.NONE;
            this.x = 0.0D;
            this.y = 0.0D;
            this.z = 0.0D;
        }

        public void beginFadeOut() {
            this.fadingOut = true;
        }

        @Override
        public boolean canStartSilent() {
            return true;
        }

        @Override
        public void tick() {
            if (this.player.isRemoved() || !this.player.isAlive()) {
                this.stop();
                net.mario.mario_overworld.client.soundbox.SoundBoxManager.onStarPowerEnded();
                return;
            }

            // Empêche toute musique Vanilla ou d'ambiance de se lancer par-dessus la musique de l'étoile
            Minecraft mc = Minecraft.getInstance();
            mc.getMusicManager().stopPlaying();
            mc.getSoundManager().stop(null, SoundSource.AMBIENT);

            if (!this.fadingOut) {
                this.powerUpTicksLeft--;
                if (this.powerUpTicksLeft <= 0) {
                    this.fadingOut = true;
                }
            } else {
                this.fadeTicksRemaining--;
                this.volume = Math.max(0.005F, MAX_STAR_VOLUME * ((float) this.fadeTicksRemaining / (float) FADE_OUT_TICKS));
                if (this.fadeTicksRemaining <= 0) {
                    this.stop();
                    net.mario.mario_overworld.client.soundbox.SoundBoxManager.onStarPowerEnded();
                }
            }
        }
    }
}
