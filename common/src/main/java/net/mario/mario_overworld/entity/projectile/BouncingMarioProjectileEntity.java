package net.mario.mario_overworld.entity.projectile;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.core.object.PlayState;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.List;

/**
 * Base commune pour les projectiles Mario rebondissants (Boule de Feu & Boule de Glace) :
 * - Soumis à la gravité
 * - Ricoche en temps réel sur toute surface (sol, mur, plafond) selon la normale et l'angle d'incidence
 * - Restitution et friction dépendant de l'angle d'impact
 * - Maximum 5 rebonds ou 100 ticks de durée de vie
 */
public abstract class BouncingMarioProjectileEntity extends Projectile implements GeoEntity {
    public static final int MAX_LIFETIME_TICKS = 100;
    public static final int MAX_BOUNCES = 5;
    public static final double GRAVITY = 0.055D;
    public static final double MIN_FLOOR_BOUNCE_Y = 0.22D;

    private static final RawAnimation SPIN_ANIM = RawAnimation.begin().thenLoop("spin");

    private final AnimatableInstanceCache geoCache = GeckoLibUtil.createInstanceCache(this);
    protected int bounceCount = 0;
    protected boolean portableTamedFilter = false;

    public void setPortableTamedFilter(boolean portableTamedFilter) {
        this.portableTamedFilter = portableTamedFilter;
    }

    protected BouncingMarioProjectileEntity(EntityType<? extends BouncingMarioProjectileEntity> entityType, Level level) {
        super(entityType, level);
    }

    @Override
    protected void defineSynchedData() {
    }

    public abstract boolean isIceType();

    protected abstract void onImpactLiving(LivingEntity target);

    protected void onBlockTouched(BlockPos pos, BlockState state, Direction hitFace) {
    }

    protected boolean checkFluidCollision(Vec3 start, Vec3 end) {
        return false;
    }

    protected void spawnTrailParticles() {
    }

    protected void spawnImpactParticles() {
    }

    public int getBounceCount() {
        return this.bounceCount;
    }

    public void launchFrom(Entity shooter, Vec3 direction, float speed) {
        this.setOwner(shooter);
        Vec3 norm = direction.normalize();
        this.setDeltaMovement(norm.x * speed, norm.y * speed + 0.04D, norm.z * speed);
        this.updateRotationFromMotion(this.getDeltaMovement());
        this.hasImpulse = true;
    }

    protected LivingEntity findHitLivingEntity(Vec3 pos, Vec3 nextPos, Vec3 motion) {
        EntityHitResult entityHit = ProjectileUtil.getEntityHitResult(
                this.level(),
                this,
                pos,
                nextPos,
                this.getBoundingBox().expandTowards(motion).inflate(0.25D),
                this::canHitEntity
        );
        if (entityHit != null && entityHit.getEntity() instanceof LivingEntity living) {
            return living;
        }
        AABB sweepBox = this.getBoundingBox().expandTowards(motion).inflate(0.18D);
        List<LivingEntity> candidates = this.level().getEntitiesOfClass(LivingEntity.class, sweepBox, this::canHitEntity);
        LivingEntity closest = null;
        double bestDist = Double.MAX_VALUE;
        for (LivingEntity candidate : candidates) {
            double d = this.distanceToSqr(candidate);
            if (d < bestDist) {
                bestDist = d;
                closest = candidate;
            }
        }
        return closest;
    }

