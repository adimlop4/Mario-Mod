package net.mario.mario_overworld.client.gui;

import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.mario.mario_overworld.entity.custom.ToadEntity;
import net.mario.mario_overworld.registry.ModItems;
import net.mario.mario_overworld.shop.ToadShopManager;
import net.mario.mario_overworld.shop.ToadShopManager.ShopItem;
import net.mario.mario_overworld.util.MarioCoinData;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * Boutique Toad interactive (style Super Mario Odyssey / Crazy Cap) :
 * - Modèle 3D vivant du Toad Marchand qui suit la souris du regard + bulle de dialogue dynamique.
 * - Onglets de catégories (Tous, Power-Ups, Blocs, Vivres) et grille de cartes modernes avec scroll.
 * - Sélecteur de quantité (- / 1 / + / MAX) et achat en 1 clic directement avec le compteur de Pièces Mario.
 * - Animations fluides (ouverture zoom, objet flottant en vitrine, flash doré, secousse si fonds insuffisants).
 */
@Environment(EnvType.CLIENT)
public class ToadShopScreen extends Screen {
    private static final int PANEL_W = 360;
    private static final int PANEL_H = 224;
    private static final int HEADER_H = 30;
    private static final int LEFT_W = 122;
    private static final int COLS = 3;
    private static final int VISIBLE_ROWS = 3;
    private static final int CARD_W = 68;
    private static final int CARD_H = 41;
    private static final int CARD_GAP_X = 6;
    private static final int CARD_GAP_Y = 5;

    // Une seule sélection mémorisée, liée au marchand et à la session de jeu.
    private static java.util.UUID lastMerchant;
    private static int lastCategory, lastOffer, lastScroll;
    private boolean closePacketSent = false;
    private final int toadEntityId;
    private int playerCoins;
    private int lastSyncedClientCoins;
    private List<ShopItem> allItems;
    private List<ShopItem> filteredItems = new ArrayList<>();

    private int activeCategory = ToadShopManager.CAT_ALL;
    private int selectedOfferIndex = -1;
    private int quantity = 1;
    private int scrollRow = 0;

    // Animations et feedback
    private final long openedAtMs = System.currentTimeMillis();
    private long lastPurchaseMs = 0L;
    private long lastErrorMs = 0L;
    private long lastClickMs = 0L;
    private int lastClickedOfferIndex = -1;
    private String toadDialogue;
    private ItemStack coinIcon = ItemStack.EMPTY;

    public ToadShopScreen(int toadEntityId, int playerCoins, List<ShopItem> items) {
        super(Component.translatable("gui.mario_overworld.toad_shop.title"));
        this.toadEntityId = toadEntityId;
        this.playerCoins = playerCoins;
        this.lastSyncedClientCoins = MarioCoinData.getClientCoins();
        this.allItems = new ArrayList<>(items);
        this.toadDialogue = Component.translatable("gui.mario_overworld.toad_shop.welcome").getString();
        var level = net.minecraft.client.Minecraft.getInstance().level;
        var entity = level == null ? null : level.getEntity(toadEntityId);
        if (entity != null && entity.getUUID().equals(lastMerchant)) {
            activeCategory = lastCategory;
            selectedOfferIndex = lastOffer;
            scrollRow = lastScroll;
        }
        rebuildFilter();
    }

    public static void resetMemory() {
        lastMerchant = null;
        lastCategory = 0;
        lastOffer = -1;
        lastScroll = 0;
    }

    @Override
    public void removed() {
        if (!this.closePacketSent) {
            this.closePacketSent = true;
            ToadShopManager.ClientHandler.sendClose(this.toadEntityId);
        }
        var entity = minecraft != null && minecraft.level != null ? minecraft.level.getEntity(toadEntityId) : null;
        lastMerchant = entity == null ? null : entity.getUUID();
        lastCategory = activeCategory;
        lastOffer = selectedOfferIndex;
        lastScroll = scrollRow;
        super.removed();
    }

