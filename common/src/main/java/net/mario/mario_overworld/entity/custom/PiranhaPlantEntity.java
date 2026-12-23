package net.mario.mario_overworld.entity.custom;

import net.mario.mario_overworld.Mario_overworld;
import net.mario.mario_overworld.block.WarpPipeBlock;
import net.mario.mario_overworld.adventure.PlantOrders;
import net.mario.mario_overworld.data.MobDefinition;
import net.mario.mario_overworld.entity.base.BaseMarioGeoEntity;
import net.mario.mario_overworld.entity.projectile.FireballProjectileEntity;
import net.mario.mario_overworld.entity.projectile.IceballProjectileEntity;
import net.mario.mario_overworld.entity.projectile.PiranhaPoisonCloudEntity;
import net.mario.mario_overworld.entity.projectile.SpikeBallProjectileEntity;
import net.mario.mario_overworld.item.MarioCoinItem;
import net.mario.mario_overworld.item.MarioFlowerItem;
import net.mario.mario_overworld.item.MarioMushroomItem;
import net.mario.mario_overworld.item.PottedPiranhaItem;
import net.mario.mario_overworld.registry.ModBlocks;
import net.mario.mario_overworld.registry.ModItems;
import net.mario.mario_overworld.registry.ModSounds;
import net.mario.mario_overworld.util.MarioCoinData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.AbstractGolem;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FlowerPotBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.core.object.PlayState;

