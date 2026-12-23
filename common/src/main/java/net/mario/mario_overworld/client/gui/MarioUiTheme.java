package net.mario.mario_overworld.client.gui;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;

/**
 * Système de design de référence du mod Super Mario: Overworld (inspiré du HUD Boutique Toad / Crazy Cap) :
 * - Panneaux bleu-ardoise nuit en dégradé avec ombre portée douce et bordure dorée (#FFD24C).
 * - Bandeaux d'en-tête rouge Mario (#E33232 -> #B81D1D) à pois blancs subtils et filet doré.
 * - Badges compacts et emplacements encastrés sombres (#0F1424) avec surbrillance fine.
 */
@Environment(EnvType.CLIENT)
public final class MarioUiTheme {
    // Bordures & Or Mario
    public static final int SHADOW = 0x77000000;
    public static final int GOLD_BORDER = 0xFFFFD24C;
    public static final int GOLD_BRIGHT = 0xFFFFD700;
    public static final int GOLD_SEPARATOR = 0x88FFD24C;
    public static final int GOLD_SUBTLE = 0x55FFD24C;

    // Fonds bleu-ardoise nuit (identiques à ToadShopScreen)
    public static final int PANEL_TOP = 0xEE1E2744;
    public static final int PANEL_BOTTOM = 0xEE13182B;
    public static final int BADGE_TOP = 0xEE1C243E;
    public static final int BADGE_BOTTOM = 0xEE111627;
    public static final int WELL_BG = 0xCC0F1424;

    // Bandeau rouge Mario (façon chapeau de Toad / Crazy Cap)
    public static final int RED_HEADER_TOP = 0xFFE33232;
    public static final int RED_HEADER_BOTTOM = 0xFFB81D1D;

    // Palette texte & accents
    public static final int TEXT_CREAM = 0xFFFFF3B0;
    public static final int TEXT_GOLD = 0xFFFFD700;
    public static final int TEXT_WHITE = 0xFFFFFFFF;
    public static final int TEXT_ICE = 0xFFE6ECFF;
    public static final int TEXT_SUBTLE = 0xFFCFD6EB;
    public static final int TEXT_MUTED = 0xFF7B86A8;
    public static final int ACCENT_GREEN = 0xFF55FF88;
    public static final int ACCENT_GREEN_SOFT = 0xFF44DD88;
    public static final int ACCENT_CYAN = 0xFF88CCFF;
    public static final int ACCENT_RED = 0xFFFF5555;
    public static final int ACCENT_FIRE = 0xFFFF8822;
    public static final int ACCENT_FIRE_DARK = 0xFF8A3E10;
    public static final int ACCENT_ICE = 0xFF55DDFF;
    public static final int ACCENT_ICE_DARK = 0xFF1F6688;

    private MarioUiTheme() {
    }

    public static int withAlpha(int argb, float alphaMultiplier) {
        float clamped = Mth.clamp(alphaMultiplier, 0.0F, 1.0F);
        int baseAlpha = (argb >>> 24) & 0xFF;
        int scaledAlpha = Mth.clamp(Math.round(baseAlpha * clamped), 0, 255);
        return (scaledAlpha << 24) | (argb & 0x00FFFFFF);
    }

    /**
     * Panneau principal de référence : ombre portée, bordure dorée 1px, fond dégradé nuit et reflet supérieur subtil.
     */
    public static void drawPanel(GuiGraphics g, int x, int y, int w, int h, int borderColor, float alpha) {
        if (alpha <= 0.01F || w <= 0 || h <= 0) {
            return;
        }
        g.fill(x - 2, y - 1, x + w + 3, y + h + 3, withAlpha(SHADOW, alpha));
        g.fill(x - 1, y - 1, x + w + 1, y + h + 1, withAlpha(borderColor, alpha));
        g.fillGradient(x, y, x + w, y + h, withAlpha(PANEL_TOP, alpha), withAlpha(PANEL_BOTTOM, alpha));
        g.fill(x, y, x + w, y + 1, withAlpha(0x22FFFFFF, alpha));
    }