    public int getToadEntityId() {
        return this.toadEntityId;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void onClose() {
        if (!this.closePacketSent) {
            this.closePacketSent = true;
            ToadShopManager.ClientHandler.sendClose(this.toadEntityId);
        }
        super.onClose();
    }

    public void onServerSync(int newCoins, List<ShopItem> updatedItems, boolean success, int offerIndex, int qty, int totalSpent) {
        this.playerCoins = newCoins;
        this.lastSyncedClientCoins = MarioCoinData.getClientCoins();
        this.allItems = new ArrayList<>(updatedItems);
        rebuildFilter();

        ShopItem selected = getSelectedItem();
        if (selected != null) {
            this.quantity = Mth.clamp(this.quantity, 1, Math.max(1, selected.remainingStock()));
        }

        int panelX = (this.width - PANEL_W) / 2;
        int panelY = (this.height - PANEL_H) / 2;
        long now = System.currentTimeMillis();

        if (offerIndex < 0) return; // Réassort, sans achat.
        // La sélection peut changer pendant l'aller-retour réseau.
        ShopItem purchased = updatedItems.stream().filter(item -> item.offerIndex() == offerIndex)
                .findFirst().orElse(null);
        if (success) {
            this.lastPurchaseMs = now;
            this.toadDialogue = Component.translatable("gui.mario_overworld.toad_shop.thanks").getString();
            if (purchased != null) {
                this.toadDialogue = "+" + qty * purchased.result().getCount() + " "
                        + purchased.result().getHoverName().getString() + "  (-" + totalSpent + " ●)";
            }
        } else {
            this.lastErrorMs = now;
            if (purchased != null && purchased.isOutOfStock()) {
                this.toadDialogue = Component.translatable("gui.mario_overworld.toad_shop.sold_out_msg").getString();
            } else {
                this.toadDialogue = Component.translatable("gui.mario_overworld.toad_shop.not_enough_msg").getString();
            }
        }
    }

    private void rebuildFilter() {
        this.filteredItems = new ArrayList<>();
        for (ShopItem item : this.allItems) {
            if (this.activeCategory == ToadShopManager.CAT_ALL || item.category() == this.activeCategory) {
                this.filteredItems.add(item);
            }
        }
        int maxScroll = getMaxScrollRow();
        this.scrollRow = Mth.clamp(this.scrollRow, 0, maxScroll);
        if (getSelectedItem() == null && !this.filteredItems.isEmpty()) {
            this.selectedOfferIndex = this.filteredItems.get(0).offerIndex();
            this.quantity = 1;
        }
    }

    private int getMaxScrollRow() {
        int totalRows = (this.filteredItems.size() + COLS - 1) / COLS;
        return Math.max(0, totalRows - VISIBLE_ROWS);
    }

    private @Nullable ShopItem getSelectedItem() {
        for (ShopItem item : this.filteredItems) {
            if (item.offerIndex() == this.selectedOfferIndex) {
                return item;
            }
        }
        return null;
    }

    private int getLiveCoins() {
        return Math.max(0, Math.min(this.playerCoins, MarioCoinData.getClientCoins()) == 0
                ? Math.max(this.playerCoins, MarioCoinData.getClientCoins())
                : MarioCoinData.getClientCoins());
    }

    private @Nullable ToadEntity getToadEntity() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return null;
        }
        Entity e = mc.level.getEntity(this.toadEntityId);
        return e instanceof ToadEntity toad ? toad : null;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        // Fond assombri doux (laisse entrevoir le village Toad derrière)
        g.fillGradient(0, 0, this.width, this.height, 0xAA0C1022, 0xCC070914);

        if (this.coinIcon.isEmpty()) {
            this.coinIcon = new ItemStack(ModItems.COIN.get());
        }

        long now = System.currentTimeMillis();
        float scale = panelScale(now);
        mouseX = Mth.floor(panelCoordinate(mouseX, width, scale));
        mouseY = Mth.floor(panelCoordinate(mouseY, height, scale));

        int panelX = (this.width - PANEL_W) / 2;
        int panelY = (this.height - PANEL_H) / 2;

