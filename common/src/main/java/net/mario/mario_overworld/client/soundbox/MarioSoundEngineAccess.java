package net.mario.mario_overworld.client.soundbox;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.ChannelAccess;

import java.util.Map;

@Environment(EnvType.CLIENT)
public interface MarioSoundEngineAccess {
    Map<SoundInstance, ChannelAccess.ChannelHandle> mario_overworld$getInstanceToChannel();

    boolean mario_overworld$isLoaded();

    float mario_overworld$calculateVolume(SoundInstance sound);
}
