package net.mario.mario_overworld.mixin;

import net.mario.mario_overworld.powerup.MarioPowerUpManager;
import net.mario.mario_overworld.util.MarioCoinData;
import net.mario.mario_overworld.util.MarioFreezeManager;
import net.mario.mario_overworld.util.MarioFrozenAccess;
import net.mario.mario_overworld.entity.projectile.PiranhaPoisonCloudEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Intercepte la mort fatale d'un joueur : s'il possède au moins 1 Vie Mario ("1-Up") en réserve,
 * celle-ci agit automatiquement comme un Totem d'Immortalité façon Mario et lui sauve la vie !
 * Gère également la physique et la hauteur des sauts Mario ainsi que l'état Glaçon (FROZEN).
 */
@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin implements MarioFrozenAccess {

    @Unique
    private int mario_overworld$frozenTicks = 0;

    @Unique
    private boolean mario_overworld$wasFrozenOnHurt = false;

    @Override
    public int mario_overworld$getFrozenTicks() {
        return this.mario_overworld$frozenTicks;
    }

    @Override
    public void mario_overworld$setFrozenTicks(int ticks) {
        this.mario_overworld$frozenTicks = Math.max(0, ticks);
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void mario_overworld$tickFrozenState(CallbackInfo ci) {
        if (this.mario_overworld$frozenTicks <= 0) {
            return;
        }
        LivingEntity self = (LivingEntity) (Object) this;
        Vec3 motion = self.getDeltaMovement();
        self.setDeltaMovement(0.0D, Math.min(0.0D, motion.y), 0.0D);
        self.clearFire();
        self.yBodyRotO = self.yBodyRot;
        self.yHeadRotO = self.yHeadRot;
        self.xRotO = self.getXRot();
        self.yRotO = self.getYRot();
        self.oAttackAnim = self.attackAnim;
        self.walkAnimation.setSpeed(0.0F);
        if (self instanceof Mob mob) {
            mob.getNavigation().stop();
            mob.setJumping(false);
        }

        this.mario_overworld$frozenTicks--;
        if (!self.level().isClientSide() && self.level() instanceof ServerLevel serverLevel) {
            if (this.mario_overworld$frozenTicks <= 0) {
                MarioFreezeManager.syncFrozenState(serverLevel, self, 0);
            } else if (this.mario_overworld$frozenTicks % 20 == 0) {
                MarioFreezeManager.syncFrozenState(serverLevel, self, this.mario_overworld$frozenTicks);
            } else {
                MarioFreezeManager.trackFrozen(serverLevel, self.getId(), this.mario_overworld$frozenTicks);
            }
        }
    }

    @Inject(method = "addAdditionalSaveData", at = @At("TAIL"))
    private void mario_overworld$saveFrozenTicks(net.minecraft.nbt.CompoundTag compound, CallbackInfo ci) {
        if (this.mario_overworld$frozenTicks > 0) {
            compound.putInt("MarioFrozenTicks", this.mario_overworld$frozenTicks);
        }
    }

    @Inject(method = "readAdditionalSaveData", at = @At("TAIL"))
    private void mario_overworld$loadFrozenTicks(net.minecraft.nbt.CompoundTag compound, CallbackInfo ci) {
        if (compound.contains("MarioFrozenTicks")) {
            this.mario_overworld$frozenTicks = Math.max(0, compound.getInt("MarioFrozenTicks"));
            LivingEntity self = (LivingEntity) (Object) this;
            if (this.mario_overworld$frozenTicks > 0 && !self.level().isClientSide() && self.level() instanceof ServerLevel serverLevel) {
                MarioFreezeManager.trackFrozen(serverLevel, self.getId(), this.mario_overworld$frozenTicks);
            }
        }
    }

    @Inject(method = "isPushable", at = @At("HEAD"), cancellable = true)
    private void mario_overworld$solidFrozenMob(CallbackInfoReturnable<Boolean> cir) {
        if (this.mario_overworld$frozenTicks > 0 && !((Object) this instanceof Player)) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "serverAiStep", at = @At("HEAD"), cancellable = true)
    private void mario_overworld$freezeMobAiStep(CallbackInfo ci) {
        if (this.mario_overworld$frozenTicks > 0 && !((Object) this instanceof Player)) {
            LivingEntity self = (LivingEntity) (Object) this;
            Vec3 motion = self.getDeltaMovement();
            self.setDeltaMovement(0.0D, Math.min(0.0D, motion.y), 0.0D);
            ci.cancel();
        }
    }

    @Inject(method = "hurt", at = @At("HEAD"))
    private void mario_overworld$captureFrozenBeforeHurt(DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
        this.mario_overworld$wasFrozenOnHurt = this.mario_overworld$frozenTicks > 0
                && amount > 0.0F
                && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY);
    }

    @Inject(method = "hurt", at = @At("RETURN"))
    private void mario_overworld$shatterIceOnHit(DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValue() && this.mario_overworld$wasFrozenOnHurt) {
            this.mario_overworld$wasFrozenOnHurt = false;
            LivingEntity self = (LivingEntity) (Object) this;
            if (!self.level().isClientSide() && MarioFreezeManager.isFrozen(self)) {
                MarioFreezeManager.shatterFreeze(self, source.getEntity(), self.isAlive());
            }
        } else {
            this.mario_overworld$wasFrozenOnHurt = false;
        }
    }

    @Inject(method = "isBaby", at = @At("HEAD"), cancellable = true)
    private void mario_overworld$smallMarioIsBaby(CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof Player player && MarioPowerUpManager.isSmallMario(player)) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "getJumpPower", at = @At("RETURN"), cancellable = true)
    private void mario_overworld$overridePlayerJumpPower(CallbackInfoReturnable<Float> cir) {
        if ((Object) this instanceof Player player) {
            cir.setReturnValue(MarioPowerUpManager.getPlayerJumpPower(player, cir.getReturnValue()));
        }
    }

    /**
     * Calcule les dégâts de chute pour un joueur ayant un Power-Up (Super Mario, etc.) :
     * Comme il saute de 2 blocs de haut, son seuil de chute sécurisée passe de 3 à 5,5 blocs.
     * En dessous de 5-6 blocs, il ne prend aucun dégât de chute.
     * Au-delà, la hauteur de chute détermine les dégâts subis proportionnellement.
     * Le Mini-Mario (champi bleu) est totalement immunisé contre les chutes (dégâts = 0).
     */
    @Inject(method = "calculateFallDamage", at = @At("HEAD"), cancellable = true)
    private void mario_overworld$adjustPowerUpFallDamage(float fallDistance, float damageMultiplier, CallbackInfoReturnable<Integer> cir) {
        if ((Object) this instanceof Player player) {
            if (MarioPowerUpManager.isMiniMario(player)) {
                cir.setReturnValue(0);
                return;
            }
            if (MarioPowerUpManager.hasActivePowerUp(player)) {
                float safeThreshold = 5.5F;
                LivingEntity self = (LivingEntity) (Object) this;
                if (self.hasEffect(MobEffects.JUMP)) {
                    safeThreshold += (float) (self.getEffect(MobEffects.JUMP).getAmplifier() + 1);
                }
                if (fallDistance <= safeThreshold) {
                    cir.setReturnValue(0);
                } else {
                    cir.setReturnValue(Mth.ceil((fallDistance - safeThreshold) * damageMultiplier));
                }
            }
        }
    }

    @Inject(method = "hasLineOfSight", at = @At("HEAD"), cancellable = true)
    private void mario_overworld$poisonCloudBlocksLineOfSight(Entity target, CallbackInfoReturnable<Boolean> cir) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (PiranhaPoisonCloudEntity.blocksLineOfSight(self, target)) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "checkTotemDeathProtection", at = @At("HEAD"), cancellable = true)
    private void mario_overworld$useOneUpLifeTotem(DamageSource source, CallbackInfoReturnable<Boolean> cir) {
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return;
        }
        if ((Object) this instanceof ServerPlayer serverPlayer) {
            if (MarioCoinData.tryUseOneUpTotemOnDeath(serverPlayer)) {
                cir.setReturnValue(true);
            }
        }
    }
}
