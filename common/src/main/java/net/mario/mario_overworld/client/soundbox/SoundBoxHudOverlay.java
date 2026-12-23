package net.mario.mario_overworld.client.soundbox;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.architectury.event.events.client.ClientGuiEvent;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.mario.mario_overworld.Mario_overworld;
import net.mario.mario_overworld.client.gui.MarioUiTheme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * Overlay visuel de la SoundBox (en haut à droite, en jeu, sur le menu Pause et le menu Principal),
 * harmonisé sur la charte graphique de référence de la Boutique Toad :
 * - Carte bleu-ardoise nuit en dégradé avec bordure dorée et ruban latéral rouge Mario.
 * - Alvéole encastrée sombre pour le vinyle blanc tournoyant.
 * - Typographie crème-or (titre), bleu ciel (compositeur) et blanc glacé (arrangeur).
 */
@Environment(EnvType.CLIENT)
public final class SoundBoxHudOverlay {
    private static final ResourceLocation VINYL_TEXTURE = Mario_overworld.id("textures/gui/vinyl.png");

    private SoundBoxHudOverlay() {
    }

    public static void initClient() {
        ClientGuiEvent.RENDER_HUD.register((guiGraphics, partialTick) -> {
            renderSoundBoxToast(guiGraphics, partialTick, false);
        });
    }

    public static void renderMenuSoundBox(GuiGraphics guiGraphics, float partialTick) {
        renderSoundBoxToast(guiGraphics, partialTick, true);
    }

    public static void renderPauseSoundBox(GuiGraphics guiGraphics, float partialTick) {
        renderSoundBoxToast(guiGraphics, partialTick, true);
    }

    private static void renderSoundBoxToast(GuiGraphics guiGraphics, float partialTick, boolean isMenuOrPauseScreen) {
        Minecraft mc = Minecraft.getInstance();
        if (!isMenuOrPauseScreen && (mc.player == null || mc.options.hideGui)) {
            return;
        }

        SoundBoxTrack track = SoundBoxManager.getCurrentTrack();
        if (track == null) {
            return;
        }

        float alpha = SoundBoxManager.getToastAlpha(partialTick);
        if (alpha <= 0.02F) {
            return;
        }

        Font font = mc.font;
        String line1 = "♪ " + track.getLocalizedTitle() + " (" + track.getGame() + ") ♪";
        String line2 = "♫ " + Component.translatable("hud.mario_overworld.soundbox.composer", track.getComposer()).getString();
        String line3 = "♫ " + Component.translatable("hud.mario_overworld.soundbox.arranger", track.getProducer()).getString();

        int textWidth = Math.max(font.width(line1), Math.max(font.width(line2), font.width(line3)));
        int vinylSize = 24;
        int vinylWell = vinylSize + 4;
        int ribbonW = 4;
        int padX = 6;
        int padY = 5;

        int cardW = ribbonW + padX + vinylWell + 7 + textWidth + padX + 2;
        int cardH = Math.max(vinylWell + padY * 2, 30 + padY * 2);

        int screenWidth = guiGraphics.guiWidth();
        int marginX = 10;
        int marginY = 10;

        // Glissement fluide d'entrée depuis la droite (en jeu uniquement ; fixe et net sur les menus)
        int toastTicks = SoundBoxManager.getToastTicks();
        int slideOffset = 0;
        if (!isMenuOrPauseScreen && toastTicks > 200) {
            float progress = (float) (220 - toastTicks) / 20.0F;
            float ease = 1.0F - (float) Math.pow(1.0F - progress, 3.0D);
            slideOffset = (int) ((1.0F - ease) * 34.0F);
        }

        int cardX = screenWidth - cardW - marginX + slideOffset;
        int cardY = marginY;

        // 1. Carte principale style Boutique Toad (ombre, bordure dorée, fond dégradé nuit)
        MarioUiTheme.drawPanel(guiGraphics, cardX, cardY, cardW, cardH, MarioUiTheme.GOLD_BORDER, alpha);

        // Ruban vertical rouge Mario sur le bord gauche + filet doré
        guiGraphics.fillGradient(
                cardX, cardY,
                cardX + ribbonW, cardY + cardH,
                MarioUiTheme.withAlpha(MarioUiTheme.RED_HEADER_TOP, alpha),
                MarioUiTheme.withAlpha(MarioUiTheme.RED_HEADER_BOTTOM, alpha)
        );
        guiGraphics.fill(
                cardX + ribbonW, cardY,
                cardX + ribbonW + 1, cardY + cardH,
                MarioUiTheme.withAlpha(MarioUiTheme.GOLD_BORDER, alpha)
        );

        // 2. Alvéole sombre + vinyle blanc qui tourne sur son centre
        int wellX = cardX + ribbonW + padX;
        int wellY = cardY + (cardH - vinylWell) / 2;
        MarioUiTheme.drawSlot(guiGraphics, wellX, wellY, vinylWell, vinylWell, MarioUiTheme.GOLD_SUBTLE, false, alpha);

        float vinylCenterX = wellX + vinylWell / 2.0F;
        float vinylCenterY = wellY + vinylWell / 2.0F;
        float rotation = SoundBoxManager.getVinylRotationAngle(partialTick);

        PoseStack poseStack = guiGraphics.pose();
        poseStack.pushPose();
        try {
            poseStack.translate(vinylCenterX, vinylCenterY, 0.0F);
            poseStack.mulPose(Axis.ZP.rotationDegrees(rotation));
            poseStack.translate(-vinylSize / 2.0F, -vinylSize / 2.0F, 0.0F);

            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, alpha);
            guiGraphics.blit(VINYL_TEXTURE, 0, 0, vinylSize, vinylSize, 0.0F, 0.0F, 32, 32, 32, 32);
        } finally {
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            RenderSystem.disableBlend();
            poseStack.popPose();
        }

        // 3. Textes hiérarchisés (Crème-Or / Bleu ciel / Blanc doux) avec ombre portée
        int textX = wellX + vinylWell + 7;
        int textStartY = cardY + (cardH - 30) / 2;

        guiGraphics.drawString(font, line1, textX, textStartY, MarioUiTheme.withAlpha(MarioUiTheme.TEXT_CREAM, alpha), true);
        guiGraphics.drawString(font, line2, textX, textStartY + 11, MarioUiTheme.withAlpha(MarioUiTheme.ACCENT_CYAN, alpha), true);
        guiGraphics.drawString(font, line3, textX, textStartY + 22, MarioUiTheme.withAlpha(MarioUiTheme.TEXT_SUBTLE, alpha), true);
    }
}
