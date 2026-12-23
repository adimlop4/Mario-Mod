package net.mario.mario_overworld.powerup;

import dev.architectury.event.CompoundEventResult;
import dev.architectury.event.EventResult;
import dev.architectury.event.events.client.ClientPlayerEvent;
import dev.architectury.event.events.client.ClientRawInputEvent;
import dev.architectury.event.events.common.InteractionEvent;
import dev.architectury.event.events.common.LifecycleEvent;
import dev.architectury.event.events.common.PlayerEvent;
import dev.architectury.networking.NetworkManager;
import io.netty.buffer.Unpooled;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.mario.mario_overworld.Mario_overworld;
import net.mario.mario_overworld.item.MarioMushroomItem;
import net.mario.mario_overworld.item.MarioStarItem;
import net.mario.mario_overworld.registry.ModSounds;
import net.mario.mario_overworld.util.MarioStarPowerManager;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Gestionnaire central des Power-Ups Mario, des dimensions du joueur et du système de Réserve / Switch (touche G).
 */
public final class MarioPowerUpManager {
    public static final ResourceLocation SYNC_POWERUP_PACKET = Mario_overworld.id("sync_player_powerup");
    public static final ResourceLocation COLLECT_POWERUP_PACKET = Mario_overworld.id("collect_powerup");
    public static final ResourceLocation SWITCH_POWERUP_PACKET = Mario_overworld.id("switch_powerup");

    private static final Map<UUID, MarioPowerUpState> SERVER_STATES = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> LAST_SWITCH_GAME_TIME = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> LAST_COLLECT_GAME_TIME = new ConcurrentHashMap<>();

    public static final class MarioPowerUpState {
        private String currentPowerUpId = MarioPowerUpType.NONE.getId();
        private String reservePowerUpId = MarioPowerUpType.NONE.getId();
        private ItemStack storedItemStack = ItemStack.EMPTY;

        public String getCurrentPowerUpId() {
            return currentPowerUpId;
        }

        public void setCurrentPowerUpId(String id) {
            this.currentPowerUpId = id != null ? id : MarioPowerUpType.NONE.getId();
        }

        public String getReservePowerUpId() {
            return reservePowerUpId;
        }

        public void setReservePowerUpId(String id) {
            this.reservePowerUpId = id != null ? id : MarioPowerUpType.NONE.getId();
        }

        public ItemStack getStoredItemStack() {
            return storedItemStack;
        }

        public void setStoredItemStack(ItemStack stack) {
            this.storedItemStack = stack != null ? stack : ItemStack.EMPTY;
        }

        public void saveToTag(CompoundTag tag) {
            tag.putString("MarioCurrentPowerUp", currentPowerUpId);
            tag.putString("MarioReservePowerUp", reservePowerUpId);
            if (!storedItemStack.isEmpty()) {
                tag.put("MarioStoredPowerUpItem", storedItemStack.save(new CompoundTag()));
            }
        }

        public void loadFromTag(CompoundTag tag) {
            currentPowerUpId = tag.contains("MarioCurrentPowerUp")
                    ? tag.getString("MarioCurrentPowerUp")
                    : MarioPowerUpType.NONE.getId();
            reservePowerUpId = tag.contains("MarioReservePowerUp")
                    ? tag.getString("MarioReservePowerUp")
                    : MarioPowerUpType.NONE.getId();
            storedItemStack = tag.contains("MarioStoredPowerUpItem")
                    ? ItemStack.of(tag.getCompound("MarioStoredPowerUpItem"))
                    : ItemStack.EMPTY;
        }
    }

    private MarioPowerUpManager() {
    }

