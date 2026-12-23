package net.mario.mario_overworld.client.gui;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.architectury.event.events.client.ClientGuiEvent;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.mario.mario_overworld.block.PowShockwave;
import net.mario.mario_overworld.powerup.PlayerPowerUpData;
import net.mario.mario_overworld.registry.ModItems;
import net.mario.mario_overworld.util.MarioCoinData;
import net.mario.mario_overworld.util.MarioStarPowerManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;

import java.util.Locale;

/**
 * HUD principal du mod Super Mario: Overworld, harmonisé sur le style de référence de la Boutique Toad :
 * - Badges bleu-ardoise nuit à bordure dorée pour les Pièces Mario, les Vies (1-Up) et la Super Étoile.
 * - Cadre de statut Power-Up (Actif / Réserve [G]).
 * - Panneau de jauges Fleur (Feu / Glace) près de la hotbar.
 */
@Environment(EnvType.CLIENT)
public final class CoinHudOverlay {
    private static ItemStack cachedCoinIcon;
    private static ItemStack cachedOneUpIcon;
    private static ItemStack cachedStarIcon;

    private CoinHudOverlay() {
    }

    public static void initClient() {
        ClientGuiEvent.RENDER_HUD.register(CoinHudOverlay::renderCoinHud);
    }

    private static void renderCoinHud(GuiGraphics guiGraphics, float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui) {
            return;
        }

        int shakeTicks = PowShockwave.ClientHandler.getClientShakeTicks();
        if (shakeTicks > 0) {
            float intensity = PowShockwave.ClientHandler.getClientShakeIntensity();
            if (shakeTicks > 24) {
                int alpha = Mth.clamp((int) (45.0F * (shakeTicks - 24) / 6.0F * intensity), 0, 255);
                if (alpha > 0) {
                    guiGraphics.fill(0, 0, guiGraphics.guiWidth(), guiGraphics.guiHeight(), (alpha << 24) | 0x3399FF);
                }
            }
        }

        if (mc.player.hasEffect(MobEffects.DARKNESS) && mc.player.hasEffect(MobEffects.BLINDNESS)) {
            renderInkyScreenBlotches(guiGraphics);
        }

        if (cachedCoinIcon == null || cachedCoinIcon.isEmpty()) {
            cachedCoinIcon = new ItemStack(ModItems.COIN.get());
        }
        if (cachedOneUpIcon == null || cachedOneUpIcon.isEmpty()) {
            cachedOneUpIcon = new ItemStack(ModItems.ONE_UP_MUSHROOM.get());
        }

        Font font = mc.font;
        long now = System.currentTimeMillis();

        int baseX = 10;
        int baseY = 10;
        int badgeH = 20;

        // 1. Badge Pièces Mario (style identique au badge du bandeau Boutique Toad)
        int coins = MarioCoinData.getClientCoins();
        long elapsedMs = now - MarioCoinData.getLastClientChangeTimeMs();
        int lastDelta = MarioCoinData.getLastClientDelta();

        long deltaDisplayDuration = Math.abs(lastDelta) >= 100 ? 2500L : 900L;
        boolean showDelta = elapsedMs >= 0 && elapsedMs < deltaDisplayDuration && lastDelta != 0;
        String coinText = String.valueOf(coins);
        String deltaText = showDelta ? " " + (lastDelta > 0 ? "+" : "") + lastDelta : "";

        int coinBadgeW = Math.max(46, 26 + font.width(coinText) + (showDelta ? font.width(deltaText) : 0));
        boolean losingCoins = elapsedMs >= 0 && elapsedMs < 600 && lastDelta < 0;
        boolean gainingCoins = elapsedMs >= 0 && elapsedMs < 350 && lastDelta > 0;
        int coinBorder = losingCoins
                ? MarioUiTheme.ACCENT_RED
                : (gainingCoins ? MarioUiTheme.TEXT_CREAM : MarioUiTheme.GOLD_BORDER);

        float coinScale = 1.0F;
        if (elapsedMs >= 0 && elapsedMs < 240) {
            float progress = 1.0F - (elapsedMs / 240.0F);
            coinScale = 1.0F + 0.10F * progress;
        }

        PoseStack pose = guiGraphics.pose();
        pose.pushPose();
        pose.translate(baseX + coinBadgeW / 2.0F, baseY + badgeH / 2.0F, 0.0F);
        pose.scale(coinScale, coinScale, 1.0F);
        pose.translate(-(baseX + coinBadgeW / 2.0F), -(baseY + badgeH / 2.0F), 0.0F);

        MarioUiTheme.drawBadge(guiGraphics, baseX, baseY, coinBadgeW, badgeH, coinBorder);
        guiGraphics.renderItem(cachedCoinIcon, baseX + 3, baseY + 2);

        int coinTextColor = losingCoins ? MarioUiTheme.ACCENT_RED : MarioUiTheme.TEXT_GOLD;
        guiGraphics.drawString(font, coinText, baseX + 22, baseY + 6, coinTextColor, true);
        if (showDelta) {
            int deltaColor = lastDelta > 0 ? MarioUiTheme.ACCENT_GREEN : MarioUiTheme.ACCENT_RED;
            guiGraphics.drawString(font, deltaText, baseX + 22 + font.width(coinText), baseY + 6, deltaColor, true);
        }
        pose.popPose();

