package net.mario.mario_overworld.mixin;

import net.mario.mario_overworld.block.MarioBumpableBlock;
import net.mario.mario_overworld.item.MarioCoinItem;
import net.mario.mario_overworld.powerup.MarioPowerUpManager;
import net.mario.mario_overworld.powerup.PlayerPowerUpData;
import net.mario.mario_overworld.util.MarioCoinData;
import net.mario.mario_overworld.util.MarioPlayerCoinAccess;
import net.mario.mario_overworld.util.MarioStarPowerManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Stocke et sauvegarde le compteur de pièces et de vies 1-Up directement dans l'entité Player
 * de chaque monde/serveur (pour que chaque monde ait sa propre progression indépendante).
 */
@Mixin(Player.class)
public abstract class PlayerMixin implements MarioPlayerCoinAccess {

    @Unique
    private int mario_overworld$coins = 0;

    @Unique
    private int mario_overworld$lives = 0;

    @Unique
    private int mario_overworld$oneUpProgress = 0;

    @Unique
    private int mario_overworld$blockBumpCooldown = 0;

    @Unique
    private double mario_overworld$prevY = 0.0D;

    @Unique
    private boolean mario_overworld$groundPounding = false;

    @Unique
    private boolean mario_overworld$prevSneak = false;

    @Unique
    private int mario_overworld$groundPoundTicks = 0;

    @Unique
    private double mario_overworld$groundPoundPeakY = 0.0D;

    @Unique
    private int mario_overworld$stompGraceTicks = 0;

    @Unique
    private boolean mario_overworld$wasAliveBeforeHurt = true;

    @Override
    public int mario_overworld$getCoins() {
        return this.mario_overworld$coins;
    }

    @Override
    public void mario_overworld$setCoins(int coins) {
        this.mario_overworld$coins = Math.max(0, coins);
    }

    @Override
    public int mario_overworld$getLives() {
        return this.mario_overworld$lives;
    }

    @Override
    public void mario_overworld$setLives(int lives) {
        this.mario_overworld$lives = Math.max(0, lives);
    }

    @Override
    public int mario_overworld$getOneUpProgress() {
        return this.mario_overworld$oneUpProgress;
    }

    @Override
    public void mario_overworld$setOneUpProgress(int progress) {
        this.mario_overworld$oneUpProgress = Math.max(0, progress);
    }

    @Override
    public boolean mario_overworld$isGroundPounding() {
        return this.mario_overworld$groundPounding;
    }

    @Override
    public void mario_overworld$resetGroundPoundPeakY(double y) {
        this.mario_overworld$groundPoundPeakY = y;
    }

    @Override
    public double mario_overworld$getPrevY() {
        return this.mario_overworld$prevY;
    }

    @Override
    public int mario_overworld$getStompGraceTicks() {
        return this.mario_overworld$stompGraceTicks;
    }

    @Override
    public void mario_overworld$setStompGraceTicks(int ticks) {
        this.mario_overworld$stompGraceTicks = Math.max(this.mario_overworld$stompGraceTicks, ticks);
    }

    @Inject(method = "getDimensions", at = @At("RETURN"), cancellable = true)
    private void mario_overworld$overridePlayerDimensions(Pose pose, CallbackInfoReturnable<EntityDimensions> cir) {
        Player self = (Player) (Object) this;
        cir.setReturnValue(MarioPowerUpManager.getPlayerDimensions(self, pose, cir.getReturnValue()));
    }

