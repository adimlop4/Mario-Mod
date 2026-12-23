package net.mario.mario_overworld.shop;

import dev.architectury.networking.NetworkManager;
import io.netty.buffer.Unpooled;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.mario.mario_overworld.Mario_overworld;
import net.mario.mario_overworld.entity.custom.ToadEntity;
import net.mario.mario_overworld.item.MarioCoinItem;
import net.mario.mario_overworld.registry.ModBlocks;
import net.mario.mario_overworld.registry.ModItems;
import net.mario.mario_overworld.util.MarioCoinData;
import net.minecraft.client.Minecraft;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;

import java.util.ArrayList;
import java.util.List;

/**
 * Gestionnaire réseau et logique serveur/client de la Boutique Toad (style Super Mario Odyssey).
 * Remplace le trading villageois vanilla par un magasin visuel à paiement direct en Pièces Mario.
 */
public final class ToadShopManager {
    public static final ResourceLocation OPEN_SHOP_PACKET = Mario_overworld.id("toad_shop_open");
    public static final ResourceLocation BUY_ITEM_PACKET = Mario_overworld.id("toad_shop_buy");
    public static final ResourceLocation SYNC_SHOP_PACKET = Mario_overworld.id("toad_shop_sync");
    public static final ResourceLocation CLOSE_SHOP_PACKET = Mario_overworld.id("toad_shop_close");
    public static final ResourceLocation FORCE_CLOSE_SHOP_PACKET = Mario_overworld.id("toad_shop_force_close");

    public static final int CAT_ALL = 0;
    public static final int CAT_POWERUPS = 1;
    public static final int CAT_BLOCKS = 2;
    public static final int CAT_FOOD = 3;

    public record ShopItem(
            int offerIndex,
            ItemStack result,
            int coinPrice,
            int uses,
            int maxUses,
            int category
    ) {
        public int remainingStock() {
            return Math.max(0, maxUses - uses);
        }

        public boolean isOutOfStock() {
            return remainingStock() <= 0;
        }
    }

    private ToadShopManager() {
    }

    public static void initCommon() {
        NetworkManager.registerReceiver(NetworkManager.Side.C2S, BUY_ITEM_PACKET, (buf, context) -> {
            int entityId = buf.readVarInt();
            int offerIndex = buf.readVarInt();
            int quantity = buf.readVarInt();
            context.queue(() -> {
                if (context.getPlayer() instanceof ServerPlayer player) {
                    handleBuyRequest(player, entityId, offerIndex, quantity);
                }
            });
        });

        NetworkManager.registerReceiver(NetworkManager.Side.C2S, CLOSE_SHOP_PACKET, (buf, context) -> {
            int entityId = buf.readVarInt();
            context.queue(() -> {
                if (context.getPlayer() instanceof ServerPlayer player) {
                    Entity entity = player.level().getEntity(entityId);
                    if (entity instanceof ToadEntity toad && toad.getTradingPlayer() == player) {
                        toad.setTradingPlayer(null);
                    }
                }
            });
        });
    }

    @Environment(EnvType.CLIENT)
    public static void initClient() {
        ClientHandler.initClient();
    }

    public static void openShop(ServerPlayer player, ToadEntity toad) {
        net.mario.mario_overworld.adventure.Journal.discover(player,toad.blockPosition(),"toad");
        toad.setTradingPlayer(player);
        List<ShopItem> items = pricedOffers(player,toad);
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        buf.writeVarInt(toad.getId());
        buf.writeVarInt(MarioCoinData.getCoins(player));
        writeShopItems(buf, items);
        NetworkManager.sendToPlayer(player, OPEN_SHOP_PACKET, buf);
    }

    public static void forceCloseShop(ServerPlayer player, ToadEntity toad, boolean scared) {
        if (player == null || player.connection == null || toad == null) {
            return;
        }
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        buf.writeVarInt(toad.getId());
        buf.writeBoolean(scared);
        NetworkManager.sendToPlayer(player, FORCE_CLOSE_SHOP_PACKET, buf);
    }

    private static List<ShopItem> pricedOffers(ServerPlayer player, ToadEntity toad) {
        return buildShopItems(toad).stream().map(item -> new ShopItem(item.offerIndex(), item.result(),
                net.mario.mario_overworld.adventure.Journal.price(player,item.coinPrice()),item.uses(),
                item.maxUses(),item.category())).toList();
    }

