package net.mario.mario_overworld.mixin;

import net.mario.mario_overworld.item.MarioCoinItem;
import net.mario.mario_overworld.item.MarioMushroomItem;
import net.mario.mario_overworld.item.MarioStarItem;
import net.mario.mario_overworld.registry.ModSounds;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundTakeItemEntityPacket;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Remplace le bruit de ramassage d'item Vanilla ("pop") par le son authentique de pièce Mario
 * lorsque le joueur ramasse une pièce (Dorée, Rouge ou Bleue).
 */
@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerMixin {

    @Redirect(
            method = "handleTakeItemEntity",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/multiplayer/ClientLevel;playLocalSound(DDDLnet/minecraft/sounds/SoundEvent;Lnet/minecraft/sounds/SoundSource;FFZ)V"
            )
    )
    private void mario_overworld$playCustomCoinPickupSound(
            ClientLevel level,
            double x,
            double y,
            double z,
            SoundEvent sound,
            SoundSource source,
            float volume,
            float pitch,
            boolean distanceDelay,
            ClientboundTakeItemEntityPacket packet
    ) {
        Entity entity = level.getEntity(packet.getItemId());
        if (entity instanceof ItemEntity itemEntity) {
            if (itemEntity.getItem().getItem() instanceof MarioCoinItem) {
                SoundEvent coinSound = ModSounds.getOrNull("item.coin.pickup");
                if (coinSound != null) {
                    level.playLocalSound(x, y, z, coinSound, source, 0.30F, 1.0F, distanceDelay);
                    return;
                }
            } else if (itemEntity.getItem().getItem() instanceof MarioStarItem
                    || itemEntity.getItem().getItem() instanceof MarioMushroomItem) {
                // Supprime le "pop" Vanilla pour laisser place aux sons Mario (1-Up, Champignon, Étoile)
                return;
            }
        }
        level.playLocalSound(x, y, z, sound, source, volume, pitch, distanceDelay);
    }
}