    public static void drawPanel(GuiGraphics g, int x, int y, int w, int h) {
        drawPanel(g, x, y, w, h, GOLD_BORDER, 1.0F);
    }

    /**
     * Bandeau supérieur rouge Mario avec pois blancs subtils façon chapeau de Toad et filet doré en bas.
     */
    public static void drawRedHeader(GuiGraphics g, int x, int y, int w, int h, float alpha) {
        if (alpha <= 0.01F || w <= 0 || h <= 0) {
            return;
        }
        g.fillGradient(x, y, x + w, y + h, withAlpha(RED_HEADER_TOP, alpha), withAlpha(RED_HEADER_BOTTOM, alpha));
        for (int px = x + 6; px < x + w - 4; px += 22) {
            g.fill(px, y + 2, Math.min(x + w - 1, px + 4), Math.min(y + h - 2, y + 6), withAlpha(0x22FFFFFF, alpha));
            if (h >= 11 && px + 11 < x + w - 3) {
                g.fill(px + 10, y + h - 6, Math.min(x + w - 1, px + 13), y + h - 3, withAlpha(0x18FFFFFF, alpha));
            }
        }
        g.fill(x, y + h - 1, x + w, y + h, withAlpha(GOLD_BORDER, alpha));
    }

    /**
     * Badge compact (identique au badge de pièces dans le bandeau de ToadShopScreen).
     */
    public static void drawBadge(GuiGraphics g, int x, int y, int w, int h, int borderColor, float alpha) {
        if (alpha <= 0.01F || w <= 0 || h <= 0) {
            return;
        }
        g.fill(x - 1, y, x + w + 2, y + h + 2, withAlpha(0x66000000, alpha));
        g.fill(x - 1, y - 1, x + w + 1, y + h + 1, withAlpha(borderColor, alpha));
        g.fillGradient(x, y, x + w, y + h, withAlpha(BADGE_TOP, alpha), withAlpha(BADGE_BOTTOM, alpha));
        g.fill(x, y, x + w, y + 1, withAlpha(0x1CFFFFFF, alpha));
    }

    public static void drawBadge(GuiGraphics g, int x, int y, int w, int h, int borderColor) {
        drawBadge(g, x, y, w, h, borderColor, 1.0F);
    }

    /**
     * Emplacement encastré sombre pour une icône d'objet ou un vinyle.
     */
    public static void drawSlot(GuiGraphics g, int x, int y, int w, int h, int borderColor, boolean hovered, float alpha) {
        if (alpha <= 0.01F || w <= 0 || h <= 0) {
            return;
        }
        g.fill(x - 1, y - 1, x + w + 1, y + h + 1, withAlpha(borderColor, alpha));
        g.fill(x, y, x + w, y + h, withAlpha(WELL_BG, alpha));
        if (hovered) {
            g.fill(x, y, x + w, y + h, withAlpha(0x38FFFFFF, alpha));
        }
    }

    /**
     * Barre de progression fine (style barre de stock de ToadShopScreen).
     */
    public static void drawProgressBar(GuiGraphics g, int x, int y, int w, int h, float ratio, int fillColor, float alpha) {
        if (alpha <= 0.01F || w <= 0 || h <= 0) {
            return;
        }
        g.fill(x, y, x + w, y + h, withAlpha(0x70000000, alpha));
        int fillW = Mth.clamp(Math.round(w * Mth.clamp(ratio, 0.0F, 1.0F)), 0, w);
        if (fillW > 0) {
            g.fill(x, y, x + fillW, y + h, withAlpha(fillColor, alpha));
            if (h >= 2) {
                g.fill(x, y, x + fillW, y + 1, withAlpha(0x50FFFFFF, alpha));
            }
        }
    }
}
