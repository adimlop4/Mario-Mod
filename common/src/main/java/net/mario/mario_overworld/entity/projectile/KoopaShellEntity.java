package net.mario.mario_overworld.entity.projectile;

import net.mario.mario_overworld.block.MarioBumpableBlock;
import net.mario.mario_overworld.powerup.MarioPowerUpManager;
import net.mario.mario_overworld.registry.ModEntities;
import net.mario.mario_overworld.registry.ModItems;
import net.mario.mario_overworld.registry.ModSounds;
import net.mario.mario_overworld.util.MarioPlayerCoinAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;

/**
 * Entité Carapace de Koopa lancée / projetée :
 * - Glisse au sol à grande vitesse en tournoyant
 * - Ricoche contre les blocs et les murs avec réflexion d'angle réaliste
 * - Fauche les monstres sur son passage
 * - Blesse les joueurs (y compris le lanceur s'il la percute ou après un ricochet !)
 * - Finit par s'arrêter après plusieurs rebonds ou au fil du temps et redevient un item au sol
 */
public class KoopaShellEntity extends Entity {
    private static final EntityDataAccessor<Boolean> DATA_SPINNING =
            SynchedEntityData.defineId(KoopaShellEntity.class, EntityDataSerializers.BOOLEAN);

    private @Nullable UUID ownerUuid;
    private int lifeTicks = 0;
    private int bouncesLeft = 14;
    private int invulnerableToThrowerTicks = 10; // Délai au lancer pour ne pas toucher le lanceur à la frame 0

    public KoopaShellEntity(EntityType<?> entityType, Level level) {
        super(entityType, level);
        this.setMaxUpStep(0.5F);
    }

    public KoopaShellEntity(Level level, double x, double y, double z, @Nullable Player thrower, Vec3 velocity) {
        this(ModEntities.KOOPA_SHELL.get(), level);
        this.setPos(x, y, z);
        this.setDeltaMovement(velocity);
        if (thrower != null) {
            this.ownerUuid = thrower.getUUID();
        }
        this.entityData.set(DATA_SPINNING, true);
    }

    @Override
    protected void defineSynchedData() {
        this.entityData.define(DATA_SPINNING, true);
    }

    public boolean isSpinning() {
        return this.entityData.get(DATA_SPINNING);
    }

    @Override
    public void tick() {
        super.tick();
        this.lifeTicks++;

        if (this.invulnerableToThrowerTicks > 0) {
            this.invulnerableToThrowerTicks--;
        }

        Vec3 motion = this.getDeltaMovement();

        // Gravité vers le sol
        if (!this.onGround()) {
            motion = motion.add(0.0D, -0.05D, 0.0D);
        }

        double prevVx = motion.x;
        double prevVz = motion.z;

        // Déplacement avec résolution des collisions de blocs (met à jour onGround et horizontalCollision)
        this.setDeltaMovement(motion);
        this.move(MoverType.SELF, motion);

        Vec3 afterMove = this.getDeltaMovement();
        double newVx = afterMove.x;
        double newVy = this.onGround() ? 0.0D : afterMove.y;
        double newVz = afterMove.z;

        // Rebond horizontal contre les murs (réflexion sur l'axe bloqué X et/ou Z)
        if (this.horizontalCollision) {
            boolean bounced = false;
            if (Math.abs(newVx) < 0.001D && Math.abs(prevVx) > 0.01D) {
                newVx = -prevVx * 0.92D;
                bounced = true;
            }
            if (Math.abs(newVz) < 0.001D && Math.abs(prevVz) > 0.01D) {
                newVz = -prevVz * 0.92D;
                bounced = true;
            }
            if (!bounced) {
                newVx = -prevVx * 0.92D;
                newVz = -prevVz * 0.92D;
            }
            // Si la carapace percute un Bloc ? ou un Bloc de Briques de plein fouet, elle l'active (comme dans Mario) !
            if (!this.level().isClientSide()) {
                double checkOffsetX = Math.abs(prevVx) >= Math.abs(prevVz) ? Math.signum(prevVx) * 0.55D : 0.0D;
                double checkOffsetZ = Math.abs(prevVz) > Math.abs(prevVx) ? Math.signum(prevVz) * 0.55D : 0.0D;
                BlockPos hitBlockPos = BlockPos.containing(
                        this.getX() + checkOffsetX,
                        this.getY() + 0.25D,
                        this.getZ() + checkOffsetZ
                );
                BlockState hitState = this.level().getBlockState(hitBlockPos);
                if (hitState.getBlock() instanceof MarioBumpableBlock bumpable) {
                    Player ownerPlayer = this.getOwner() instanceof Player p ? p : null;
                    bumpable.onBumpedFromBelow(this.level(), hitBlockPos, ownerPlayer);
                }
            }
            // Dès le premier ricochet sur un mur, le lanceur peut être touché par le retour de sa propre carapace !
            this.invulnerableToThrowerTicks = 0;
            this.bouncesLeft--;
            this.playRicochetEffects();
        }

        // Léger frottement au sol
        double friction = this.onGround() ? 0.985D : 0.995D;
        Vec3 finalMotion = new Vec3(newVx * friction, newVy * 0.98D, newVz * friction);
        this.setDeltaMovement(finalMotion);

        // Particules de dérapage au sol
        if (this.level() instanceof ServerLevel serverLevel && this.onGround() && finalMotion.horizontalDistanceSqr() > 0.04D) {
            BlockState state = this.getBlockStateOn();
            if (state.getRenderShape() != RenderShape.INVISIBLE) {
                serverLevel.sendParticles(
                        new BlockParticleOption(ParticleTypes.BLOCK, state),
                        this.getX(),
                        this.getY() + 0.1D,
                        this.getZ(),
                        2,
                        0.15D,
                        0.05D,
                        0.15D,
                        0.05D
                );
            }
        }

        // Collisions entités & fin de course côté serveur
        if (!this.level().isClientSide()) {
            this.checkEntityCollisions();
            if (this.lifeTicks > 400 || this.bouncesLeft <= 0 || (this.onGround() && finalMotion.horizontalDistanceSqr() < 0.005D)) {
                this.dropAsItem();
            }
        }
    }