        PoseStack pose = g.pose();
        pose.pushPose();
        pose.translate(this.width / 2.0F, this.height / 2.0F, 0.0F);
        pose.scale(scale, scale, 1.0F);
        pose.translate(-this.width / 2.0F, -this.height / 2.0F, 0.0F);

        // Ombre portée du panneau principal
        g.fill(panelX - 4, panelY - 4, panelX + PANEL_W + 6, panelY + PANEL_H + 6, 0x88000000);
        // Bordure extérieure dorée
        g.fill(panelX - 2, panelY - 2, panelX + PANEL_W + 2, panelY + PANEL_H + 2, 0xFFFFD24C);
        // Fond principal bleu-ardoise nuit
        g.fill(panelX, panelY, panelX + PANEL_W, panelY + PANEL_H, 0xF5181E34);

        renderHeader(g, panelX, panelY, now);
        renderLeftShowcase(g, panelX, panelY + HEADER_H, mouseX, mouseY, now);
        renderRightCatalog(g, panelX + LEFT_W, panelY + HEADER_H, mouseX, mouseY, now);

        // Flash doré bref à l'achat
        long sincePurchase = now - this.lastPurchaseMs;
        if (this.lastPurchaseMs > 0 && sincePurchase < 260) {
            int flashAlpha = (int) ((1.0F - sincePurchase / 260.0F) * 65.0F);
            g.fill(panelX, panelY, panelX + PANEL_W, panelY + PANEL_H, (flashAlpha << 24) | 0xFFEE66);
        }

        pose.popPose();