        // 2. Badge Vies (1-Up) aligné juste à droite du badge Pièces
        int lives = MarioCoinData.getClientLives();
        long oneUpElapsedMs = now - MarioCoinData.getLastClientOneUpTimeMs();
        boolean showOneUpFlash = oneUpElapsedMs >= 0 && oneUpElapsedMs < 1400;
        String lifeText = "x" + lives;
        String oneUpTag = showOneUpFlash ? " 1-UP!" : "";

        int lifeBadgeX = baseX + coinBadgeW + 6;
        int lifeBadgeW = Math.max(42, 26 + font.width(lifeText) + (showOneUpFlash ? font.width(oneUpTag) : 0));
        int lifeBorder = showOneUpFlash ? MarioUiTheme.ACCENT_GREEN : MarioUiTheme.GOLD_BORDER;

        MarioUiTheme.drawBadge(guiGraphics, lifeBadgeX, baseY, lifeBadgeW, badgeH, lifeBorder);
        guiGraphics.renderItem(cachedOneUpIcon, lifeBadgeX + 3, baseY + 2);
        guiGraphics.drawString(font, lifeText, lifeBadgeX + 22, baseY + 6, MarioUiTheme.ACCENT_GREEN, true);
        if (showOneUpFlash) {
            guiGraphics.drawString(font, oneUpTag, lifeBadgeX + 22 + font.width(lifeText), baseY + 6, 0xFF66FFAA, true);
        }

        // 3. Cadre de Statut Power-Up (Actif & Réserve [G]) sous la rangée de badges
        int nextY = baseY + badgeH + 6;
        MarioPowerUpGuiRenderer.renderPowerUpWidget(guiGraphics, baseX, nextY, true);
        nextY += MarioPowerUpGuiRenderer.WIDGET_HEIGHT + 6;

        if (lastDelta > 0 && elapsedMs >= 0 && elapsedMs < 2400) {
            int progress = MarioCoinData.clientProgress();
            int x = baseX;
            MarioUiTheme.drawBadge(guiGraphics, x, nextY, 71, badgeH, MarioUiTheme.ACCENT_GREEN);
            guiGraphics.drawString(font, "1-UP " + progress + "/100", x + 5, nextY + 4, 0xFFE0FFEB, true);
            guiGraphics.fill(x + 5, nextY + 14, x + 66, nextY + 16, 0xFF344754);
            guiGraphics.fill(x + 5, nextY + 14, x + 5 + progress * 61 / 100, nextY + 16, 0xFF55FF88);
            nextY += badgeH + 6;
        }

        // 4. Badge Chronomètre Super Étoile (13,5s) avec barre de progression arc-en-ciel
        int starTicks = MarioStarPowerManager.getClientStarTicks();
        if (starTicks > 0) {
            if (cachedStarIcon == null || cachedStarIcon.isEmpty()) {
                cachedStarIcon = new ItemStack(ModItems.SUPER_STAR.get());
            }
            float secondsLeft = starTicks / 20.0F;
            float ratio = Mth.clamp(starTicks / (float) MarioStarPowerManager.STAR_DURATION_TICKS, 0.0F, 1.0F);
            String starText = String.format(Locale.ROOT, "%.1fs", secondsLeft);
            int rainbowColor = 0xFF000000 | Mth.hsvToRgb((now % 1000L) / 1000.0F, 0.75F, 1.0F);

            int starBadgeW = MarioPowerUpGuiRenderer.WIDGET_WIDTH;
            int starBadgeH = 22;
            MarioUiTheme.drawBadge(guiGraphics, baseX, nextY, starBadgeW, starBadgeH, rainbowColor);
            guiGraphics.renderItem(cachedStarIcon, baseX + 4, nextY + 2);
            guiGraphics.drawString(font, starText, baseX + 24, nextY + 5, rainbowColor, true);
            MarioUiTheme.drawProgressBar(guiGraphics, baseX + 4, nextY + starBadgeH - 4, starBadgeW - 8, 2, ratio, rainbowColor, 1.0F);
        }

