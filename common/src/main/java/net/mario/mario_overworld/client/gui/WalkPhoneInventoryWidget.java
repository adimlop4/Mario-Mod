package net.mario.mario_overworld.client.gui;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.mario.mario_overworld.item.CassetteItem;
import net.mario.mario_overworld.item.WalkPhoneItem;
import net.mario.mario_overworld.walkphone.WalkPhoneManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Widget d'inventaire dédié au WalkPhone (affiché sous le cadre Power-Up à droite de InventoryScreen),
 * harmonisé avec le style de référence Boutique Toad.
 */
@Environment(EnvType.CLIENT)
public final class WalkPhoneInventoryWidget {
    private static final int PANEL_W = MarioPowerUpGuiRenderer.WIDGET_WIDTH;
    private static final int PANEL_H = 44;
    private static final int HEADER_H = 12;
    private static final int OFFSET_X = 4;
    private static final int OFFSET_Y = 48;
    private static final int SLOT_REL_X = 46;
    private static final int SLOT_REL_Y = 18;
    private static final int SLOT_SIZE = 18;

    private WalkPhoneInventoryWidget() {
    }

    public static boolean isVisible(Minecraft mc) {
        return mc != null && mc.player != null && WalkPhoneManager.findPlayerWalkPhone(mc.player) != null;
    }

    public static int panelX(int leftPos, int imageWidth) {
        return leftPos + imageWidth + OFFSET_X;
    }

    public static int panelY(int topPos) {
        return topPos + OFFSET_Y;
    }

    public static boolean isInsidePanel(int leftPos, int topPos, int imageWidth, double mouseX, double mouseY) {
        Minecraft mc = Minecraft.getInstance();
        if (!isVisible(mc)) {
            return false;
        }
        int x = panelX(leftPos, imageWidth);
        int y = panelY(topPos);
        return mouseX >= x && mouseX < x + PANEL_W && mouseY >= y && mouseY < y + PANEL_H;
    }

    public static boolean isInsideSlot(int leftPos, int topPos, int imageWidth, double mouseX, double mouseY) {
        Minecraft mc = Minecraft.getInstance();
        if (!isVisible(mc)) {
            return false;
        }
        int sx = panelX(leftPos, imageWidth) + SLOT_REL_X;
        int sy = panelY(topPos) + SLOT_REL_Y;
        return mouseX >= sx && mouseX < sx + SLOT_SIZE && mouseY >= sy && mouseY < sy + SLOT_SIZE;
    }

    public static boolean handleMouseClicked(int leftPos, int topPos, int imageWidth, double mouseX, double mouseY, int button) {
        if ((button != 0 && button != 1) || !isInsideSlot(leftPos, topPos, imageWidth, mouseX, mouseY)) {
            return false;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return false;
        }
        ItemStack carried = mc.player.containerMenu.getCarried();
        ItemStack walkphone = WalkPhoneManager.findPlayerWalkPhone(mc.player);
        if (walkphone == null) {
            return false;
        }
        boolean hasExisting = WalkPhoneItem.hasCassette(walkphone);
        boolean validCassette = !carried.isEmpty() && carried.getItem() instanceof CassetteItem && CassetteItem.getTrackId(carried) != null;
        if (!validCassette && !(carried.isEmpty() && hasExisting)) {
            if (!carried.isEmpty()) {
                mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.VILLAGER_NO, 1.4F));
            }
            return true;
        }
        WalkPhoneManager.sendSlotClick();
        return true;
    }

    public static void render(GuiGraphics guiGraphics, int leftPos, int topPos, int imageWidth, int mouseX, int mouseY) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return;
        }
        ItemStack walkphone = WalkPhoneManager.findPlayerWalkPhone(mc.player);
        if (walkphone == null || walkphone.isEmpty()) {
            return;
        }

        int x = panelX(leftPos, imageWidth);
        int y = panelY(topPos);
        boolean wornOnHead = mc.player.getItemBySlot(EquipmentSlot.HEAD) == walkphone;
        ItemStack cassette = WalkPhoneItem.createCassetteStack(walkphone);
        boolean hasCassette = !cassette.isEmpty();

        int borderColor = (wornOnHead && hasCassette)
                ? MarioUiTheme.GOLD_BRIGHT
                : (wornOnHead ? MarioUiTheme.GOLD_BORDER : 0xAA8899BB);

        MarioUiTheme.drawPanel(guiGraphics, x, y, PANEL_W, PANEL_H, borderColor, 1.0F);
        MarioUiTheme.drawRedHeader(guiGraphics, x, y, PANEL_W, HEADER_H, 1.0F);

        Font font = mc.font;
        String title = Component.translatable("gui.mario_overworld.walkphone.title").getString();
        guiGraphics.drawString(font, title, x + 5, y + 2, MarioUiTheme.TEXT_CREAM, true);
        if (wornOnHead && hasCassette) {
            int noteColor = ((System.currentTimeMillis() / 350L) % 2L == 0L)
                    ? MarioUiTheme.ACCENT_GREEN
                    : MarioUiTheme.TEXT_GOLD;
            guiGraphics.drawString(font, "♪", x + PANEL_W - 10, y + 2, noteColor, true);
        }

        // Icône du WalkPhone à gauche dans une alvéole encastrée
        MarioUiTheme.drawSlot(guiGraphics, x + 7, y + SLOT_REL_Y, SLOT_SIZE, SLOT_SIZE, MarioUiTheme.GOLD_SUBTLE, false, 1.0F);
        guiGraphics.renderItem(walkphone, x + 8, y + SLOT_REL_Y + 1);
        guiGraphics.drawString(font, "→", x + 31, y + SLOT_REL_Y + 5, MarioUiTheme.GOLD_BORDER, true);

        // Emplacement cassette interactif à droite
        int slotX = x + SLOT_REL_X;
        int slotY = y + SLOT_REL_Y;
        boolean hovered = mouseX >= slotX && mouseX < slotX + SLOT_SIZE && mouseY >= slotY && mouseY < slotY + SLOT_SIZE;
        ItemStack carried = mc.player.containerMenu.getCarried();
        boolean carryingCassette = !carried.isEmpty() && carried.getItem() instanceof CassetteItem;

        int slotBorder = hovered
                ? MarioUiTheme.GOLD_BRIGHT
                : (carryingCassette ? MarioUiTheme.ACCENT_CYAN : MarioUiTheme.GOLD_SUBTLE);
        MarioUiTheme.drawSlot(guiGraphics, slotX, slotY, SLOT_SIZE, SLOT_SIZE, slotBorder, hovered, 1.0F);

        if (hasCassette) {
            guiGraphics.renderItem(cassette, slotX + 1, slotY + 1);
        } else {
            guiGraphics.drawString(font, "♪", slotX + 6, slotY + 5, MarioUiTheme.TEXT_MUTED, false);
        }

        if (hovered) {
            if (hasCassette) {
                List<Component> lines = cassette.getTooltipLines(mc.player, mc.options.advancedItemTooltips ? TooltipFlag.ADVANCED : TooltipFlag.NORMAL);
                guiGraphics.renderTooltip(font, lines, Optional.empty(), mouseX, mouseY);
            } else {
                List<Component> lines = new ArrayList<>();
                lines.add(Component.translatable("gui.mario_overworld.walkphone.drop_hint"));
                if (!wornOnHead) {
                    lines.add(Component.translatable("gui.mario_overworld.walkphone.equip_hint"));
                }
                guiGraphics.renderTooltip(font, lines, Optional.empty(), mouseX, mouseY);
            }
        }
    }
}