        super.render(g, mouseX, mouseY, partialTick);
    }

    private void renderHeader(GuiGraphics g, int x, int y, long now) {
        // Bandeau rouge Mario façon Crazy Cap / Chapeau Toad
        g.fillGradient(x, y, x + PANEL_W, y + HEADER_H, 0xFFE33232, 0xFFB81D1D);
        // Pois blancs subtils façon chapeau de Toad
        for (int px = x + 16; px < x + PANEL_W - 10; px += 46) {
            g.fill(px, y + 4, px + 8, y + 12, 0x22FFFFFF);
            g.fill(px + 20, y + 16, px + 26, y + 22, 0x1AFFFFFF);
        }
        // Ligne dorée sous le bandeau
        g.fill(x, y + HEADER_H - 2, x + PANEL_W, y + HEADER_H, 0xFFFFD24C);

        // Titre
        String title = "★ " + Component.translatable("gui.mario_overworld.toad_shop.title").getString() + " ★";
        g.drawString(this.font, title, x + 12, y + 10, 0xFFFFF3B0, true);

        // Badge solde de pièces en haut à droite
        int liveClientCoins = MarioCoinData.getClientCoins();
        if (liveClientCoins != this.lastSyncedClientCoins) {
            this.lastSyncedClientCoins = liveClientCoins;
            this.playerCoins = liveClientCoins;
        }
        int coins = this.playerCoins;
        ShopItem selected = getSelectedItem();
        int previewCost = selected != null && !selected.isOutOfStock() ? selected.coinPrice() * this.quantity : 0;

        String coinText = String.valueOf(coins);
        String previewText = previewCost > 0 ? " → " + Math.max(0, coins - previewCost) : "";
        boolean canAfford = coins >= previewCost;

        int badgeW = 30 + this.font.width(coinText) + (previewCost > 0 ? this.font.width(previewText) : 0);
        int badgeX = x + PANEL_W - badgeW - 8;
        int badgeY = y + 5;

        g.fill(badgeX - 1, badgeY - 1, badgeX + badgeW + 1, badgeY + 21, 0xFFFFD24C);
        g.fill(badgeX, badgeY, badgeX + badgeW, badgeY + 20, 0xEE121626);
        g.renderItem(this.coinIcon, badgeX + 4, badgeY + 2);
        g.drawString(this.font, coinText, badgeX + 23, badgeY + 6, 0xFFFFD700, true);
        if (previewCost > 0) {
            int px = badgeX + 23 + this.font.width(coinText);
            g.drawString(this.font, previewText, px, badgeY + 6, canAfford ? 0xFF66FF99 : 0xFFFF5555, true);
        }
    }

    private void renderLeftShowcase(GuiGraphics g, int x, int y, int mouseX, int mouseY, long now) {
        int h = PANEL_H - HEADER_H;
        // Fond vitrine gauche
        g.fillGradient(x, y, x + LEFT_W, y + h, 0xFF1E2744, 0xFF13182B);
        // Séparateur vertical doré
        g.fill(x + LEFT_W - 1, y, x + LEFT_W, y + h, 0x88FFD24C);

        // 1. Cadre portrait 3D du Toad Marchand
        int boxX = x + 8;
        int boxY = y + 8;
        int boxW = LEFT_W - 16;
        int boxH = 74;
        g.fill(boxX - 1, boxY - 1, boxX + boxW + 1, boxY + boxH + 1, 0x66FFFFFF);
        g.fillGradient(boxX, boxY, boxX + boxW, boxY + boxH, 0xFF2B4C8C, 0xFF19284C);
        // Sol subtil sous le Toad
        g.fill(boxX + 10, boxY + boxH - 12, boxX + boxW - 10, boxY + boxH - 4, 0x44000000);

        ToadEntity toad = getToadEntity();
        if (toad != null) {
            int toadCenterX = boxX + boxW / 2;
            int toadBaseY = boxY + boxH - 10;
            float lookX = (float) toadCenterX - mouseX;
            float lookY = (float) (toadBaseY - 30) - mouseY;
            InventoryScreen.renderEntityInInventoryFollowsMouse(
                    g, toadCenterX, toadBaseY, 34, lookX, lookY, toad
            );
        }

        // 2. Bulle de dialogue du Toad
        int dlgX = x + 8;
        int dlgY = boxY + boxH + 6;
        int dlgW = LEFT_W - 16;
        int dlgH = 34;
        g.fill(dlgX - 1, dlgY - 1, dlgX + dlgW + 1, dlgY + dlgH + 1, 0xFFCBD6F5);
        g.fill(dlgX, dlgY, dlgX + dlgW, dlgY + dlgH, 0xFFF7F9FF);
        // Petite pointe vers le Toad
        g.fill(dlgX + dlgW / 2 - 3, dlgY - 3, dlgX + dlgW / 2 + 3, dlgY, 0xFFF7F9FF);

        List<net.minecraft.util.FormattedCharSequence> lines = this.font.split(Component.literal(this.toadDialogue), dlgW - 8);
        int textY = dlgY + 4;
        for (int i = 0; i < Math.min(3, lines.size()); i++) {
            g.drawString(this.font, lines.get(i), dlgX + 4, textY + i * 9, 0xFF1B2338, false);
        }

        // 3. Vitrine de l'objet sélectionné (en bas à gauche)
        ShopItem selected = getSelectedItem();
        int detX = x + 8;
        int detY = dlgY + dlgH + 7;
        int detW = LEFT_W - 16;
        int detH = h - (detY - y) - 8;
        g.fill(detX - 1, detY - 1, detX + detW + 1, detY + detH + 1, 0x55FFD24C);
        g.fill(detX, detY, detX + detW, detY + detH, 0xCC0F1424);

        if (selected != null) {
            float bob = (float) Math.sin((now - this.openedAtMs) * 0.005D) * 2.0F;
            PoseStack pose = g.pose();
            pose.pushPose();
            pose.translate(detX + detW / 2.0F, detY + 21.0F + bob, 0.0F);
            pose.scale(1.85F, 1.85F, 1.0F);
            g.renderItem(selected.result(), -8, -8);
            pose.popPose();

            String itemName = selected.result().getHoverName().getString();
            if (this.font.width(itemName) > detW - 8) {
                itemName = this.font.plainSubstrByWidth(itemName, detW - 14) + "...";
            }
            g.drawCenteredString(this.font, itemName, detX + detW / 2, detY + 38, 0xFFFFFFFF);

            String stockLabel = selected.isOutOfStock()
                    ? Component.translatable("gui.mario_overworld.toad_shop.sold_out").getString()
                    : Component.translatable("gui.mario_overworld.toad_shop.stock", selected.remainingStock()).getString();
            int stockColor = selected.isOutOfStock() ? 0xFFFF5555 : 0xFF88CCFF;
            g.drawCenteredString(this.font, stockLabel, detX + detW / 2, detY + 49, stockColor);
        }
    }

    private void renderRightCatalog(GuiGraphics g, int x, int y, int mouseX, int mouseY, long now) {
        int rightW = PANEL_W - LEFT_W;

        // 1. Onglets de catégories
        String[] tabLabels = {
                Component.translatable("gui.mario_overworld.toad_shop.tab.all").getString(),
                Component.translatable("gui.mario_overworld.toad_shop.tab.powerups").getString(),
                Component.translatable("gui.mario_overworld.toad_shop.tab.blocks").getString(),
                Component.translatable("gui.mario_overworld.toad_shop.tab.food").getString()
        };
        int tabX = x + 8;
        int tabY = y + 6;
        int tabH = 16;
        for (int i = 0; i < tabLabels.length; i++) {
            int tabW = Math.max(44, this.font.width(tabLabels[i]) + 12);
            boolean active = this.activeCategory == i;
            boolean hovered = isInside(mouseX, mouseY, tabX, tabY, tabW, tabH);

            int border = active ? 0xFFFFD24C : (hovered ? 0x99FFFFFF : 0x44FFFFFF);
            int bg = active ? 0xFFE33232 : (hovered ? 0xFF2E3A5E : 0xFF1F2740);
            g.fill(tabX - 1, tabY - 1, tabX + tabW + 1, tabY + tabH + 1, border);
            g.fill(tabX, tabY, tabX + tabW, tabY + tabH, bg);
            g.drawCenteredString(this.font, tabLabels[i], tabX + tabW / 2, tabY + 4, active ? 0xFFFFF7C2 : 0xFFCFD6EB);
            tabX += tabW + 5;
        }

        // 2. Grille de cartes (3 x 3)
        int gridX = x + 8;
        int gridY = y + 27;
        int startIndex = this.scrollRow * COLS;

        for (int slot = 0; slot < COLS * VISIBLE_ROWS; slot++) {
            int idx = startIndex + slot;
            if (idx >= this.filteredItems.size()) {
                break;
            }
            ShopItem item = this.filteredItems.get(idx);
            int col = slot % COLS;
            int row = slot / COLS;
            int cx = gridX + col * (CARD_W + CARD_GAP_X);
            int cy = gridY + row * (CARD_H + CARD_GAP_Y);

            boolean selected = item.offerIndex() == this.selectedOfferIndex;
            boolean hovered = isInside(mouseX, mouseY, cx, cy, CARD_W, CARD_H);
            boolean soldOut = item.isOutOfStock();
            boolean affordable = !soldOut && this.playerCoins >= item.coinPrice();

            int border = selected ? 0xFFFFD700 : (hovered ? 0xAA88CCFF : 0x44556688);
            int bgTop = selected ? 0xFF334375 : (hovered ? 0xFF283357 : 0xFF1D243D);
            int bgBot = selected ? 0xFF222D52 : 0xFF151B2E;
            if (soldOut) {
                bgTop = 0xFF1A1B24;
                bgBot = 0xFF12131A;
            }

            g.fill(cx - 1, cy - 1, cx + CARD_W + 1, cy + CARD_H + 1, border);
            g.fillGradient(cx, cy, cx + CARD_W, cy + CARD_H, bgTop, bgBot);

            // Icône de l'objet
            g.renderItem(item.result(), cx + 6, cy + 7);
            if (item.result().getCount() > 1) {
                g.drawString(this.font, "x" + item.result().getCount(), cx + 22, cy + 16, 0xFFDDDDFF, true);
            }

            // Prix en pièces Mario (à droite de l'icône)
            String priceStr = soldOut ? "—" : String.valueOf(item.coinPrice());
            int priceColor = soldOut ? 0xFF888888 : (affordable ? 0xFFFFD700 : 0xFFFF6666);
            g.drawString(this.font, "●" + priceStr, cx + CARD_W - this.font.width("●" + priceStr) - 5, cy + 8, priceColor, true);

            // Nom court en bas de la carte
            String shortName = item.result().getHoverName().getString();
            if (this.font.width(shortName) > CARD_W - 8) {
                shortName = this.font.plainSubstrByWidth(shortName, CARD_W - 13) + "…";
            }
            g.drawString(this.font, shortName, cx + 4, cy + CARD_H - 12, soldOut ? 0xFF777788 : 0xFFE6ECFF, false);

            // Barre de stock fine tout en bas
            float stockRatio = item.maxUses() > 0 ? (float) item.remainingStock() / (float) item.maxUses() : 0.0F;
            int barW = (int) ((CARD_W - 4) * stockRatio);
            g.fill(cx + 2, cy + CARD_H - 3, cx + CARD_W - 2, cy + CARD_H - 1, 0x55000000);
            if (barW > 0) {
                int barColor = stockRatio > 0.35F ? 0xFF44DD88 : 0xFFFFAA33;
                g.fill(cx + 2, cy + CARD_H - 3, cx + 2 + barW, cy + CARD_H - 1, barColor);
            }
        }

        // Indicateur de scroll si plus de 3 lignes
        int maxScroll = getMaxScrollRow();
        if (maxScroll > 0) {
            int trackX = x + rightW - 9;
            int trackY = gridY;
            int trackH = VISIBLE_ROWS * CARD_H + (VISIBLE_ROWS - 1) * CARD_GAP_Y;
            g.fill(trackX, trackY, trackX + 4, trackY + trackH, 0x44000000);
            int thumbH = Math.max(18, trackH / (maxScroll + 1));
            int thumbY = trackY + (int) ((trackH - thumbH) * ((float) this.scrollRow / (float) maxScroll));
            g.fill(trackX, thumbY, trackX + 4, thumbY + thumbH, 0xCCFFD24C);
        }

        // 3. Barre d'achat en bas à droite
        int barY = y + (PANEL_H - HEADER_H) - 26;
        renderPurchaseBar(g, x + 8, barY, rightW - 16, 20, mouseX, mouseY, now);
    }

    private void renderPurchaseBar(GuiGraphics g, int x, int y, int w, int h, int mouseX, int mouseY, long now) {
        ShopItem selected = getSelectedItem();
        if (selected == null) {
            return;
        }

        // Bouton [-]
        int minusX = x;
        int btnSize = 20;
        boolean minusHover = isInside(mouseX, mouseY, minusX, y, btnSize, h);
        g.fill(minusX - 1, y - 1, minusX + btnSize + 1, y + h + 1, minusHover ? 0xFFFFFFFF : 0x66FFFFFF);
        g.fill(minusX, y, minusX + btnSize, y + h, minusHover ? 0xFF3A4870 : 0xFF232C47);
        g.drawCenteredString(this.font, "-", minusX + btnSize / 2, y + 6, 0xFFFFFFFF);

        // Quantité
        int qtyX = minusX + btnSize + 3;
        int qtyW = 30;
        g.fill(qtyX, y, qtyX + qtyW, y + h, 0xFF101524);
        g.drawCenteredString(this.font, "x" + this.quantity, qtyX + qtyW / 2, y + 6, 0xFFFFF3B0);

        // Bouton [+]
        int plusX = qtyX + qtyW + 3;
        boolean plusHover = isInside(mouseX, mouseY, plusX, y, btnSize, h);
        g.fill(plusX - 1, y - 1, plusX + btnSize + 1, y + h + 1, plusHover ? 0xFFFFFFFF : 0x66FFFFFF);
        g.fill(plusX, y, plusX + btnSize, y + h, plusHover ? 0xFF3A4870 : 0xFF232C47);
        g.drawCenteredString(this.font, "+", plusX + btnSize / 2, y + 6, 0xFFFFFFFF);

        int maxX = plusX + btnSize + 4;
        g.fill(maxX, y, maxX + 28, y + h, isInside(mouseX, mouseY, maxX, y, 28, h) ? 0xFF3A4870 : 0xFF232C47);
        g.drawCenteredString(this.font, "MAX", maxX + 14, y + 6, 0xFFFFE498);
        int buyX = maxX + 32;
        int buyW = (x + w) - buyX;
        int totalCost = selected.coinPrice() * this.quantity;
        boolean soldOut = selected.isOutOfStock();
        boolean canBuy = !soldOut && this.playerCoins >= totalCost;
        boolean buyHover = isInside(mouseX, mouseY, buyX, y, buyW, h);

        // Secousse horizontale si clic refusé récemment
        int shakeX = 0;
        long sinceErr = now - this.lastErrorMs;
        if (this.lastErrorMs > 0 && sinceErr < 300) {
            shakeX = (int) (Math.sin(sinceErr * 0.08D) * 4.0D * (1.0D - sinceErr / 300.0D));
        }

        int bx = buyX + shakeX;
        int topCol = soldOut ? 0xFF44444F : (canBuy ? (buyHover ? 0xFF38CC66 : 0xFF28AA52) : 0xFF8C2A2A);
        int botCol = soldOut ? 0xFF2C2C34 : (canBuy ? (buyHover ? 0xFF249E48 : 0xFF1B7E3A) : 0xFF631C1C);
        int border = canBuy ? 0xFFFFE066 : 0x66FFFFFF;

        g.fill(bx - 1, y - 1, bx + buyW + 1, y + h + 1, border);
        g.fillGradient(bx, y, bx + buyW, y + h, topCol, botCol);

        String buyText;
        if (soldOut) {
            buyText = Component.translatable("gui.mario_overworld.toad_shop.sold_out").getString();
        } else if (canBuy) {
            buyText = Component.translatable("gui.mario_overworld.toad_shop.buy", totalCost).getString();
        } else {
            buyText = Component.translatable("gui.mario_overworld.toad_shop.missing_coins", totalCost - this.playerCoins).getString();
        }
        g.drawCenteredString(this.font, buyText, bx + buyW / 2, y + 6, 0xFFFFFFFF);
    }

    private float panelScale(long now) {
        float t = Mth.clamp((now - openedAtMs) / 180.0F, 0.0F, 1.0F);
        float fit = Math.min(1F, Math.min(width / (PANEL_W + 12F), height / (PANEL_H + 12F)));
        return fit * (1F - 0.12F * (1F - t) * (1F - t) * (1F - t));
    }

    private static double panelCoordinate(double cursor, int size, float scale) {
        return size * 0.5 + (cursor - size * 0.5) / scale;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button != 0) {
            return super.mouseClicked(mouseX, mouseY, button);
        }
        float scale = panelScale(System.currentTimeMillis());
        mouseX = panelCoordinate(mouseX, width, scale);
        mouseY = panelCoordinate(mouseY, height, scale);
        int panelX = (this.width - PANEL_W) / 2;
        int panelY = (this.height - PANEL_H) / 2;
        int rightX = panelX + LEFT_W;
        int contentY = panelY + HEADER_H;
        int rightW = PANEL_W - LEFT_W;

        // 1. Clic sur onglets
        String[] tabLabels = {
                Component.translatable("gui.mario_overworld.toad_shop.tab.all").getString(),
                Component.translatable("gui.mario_overworld.toad_shop.tab.powerups").getString(),
                Component.translatable("gui.mario_overworld.toad_shop.tab.blocks").getString(),
                Component.translatable("gui.mario_overworld.toad_shop.tab.food").getString()
        };
        int tabX = rightX + 8;
        int tabY = contentY + 6;
        for (int i = 0; i < tabLabels.length; i++) {
            int tabW = Math.max(44, this.font.width(tabLabels[i]) + 12);
            if (isInside(mouseX, mouseY, tabX, tabY, tabW, 16)) {
                if (this.activeCategory != i) {
                    this.activeCategory = i;
                    this.scrollRow = 0;
                    rebuildFilter();
                    playClick();
                }
                return true;
            }
            tabX += tabW + 5;
        }

        // 2. Clic sur cartes
        int gridX = rightX + 8;
        int gridY = contentY + 27;
        int startIndex = this.scrollRow * COLS;
        for (int slot = 0; slot < COLS * VISIBLE_ROWS; slot++) {
            int idx = startIndex + slot;
            if (idx >= this.filteredItems.size()) {
                break;
            }
            int col = slot % COLS;
            int row = slot / COLS;
            int cx = gridX + col * (CARD_W + CARD_GAP_X);
            int cy = gridY + row * (CARD_H + CARD_GAP_Y);
            if (isInside(mouseX, mouseY, cx, cy, CARD_W, CARD_H)) {
                ShopItem clicked = this.filteredItems.get(idx);
                long now = System.currentTimeMillis();
                boolean doubleClick = clicked.offerIndex() == this.lastClickedOfferIndex && (now - this.lastClickMs) < 350L;
                this.lastClickedOfferIndex = clicked.offerIndex();
                this.lastClickMs = now;

                if (this.selectedOfferIndex != clicked.offerIndex()) {
                    this.selectedOfferIndex = clicked.offerIndex();
                    this.quantity = 1;
                    this.toadDialogue = Component.translatable("gui.mario_overworld.toad_shop.inspect",
                            clicked.result().getHoverName(), clicked.coinPrice()).getString();
                    playClick();
                } else if (doubleClick) {
                    attemptPurchase();
                }
                return true;
            }
        }

        // 3. Clic sur la barre d'achat
        ShopItem selected = getSelectedItem();
        if (selected != null) {
            int barX = rightX + 8;
            int barY = contentY + (PANEL_H - HEADER_H) - 26;
            int barW = rightW - 16;
            int btnSize = 20;
            int minusX = barX;
            int qtyX = minusX + btnSize + 3;
            int plusX = qtyX + 30 + 3;
            int maxX = plusX + btnSize + 4;
            int buyX = maxX + 32;
            int buyW = (barX + barW) - buyX;

            if (isInside(mouseX, mouseY, maxX, barY, 28, 20)) {
                this.quantity = Math.max(1, Math.min(selected.remainingStock(), playerCoins / Math.max(1, selected.coinPrice())));
                playClick();
                return true;
            }
            if (isInside(mouseX, mouseY, minusX, barY, btnSize, 20)) {
                int step = hasShiftDown() ? 5 : 1;
                this.quantity = Math.max(1, this.quantity - step);
                playClick();
                return true;
            }
            if (isInside(mouseX, mouseY, plusX, barY, btnSize, 20)) {
                int maxAllowed = Math.max(1, selected.remainingStock());
                int step = hasShiftDown() ? 5 : 1;
                this.quantity = Math.min(maxAllowed, this.quantity + step);
                playClick();
                return true;
            }
            if (isInside(mouseX, mouseY, buyX, barY, buyW, 20)) {
                attemptPurchase();
                return true;
            }
        }

        return super.mouseClicked(mouseX, mouseY, button);
    }

    private void attemptPurchase() {
        ShopItem selected = getSelectedItem();
        if (selected == null) {
            return;
        }
        int totalCost = selected.coinPrice() * this.quantity;
        if (selected.isOutOfStock() || this.playerCoins < totalCost) {
            this.lastErrorMs = System.currentTimeMillis();
            this.toadDialogue = selected.isOutOfStock()
                    ? Component.translatable("gui.mario_overworld.toad_shop.sold_out_msg").getString()
                    : Component.translatable("gui.mario_overworld.toad_shop.not_enough_msg").getString();
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.VILLAGER_NO, 1.3F));
            return;
        }
        ToadShopManager.ClientHandler.sendBuy(this.toadEntityId, selected.offerIndex(), this.quantity);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        int maxScroll = getMaxScrollRow();
        if (maxScroll > 0) {
            this.scrollRow = Mth.clamp(this.scrollRow + (delta < 0 ? 1 : -1), 0, maxScroll);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, delta);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (Minecraft.getInstance().options.keyInventory.matches(keyCode, scanCode)) {
            this.onClose();
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
            attemptPurchase();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private static boolean isInside(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private static void playClick() {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.15F));
    }
}
