package net.mario.mario_overworld.client.soundbox;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.sounds.SoundEngine;

@Environment(EnvType.CLIENT)
public interface MarioSoundManagerAccess {
    SoundEngine mario_overworld$getSoundEngine();
}
