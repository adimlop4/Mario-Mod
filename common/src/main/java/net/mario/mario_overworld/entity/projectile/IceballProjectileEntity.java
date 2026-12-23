package net.mario.mario_overworld.entity.projectile;

import net.mario.mario_overworld.registry.ModEntities;
import net.mario.mario_overworld.registry.ModSounds;
import net.mario.mario_overworld.util.MarioFreezeManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Boule de Glace Mario (Ice Flower / Cryo Piranha) :
 * - Inflige 2.0f dégâts et enferme les mobs standards dans un Glaçon (FROZEN pendant 80 ticks / 4s)
 * - Transforme l'eau source touchée en Blocks.FROSTED_ICE
 * - Refroidit la lave en Obsidienne (source) ou Basalte (coulante)
 */
public class IceballProjectileEntity extends BouncingMarioProjectileEntity {
    public static final float ICE_DAMAGE = 2.0F;

    public IceballProjectileEntity(EntityType<? extends IceballProjectileEntity> entityType, Level level) {
        super(entityType, level);
    }

    public IceballProjectileEntity(Level level, LivingEntity shooter) {
        this(ModEntities.ICEBALL_PROJECTILE.get(), level);
        this.setOwner(shooter);
        this.setPos(shooter.getX(), shooter.getEyeY() - 0.15D, shooter.getZ());
    }

    @Override
    public boolean isIceType() {
        return true;
    }

    @Override
    protected void onImpactLiving(LivingEntity target) {
        if (this.getOwner() instanceof Player ownerPlayer) {
            target.setLastHurtByPlayer(ownerPlayer);
        }
        DamageSource source = this.getOwner() instanceof LivingEntity livingOwner
                ? this.damageSources().mobProjectile(this, livingOwner)
                : this.damageSources().thrown(this, this.getOwner());

        boolean wasAlreadyFrozen = MarioFreezeManager.isFrozen(target);
        if (target.hurt(source, ICE_DAMAGE) && target.isAlive() && !wasAlreadyFrozen) {
            MarioFreezeManager.freezeEntity(target, MarioFreezeManager.DEFAULT_FREEZE_TICKS);
        }
    }

    @Override
    protected boolean checkFluidCollision(Vec3 start, Vec3 end) {
        BlockPos currentPos = this.blockPosition();
        if (this.tryHandleFluidAt(currentPos)) {
            return true;
        }
        if (!start.equals(end)) {
            BlockHitResult fluidHit = this.level().clip(new ClipContext(
                    start,
                    end,
                    ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.ANY,
                    this
            ));
            if (fluidHit.getType() == HitResult.Type.BLOCK && this.tryHandleFluidAt(fluidHit.getBlockPos())) {
                return true;
            }
        }
        return false;
    }

    private boolean tryHandleFluidAt(BlockPos pos) {
        FluidState fluid = this.level().getFluidState(pos);
        boolean canGrief = (this.getOwner() instanceof Player) || this.level().getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING);
        if (fluid.is(FluidTags.WATER)) {
            if (fluid.isSource() && canGrief && this.level().getBlockState(pos).is(Blocks.WATER)) {
                this.level().setBlockAndUpdate(pos, Blocks.FROSTED_ICE.defaultBlockState());
                this.level().scheduleTick(pos, Blocks.FROSTED_ICE, Mth.nextInt(this.random, 60, 120));
                this.level().playSound(null, pos, ModSounds.getIceFreezeSound(), SoundSource.BLOCKS, 0.85F, 1.3F);
            }
            this.spawnImpactParticles();
            this.discard();
            return true;
        }
        if (fluid.is(FluidTags.LAVA)) {
            if (canGrief && this.level().getBlockState(pos).is(Blocks.LAVA)) {
                if (fluid.isSource()) {
                    this.level().setBlockAndUpdate(pos, Blocks.OBSIDIAN.defaultBlockState());
                } else {
                    this.level().setBlockAndUpdate(pos, Blocks.BASALT.defaultBlockState());
                }
            }
            this.level().playSound(null, pos, SoundEvents.LAVA_EXTINGUISH, SoundSource.BLOCKS, 0.85F, 1.15F);
            if (this.level() instanceof ServerLevel serverLevel) {
                serverLevel.sendParticles(ParticleTypes.SMOKE, pos.getX() + 0.5D, pos.getY() + 0.9D, pos.getZ() + 0.5D, 12, 0.25D, 0.15D, 0.25D, 0.03D);
            }
            this.discard();
            return true;
        }
        return false;
    }

    @Override
    protected void spawnTrailParticles() {
        // Les effets réalistes tourbillonnants autour de la boule de glace sont gérés par Snowstorm ;
        // on laisse juste un discret flocon résiduel derrière la trajectoire.
        if (this.tickCount % 3 == 0) {
            this.level().addParticle(ParticleTypes.SNOWFLAKE, this.getX(), this.getY() + 0.2D, this.getZ(), 0.0D, -0.012D, 0.0D);
        }
    }

    @Override
    protected void spawnImpactParticles() {
        if (this.level() instanceof ServerLevel serverLevel) {
            serverLevel.sendParticles(
                    new BlockParticleOption(ParticleTypes.BLOCK, Blocks.ICE.defaultBlockState()),
                    this.getX(), this.getY() + 0.2D, this.getZ(),
                    10, 0.18D, 0.18D, 0.18D, 0.08D
            );
            serverLevel.sendParticles(ParticleTypes.SNOWFLAKE, this.getX(), this.getY() + 0.2D, this.getZ(), 8, 0.2D, 0.2D, 0.2D, 0.03D);
        }
    }
}
