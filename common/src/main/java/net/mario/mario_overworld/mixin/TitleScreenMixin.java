package net.mario.mario_overworld.mixin;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.mario.mario_overworld.client.soundbox.SoundBoxHudOverlay;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Mixin Client sur TitleScreen :
 * 1. Déclenche et maintient la lecture fiable d'Overworld Medley (Super Mario World) sur le Menu Principal.
 * 2. Affiche l'overlay SoundBox (titre, jeu, Nintendo, vinyle qui tourne) sans cadre en haut à droite.
 */
@Environment(EnvType.CLIENT)
@Mixin(TitleScreen.class)
public abstract class TitleScreenMixin extends Screen {

    protected TitleScreenMixin(Component title) {
        super(title);
    }

    @Inject(method = "render", at = @At("TAIL"))
    private void mario_overworld$renderMenuSoundBox(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
        SoundBoxHudOverlay.renderMenuSoundBox(guiGraphics, partialTick);
    }
}
