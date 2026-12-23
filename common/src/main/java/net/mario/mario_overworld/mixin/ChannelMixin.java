package net.mario.mario_overworld.mixin;

import com.mojang.blaze3d.audio.Channel;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.mario.mario_overworld.client.soundbox.MarioChannelAccess;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Environment(EnvType.CLIENT)
@Mixin(Channel.class)
public abstract class ChannelMixin implements MarioChannelAccess {

    @Shadow
    @Final
    private int source;

    @Override
    public int mario_overworld$getSource() {
        return this.source;
    }
}
