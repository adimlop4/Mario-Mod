package net.mario.mario_overworld.mixin;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.mario.mario_overworld.client.gui.MarioPowerUpGuiRenderer;
import net.mario.mario_overworld.client.gui.WalkPhoneInventoryWidget;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.InventoryMenu;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Environment(EnvType.CLIENT)
@Mixin(InventoryScreen.class)
public abstract class InventoryScreenMixin extends AbstractContainerScreen<InventoryMenu> {

    public InventoryScreenMixin(InventoryMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title);
    }

    @Inject(method = "render", at = @At("TAIL"))
    private void mario_overworld$renderPowerUpInInventory(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
        // Affiche le cadre Power-Up sur le côté droit de l'inventaire
        int widgetX = this.leftPos + this.imageWidth + 4;
        int widgetY = this.topPos + 6;
        MarioPowerUpGuiRenderer.renderPowerUpWidget(guiGraphics, widgetX, widgetY, false);
        WalkPhoneInventoryWidget.render(guiGraphics, this.leftPos, this.topPos, this.imageWidth, mouseX, mouseY);
    }

    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void mario_overworld$onWalkPhoneSlotClick(double mouseX, double mouseY, int button, CallbackInfoReturnable<Boolean> cir) {
        if (WalkPhoneInventoryWidget.handleMouseClicked(this.leftPos, this.topPos, this.imageWidth, mouseX, mouseY, button)) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "hasClickedOutside", at = @At("HEAD"), cancellable = true)
    private void mario_overworld$preventDropWhenClickingWalkPhone(double mouseX, double mouseY, int guiLeft, int guiTop, int mouseButton, CallbackInfoReturnable<Boolean> cir) {
        if (WalkPhoneInventoryWidget.isInsidePanel(this.leftPos, this.topPos, this.imageWidth, mouseX, mouseY)) {
            cir.setReturnValue(false);
        }
    }
}