    @Inject(method = "getStandingEyeHeight", at = @At("RETURN"), cancellable = true)
    private void mario_overworld$overrideEyeHeight(Pose pose, EntityDimensions dimensions, CallbackInfoReturnable<Float> cir) {
        Player self = (Player) (Object) this;
        cir.setReturnValue(MarioPowerUpManager.getPlayerEyeHeight(self, pose, dimensions, cir.getReturnValue()));
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void mario_overworld$detectBumpBlockUnderneath(CallbackInfo ci) {
        Player self = (Player) (Object) this;
        if (this.mario_overworld$blockBumpCooldown > 0) {
            this.mario_overworld$blockBumpCooldown--;
        }
        if (this.mario_overworld$stompGraceTicks > 0) {
            this.mario_overworld$stompGraceTicks--;
        }

        // Détecte quand le joueur percute le dessous d'un bloc Mario avec sa tête en sautant :
        // Portée élargie au-dessus du crâne (+0.05D à +0.45D) pour que le joueur Stade 1 (bébé zombie)
        // percute immédiatement et naturellement les blocs situés 1 ou 2 blocs au-dessus de lui !
        boolean jumpingOrApex = !self.onGround() && (self.verticalCollision || self.getY() >= this.mario_overworld$prevY - 0.02D);
        if (!self.level().isClientSide() && !this.mario_overworld$groundPounding && jumpingOrApex && this.mario_overworld$blockBumpCooldown <= 0) {
            for (double dy = 0.05D; dy <= 0.45D; dy += 0.20D) {
                double headY = self.getBoundingBox().maxY + dy;
                BlockPos centerAbove = BlockPos.containing(self.getX(), headY, self.getZ());
                BlockState centerState = self.level().getBlockState(centerAbove);

                if (centerState.getBlock() instanceof MarioBumpableBlock bumpable) {
                    this.mario_overworld$blockBumpCooldown = 10;
                    bumpable.onBumpedFromBelow(self.level(), centerAbove, self);
                    break;
                } else {
                    double[][] offsets = {{-0.24D, 0.0D}, {0.24D, 0.0D}, {0.0D, -0.24D}, {0.0D, 0.24D}};
                    boolean hit = false;
                    for (double[] offset : offsets) {
                        BlockPos edgeAbove = BlockPos.containing(self.getX() + offset[0], headY, self.getZ() + offset[1]);
                        BlockState edgeState = self.level().getBlockState(edgeAbove);
                        if (edgeState.getBlock() instanceof MarioBumpableBlock edgeBumpable) {
                            this.mario_overworld$blockBumpCooldown = 10;
                            edgeBumpable.onBumpedFromBelow(self.level(), edgeAbove, self);
                            hit = true;
                            break;
                        }
                    }
                    if (hit) {
                        break;
                    }
                }
            }
        }

        this.mario_overworld$prevY = self.getY();

        this.mario_overworld$tickGroundPound(self);
        this.mario_overworld$tickMiniMarioWaterWalking(self);

        // Assure que les dimensions correspondent toujours au stade Mario du joueur (1 bloc au Stade 1 dès le spawn !)
        float expectedHeight = MarioPowerUpManager.getPlayerDimensions(self, self.getPose(), self.getDimensions(self.getPose())).height;
        if (Math.abs(self.getDimensions(self.getPose()).height - expectedHeight) > 0.05F) {
            self.refreshDimensions();
        }
    }

    /**
     * Charge au sol (Ground Pound) façon Super Mario :
     * - En l'air, appuyer sur S'accroupir fige brièvement Mario dans les airs (salto de 4 ticks) puis le fait foncer verticalement vers le bas.
     * - Les Briques VIDES sont pulvérisées une par une (amortissant la hauteur de chute à chaque brique cassée) et le joueur continue sa descente.
     * - Une Brique avec contenu libère son contenu par le dessous, devient un Bloc Vide, et arrête le joueur.
     * - Un Bloc ? se casse, libère son contenu par le dessous, et arrête le joueur.
     * - Protection de hauteur Mario : sécurisé jusqu'à 7 blocs de chute totale (sauts normaux et plateformes).
     *   Au-delà de 7 blocs (grande hauteur, même si déclenché juste avant le sol), l'impact violent inflige des dégâts de chute
     *   (fait sauter le Power-Up ou retire de la vie + fait tomber 5 pièces).
     */
    @Unique
    private void mario_overworld$tickGroundPound(Player self) {
        boolean sneaking = self.isShiftKeyDown();
        boolean blocked = self.getAbilities().flying || self.isFallFlying() || self.isInWater() || self.isInLava()
                || self.isPassenger() || self.isSpectator() || self.onClimbable();

        // Déclenchement (exécuté côté client ET serveur pour une fluidité multijoueur sans rollback !)
        if (!this.mario_overworld$groundPounding && sneaking && !this.mario_overworld$prevSneak && !self.onGround() && !blocked) {
            this.mario_overworld$groundPounding = true;
            this.mario_overworld$groundPoundTicks = 0;
            // Enregistre le point culminant réel de la chute (empêche d'annuler une grande chute en s'accroupissant au dernier moment)
            this.mario_overworld$groundPoundPeakY = Math.max(self.getY(), self.getY() + (double) self.fallDistance);
            if (!self.level().isClientSide()) {
                self.level().playSound(null, self.blockPosition(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.6F, 1.5F);
                if (self.level() instanceof ServerLevel serverLevel) {
                    serverLevel.sendParticles(ParticleTypes.CLOUD, self.getX(), self.getY() + 0.4D, self.getZ(), 5, 0.2D, 0.1D, 0.2D, 0.02D);
                }
            }
        }
        this.mario_overworld$prevSneak = sneaking;

        if (!this.mario_overworld$groundPounding) {
            return;
        }

        if (blocked || ++this.mario_overworld$groundPoundTicks > 200) {
            this.mario_overworld$groundPounding = false;
            if (!blocked) {
                self.fallDistance = (float) Math.max(0.0D, this.mario_overworld$groundPoundPeakY - self.getY());
            }
            return;
        }

        if (self.getY() > this.mario_overworld$groundPoundPeakY) {
            this.mario_overworld$groundPoundPeakY = self.getY();
        }

        // Géré manuellement à l'impact dans endGroundPound pour respecter le seuil Mario de 7 blocs
        self.fallDistance = 0.0F;

        Level level = self.level();
        BlockPos below = BlockPos.containing(self.getX(), self.getBoundingBox().minY - 0.2D, self.getZ());
        BlockState belowState = level.getBlockState(below);

        if (belowState.getBlock() instanceof MarioBumpableBlock bumpable) {
            if (!level.isClientSide()) {
                if (!bumpable.onGroundPounded(level, below, self)) {
                    this.mario_overworld$endGroundPound(self, below);
                    return;
                } else {
                    // Pulvériser une brique vide amortit la chute à la hauteur de cette brique
                    this.mario_overworld$groundPoundPeakY = self.getY();
                }
            } else if (self.onGround()) {
                this.mario_overworld$endGroundPound(self, below);
                return;
            }
        } else if (self.onGround()) {
            this.mario_overworld$endGroundPound(self, below);
            return;
        }

        // Temps d'arrêt aérien façon Mario (salto de 4 ticks), puis plongeon vertical rapide
        if (this.mario_overworld$groundPoundTicks <= 4) {
            self.setDeltaMovement(0.0D, 0.02D, 0.0D);
        } else {
            self.setDeltaMovement(0.0D, -1.4D, 0.0D);
        }
        self.hurtMarked = true;
    }

    @Unique
    private void mario_overworld$endGroundPound(Player self, BlockPos impactPos) {
        this.mario_overworld$groundPounding = false;
        self.setDeltaMovement(0.0D, 0.0D, 0.0D);
        self.hurtMarked = true;

        float totalFallDistance = (float) Math.max(0.0D, this.mario_overworld$groundPoundPeakY - self.getY());
        this.mario_overworld$groundPoundPeakY = self.getY();

        Level level = self.level();
        if (level.isClientSide()) {
            return;
        }

        level.playSound(null, self.blockPosition(), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.25F, 1.7F);
        if (level instanceof ServerLevel serverLevel) {
            BlockState impactState = level.getBlockState(impactPos);
            if (!impactState.isAir()) {
                serverLevel.sendParticles(
                        new BlockParticleOption(ParticleTypes.BLOCK, impactState),
                        self.getX(), self.getY() + 0.05D, self.getZ(),
                        20, 0.45D, 0.05D, 0.45D, 0.15D
                );
            }
            serverLevel.sendParticles(ParticleTypes.CLOUD, self.getX(), self.getY() + 0.1D, self.getZ(), 8, 0.4D, 0.05D, 0.4D, 0.02D);
        }

        // Dégâts de chute façon Vanilla adaptés au gameplay Mario :
        // - Amorti de +1.5 bloc pour un saut + Charge au sol normal (+3.0 blocs si impact sur un bloc Mario ? ou Brique)
        //   -> Sécurisé jusqu'à 4.5 blocs en Petit Mario (seuil Vanilla 3.0 + 1.5) et 7.0 blocs en Super Mario (seuil 5.5 + 1.5).
        // - Au-delà, applique les vrais dégâts de chute Vanilla (1.0F) : fait sauter le Power-Up ou retire de la vie + 5 pièces.
        BlockState landedState = level.getBlockState(impactPos);
        float marioCushion = (landedState.getBlock() instanceof MarioBumpableBlock) ? 3.0F : 1.5F;
        float effectiveFallDistance = Math.max(0.0F, totalFallDistance - marioCushion);
        if (effectiveFallDistance > 3.0F && !MarioPowerUpManager.isMiniMario(self)) {
            self.causeFallDamage(effectiveFallDistance, 1.0F, self.damageSources().fall());
        }
    }

    @Unique
    private void mario_overworld$tickMiniMarioWaterWalking(Player self) {
        if (!MarioPowerUpManager.isMiniMario(self) || self.getAbilities().flying) {
            return;
        }

        // Mini Mario ne prend aucun dégât de chute
        self.fallDistance = 0.0F;

        // Chute très lente et flottante (effet parachute / plume Mario) :
        // Dès qu'il descend dans les airs, la vitesse de chute est plafonnée à -0.05D
        if (!self.onGround() && !self.isShiftKeyDown() && !self.isInWater()) {
            Vec3 vel = self.getDeltaMovement();
            if (vel.y < -0.05D) {
                self.setDeltaMovement(vel.x, -0.05D, vel.z);
            }
        }

        if (self.isShiftKeyDown()) {
            return;
        }

        Level level = self.level();
        Vec3 pos = self.position();
        BlockPos feetPos = BlockPos.containing(pos.x, pos.y, pos.z);
        BlockPos belowFeetPos = BlockPos.containing(pos.x, pos.y - 0.1D, pos.z);

        FluidState fluidAtFeet = level.getFluidState(feetPos);
        FluidState fluidBelow = level.getFluidState(belowFeetPos);

        boolean onOrInWater = fluidAtFeet.is(FluidTags.WATER) || fluidBelow.is(FluidTags.WATER);
        if (onOrInWater) {
            double targetSurfaceY = fluidAtFeet.is(FluidTags.WATER) ? feetPos.getY() + 0.95D : belowFeetPos.getY() + 0.95D;
            if (self.getY() <= targetSurfaceY + 0.15D) {
                Vec3 vel = self.getDeltaMovement();
                self.setDeltaMovement(vel.x, Math.max(0.0D, vel.y), vel.z);
                self.fallDistance = 0.0F;
                self.setOnGround(true);

                // Effet d'éclaboussures et sons de pas rapides sur l'eau quand il court
                if (vel.horizontalDistanceSqr() > 0.005D) {
                    if (level.isClientSide()) {
                        level.addParticle(ParticleTypes.SPLASH, self.getX(), targetSurfaceY + 0.05D, self.getZ(), 0.0D, 0.1D, 0.0D);
                        level.addParticle(ParticleTypes.BUBBLE, self.getX(), targetSurfaceY, self.getZ(), 0.0D, 0.05D, 0.0D);
                    }
                    if (self.tickCount % 4 == 0) {
                        level.playSound(null, self.blockPosition(), SoundEvents.GENERIC_SWIM, SoundSource.PLAYERS, 0.4F, 1.8F);
                    }
                }
            }
        }
    }

    @Inject(method = "addAdditionalSaveData", at = @At("TAIL"))
    private void mario_overworld$saveCoins(CompoundTag compound, CallbackInfo ci) {
        Player self = (Player) (Object) this;
        if (!self.level().isClientSide()) {
            compound.putInt("MarioCoins", this.mario_overworld$coins);
            compound.putInt("MarioLives", this.mario_overworld$lives);
            compound.putInt("MarioOneUpProgress", this.mario_overworld$oneUpProgress);
            MarioPowerUpManager.getState(self).saveToTag(compound);
            PlayerPowerUpData.getState(self).saveToTag(compound);
        }
    }

    @Inject(method = "readAdditionalSaveData", at = @At("TAIL"))
    private void mario_overworld$loadCoins(CompoundTag compound, CallbackInfo ci) {
        Player self = (Player) (Object) this;
        if (!self.level().isClientSide()) {
            this.mario_overworld$coins = compound.contains("MarioCoins") ? Math.max(0, compound.getInt("MarioCoins")) : 0;
            this.mario_overworld$lives = compound.contains("MarioLives") ? Math.max(0, compound.getInt("MarioLives")) : 0;
            this.mario_overworld$oneUpProgress = compound.contains("MarioOneUpProgress") ? Math.max(0, compound.getInt("MarioOneUpProgress")) : 0;
            MarioPowerUpManager.getState(self).loadFromTag(compound);
            PlayerPowerUpData.getState(self).loadFromTag(compound);
        }
    }

    @Inject(method = "drop(Lnet/minecraft/world/item/ItemStack;ZZ)Lnet/minecraft/world/entity/item/ItemEntity;", at = @At("RETURN"))
    private void mario_overworld$tagPlayerDroppedCoins(ItemStack droppedItem, boolean dropAround, boolean includeThrowerName, CallbackInfoReturnable<ItemEntity> cir) {
        Player self = (Player) (Object) this;
        if (!self.level().isClientSide()) {
            ItemEntity entity = cir.getReturnValue();
            if (entity != null && droppedItem != null && !droppedItem.isEmpty() && droppedItem.getItem() instanceof MarioCoinItem) {
                MarioCoinData.markCoinEntityAsPlayerDropped(entity);
            }
        }
    }

    @Inject(method = "causeFallDamage", at = @At("HEAD"), cancellable = true)
    private void mario_overworld$cancelMiniMarioFallDamage(float fallDistance, float multiplier, DamageSource source, CallbackInfoReturnable<Boolean> cir) {
        Player self = (Player) (Object) this;
        if (MarioPowerUpManager.isMiniMario(self)) {
            cir.setReturnValue(false);
            return;
        }
        // Pour un joueur avec Power-Up (Super Mario, etc.), aucun dégât de chute jusqu'à 5-6 blocs
        if (MarioPowerUpManager.hasActivePowerUp(self) && fallDistance <= 5.5F) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "hurt", at = @At("HEAD"), cancellable = true)
    private void mario_overworld$interceptDamage(DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
        Player self = (Player) (Object) this;
        this.mario_overworld$wasAliveBeforeHurt = !self.isDeadOrDying();

        // 0. Protection absolue Stomp Mario :
        // Si l'attaquant est un mob stompable (Goomba, Koopa...) ou une carapace lancée, et que le joueur est au-dessus
        // (ou en période de grâce de rebond juste après un stomp), le joueur écrase la cible et ne subit AUCUN dégât !
        // EXCEPTION : Si le mob est invincible (Super Star), les dégâts infligés au joueur ne doivent pas être interceptés en boucle de stomp !
        if (source.getEntity() instanceof net.mario.mario_overworld.entity.custom.DataDrivenMarioEntity marioMob
                && marioMob.getDefinition() != null
                && marioMob.getDefinition().behavior != null
                && marioMob.getDefinition().behavior.stompable) {
            boolean isStarInvincible = "super_star".equalsIgnoreCase(marioMob.getMobPowerUp());
            if (!isStarInvincible && (this.mario_overworld$stompGraceTicks > 0 || marioMob.isCrushed() || marioMob.isPlayerStompingFromAbove(self))) {
                if (!marioMob.isCrushed() && marioMob.isPlayerStompingFromAbove(self)) {
                    marioMob.onStompedBy(self);
                }
                cir.setReturnValue(false);
                return;
            }
        }
        if (source.getDirectEntity() instanceof net.mario.mario_overworld.entity.projectile.KoopaShellEntity shellEntity) {
            if (this.mario_overworld$stompGraceTicks > 0 || shellEntity.isPlayerStompingShell(self)) {
                cir.setReturnValue(false);
                return;
            }
        }

        // 1. Invulnérabilité absolue de la Super Étoile Mario
        if (MarioStarPowerManager.isStarActive(self) && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            cir.setReturnValue(false);
            return;
        }

        // 2. Mini Mario est immunisé contre toute forme de dégâts de chute
        if (MarioPowerUpManager.isMiniMario(self) && source.is(DamageTypeTags.IS_FALL)) {
            cir.setReturnValue(false);
            return;
        }

        // 3. Totem de protection Mario :
        // À partir du moment où le joueur a un power-up et subit n'importe quel dégât réel (mob ou Vanilla),
        // si une Fleur est active avec hitTolerance > 1, elle encaisse ce coup en premier ;
        // sinon, le power-up rétrograde (Fleur -> Super Champignon -> Petit Mario) !
        if (!self.level().isClientSide() && (Object) this instanceof ServerPlayer serverPlayer) {
            if (amount > 0.0F
                    && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)
                    && !serverPlayer.isInvulnerableTo(source)
                    && !serverPlayer.isCreative()
                    && !serverPlayer.isSpectator()
                    && !serverPlayer.isDeadOrDying()
                    && (serverPlayer.invulnerableTime <= 10 || source.is(DamageTypeTags.BYPASSES_COOLDOWN))
                    && (!source.is(DamageTypeTags.IS_FIRE) || !serverPlayer.hasEffect(MobEffects.FIRE_RESISTANCE))
                    && !serverPlayer.isDamageSourceBlocked(source)) {
                if (PlayerPowerUpData.isActive(serverPlayer)
                        && PlayerPowerUpData.getHitTolerance(serverPlayer) > 1
                        && PlayerPowerUpData.consumeFlowerHit(serverPlayer)) {
                    cir.setReturnValue(false);
                    return;
                }
                if (MarioPowerUpManager.popPowerUpOnDamage(serverPlayer, source)) {
                    cir.setReturnValue(false);
                }
            }
        }
    }

    @Inject(method = "hurt", at = @At("RETURN"))
    private void mario_overworld$dropFiveCoinsOnDamage(DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValue() && amount > 0.0F && this.mario_overworld$wasAliveBeforeHurt && (Object) this instanceof ServerPlayer serverPlayer) {
            // Si le coup reçu tue le joueur, on ne drop PAS de pièces au sol : il perd 100 pièces directement avec "-100" sur l'UI (une seule fois à la mort) !
            if (serverPlayer.isDeadOrDying()) {
                PlayerPowerUpData.loseFlowerPowerUp(serverPlayer, false);
                MarioCoinData.onPlayerKilled(serverPlayer);
            } else {
                PlayerPowerUpData.onPlayerDamaged(serverPlayer, source, amount);
                MarioCoinData.onPlayerDamaged(serverPlayer);
            }
        }
    }
}