    public static void initCommon() {
        LifecycleEvent.SERVER_STOPPED.register(server -> {
            SERVER_STATES.clear();
            LAST_SWITCH_GAME_TIME.clear();
            LAST_COLLECT_GAME_TIME.clear();
        });

        PlayerEvent.PLAYER_QUIT.register(player -> {
            UUID uuid = player.getUUID();
            SERVER_STATES.remove(uuid);
            LAST_SWITCH_GAME_TIME.remove(uuid);
            LAST_COLLECT_GAME_TIME.remove(uuid);
            if (player.server != null) {
                FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
                buf.writeUUID(uuid);
                buf.writeUtf(MarioPowerUpType.NONE.getId());
                buf.writeUtf(MarioPowerUpType.NONE.getId());
                NetworkManager.sendToPlayers(
                        player.server.getPlayerList().getPlayers().stream().filter(p -> p != player).toList(),
                        SYNC_POWERUP_PACKET,
                        buf
                );
            }
        });

        PlayerEvent.PLAYER_JOIN.register(player -> {
            if (player.server != null) {
                for (ServerPlayer other : player.server.getPlayerList().getPlayers()) {
                    syncPlayerStateTo(other, player);
                }
                syncToClient(player);
            }
            player.refreshDimensions();
        });

        PlayerEvent.PLAYER_RESPAWN.register((newPlayer, conqueredEnd) -> {
            if (!conqueredEnd) {
                // À la mort, le joueur redevient Petit Mario (1 bloc de haut)
                MarioPowerUpState state = getState(newPlayer);
                state.setCurrentPowerUpId(MarioPowerUpType.NONE.getId());
                state.setStoredItemStack(ItemStack.EMPTY);
                sanitizeReserve(newPlayer);
            }
            syncToClient(newPlayer);
            newPlayer.refreshDimensions();
        });

        PlayerEvent.PLAYER_CLONE.register((oldPlayer, newPlayer, wonGame) -> {
            MarioPowerUpState oldState = SERVER_STATES.get(oldPlayer.getUUID());
            if (oldState != null) {
                if (wonGame) {
                    SERVER_STATES.put(newPlayer.getUUID(), oldState);
                } else {
                    MarioPowerUpState respawnState = new MarioPowerUpState();
                    respawnState.setCurrentPowerUpId(MarioPowerUpType.NONE.getId());
                    respawnState.setReservePowerUpId(oldState.getReservePowerUpId());
                    SERVER_STATES.put(newPlayer.getUUID(), respawnState);
                }
            }
        });

        PlayerEvent.CHANGE_DIMENSION.register((player, oldLevel, newLevel) -> {
            if (player.server != null) {
                for (ServerPlayer other : player.server.getPlayerList().getPlayers()) {
                    syncPlayerStateTo(other, player);
                }
                syncToClient(player);
            }
            player.refreshDimensions();
        });

        // 1. Clic direct sur l'entité
        InteractionEvent.INTERACT_ENTITY.register((player, entity, hand) -> {
            if (entity instanceof ItemEntity itemEntity && isPickablePowerUp(itemEntity.getItem())) {
                if (tryCollectPowerUp(player, itemEntity)) {
                    return EventResult.interruptTrue();
                }
            }
            return EventResult.pass();
        });

        // 2. Clic droit sur le bloc sous ou près du power-up
        InteractionEvent.RIGHT_CLICK_BLOCK.register((player, hand, pos, direction) -> {
            ItemEntity target = findTargetedPowerUp(player, pos);
            if (target != null && tryCollectPowerUp(player, target)) {
                return EventResult.interruptTrue();
            }
            return EventResult.pass();
        });

        // 3. Clic droit dans l'air vers le power-up avec un item en main
        InteractionEvent.RIGHT_CLICK_ITEM.register((player, hand) -> {
            ItemEntity target = findTargetedPowerUp(player, null);
            if (target != null && tryCollectPowerUp(player, target)) {
                return CompoundEventResult.interruptTrue(player.getItemInHand(hand));
            }
            return CompoundEventResult.pass();
        });

        // 4. Paquet C2S pour ramasser au clic droit main vide face au vide
        NetworkManager.registerReceiver(NetworkManager.Side.C2S, COLLECT_POWERUP_PACKET, (buf, context) -> {
            if (!buf.isReadable()) {
                return;
            }
            int entityId = buf.readVarInt();
            Player player = context.getPlayer();
            if (player instanceof ServerPlayer serverPlayer) {
                context.queue(() -> {
                    if (!serverPlayer.isAlive() || serverPlayer.isSpectator()) {
                        return;
                    }
                    long now = serverPlayer.level().getGameTime();
                    Long last = LAST_COLLECT_GAME_TIME.get(serverPlayer.getUUID());
                    if (last != null && now - last < 10L) {
                        return;
                    }
                    if (serverPlayer.level().getEntity(entityId) instanceof ItemEntity itemEntity
                            && !itemEntity.hasPickUpDelay()
                            && serverPlayer.distanceToSqr(itemEntity) <= 36.0D) {
                        if (tryCollectPowerUp(serverPlayer, itemEntity)) {
                            LAST_COLLECT_GAME_TIME.put(serverPlayer.getUUID(), now);
                        }
                    } else {
                        ItemEntity target = findTargetedPowerUp(serverPlayer, null);
                        if (target != null && !target.hasPickUpDelay() && tryCollectPowerUp(serverPlayer, target)) {
                            LAST_COLLECT_GAME_TIME.put(serverPlayer.getUUID(), now);
                        }
                    }
                });
            }
        });

        // 5. Paquet C2S pour switcher de power-up (touche G)
        NetworkManager.registerReceiver(NetworkManager.Side.C2S, SWITCH_POWERUP_PACKET, (buf, context) -> {
            Player player = context.getPlayer();
            if (player instanceof ServerPlayer serverPlayer) {
                context.queue(() -> {
                    if (!serverPlayer.isAlive() || serverPlayer.isSpectator()) {
                        return;
                    }
                    long now = serverPlayer.level().getGameTime();
                    Long last = LAST_SWITCH_GAME_TIME.get(serverPlayer.getUUID());
                    if (last != null && now - last < 10L) {
                        return;
                    }
                    LAST_SWITCH_GAME_TIME.put(serverPlayer.getUUID(), now);
                    trySwitchPowerUp(serverPlayer);
                });
            }
        });
    }

    @Environment(EnvType.CLIENT)
    public static void initClient() {
        ClientHandler.initClient();
    }

    /**
     * Envoie la requête de switch vers le serveur (appelé côté client quand la touche G est pressée).
     * Empêche l'échange inutile si le Power-Up en réserve est identique au Power-Up déjà actif
     * (et qu'aucun autre Power-Up différent n'est présent dans l'inventaire).
     */
    @Environment(EnvType.CLIENT)
    public static void requestSwitch() {
        ClientHandler.requestSwitch();
    }

    public static MarioPowerUpState getState(Player player) {
        return SERVER_STATES.computeIfAbsent(player.getUUID(), u -> new MarioPowerUpState());
    }

