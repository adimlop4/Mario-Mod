package net.mario.mario_overworld.mixin;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.mario.mario_overworld.client.soundbox.SoundBoxHudOverlay;
import net.mario.mario_overworld.client.soundbox.SoundBoxManager;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Mixin sur PauseScreen (menu Échap) :
 * 1. Maintient la lecture continue de la musique SoundBox en pause.
 * 2. Affiche en continu le HUD Vintage SoundBox (titre, jeu, Nintendo, vinyle qui tourne)
 *    tout en haut à droite de l'écran lorsque le jeu est mis en pause.
 */
@Environment(EnvType.CLIENT)
@Mixin(PauseScreen.class)
public abstract class PauseScreenMixin extends Screen {

    protected PauseScreenMixin(Component title) {
        super(title);
    }

    @Inject(method = "init", at = @At("TAIL"))
    private void mario_overworld$onPauseInit(CallbackInfo ci) {
        SoundBoxManager.showCurrentTrackToast();
        SoundBoxManager.unpauseActiveSoundChannel();
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void mario_overworld$onPauseTick(CallbackInfo ci) {
        SoundBoxManager.unpauseActiveSoundChannel();
    }

    @Inject(method = "render", at = @At("TAIL"))
    private void mario_overworld$renderPauseSoundBox(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
        SoundBoxHudOverlay.renderPauseSoundBox(guiGraphics, partialTick);
    }
}