    @Override
    protected boolean canHitEntity(Entity target) {
        if (!super.canHitEntity(target) || target == this.getOwner()) {
            return false;
        }
        if (this.getOwner() instanceof net.mario.mario_overworld.entity.custom.PiranhaPlantEntity piranha) {
            return piranha.isValidAttackTarget(target);
        }
        if (this.getOwner() instanceof Player player) {
            if (this.portableTamedFilter) {
                return target instanceof LivingEntity living && net.mario.mario_overworld.item.PottedPiranhaItem.isValidPortableTarget(player, living);
            }
            if (target instanceof net.mario.mario_overworld.entity.custom.PiranhaPlantEntity piranha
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
            this.discard();
            return;
        }

        Vec3 pos = this.position();
        Vec3 motion = this.getDeltaMovement().add(0.0D, -GRAVITY, 0.0D);
        Vec3 nextPos = pos.add(motion);

        // 1. Détection prioritaire d'une entité vivante sur le segment (avant tout fluide derrière elle)
        LivingEntity livingTarget = this.findHitLivingEntity(pos, nextPos, motion);
        if (livingTarget != null) {
            if (!this.level().isClientSide()) {
                this.onImpactLiving(livingTarget);
                this.spawnImpactParticles();
                this.discard();
            }
            return;
        }

        // 2. Interaction fluide (eau / lave) sur la trajectoire
        if (!this.level().isClientSide() && this.checkFluidCollision(pos, nextPos)) {
            return;
        }

        // 3. Raycast bloc pour connaître avec précision le point d'impact et la normale du support touché
        BlockHitResult blockHit = this.level().clip(new ClipContext(
                pos,
                nextPos,
                ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE,
                this
        ));

        if (blockHit.getType() == HitResult.Type.BLOCK) {
            Direction hitFace = blockHit.getDirection();
            Vec3 normal = Vec3.atLowerCornerOf(hitFace.getNormal());
            double pushOut = hitFace == Direction.DOWN ? 0.48D : (hitFace == Direction.UP ? 0.05D : 0.25D);
            Vec3 hitPoint = blockHit.getLocation().add(normal.scale(pushOut));
            this.setPos(hitPoint.x, hitPoint.y, hitPoint.z);

            if (!this.level().isClientSide()) {
                BlockPos hitPos = blockHit.getBlockPos();
                BlockState hitState = this.level().getBlockState(hitPos);
                this.onBlockTouched(hitPos, hitState, hitFace);
            }

            if (!this.handleSurfaceRicochet(motion, normal, hitFace)) {
                return;
            }
        } else {
            this.setDeltaMovement(motion);
            this.move(MoverType.SELF, motion);

            if (!this.level().isClientSide()) {
                // Vérifie aussi un contact fluide à la position finale
                if (this.checkFluidCollision(this.position(), this.position())) {
                    return;
                }

                LivingEntity postMoveHit = this.findHitLivingEntity(this.position(), this.position(), Vec3.ZERO);
                if (postMoveHit != null) {
                    this.onImpactLiving(postMoveHit);
                    this.spawnImpactParticles();
                    this.discard();
                    return;
                }
            }

            if (this.horizontalCollision || this.verticalCollision || this.onGround()) {
                Vec3 fallbackNormal = this.computeCollisionNormal(motion);
                Direction fallbackFace = Direction.getNearest(fallbackNormal.x, fallbackNormal.y, fallbackNormal.z);
                if (!this.level().isClientSide()) {
                    BlockPos hitPos = BlockPos.containing(
                            this.getX() - fallbackNormal.x * 0.25D,
                            this.getY() - fallbackNormal.y * 0.25D,
                            this.getZ() - fallbackNormal.z * 0.25D
                    );
                    this.onBlockTouched(hitPos, this.level().getBlockState(hitPos), fallbackFace);
                }
                if (!this.handleSurfaceRicochet(motion, fallbackNormal, fallbackFace)) {
                    return;
                }
            }
        }

        if (this.level().isClientSide()) {
            this.spawnTrailParticles();
        }

        // Rotation en temps réel dans la direction du mouvement
        this.updateRotationFromMotion(this.getDeltaMovement());
    }

    private Vec3 computeCollisionNormal(Vec3 motion) {
        double nx = 0.0D;
        double ny = 0.0D;
        double nz = 0.0D;
        if (this.verticalCollision || this.onGround()) {
            ny = motion.y <= 0.0D ? 1.0D : -1.0D;
        }
        if (this.horizontalCollision) {
            if (Math.abs(motion.x) >= Math.abs(motion.z)) {
                nx = motion.x >= 0.0D ? -1.0D : 1.0D;
            } else {
                nz = motion.z >= 0.0D ? -1.0D : 1.0D;
            }
        }
        Vec3 normal = new Vec3(nx, ny, nz);
        return normal.lengthSqr() > 1.0E-5D ? normal.normalize() : new Vec3(0.0D, 1.0D, 0.0D);
    }

    /**
     * Calcule un ricochet en temps réel selon la normale du support et l'angle d'incidence :
     * - Angle rasant (cosTheta -> 0) : conserve presque toute la vitesse et ricoche à plat.
     * - Angle prononcé/perpendiculaire (cosTheta -> 1) : absorbe davantage d'énergie et renvoie plus fort selon la normale.
     */
    private boolean handleSurfaceRicochet(Vec3 motion, Vec3 normal, Direction hitFace) {
        if (!this.level().isClientSide()) {
            this.bounceCount++;
            if (this.bounceCount > MAX_BOUNCES) {
                this.spawnImpactParticles();
                this.discard();
                return false;
            }
        }

        double speed = motion.length();
        double dot = motion.dot(normal);
        if (dot >= 0.0D) {
            return true;
        }

        double cosTheta = speed > 1.0E-5D ? Math.min(1.0D, Math.abs(dot) / speed) : 1.0D;
        double normalRestitution = 0.94D - 0.32D * cosTheta;
        double tangentFriction = 0.96D - 0.06D * cosTheta;

        Vec3 vNormal = normal.scale(dot);
        Vec3 vTangent = motion.subtract(vNormal);
        Vec3 reflected = vTangent.scale(tangentFriction).subtract(vNormal.scale(normalRestitution));

        if (hitFace == Direction.UP && reflected.y < MIN_FLOOR_BOUNCE_Y) {
            reflected = new Vec3(reflected.x, MIN_FLOOR_BOUNCE_Y, reflected.z);
        }

        if (!this.level().isClientSide() && reflected.lengthSqr() < 0.015D) {
            this.spawnImpactParticles();
            this.discard();
            return false;
        }

        this.setDeltaMovement(reflected);
        this.updateRotationFromMotion(reflected);
        this.hasImpulse = true;
        return true;
    }

    private void updateRotationFromMotion(Vec3 motion) {
        double horizSq = motion.horizontalDistanceSqr();
        if (horizSq > 1.0E-5D) {
            float yaw = (float) (Math.atan2(motion.x, motion.z) * (180.0D / Math.PI));
            float pitch = (float) (Math.atan2(motion.y, Math.sqrt(horizSq)) * (180.0D / Math.PI));
            this.setYRot(yaw);
            this.setXRot(pitch);
        }
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag compound) {
        super.readAdditionalSaveData(compound);
        this.bounceCount = compound.getInt("BounceCount");
        if (compound.contains("PortableTamedFilter")) {
            this.portableTamedFilter = compound.getBoolean("PortableTamedFilter");
        }
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag compound) {
        super.addAdditionalSaveData(compound);
        compound.putInt("BounceCount", this.bounceCount);
        compound.putBoolean("PortableTamedFilter", this.portableTamedFilter);
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "spin_controller", 0, this::predicateSpin));
    }

    private PlayState predicateSpin(AnimationState<BouncingMarioProjectileEntity> state) {
        return state.setAndContinue(SPIN_ANIM);
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return this.geoCache;
    }

    public static boolean isFriendlyTarget(Entity owner, LivingEntity target) {
        if (owner instanceof Player ownerPlayer && target == ownerPlayer) {
            return true;
        }
        return false;
    }
}