        // 5. HUD Power-Up Fleur (Feu / Glace) près de la Hotbar : style carte Boutique Toad
        PlayerPowerUpData.ClientState flowerState = PlayerPowerUpData.getClientLocalState();
        if (flowerState.powerUpType().isActive()) {
            renderHotbarFlowerHud(guiGraphics, font, flowerState);
        }
    }

    private static void renderHotbarFlowerHud(
            GuiGraphics guiGraphics,
            Font font,
            PlayerPowerUpData.ClientState state
    ) {
        int panelW = 104;
        int panelH = 22;
        int hudX = Math.max(6, Math.min(guiGraphics.guiWidth() - panelW - 6, guiGraphics.guiWidth() / 2 + 96));
        int hudY = guiGraphics.guiHeight() - panelH - 4;

        boolean isFire = state.powerUpType() == PlayerPowerUpData.PowerUpType.FIRE;
        int accentColor = isFire ? MarioUiTheme.ACCENT_FIRE : MarioUiTheme.ACCENT_ICE;
        int accentDark = isFire ? MarioUiTheme.ACCENT_FIRE_DARK : MarioUiTheme.ACCENT_ICE_DARK;

        int maxShots = PlayerPowerUpData.MAX_SHOTS;
        int shots = state.remainingShots();
        float progress = state.rechargeProgress();

        // Panneau référence Boutique Toad + filet d'accent Feu/Glace en haut
        MarioUiTheme.drawPanel(guiGraphics, hudX, hudY, panelW, panelH, MarioUiTheme.GOLD_BORDER, 1.0F);
        guiGraphics.fill(hudX, hudY, hudX + panelW, hudY + 1, accentColor);

        // Emplacement encastré pour l'icône de Fleur
        MarioUiTheme.drawSlot(guiGraphics, hudX + 3, hudY + 3, 16, 16, MarioUiTheme.GOLD_SUBTLE, false, 1.0F);
        ItemStack iconStack = state.powerUpType().createIconStack();
        if (!iconStack.isEmpty()) {
            guiGraphics.renderItem(iconStack, hudX + 3, hudY + 3);
        }

        // Séparateur vertical doré
        guiGraphics.fill(hudX + 22, hudY + 3, hudX + 23, hudY + panelH - 3, MarioUiTheme.GOLD_SUBTLE);

        // Rangée de 15 jauges : pleines = tirs prêts, la prochaine se remplit en temps réel
        Minecraft mc = Minecraft.getInstance();
        float pulse = 0.65F + 0.35F * Mth.sin(((mc.level != null ? mc.level.getGameTime() : 0L) + mc.getFrameTime()) * 0.35F);
        int gaugeStartX = hudX + 26;
        for (int i = 0; i < maxShots; i++) {
            int px = gaugeStartX + i * 5;
            int py = hudY + 3;
            int ph = 8;
            guiGraphics.fill(px, py, px + 4, py + ph, 0xBB0C1020);
            if (i < shots) {
                guiGraphics.fill(px, py, px + 4, py + ph, accentColor);
                guiGraphics.fill(px, py, px + 4, py + 1, 0x70FFFFFF);
            } else if (i == shots) {
                int fillH = Math.max(1, Math.round(ph * progress));
                guiGraphics.fill(px, py + ph - fillH, px + 4, py + ph, accentDark);
                int pulseAlpha = (int) (0xFF * pulse);
                guiGraphics.fill(px, py + ph - fillH, px + 4, py + ph - fillH + 1, (pulseAlpha << 24) | (accentColor & 0xFFFFFF));
            }
        }

        // Ligne inférieure : tolérance aux coups (pips rouges dans des alvéoles sombres)
        int maxTolerance = PlayerPowerUpData.MAX_HIT_TOLERANCE;
        int currentTolerance = state.hitTolerance();
        for (int i = 0; i < maxTolerance; i++) {
            int pipX = gaugeStartX + i * 9;
            int pipY = hudY + 14;
            guiGraphics.fill(pipX - 1, pipY - 1, pipX + 8, pipY + 5, 0x88000000);
            int pipColor = i < currentTolerance ? MarioUiTheme.ACCENT_RED : 0xAA262E46;
            guiGraphics.fill(pipX, pipY, pipX + 7, pipY + 4, pipColor);
            if (i < currentTolerance) {
                guiGraphics.fill(pipX, pipY, pipX + 7, pipY + 1, 0x55FFFFFF);
            }
        }
    }

    private static void renderInkyScreenBlotches(GuiGraphics guiGraphics) {
        int w = guiGraphics.guiWidth();
        int h = guiGraphics.guiHeight();
        float pulse = 0.85F + 0.15F * Mth.sin(System.currentTimeMillis() / 220.0F);
        int outerAlpha = Mth.clamp((int) (185.0F * pulse), 120, 220);
        int centerAlpha = Mth.clamp((int) (150.0F * pulse), 100, 195);
        int outerInk = (outerAlpha << 24) | 0x09080E;
        int centerInk = (centerAlpha << 24) | 0x0D0B14;

        int[][] blotches = new int[][]{
                {w / 5, h / 4, 34},
                {w * 3 / 4, h / 5, 28},
                {w / 2 - 18, h / 2 - 10, 42},
                {w / 3, h * 3 / 4, 30},
                {w * 4 / 5, h * 2 / 3, 36}
        };
        for (int i = 0; i < blotches.length; i++) {
            int cx = blotches[i][0];
            int cy = blotches[i][1];
            int r = blotches[i][2];
            int color = (i == 2) ? centerInk : outerInk;
            guiGraphics.fill(cx - r, cy - r / 2, cx + r, cy + r / 2, color);
            guiGraphics.fill(cx - r / 2, cy - r, cx + r / 2, cy + r, color);
            guiGraphics.fill(cx - r / 3, cy + r - 4, cx - r / 3 + 7, cy + r + 16, outerInk);
            guiGraphics.fill(cx + r / 4, cy + r - 6, cx + r / 4 + 5, cy + r + 12, outerInk);
        }
    }
}
