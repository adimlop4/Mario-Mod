package net.mario.mario_overworld.fabric.client;

import net.fabricmc.api.ClientModInitializer;
import net.mario.mario_overworld.client.Mario_overworldClient;

public final class Mario_overworldFabricClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        Mario_overworldClient.initClient();
    }
}
