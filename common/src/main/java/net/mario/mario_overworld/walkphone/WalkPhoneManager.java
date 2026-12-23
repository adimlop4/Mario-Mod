package net.mario.mario_overworld.walkphone;

import dev.architectury.networking.NetworkManager;
import io.netty.buffer.Unpooled;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.mario.mario_overworld.Mario_overworld;
import net.mario.mario_overworld.item.CassetteItem;
import net.mario.mario_overworld.item.WalkPhoneItem;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * Gestionnaire réseau et serveur de l'emplacement Cassette dédié au WalkPhone
 * dans l'inventaire du joueur.
 */
public final class WalkPhoneManager {
    public static final ResourceLocation SLOT_CLICK_PACKET = Mario_overworld.id("walkphone_slot_click");

    private WalkPhoneManager() {
    }

    public static void initCommon() {
        NetworkManager.registerReceiver(NetworkManager.Side.C2S, SLOT_CLICK_PACKET, (buf, context) -> {
            context.queue(() -> {
                if (context.getPlayer() instanceof ServerPlayer player) {
                    handleSlotClick(player);
                }
            });
        });
    }

    public static @Nullable ItemStack findPlayerWalkPhone(@Nullable Player player) {
        if (player == null) {
            return null;
        }
        ItemStack head = player.getItemBySlot(EquipmentSlot.HEAD);
        if (!head.isEmpty() && head.getItem() instanceof WalkPhoneItem) {
            return head;
        }
        ItemStack offhand = player.getOffhandItem();
        if (!offhand.isEmpty() && offhand.getItem() instanceof WalkPhoneItem) {
            return offhand;
        }
        for (ItemStack invStack : player.getInventory().items) {
            if (!invStack.isEmpty() && invStack.getItem() instanceof WalkPhoneItem) {
                return invStack;
            }
        }
        return null;
    }

    public static void handleSlotClick(ServerPlayer player) {
        if (player.containerMenu != player.inventoryMenu) {
            return;
        }
        ItemStack walkphone = findPlayerWalkPhone(player);
        if (walkphone == null || walkphone.isEmpty()) {
            return;
        }

        ItemStack carried = player.containerMenu.getCarried();
        ItemStack existingCassette = WalkPhoneItem.createCassetteStack(walkphone);

        if (!carried.isEmpty()) {
            if (carried.getItem() instanceof CassetteItem) {
                String newTrackId = CassetteItem.getTrackId(carried);
                if (newTrackId == null) {
                    return;
                }
                WalkPhoneItem.setTrackId(walkphone, newTrackId);
                if (carried.getCount() > 1) {
                    carried.shrink(1);
                    if (!existingCassette.isEmpty() && !player.getInventory().add(existingCassette)) {
                        player.drop(existingCassette, false);
                    }
                } else {
                    player.containerMenu.setCarried(existingCassette);
                }
                player.level().playSound(null, player.blockPosition(), SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.PLAYERS, 0.7F, 1.15F);
                player.inventoryMenu.broadcastChanges();
            } else {
                player.level().playSound(null, player.blockPosition(), SoundEvents.VILLAGER_NO, SoundSource.PLAYERS, 0.5F, 1.4F);
            }
            return;
        }

        if (!existingCassette.isEmpty()) {
            WalkPhoneItem.setTrackId(walkphone, null);
            player.containerMenu.setCarried(existingCassette);
            player.level().playSound(null, player.blockPosition(), SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.PLAYERS, 0.7F, 0.75F);
            player.inventoryMenu.broadcastChanges();
        }
    }

    @Environment(EnvType.CLIENT)
    public static void sendSlotClick() {
        NetworkManager.sendToServer(SLOT_CLICK_PACKET, new FriendlyByteBuf(Unpooled.buffer()));
    }
}
