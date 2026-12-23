package net.mario.mario_overworld.item;

import net.mario.mario_overworld.entity.projectile.KoopaShellEntity;
import net.mario.mario_overworld.registry.ModSounds;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Carapace de Koopa sous forme d'item :
 * - Clic droit pour lancer la carapace devant soi !
 * - Elle roule à grande vitesse, ricoche contre les murs et fauche les monstres (et blesse les joueurs en cas de ricochet).
 */
public class KoopaShellItem extends Item {

    public KoopaShellItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand usedHand) {
        ItemStack stack = player.getItemInHand(usedHand);

        if (!level.isClientSide()) {
            Vec3 look = player.getLookAngle();
            Vec3 horiz = new Vec3(look.x, 0.0D, look.z);
            if (horiz.lengthSqr() < 1.0E-4D) {
                float yawRad = (float) Math.toRadians(player.getYRot());
                horiz = new Vec3(-Math.sin(yawRad), 0.0D, Math.cos(yawRad));
            } else {
                horiz = horiz.normalize();
            }
            Vec3 throwVelocity = new Vec3(horiz.x, Math.max(-0.08D, Math.min(look.y * 0.25D, 0.05D)), horiz.z).normalize().scale(0.85D);

            double spawnX = player.getX() + horiz.x * 0.7D;
            double spawnY = player.getY() + 0.25D;
            double spawnZ = player.getZ() + horiz.z * 0.7D;

            KoopaShellEntity shell = new KoopaShellEntity(level, spawnX, spawnY, spawnZ, player, throwVelocity);
            level.addFreshEntity(shell);

            SoundEvent kickSound = ModSounds.getOrNull("entity.koopa.stomp");
            if (kickSound != null) {
                level.playSound(null, player.blockPosition(), kickSound, SoundSource.PLAYERS, 0.85F, 1.0F);
            }

            if (!player.getAbilities().instabuild) {
                stack.shrink(1);
            }
        }

        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
    }
}