    public static List<ShopItem> buildShopItems(ToadEntity toad) {
        MerchantOffers offers = toad.getOffers();
        List<ShopItem> list = new ArrayList<>();
        for (int i = 0; i < offers.size(); i++) {
            MerchantOffer offer = offers.get(i);
            ItemStack result = offer.getResult();
            // Ignore les anciennes offres "bureau de change" (pièce -> pièce)
            if (result.isEmpty() || result.getItem() instanceof MarioCoinItem) {
                continue;
            }
            int price = computeCoinPrice(offer);
            if (price <= 0) {
                continue;
            }
            int category = classifyItem(result.getItem());
            list.add(new ShopItem(i, result.copy(), price, offer.getUses(), offer.getMaxUses(), category));
        }
        return list;
    }

    private static int computeCoinPrice(MerchantOffer offer) {
        int total = 0;
        ItemStack a = offer.getCostA();
        if (!a.isEmpty() && a.getItem() instanceof MarioCoinItem coinA) {
            total += a.getCount() * coinA.getCoinValue();
        }
        ItemStack b = offer.getCostB();
        if (!b.isEmpty() && b.getItem() instanceof MarioCoinItem coinB) {
            total += b.getCount() * coinB.getCoinValue();
        }
        return total;
    }

    private static int classifyItem(Item item) {
        if (item == ModItems.SUPER_MUSHROOM.get()
                || item == ModItems.FIRE_FLOWER.get()
                || item == ModItems.ICE_FLOWER.get()
                || item == ModItems.ONE_UP_MUSHROOM.get()
                || item == ModItems.SUPER_STAR.get()
                || item == ModItems.GOLDEN_MUSHROOM.get()
                || item == ModItems.BLUE_MUSHROOM.get()) {
            return CAT_POWERUPS;
        }
        if (item.isEdible() || item == ModItems.ROASTED_SHROOM.get() || item == ModItems.GOOMNUT.get() || item == ModItems.DRIED_SHROOM.get()) {
            return CAT_FOOD;
        }
        if (item instanceof BlockItem
                || item == ModBlocks.POW_BLOCK.get().asItem()
                || item == ModBlocks.WARP_PIPE.get().asItem()
                || item == ModBlocks.MARIO_KART_ITEM_BOX.get().asItem()
                || item == ModBlocks.BOOMBOX.get().asItem()
                || item == ModItems.CASSETTE.get()
                || item == ModItems.WALKPHONE.get()
                || item == ModItems.PIRANHA_SEED.get()
                || item == ModItems.GOOMBA_MASK.get()) {
            return CAT_BLOCKS;
        }
        return CAT_BLOCKS;
    }

    private static void handleBuyRequest(ServerPlayer player, int entityId, int offerIndex, int requestedQuantity) {
        Entity entity = player.level().getEntity(entityId);
        if (!(entity instanceof ToadEntity toad) || !toad.isAlive() || !toad.isTrader()) {
            return;
        }
        if (toad.getTradingPlayer() != player || !toad.canTradeWith(player)) {
            return;
        }
        if (toad.isStressed()) {
            toad.interruptTradingSession(true);
            return;
        }

        MerchantOffers offers = toad.getOffers();
        if (offerIndex < 0 || offerIndex >= offers.size()) {
            return;
        }
        MerchantOffer offer = offers.get(offerIndex);
        int remaining = Math.max(0, offer.getMaxUses() - offer.getUses());
        int qty = Math.min(requestedQuantity, remaining);
        int unitPrice = net.mario.mario_overworld.adventure.Journal.price(player,computeCoinPrice(offer));

        if (qty <= 0 || unitPrice <= 0 || offer.getResult().isEmpty()
                || offer.getResult().getItem() instanceof MarioCoinItem) {
            sendSync(player, toad, false, offerIndex, 0, 0);
            return;
        }

        int playerCoins = MarioCoinData.getCoins(player);
        if (qty > playerCoins / unitPrice) {
            player.level().playSound(null, toad.blockPosition(), SoundEvents.VILLAGER_NO, SoundSource.NEUTRAL, 0.7F, 1.35F);
            sendSync(player, toad, false, offerIndex, 0, 0);
            return;
        }

        // Déduit les pièces et distribue les objets achetés
        int totalCost = unitPrice * qty;
        MarioCoinData.setCoins(player, playerCoins - totalCost);
        for (int i = 0; i < qty; i++) {
            offer.increaseUses();
            ItemStack reward = offer.getResult().copy();
            player.getInventory().add(reward);
            if (!reward.isEmpty()) {
                player.drop(reward, false);
            }
        }
        toad.playHiAnimation();
        player.level().playSound(null, toad.blockPosition(), SoundEvents.VILLAGER_YES, SoundSource.NEUTRAL, 0.9F, 1.35F);
        player.level().playSound(null, player.blockPosition(), SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.55F, 1.45F);

        sendSync(player, toad, true, offerIndex, qty, totalCost);
    }

