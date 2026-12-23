package net.mario.mario_overworld.client.soundbox;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;

@Environment(EnvType.CLIENT)
public interface MarioChannelAccess {
    int mario_overworld$getSource();
}
