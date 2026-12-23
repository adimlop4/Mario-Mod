package net.mario.mario_overworld.entity.projectile;

import dev.architectury.utils.Env;
import dev.architectury.utils.EnvExecutor;
import net.mario.mario_overworld.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.TntBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Boule de Feu Mario (Fire Flower / Pyro Piranha) :
 * - Inflige 4.0f dégâts de feu
 * - Enflamme la cible pendant 4s (déclenche le drop de roasted_shroom sur les Goombas)
 * - Allume les feux de camp et la TNT
 * - S'éteint dans l'eau
 */
public class FireballProjectileEntity extends BouncingMarioProjectileEntity {
    public static final float FIRE_DAMAGE = 4.0F;
    public static final int FIRE_DURATION_SECONDS = 4;

    public FireballProjectileEntity(EntityType<? extends FireballProjectileEntity> entityType, Level level) {
        super(entityType, level);
    }

    public FireballProjectileEntity(Level level, LivingEntity shooter) {
        this(ModEntities.FIREBALL_PROJECTILE.get(), level);
        this.setOwner(shooter);
        this.setPos(shooter.getX(), shooter.getEyeY() - 0.15D, shooter.getZ());
    }

    @Override
    public void tick() {
        super.tick();
        if (this.isRemoved() || !this.isAlive()) {
            return;
        }
        if (this.level().isClientSide()) {
            int lightId = this.getId();
            double lx = this.getX();
            double ly = this.getY() + 0.2D;
            double lz = this.getZ();
            long gameTime = this.level().getGameTime();
            EnvExecutor.runInEnv(Env.CLIENT, () -> () ->
                    net.mario.mario_overworld.client.compat.DynamicLightTracker.updateEntityLight(
                            lightId, lx, ly, lz, 14, gameTime));
        } else if (this.tickCount % 4 == 0) {
            this.tryCookDroppedItems();
        }
    }

    private boolean tryCookDroppedItems() {
        if (!(this.level() instanceof ServerLevel serverLevel)) {
            return false;
        }
        java.util.List<ItemEntity> items = serverLevel.getEntitiesOfClass(
                ItemEntity.class,
                this.getBoundingBox().inflate(0.45D),
                item -> item.isAlive() && !item.getItem().isEmpty()
        );
        if (items.isEmpty()) {
            return false;
        }

        boolean cookedAny = false;
        for (ItemEntity itemEntity : items) {
            ItemStack stack = itemEntity.getItem();
            ItemStack result = serverLevel.getRecipeManager()
                    .getRecipeFor(RecipeType.CAMPFIRE_COOKING, new SimpleContainer(stack), serverLevel)
                    .map(recipe -> recipe.getResultItem(serverLevel.registryAccess()))
                    .orElseGet(() -> serverLevel.getRecipeManager()
                            .getRecipeFor(RecipeType.SMELTING, new SimpleContainer(stack), serverLevel)
                            .map(recipe -> recipe.getResultItem(serverLevel.registryAccess()))
                            .filter(ItemStack::isEdible)
                            .orElse(ItemStack.EMPTY));

            if (!result.isEmpty()) {
                itemEntity.setItem(result.copyWithCount(stack.getCount()));
                serverLevel.sendParticles(
                        ParticleTypes.SMOKE,
                        itemEntity.getX(),
                        itemEntity.getY() + 0.2D,
                        itemEntity.getZ(),
                        6, 0.12D, 0.1D, 0.12D, 0.02D
                );
                cookedAny = true;
            }
        }

        if (cookedAny) {
            serverLevel.playSound(null, this.blockPosition(), SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.55F, 1.5F);
            this.spawnImpactParticles();
            this.discard();
        }
        return cookedAny;
    }

    @Override
    public void onClientRemoval() {
        if (this.level().isClientSide()) {
            int lightId = this.getId();
            EnvExecutor.runInEnv(Env.CLIENT, () -> () ->
                    net.mario.mario_overworld.client.compat.DynamicLightTracker.removeEntityLight(lightId));
        }
        super.onClientRemoval();
    }

    @Override
    public boolean isIceType() {
        return false;
    }