    public static String getPowerUpId(Player player) {
        if (player.level().isClientSide()) {
            return ClientHandler.getPowerUpId(player.getUUID());
        }
        return getState(player).getCurrentPowerUpId();
    }

    public static String getReservePowerUpId(Player player) {
        if (player.level().isClientSide()) {
            return ClientHandler.getReservePowerUpId(player.getUUID());
        }
        return getState(player).getReservePowerUpId();
    }

    @Environment(EnvType.CLIENT)
    public static String getClientCurrentPowerUp() {
        return ClientHandler.getClientCurrentPowerUp();
    }

    @Environment(EnvType.CLIENT)
    public static String getClientReservePowerUp() {
        return ClientHandler.getClientReservePowerUp();
    }

    @Environment(EnvType.CLIENT)
    public static final class ClientHandler {
        private static final Map<UUID, String> CLIENT_CURRENT_POWERUPS = new ConcurrentHashMap<>();
        private static final Map<UUID, String> CLIENT_RESERVE_POWERUPS = new ConcurrentHashMap<>();

        private ClientHandler() {
        }

        public static void initClient() {
            ClientPlayerEvent.CLIENT_PLAYER_JOIN.register(player -> {
                player.refreshDimensions();
            });

            ClientPlayerEvent.CLIENT_PLAYER_QUIT.register(player -> {
                CLIENT_CURRENT_POWERUPS.clear();
                CLIENT_RESERVE_POWERUPS.clear();
            });

            NetworkManager.registerReceiver(NetworkManager.Side.S2C, SYNC_POWERUP_PACKET, (buf, context) -> {
                UUID playerUuid = buf.readUUID();
                String pUpId = buf.readUtf();
                String resId = buf.readUtf();
                context.queue(() -> {
                    CLIENT_CURRENT_POWERUPS.put(playerUuid, pUpId);
                    CLIENT_RESERVE_POWERUPS.put(playerUuid, resId);
                    Minecraft mc = Minecraft.getInstance();
                    if (mc.level != null) {
                        Player p = mc.level.getPlayerByUUID(playerUuid);
                        if (p != null) {
                            p.refreshDimensions();
                        }
                    }
                });
            });

            // Intercepte le clic droit côté client pour ramasser un power-up ciblé
            ClientRawInputEvent.MOUSE_CLICKED_PRE.register((client, button, action, mods) -> {
                if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT && action == GLFW.GLFW_PRESS
                        && client.screen == null && client.player != null && !client.player.isSpectator()) {
                    ItemEntity target = findTargetedPowerUp(client.player, null);
                    if (target != null) {
                        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
                        buf.writeVarInt(target.getId());
                        NetworkManager.sendToServer(COLLECT_POWERUP_PACKET, buf);
                        client.player.swing(InteractionHand.MAIN_HAND);
                        return EventResult.interruptTrue();
                    }
                }
                return EventResult.pass();
            });
        }

