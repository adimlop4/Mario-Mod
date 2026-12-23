package net.mario.mario_overworld.registry;

import dev.architectury.registry.CreativeTabRegistry;
import dev.architectury.registry.registries.DeferredRegister;
import dev.architectury.registry.registries.RegistrySupplier;
import net.mario.mario_overworld.Mario_overworld;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

public final class ModCreativeTabs {
    public static final DeferredRegister<CreativeModeTab> TABS =
            DeferredRegister.create(Mario_overworld.MOD_ID, Registries.CREATIVE_MODE_TAB);

    public static final RegistrySupplier<CreativeModeTab> MAIN_TAB = TABS.register("main_tab", () ->
            CreativeTabRegistry.create(
                    Component.translatable("itemGroup." + Mario_overworld.MOD_ID + ".main_tab"),
                    () -> new ItemStack(ModItems.COIN.get())
            )
    );

    private ModCreativeTabs() {
    }

    public static void register() {
        TABS.register();
        // Une cassette par piste de boombox/tracks.json, ajoutée automatiquement à l'onglet créatif
        CreativeTabRegistry.appendStack(MAIN_TAB, net.mario.mario_overworld.data.BoomboxCatalog.getAllTracks().stream()
                .<java.util.function.Supplier<ItemStack>>map(entry -> () -> net.mario.mario_overworld.item.CassetteItem.createStack(entry.id())));
    }
}