    @Override
    protected void onImpactLiving(LivingEntity target) {
        if (this.getOwner() instanceof Player ownerPlayer) {
            target.setLastHurtByPlayer(ownerPlayer);
        }
        DamageSource source = this.getOwner() instanceof LivingEntity livingOwner
                ? this.damageSources().mobProjectile(this, livingOwner)
                : this.damageSources().thrown(this, this.getOwner());
        boolean blockedOrInvuln = target.isInvulnerableTo(source)
                || (target instanceof Player p && (p.isCreative() || p.isSpectator()))
                || target.isBlocking();
        if (!blockedOrInvuln) {
            target.setSecondsOnFire(FIRE_DURATION_SECONDS);
        }
        if (target.hurt(source, FIRE_DAMAGE) && !target.isOnFire()) {
            target.setSecondsOnFire(FIRE_DURATION_SECONDS);
        }
    }

    @Override
    protected void onBlockTouched(BlockPos pos, BlockState state, Direction hitFace) {
        if (this.level().isClientSide()) {
            return;
        }
        if (state.getBlock() instanceof CampfireBlock && state.hasProperty(BlockStateProperties.LIT) && !state.getValue(BlockStateProperties.LIT)) {
            this.level().setBlock(pos, state.setValue(BlockStateProperties.LIT, true), 11);
            this.level().playSound(null, pos, SoundEvents.FLINTANDSTEEL_USE, SoundSource.BLOCKS, 0.85F, 1.1F);
        } else if (state.is(Blocks.TNT)) {
            TntBlock.explode(this.level(), pos);
            this.level().removeBlock(pos, false);
        }
    }

    @Override
    protected boolean checkFluidCollision(Vec3 start, Vec3 end) {
        FluidState atFeet = this.level().getFluidState(this.blockPosition());
        if (atFeet.is(FluidTags.WATER) || this.isInWater()) {
            this.extinguishInWater();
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
            if (fluidHit.getType() == HitResult.Type.BLOCK) {
                FluidState hitFluid = this.level().getFluidState(fluidHit.getBlockPos());
                if (hitFluid.is(FluidTags.WATER)) {
                    this.extinguishInWater();
                    return true;
                }
            }
        }
        return false;
    }

    private void extinguishInWater() {
        this.level().playSound(null, this.blockPosition(), SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.65F, 1.4F);
        if (this.level() instanceof ServerLevel serverLevel) {
            serverLevel.sendParticles(ParticleTypes.SMOKE, this.getX(), this.getY() + 0.15D, this.getZ(), 10, 0.15D, 0.15D, 0.15D, 0.03D);
        }
        this.discard();
    }

    @Override
    protected void spawnTrailParticles() {
        // Les flammes tourbillonnantes Snowstorm sont pilotées côté client par SnowstormParticleManager.
        if (this.tickCount % 3 == 0) {
            this.level().addParticle(
                    ParticleTypes.SMOKE,
                    this.getX() + (this.random.nextDouble() - 0.5D) * 0.12D,
                    this.getY() + 0.22D,
                    this.getZ() + (this.random.nextDouble() - 0.5D) * 0.12D,
                    0.0D, 0.02D, 0.0D
            );
        }
    }

    @Override
    protected void spawnImpactParticles() {
        if (this.level() instanceof ServerLevel serverLevel) {
            serverLevel.sendParticles(ParticleTypes.SMALL_FLAME, this.getX(), this.getY() + 0.2D, this.getZ(), 14, 0.20D, 0.20D, 0.20D, 0.06D);
            serverLevel.sendParticles(ParticleTypes.FLAME, this.getX(), this.getY() + 0.2D, this.getZ(), 10, 0.16D, 0.16D, 0.16D, 0.04D);
            serverLevel.sendParticles(ParticleTypes.SMOKE, this.getX(), this.getY() + 0.22D, this.getZ(), 6, 0.14D, 0.14D, 0.14D, 0.03D);
            serverLevel.sendParticles(ParticleTypes.LAVA, this.getX(), this.getY() + 0.2D, this.getZ(), 4, 0.15D, 0.15D, 0.15D, 0.02D);
        }
    }
}
