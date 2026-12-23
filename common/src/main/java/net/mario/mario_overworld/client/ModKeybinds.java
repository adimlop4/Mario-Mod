package net.mario.mario_overworld.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.architectury.event.events.client.ClientTickEvent;
import dev.architectury.registry.client.keymappings.KeyMappingRegistry;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.mario.mario_overworld.client.soundbox.SoundBoxManager;
import net.mario.mario_overworld.powerup.MarioPowerUpManager;
import net.mario.mario_overworld.powerup.PlayerPowerUpData;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import org.lwjgl.glfw.GLFW;

@Environment(EnvType.CLIENT)
public final class ModKeybinds {
    public static final KeyMapping SWITCH_POWERUP = new KeyMapping(
            "key.mario_overworld.switch_powerup",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_G,
            "key.categories.mario_overworld"
    );

    public static final KeyMapping SOUNDBOX_TOAST = new KeyMapping(
            "key.mario_overworld.soundbox_toast",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_M,
            "key.categories.mario_overworld"
    );

    public static final KeyMapping USE_POWERUP = new KeyMapping(
            "key.mario_overworld.use_powerup",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_R,
            "key.categories.mario_overworld"
    );

    private ModKeybinds() {
    }

    public static void initClient() {
        KeyMappingRegistry.register(SWITCH_POWERUP);
        KeyMappingRegistry.register(SOUNDBOX_TOAST);
        KeyMappingRegistry.register(USE_POWERUP);

        ClientTickEvent.CLIENT_POST.register(client -> {
            while (SWITCH_POWERUP.consumeClick()) {
                if (client.screen == null && client.player != null) {
                    MarioPowerUpManager.requestSwitch();
                }
            }
            while (SOUNDBOX_TOAST.consumeClick()) {
                if (client.screen == null && client.player != null) {
                    SoundBoxManager.showCurrentTrackToast();
                }
            }
            while (USE_POWERUP.consumeClick()) {
                if (client.screen == null && client.player != null && PlayerPowerUpData.isActive(client.player)) {
                    PlayerPowerUpData.requestUsePowerUp();
                    client.player.swing(InteractionHand.MAIN_HAND);
                }
            }
        });
    }
}