    private boolean canHitEntity(Entity target) {
        if (!target.isAlive() || target == this || target.isSpectator()) {
            return false;
        }
        if (this.invulnerableToThrowerTicks > 0 && this.ownerUuid != null && this.ownerUuid.equals(target.getUUID())) {
            return false;
        }
        return true;
    }

    public boolean isPlayerStompingShell(Player player) {
        if (player == null || !player.isAlive() || player.isSpectator()) {
            return false;
        }
        boolean groundPounding = player instanceof MarioPlayerCoinAccess access && access.mario_overworld$isGroundPounding();
        if (player.onGround() && !groundPounding) {
            return false;
        }
        AABB pBox = player.getBoundingBox();
        AABB sBox = this.getBoundingBox();
        boolean horizontalOverlap = pBox.maxX > sBox.minX + 0.02D
                && pBox.minX < sBox.maxX - 0.02D
                && pBox.maxZ > sBox.minZ + 0.02D
                && pBox.minZ < sBox.maxZ - 0.02D;
        if (!horizontalOverlap) {
            return false;
        }
        double playerMinY = pBox.minY;
        if (playerMinY < this.getY() + 0.15D || playerMinY > this.getY() + this.getBbHeight() + 0.35D) {
            return false;
        }
        if (groundPounding) {
            return true;
        }
        double prevY = player instanceof MarioPlayerCoinAccess access ? access.mario_overworld$getPrevY() : player.yo;
        double dyYo = player.getY() - player.yo;
        double dyPrev = player.getY() - prevY;
        if (player.getDeltaMovement().y > 0.02D || dyYo > 0.01D || dyPrev > 0.01D) {
            return false;
        }
        return player.fallDistance > 0.05F
                || player.getDeltaMovement().y < -0.02D
                || dyYo < -0.015D
                || dyPrev < -0.015D;
    }

