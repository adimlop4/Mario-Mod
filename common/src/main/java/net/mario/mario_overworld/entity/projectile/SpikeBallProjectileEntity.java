package net.mario.mario_overworld.entity.projectile;

import net.mario.mario_overworld.entity.custom.PiranhaPlantEntity;
import net.mario.mario_overworld.registry.ModEntities;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Boule à piques roulante et perforante lancée par une Piranha Crache-Piques (Ptooie).
 * Traverse une ligne entière d'ennemis sans s'arrêter (dégâts perforants de 8.0f),
 * roule au sol en suivant le relief et se détruit contre un mur ou après 80 ticks.
 */
public class SpikeBallProjectileEntity extends Projectile {
    public static final int MAX_LIFETIME_TICKS = 80;
    public static final float PIERCING_DAMAGE = 8.0F;
    public static final double ROLL_SPEED = 0.44D;

    private static final EntityDataAccessor<Float> DATA_DIR_X =
            SynchedEntityData.defineId(SpikeBallProjectileEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_DIR_Z =
            SynchedEntityData.defineId(SpikeBallProjectileEntity.class, EntityDataSerializers.FLOAT);

    private final Set<Integer> hitEntityIds = new HashSet<>();
    private double dirX = 0.0D;
    private double dirZ = 1.0D;
    private boolean portableTamedFilter = false;

    public SpikeBallProjectileEntity(EntityType<? extends SpikeBallProjectileEntity> entityType, Level level) {
        super(entityType, level);
        this.setMaxUpStep(1.0F);
    }

    public SpikeBallProjectileEntity(Level level, LivingEntity shooter) {
        this(ModEntities.SPIKE_BALL_PROJECTILE.get(), level);
        this.setOwner(shooter);
        this.setPos(shooter.getX(), shooter.getY() + 0.55D, shooter.getZ());
    }

    @Override
    protected void defineSynchedData() {
        this.entityData.define(DATA_DIR_X, 0.0F);
        this.entityData.define(DATA_DIR_Z, 1.0F);
    }

    public void launchAlongDirection(Entity shooter, Vec3 direction) {
        this.setOwner(shooter);
        double horizLen = Math.sqrt(direction.x * direction.x + direction.z * direction.z);
        if (horizLen > 1.0E-4D) {
            this.dirX = direction.x / horizLen;
            this.dirZ = direction.z / horizLen;
        } else {
            float yawRad = (float) Math.toRadians(shooter.getYRot());
            this.dirX = -Math.sin(yawRad);
            this.dirZ = Math.cos(yawRad);
        }
        this.entityData.set(DATA_DIR_X, (float) this.dirX);
        this.entityData.set(DATA_DIR_Z, (float) this.dirZ);
        this.setDeltaMovement(this.dirX * ROLL_SPEED, 0.14D, this.dirZ * ROLL_SPEED);
        this.hasImpulse = true;
    }

    public void setPortableTamedFilter(boolean portableTamedFilter) {
        this.portableTamedFilter = portableTamedFilter;
    }

    @Override
    protected boolean canHitEntity(Entity target) {
        if (!super.canHitEntity(target) || target == this.getOwner()) {
            return false;
        }
        if (this.getOwner() instanceof PiranhaPlantEntity piranha) {
            return piranha.isValidAttackTarget(target);
        }
        if (this.getOwner() instanceof Player player) {
            if (this.portableTamedFilter) {
                return target instanceof LivingEntity living && net.mario.mario_overworld.item.PottedPiranhaItem.isValidPortableTarget(player, living);
            }
            if (target instanceof PiranhaPlantEntity piranha
                    && piranha.isTamed()
                    && player.getUUID().equals(piranha.getOwnerUUID())) {
                return false;
            }
        }
        return target instanceof LivingEntity living && living.isAlive() && !target.isSpectator();
    }

    @Override
    public void tick() {
        super.tick();

        if (!this.level().isClientSide() && this.tickCount >= MAX_LIFETIME_TICKS) {
            this.shatterSpikeBall();
            return;
        }

        double curVy = this.getDeltaMovement().y - 0.055D;
        if (this.onGround()) {
            curVy = Math.max(0.0D, curVy);
        }
        if (!this.level().isClientSide()) {
            this.setDeltaMovement(this.dirX * ROLL_SPEED, curVy, this.dirZ * ROLL_SPEED);
        } else {
            this.setDeltaMovement(this.entityData.get(DATA_DIR_X) * ROLL_SPEED, curVy, this.entityData.get(DATA_DIR_Z) * ROLL_SPEED);
        }

        Vec3 motion = this.getDeltaMovement();
        AABB preSweep = this.getBoundingBox().expandTowards(motion).inflate(0.32D);

        this.move(MoverType.SELF, motion);

        if (!this.level().isClientSide()) {
            this.damageEnemiesAlongPath(preSweep);
            if (this.horizontalCollision) {
                this.shatterSpikeBall();
                return;
            }
        } else if (this.tickCount % 2 == 0) {
            this.level().addParticle(
                    ParticleTypes.CRIT,
                    this.getX(),
                    this.getY() + 0.35D,
                    this.getZ(),
                    0.0D,
                    0.02D,
                    0.0D
            );
        }
    }

    private void damageEnemiesAlongPath(AABB sweepBox) {
        LivingEntity attacker = this.getOwner() instanceof LivingEntity living ? living : null;
        List<LivingEntity> victims = this.level().getEntitiesOfClass(
                LivingEntity.class,
                sweepBox.minmax(this.getBoundingBox().inflate(0.32D)),
                candidate -> !this.hitEntityIds.contains(candidate.getId()) && this.canHitEntity(candidate)
        );
        for (LivingEntity victim : victims) {
            if (victim.hurt(this.damageSources().mobProjectile(this, attacker), PIERCING_DAMAGE)) {
                this.hitEntityIds.add(victim.getId());
                victim.push(this.dirX * 0.55D, 0.30D, this.dirZ * 0.55D);
                this.level().playSound(null, victim.blockPosition(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.HOSTILE, 0.9F, 0.85F);
                if (this.level() instanceof ServerLevel serverLevel) {
                    serverLevel.sendParticles(ParticleTypes.CRIT, victim.getX(), victim.getY() + victim.getBbHeight() * 0.5D, victim.getZ(), 10, 0.25D, 0.25D, 0.25D, 0.1D);
                }
            }
        }
    }

    private void shatterSpikeBall() {
        this.level().playSound(null, this.blockPosition(), SoundEvents.ANVIL_LAND, SoundSource.HOSTILE, 0.45F, 1.35F);
        if (this.level() instanceof ServerLevel serverLevel) {
            serverLevel.sendParticles(ParticleTypes.SMOKE, this.getX(), this.getY() + 0.35D, this.getZ(), 10, 0.2D, 0.2D, 0.2D, 0.04D);
            serverLevel.sendParticles(ParticleTypes.CRIT, this.getX(), this.getY() + 0.35D, this.getZ(), 8, 0.2D, 0.2D, 0.2D, 0.08D);
        }
        this.discard();
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putDouble("SpikeDirX", this.dirX);
        tag.putDouble("SpikeDirZ", this.dirZ);
        tag.putBoolean("PortableTamedFilter", this.portableTamedFilter);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("SpikeDirX") && tag.contains("SpikeDirZ")) {
            this.dirX = tag.getDouble("SpikeDirX");
            this.dirZ = tag.getDouble("SpikeDirZ");
            this.entityData.set(DATA_DIR_X, (float) this.dirX);
            this.entityData.set(DATA_DIR_Z, (float) this.dirZ);
        }
        if (tag.contains("PortableTamedFilter")) {
            this.portableTamedFilter = tag.getBoolean("PortableTamedFilter");
        }
    }
}
