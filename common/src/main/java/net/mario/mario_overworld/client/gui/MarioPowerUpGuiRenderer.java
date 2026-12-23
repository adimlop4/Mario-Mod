package net.mario.mario_overworld.client.gui;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.mario.mario_overworld.client.ModKeybinds;
import net.mario.mario_overworld.powerup.MarioPowerUpManager;
import net.mario.mario_overworld.powerup.MarioPowerUpType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/**
 * Cadre de statut Mario (Power-Up Actif + Réserve [G]), stylisé selon la charte de référence Boutique Toad.
 */
@Environment(EnvType.CLIENT)
public final class MarioPowerUpGuiRenderer {
    public static final int WIDGET_WIDTH = 74;
    public static final int WIDGET_HEIGHT = 36;
    private static final int HEADER_H = 12;

    private MarioPowerUpGuiRenderer() {
    }

    /**
     * Dessine le cadre de statut Mario (Power-Up Actuel + Réserve [G]).
     * Dimensions : 74 x 36 pixels.
     */
    public static void renderPowerUpWidget(GuiGraphics guiGraphics, int x, int y, boolean isHud) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return;
        }

        Font font = mc.font;
        int w = WIDGET_WIDTH;
        int h = WIDGET_HEIGHT;
        int midX = x + w / 2;

        // Panneau bleu-ardoise nuit + bordure dorée + bandeau rouge Mario
        MarioUiTheme.drawPanel(guiGraphics, x, y, w, h, MarioUiTheme.GOLD_BORDER, 1.0F);
        MarioUiTheme.drawRedHeader(guiGraphics, x, y, w, HEADER_H, 1.0F);

        // Séparateur vertical doré entre Actif et Réserve
        guiGraphics.fill(midX, y + HEADER_H + 2, midX + 1, y + h - 2, MarioUiTheme.GOLD_SEPARATOR);

        // 1. Côté Gauche : Power-Up Actif
        String currentId = MarioPowerUpManager.getClientCurrentPowerUp();
        MarioPowerUpType currentType = MarioPowerUpType.fromId(currentId);
        ItemStack currentStack = currentType.createItemStack();

        String activeLabel = Component.translatable("hud.mario_overworld.powerup.active").getString();
        guiGraphics.drawCenteredString(font, activeLabel, x + w / 4, y + 2, MarioUiTheme.TEXT_CREAM);

        int leftSlotX = x + 9;
        int slotY = y + HEADER_H + 3;
        int leftSlotBorder = !currentStack.isEmpty() ? MarioUiTheme.GOLD_BORDER : MarioUiTheme.GOLD_SUBTLE;
        MarioUiTheme.drawSlot(guiGraphics, leftSlotX, slotY, 18, 18, leftSlotBorder, false, 1.0F);

        if (!currentStack.isEmpty()) {
            guiGraphics.renderItem(currentStack, leftSlotX + 1, slotY + 1);
        } else {
            guiGraphics.drawCenteredString(font, "1.0m", leftSlotX + 9, slotY + 5, MarioUiTheme.TEXT_MUTED);
        }

        // 2. Côté Droit : Power-Up en Réserve (Switch avec touche G)
        String effectiveReserveId = MarioPowerUpManager.getEffectiveReservePowerUpId(mc.player);
        MarioPowerUpType effectiveReserveType = MarioPowerUpType.fromId(effectiveReserveId);
        ItemStack effectiveReserveStack = effectiveReserveType.createItemStack();
        boolean canSwitch = !effectiveReserveStack.isEmpty();

        String keyLabel = "[" + ModKeybinds.SWITCH_POWERUP.getTranslatedKeyMessage().getString() + "]";
        int keyColor = canSwitch ? MarioUiTheme.ACCENT_GREEN : MarioUiTheme.TEXT_SUBTLE;
        guiGraphics.drawCenteredString(font, keyLabel, midX + w / 4, y + 2, keyColor);

        int rightSlotX = midX + 10;
        int rightSlotBorder = canSwitch ? MarioUiTheme.ACCENT_GREEN_SOFT : 0x55556688;
        MarioUiTheme.drawSlot(guiGraphics, rightSlotX, slotY, 18, 18, rightSlotBorder, false, 1.0F);

        if (canSwitch) {
            guiGraphics.renderItem(effectiveReserveStack, rightSlotX + 1, slotY + 1);
        } else {
            String rawReserveId = MarioPowerUpManager.getClientReservePowerUp();
            MarioPowerUpType rawReserveType = MarioPowerUpType.fromId(rawReserveId);
            if (rawReserveType.isActive() && !rawReserveId.equalsIgnoreCase(currentId)) {
                guiGraphics.drawCenteredString(
                        font,
                        Component.translatable("hud.mario_overworld.powerup.missing").getString(),
                        rightSlotX + 9,
                        slotY + 5,
                        MarioUiTheme.ACCENT_RED
                );
            } else {
                guiGraphics.drawCenteredString(font, "—", rightSlotX + 9, slotY + 5, MarioUiTheme.TEXT_MUTED);
            }
        }
    }
}