        public static void requestSwitch() {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null) return;
            String effectiveReserveId = getEffectiveReservePowerUpId(mc.player);
            if (!MarioPowerUpType.NONE.getId().equalsIgnoreCase(effectiveReserveId)) {
                NetworkManager.sendToServer(SWITCH_POWERUP_PACKET, new FriendlyByteBuf(Unpooled.buffer()));
            } else {
                String currentId = getPowerUpId(mc.player.getUUID());
                String rawReserveId = getReservePowerUpId(mc.player.getUUID());
                if (!MarioPowerUpType.NONE.getId().equalsIgnoreCase(currentId)
                        && (currentId.equalsIgnoreCase(rawReserveId) || hasSpecificPowerUpInInventory(mc.player, currentId))) {
                    mc.player.displayClientMessage(
                            Component.translatable("message.mario_overworld.power_up_already_active"),
                            true
                    );
                }
                mc.player.level().playSound(mc.player, mc.player.blockPosition(), SoundEvents.VILLAGER_NO, SoundSource.PLAYERS, 0.6F, 1.2F);
            }
        }

        public static String getPowerUpId(UUID uuid) {
            return CLIENT_CURRENT_POWERUPS.getOrDefault(uuid, MarioPowerUpType.NONE.getId());
        }

        public static String getReservePowerUpId(UUID uuid) {
            return CLIENT_RESERVE_POWERUPS.getOrDefault(uuid, MarioPowerUpType.NONE.getId());
        }

        public static String getClientCurrentPowerUp() {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null) {
                return CLIENT_CURRENT_POWERUPS.getOrDefault(mc.player.getUUID(), MarioPowerUpType.NONE.getId());
            }
            return MarioPowerUpType.NONE.getId();
        }

        public static String getClientReservePowerUp() {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null) {
                return CLIENT_RESERVE_POWERUPS.getOrDefault(mc.player.getUUID(), MarioPowerUpType.NONE.getId());
            }
            return MarioPowerUpType.NONE.getId();
        }
    }

    public static boolean hasActivePowerUp(Player player) {
        return PlayerPowerUpData.isActive(player) || !MarioPowerUpType.NONE.getId().equalsIgnoreCase(getPowerUpId(player));
    }

    public static boolean isMiniMario(Player player) {
        return MarioPowerUpType.BLUE_MUSHROOM.getId().equalsIgnoreCase(getPowerUpId(player));
    }

    public static boolean isSuperMario(Player player) {
        return MarioPowerUpType.SUPER_MUSHROOM.getId().equalsIgnoreCase(getPowerUpId(player));
    }

    public static boolean isSmallMario(Player player) {
        return MarioPowerUpType.NONE.getId().equalsIgnoreCase(getPowerUpId(player)) && !PlayerPowerUpData.isActive(player);
    }

    public static boolean isPowerUpActive(Player player, String powerUpId) {
        if (powerUpId == null || MarioPowerUpType.NONE.getId().equalsIgnoreCase(powerUpId)) {
            return false;
        }
        return powerUpId.equalsIgnoreCase(getPowerUpId(player));
    }

    /**
     * Échelle visuelle pour le modèle 3D du joueur (PlayerRenderer) :
     * - Petit Mario (Stade 1) : utilise nativement le modèle Chibi (grosse tête et petit corps comme un bébé zombie via isBaby)
     * - Mini Mario (0.3 bloc de haut) : échelle miniature 0.18F
     * - Grand Mario (Super Mushroom, etc.) : échelle normale 1.0F
     */
    public static float getPlayerVisualScale(Player player) {
        if (isMiniMario(player)) {
            return 0.18F;
        }
        return 1.0F;
    }

    /**
     * Dimensions physiques de la hitbox du joueur (Player.getDimensions) :
     * - Petit Mario de base (Stade 1) : 0.38F large x 0.975F haut (proportions exactes d'un bébé zombie !)
     * - Mini Mario (0.3 bloc) : 0.25F large x 0.30F haut
     * - Grand Mario avec Power-Up : 0.60F large x 1.80F haut (taille adulte normale)
     */
    public static EntityDimensions getPlayerDimensions(Player player, Pose pose, EntityDimensions vanillaDimensions) {
        if (isMiniMario(player)) {
            return EntityDimensions.scalable(0.25F, 0.30F);
        }
        if (isSmallMario(player)) {
            if (pose == Pose.CROUCHING) {
                return EntityDimensions.scalable(0.38F, 0.75F);
            }
            if (pose == Pose.SWIMMING || pose == Pose.FALL_FLYING || pose == Pose.SPIN_ATTACK) {
                return EntityDimensions.scalable(0.38F, 0.50F);
            }
            return EntityDimensions.scalable(0.38F, 0.975F);
        }
        return vanillaDimensions;
    }

    /**
     * Hauteur des yeux (POV caméra) :
     * - Petit Mario (Stade 1) : 0.78F (hauteur exacte des yeux du bébé zombie)
     * - Mini Mario : 0.24F
     * - Grand Mario : 1.62F (vanilla)
     */
    public static float getPlayerEyeHeight(Player player, Pose pose, EntityDimensions dimensions, float vanillaEyeHeight) {
        if (isMiniMario(player)) {
            return 0.24F;
        }
        if (isSmallMario(player)) {
            return pose == Pose.CROUCHING ? 0.65F : 0.78F;
        }
        return vanillaEyeHeight;
    }

    /**
     * Hauteur de saut adaptée :
     * - Joueur basique (Stade 1) : saute confortablement pour atteindre facilement les blocs au-dessus de lui (0.46F)
     * - Joueur avec Power-Up (Super Mario, etc.) : saute à 2 blocs de haut (0.58F)
     * - Mini Mario (champignon bleu) : saute hyper haut (0.85F) !
     */
    public static float getPlayerJumpPower(Player player, float defaultJumpPower) {
        if (isMiniMario(player)) {
            return 0.85F; // Grand saut flottant Mini Mario (~4.5 blocs !)
        }
        if (hasActivePowerUp(player)) {
            return 0.58F; // Permet de sauter à 2 blocs de haut !
        }
        return 0.46F; // Permet d'atteindre confortablement les blocs situés 1 ou 2 blocs au-dessus de lui !
    }

    /**
     * Extrait l'identifiant de Power-Up persistant associé à un ItemStack (Super Champi, Mini Champi, etc.),
     * ou NONE si l'item est un bonus instantané (1-Up, Champignon Doré, Super Étoile) ou un objet quelconque.
     */
    public static String getPersistentPowerUpIdFromStack(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return MarioPowerUpType.NONE.getId();
        }
        if (stack.getItem() instanceof MarioMushroomItem mushroom) {
            MarioMushroomItem.MushroomType type = mushroom.getMushroomType();
            if (type == MarioMushroomItem.MushroomType.ONE_UP || type == MarioMushroomItem.MushroomType.GOLDEN) {
                return MarioPowerUpType.NONE.getId();
            }
            return type.getId();
        }
        if (stack.getItem() instanceof IMarioPowerUpItem powerUpItem) {
            MarioPowerUpType type = powerUpItem.getPowerUpType();
            return type != null ? type.getId() : MarioPowerUpType.NONE.getId();
        }
        return MarioPowerUpType.NONE.getId();
    }

    /**
     * Vérifie si un Power-Up précis est présent dans l'inventaire du joueur.
     */
    public static boolean hasSpecificPowerUpInInventory(Player player, String powerUpId) {
        if (powerUpId == null || MarioPowerUpType.NONE.getId().equalsIgnoreCase(powerUpId)) {
            return false;
        }
        MarioPowerUpType type = MarioPowerUpType.fromId(powerUpId);
        ItemStack testStack = type.createItemStack();
        if (testStack.isEmpty()) {
            return false;
        }
        Inventory inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack stack = inv.getItem(i);
            if (!stack.isEmpty() && stack.is(testStack.getItem())) {
                return true;
            }
        }
        return false;
    }

    /**
     * Recherche dans l'inventaire du joueur un Power-Up persistant DIFFÉRENT de celui actuellement actif.
     */
    public static String findAlternativePowerUpInInventory(Player player, String currentId) {
        Inventory inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack stack = inv.getItem(i);
            String candidateId = getPersistentPowerUpIdFromStack(stack);
            if (!MarioPowerUpType.NONE.getId().equalsIgnoreCase(candidateId)
                    && !candidateId.equalsIgnoreCase(currentId)) {
                return candidateId;
            }
        }
        return MarioPowerUpType.NONE.getId();
    }

    /**
     * Retourne le Power-Up réellement échangeable avec la touche G (toujours différent du Power-Up actif
     * et effectivement présent dans l'inventaire du joueur).
     */
    public static String getEffectiveReservePowerUpId(Player player) {
        String currentId = getPowerUpId(player);
        String reserveId = getReservePowerUpId(player);
        if (!MarioPowerUpType.NONE.getId().equalsIgnoreCase(reserveId)
                && !reserveId.equalsIgnoreCase(currentId)
                && hasSpecificPowerUpInInventory(player, reserveId)) {
            return reserveId;
        }
        return findAlternativePowerUpInInventory(player, currentId);
    }

    /**
     * Vérifie si le joueur possède un Power-Up de réserve valide (différent de l'actif) dans son inventaire.
     */
    public static boolean hasReserveItemInInventory(Player player) {
        return !MarioPowerUpType.NONE.getId().equalsIgnoreCase(getEffectiveReservePowerUpId(player));
    }

    /**
     * Garantit que la réserve serveur n'est JAMAIS identique au Power-Up actif :
     * si elle est identique (ou absente de l'inventaire), bascule automatiquement sur un autre Power-Up
     * différent présent dans l'inventaire, ou réinitialise la réserve à NONE.
     */
    public static void sanitizeReserve(ServerPlayer player) {
        MarioPowerUpState state = getState(player);
        String currentId = state.getCurrentPowerUpId();
        String reserveId = state.getReservePowerUpId();
        if (MarioPowerUpType.NONE.getId().equalsIgnoreCase(reserveId)
                || reserveId.equalsIgnoreCase(currentId)
                || !hasSpecificPowerUpInInventory(player, reserveId)) {
            String alt = findAlternativePowerUpInInventory(player, currentId);
            state.setReservePowerUpId(alt);
        }
    }

    /**
     * Applique un nouveau power-up au joueur.
     * Enregistre l'ancien power-up en réserve et restitue son item dans l'inventaire.
     * Si le joueur était au stade 1 (Petit Mario), sa vie est entièrement restaurée !
     */
    public static void equipPowerUp(ServerPlayer player, String newPowerUpId, ItemStack incomingItemSource) {
        MarioPowerUpState state = getState(player);
        String oldId = state.getCurrentPowerUpId();

        // Si le joueur possède déjà ce même power-up actif, on ne le réapplique pas
        if (oldId.equalsIgnoreCase(newPowerUpId)) {
            return;
        }

        // Si le joueur était au stade 1 (Petit Mario) : il récupère l'intégralité de sa vie !
        if (MarioPowerUpType.NONE.getId().equalsIgnoreCase(oldId)) {
            player.setHealth(player.getMaxHealth());
            player.getFoodData().setFoodLevel(20);
            player.getFoodData().setSaturation(5.0F);
        }

        // 1. Si le joueur avait un power-up actif distinct, celui-ci devient la réserve !
        if (!MarioPowerUpType.NONE.getId().equalsIgnoreCase(oldId) && !oldId.equalsIgnoreCase(newPowerUpId)) {
            state.setReservePowerUpId(oldId);
            MarioPowerUpType oldType = MarioPowerUpType.fromId(oldId);
            ItemStack refund = oldType.createItemStack();
            if (!refund.isEmpty()) {
                refund.setCount(1);
                if (!player.getInventory().add(refund)) {
                    player.drop(refund, false);
                }
            }
            player.level().playSound(null, player.blockPosition(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.6F, 1.2F);
        }

        // Nettoie tous les effets d'un précédent power-up
        clearPowerUpEffects(player);

        // 2. Met à jour le nouvel état et empêche la réserve d'être identique au Power-Up actif !
        state.setCurrentPowerUpId(newPowerUpId);
        ItemStack stored = incomingItemSource.copy();
        stored.setCount(1);
        state.setStoredItemStack(stored);
        sanitizeReserve(player);

        boolean isFlower = MarioPowerUpType.FIRE_FLOWER.getId().equalsIgnoreCase(newPowerUpId)
                || MarioPowerUpType.ICE_FLOWER.getId().equalsIgnoreCase(newPowerUpId);
        if (!isFlower && PlayerPowerUpData.isActive(player)) {
            PlayerPowerUpData.clearSilently(player);
        }

        // Effets visuels & sonores de transformation Mario !
        ServerLevel serverLevel = player.serverLevel();
        serverLevel.sendParticles(ParticleTypes.HAPPY_VILLAGER, player.getX(), player.getY() + 0.5D, player.getZ(), 16, 0.4D, 0.5D, 0.4D, 0.05D);
        serverLevel.sendParticles(ParticleTypes.FIREWORK, player.getX(), player.getY() + 0.6D, player.getZ(), 8, 0.3D, 0.4D, 0.3D, 0.02D);

        // Son de power-up : power_up pour les Fleurs, sinon le son champignon classique (pitch up pour Mini Mario)
        SoundEvent powerUpSound = isFlower ? ModSounds.getPowerUpFlowerSound() : ModSounds.getPowerUpSound();
        boolean isBlue = MarioPowerUpType.BLUE_MUSHROOM.getId().equalsIgnoreCase(newPowerUpId);
        float pitch = isBlue ? 1.25F : 1.0F;
        player.level().playSound(null, player.blockPosition(), powerUpSound, SoundSource.PLAYERS, 1.0F, pitch);

        player.refreshDimensions();
        syncToClient(player);
    }

    /**
     * Échange le power-up actif avec celui de réserve (touche G).
     * Garantit que le switch ne s'exécute jamais vers le même Power-Up que celui déjà actif !
     */
    public static void trySwitchPowerUp(ServerPlayer player) {
        MarioPowerUpState state = getState(player);
        String oldCurrentId = state.getCurrentPowerUpId();
        String reserveId = state.getReservePowerUpId();

        // Si la réserve est vide, identique au Power-Up actif, ou absente de l'inventaire :
        // on cherche automatiquement un autre Power-Up différent dans l'inventaire du joueur !
        if (MarioPowerUpType.NONE.getId().equalsIgnoreCase(reserveId)
                || reserveId.equalsIgnoreCase(oldCurrentId)
                || !hasSpecificPowerUpInInventory(player, reserveId)) {
            reserveId = findAlternativePowerUpInInventory(player, oldCurrentId);
            state.setReservePowerUpId(reserveId);
        }

        // Si aucun Power-Up différent n'est disponible, le switch n'a aucune utilité : on l'annule !
        if (MarioPowerUpType.NONE.getId().equalsIgnoreCase(reserveId) || reserveId.equalsIgnoreCase(oldCurrentId)) {
            if (!MarioPowerUpType.NONE.getId().equalsIgnoreCase(oldCurrentId)
                    && hasSpecificPowerUpInInventory(player, oldCurrentId)) {
                player.displayClientMessage(
                        Component.translatable("message.mario_overworld.power_up_already_active"),
                        true
                );
            }
            player.level().playSound(null, player.blockPosition(), SoundEvents.VILLAGER_NO, SoundSource.PLAYERS, 0.6F, 1.2F);
            syncToClient(player);
            return;
        }

        MarioPowerUpType reserveType = MarioPowerUpType.fromId(reserveId);
        ItemStack reserveItem = reserveType.createItemStack();
        if (reserveItem.isEmpty()) {
            return;
        }

        // Vérifie si l'item de réserve est présent dans l'inventaire
        Inventory inv = player.getInventory();
        int slotWithReserve = -1;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack stack = inv.getItem(i);
            if (!stack.isEmpty() && stack.is(reserveItem.getItem())) {
                slotWithReserve = i;
                break;
            }
        }

        if (slotWithReserve == -1) {
            player.level().playSound(null, player.blockPosition(), SoundEvents.VILLAGER_NO, SoundSource.PLAYERS, 0.6F, 1.2F);
            sanitizeReserve(player);
            syncToClient(player);
            return;
        }

        // Consomme 1 exemplaire de l'item en réserve
        inv.removeItem(slotWithReserve, 1);

        // Si le joueur était au stade 1 (Petit Mario) : il récupère l'intégralité de sa vie !
        if (MarioPowerUpType.NONE.getId().equalsIgnoreCase(oldCurrentId)) {
            player.setHealth(player.getMaxHealth());
            player.getFoodData().setFoodLevel(20);
            player.getFoodData().setSaturation(5.0F);
        }

        // Nettoie tous les effets d'un précédent power-up
        clearPowerUpEffects(player);

        // Si l'ancien power-up n'était pas NONE, on le restitue et il devient la nouvelle réserve
        if (!MarioPowerUpType.NONE.getId().equalsIgnoreCase(oldCurrentId)) {
            MarioPowerUpType oldCurrentType = MarioPowerUpType.fromId(oldCurrentId);
            ItemStack oldRefund = oldCurrentType.createItemStack();
            if (!oldRefund.isEmpty()) {
                oldRefund.setCount(1);
                if (!player.getInventory().add(oldRefund)) {
                    player.drop(oldRefund, false);
                }
            }
            state.setReservePowerUpId(oldCurrentId);
        } else {
            state.setReservePowerUpId(MarioPowerUpType.NONE.getId());
        }

        // Active le nouveau power-up et s'assure que la réserve reste cohérente
        state.setCurrentPowerUpId(reserveId);
        sanitizeReserve(player);

        if (MarioPowerUpType.FIRE_FLOWER.getId().equalsIgnoreCase(reserveId)) {
            PlayerPowerUpData.activateFromSwitch(player, PlayerPowerUpData.PowerUpType.FIRE);
        } else if (MarioPowerUpType.ICE_FLOWER.getId().equalsIgnoreCase(reserveId)) {
            PlayerPowerUpData.activateFromSwitch(player, PlayerPowerUpData.PowerUpType.ICE);
        } else if (PlayerPowerUpData.isActive(player)) {
            PlayerPowerUpData.suspendOnSwitch(player);
        }

        // Effets visuels & sonores de swap Mario (touche G)
        ServerLevel serverLevel = player.serverLevel();
        serverLevel.sendParticles(ParticleTypes.ENCHANT, player.getX(), player.getY() + 0.5D, player.getZ(), 20, 0.4D, 0.5D, 0.4D, 0.2D);
        serverLevel.sendParticles(ParticleTypes.FLASH, player.getX(), player.getY() + 0.6D, player.getZ(), 1, 0.0D, 0.0D, 0.0D, 0.0D);
        player.level().playSound(null, player.blockPosition(), ModSounds.getPowerUpSwitchSound(), SoundSource.PLAYERS, 1.0F, 1.0F);

        player.refreshDimensions();
        syncToClient(player);
    }

    /**
     * Supprime tout effet résiduel de potion lié à un précédent power-up sans effacer
     * les potions Vanilla, les balises (Beacon), le boost de Plante Piranha ni la Super Étoile.
     */
    public static void clearPowerUpEffects(ServerPlayer player) {
        if (MarioStarPowerManager.isStarActive(player)) {
            return;
        }
        net.minecraft.world.effect.MobEffect[] managed = new net.minecraft.world.effect.MobEffect[]{
                net.minecraft.world.effect.MobEffects.MOVEMENT_SPEED,
                net.minecraft.world.effect.MobEffects.JUMP,
                net.minecraft.world.effect.MobEffects.SLOW_FALLING,
                net.minecraft.world.effect.MobEffects.DAMAGE_BOOST,
                net.minecraft.world.effect.MobEffects.DAMAGE_RESISTANCE,
                net.minecraft.world.effect.MobEffects.DIG_SPEED
        };
        for (net.minecraft.world.effect.MobEffect effect : managed) {
            net.minecraft.world.effect.MobEffectInstance inst = player.getEffect(effect);
            if (inst != null && !inst.isAmbient() && (inst.isInfiniteDuration() || inst.getDuration() > 100_000)) {
                player.removeEffect(effect);
            }
        }
    }

    /**
     * Totem de protection Mario à 3 paliers :
     * Dès que le joueur subit un dégât (même 1/2 cœur Vanilla ou mob), s'il possède un power-up :
     * - Power-up avancé (Fleur de Feu, Fleur de Glace, Mini Champignon, etc.) -> régression vers Super Champignon
     * - Super Champignon -> régression vers le stade 1 (Petit Mario, 1 bloc de haut)
     * Sa vie n'est pas entamée et il reçoit des frames d'invulnérabilité Mario !
     *
     * @return true si le power-up a absorbé le coup, false si le joueur était déjà au stade 1.
     */
    public static boolean popPowerUpOnDamage(ServerPlayer player, DamageSource source) {
        boolean flowerActive = PlayerPowerUpData.isActive(player);
        MarioPowerUpState state = getState(player);
        String currentId = state.getCurrentPowerUpId();
        if (!flowerActive && MarioPowerUpType.NONE.getId().equalsIgnoreCase(currentId)) {
            return false; // Déjà au stade 1 (Petit Mario), sa vie normale prend le dégât !
        }

        boolean downgradeToSuper = flowerActive || !MarioPowerUpType.SUPER_MUSHROOM.getId().equalsIgnoreCase(currentId);
        if (flowerActive) {
            PlayerPowerUpData.clearSilently(player);
        }

        clearPowerUpEffects(player);
        if (downgradeToSuper) {
            state.setCurrentPowerUpId(MarioPowerUpType.SUPER_MUSHROOM.getId());
            state.setStoredItemStack(MarioPowerUpType.SUPER_MUSHROOM.createItemStack());
        } else {
            state.setCurrentPowerUpId(MarioPowerUpType.NONE.getId());
            state.setStoredItemStack(ItemStack.EMPTY);
        }
        sanitizeReserve(player);

        // Frames d'invulnérabilité Mario (3 secondes)
        player.invulnerableTime = 60;
        player.hurtTime = 10;

        // Effets sonores et visuels de dé-transformation Mario (perte de Power-Up)
        ServerLevel level = player.serverLevel();
        level.sendParticles(ParticleTypes.POOF, player.getX(), player.getY() + 0.5D, player.getZ(), 24, 0.35D, 0.45D, 0.35D, 0.05D);
        level.sendParticles(ParticleTypes.SMOKE, player.getX(), player.getY() + 0.5D, player.getZ(), 16, 0.3D, 0.4D, 0.3D, 0.02D);
        player.level().playSound(null, player.blockPosition(), ModSounds.getPowerUpLoseSound(), SoundSource.PLAYERS, 1.0F, 1.0F);

        player.refreshDimensions();
        syncToClient(player);
        return true;
    }

    public static void syncToClient(ServerPlayer player) {
        if (player == null || player.connection == null || player.server == null) {
            return;
        }
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        buf.writeUUID(player.getUUID());
        MarioPowerUpState state = getState(player);
        buf.writeUtf(state.getCurrentPowerUpId());
        buf.writeUtf(state.getReservePowerUpId());
        // Diffuse à tous les joueurs du serveur pour que chacun voie les dimensions et modèles exacts
        NetworkManager.sendToPlayers(player.server.getPlayerList().getPlayers(), SYNC_POWERUP_PACKET, buf);
    }

    public static void syncPlayerStateTo(ServerPlayer target, ServerPlayer recipient) {
        if (target == null || recipient == null || recipient.connection == null) {
            return;
        }
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        buf.writeUUID(target.getUUID());
        MarioPowerUpState state = getState(target);
        buf.writeUtf(state.getCurrentPowerUpId());
        buf.writeUtf(state.getReservePowerUpId());
        NetworkManager.sendToPlayer(recipient, SYNC_POWERUP_PACKET, buf);
    }

    public static boolean isPickablePowerUp(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        if (stack.getItem() instanceof MarioStarItem) {
            return false;
        }
        return stack.getItem() instanceof MarioMushroomItem || stack.getItem() instanceof IMarioPowerUpItem;
    }

    public static @Nullable ItemEntity findTargetedPowerUp(Player player, @Nullable BlockPos clickedBlock) {
        Level level = player.level();
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getViewVector(1.0F);
        double maxDist = 5.0D;
        Vec3 reach = eye.add(look.scale(maxDist));

        if (clickedBlock != null) {
            AABB blockArea = new AABB(clickedBlock).inflate(0.75D, 1.25D, 0.75D);
            List<ItemEntity> nearby = level.getEntitiesOfClass(
                    ItemEntity.class,
                    blockArea,
                    item -> item.isAlive() && !item.isRemoved() && isPickablePowerUp(item.getItem())
            );
            if (!nearby.isEmpty()) {
                nearby.sort((a, b) -> Double.compare(a.distanceToSqr(eye), b.distanceToSqr(eye)));
                return nearby.get(0);
            }
        }

        AABB searchBox = player.getBoundingBox().expandTowards(look.scale(maxDist)).inflate(1.5D);
        List<ItemEntity> items = level.getEntitiesOfClass(
                ItemEntity.class,
                searchBox,
                item -> item.isAlive() && !item.isRemoved() && isPickablePowerUp(item.getItem())
        );

        ItemEntity closest = null;
        double closestDistSq = Double.MAX_VALUE;

        for (ItemEntity item : items) {
            AABB visualBox = item.getBoundingBox().inflate(0.55D, 0.40D, 0.55D);
            Optional<Vec3> hit = visualBox.clip(eye, reach);
            if (hit.isPresent()) {
                double distSq = eye.distanceToSqr(hit.get());
                if (distSq < closestDistSq) {
                    closestDistSq = distSq;
                    closest = item;
                }
            } else {
                double distToRay = distancePointToRay(item.position().add(0, 0.25D, 0), eye, reach);
                if (distToRay < 0.50D) {
                    double distSq = eye.distanceToSqr(item.position());
                    if (distSq < closestDistSq && distSq <= maxDist * maxDist) {
                        closestDistSq = distSq;
                        closest = item;
                    }
                }
            }
        }

        return closest;
    }

    private static double distancePointToRay(Vec3 point, Vec3 rayStart, Vec3 rayEnd) {
        Vec3 ray = rayEnd.subtract(rayStart);
        double lenSq = ray.lengthSqr();
        if (lenSq < 1.0E-6) {
            return point.distanceTo(rayStart);
        }
        double t = Math.max(0.0D, Math.min(1.0D, point.subtract(rayStart).dot(ray) / lenSq));
        Vec3 proj = rayStart.add(ray.scale(t));
        return point.distanceTo(proj);
    }

    /**
     * Appelé lorsqu'un Power-Up est rangé dans l'inventaire du joueur :
     * si le joueur n'avait aucune réserve valide et que ce Power-Up est différent de celui actif,
     * il devient automatiquement la réserve [G] !
     */
    public static void onPowerUpAddedToInventory(ServerPlayer player, ItemStack addedStack) {
        String addedId = getPersistentPowerUpIdFromStack(addedStack);
        if (MarioPowerUpType.NONE.getId().equalsIgnoreCase(addedId)) {
            return;
        }
        MarioPowerUpState state = getState(player);
        String currentId = state.getCurrentPowerUpId();
        String reserveId = state.getReservePowerUpId();
        if (!addedId.equalsIgnoreCase(currentId)
                && (MarioPowerUpType.NONE.getId().equalsIgnoreCase(reserveId)
                || reserveId.equalsIgnoreCase(currentId)
                || !hasSpecificPowerUpInInventory(player, reserveId))) {
            state.setReservePowerUpId(addedId);
            syncToClient(player);
        }
    }

    public static boolean tryCollectPowerUp(Player player, @Nullable ItemEntity itemEntity) {
        if (itemEntity == null || !itemEntity.isAlive() || itemEntity.isRemoved()) {
            return false;
        }
        ItemStack stack = itemEntity.getItem();
        if (!isPickablePowerUp(stack)) {
            return false;
        }

        if (!player.level().isClientSide()) {
            ItemStack addedSample = stack.copy();
            ItemStack pickup = stack.copy();
            int originalCount = pickup.getCount();
            if (player.getInventory().add(pickup)) {
                player.level().playSound(null, player.blockPosition(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.55F, 1.25F);
                player.take(itemEntity, originalCount - pickup.getCount());
                if (pickup.isEmpty()) {
                    itemEntity.discard();
                } else {
                    itemEntity.setItem(pickup);
                }
                if (player instanceof ServerPlayer serverPlayer) {
                    onPowerUpAddedToInventory(serverPlayer, addedSample);
                }
                return true;
            }
            return false;
        }
        return true;
    }
}
