package net.mario.mario_overworld.mixin;

import net.mario.mario_overworld.block.PowShockwave;
import net.mario.mario_overworld.item.MarioCoinItem;
import net.mario.mario_overworld.item.MarioMushroomItem;
import net.mario.mario_overworld.item.MarioStarItem;
import net.mario.mario_overworld.item.PowBlockItem;
import net.mario.mario_overworld.util.MarioCoinData;
import net.mario.mario_overworld.util.MarioStarPowerManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;
import java.util.UUID;

/**
 * Gère le comportement des Pièces Mario au sol :
 * 1. Empêche les pièces de fusionner entre elles au sol pour préserver le cercle de 5 pièces (style Mario Odyssey).
 * 2. Hitbox de collecte agrandie (sans aimantation physique) : permet de lancer les pièces normalement,
 *    et dès qu'on touche la hitbox élargie de la pièce, elle est immédiatement récupérée !
 */
@Mixin(ItemEntity.class)
public abstract class ItemEntityMixin {

    @Shadow
    public abstract ItemStack getItem();

    @Shadow
    private int pickupDelay;

    @Shadow
    private @Nullable UUID target;

    @Inject(method = "mergeWithNeighbours", at = @At("HEAD"), cancellable = true)
    private void mario_overworld$preventCoinMerging(CallbackInfo ci) {
        ItemStack stack = this.getItem();
        if (!stack.isEmpty() && (stack.getItem() instanceof MarioCoinItem
                || stack.getItem() instanceof MarioStarItem
                || stack.getItem() instanceof MarioMushroomItem)) {
            ci.cancel();
        }
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void mario_overworld$checkEnlargedCoinHitbox(CallbackInfo ci) {
        ItemEntity self = (ItemEntity) (Object) this;
        if (self.level().isClientSide() || !self.isAlive() || this.pickupDelay > 0) {
            return;
        }

        ItemStack stack = this.getItem();
        if (stack.isEmpty() || !(stack.getItem() instanceof MarioCoinItem coinItem)) {
            return;
        }

        // Hitbox de collecte agrandie correspondant à la taille réelle du modèle 3D de la pièce Mario
        AABB enlargedCoinBox = self.getBoundingBox().inflate(0.65D, 0.45D, 0.65D);
        List<Player> touchingPlayers = self.level().getEntitiesOfClass(
                Player.class,
                enlargedCoinBox,
                p -> !p.isSpectator() && p.isAlive() && (this.target == null || this.target.equals(p.getUUID()))
        );

        if (!touchingPlayers.isEmpty()) {
            this.mario_overworld$doCollectCoin(self, touchingPlayers.get(0), stack, coinItem);
        }
    }

    /**
     * Comportement emblématique de la Super Étoile Mario au sol :
     * Dès qu'elle touche le sol, elle rebondit lentement et avance avec fluidité pour que le joueur doive la poursuivre !
     */
    @Inject(method = "tick", at = @At("TAIL"))
    private void mario_overworld$tickBouncingStar(CallbackInfo ci) {
        ItemEntity self = (ItemEntity) (Object) this;
        if (self.level().isClientSide() || !self.isAlive()) {
            return;
        }

        ItemStack stack = self.getItem();
        if (stack.isEmpty() || !(stack.getItem() instanceof MarioStarItem)) {
            return;
        }

        Vec3 movement = self.getDeltaMovement();

        // 1. Rebond vertical dès qu'elle touche le sol (style Mario)
        if (self.onGround()) {
            double bounceVelocity = 0.38D; // Hauteur de rebond d'environ 1.5 bloc
            double forwardSpeed = 0.12D;

            double vx = movement.x;
            double vz = movement.z;
            double hLen = Math.sqrt(vx * vx + vz * vz);

            // Si elle ralentit ou s'arrête, on maintient sa direction d'avancement
            if (hLen < 0.04D) {
                // Choisit une direction en s'éloignant doucement du joueur le plus proche
                Player nearest = self.level().getNearestPlayer(self, 8.0D);
                if (nearest != null) {
                    double dx = self.getX() - nearest.getX();
                    double dz = self.getZ() - nearest.getZ();
                    double dLen = Math.sqrt(dx * dx + dz * dz);
                    if (dLen > 0.05D) {
                        vx = (dx / dLen) * forwardSpeed;
                        vz = (dz / dLen) * forwardSpeed;
                    } else {
                        double angle = self.level().random.nextDouble() * Math.PI * 2.0D;
                        vx = Math.cos(angle) * forwardSpeed;
                        vz = Math.sin(angle) * forwardSpeed;
                    }
                } else {
                    double angle = self.level().random.nextDouble() * Math.PI * 2.0D;
                    vx = Math.cos(angle) * forwardSpeed;
                    vz = Math.sin(angle) * forwardSpeed;
                }
            } else {
                vx = (vx / hLen) * forwardSpeed;
                vz = (vz / hLen) * forwardSpeed;
            }

            self.setDeltaMovement(vx, bounceVelocity, vz);
            self.hasImpulse = true;

            // Petit son discret de rebond et particules d'étoile
            if (self.level() instanceof ServerLevel serverLevel) {
                serverLevel.sendParticles(
                        ParticleTypes.END_ROD,
                        self.getX(), self.getY() + 0.1D, self.getZ(),
                        3, 0.15D, 0.05D, 0.15D, 0.02D
                );
            }
        }

        // 2. Rebond contre les murs : si elle percute un obstacle horizontal, elle repart dans l'autre sens
        if (self.horizontalCollision) {
            self.setDeltaMovement(-movement.x * 0.9D, movement.y, -movement.z * 0.9D);
        }
    }

    /**
     * Bloc POW projeté, lâché ou sorti d'un bloc :
     * Dès qu'il percute le sol, il fait tout trembler dans un rayon de 25m et disparaît !
     */
    @Inject(method = "tick", at = @At("TAIL"))
    private void mario_overworld$tickPowImpact(CallbackInfo ci) {
        ItemEntity self = (ItemEntity) (Object) this;
        if (self.level().isClientSide() || !self.isAlive()) {
            return;
        }

        ItemStack stack = self.getItem();
        if (stack.isEmpty() || !(stack.getItem() instanceof PowBlockItem) || !self.getTags().contains("MarioThrownPow")) {
            return;
        }

        if (self.onGround() || self.verticalCollision) {
            BlockPos impactPos = self.blockPosition();
            // En 1.20.1, le lanceur de l'item est récupéré via getOwner() (TraceableEntity)
            Entity thrower = self.getOwner();
            self.discard();
            PowShockwave.trigger(self.level(), impactPos, thrower);
        }
    }

    @Inject(method = "playerTouch", at = @At("HEAD"), cancellable = true)
    private void mario_overworld$collectCoinOrStar(Player player, CallbackInfo ci) {
        ItemEntity self = (ItemEntity) (Object) this;
        if (self.level().isClientSide()) {
            return;
        }

        ItemStack stack = this.getItem();
        if (stack.isEmpty()) {
            return;
        }

        if (stack.getItem() instanceof MarioMushroomItem mushroomItem) {
            if (this.pickupDelay == 0 && (this.target == null || this.target.equals(player.getUUID()))) {
                // Règle Mario : si le joueur a déjà ce Power-Up actif (Super Champi, Mini Champi, etc.),
                // il ne se consomme pas une deuxième fois et va directement se ranger dans son inventaire !
                if (mushroomItem.isThisPowerUpActive(player)) {
                    ItemStack addedSample = stack.copy();
                    ItemStack pickup = stack.copy();
                    int originalCount = pickup.getCount();
                    if (player.getInventory().add(pickup)) {
                        int taken = originalCount - pickup.getCount();
                        player.take(self, taken);
                        if (pickup.isEmpty()) {
                            self.discard();
                        } else {
                            self.setItem(pickup);
                        }
                        player.awardStat(Stats.ITEM_PICKED_UP.get(mushroomItem), taken);
                        player.onItemPickup(self);
                        player.level().playSound(null, player.blockPosition(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.6F, 1.25F);
                        if (player instanceof ServerPlayer serverPlayer) {
                            net.mario.mario_overworld.powerup.MarioPowerUpManager.onPowerUpAddedToInventory(serverPlayer, addedSample);
                        }
                    }
                    ci.cancel();
                    return;
                }

                if (player instanceof ServerPlayer serverPlayer) {
                    MarioMushroomItem.applyMushroomEffects(serverPlayer, mushroomItem.getMushroomType(), stack);
                }
                player.take(self, 1);
                stack.shrink(1);
                if (stack.isEmpty()) {
                    self.discard();
                    stack.setCount(1);
                }
                player.awardStat(Stats.ITEM_PICKED_UP.get(mushroomItem), 1);
                player.onItemPickup(self);
            }
            ci.cancel();
            return;
        }

        if (stack.getItem() instanceof MarioStarItem starItem) {
            if (this.pickupDelay == 0 && (this.target == null || this.target.equals(player.getUUID()))) {
                // Si la Super Étoile est déjà active, elle ne se consomme pas à nouveau et va dans l'inventaire
                if (MarioStarPowerManager.isStarActive(player)) {
                    ItemStack pickup = stack.copy();
                    int originalCount = pickup.getCount();
                    if (player.getInventory().add(pickup)) {
                        int taken = originalCount - pickup.getCount();
                        player.take(self, taken);
                        if (pickup.isEmpty()) {
                            self.discard();
                        } else {
                            self.setItem(pickup);
                        }
                        player.awardStat(Stats.ITEM_PICKED_UP.get(starItem), taken);
                        player.onItemPickup(self);
                        player.level().playSound(null, player.blockPosition(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.6F, 1.25F);
                    }
                    ci.cancel();
                    return;
                }

                if (player instanceof ServerPlayer serverPlayer) {
                    MarioStarPowerManager.activateStarPower(serverPlayer);
                }
                player.take(self, 1);
                stack.shrink(1);
                if (stack.isEmpty()) {
                    self.discard();
                    stack.setCount(1);
                }
                player.awardStat(Stats.ITEM_PICKED_UP.get(starItem), 1);
                player.onItemPickup(self);
            }
            ci.cancel();
            return;
        }

        if (!(stack.getItem() instanceof MarioCoinItem coinItem)) {
            return;
        }

        if (this.pickupDelay == 0 && (this.target == null || this.target.equals(player.getUUID()))) {
            this.mario_overworld$doCollectCoin(self, player, stack, coinItem);
        }

        ci.cancel();
    }

    @Unique
    private void mario_overworld$doCollectCoin(ItemEntity self, Player player, ItemStack stack, MarioCoinItem coinItem) {
        int count = stack.getCount();
        int coinValue = Math.max(1, count * coinItem.getCoinValue());
        boolean countsForOneUp = !MarioCoinData.isPlayerDroppedCoin(self);

        MarioCoinData.addCoins(player, coinValue, countsForOneUp);
        player.take(self, count);
        self.discard();
        player.awardStat(Stats.ITEM_PICKED_UP.get(coinItem), count);
        player.onItemPickup(self);
    }
}