    private void checkEntityCollisions() {
        AABB box = this.getBoundingBox().inflate(0.2D, 0.35D, 0.2D);
        List<LivingEntity> hitEntities = this.level().getEntitiesOfClass(
                LivingEntity.class,
                box,
                this::canHitEntity
        );
        for (LivingEntity victim : hitEntities) {
            // Règle Mario : Si un joueur saute SUR la carapace en mouvement depuis le dessus,
            // il l'arrête net (rebond sans subir de dégâts) au lieu d'être blessé !
            if (victim instanceof Player player && this.isPlayerStompingShell(player)) {
                if (player instanceof MarioPlayerCoinAccess access) {
                    access.mario_overworld$setStompGraceTicks(10);
                }
                double bounce = 0.46D;
                if (MarioPowerUpManager.isMiniMario(player)) {
                    bounce *= 1.50D;
                } else if (MarioPowerUpManager.hasActivePowerUp(player)) {
                    bounce *= 1.20D;
                }
                player.setDeltaMovement(player.getDeltaMovement().x, bounce, player.getDeltaMovement().z);
                player.fallDistance = 0.0F;
                player.hurtMarked = true;
                if (player instanceof ServerPlayer serverPlayer) {
                    serverPlayer.connection.send(new ClientboundSetEntityMotionPacket(serverPlayer));
                }
                this.setDeltaMovement(Vec3.ZERO);
                this.playRicochetEffects();
                this.dropAsItem();
                return;
            }
            this.hitLivingEntity(victim);
        }
    }

    private void hitLivingEntity(LivingEntity victim) {
        // Inflige de lourds dégâts (fauche les monstres, et blesse les joueurs y compris le lanceur !)
        float damage = 8.0F;
        boolean didHurt = victim.hurt(this.damageSources().thrown(this, this.getOwner()), damage);
        boolean powerUpAbsorbed = victim instanceof Player playerVictim && !didHurt && !playerVictim.isCreative() && !playerVictim.isSpectator();
        if (!didHurt && !powerUpAbsorbed) {
            return;
        }

        Vec3 knockDir = victim.position().subtract(this.position()).multiply(1.0D, 0.0D, 1.0D).normalize();
        if (knockDir.lengthSqr() < 0.001D) {
            Vec3 fallbackVel = this.getDeltaMovement().multiply(1.0D, 0.0D, 1.0D);
            knockDir = fallbackVel.lengthSqr() > 1.0E-4D ? fallbackVel.normalize() : new Vec3(0.0D, 0.0D, 1.0D);
        }

        if (didHurt) {
            victim.setDeltaMovement(knockDir.x * 0.75D, 0.42D, knockDir.z * 0.75D);
            victim.hurtMarked = true;
        }

        // Si c'est un joueur qui est percuté, la carapace ricoche sur lui !
        // Si c'est un monstre, la carapace continue sa course en le fauchant (style Mario) !
        if (victim instanceof Player) {
            Vec3 currentMotion = this.getDeltaMovement();
            this.setDeltaMovement(-currentMotion.x * 0.85D, 0.12D, -currentMotion.z * 0.85D);
            this.hurtMarked = true;
        }

        this.playRicochetEffects();
        this.bouncesLeft--;
    }

    private void playRicochetEffects() {
        if (this.level().isClientSide()) {
            return;
        }
        SoundEvent kickSound = ModSounds.getOrNull("entity.koopa.stomp");
        if (kickSound != null) {
            this.level().playSound(null, this.blockPosition(), kickSound, SoundSource.PLAYERS, 0.75F, 1.2F);
        } else {
            this.level().playSound(null, this.blockPosition(), SoundEvents.SHIELD_BLOCK, SoundSource.PLAYERS, 0.65F, 1.35F);
        }
    }

    public @Nullable Entity getOwner() {
        if (this.ownerUuid != null && this.level() instanceof ServerLevel serverLevel) {
            return serverLevel.getEntity(this.ownerUuid);
        }
        return null;
    }

    private void dropAsItem() {
        ItemEntity item = new ItemEntity(
                this.level(),
                this.getX(),
                this.getY() + 0.1D,
                this.getZ(),
                new ItemStack(ModItems.KOOPA_SHELL.get())
        );
        item.setPickUpDelay(10);
        this.level().addFreshEntity(item);
        this.discard();
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag compound) {
        if (compound.hasUUID("Owner")) {
            this.ownerUuid = compound.getUUID("Owner");
        }
        this.lifeTicks = compound.getInt("LifeTicks");
        if (compound.contains("BouncesLeft")) {
            this.bouncesLeft = compound.getInt("BouncesLeft");
        }
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag compound) {
        if (this.ownerUuid != null) {
            compound.putUUID("Owner", this.ownerUuid);
        }
        compound.putInt("LifeTicks", this.lifeTicks);
        compound.putInt("BouncesLeft", this.bouncesLeft);
    }

    @Override
    public Packet<ClientGamePacketListener> getAddEntityPacket() {
        return dev.architectury.networking.NetworkManager.createAddEntityPacket(this);
    }
}
