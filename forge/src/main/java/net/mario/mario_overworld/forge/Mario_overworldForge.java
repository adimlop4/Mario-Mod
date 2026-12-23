package net.mario.mario_overworld.forge;

import dev.architectury.platform.forge.EventBuses;
import net.mario.mario_overworld.Mario_overworld;
import net.mario.mario_overworld.client.Mario_overworldClient;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

@Mod(Mario_overworld.MOD_ID)
public final class Mario_overworldForge {
    public Mario_overworldForge() {
        IEventBus modEventBus = FMLJavaModLoadingContext.get().getModEventBus();

        // Submit our event bus to let Architectury API register our content on the right time.
        EventBuses.registerModEventBus(Mario_overworld.MOD_ID, modEventBus);

        // Run our common setup.
        Mario_overworld.init();

        // Run our client setup safely on Forge Client.
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> Mario_overworldClient::initClient);
    }
}
