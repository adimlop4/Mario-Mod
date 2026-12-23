package net.mario.mario_overworld;

import net.mario.mario_overworld.block.MarioBlockHelper;
import net.mario.mario_overworld.powerup.MarioPowerUpManager;
import net.mario.mario_overworld.powerup.PlayerPowerUpData;
import net.mario.mario_overworld.registry.ModBlocks;
import net.mario.mario_overworld.registry.ModCreativeTabs;
import net.mario.mario_overworld.registry.ModEntities;
import net.mario.mario_overworld.registry.ModFeatures;
import net.mario.mario_overworld.registry.ModItems;
import net.mario.mario_overworld.registry.ModSounds;
import net.mario.mario_overworld.registry.ModStructures;
import net.mario.mario_overworld.util.MarioCoinData;
import net.mario.mario_overworld.util.MarioStarPowerManager;
import net.mario.mario_overworld.worldgen.MarioFormationManager;
import net.minecraft.resources.ResourceLocation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import software.bernie.geckolib.GeckoLib;

public final class Mario_overworld {
    public static final String MOD_ID = "mario_overworld";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    public static void init() {
        LOGGER.info("Initializing Super Mario: Overworld ({})...", MOD_ID);

        // Initialisation de GeckoLib 4
        GeckoLib.initialize();

        // Ordre d'enregistrement : Onglets -> Sons -> Entités -> Blocs -> Items (inclut les Spawn Eggs des Entités)
        ModCreativeTabs.register();
        ModSounds.register();
        ModEntities.register();
        ModBlocks.register();
        net.mario.mario_overworld.registry.ModBlockEntities.register();
        ModItems.register();
        ModFeatures.register();
        ModStructures.register();
        MarioCoinData.initCommon();
        net.mario.mario_overworld.util.MarioFreezeManager.initCommon();
        net.mario.mario_overworld.entity.projectile.PiranhaPoisonCloudEntity.initCommon();
        net.mario.mario_overworld.entity.custom.GoombaPackAI.init();
        net.mario.mario_overworld.adventure.PipeNetwork.init();
        net.mario.mario_overworld.adventure.Journal.init();
        MarioStarPowerManager.initCommon();
        MarioFormationManager.init();
        MarioBlockHelper.initCommon();
        MarioPowerUpManager.initCommon();
        PlayerPowerUpData.initCommon();
        net.mario.mario_overworld.powerup.PortablePiranhaManager.initCommon();
        net.mario.mario_overworld.item.PiranhaSeedItem.initCommon();
        net.mario.mario_overworld.command.ToadHouseCommand.init();
        net.mario.mario_overworld.shop.ToadShopManager.initCommon();
        net.mario.mario_overworld.walkphone.WalkPhoneManager.initCommon();

        LOGGER.info("[Super Mario: Overworld] Le mod Mario Overworld est correctement initialise et pret ! (MOD_ID: {})", MOD_ID);
    }

    /**
     * Utilitaire rapide pour créer un ResourceLocation sous le namespace "mario_overworld".
     */
    public static ResourceLocation id(String path) {
        return new ResourceLocation(MOD_ID, path);
    }
}
