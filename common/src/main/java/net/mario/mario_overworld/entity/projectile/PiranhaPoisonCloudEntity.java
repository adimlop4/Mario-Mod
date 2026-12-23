package net.mario.mario_overworld.entity.projectile;

import dev.architectury.networking.NetworkManager;
import net.mario.mario_overworld.entity.custom.DataDrivenMarioEntity;
import net.mario.mario_overworld.entity.custom.PiranhaPlantEntity;
import net.mario.mario_overworld.entity.custom.ToadEntity;
import net.mario.mario_overworld.registry.ModEntities;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.animal.AbstractGolem;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Nuage Toxique 3D volumétrique soufflé par la Piranha Poison (Putrid Piranha)
 * façon Super Smash Bros. Ultimate (Down-B) :
 * - Avance lentement tout en grossissant (jusqu'à 3 blocs de haut).
 * - Inflige des micro-ticks de dégâts rapides toutes les 10 ticks (0.5s) + Ralentissement/Poison.
 * - Bloque la ligne de vue (Line of Sight) des monstres à distance comme un écran de fumée tactique.
 */
public class PiranhaPoisonCloudEntity extends Entity {
    public static final int MAX_LIFETIME_TICKS = 120;
    public static final int DAMAGE_INTERVAL_TICKS = 10;
    public static final float START_RADIUS = 0.85F;
    public static final float MAX_RADIUS = 2.40F;
    public static final float TICK_DAMAGE = 2.0F;
    public static final double CLOUD_HEIGHT = 3.0D;

    private static final EntityDataAccessor<Float> DATA_RADIUS =
            SynchedEntityData.defineId(PiranhaPoisonCloudEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Optional<UUID>> DATA_OWNER_UUID =
            SynchedEntityData.defineId(PiranhaPoisonCloudEntity.class, EntityDataSerializers.OPTIONAL_UUID);
    private static final EntityDataAccessor<Boolean> DATA_TAMED =
            SynchedEntityData.defineId(PiranhaPoisonCloudEntity.class, EntityDataSerializers.BOOLEAN);

    private static final Map<Level, Set<PiranhaPoisonCloudEntity>> ACTIVE_CLOUDS =
            Collections.synchronizedMap(new WeakHashMap<>());

    public static void initCommon() {
        dev.architectury.event.events.common.LifecycleEvent.SERVER_STOPPED.register(server -> ACTIVE_CLOUDS.clear());
    }

    public static void clearClient() {
        ACTIVE_CLOUDS.entrySet().removeIf(entry -> entry.getKey() == null || entry.getKey().isClientSide());
    }

    private void registerActiveCloud() {
        ACTIVE_CLOUDS.computeIfAbsent(this.level(), k -> ConcurrentHashMap.newKeySet()).add(this);
    }

    private void unregisterActiveCloud() {
        Set<PiranhaPoisonCloudEntity> set = ACTIVE_CLOUDS.get(this.level());
        if (set != null) {
            set.remove(this);
            if (set.isEmpty()) {
                ACTIVE_CLOUDS.remove(this.level());
            }
        }
    }

    private int sourcePlantId = -1;

    public PiranhaPoisonCloudEntity(EntityType<? extends PiranhaPoisonCloudEntity> entityType, Level level) {
        super(entityType, level);
        this.noPhysics = true;
    }

    public PiranhaPoisonCloudEntity(Level level, @Nullable PiranhaPlantEntity sourcePlant) {
        this(ModEntities.PIRANHA_POISON_CLOUD.get(), level);
        if (sourcePlant != null) {
            this.sourcePlantId = sourcePlant.getId();
            this.entityData.set(DATA_TAMED, sourcePlant.isTamed());
            this.entityData.set(DATA_OWNER_UUID, Optional.ofNullable(sourcePlant.getOwnerUUID()));
            this.setPos(sourcePlant.getX(), sourcePlant.getY() + 0.2D, sourcePlant.getZ());
        }
    }

    public PiranhaPoisonCloudEntity(Level level, @Nullable Player owner) {
        this(ModEntities.PIRANHA_POISON_CLOUD.get(), level);
        if (owner != null) {
            this.entityData.set(DATA_TAMED, true);
            this.entityData.set(DATA_OWNER_UUID, Optional.of(owner.getUUID()));
            this.setPos(owner.getX(), owner.getY() + 0.4D, owner.getZ());
        }
    }

    @Override
    protected void defineSynchedData() {
        this.entityData.define(DATA_RADIUS, START_RADIUS);
        this.entityData.define(DATA_OWNER_UUID, Optional.empty());
        this.entityData.define(DATA_TAMED, false);
    }

    public float getRadius() {
        float progress = Math.min(1.0F, Math.max(0, this.tickCount) / (float) MAX_LIFETIME_TICKS);
        return Math.max(this.entityData.get(DATA_RADIUS), START_RADIUS + (MAX_RADIUS - START_RADIUS) * progress);
    }

    public void setRadius(float radius) {
        this.entityData.set(DATA_RADIUS, radius);
        this.refreshDimensions();
    }

    @Nullable
    public UUID getOwnerUUID() {
        return this.entityData.get(DATA_OWNER_UUID).orElse(null);
    }

    public void launchToward(Vec3 targetDirection) {
        double horizLen = Math.sqrt(targetDirection.x * targetDirection.x + targetDirection.z * targetDirection.z);
        if (horizLen > 1.0E-4D) {
            double speed = 0.11D;
            this.setDeltaMovement((targetDirection.x / horizLen) * speed, 0.0D, (targetDirection.z / horizLen) * speed);
        }
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        if (DATA_RADIUS.equals(key)) {
            this.refreshDimensions();
        }
        super.onSyncedDataUpdated(key);
    }

    @Override
    public EntityDimensions getDimensions(Pose pose) {
        return EntityDimensions.scalable(this.getRadius() * 2.0F, (float) CLOUD_HEIGHT);
    }

    public AABB getOcclusionBox() {
        double r = Math.max(0.65D, this.getRadius());
        return new AABB(
                this.getX() - r, this.getY() - 0.25D, this.getZ() - r,
                this.getX() + r, this.getY() + CLOUD_HEIGHT, this.getZ() + r
        );
    }

    @Nullable
    private PiranhaPlantEntity resolveSourcePlant() {
        if (this.sourcePlantId == -1) {
            return null;
        }
        Entity entity = this.level().getEntity(this.sourcePlantId);
        return entity instanceof PiranhaPlantEntity piranha && piranha.isAlive() ? piranha : null;
    }

    private boolean isValidCloudVictim(LivingEntity target) {
        if (target == null || !target.isAlive() || target.isSpectator() || target instanceof ArmorStand) {
            return false;
        }
        PiranhaPlantEntity sourcePlant = this.resolveSourcePlant();
        if (sourcePlant != null) {
            return sourcePlant.isValidAttackTarget(target);
        }
        if (this.entityData.get(DATA_TAMED)) {
            UUID ownerUuid = this.getOwnerUUID();
            if (ownerUuid != null && ownerUuid.equals(target.getUUID())) {
                return false;
            }
            if (target instanceof OwnableEntity ownable && ownerUuid != null && ownerUuid.equals(ownable.getOwnerUUID())) {
                return false;
            }
            if (target instanceof PiranhaPlantEntity other && other.isTamed()) {
                return false;
            }
            if (target instanceof Player attacker) {
                return ownerUuid != null && PiranhaPlantEntity.shouldDefendOwner(level().getPlayerByUUID(ownerUuid), attacker);
            }
            if (target instanceof AbstractVillager || target instanceof AbstractGolem || target instanceof ToadEntity) {
                return false;
            }
            return target instanceof Enemy || (target instanceof PiranhaPlantEntity wildPlant && !wildPlant.isTamed());
        }
        if (target instanceof PiranhaPlantEntity
                || (target instanceof DataDrivenMarioEntity && !(target instanceof ToadEntity))
                || target instanceof Enemy) {
            return false;
        }
        if (target instanceof Player player) {
            return !player.isCreative() && !player.isSpectator();
        }
        return target instanceof AbstractVillager || target instanceof AbstractGolem || target instanceof ToadEntity;
    }

    /**
     * Vérifie si un Nuage Toxique actif intercepte la ligne de vue entre l'observateur et la cible.
     */
    public static boolean blocksLineOfSight(@Nullable LivingEntity observer, @Nullable Entity target) {
        if (observer == null || target == null || observer.level() != target.level()) {
            return false;
        }
        Set<PiranhaPoisonCloudEntity> levelClouds = ACTIVE_CLOUDS.get(observer.level());
        if (levelClouds == null || levelClouds.isEmpty()) {
            return false;
        }
        if (observer instanceof PiranhaPlantEntity) {
            return false;
        }
        Vec3 start = observer.getEyePosition();
        Vec3 end = target.getEyePosition();
        Vec3 midEnd = target.position().add(0.0D, target.getBbHeight() * 0.5D, 0.0D);
        double minX = Math.min(start.x, end.x) - (MAX_RADIUS + 0.5D);
        double maxX = Math.max(start.x, end.x) + (MAX_RADIUS + 0.5D);
        double minZ = Math.min(start.z, end.z) - (MAX_RADIUS + 0.5D);
        double maxZ = Math.max(start.z, end.z) + (MAX_RADIUS + 0.5D);
        for (PiranhaPoisonCloudEntity cloud : levelClouds) {
            if (!cloud.isAlive() || cloud.isRemoved()) continue;
            double cx = cloud.getX();
            double cz = cloud.getZ();
            if (cx < minX || cx > maxX || cz < minZ || cz > maxZ) continue;
            AABB box = cloud.getOcclusionBox();
            if (box.contains(start) || box.contains(end) || box.clip(start, end).isPresent() || box.clip(start, midEnd).isPresent()) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void tick() {
        super.tick();
        registerActiveCloud();

        if (!this.level().isClientSide() && this.tickCount >= MAX_LIFETIME_TICKS) {
            this.discard();
            return;
        }

        if (this.tickCount % 15 == 0) {
            this.refreshDimensions();
        }

        Vec3 vel = this.getDeltaMovement();
        if (vel.horizontalDistanceSqr() > 1.0E-5D) {
            this.setPos(this.getX() + vel.x, this.getY(), this.getZ() + vel.z);
            this.setDeltaMovement(vel.scale(0.98D));
        }

        if (this.level().isClientSide()) {
            this.spawnClientCloudParticles();
            return;
        }

        if (this.tickCount % 4 == 0 && this.level() instanceof ServerLevel serverLevel) {
            float r = this.getRadius();
            serverLevel.sendParticles(
                    ParticleTypes.DRAGON_BREATH,
                    this.getX(),
                    this.getY() + 1.1D,
                    this.getZ(),
                    4,
                    r * 0.55D,
                    0.85D,
                    r * 0.55D,
                    0.01D
            );
            serverLevel.sendParticles(
                    ParticleTypes.WITCH,
                    this.getX(),
                    this.getY() + 0.9D,
                    this.getZ(),
                    2,
                    r * 0.5D,
                    0.75D,
                    r * 0.5D,
                    0.005D
            );
        }

        if (this.tickCount % DAMAGE_INTERVAL_TICKS == 0) {
            this.applySmashMicroTicks();
        }

        if (this.tickCount % 5 == 0) {
            this.disruptOccludedMobTargets();
        }
    }

    @Override
    public void remove(Entity.RemovalReason reason) {
        unregisterActiveCloud();
        super.remove(reason);
    }

    @Override
    public void onClientRemoval() {
        unregisterActiveCloud();
        super.onClientRemoval();
    }

    private void applySmashMicroTicks() {
        PiranhaPlantEntity sourcePlant = this.resolveSourcePlant();
        Entity attacker = sourcePlant;
        if (attacker == null && this.entityData.get(DATA_TAMED) && this.getOwnerUUID() != null && this.level() instanceof ServerLevel serverLevel) {
            attacker = serverLevel.getPlayerByUUID(this.getOwnerUUID());
        }
        List<LivingEntity> victims = this.level().getEntitiesOfClass(
                LivingEntity.class,
                this.getOcclusionBox(),
                this::isValidCloudVictim
        );
        for (LivingEntity victim : victims) {
            if (!(victim instanceof Player)) {
                victim.invulnerableTime = 0;
            }
            if (attacker instanceof Player ownerPlayer) {
                victim.setLastHurtByPlayer(ownerPlayer);
            }
            victim.hurt(this.damageSources().indirectMagic(this, attacker), TICK_DAMAGE);
            victim.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 50, 1, false, true));
            victim.addEffect(new MobEffectInstance(MobEffects.POISON, 60, 0, false, true));
        }
    }

    private void disruptOccludedMobTargets() {
        PiranhaPlantEntity sourcePlant = this.resolveSourcePlant();
        List<Mob> nearbyMobs = this.level().getEntitiesOfClass(
                Mob.class,
                this.getOcclusionBox().inflate(14.0D, 6.0D, 14.0D),
                mob -> mob.isAlive() && mob instanceof Enemy && !(mob instanceof PiranhaPlantEntity) && mob.getTarget() != null
        );
        for (Mob mob : nearbyMobs) {
            LivingEntity target = mob.getTarget();
            if (target == null) {
                continue;
            }
            // Ne jamais effacer la cible d'un mob qui riposte contre l'auteur du nuage (sinon boucle infinie d'aggro/exclamation)
            if (target == sourcePlant
                    || (mob instanceof net.mario.mario_overworld.entity.custom.DataDrivenMarioEntity marioMob
                    && marioMob.isRetaliatingAgainst(target))) {
                continue;
            }
            if (blocksLineOfSight(mob, target)) {
                mob.setTarget(null);
                mob.getNavigation().stop();
            }
        }
    }

    private void spawnClientCloudParticles() {
        float r = this.getRadius();
        for (int i = 0; i < 3; i++) {
            double px = this.getX() + (this.random.nextDouble() - 0.5D) * 2.0D * r;
            double py = this.getY() + this.random.nextDouble() * CLOUD_HEIGHT;
            double pz = this.getZ() + (this.random.nextDouble() - 0.5D) * 2.0D * r;
            this.level().addParticle(
                    i == 0 ? ParticleTypes.SNEEZE : ParticleTypes.DRAGON_BREATH,
                    px, py, pz,
                    0.0D, 0.015D, 0.0D
            );
        }
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        if (tag.contains("CloudRadius")) {
            this.setRadius(tag.getFloat("CloudRadius"));
        }
        if (tag.contains("CloudTamed")) {
            this.entityData.set(DATA_TAMED, tag.getBoolean("CloudTamed"));
        }
        if (tag.hasUUID("CloudOwnerUUID")) {
            this.entityData.set(DATA_OWNER_UUID, Optional.of(tag.getUUID("CloudOwnerUUID")));
        }
        if (tag.contains("CloudAge")) {
            this.tickCount = tag.getInt("CloudAge");
        }
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        tag.putFloat("CloudRadius", this.getRadius());
        tag.putBoolean("CloudTamed", this.entityData.get(DATA_TAMED));
        UUID owner = this.getOwnerUUID();
        if (owner != null) {
            tag.putUUID("CloudOwnerUUID", owner);
        }
        tag.putInt("CloudAge", this.tickCount);
    }

    @Override
    public Packet<ClientGamePacketListener> getAddEntityPacket() {
        return NetworkManager.createAddEntityPacket(this);
    }
}