    public static void refresh(ServerPlayer player, ToadEntity toad) {
        sendSync(player, toad, false, -1, 0, 0);
    }

    private static void sendSync(ServerPlayer player, ToadEntity toad, boolean success, int offerIndex, int qty, int totalSpent) {
        List<ShopItem> items = pricedOffers(player,toad);
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        buf.writeVarInt(toad.getId());
        buf.writeVarInt(MarioCoinData.getCoins(player));
        buf.writeBoolean(success);
        buf.writeVarInt(offerIndex);
        buf.writeVarInt(qty);
        buf.writeVarInt(totalSpent);
        writeShopItems(buf, items);
        NetworkManager.sendToPlayer(player, SYNC_SHOP_PACKET, buf);
    }

    private static void writeShopItems(FriendlyByteBuf buf, List<ShopItem> items) {
        buf.writeVarInt(items.size());
        for (ShopItem item : items) {
            buf.writeVarInt(item.offerIndex());
            buf.writeItem(item.result());
            buf.writeVarInt(item.coinPrice());
            buf.writeVarInt(item.uses());
            buf.writeVarInt(item.maxUses());
            buf.writeByte(item.category());
        }
    }

    private static List<ShopItem> readShopItems(FriendlyByteBuf buf) {
        int count = buf.readVarInt();
        List<ShopItem> items = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            int offerIndex = buf.readVarInt();
            ItemStack result = buf.readItem();
            int price = buf.readVarInt();
            int uses = buf.readVarInt();
            int maxUses = buf.readVarInt();
            int cat = buf.readByte();
            items.add(new ShopItem(offerIndex, result, price, uses, maxUses, cat));
        }
        return items;
    }

    @Environment(EnvType.CLIENT)
    public static final class ClientHandler {
        private ClientHandler() {
        }

        public static void initClient() {
            NetworkManager.registerReceiver(NetworkManager.Side.S2C, OPEN_SHOP_PACKET, (buf, context) -> {
                int entityId = buf.readVarInt();
                int playerCoins = buf.readVarInt();
                List<ShopItem> items = readShopItems(buf);
                context.queue(() -> {
                    Minecraft mc = Minecraft.getInstance();
                    mc.setScreen(new net.mario.mario_overworld.client.gui.ToadShopScreen(entityId, playerCoins, items));
                });
            });

            NetworkManager.registerReceiver(NetworkManager.Side.S2C, SYNC_SHOP_PACKET, (buf, context) -> {
                int entityId = buf.readVarInt();
                int playerCoins = buf.readVarInt();
                boolean success = buf.readBoolean();
                int offerIndex = buf.readVarInt();
                int qty = buf.readVarInt();
                int totalSpent = buf.readVarInt();
                List<ShopItem> items = readShopItems(buf);
                context.queue(() -> {
                    Minecraft mc = Minecraft.getInstance();
                    if (mc.screen instanceof net.mario.mario_overworld.client.gui.ToadShopScreen screen
                            && screen.getToadEntityId() == entityId) {
                        screen.onServerSync(playerCoins, items, success, offerIndex, qty, totalSpent);
                    }
                });
            });

            NetworkManager.registerReceiver(NetworkManager.Side.S2C, FORCE_CLOSE_SHOP_PACKET, (buf, context) -> {
                int entityId = buf.readVarInt();
                boolean scared = buf.readBoolean();
                context.queue(() -> {
                    Minecraft mc = Minecraft.getInstance();
                    boolean wasOpenForToad = mc.screen instanceof net.mario.mario_overworld.client.gui.ToadShopScreen screen
                            && screen.getToadEntityId() == entityId;
                    if (wasOpenForToad) {
                        mc.setScreen(null);
                        if (scared && mc.player != null) {
                            mc.player.playSound(SoundEvents.VILLAGER_NO, 0.85F, 1.15F);
                            mc.player.displayClientMessage(Component.translatable("message.mario_overworld.toad_shop.interrupted"), true);
                        }
                    }
                });
            });
        }

        public static void sendBuy(int entityId, int offerIndex, int quantity) {
            FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
            buf.writeVarInt(entityId);
            buf.writeVarInt(offerIndex);
            buf.writeVarInt(quantity);
            NetworkManager.sendToServer(BUY_ITEM_PACKET, buf);
        }

        public static void sendClose(int entityId) {
            FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
            buf.writeVarInt(entityId);
            NetworkManager.sendToServer(CLOSE_SHOP_PACKET, buf);
        }
    }
}