import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Plante Piranha (sauvage et Tower Defense apprivoisée).
 * - Sauvage : spawn naturel (Jungle, Plaines, Grottes luxuriantes), attaque les joueurs/mobs proches,
 *   5% de chance de drop {@link ModItems#PIRANHA_SEED}.
 * - Apprivoisée (plantée sur WarpPipeBlock ou FlowerPotBlock) : enregistre OwnerUUID,
 *   protège son propriétaire contre les monstres hostiles (jamais propriétaire/pets/alliés/villageois/golems).
 * - SM64 STATE_SLEEPING : dort lorsqu'aucune menace n'est dans un rayon de 15 blocs ; se réveille
 *   si un ennemi approche, si un bruit fort retentit ou si un joueur s'approche trop vite / <= 2m.
 * - Redstone STATE_HIDDEN : se rétracte dans le tuyau/pot quand alimentée par Redstone et bloque les projectiles.
 * - Easter Egg Mario Wonder STATE_SINGING : chante en rythme lorsqu'on lui donne une pièce Mario ou pépite d'or.
 */
public class PiranhaPlantEntity extends DataDrivenMarioEntity implements OwnableEntity {
    public static final int STATE_IDLE = 0;
    public static final int STATE_BITING = 1;
    public static final int STATE_SLEEPING = 2;
    public static final int STATE_HIDDEN = 3;
    public static final int STATE_SINGING = 4;

    public static final double SLEEP_DETECTION_RANGE = 15.0D;
    public static final double CLASSIC_BITE_RANGE = 2D;
    public static final double BIG_BITE_RANGE = 4.5D;
    public static final double RANGED_SHOT_RANGE = 12.0D;
    public static final double PUTRID_CLOUD_RANGE = 8.5D;
    public static final double INKY_SPIT_RANGE = 7.5D;
    public static final double BONE_BITE_RANGE = 3.8D;

    public static final float CLASSIC_BITE_DAMAGE = 6.0F;
    public static final float BONE_BITE_DAMAGE = 8.0F;
    public static final float BIG_BITE_DAMAGE = 12.0F;
    public static final float INKY_SPIT_DAMAGE = 3.0F;

    public static final int BITE_COOLDOWN_TICKS = 24;
    public static final int BITE_ANIM_DURATION_TICKS = 15;
    public static final int ITEM_ANIM_DURATION_TICKS = 15;
    public static final int POWERUP_RELEASE_DELAY_TICKS = 3; // ~0.17s (0.1667s keyframe dans animation.piranha_plant.item)
    public static final int SINGING_DURATION_TICKS = 100;
    public static final int BIG_CHEWING_DURATION_TICKS = 100;
    public static final int PUTRID_INHALE_DURATION_TICKS = 16;

    // Position cinématique exacte du locator_power_up ([0, 31, 0] sur torso5) à t=0.1667s de "item" (en blocs pour scale=1)
    private static final double POWERUP_LOCATOR_FORWARD = 1.383D;
    private static final double POWERUP_LOCATOR_UP = 0.380D;

    private static final float[] MARIO_MELODY_PITCHES = new float[]{
            1.0F, 1.0F, 1.0F, 0.7937F, 1.0F, 1.1892F, 0.5946F, 0.8909F
    };

    private static final RawAnimation PIRANHA_IDLE_ANIM = RawAnimation.begin().thenLoop("animation.piranha_plant.idle");
    private static final RawAnimation PIRANHA_SLEEP_ANIM = RawAnimation.begin().thenLoop("animation.piranha_plant.sleep");
    private static final RawAnimation PIRANHA_CHEWING_ANIM = RawAnimation.begin().thenLoop("animation.piranha_plant.chewing");
    private static final RawAnimation PIRANHA_BITE_ANIM = RawAnimation.begin().thenPlay("animation.piranha_plant.bite");
    private static final RawAnimation PIRANHA_ITEM_ANIM = RawAnimation.begin().thenPlay("animation.piranha_plant.item");
    private static final String PIRANHA_ACTION_CONTROLLER = "piranha_action";

    private static final EntityDataAccessor<Boolean> DATA_TAMED =
            SynchedEntityData.defineId(PiranhaPlantEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Optional<UUID>> DATA_OWNER_UUID =
            SynchedEntityData.defineId(PiranhaPlantEntity.class, EntityDataSerializers.OPTIONAL_UUID);
    private static final EntityDataAccessor<Integer> DATA_PIRANHA_STATE =
            SynchedEntityData.defineId(PiranhaPlantEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<String> DATA_EVOLUTION =
            SynchedEntityData.defineId(PiranhaPlantEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<BlockPos> DATA_ANCHOR_POS =
            SynchedEntityData.defineId(PiranhaPlantEntity.class, EntityDataSerializers.BLOCK_POS);
    private static final EntityDataAccessor<Boolean> DATA_HAS_ANCHOR =
            SynchedEntityData.defineId(PiranhaPlantEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_PLANTED_IN_POT =
            SynchedEntityData.defineId(PiranhaPlantEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> DATA_CHEWING_TICKS =
            SynchedEntityData.defineId(PiranhaPlantEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_INHALE_TICKS =
            SynchedEntityData.defineId(PiranhaPlantEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_HAS_SPIKE_BALL =
            SynchedEntityData.defineId(PiranhaPlantEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> DATA_POWERUP_CHARGE_TICKS =
            SynchedEntityData.defineId(PiranhaPlantEntity.class, EntityDataSerializers.INT);

    private int biteCooldown = 0;
    private int biteAnimTicks = 0;
    private int singingTicks = 0;
    private int melodyStep = 0;
    private int awakeGraceTicks = 0;
    private int wildWakePauseTicks = 0;
    private int spikeReloadTicks = 0;
    private int pendingPowerUpTicks = 0;
    @Nullable
    private UUID pendingPowerUpTargetUuid = null;
    @Nullable
    private EvolutionType pendingPowerUpType = null;
    private final List<ItemStack> swallowedDrops = new ArrayList<>();
    private int swallowedXp = 0;
    private int portableStamina = PottedPiranhaItem.MAX_STAMINA;

    public enum EvolutionType {
        CLASSIC("classic", "textures/entity/piranha_plant.png"),
        BIG("big", "textures/entity/piranha_plant.png"),
        FIRE("fire", "textures/entity/piranha_plant_fire.png"),
        ICE("ice", "textures/entity/piranha_plant_ice.png"),
        PTOOIE("ptooie", "textures/entity/piranha_plant_ptooie.png"),
        PUTRID("putrid", "textures/entity/piranha_plant_poison.png"),
        BONE("bone", "textures/entity/piranha_plant_bone.png"),
        INKY("inky", "textures/entity/piranha_plant_inky.png");

        private final String id;
        private final ResourceLocation textureLocation;

        EvolutionType(String id, String texturePath) {
            this.id = id;
            this.textureLocation = Mario_overworld.id(texturePath);
        }

        public String getId() {
            return this.id;
        }

        public ResourceLocation getTextureLocation() {
            return this.textureLocation;
        }

        public static EvolutionType fromId(@Nullable String rawId) {
            if (rawId == null || rawId.isEmpty()) {
                return CLASSIC;
            }
            String normalized = rawId.trim().toLowerCase(Locale.ROOT);
            if ("super".equals(normalized)) {
                return BIG;
            }
            if ("poison".equals(normalized)) {
                return PUTRID;
            }
            for (EvolutionType type : values()) {
                if (type.id.equals(normalized)) {
                    return type;
                }
            }
            return CLASSIC;
        }
    }

    public PiranhaPlantEntity(EntityType<? extends PathfinderMob> entityType, Level level, MobDefinition definition) {
        super(entityType, level, definition);
        this.xpReward = 6;
    }

    public static boolean canPiranhaNaturalSpawn(
            EntityType<DataDrivenMarioEntity> type,
            ServerLevelAccessor level,
            MobSpawnType spawnType,
            BlockPos pos,
            RandomSource random
    ) {
        if (level.getDifficulty() == Difficulty.PEACEFUL || !level.getFluidState(pos).isEmpty()) {
            return false;
        }
        BlockPos below = pos.below();
        BlockState belowState = level.getBlockState(below);
        if (!belowState.is(Blocks.GRASS_BLOCK) && !belowState.is(ModBlocks.WARP_PIPE.get())) {
            return false;
        }
        return level.getEntitiesOfClass(PiranhaPlantEntity.class, new AABB(pos).inflate(7.0D)).isEmpty();
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        this.entityData.define(DATA_TAMED, false);
        this.entityData.define(DATA_OWNER_UUID, Optional.empty());
        this.entityData.define(DATA_PIRANHA_STATE, STATE_IDLE);
        this.entityData.define(DATA_EVOLUTION, EvolutionType.CLASSIC.getId());
        this.entityData.define(DATA_ANCHOR_POS, BlockPos.ZERO);
        this.entityData.define(DATA_HAS_ANCHOR, false);
        this.entityData.define(DATA_PLANTED_IN_POT, false);
        this.entityData.define(DATA_CHEWING_TICKS, 0);
        this.entityData.define(DATA_INHALE_TICKS, 0);
        this.entityData.define(DATA_HAS_SPIKE_BALL, false);
        this.entityData.define(DATA_POWERUP_CHARGE_TICKS, 0);
    }

    @Override
    protected void setupGoalsFromDefinition() {
        // Plante Piranha entièrement stationnaire : son ciblage, sa rotation et ses attaques sont gérés dans customServerAiStep()
    }

    @Override
    protected boolean usesProgressiveSoundAndSightAI() {
        return false;
    }

    @Override
    protected boolean shouldUseDataDrivenTargetMaintenance() {
        return false;
    }

    @Override
    protected boolean shouldInitializeScaleFromDefinition() {
        return false;
    }

    @Override
    public void setTarget(@Nullable LivingEntity target) {
        this.setMobTargetDirect(target);
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, MOVEMENT_CONTROLLER, 4, this::predicateMovement));
        controllers.add(new AnimationController<>(this, PIRANHA_ACTION_CONTROLLER, 2, state -> {
                    if (net.mario.mario_overworld.util.MarioFreezeManager.isFrozen(this)) {
                        state.getController().setAnimationSpeed(0.0D);
                        return PlayState.CONTINUE;
                    }
                    state.getController().setAnimationSpeed(1.0D);
                    return state.getController().isPlayingTriggeredAnimation() ? PlayState.CONTINUE : PlayState.STOP;
                })
                .receiveTriggeredAnimations()
                .triggerableAnim("bite", PIRANHA_BITE_ANIM)
                .triggerableAnim("item", PIRANHA_ITEM_ANIM));
    }

    @Override
    protected PlayState predicateMovement(AnimationState<BaseMarioGeoEntity> state) {
        if (net.mario.mario_overworld.util.MarioFreezeManager.isFrozen(this)) {
            state.getController().setAnimationSpeed(0.0D);
            return PlayState.CONTINUE;
        }
        int piranhaState = this.getPiranhaState();
        if (piranhaState == STATE_HIDDEN && this.clientRetraction >= 0.98F) {
            state.getController().setAnimationSpeed(0.0D);
            return PlayState.STOP;
        }
        if (piranhaState == STATE_SLEEPING) {
            state.getController().setAnimationSpeed(1.0D);
            return state.setAndContinue(PIRANHA_SLEEP_ANIM);
        }
        if (this.getChewingTicks() > 0 && piranhaState != STATE_HIDDEN) {
            state.getController().setAnimationSpeed(1.0D);
            return state.setAndContinue(PIRANHA_CHEWING_ANIM);
        }
        if (piranhaState == STATE_SINGING) {
            state.getController().setAnimationSpeed(1.45D);
        } else {
            state.getController().setAnimationSpeed(1.0D);
        }
        return state.setAndContinue(PIRANHA_IDLE_ANIM);
    }

    public PlantOrders order = PlantOrders.AGGRESSIVE;
    public int bond;

    public boolean isTamed() {
        return this.entityData.get(DATA_TAMED);
    }

    public void setTamed(boolean tamed) {
        this.entityData.set(DATA_TAMED, tamed);
        if (tamed) {
            if (this.getEvolutionType() != EvolutionType.BIG) {
                this.setMobScale(1.0F);
            }
            this.setPersistenceRequired();
        }
    }

    @Override
    @Nullable
    public UUID getOwnerUUID() {
        return this.entityData.get(DATA_OWNER_UUID).orElse(null);
    }

    public void setOwnerUUID(@Nullable UUID ownerUuid) {
        this.entityData.set(DATA_OWNER_UUID, Optional.ofNullable(ownerUuid));
    }

    public int getPiranhaState() {
        return this.entityData.get(DATA_PIRANHA_STATE);
    }

    public void setPiranhaState(int state) {
        this.entityData.set(DATA_PIRANHA_STATE, state);
    }

    public EvolutionType getEvolutionType() {
        return EvolutionType.fromId(this.entityData.get(DATA_EVOLUTION));
    }

    public void setEvolutionType(EvolutionType evolutionType) {
        EvolutionType resolved = evolutionType != null ? evolutionType : EvolutionType.CLASSIC;
        this.entityData.set(DATA_EVOLUTION, resolved.getId());
    }

    public BlockPos getAnchorPos() {
        return this.entityData.get(DATA_ANCHOR_POS);
    }

    public boolean hasAnchorPos() {
        return this.entityData.get(DATA_HAS_ANCHOR);
    }

    public void setAnchorPos(@Nullable BlockPos pos) {
        this.entityData.set(DATA_HAS_ANCHOR, pos != null);
        this.entityData.set(DATA_ANCHOR_POS, pos != null ? pos.immutable() : BlockPos.ZERO);
    }

    public boolean isPlantedInPot() {
        return this.entityData.get(DATA_PLANTED_IN_POT);
    }

    public void setPlantedInPot(boolean inPot) {
        this.entityData.set(DATA_PLANTED_IN_POT, inPot);
    }

    public int getChewingTicks() {
        return this.entityData.get(DATA_CHEWING_TICKS);
    }

    public int getPowerUpChargeTicks() {
        return this.entityData.get(DATA_POWERUP_CHARGE_TICKS);
    }

    public void setPowerUpChargeTicks(int ticks) {
        this.entityData.set(DATA_POWERUP_CHARGE_TICKS, Math.max(0, ticks));
    }

    public void setChewingTicks(int ticks) {
        this.entityData.set(DATA_CHEWING_TICKS, Math.max(0, ticks));
    }

    public int getInhaleTicks() {
        return this.entityData.get(DATA_INHALE_TICKS);
    }

    public void setInhaleTicks(int ticks) {
        this.entityData.set(DATA_INHALE_TICKS, Math.max(0, ticks));
    }

    public boolean hasSpikeBall() {
        return this.entityData.get(DATA_HAS_SPIKE_BALL);
    }

    public void setHasSpikeBall(boolean hasBall) {
        this.entityData.set(DATA_HAS_SPIKE_BALL, hasBall);
    }

    @Override
    public int getDynamicLightLevel() {
        return this.getEvolutionType() == EvolutionType.FIRE && this.getPiranhaState() != STATE_HIDDEN ? 12 : 0;
    }

    @Override
    public boolean fireImmune() {
        EvolutionType evo = this.getEvolutionType();
        return evo == EvolutionType.FIRE || evo == EvolutionType.BONE || super.fireImmune();
    }

    @Override
    public boolean isInvulnerableTo(DamageSource source) {
        if (this.getEvolutionType() == EvolutionType.BONE && isBoneImmuneSource(source)) {
            return true;
        }
        return super.isInvulnerableTo(source);
    }

    private static boolean isBoneImmuneSource(DamageSource source) {
        return source.is(DamageTypeTags.IS_FIRE)
                || source.is(DamageTypeTags.IS_EXPLOSION)
                || source.is(DamageTypes.LAVA)
                || source.is(DamageTypes.HOT_FLOOR)
                || source.is(DamageTypes.IN_FIRE)
                || source.is(DamageTypes.ON_FIRE);
    }

    public boolean hasValidAnchor() {
        if (!this.hasAnchorPos()) {
            return false;
        }
        BlockPos anchor = this.getAnchorPos();
        BlockState state = this.level().getBlockState(anchor);
        return state.getBlock() instanceof WarpPipeBlock || state.getBlock() instanceof FlowerPotBlock;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public void push(Entity entity) {
        // Tourelle immobile
    }

    @Override
    public void push(double x, double y, double z) {
        // Empêche tout déplacement par collision ou explosion lorsqu'elle est ancrée
        if (!this.hasValidAnchor() && !this.isTamed()) {
            super.push(x * 0.2D, y, z * 0.2D);
        }
    }

    @Override
    public boolean isNoGravity() {
        return this.hasValidAnchor() || super.isNoGravity();
    }

    @Override
    public boolean removeWhenFarAway(double distanceToClosestPlayer) {
        return !this.isTamed() && !this.hasValidAnchor();
    }

    @Override
    public boolean isValidAttackTarget(@Nullable Entity entity) {
        if (!(entity instanceof LivingEntity living) || !living.isAlive() || living == this || living instanceof ArmorStand) {
            return false;
        }

        if (this.isTamed()) {
            UUID ownerUuid = this.getOwnerUUID();
            if (!order.allows(ownerUuid == null ? null : level().getPlayerByUUID(ownerUuid),living,distanceToSqr(living))) return false;
            if (ownerUuid != null && ownerUuid.equals(living.getUUID())) {
                return false;
            }
            if (living instanceof OwnableEntity ownable && ownerUuid != null && ownerUuid.equals(ownable.getOwnerUUID())) {
                return false;
            }
            if (living instanceof PiranhaPlantEntity other && other.isTamed()) {
                return false;
            }
            if (living instanceof AbstractVillager || living instanceof AbstractGolem || living instanceof ToadEntity) {
                return false;
            }
            if (living instanceof Player attacker) {
                Player owner = ownerUuid == null ? null : level().getPlayerByUUID(ownerUuid);
                return shouldDefendOwner(owner, attacker);
            }
            if (living instanceof Enemy || (living instanceof PiranhaPlantEntity otherWild && !otherWild.isTamed())) {
                return true;
            }
            if (living instanceof Mob mob && mob.getTarget() != null && ownerUuid != null && ownerUuid.equals(mob.getTarget().getUUID())) {
                return true;
            }
            return living == this.getLastHurtByMob();
        }

        // Plante Piranha sauvage (armée de Bowser) : n'attaque jamais les antagonistes Mario, alliés de Bowser ni les ennemis
        if (living instanceof PiranhaPlantEntity
                || (living instanceof DataDrivenMarioEntity && !(living instanceof ToadEntity))
                || living instanceof Enemy) {
            return false;
        }
        if (living instanceof Player player) {
            return !player.isCreative() && !player.isSpectator();
        }
        if (living instanceof AbstractVillager || living instanceof AbstractGolem || living instanceof ToadEntity || living == this.getLastHurtByMob()) {
            return true;
        }
        return living instanceof Mob;
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (this.getPiranhaState() == STATE_HIDDEN) {
            if (source.is(DamageTypeTags.IS_PROJECTILE) || source.getDirectEntity() instanceof Projectile) {
                if (!this.level().isClientSide()) {
                    this.level().playSound(null, this.blockPosition(), SoundEvents.SHIELD_BLOCK, SoundSource.BLOCKS, 0.8F, 1.2F);
                }
                return false;
            }
        }
        if (!this.level().isClientSide() && this.getPiranhaState() == STATE_SLEEPING) {
            this.awakeGraceTicks = Math.max(this.awakeGraceTicks, 80);
            this.setPiranhaState(STATE_IDLE);
        }
        return super.hurt(source, amount);
    }

    @Nullable
    public static EvolutionType resolveEvolutionForStack(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return null;
        }
        if (stack.is(ModItems.SUPER_MUSHROOM.get())) {
            return EvolutionType.BIG;
        }
        if (stack.is(ModItems.FIRE_FLOWER.get())) {
            return EvolutionType.FIRE;
        }
        if (stack.is(ModItems.ICE_FLOWER.get())) {
            return EvolutionType.ICE;
        }
        if (stack.is(ModItems.SPIKE_BALL.get())) {
            return EvolutionType.PTOOIE;
        }
        if (stack.is(Items.SPIDER_EYE) || stack.is(Items.FERMENTED_SPIDER_EYE) || stack.is(Items.POISONOUS_POTATO)) {
            return EvolutionType.PUTRID;
        }
        if (stack.is(Items.BONE_BLOCK) || stack.is(Items.SKELETON_SKULL) || stack.is(Items.WITHER_SKELETON_SKULL)) {
            return EvolutionType.BONE;
        }
        if (stack.is(Items.INK_SAC) || stack.is(Items.GLOW_INK_SAC)) {
            return EvolutionType.INKY;
        }
        return null;
    }

    /**
     * Vérifie si le joueur a le droit de modifier/récupérer cette Plante Piranha apprivoisée.
     * En solo, en Créatif ou avec les permissions opérateur, le joueur récupère automatiquement
     * la reconnaissance de propriété (évite les blocages après un changement de mode de jeu ou de session).
     */
    public boolean isPlayerAllowedToModify(@Nullable Player player) {
        if (!this.isAlive() || !this.isTamed()) {
            return false;
        }
        if (player == null) {
            return true;
        }
        UUID ownerUuid = this.getOwnerUUID();
        if (ownerUuid == null || ownerUuid.equals(player.getUUID())) {
            return true;
        }
        return player.isCreative()
                || player.getAbilities().instabuild
                || player.hasPermissions(2)
                || (this.level().getServer() != null && this.level().getServer().isSingleplayer());
    }

    public boolean canEvolveWith(Player player, ItemStack stack) {
        if (!this.isPlayerAllowedToModify(player) || this.getPiranhaState() == STATE_HIDDEN) {
            return false;
        }
        EvolutionType targetEvolution = resolveEvolutionForStack(stack);
        return targetEvolution != null && targetEvolution != this.getEvolutionType();
    }

    public boolean tryEvolveWithItem(@Nullable Player player, ItemStack stack) {
        EvolutionType targetEvolution = resolveEvolutionForStack(stack);
        if (targetEvolution == null || targetEvolution == this.getEvolutionType()
                || !this.isPlayerAllowedToModify(player)
                || this.getPiranhaState() == STATE_HIDDEN) {
            return false;
        }
        if (!this.level().isClientSide()) {
            if (this.getChewingTicks() > 0 || !this.swallowedDrops.isEmpty() || this.swallowedXp > 0) {
                this.spitSwallowedLoot();
            }
            this.setEvolutionType(targetEvolution);
            this.applyEvolutionStats(true);
            this.awakeGraceTicks = Math.max(this.awakeGraceTicks, 80);
            this.biteCooldown = 10;
            this.spikeReloadTicks = 0;
            this.setInhaleTicks(0);
            this.setChewingTicks(0);
            this.triggerAnim(PIRANHA_ACTION_CONTROLLER, "item");
            this.playEvolutionFeedback(targetEvolution);
            if (player != null && !player.getAbilities().instabuild) {
                stack.shrink(1);
            }
        }
        return true;
    }

    public void applyEvolutionStats(boolean healToFull) {
        EvolutionType evo = this.getEvolutionType();
        this.setMobScale(evo == EvolutionType.BIG ? 2.0F : 1.0F);
        this.syncBaseScaleFromCurrent();
        AttributeInstance maxHealthAttr = this.getAttribute(Attributes.MAX_HEALTH);
        if (maxHealthAttr != null) {
            double targetMaxHealth = evo == EvolutionType.BIG ? 40.0D : 20.0D;
            if (maxHealthAttr.getBaseValue() != targetMaxHealth) {
                maxHealthAttr.setBaseValue(targetMaxHealth);
                if (!healToFull && this.getHealth() > (float) targetMaxHealth) {
                    this.setHealth((float) targetMaxHealth);
                }
            }
        }
        this.refreshDimensions();
        if (evo == EvolutionType.PTOOIE) {
            if (healToFull) {
                this.setHasSpikeBall(true);
            }
        } else {
            this.setHasSpikeBall(false);
        }
        if (healToFull) {
            this.setHealth(this.getMaxHealth());
        }
    }

    private void playEvolutionFeedback(EvolutionType evo) {
        SoundEvent evoSound = switch (evo) {
            case FIRE, ICE, BIG -> ModSounds.getPowerUpFlowerSound();
            case PTOOIE -> SoundEvents.PUFFER_FISH_BLOW_UP;
            case PUTRID -> SoundEvents.BREWING_STAND_BREW;
            case BONE -> SoundEvents.SKELETON_AMBIENT;
            case INKY -> SoundEvents.SQUID_SQUIRT;
            default -> SoundEvents.PLAYER_LEVELUP;
        };
        this.level().playSound(null, this.blockPosition(), evoSound, SoundSource.NEUTRAL, 0.9F, 1.05F);
        this.level().playSound(null, this.blockPosition(), SoundEvents.PLAYER_LEVELUP, SoundSource.NEUTRAL, 0.55F, 1.25F);

        if (this.level() instanceof ServerLevel serverLevel) {
            ParticleOptions particle = switch (evo) {
                case FIRE -> ParticleTypes.FLAME;
                case ICE -> ParticleTypes.SNOWFLAKE;
                case PUTRID -> ParticleTypes.WITCH;
                case PTOOIE -> ParticleTypes.CLOUD;
                case INKY -> ParticleTypes.SQUID_INK;
                case BONE -> ParticleTypes.CRIT;
                default -> ParticleTypes.HAPPY_VILLAGER;
            };
            serverLevel.sendParticles(particle, this.getX(), this.getY() + 1.1D, this.getZ(), 18, 0.45D, 0.55D, 0.45D, 0.04D);
        }
    }

    public int getPortableStamina() {
        return this.portableStamina;
    }

    public void setPortableStamina(int stamina) {
        this.portableStamina = Mth.clamp(stamina, 0, PottedPiranhaItem.MAX_STAMINA);
    }

    /**
     * Récupère cette Plante Piranha plantée dans un pot sous forme d'item portatif (Mario Kart 8)
     * lorsque le propriétaire fait Shift + Clic Droit à mains nues.
     */
    public boolean tryPickupAsPottedItem(Player player, InteractionHand hand) {
        if (!this.isPlantedInPot() || player == null || !this.isPlayerAllowedToModify(player)) {
            return false;
        }
        if (!(player.isShiftKeyDown() || player.isCrouching()) || !player.getItemInHand(hand).isEmpty()) {
            return false;
        }
        if (!this.level().isClientSide()) {
            if (!this.swallowedDrops.isEmpty() || this.swallowedXp > 0) {
                this.spitSwallowedLoot();
            }
            if (this.hasAnchorPos()) {
                BlockPos anchor = this.getAnchorPos();
                if (this.level().getBlockState(anchor).getBlock() instanceof FlowerPotBlock) {
                    this.level().removeBlock(anchor, false);
                }
            }
            ItemStack potted = PottedPiranhaItem.createFromEntity(this);
            player.setItemInHand(hand, potted);
            this.level().playSound(null, this.blockPosition(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.8F, 1.1F);
            this.level().playSound(null, this.blockPosition(), SoundEvents.FLOWERING_AZALEA_BREAK, SoundSource.BLOCKS, 0.9F, 1.0F);
            this.discard();
        }
        return true;
    }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (isTamed() && (player.getUUID().equals(getOwnerUUID()) || player.hasPermissions(2))
                && player.getItemInHand(hand).getItem() instanceof net.mario.mario_overworld.item.WalkPhoneItem) {
            if (!level().isClientSide()) {
                order = order.next();
                if (order == PlantOrders.PASSIVE) {
                    cancelPendingAttack();
                }
                player.displayClientMessage(order.label(),true);
            }
            return InteractionResult.sidedSuccess(level().isClientSide());
        }
        if (this.tryPickupAsPottedItem(player, hand)) {
            return InteractionResult.sidedSuccess(this.level().isClientSide());
        }

        ItemStack heldStack = player.getItemInHand(hand);
        if (this.isAlive() && this.isTamed()) {
            if (PottedPiranhaItem.isPiranhaFood(heldStack)
                    && (this.getHealth() < this.getMaxHealth() || this.portableStamina < PottedPiranhaItem.MAX_STAMINA)) {
                if (!this.isPlayerAllowedToModify(player)) {
                    if (!this.level().isClientSide()) {
                        this.level().playSound(null, this.blockPosition(), SoundEvents.VILLAGER_NO, SoundSource.NEUTRAL, 0.6F, 1.1F);
                    }
                    return InteractionResult.sidedSuccess(this.level().isClientSide());
                }
                if (!this.level().isClientSide()) {
                    this.heal(4.0F);
                    this.bond = Math.min(10,bond+1);
                    this.setPortableStamina(this.portableStamina + PottedPiranhaItem.getFoodStaminaRestore(heldStack) + bond/5);
                    this.level().playSound(null, this.blockPosition(), SoundEvents.GENERIC_EAT, SoundSource.NEUTRAL, 0.85F, 1.05F);
                    if (this.level() instanceof ServerLevel serverLevel) {
                        serverLevel.sendParticles(ParticleTypes.HEART, this.getX(), this.getY() + 1.3D, this.getZ(), 4, 0.25D, 0.2D, 0.25D, 0.02D);
                    }
                    if (!player.getAbilities().instabuild) {
                        heldStack.shrink(1);
                    }
                }
                return InteractionResult.sidedSuccess(this.level().isClientSide());
            }
            EvolutionType targetEvo = resolveEvolutionForStack(heldStack);
            if (targetEvo != null) {
                if (this.getPiranhaState() == STATE_HIDDEN) {
                    if (!this.level().isClientSide()) {
                        this.level().playSound(null, this.blockPosition(), SoundEvents.VILLAGER_NO, SoundSource.NEUTRAL, 0.6F, 1.0F);
                    }
                    return InteractionResult.sidedSuccess(this.level().isClientSide());
                }
                if (targetEvo != this.getEvolutionType() && this.tryEvolveWithItem(player, heldStack)) {
                    return InteractionResult.sidedSuccess(this.level().isClientSide());
                }
                // Si la plante possède déjà exactement ce Power-Up ou que le joueur n'est pas autorisé à la modifier
                if (targetEvo == this.getEvolutionType() || !this.isPlayerAllowedToModify(player)) {
                    if (!this.level().isClientSide()) {
                        this.level().playSound(null, this.blockPosition(), SoundEvents.VILLAGER_NO, SoundSource.NEUTRAL, 0.6F, 1.1F);
                    }
                    return InteractionResult.sidedSuccess(this.level().isClientSide());
                }
            }
        }
        if (this.isAlive()
                && this.getPiranhaState() != STATE_HIDDEN
                && (heldStack.getItem() instanceof MarioCoinItem || heldStack.is(Items.GOLD_NUGGET))) {
            if (this.isTamed() && !this.isPlayerAllowedToModify(player)) {
                if (!this.level().isClientSide()) {
                    this.level().playSound(null, this.blockPosition(), SoundEvents.VILLAGER_NO, SoundSource.NEUTRAL, 0.6F, 1.1F);
                }
                return InteractionResult.sidedSuccess(this.level().isClientSide());
            }
            if (!this.level().isClientSide()) {
                this.singingTicks = SINGING_DURATION_TICKS;
                this.melodyStep = 0;
                this.setPiranhaState(STATE_SINGING);
                this.setTarget(null);
                this.clearAlertState();
                this.triggerAnim(PIRANHA_ACTION_CONTROLLER, "item");
                this.level().playSound(null, this.blockPosition(), SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.NEUTRAL, 0.7F, 1.3F);
                if (this.level() instanceof ServerLevel serverLevel) {
                    serverLevel.sendParticles(ParticleTypes.NOTE, this.getX(), this.getY() + 1.55D, this.getZ(), 4, 0.3D, 0.2D, 0.3D, 0.25D);
                }
                if (!player.getAbilities().instabuild) {
                    heldStack.shrink(1);
                }
            }
            return InteractionResult.sidedSuccess(this.level().isClientSide());
        }
        return super.mobInteract(player, hand);
    }

    @Override
    public void tick() {
        super.tick();
        this.maintainAnchorPosition();
        if (this.level().isClientSide()) {
            if (this.getPiranhaState() == STATE_SLEEPING && this.tickCount % 45 == 0) {
                this.level().addParticle(ParticleTypes.BUBBLE_POP, this.getX(), this.getY() + 1.4D, this.getZ(), 0.0D, 0.03D, 0.0D);
            } else if (this.getPiranhaState() != STATE_HIDDEN) {
                EvolutionType evo = this.getEvolutionType();
                if (evo == EvolutionType.FIRE && this.tickCount % 12 == 0) {
                    this.level().addParticle(ParticleTypes.FLAME, this.getX() + (this.random.nextDouble() - 0.5D) * 0.6D, this.getY() + 1.35D, this.getZ() + (this.random.nextDouble() - 0.5D) * 0.6D, 0.0D, 0.02D, 0.0D);
                } else if (evo == EvolutionType.ICE && this.tickCount % 14 == 0) {
                    this.level().addParticle(ParticleTypes.SNOWFLAKE, this.getX() + (this.random.nextDouble() - 0.5D) * 0.6D, this.getY() + 1.35D, this.getZ() + (this.random.nextDouble() - 0.5D) * 0.6D, 0.0D, 0.01D, 0.0D);
                } else if (evo == EvolutionType.PUTRID && this.tickCount % 16 == 0) {
                    this.level().addParticle(ParticleTypes.WITCH, this.getX() + (this.random.nextDouble() - 0.5D) * 0.5D, this.getY() + 1.35D, this.getZ() + (this.random.nextDouble() - 0.5D) * 0.5D, 0.0D, 0.02D, 0.0D);
                }
            }
        }
    }

    private void cancelPendingAttack() {
        this.setTarget(null);
        this.pendingPowerUpTicks = 0;
        this.pendingPowerUpTargetUuid = null;
        this.pendingPowerUpType = null;
        this.setPowerUpChargeTicks(0);
        this.setInhaleTicks(0);
    }

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        if (!this.isAlive() || this.isNoAi() || net.mario.mario_overworld.util.MarioFreezeManager.isFrozen(this)) {
            return;
        }
        this.tickStationaryAlertCountdown();

        if (this.biteCooldown > 0) {
            this.biteCooldown--;
        }
        if (this.biteAnimTicks > 0) {
            this.biteAnimTicks--;
        }
        if (this.wildWakePauseTicks > 0) {
            this.wildWakePauseTicks--;
        }

        if (this.isAnchorRedstonePowered()) {
            this.setPiranhaState(STATE_HIDDEN);
            this.cancelPendingAttack();
            this.singingTicks = 0;
            this.biteCooldown = 0;
            this.biteAnimTicks = 0;
            this.wildWakePauseTicks = 0;
            this.clearAlertState();
            return;
        }

        // An inhale can also be restored from NBT. Keep digestion and coin collection running.
        if (this.isTamed() && order == PlantOrders.PASSIVE
                && (this.pendingPowerUpTicks > 0 || this.getInhaleTicks() > 0 || this.getTarget() != null)) {
            this.cancelPendingAttack();
        }

        if (this.singingTicks > 0) {
            this.setInhaleTicks(0);
            this.tickSingingState();
            return;
        }

        EvolutionType evo = this.getEvolutionType();
        if (evo == EvolutionType.PTOOIE && !this.hasSpikeBall() && this.getPiranhaState() != STATE_SLEEPING) {
            if (this.spikeReloadTicks > 0) {
                this.spikeReloadTicks--;
            }
            if (this.spikeReloadTicks <= 0) {
                this.setHasSpikeBall(true);
            }
        }

        if (this.getChewingTicks() > 0) {
            int nextChew = this.getChewingTicks() - 1;
            this.setChewingTicks(nextChew);
            this.awakeGraceTicks = Math.max(this.awakeGraceTicks, 40);
            this.setPiranhaState(this.biteAnimTicks > 0 ? STATE_BITING : STATE_IDLE);
            this.setTarget(null);
            if (nextChew > 0 && nextChew % 25 == 0) {
                this.level().playSound(null, this.blockPosition(), SoundEvents.GENERIC_EAT, SoundSource.NEUTRAL, 0.75F, 0.85F + this.random.nextFloat() * 0.2F);
                if (this.level() instanceof ServerLevel serverLevel) {
                    Vec3 mouth = this.getMouthPosition();
                    serverLevel.sendParticles(ParticleTypes.ITEM_SLIME, mouth.x, mouth.y, mouth.z, 3, 0.2D, 0.15D, 0.2D, 0.02D);
                }
            }
            if (nextChew <= 0) {
                this.spitSwallowedLoot();
            }
            return;
        }

        boolean wasSleeping = this.getPiranhaState() == STATE_SLEEPING;
        LivingEntity bestTarget = this.findNearestPiranhaTarget();

        if (this.getInhaleTicks() > 0) {
            int nextInhale = this.getInhaleTicks() - 1;
            this.setInhaleTicks(nextInhale);
            this.awakeGraceTicks = Math.max(this.awakeGraceTicks, 40);
            this.setPiranhaState(STATE_IDLE);
            if (bestTarget != null) {
                this.lookAtEntitySmooth(bestTarget, 35.0F);
                this.setTarget(bestTarget);
            }
            if (nextInhale <= 0) {
                this.startPowerUpCast(EvolutionType.PUTRID, bestTarget, 75);
            }
            return;
        }

        if (this.pendingPowerUpTicks > 0) {
            LivingEntity pendingTarget = this.resolvePendingPowerUpTarget();
            if (pendingTarget != null) {
                this.lookAtEntitySmooth(pendingTarget, 35.0F);
                this.setTarget(pendingTarget);
            }
            this.pendingPowerUpTicks--;
            this.setPowerUpChargeTicks(this.pendingPowerUpTicks);
            this.setPiranhaState(this.biteAnimTicks > 0 ? STATE_BITING : STATE_IDLE);
            if (this.pendingPowerUpTicks <= 0) {
                this.setPowerUpChargeTicks(0);
                EvolutionType castEvo = this.pendingPowerUpType != null ? this.pendingPowerUpType : evo;
                this.pendingPowerUpType = null;
                this.pendingPowerUpTargetUuid = null;
                this.executePowerUpRelease(castEvo, pendingTarget);
            }
            return;
        }

        if (wasSleeping) {
            if (bestTarget != null) {
                if (!this.isTamed() && bestTarget instanceof Player player && this.isPlayerStealthSafe(player)) {
                    bestTarget = null;
                }
            }
            if (bestTarget == null) {
                Player disturbingPlayer = this.findDisturbingPlayer();
                if (disturbingPlayer != null) {
                    this.awakeGraceTicks = 60;
                    this.triggerQuestionAlert(disturbingPlayer);
                    this.lookAtEntitySmooth(disturbingPlayer, 30.0F);
                    if (!this.isTamed() && this.isValidAttackTarget(disturbingPlayer)) {
                        this.wildWakePauseTicks = 16;
                        bestTarget = disturbingPlayer;
                    } else {
                        this.setPiranhaState(STATE_IDLE);
                        return;
                    }
                }
            } else if (!this.isTamed()) {
                this.triggerQuestionAlert(bestTarget);
                this.wildWakePauseTicks = 16;
                this.awakeGraceTicks = 60;
            } else {
                this.awakeGraceTicks = 60;
            }
        }

        if (bestTarget != null) {
            this.awakeGraceTicks = Math.max(this.awakeGraceTicks, 40);
            this.lookAtEntitySmooth(bestTarget, evo == EvolutionType.FIRE ? 45.0F : 32.0F);

            if (!this.isTamed() && this.wildWakePauseTicks > 0) {
                this.setPiranhaState(STATE_IDLE);
                return;
            }

            this.setTarget(bestTarget);
            if (this.getAlertState() == ALERT_QUESTION) {
                this.clearAlertState();
            }

            boolean canSeeOrArea = evo == EvolutionType.PUTRID || this.hasLineOfSight(bestTarget);
            if (this.isWithinAttackRange(bestTarget) && canSeeOrArea) {
                if (this.biteCooldown <= 0) {
                    this.performEvolutionAttack(bestTarget);
                } else {
                    this.setPiranhaState(this.biteAnimTicks > 0 ? STATE_BITING : STATE_IDLE);
                }
            } else {
                this.setPiranhaState(this.biteAnimTicks > 0 ? STATE_BITING : STATE_IDLE);
            }
            this.tryGobbleCoinsWhenTamed(evo, false);
            return;
        }

        if (this.tryGobbleCoinsWhenTamed(evo, true)) {
            this.setTarget(null);
            return;
        }

        this.setTarget(null);
        if (this.awakeGraceTicks > 0) {
            this.awakeGraceTicks--;
            this.setPiranhaState(this.biteAnimTicks > 0 ? STATE_BITING : STATE_IDLE);
        } else {
            this.clearAlertState();
            this.setPiranhaState(this.biteAnimTicks > 0 ? STATE_BITING : STATE_SLEEPING);
        }
    }

    @Override
    protected boolean onSoundEventHeard(GameEvent event, GameEvent.Context context, Vec3 pos) {
        if (!this.isAlive() || this.isNoAi()
                || net.mario.mario_overworld.util.MarioFreezeManager.isFrozen(this)
                || this.getPiranhaState() == STATE_HIDDEN || this.getPiranhaState() == STATE_SINGING) {
            return false;
        }
        Entity sourceEntity = context != null ? context.sourceEntity() : null;
        if (sourceEntity instanceof PiranhaPlantEntity) {
            return false;
        }
        LivingEntity actor = null;
        if (sourceEntity instanceof LivingEntity living) {
            actor = living;
        } else if (sourceEntity instanceof Projectile projectile && projectile.getOwner() instanceof LivingEntity owner) {
            actor = owner;
        }
        double radius = this.getSoundEventRadius(event, actor);
        if (radius <= 0.0D || this.distanceToSqr(pos.x, pos.y, pos.z) > radius * radius) {
            return false;
        }
        if (this.getPiranhaState() == STATE_SLEEPING && this.isLoudWakeSoundEvent(event, actor)) {
            this.awakeGraceTicks = 70;
            this.setPiranhaState(STATE_IDLE);
            if (actor != null) {
                this.triggerQuestionAlert(actor);
                this.lookAtEntitySmooth(actor, 30.0F);
                if (!this.isTamed() && this.isValidAttackTarget(actor)) {
                    this.wildWakePauseTicks = 18;
                }
            } else {
                this.triggerQuestionAlert();
            }
            return true;
        }
        return false;
    }

    @Override
    protected void dropCustomDeathLoot(DamageSource damageSource, int looting, boolean recentlyHitIn) {
        super.dropCustomDeathLoot(damageSource, looting, recentlyHitIn);
        if (!this.level().isClientSide()) {
            if (!this.isTamed()) {
                float dropChance = 0.05F + 0.02F * Math.max(0, looting);
                if (this.random.nextFloat() < dropChance) {
                    this.spawnAtLocation(new ItemStack(ModItems.PIRANHA_SEED.get(), 1), 0.25F);
                }
            }
            if (this.getEvolutionType() == EvolutionType.PTOOIE) {
                this.spawnAtLocation(new ItemStack(ModItems.SPIKE_BALL.get(), 1), 0.35F);
            }
            if (!this.swallowedDrops.isEmpty()) {
                for (ItemStack dropped : this.swallowedDrops) {
                    if (!dropped.isEmpty()) {
                        this.spawnAtLocation(dropped.copy(), 0.25F);
                    }
                }
                this.swallowedDrops.clear();
                this.swallowedXp = 0;
            }
        }
    }

    private void maintainAnchorPosition() {
        if (!this.hasAnchorPos()) {
            return;
        }
        BlockPos anchor = this.getAnchorPos();
        BlockState state = this.level().getBlockState(anchor);
        if (!(state.getBlock() instanceof WarpPipeBlock) && !(state.getBlock() instanceof FlowerPotBlock)) {
            if (!this.level().isClientSide()) {
                this.setAnchorPos(null);
                this.setPlantedInPot(false);
                this.setNoGravity(false);
            }
            return;
        }
        double targetX = anchor.getX() + 0.5D;
        double targetY = this.isPlantedInPot() ? anchor.getY() + 0.375D : anchor.getY() + 1.0D;
        double targetZ = anchor.getZ() + 0.5D;
        if (this.distanceToSqr(targetX, targetY, targetZ) > 0.0004D) {
            this.setPos(targetX, targetY, targetZ);
        }
        this.setDeltaMovement(Vec3.ZERO);
    }

    public boolean isAnchorRedstonePowered() {
        if (this.hasAnchorPos()) {
            return WarpPipeBlock.isPipeRedstonePowered(this.level(), this.getAnchorPos());
        }
        BlockPos pos = this.blockPosition();
        return this.level().hasNeighborSignal(pos) || this.level().hasNeighborSignal(pos.below());
    }

    private void tickSingingState() {
        this.singingTicks--;
        this.setPiranhaState(STATE_SINGING);
        this.setTarget(null);
        if (this.singingTicks % 6 == 0 && this.level() instanceof ServerLevel serverLevel) {
            double noteColor = (this.melodyStep % 24) / 24.0D;
            float pitch = MARIO_MELODY_PITCHES[this.melodyStep % MARIO_MELODY_PITCHES.length];
            this.melodyStep++;
            serverLevel.sendParticles(ParticleTypes.NOTE, this.getX(), this.getY() + 1.55D, this.getZ(), 1, 0.3D, 0.15D, 0.3D, noteColor);
            this.level().playSound(null, this.blockPosition(), SoundEvents.NOTE_BLOCK_FLUTE.value(), SoundSource.NEUTRAL, 0.85F, pitch);
        }
        if (this.singingTicks <= 0) {
            this.awakeGraceTicks = 30;
            this.setPiranhaState(STATE_IDLE);
        }
    }

    private LivingEntity cachedPiranhaTarget = null;
    private int nextPiranhaTargetScanTick = 0;

    @Nullable
    private LivingEntity findNearestPiranhaTarget() {
        if (isTamed() && order == PlantOrders.PASSIVE) return null;
        if (this.tickCount < this.nextPiranhaTargetScanTick) {
            if (this.cachedPiranhaTarget != null && this.cachedPiranhaTarget.isAlive()
                    && this.isValidAttackTarget(this.cachedPiranhaTarget)) {
                double maxRange = this.isTamed() ? SLEEP_DETECTION_RANGE : 8.0D;
                if (this.distanceToSqr(this.cachedPiranhaTarget) <= maxRange * maxRange) {
                    return this.cachedPiranhaTarget;
                }
            }
            if (this.cachedPiranhaTarget == null) {
                return null;
            }
        }
        this.nextPiranhaTargetScanTick = this.tickCount + 3;
        Player master = getOwnerUUID()==null ? null : level().getPlayerByUUID(getOwnerUUID());
        double maxSearchRange = this.isTamed() ? SLEEP_DETECTION_RANGE : 8.0D;
        double maxSearchRangeSq = maxSearchRange * maxSearchRange;
        EvolutionType evo = this.getEvolutionType();
        List<LivingEntity> candidates = this.level().getEntitiesOfClass(
                LivingEntity.class,
                this.getBoundingBox().inflate(maxSearchRange, 6.0D, maxSearchRange),
                candidate -> {
                    if (!this.isValidAttackTarget(candidate)) {
                        return false;
                    }
                    double distSq = this.distanceToSqr(candidate);
                    if (distSq > maxSearchRangeSq) {
                        return false;
                    }
                    if (!this.isTamed() && !(candidate instanceof Player) && !(candidate instanceof AbstractVillager) && !(candidate instanceof AbstractGolem)) {
                        return distSq <= CLASSIC_BITE_RANGE * CLASSIC_BITE_RANGE + 1.0D;
                    }
                    return true;
                }
        );
        if (candidates.isEmpty()) {
            this.cachedPiranhaTarget = null;
            return null;
        }
        candidates.sort(Comparator.comparingDouble(e -> order.score(master, e, distanceToSqr(e))));
        LivingEntity best = null;
        for (LivingEntity candidate : candidates) {
            double distSq = this.distanceToSqr(candidate);
            if ((evo == EvolutionType.PUTRID && distSq <= PUTRID_CLOUD_RANGE * PUTRID_CLOUD_RANGE)
                    || distSq <= 4.0D * 4.0D
                    || this.hasLineOfSight(candidate)) {
                best = candidate;
                break;
            }
        }
        this.cachedPiranhaTarget = best;
        return best;
    }

    private boolean isPlayerStealthSafe(Player player) {
        boolean sneaking = player.isShiftKeyDown() || player.isCrouching();
        return sneaking && this.distanceToSqr(player) > 2.0D * 2.0D;
    }

    @Nullable
    private Player findDisturbingPlayer() {
        List<Player> players = this.level().getEntitiesOfClass(
                Player.class,
                this.getBoundingBox().inflate(6.5D, 3.0D, 6.5D),
                p -> p.isAlive() && !p.isCreative() && !p.isSpectator()
        );
        Player closest = null;
        double closestDistSq = Double.MAX_VALUE;
        for (Player player : players) {
            double distSq = this.distanceToSqr(player);
            boolean sneaking = player.isShiftKeyDown() || player.isCrouching();
            boolean tooClose = distSq <= 2.0D * 2.0D;
            double audibleRange = getPlayerAudibleSoundRange(player);
            boolean loudOrWalkingNear = !sneaking && (distSq <= 4.5D * 4.5D || (audibleRange > 0.0D && distSq <= audibleRange * audibleRange));
            if (this.isTamed() && player.getUUID().equals(this.getOwnerUUID())) {
                if (!tooClose || sneaking) {
                    continue;
                }
            }
            if ((tooClose || loudOrWalkingNear) && distSq < closestDistSq) {
                closestDistSq = distSq;
                closest = player;
            }
        }
        return closest;
    }

    public static double getAttackRangeFor(EvolutionType evo) {
        return switch (evo) {
            case BIG -> BIG_BITE_RANGE;
            case FIRE, ICE, PTOOIE -> RANGED_SHOT_RANGE;
            case PUTRID -> PUTRID_CLOUD_RANGE;
            case INKY -> INKY_SPIT_RANGE;
            case BONE -> BONE_BITE_RANGE;
            case CLASSIC -> CLASSIC_BITE_RANGE;
        };
    }

    public double getAttackRange() {
        return getAttackRangeFor(this.getEvolutionType());
    }

    private boolean isWithinAttackRange(LivingEntity target) {
        double range = this.getAttackRange();
        double rangeSq = range * range;
        Vec3 plantCenter = this.position().add(0.0D, this.getBbHeight() * 0.5D, 0.0D);
        Vec3 closestPoint = target.getBoundingBox().getCenter();
        return plantCenter.distanceToSqr(closestPoint) <= rangeSq || this.distanceToSqr(target) <= rangeSq;
    }

    private Vec3 getMouthPosition() {
        double mouthHeight = this.getEvolutionType() == EvolutionType.BIG ? 2.4D : 1.35D;
        Vec3 forward = Vec3.directionFromRotation(0.0F, this.getYRot()).normalize();
        return new Vec3(this.getX() + forward.x * 0.55D, this.getY() + mouthHeight, this.getZ() + forward.z * 0.55D);
    }

    private Vec3 getSafeProjectileSpawnPos(@Nullable LivingEntity target) {
        Vec3 mouth = this.getMouthPosition();
        Vec3 forward = Vec3.directionFromRotation(0.0F, this.getYRot()).normalize();
        double scale = Math.max(0.5D, this.getMobScale());
        double maxDist = POWERUP_LOCATOR_FORWARD * scale;
        if (target != null && target.isAlive()) {
            double horizToTarget = Math.sqrt(this.distanceToSqr(target.getX(), this.getY(), target.getZ()));
            if (horizToTarget < maxDist + 0.35D) {
                maxDist = Math.max(0.40D, horizToTarget * 0.45D);
            }
        }
        Vec3 desired = new Vec3(
                this.getX() + forward.x * maxDist,
                this.getY() + (POWERUP_LOCATOR_UP * scale),
                this.getZ() + forward.z * maxDist
        );
        var hit = this.level().clip(new ClipContext(mouth, desired, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        if (hit.getType() == HitResult.Type.BLOCK) {
            return mouth.lerp(hit.getLocation(), 0.55D);
        }
        return desired;
    }

    private Vec3 computeAimDirectionFrom(Vec3 origin, @Nullable LivingEntity target) {
        if (target == null || !target.isAlive()) {
            return Vec3.directionFromRotation(0.0F, this.getYRot()).normalize();
        }
        Vec3 targetCenter = target.getBoundingBox().getCenter();
        Vec3 delta = targetCenter.subtract(origin);
        if (delta.lengthSqr() <= 1.0E-5D) {
            return Vec3.directionFromRotation(0.0F, this.getYRot()).normalize();
        }
        return delta.normalize();
    }

    private void performEvolutionAttack(LivingEntity target) {
        switch (this.getEvolutionType()) {
            case BIG -> this.performBigBiteOrSwallow(target);
            case FIRE -> this.startPowerUpCast(EvolutionType.FIRE, target, 34);
            case ICE -> this.startPowerUpCast(EvolutionType.ICE, target, 36);
            case PTOOIE -> this.startPowerUpCast(EvolutionType.PTOOIE, target, 44);
            case PUTRID -> this.startPutridInhale(target);
            case BONE -> this.performMeleeBite(target, BONE_BITE_DAMAGE, 18, 0.42D, SoundEvents.SKELETON_HURT);
            case INKY -> this.startPowerUpCast(EvolutionType.INKY, target, 48);
            case CLASSIC -> this.performMeleeBite(target, Math.max(CLASSIC_BITE_DAMAGE, (float) this.getAttributeValue(Attributes.ATTACK_DAMAGE)), BITE_COOLDOWN_TICKS, 0.35D, null);
        }
    }

    private void startPowerUpCast(EvolutionType evo, @Nullable LivingEntity target, int cooldownTicks) {
        if (target != null) {
            this.lookAtEntitySmooth(target, 45.0F);
        }
        this.biteCooldown = cooldownTicks;
        this.biteAnimTicks = ITEM_ANIM_DURATION_TICKS;
        this.setPiranhaState(STATE_BITING);
        this.triggerAnim(PIRANHA_ACTION_CONTROLLER, "item");
        this.pendingPowerUpType = evo;
        this.pendingPowerUpTargetUuid = target != null ? target.getUUID() : null;
        this.pendingPowerUpTicks = POWERUP_RELEASE_DELAY_TICKS;
        if (evo == EvolutionType.FIRE || evo == EvolutionType.ICE) {
            this.setPowerUpChargeTicks(POWERUP_RELEASE_DELAY_TICKS);
        } else {
            this.setPowerUpChargeTicks(0);
        }
    }

    @Nullable
    private LivingEntity resolvePendingPowerUpTarget() {
        boolean areaOnly = this.pendingPowerUpType == EvolutionType.PUTRID;
        if (this.pendingPowerUpTargetUuid != null && this.level() instanceof ServerLevel serverLevel) {
            Entity entity = serverLevel.getEntity(this.pendingPowerUpTargetUuid);
            if (entity instanceof LivingEntity living && this.isValidAttackTarget(living)
                    && this.isWithinAttackRange(living) && (areaOnly || this.hasLineOfSight(living))) {
                return living;
            }
        }
        LivingEntity currentTarget = this.getTarget();
        if (currentTarget != null && this.isValidAttackTarget(currentTarget)
                && this.isWithinAttackRange(currentTarget) && (areaOnly || this.hasLineOfSight(currentTarget))) {
            return currentTarget;
        }
        LivingEntity fallback = this.findNearestPiranhaTarget();
        if (fallback != null && this.isWithinAttackRange(fallback) && (areaOnly || this.hasLineOfSight(fallback))) {
            return fallback;
        }
        return null;
    }

    private void executePowerUpRelease(EvolutionType evo, @Nullable LivingEntity target) {
        switch (evo) {
            case FIRE -> {
                if (target != null) {
                    this.performFireShoot(target);
                }
            }
            case ICE -> {
                if (target != null) {
                    this.performIceShoot(target);
                }
            }
            case PTOOIE -> {
                if (target != null) {
                    this.performPtooieShoot(target);
                }
            }
            case PUTRID -> this.releasePutridPoisonCloud(target);
            case INKY -> {
                if (target != null) {
                    this.performInkySpit(target);
                }
            }
            default -> {
            }
        }
    }

    private void performMeleeBite(LivingEntity target, float damage, int cooldownTicks, double knockback, @Nullable SoundEvent extraSound) {
        if (target.hurt(this.damageSources().mobAttack(this), damage)) {
            Vec3 away = target.position().subtract(this.position()).multiply(1.0D, 0.0D, 1.0D);
            if (away.lengthSqr() > 1.0E-4D) {
                Vec3 knock = away.normalize().scale(knockback);
                target.push(knock.x, 0.16D, knock.z);
            }
        }
        this.biteCooldown = cooldownTicks;
        this.biteAnimTicks = BITE_ANIM_DURATION_TICKS;
        this.setPiranhaState(STATE_BITING);
        this.triggerAnim(PIRANHA_ACTION_CONTROLLER, "bite");
        this.playConfiguredSound("entity.piranha_plant.bite", 1.0F, 0.95F + this.random.nextFloat() * 0.1F);
        if (extraSound != null) {
            this.level().playSound(null, this.blockPosition(), extraSound, SoundSource.NEUTRAL, 0.65F, 1.15F);
        }
    }

    // Même fenêtre de riposte que la mémoire de dégâts de LivingEntity (5 secondes).
    public static boolean shouldDefendOwner(@Nullable Player owner, Player attacker) {
        return owner != null && owner != attacker && owner.isAlive() && !owner.isSpectator()
                && owner.getLastHurtByMob() == attacker
                && owner.tickCount - owner.getLastHurtByMobTimestamp() <= 100
                && attacker.isAlive() && !attacker.isCreative() && !attacker.isSpectator()
                && owner.level() == attacker.level() && owner.level() instanceof ServerLevel serverLevel
                && serverLevel.getServer().isPvpAllowed() && owner.canHarmPlayer(attacker);
    }

    // Un joueur suit le circuit de mort vanilla (totem, inventaire et réapparition).
    // Ne jamais le faire passer par swallowTarget, qui supprime le mob et collecte ses drops.
    public static boolean bitePlayer(Player victim, DamageSource source) {
        return !victim.isCreative() && !victim.isSpectator() && victim.isAlive()
                && victim.hurt(source, Math.max(1000.0F, victim.getMaxHealth() * 20.0F));
    }

    public static boolean canSwallowTarget(LivingEntity target) {
        if (!target.isAlive() || target.isRemoved() || target.isInvulnerable()
                || target instanceof Player || target instanceof PiranhaPlantEntity) {
            return false;
        }
        return target.getMaxHealth() <= 45.0F && target.getBbHeight() <= 2.6F && target.getBbWidth() <= 1.8F;
    }

    public void transferSwallowedLoot(List<ItemStack> drops, int xp, int chewingTicks, int biteCooldown) {
        this.swallowedDrops.clear();
        for (ItemStack drop : drops) {
            if (!drop.isEmpty()) {
                this.swallowedDrops.add(drop.copy());
            }
        }
        this.swallowedXp = Math.max(0, xp);
        this.setChewingTicks(chewingTicks);
        this.biteCooldown = Math.max(this.biteCooldown, biteCooldown);
    }

    private void performBigBiteOrSwallow(LivingEntity target) {
        if (target instanceof Player victim && level() instanceof ServerLevel level) {
            if (isValidAttackTarget(victim) && bitePlayer(victim, damageSources().mobAttack(this))) {
                finishBigBite(level, victim.position());
            }
            return;
        }
        if (canSwallowTarget(target) && this.level() instanceof ServerLevel serverLevel) {
            this.swallowTarget(serverLevel, target);
            return;
        }
        this.performMeleeBite(target, BIG_BITE_DAMAGE, 28, 0.55D, SoundEvents.RAVAGER_ROAR);
    }

    private void swallowTarget(ServerLevel serverLevel, LivingEntity target) {
        AABB searchArea = target.getBoundingBox().inflate(3.0D);
        Set<Integer> preExistingIds = new HashSet<>();
        for (Entity entity : serverLevel.getEntities(target, searchArea)) {
            preExistingIds.add(entity.getId());
        }

        Vec3 targetPos = target.position();
        target.hurt(this.damageSources().mobAttack(this), Math.max(1000.0F, target.getMaxHealth() * 20.0F));
        if (target.isAlive()) {
            target.kill();
        }

        List<ItemEntity> spawnedItems = serverLevel.getEntitiesOfClass(ItemEntity.class, searchArea);
        for (ItemEntity itemEntity : spawnedItems) {
            if (!preExistingIds.contains(itemEntity.getId()) && !itemEntity.getItem().isEmpty()) {
                this.swallowedDrops.add(itemEntity.getItem().copy());
                itemEntity.discard();
            }
        }

        int capturedXp = 0;
        List<ExperienceOrb> spawnedOrbs = serverLevel.getEntitiesOfClass(ExperienceOrb.class, searchArea);
        for (ExperienceOrb orb : spawnedOrbs) {
            if (!preExistingIds.contains(orb.getId())) {
                capturedXp += orb.getValue();
                orb.discard();
            }
        }
        if (capturedXp <= 0) {
            capturedXp = target instanceof Enemy ? 5 : 3;
        }
        this.swallowedXp += capturedXp;

        if (!target.isRemoved()) {
            target.discard();
        }

        finishBigBite(serverLevel, targetPos);
    }

    private void finishBigBite(ServerLevel serverLevel, Vec3 targetPos) {
        serverLevel.sendParticles(ParticleTypes.CLOUD, targetPos.x, targetPos.y + 0.6D, targetPos.z, 10, 0.35D, 0.35D, 0.35D, 0.03D);
        this.level().playSound(null, this.blockPosition(), SoundEvents.GENERIC_EAT, SoundSource.NEUTRAL, 1.0F, 0.75F);

        this.setChewingTicks(BIG_CHEWING_DURATION_TICKS);
        this.biteCooldown = BIG_CHEWING_DURATION_TICKS + 12;
        this.biteAnimTicks = BITE_ANIM_DURATION_TICKS;
        this.setPiranhaState(STATE_BITING);
        this.triggerAnim(PIRANHA_ACTION_CONTROLLER, "bite");
    }

    private void spitSwallowedLoot() {
        if (!(this.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        Vec3 mouthPos = this.getMouthPosition();
        Vec3 forward = Vec3.directionFromRotation(0.0F, this.getYRot()).normalize();

        for (ItemStack drop : this.swallowedDrops) {
            if (drop.isEmpty()) {
                continue;
            }
            ItemEntity spitItem = new ItemEntity(serverLevel, mouthPos.x, mouthPos.y, mouthPos.z, drop.copy());
            spitItem.setDeltaMovement(
                    forward.x * 0.34D + (this.random.nextDouble() - 0.5D) * 0.1D,
                    0.22D,
                    forward.z * 0.34D + (this.random.nextDouble() - 0.5D) * 0.1D
            );
            spitItem.setPickUpDelay(10);
            serverLevel.addFreshEntity(spitItem);
        }
        this.swallowedDrops.clear();

        if (this.swallowedXp > 0) {
            ExperienceOrb.award(serverLevel, mouthPos.add(forward.scale(0.5D)), this.swallowedXp);
            this.swallowedXp = 0;
        }

        this.level().playSound(null, this.blockPosition(), SoundEvents.LLAMA_SPIT, SoundSource.NEUTRAL, 1.0F, 0.8F);
        serverLevel.sendParticles(ParticleTypes.POOF, mouthPos.x, mouthPos.y, mouthPos.z, 8, 0.2D, 0.2D, 0.2D, 0.04D);
        this.biteAnimTicks = BITE_ANIM_DURATION_TICKS;
        this.triggerAnim(PIRANHA_ACTION_CONTROLLER, "bite");
    }

    private void performFireShoot(LivingEntity target) {
        Vec3 spawnPos = this.getSafeProjectileSpawnPos(target);
        Vec3 dir = this.computeAimDirectionFrom(spawnPos, target);
        FireballProjectileEntity fireball = new FireballProjectileEntity(this.level(), this);
        fireball.setPos(spawnPos.x, spawnPos.y, spawnPos.z);
        fireball.launchFrom(this, dir, 0.72F);
        this.level().addFreshEntity(fireball);

        this.level().playSound(null, this.blockPosition(), ModSounds.getFireballShootSound(), SoundSource.NEUTRAL, 0.85F, 1.0F + this.random.nextFloat() * 0.12F);
    }

    private void performIceShoot(LivingEntity target) {
        Vec3 spawnPos = this.getSafeProjectileSpawnPos(target);
        Vec3 dir = this.computeAimDirectionFrom(spawnPos, target);
        IceballProjectileEntity iceball = new IceballProjectileEntity(this.level(), this);
        iceball.setPos(spawnPos.x, spawnPos.y, spawnPos.z);
        iceball.launchFrom(this, dir, 0.72F);
        this.level().addFreshEntity(iceball);

        this.level().playSound(null, this.blockPosition(), ModSounds.getIceballShootSound(), SoundSource.NEUTRAL, 0.85F, 1.0F + this.random.nextFloat() * 0.12F);
    }

    private void performPtooieShoot(LivingEntity target) {
        Vec3 spawnPos = this.getSafeProjectileSpawnPos(target);
        Vec3 dir = this.computeAimDirectionFrom(spawnPos, target);
        SpikeBallProjectileEntity spikeBall = new SpikeBallProjectileEntity(this.level(), this);
        spikeBall.setPos(spawnPos.x, spawnPos.y, spawnPos.z);
        spikeBall.launchAlongDirection(this, dir);
        this.level().addFreshEntity(spikeBall);

        this.setHasSpikeBall(false);
        this.spikeReloadTicks = 22;
        this.level().playSound(null, this.blockPosition(), SoundEvents.PUFFER_FISH_BLOW_OUT, SoundSource.NEUTRAL, 0.9F, 0.95F);
    }

    private void startPutridInhale(LivingEntity target) {
        this.lookAtEntitySmooth(target, 35.0F);
        this.setInhaleTicks(PUTRID_INHALE_DURATION_TICKS);
        this.biteCooldown = 75;
        this.setPiranhaState(STATE_IDLE);
        this.level().playSound(null, this.blockPosition(), SoundEvents.PUFFER_FISH_BLOW_OUT, SoundSource.NEUTRAL, 0.75F, 0.65F);
    }

    private void releasePutridPoisonCloud(@Nullable LivingEntity target) {
        Vec3 spawnPos = this.getSafeProjectileSpawnPos(target);
        Vec3 forward = target != null
                ? target.position().subtract(this.position())
                : Vec3.directionFromRotation(0.0F, this.getYRot());
        double horizLen = Math.sqrt(forward.x * forward.x + forward.z * forward.z);
        Vec3 dir = horizLen > 1.0E-4D
                ? new Vec3(forward.x / horizLen, 0.0D, forward.z / horizLen)
                : Vec3.directionFromRotation(0.0F, this.getYRot()).normalize();

        PiranhaPoisonCloudEntity cloud = new PiranhaPoisonCloudEntity(this.level(), this);
        cloud.setPos(spawnPos.x, Math.max(this.getY() + 0.15D, spawnPos.y - 0.15D), spawnPos.z);
        cloud.launchToward(dir);
        this.level().addFreshEntity(cloud);

        this.level().playSound(null, this.blockPosition(), SoundEvents.LLAMA_SPIT, SoundSource.NEUTRAL, 0.85F, 0.7F);
        if (this.level() instanceof ServerLevel serverLevel) {
            serverLevel.sendParticles(ParticleTypes.SNEEZE, spawnPos.x, spawnPos.y, spawnPos.z, 8, 0.2D, 0.2D, 0.2D, 0.04D);
        }
    }

    private void performInkySpit(LivingEntity target) {
        Vec3 spawnPos = this.getSafeProjectileSpawnPos(target);
        Vec3 targetCenter = target.getBoundingBox().getCenter();
        AABB splashBox = target.getBoundingBox().inflate(2.0D);
        List<LivingEntity> victims = this.level().getEntitiesOfClass(
                LivingEntity.class,
                splashBox,
                this::isValidAttackTarget
        );
        if (!victims.contains(target) && this.isValidAttackTarget(target)) {
            victims.add(target);
        }
        for (LivingEntity victim : victims) {
            victim.hurt(this.damageSources().mobAttack(this), INKY_SPIT_DAMAGE);
            victim.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 100, 0, false, true));
            victim.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 100, 0, false, true));
            victim.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 100, 1, false, true));
        }

        if (this.level() instanceof ServerLevel serverLevel) {
            for (int i = 1; i <= 8; i++) {
                double t = i / 8.0D;
                Vec3 pt = spawnPos.lerp(targetCenter, t);
                serverLevel.sendParticles(ParticleTypes.SQUID_INK, pt.x, pt.y, pt.z, 3, 0.18D, 0.18D, 0.18D, 0.02D);
            }
            serverLevel.sendParticles(ParticleTypes.SQUID_INK, targetCenter.x, targetCenter.y, targetCenter.z, 18, 0.55D, 0.45D, 0.55D, 0.05D);
        }

        this.level().playSound(null, this.blockPosition(), SoundEvents.SQUID_SQUIRT, SoundSource.NEUTRAL, 0.95F, 0.95F);
    }

    public record CoinGobbleResult(@Nullable Vec3 focusCoinPos, boolean gobbled) {
    }

    private boolean tryGobbleCoinsWhenTamed(EvolutionType evo, boolean allowOrientation) {
        if (!this.isTamed() || this.getOwnerUUID() == null || !(this.level() instanceof ServerLevel serverLevel)) {
            return false;
        }
        if (((this.tickCount + this.getId()) & 3) != 0) {
            return false;
        }
        ServerPlayer owner = serverLevel.getServer().getPlayerList().getPlayer(this.getOwnerUUID());
        if (owner == null || !owner.isAlive() || owner.serverLevel() != serverLevel) {
            return false;
        }
        double searchRange = evo == EvolutionType.BIG ? 7.5D : 5.5D;
        double gobbleRange = evo == EvolutionType.BIG ? 2.6D : 1.75D;
        CoinGobbleResult res = tryGobbleNearbyCoins(
                serverLevel,
                this.position(),
                this.getMouthPosition(),
                searchRange,
                gobbleRange,
                owner
        );
        if (res.gobbled()) {
            this.awakeGraceTicks = Math.max(this.awakeGraceTicks, 40);
            this.biteAnimTicks = BITE_ANIM_DURATION_TICKS;
            this.setPiranhaState(STATE_BITING);
            this.triggerAnim(PIRANHA_ACTION_CONTROLLER, "bite");
        }
        if (allowOrientation && res.focusCoinPos() != null) {
            this.awakeGraceTicks = Math.max(this.awakeGraceTicks, 40);
            this.lookAtPosSmooth(res.focusCoinPos(), 42.0F);
            if (!res.gobbled()) {
                this.setPiranhaState(this.biteAnimTicks > 0 ? STATE_BITING : STATE_IDLE);
            }
            return true;
        }
        return false;
    }

    /**
     * Attire puis gobe les pièces Mario au sol autour d'une Plante Piranha (toute évolution, au sol ou en pot)
     * et crédite directement leur valeur au joueur bénéficiaire.
     */
    public static CoinGobbleResult tryGobbleNearbyCoins(
            ServerLevel serverLevel,
            Vec3 originPos,
            Vec3 mouthPos,
            double searchRange,
            double gobbleRange,
            @Nullable ServerPlayer recipient
    ) {
        if (recipient == null || !recipient.isAlive()) {
            return new CoinGobbleResult(null, false);
        }
        AABB box = new AABB(originPos, originPos).inflate(searchRange, 3.5D, searchRange);
        List<ItemEntity> coinEntities = serverLevel.getEntitiesOfClass(
                ItemEntity.class,
                box,
                item -> item.isAlive()
                        && !item.isRemoved()
                        && item.tickCount >= 6
                        && !item.getItem().isEmpty()
                        && item.getItem().getItem() instanceof MarioCoinItem
        );
        if (coinEntities.isEmpty()) {
            return new CoinGobbleResult(null, false);
        }

        double searchRangeSq = searchRange * searchRange;
        double gobbleRangeSq = gobbleRange * gobbleRange;
        Vec3 closestCoinPos = null;
        double closestDistSq = Double.MAX_VALUE;
        int freshCoinValue = 0;
        int playerDroppedCoinValue = 0;

        for (ItemEntity coinEntity : coinEntities) {
            Vec3 coinPos = coinEntity.position();
            double distOriginSq = originPos.distanceToSqr(coinPos);
            double distMouthSq = mouthPos.distanceToSqr(coinPos);
            double minDistSq = Math.min(distOriginSq, distMouthSq);
            if (minDistSq > searchRangeSq) {
                continue;
            }
            if (minDistSq < closestDistSq) {
                closestDistSq = minDistSq;
                closestCoinPos = coinPos;
            }

            if (distMouthSq <= gobbleRangeSq || distOriginSq <= (gobbleRange * 0.85D) * (gobbleRange * 0.85D)) {
                ItemStack stack = coinEntity.getItem();
                if (stack.getItem() instanceof MarioCoinItem coinItem) {
                    int count = stack.getCount();
                    int value = Math.max(1, count * coinItem.getCoinValue());
                    if (MarioCoinData.isPlayerDroppedCoin(coinEntity)) {
                        playerDroppedCoinValue += value;
                    } else {
                        freshCoinValue += value;
                    }
                    recipient.awardStat(Stats.ITEM_PICKED_UP.get(coinItem), count);
                    coinEntity.discard();
                }
            } else {
                Vec3 toMouth = mouthPos.subtract(coinPos);
                if (toMouth.lengthSqr() > 1.0E-4D) {
                    Vec3 pullVel = toMouth.normalize().scale(0.34D);
                    coinEntity.setDeltaMovement(coinEntity.getDeltaMovement().scale(0.45D).add(pullVel));
                    coinEntity.hasImpulse = true;
                }
            }
        }

        boolean gobbled = (freshCoinValue + playerDroppedCoinValue) > 0;
        if (gobbled) {
            if (freshCoinValue > 0) {
                MarioCoinData.addCoins(recipient, freshCoinValue, true);
            }
            if (playerDroppedCoinValue > 0) {
                MarioCoinData.addCoins(recipient, playerDroppedCoinValue, false);
            }
            serverLevel.sendParticles(ParticleTypes.CRIT, mouthPos.x, mouthPos.y, mouthPos.z, 6, 0.2D, 0.15D, 0.2D, 0.06D);
            serverLevel.sendParticles(ParticleTypes.HAPPY_VILLAGER, mouthPos.x, mouthPos.y + 0.1D, mouthPos.z, 4, 0.2D, 0.15D, 0.2D, 0.02D);
            serverLevel.playSound(null, mouthPos.x, mouthPos.y, mouthPos.z, SoundEvents.GENERIC_EAT, SoundSource.NEUTRAL, 0.55F, 1.35F);

            SoundEvent coinSound = ModSounds.getOrNull("item.coin.pickup");
            if (coinSound == null) {
                coinSound = SoundEvents.EXPERIENCE_ORB_PICKUP;
            }
            serverLevel.playSound(null, mouthPos.x, mouthPos.y, mouthPos.z, coinSound, SoundSource.PLAYERS, 0.45F, 1.05F);
            if (recipient.serverLevel() == serverLevel && recipient.distanceToSqr(mouthPos) > 16.0D) {
                recipient.playNotifySound(coinSound, SoundSource.PLAYERS, 0.40F, 1.05F);
            }
        }

        return new CoinGobbleResult(closestCoinPos, gobbled);
    }

    private void lookAtEntitySmooth(Entity target, float maxTurnDeg) {
        this.lookAtPosSmooth(new Vec3(target.getX(), target.getY() + target.getEyeHeight() * 0.6D, target.getZ()), maxTurnDeg);
    }

    private void lookAtPosSmooth(Vec3 targetPos, float maxTurnDeg) {
        double dx = targetPos.x - this.getX();
        double dz = targetPos.z - this.getZ();
        double dy = targetPos.y - (this.getY() + this.getEyeHeight() * 0.7D);
        double horiz = Math.sqrt(dx * dx + dz * dz);
        float targetYaw = (float) (Mth.atan2(dz, dx) * (180.0D / Math.PI)) - 90.0F;
        float targetPitch = (float) -(Mth.atan2(dy, horiz) * (180.0D / Math.PI));

        float nextYaw = Mth.approachDegrees(this.getYRot(), targetYaw, maxTurnDeg);
        float nextPitch = Mth.clamp(Mth.approachDegrees(this.getXRot(), targetPitch, maxTurnDeg), -55.0F, 55.0F);
        this.setYRot(nextYaw);
        this.setYBodyRot(nextYaw);
        this.setYHeadRot(nextYaw);
        this.setXRot(nextPitch);
    }

    @Override
    public void addAdditionalSaveData(CompoundTag compound) {
        super.addAdditionalSaveData(compound);
        compound.putBoolean("PiranhaTamed", this.isTamed());
        UUID owner = this.getOwnerUUID();
        if (owner != null) {
            compound.putUUID("OwnerUUID", owner);
        }
        compound.putInt("PiranhaState", this.getPiranhaState());
        compound.putString("PiranhaEvolution", this.getEvolutionType().getId());
        BlockPos anchor = this.getAnchorPos();
        if (this.hasAnchorPos()) {
            compound.putBoolean("PiranhaHasAnchor", true);
            compound.putInt("PiranhaAnchorX", anchor.getX());
            compound.putInt("PiranhaAnchorY", anchor.getY());
            compound.putInt("PiranhaAnchorZ", anchor.getZ());
        } else {
            compound.putBoolean("PiranhaHasAnchor", false);
        }
        compound.putBoolean("PiranhaInPot", this.isPlantedInPot());
        compound.putInt("PiranhaSingingTicks", this.singingTicks);
        compound.putInt("PiranhaBiteCooldown", this.biteCooldown);
        compound.putInt("PiranhaAwakeGraceTicks", this.awakeGraceTicks);
        compound.putInt("PiranhaChewingTicks", this.getChewingTicks());
        compound.putInt("PiranhaInhaleTicks", this.getInhaleTicks());
        compound.putBoolean("PiranhaHasSpikeBall", this.hasSpikeBall());
        compound.putInt("PiranhaSpikeReloadTicks", this.spikeReloadTicks);
        compound.putString("PlantOrder",order.key());
        compound.putInt("PlantBond",bond);
        compound.putInt("PiranhaSwallowedXp", this.swallowedXp);
        compound.putInt("PiranhaPortableStamina", this.portableStamina);
        if (!this.swallowedDrops.isEmpty()) {
            ListTag dropsTag = new ListTag();
            for (ItemStack drop : this.swallowedDrops) {
                if (!drop.isEmpty()) {
                    dropsTag.add(drop.save(new CompoundTag()));
                }
            }
            compound.put("PiranhaSwallowedDrops", dropsTag);
        }
    }

    @Override
    public void readAdditionalSaveData(CompoundTag compound) {
        super.readAdditionalSaveData(compound);
        if (compound.contains("PiranhaEvolution")) {
            this.setEvolutionType(EvolutionType.fromId(compound.getString("PiranhaEvolution")));
        }
        if (compound.contains("PiranhaTamed")) {
            this.setTamed(compound.getBoolean("PiranhaTamed"));
        }
        if (compound.hasUUID("OwnerUUID")) {
            this.setOwnerUUID(compound.getUUID("OwnerUUID"));
        } else {
            this.setOwnerUUID(null);
        }
        if (compound.contains("PiranhaState")) {
            this.setPiranhaState(compound.getInt("PiranhaState"));
        }
        if (compound.getBoolean("PiranhaHasAnchor")) {
            this.setAnchorPos(new BlockPos(
                    compound.getInt("PiranhaAnchorX"),
                    compound.getInt("PiranhaAnchorY"),
                    compound.getInt("PiranhaAnchorZ")
            ));
        } else {
            this.setAnchorPos(null);
        }
        if (compound.contains("PiranhaInPot")) {
            this.setPlantedInPot(compound.getBoolean("PiranhaInPot"));
        }
        if (compound.contains("PiranhaSingingTicks")) {
            this.singingTicks = compound.getInt("PiranhaSingingTicks");
        }
        if (compound.contains("PiranhaBiteCooldown")) {
            this.biteCooldown = compound.getInt("PiranhaBiteCooldown");
        }
        if (compound.contains("PiranhaAwakeGraceTicks")) {
            this.awakeGraceTicks = compound.getInt("PiranhaAwakeGraceTicks");
        }
        this.setChewingTicks(compound.getInt("PiranhaChewingTicks"));
        this.setInhaleTicks(compound.getInt("PiranhaInhaleTicks"));
        if (compound.contains("PiranhaHasSpikeBall")) {
            this.setHasSpikeBall(compound.getBoolean("PiranhaHasSpikeBall"));
        }
        this.spikeReloadTicks = compound.getInt("PiranhaSpikeReloadTicks");
        order = PlantOrders.read(compound.getString("PlantOrder"));
        bond = Mth.clamp(compound.getInt("PlantBond"),0,10);
        this.swallowedXp = compound.getInt("PiranhaSwallowedXp");
        if (compound.contains("PiranhaPortableStamina")) {
            this.setPortableStamina(compound.getInt("PiranhaPortableStamina"));
        }
        this.swallowedDrops.clear();
        if (compound.contains("PiranhaSwallowedDrops", Tag.TAG_LIST)) {
            ListTag dropsTag = compound.getList("PiranhaSwallowedDrops", Tag.TAG_COMPOUND);
            for (int i = 0; i < dropsTag.size(); i++) {
                ItemStack stack = ItemStack.of(dropsTag.getCompound(i));
                if (!stack.isEmpty()) {
                    this.swallowedDrops.add(stack);
                }
            }
        }
        this.applyEvolutionStats(false);
        if (compound.contains("Health", Tag.TAG_ANY_NUMERIC)) {
            this.setHealth(Math.min(this.getMaxHealth(), compound.getFloat("Health")));
        }
    }
}
