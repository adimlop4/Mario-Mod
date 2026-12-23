package net.mario.mario_overworld.fabric;

import net.mario.mario_overworld.Mario_overworld;
import net.fabricmc.api.ModInitializer;

public final class Mario_overworldFabric implements ModInitializer {
    @Override
    public void onInitialize() {
        // This code runs as soon as Minecraft is in a mod-load-ready state.
        // However, some things (like resources) may still be uninitialized.
        // Proceed with mild caution.

        // Run our common setup.
        Mario_overworld.init();
    }
}
