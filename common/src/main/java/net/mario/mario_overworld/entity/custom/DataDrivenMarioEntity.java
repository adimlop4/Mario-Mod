package net.mario.mario_overworld.entity.custom;

import dev.architectury.utils.Env;
import dev.architectury.utils.EnvExecutor;
import net.mario.mario_overworld.data.MobDefinition;
import net.mario.mario_overworld.entity.base.BaseMarioGeoEntity;
import net.mario.mario_overworld.entity.projectile.KoopaShellEntity;
import net.mario.mario_overworld.powerup.MarioPowerUpManager;
import net.mario.mario_overworld.registry.ModItems;
import net.mario.mario_overworld.registry.ModSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.animal.SnowGolem;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.gameevent.DynamicGameEventListener;
import net.minecraft.world.level.gameevent.EntityPositionSource;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.gameevent.GameEventListener;
import net.minecraft.world.level.gameevent.PositionSource;
import net.minecraft.world.level.pathfinder.BlockPathTypes;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.core.object.PlayState;

import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;

/**
 * Entité universelle pilotée à 100 % par le fichier JSON assets/mario_overworld/mobs.json.
 */
public class DataDrivenMarioEntity extends BaseMarioGeoEntity {
    private static final EntityDataAccessor<Boolean> DATA_IS_SHY =
            SynchedEntityData.defineId(DataDrivenMarioEntity.class, EntityDataSerializers.BOOLEAN);
    static final EntityDataAccessor<Boolean> DATA_IS_CHASING =
            SynchedEntityData.defineId(DataDrivenMarioEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_IN_SHELL =
            SynchedEntityData.defineId(DataDrivenMarioEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_SHELL_SPINNING =
            SynchedEntityData.defineId(DataDrivenMarioEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_IS_CRUSHED =
            SynchedEntityData.defineId(DataDrivenMarioEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Float> DATA_SCALE =
            SynchedEntityData.defineId(DataDrivenMarioEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> DATA_ALERT_STATE =
            SynchedEntityData.defineId(DataDrivenMarioEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_ALERT_TICKS =
            SynchedEntityData.defineId(DataDrivenMarioEntity.class, EntityDataSerializers.INT);
    static final EntityDataAccessor<Integer> DATA_OBSERVED_PLAYER_ID =
            SynchedEntityData.defineId(DataDrivenMarioEntity.class, EntityDataSerializers.INT);
    static final EntityDataAccessor<BlockPos> DATA_OBSERVED_BLOCK_POS =
            SynchedEntityData.defineId(DataDrivenMarioEntity.class, EntityDataSerializers.BLOCK_POS);
    private static final EntityDataAccessor<String> DATA_MOB_POWERUP =
            SynchedEntityData.defineId(DataDrivenMarioEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Boolean> DATA_IS_QUIRK =
            SynchedEntityData.defineId(DataDrivenMarioEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> DATA_GOOMBA_STATE =
            SynchedEntityData.defineId(DataDrivenMarioEntity.class, EntityDataSerializers.INT);

    public static final int ALERT_NONE = 0;
    public static final int ALERT_QUESTION = 1;
    public static final int ALERT_EXCLAMATION = 2;

    // États détaillés du Goomba (synchronisés avec DATA_ALERT_STATE / DATA_IS_CHASING)
    public static final int GOOMBA_STATE_IDLE = 0;
    public static final int GOOMBA_STATE_SUSPICIOUS = 1;
    public static final int GOOMBA_STATE_ALERTED = 2;
    public static final int GOOMBA_STATE_SEARCHING = 3;
    public static final int GOOMBA_STATE_PANIC = 4;
    public static final int GOOMBA_STATE_STUNNED = 5;
    public static final int GOOMBA_STATE_FACEPLANT = 6;
    public static final int GOOMBA_STATE_SLEEPING = 7;

    /** Durée du "?" laissant le temps de s'arrêter (~1.5s) puis d'avancer (~2.0s) vers le point suspecté. */
    public static final int QUESTION_DURATION_TICKS = 70;
    /** Temps d'arrêt initial pendant "?" (1.5s = 30 ticks) avant d'avancer vers le lieu où il croit voir la cible. */
    public static final int QUESTION_PAUSE_TICKS = 30;
    public static final int EXCLAMATION_DURATION_TICKS = 22;
    /** Durée de l'animation "surprised" au déclenchement du "!" (0.5s = 10 ticks). */
    public static final int SURPRISED_DURATION_TICKS = 10;

    /**
     * Hauteur maximale d'une pile de Goombas lors du spawn naturel initial (les piles formées dynamiquement en jeu n'ont pas de limite !).
     */
    public static final int MAX_GOOMBA_TOWER_HEIGHT = 4;
    static final int MAX_TOWER_TRAVERSAL = 256;
    /** Dénivelé maximal sûr (1 à 3 blocs = 0 dégât de chute) qu'un Goomba peut descendre sans danger. */
    public static final double SAFE_GOOMBA_DROP_HEIGHT = 3.25D;

    // État commun aux comportements des espèces. Les clés synchronisées et NBT restent ici.
    final MobDefinition definition;
    int goombaStateTicks = 0;
    int goombaTacklingTicks = 0;
    int stompComboPitchStep = 0;
    int stompComboResetTicks = 0;
    private int stompCooldown = 0;
    private int crushedTicks = 0;
    int goombaAlertHopTicks = 0;
    int suspiciousTargetId = -1;
    int questionCooldown = 0;
    int unconfirmedSuspectId = -1;
    int unconfirmedSuspectCooldown = 0;
    private int questionSoundCooldown = 0;
    int ambientQuirkCooldown = 3000;
    int ambientQuirkActiveTicks = 0;
    private int quirkDurationTicks = 0;
    Vec3 lastKnownTargetPos = null;
    int targetInvestigateTicks = 0;
    int towerObserverSightTicks = 0;
    int unseenCombatTicks = 0;
    int stackJumpTicks = 0;
    boolean towerEngagedInCombat = false;
    int dismountHopTicks = 0;
    int ledgeAssaultTicks = 0;
    boolean towerDismountFallImmune = false;
    boolean towerDismountWasInAir = false;
    int descendingTowerTicks = 0;
    // Gestion de l'installation et de la stabilisation au sommet d'une tour :
    // Un seul Goomba monte à la fois, avec une montée ultra-rapide (~1 Goomba/sec) et un délai d'installation court !
    public static final int TOWER_SETTLE_DURATION_TICKS = 5;
    int towerTopSettlingTicks = 0;
    private int contactDamageCooldown = 0;
    int patrolTurnCooldown = 0;
    private boolean scaleInitialized = false;
    boolean packSpawnChecked = false;
    private boolean existedAtNight = false;

    // Tour d'observation post-perte d'agro (vigie) :
    int postChaseLookoutTicks = 0;
    Vec3 postChaseLookoutPos = null;

    public boolean isInShell() {
        return this.entityData.get(DATA_IN_SHELL);
    }

    public boolean isTowerTop() {
        return this.isInGoombaTower() && this.getPassengers().isEmpty();
    }
    private boolean hasGhostAggro = false;
    private int aggroSoundCooldown = 0;
    private int watchedTicks = 0;
    private int vanishAfterWatchedTicks = 0;
    private float hostileDetectionRange = 12.0F;
    private double wanderHeadingRad = 0.0D;
    private int wanderChangeTimer = 0;
    private Vec3 shellVelocity = Vec3.ZERO;
    private float baseScale = 1.0F;
    private int starPowerTicks = 0;
    // Renseignements tactiques de meute partagés entre Goombas (cible repérée, coordonnées 3D, vitesse et éclaireur)
    int packIntelTargetId = -1;
    Vec3 packIntelTargetPos = null;
    Vec3 packIntelTargetVel = Vec3.ZERO;
    int packIntelTicks = 0;
    private int packIntelSpotterId = -1;
    int packBroadcastCooldown = 0;
    private static final UUID MOB_POWERUP_HEALTH_UUID = UUID.fromString("e3f1a6b8-23a1-4b22-a1a7-71c895b42e11");
    // Mémoire de riposte persistante (ex: contre une Plante Piranha tourelle, un Loup, un Squelette, etc.)
    private int retaliationTargetId = -1;
    private int retaliationTicks = 0;
    private int lastExclamationTargetId = -1;
    private int lastExclamationCooldownTicks = 0;
    // Détection auditive Minecraft (GameEvent) & avancée post-"?" vers la source
    int suspiciousPauseTicks = 0;
    int suspiciousAdvanceTicks = 0;
    int suspiciousAdvancedSteps = 0;
    boolean suspiciousFromSound = false;
    boolean wokeFromSleepToAttack = false;
    @Nullable
    Vec3 suspiciousSoundPos = null;
    private final DynamicGameEventListener<MarioSoundEventListener> marioSoundListener =
            new DynamicGameEventListener<>(new MarioSoundEventListener());

    public DataDrivenMarioEntity(EntityType<? extends PathfinderMob> entityType, Level level, MobDefinition definition) {
        super(entityType, level);
        this.definition = definition;
        this.setMaxUpStep(1.06F);
        if (this.getNavigation() instanceof GroundPathNavigation groundNav) {
            groundNav.setCanOpenDoors(false);
            groundNav.setCanPassDoors(true);
            groundNav.setCanFloat(true);
        }
        this.setPathfindingMalus(BlockPathTypes.WATER, -1.0F);
        this.setPathfindingMalus(BlockPathTypes.LAVA, -1.0F);
        this.setPathfindingMalus(BlockPathTypes.DANGER_FIRE, -1.0F);
        this.setPathfindingMalus(BlockPathTypes.DAMAGE_FIRE, -1.0F);
        this.setPathfindingMalus(BlockPathTypes.DAMAGE_OTHER, -1.0F);
        this.setPathfindingMalus(BlockPathTypes.DANGER_OTHER, 8.0F);
        this.setPathfindingMalus(BlockPathTypes.DANGER_POWDER_SNOW, -1.0F);
        this.setupGoalsFromDefinition();
    }

    protected void spawnNaturalGroup(ServerLevelAccessor level) {
        trySpawnPackCompanions(level);
    }

    // Points d'extension pour les espèces qui coordonnent leurs déplacements.
    protected boolean usesCustomPursuit() { return false; }

    protected boolean isPackAlly(Entity entity) { return false; }

    protected boolean canReactToAlert() { return true; }

    protected int alertHopDuration() { return 0; }

    protected void wakeOnThreat() {}

    protected void onSuspicion() {}

    protected void onTargetAlert() {}

    protected void onAlertCleared() {}

    protected boolean isWithinScanRange(LivingEntity target) {
        return true;
    }

    protected boolean canInvestigatePosition(double dx, double dz) {
        return true;
    }

    protected boolean isUnreachable(LivingEntity target) {
        return false;
    }

    public boolean hasTowerCeilingClearance(double upwardOffset) {
        return true;
    }

    protected boolean tryAllyCollision(DataDrivenMarioEntity other) {
        return false;
    }

    protected void preventUnsafeDrop() {
    }

    protected void tickTowerTimers() {
    }

    protected void resetSiegeOnHit(Entity attacker) {
    }

    protected void handleTowerDamage(DamageSource source, float amount, Entity attacker) {
    }

    protected void wakeFromSleepWithSuspicion(@Nullable LivingEntity actor, Vec3 sourcePos) {
    }

    protected boolean canRoam() {
        return true;
    }

    protected void tickSpeciesBehavior() {
        if (usesProgressiveSoundAndSightAI()) tickHostileNonGoombaBehavior();
    }

    protected void reactToAttacker(LivingEntity attacker, boolean alreadyChasing) {
        if (!isPassenger()) setTarget(attacker);
    }

    public MobDefinition getDefinition() {
        return this.definition;
    }

    public String getMobId() {
        return this.definition != null && this.definition.id != null ? this.definition.id : "";
    }

    public int getDynamicLightLevel() {
        if (this.definition == null) {
            return 0;
        }
        return Math.max(0, Math.min(15, this.definition.dynamic_light_level));
    }

    public static AttributeSupplier.Builder createAttributesFromDefinition(MobDefinition def) {
        MobDefinition.StatsConfig stats = def.stats != null ? def.stats : new MobDefinition.StatsConfig();
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, stats.max_health)
                .add(Attributes.MOVEMENT_SPEED, stats.movement_speed)
                .add(Attributes.ATTACK_DAMAGE, stats.attack_damage)
                .add(Attributes.ARMOR, stats.armor)
                .add(Attributes.KNOCKBACK_RESISTANCE, stats.knockback_resistance)
                .add(Attributes.FOLLOW_RANGE, stats.follow_range);
    }

    /**
     * Condition de spawn naturel du Boo dans les forêts :
     * - Toujours un spawn nocturne (jamais le jour)
     * - Apparaît fréquemment sous les arbres ou dans le brouillard en forêt la nuit !
     */
    public static boolean canBooNaturalSpawn(
            EntityType<DataDrivenMarioEntity> type,
            ServerLevelAccessor level,
            MobSpawnType spawnType,
            BlockPos pos,
            RandomSource random
    ) {
        if (level.getDifficulty() == Difficulty.PEACEFUL) {
            return false;
        }
        // Toujours un spawn nocturne !
        if (level.getLevel().isDay()) {
            return false;
        }
        // Doit être à la surface de la forêt (pas dans les grottes souterraines profondes)
        if (pos.getY() < level.getSeaLevel() - 6 || level.getBrightness(LightLayer.SKY, pos) < 4) {
            return false;
        }
        if (!Monster.isDarkEnoughToSpawn(level, pos, random)) {
            return false;
        }

        // Taux de spawn élevé la nuit en forêt, et encore plus élevé par temps de brouillard/pluie
        boolean foggyOrMisty = level.getLevel().isRaining() || level.getLevel().isThundering();
        float spawnChance = foggyOrMisty ? 0.90F : 0.75F;
        return random.nextFloat() < spawnChance;
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        this.entityData.define(DATA_IS_SHY, false);
        this.entityData.define(DATA_IS_CHASING, false);
        this.entityData.define(DATA_IN_SHELL, false);
        this.entityData.define(DATA_SHELL_SPINNING, false);
        this.entityData.define(DATA_IS_CRUSHED, false);
        this.entityData.define(DATA_SCALE, 1.0F);
        this.entityData.define(DATA_ALERT_STATE, ALERT_NONE);
        this.entityData.define(DATA_ALERT_TICKS, 0);
        this.entityData.define(DATA_OBSERVED_PLAYER_ID, -1);
        this.entityData.define(DATA_OBSERVED_BLOCK_POS, BlockPos.ZERO);
        this.entityData.define(DATA_MOB_POWERUP, "none");
        this.entityData.define(DATA_IS_QUIRK, false);
        this.entityData.define(DATA_GOOMBA_STATE, GOOMBA_STATE_IDLE);
    }

    public boolean isQuirkActive() {
        return this.entityData.get(DATA_IS_QUIRK);
    }

    public int getGoombaState() {
        return this.entityData.get(DATA_GOOMBA_STATE);
    }

    public void setGoombaState(int state) {
        this.entityData.set(DATA_GOOMBA_STATE, state);
    }

    public void setGoombaState(int state, int durationTicks) {
        this.entityData.set(DATA_GOOMBA_STATE, state);
        this.goombaStateTicks = Math.max(0, durationTicks);
    }

    public boolean isPassiveTarget(@Nullable Entity entity) {
        if (entity == null || !entity.isAlive()) {
            return false;
        }
        if (entity instanceof AbstractVillager) {
            return true;
        }
        return !(entity instanceof Player || entity instanceof Monster || entity instanceof IronGolem);
    }

    public int getObservedEntityId() {
        return this.entityData.get(DATA_OBSERVED_PLAYER_ID);
    }

    public int getObservedPlayerId() {
        return this.getObservedEntityId();
    }

    public void setObservedEntityId(int id) {
        this.entityData.set(DATA_OBSERVED_PLAYER_ID, id);
    }

    public void setObservedPlayerId(int id) {
        this.setObservedEntityId(id);
    }

    public BlockPos getObservedBlockPos() {
        return this.entityData.get(DATA_OBSERVED_BLOCK_POS);
    }

    public void setObservedBlockPos(BlockPos pos) {
        this.entityData.set(DATA_OBSERVED_BLOCK_POS, pos != null ? pos : BlockPos.ZERO);
    }

    public String getMobPowerUp() {
        return this.entityData.get(DATA_MOB_POWERUP);
    }

    public boolean hasMobPowerUp() {
        String p = this.getMobPowerUp();
        return p != null && !p.isEmpty() && !"none".equalsIgnoreCase(p);
    }

    public void setMobPowerUp(String powerUp) {
        this.entityData.set(DATA_MOB_POWERUP, powerUp != null ? powerUp : "none");
    }

    public float getBaseScale() {
        return this.baseScale > 0 ? this.baseScale : 1.0F;
    }

    public boolean isAmbientQuirkActive() {
        if (this.isInGoombaTower() && this.getTowerTopGoomba() != this) {
            return false;
        }
        return this.ambientQuirkActiveTicks > 0;
    }

    // Suivi fluide du regard (yeux et tête) côté client
    public float clientGazePupilX = 0.0F;
    public float clientGazePupilY = 0.0F;
    public float clientGazeHeadYaw = 0.0F;
    public float clientGazeHeadPitch = 0.0F;
    public int clientWanderNextTick;
    public float clientGazeConvergence;
    // Horloge locale à l'entité, partagée par les passes de rendu d'une même image.
    public double clientLastPoseTime = -1.0D;
    public float clientRetraction;
    public float clientFaceplantBlend;
    public float clientStunnedBlend;
    public float clientSleepBlend;
    public float clientInhaleSwell;
    public float clientWanderTargetHeadYaw = 0.0F;
    public float clientWanderTargetHeadPitch = 0.0F;
    public float clientWanderTargetPupilX = 0.0F;
    public float clientWanderTargetPupilY = 0.0F;

    /**
     * Détermine si une entité vivante est une cible d'attaque valide pour les mobs hostiles Mario :
     * - Joueurs en Survie / Aventure (hors Créatif / Spectateur)
     * - Villageois et Marchands ambulants (AbstractVillager)
     * - Golems de fer (IronGolem) et Golems de neige (SnowGolem)
     * - Entités ayant agressé ce mob (riposte / vengeance)
     * Exclut toujours les alliés Mario (DataDrivenMarioEntity).
     */
    public boolean isRetaliatingAgainst(@Nullable Entity entity) {
        if (!(entity instanceof LivingEntity living) || !living.isAlive()) {
            return false;
        }
        return this.getLastHurtByMob() == living
                || (this.retaliationTicks > 0 && this.retaliationTargetId == living.getId());
    }

    public void registerRetaliationTarget(LivingEntity attacker, int durationTicks) {
        if (attacker == null || !attacker.isAlive() || attacker == this) {
            return;
        }
        if (attacker instanceof Player player && (player.isCreative() || player.isSpectator())) {
            return;
        }
        if (isPackAlly(attacker)) {
            return;
        }
        this.retaliationTargetId = attacker.getId();
        this.retaliationTicks = Math.max(this.retaliationTicks, durationTicks);
        this.setLastHurtByMob(attacker);
        this.packIntelTargetId = attacker.getId();
        this.packIntelTargetPos = attacker.position();
        this.packIntelTargetVel = attacker.getDeltaMovement();
        this.packIntelTicks = Math.max(this.packIntelTicks, Math.min(durationTicks, 140));
    }

    public boolean isValidAttackTarget(@Nullable Entity entity) {
        if (entity == null || !entity.isAlive() || entity == this) {
            return false;
        }
        boolean isRetaliationTarget = this.isRetaliatingAgainst(entity);
        if (entity instanceof ToadEntity) {
            return true;
        }
        if (entity instanceof DataDrivenMarioEntity marioOther) {
            if (isPackAlly(marioOther)) {
                return false;
            }
            if (!isRetaliationTarget) {
                return false;
            }
        }
        if (entity instanceof Player player) {
            if (player.isCreative() || player.isSpectator()) {
                return false;
            }
            if (this.isPlayerMaskedFromGoomba(player)) {
                return false;
            }
        }
        if (entity instanceof LivingEntity living && isUnreachable(living)) {
            return false;
        }
        if (entity instanceof Player) {
            return true;
        }
        if (entity instanceof AbstractVillager) {
            return true;
        }
        if (entity instanceof IronGolem || entity instanceof SnowGolem) {
            return true;
        }
        if (isRetaliationTarget) {
            return true;
        }
        return false;
    }

    /**
     * Détermine si le Goomba (ou le sommet de sa tour s'il est en formation)
     * dispose d'une ligne de vue directe sans obstacle (blocs opaques) vers la cible.
     */
    public boolean hasGoombaSight(LivingEntity target) {
        if (target == null || !target.isAlive()) {
            return false;
        }
        if (this.hasLineOfSight(target)) {
            return true;
        }
        if (this.isInGoombaTower()) {
            DataDrivenMarioEntity top = this.getTowerTopGoomba();
            if (top != this && top.hasLineOfSight(target)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Calcule la portée d'audition des sons émis par le joueur en temps réel :
     * - Sneak / accroupi (Shift) : 0.0 bloc (silence absolu, inaudible même au contact).
     * - Sprint / course : 16.0 blocs (bruits de pas rapides très audibles).
     * - Saut / vol / atterrissage / action active : 12.0 blocs.
     * - Marche normale au sol : 8.0 blocs.
     * - Immobile : 0.0 bloc (silence complet).
     */
    public static double getPlayerAudibleSoundRange(Player player) {
        if (player == null || !player.isAlive() || player.isCreative() || player.isSpectator()) {
            return 0.0D;
        }
        if (player.isShiftKeyDown() || player.isCrouching()) {
            return 0.0D;
        }
        if (player.isSprinting()) {
            return 16.0D;
        }
        if (!player.onGround() || player.isUsingItem() || player.swinging) {
            return 12.0D;
        }
        if (player.getDeltaMovement().horizontalDistanceSqr() > 0.0015D) {
            return 8.0D;
        }
        return 0.0D;
    }

    /**
     * Portée sonore audible pour n'importe quelle entité vivante (Joueur, Villageois, Golem, Monstre...).
     * Prend en compte la course, le déplacement, les sauts et les bruits de pas à travers les obstacles.
     */
    public static double getTargetAudibleSoundRange(LivingEntity entity) {
        if (entity == null || !entity.isAlive()) {
            return 0.0D;
        }
        if (entity instanceof Player player) {
            return getPlayerAudibleSoundRange(player);
        }
        // Entités passives ou mobs (villageois fuyant, monstres...) :
        if (!entity.onGround() || entity.swinging) {
            return 12.0D;
        }
        if (entity.getDeltaMovement().horizontalDistanceSqr() > 0.0015D) {
            return 8.0D;
        }
        return 0.0D;
    }

    @Override
    public void setTarget(@Nullable LivingEntity target) {
        if (target != null) {
            // RÈGLE : un mob peut cibler s'il voit sa cible dans les 20m, OU s'il a reçu l'alerte/intel de la meute (jusqu'à 64m),
            // OU s'il vient d'être frappé par cette cible (HurtByTargetGoal)
            boolean hasPackIntel = this.packIntelTicks > 0 && this.packIntelTargetId == target.getId();
            boolean wasJustHurtByTarget = this.isRetaliatingAgainst(target);
            double maxDistSq = (hasPackIntel || wasJustHurtByTarget) ? 4096.0D : 400.0D;
            if (!this.isValidAttackTarget(target) || this.distanceToSqr(target) > maxDistSq) {
                super.setTarget(null);
                return;
            }
            if (!this.canPhaseThroughWalls() && !hasPackIntel && !wasJustHurtByTarget && !this.hasGoombaSight(target) && !this.entityData.get(DATA_IS_CHASING)) {
                super.setTarget(null);
                return;
            }
        }
        super.setTarget(target);
        if (target != null && this.isValidAttackTarget(target)) {
            // RÈGLE DE PRIORITÉ : dès qu'une cible est engagée, exclamation.png prime TOUJOURS sur question.png !
            if (this.getAlertState() == ALERT_QUESTION) {
                this.entityData.set(DATA_ALERT_STATE, ALERT_EXCLAMATION);
                this.entityData.set(DATA_ALERT_TICKS, EXCLAMATION_DURATION_TICKS);
            }
        }
    }

    protected void setMobTargetDirect(@Nullable LivingEntity target) {
        super.setTarget(target);
    }

    protected boolean shouldUseDataDrivenTargetMaintenance() {
        return true;
    }

    public int getAlertState() {
        return this.entityData.get(DATA_ALERT_STATE);
    }

    public int getAlertTicks() {
        return this.entityData.get(DATA_ALERT_TICKS);
    }

    public boolean isCrushed() {
        return this.entityData.get(DATA_IS_CRUSHED);
    }

    public boolean isChasing() {
        return this.entityData.get(DATA_IS_CHASING);
    }

    public float getMobScale() {
        return this.entityData.get(DATA_SCALE);
    }

    public void setMobScale(float scale) {
        float clamped = Math.max(0.1F, scale);
        this.entityData.set(DATA_SCALE, clamped);
        this.refreshDimensions();
        if (this.definition != null && this.definition.stats != null) {
            AttributeInstance speedAttr = this.getAttribute(Attributes.MOVEMENT_SPEED);
            if (speedAttr != null) {
                speedAttr.setBaseValue(this.definition.stats.movement_speed * clamped);
            }
        }
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (DATA_SCALE.equals(key)) {
            this.refreshDimensions();
        }
    }

    @Override
    public EntityDimensions getDimensions(Pose pose) {
        return super.getDimensions(pose).scale(this.getMobScale());
    }

    /**
     * Renvoie l'offset 3D physique entre les pieds de ce Goomba et son locator "locator_head_top" ([0, 16, 1.5] dans goomba.geo.json),
     * mis à l'échelle (getMobScale()) et orienté selon le yBodyRot du Goomba.
     * Note : Le collage visuel sur les animations est géré directement par chaînage de matrice dans AutoGeckoRenderer !
     */
    public Vec3 getLocatorHeadTopOffset() {
        double scale = this.getMobScale();
        if ("goomba".equalsIgnoreCase(this.getMobId())) {
            return new Vec3(0.0D, 1.0D * scale, 0.0D);
        }
        return new Vec3(0.0D, this.getBbHeight(), 0.0D);
    }

    /**
     * Vitesse de marche cible (en blocs par seconde, m/s).
     * Configurable par mob dans mobs.json ("stats.walk_speed").
     * Formule Blockbench : 1 bloc/sec = -q.anim_time*90*0.175.
     */
    public double getTargetWalkSpeed() {
        if (this.definition != null && this.definition.stats != null && this.definition.stats.walk_speed > 0.0D) {
            return this.definition.stats.walk_speed;
        }
        if ("goomba".equalsIgnoreCase(this.getMobId())) {
            return 0.5142857D; // -q.anim_time*90*0.09 -> 0.09 / 0.175 = 0.5142857 blocs/s
        }
        double base = this.definition != null && this.definition.stats != null ? this.definition.stats.movement_speed : 0.20D;
        return base * 5.0D;
    }

    /**
     * Vitesse de course / sprint rush cible (en blocs par seconde, m/s).
     * Configurable par mob dans mobs.json ("stats.run_speed").
     * Formule Blockbench : -q.anim_time*90*0.45 -> 0.45 / 0.175 = 2.5714 blocs/s.
     */
    public double getTargetRunSpeed() {
        if (this.definition != null && this.definition.stats != null && this.definition.stats.run_speed > 0.0D) {
            return this.definition.stats.run_speed;
        }
        if ("goomba".equalsIgnoreCase(this.getMobId())) {
            return 2.5714D; // 0.45 / 0.175 = 2.5714 blocs/s
        }
        double base = this.definition != null && this.definition.stats != null ? this.definition.stats.movement_speed : 0.20D;
        return base * 12.85D;
    }

    public double getGoombaDetectionRange() {
        return 20.0D;
    }

    public double getEffectiveAudibleRange(LivingEntity target) {
        return Math.max(0.0D, getTargetAudibleSoundRange(target));
    }

    private static final double VANILLA_GROUND_QUADRATIC_FACTOR = (20.0D * 0.98D) / (1.0D - 0.6D * 0.91D);
    private static final double VANILLA_GROUND_LINEAR_FACTOR = 20.0D / (1.0D - 0.6D * 0.91D);

    /**
     * Convertit une vitesse en blocs/seconde en modificateur de vitesse Navigation / MoveControl Minecraft.
     * Dans Minecraft 1.20.1, {@code Mob.setSpeed(f1)} affecte aussi {@code zza = f1} puis {@code zza *= 0.98},
     * donc pour {@code 0.98 * f1 <= 1.0} l'accélération au sol vaut {@code 0.98 * f1^2}, donnant une vitesse
     * terminale quadratique {@code 43.1718 * f1^2} blocs/sec (avec friction 0.6 * 0.91 = 0.546).
     * Retourner {@code requiredF1 / attrSpeed} garantit une échelle 1:1 exacte avec Blockbench.
     */
    public double getNavigationSpeedModifier(double targetBlocksPerSec) {
        if (targetBlocksPerSec <= 0.0D) {
            return 0.0D;
        }
        double desiredBps = targetBlocksPerSec * Math.max(0.1D, this.getMobScale());
        double quadraticCapBps = VANILLA_GROUND_QUADRATIC_FACTOR / (0.98D * 0.98D);
        double requiredF1 = desiredBps <= quadraticCapBps
                ? Math.sqrt(desiredBps / VANILLA_GROUND_QUADRATIC_FACTOR)
                : desiredBps / VANILLA_GROUND_LINEAR_FACTOR;

        double attrSpeed = this.getAttributeValue(Attributes.MOVEMENT_SPEED);
        if (attrSpeed <= 0.0001D) {
            attrSpeed = this.definition != null && this.definition.stats != null
                    ? this.definition.stats.movement_speed
                    : 0.20D;
        }
        if (attrSpeed <= 0.0001D) {
            return 1.0D;
        }
        return requiredF1 / attrSpeed;
    }

    @Override
    public int getMaxFallDistance() {
        return 3;
    }

    /**
     * Renvoie l'offset 3D cumulé entre les pieds du Goomba du bas et le "locator_head_top" du Goomba tout en haut de la tour.
     */
    public Vec3 getTowerTopLocatorOffset() {
        DataDrivenMarioEntity current = this.getTowerBottomGoomba();
        Vec3 totalOffset = current.getLocatorHeadTopOffset();
        int safety = 0;
        while (!current.getPassengers().isEmpty()
                && current.getPassengers().get(0) instanceof DataDrivenMarioEntity passengerGoomba
                && safety++ < MAX_TOWER_TRAVERSAL) {
            totalOffset = totalOffset.add(passengerGoomba.getLocatorHeadTopOffset());
            current = passengerGoomba;
        }
        return totalOffset;
    }

    /**
     * Renvoie la position 3D exacte des yeux de ce Goomba dans le monde (avec interpolation partialTick).
     * Si le Goomba est passager dans une tour, la position réelle est calculée en empilant
     * les offsets des locators depuis la base au sol jusqu'à cet étage précis.
     */
    public Vec3 getEyeWorldPos(float partialTick) {
        float scale = Math.max(0.2F, this.getMobScale());
        if (this.isPassenger()) {
            double accumulatedY = 0.0D;
            Entity v = this.getVehicle();
            int safety = 0;
            while (v instanceof DataDrivenMarioEntity vGoomba && safety++ < MAX_TOWER_TRAVERSAL) {
                accumulatedY += 1.0D * Math.max(0.2D, vGoomba.getMobScale());
                if (vGoomba.isPassenger()) {
                    v = vGoomba.getVehicle();
                } else {
                    break;
                }
            }
            if (v instanceof DataDrivenMarioEntity bottom) {
                double bx = Mth.lerp(partialTick, bottom.xo, bottom.getX());
                double by = Mth.lerp(partialTick, bottom.yo, bottom.getY());
                double bz = Mth.lerp(partialTick, bottom.zo, bottom.getZ());
                return new Vec3(bx, by + accumulatedY + (0.78D * scale), bz);
            }
        }

        double gx = Mth.lerp(partialTick, this.xo, this.getX());
        double gy = Mth.lerp(partialTick, this.yo, this.getY()) + (0.78D * scale);
        double gz = Mth.lerp(partialTick, this.zo, this.getZ());
        return new Vec3(gx, gy, gz);
    }

    /**
     * Un Goomba empilé reste debout sur la tête du Goomba inférieur (ne doit jamais être considéré "assis").
     */
    public boolean shouldRiderSit() {
        return !"goomba".equalsIgnoreCase(this.getMobId());
    }

    /**
     * Positionne verticalement le passager sur la hauteur du locator "locator_head_top" (mise à l'échelle).
     */
    @Override
    public double getPassengersRidingOffset() {
        if ("goomba".equalsIgnoreCase(this.getMobId())) {
            return this.getLocatorHeadTopOffset().y;
        }
        return super.getPassengersRidingOffset();
    }

    /**
     * CRITIQUE : En Vanilla Minecraft, Mob.getControllingPassenger() renvoie le 1er passager si c'est un Mob,
     * ce qui bloque complètement le déplacement et le PathNavigation du mob porteur !
     * En renvoyant null, c'est TOUJOURS le Goomba tout en bas qui contrôle 100 % des mouvements de la tour !
     */
    @Override
    public @Nullable LivingEntity getControllingPassenger() {
        return null;
    }

    @Override
    public boolean canCollideWith(Entity other) {
        if (other instanceof DataDrivenMarioEntity otherMario) {
            if (this.dismountHopTicks > 0 || otherMario.dismountHopTicks > 0
                    || this.stackJumpTicks > 0 || otherMario.stackJumpTicks > 0
                    || this.descendingTowerTicks > 0 || otherMario.descendingTowerTicks > 0
                    || this.isInGoombaTower() || otherMario.isInGoombaTower()) {
                return false;
            }
        }
        return super.canCollideWith(other);
    }

    @Override
    protected void doPush(Entity other) {
        if (other instanceof DataDrivenMarioEntity otherMario) {
            if (this.dismountHopTicks > 0 || otherMario.dismountHopTicks > 0
                    || this.stackJumpTicks > 0 || otherMario.stackJumpTicks > 0
                    || this.descendingTowerTicks > 0 || otherMario.descendingTowerTicks > 0
                    || this.isInGoombaTower() || otherMario.isInGoombaTower()) {
                return;
            }
            if (tryAllyCollision(otherMario)) {
                return;
            }
        }
        super.doPush(other);
    }

    @Override
    public void push(Entity other) {
        if (other instanceof DataDrivenMarioEntity otherMario) {
            if (this.dismountHopTicks > 0 || otherMario.dismountHopTicks > 0
                    || this.stackJumpTicks > 0 || otherMario.stackJumpTicks > 0
                    || this.descendingTowerTicks > 0 || otherMario.descendingTowerTicks > 0
                    || this.isInGoombaTower() || otherMario.isInGoombaTower()) {
                return;
            }
            if (tryAllyCollision(otherMario)) {
                return;
            }
        }
        super.push(other);
    }

    @Override
    protected void positionRider(Entity passenger, Entity.MoveFunction callback) {
        if (passenger instanceof DataDrivenMarioEntity riderGoomba && "goomba".equalsIgnoreCase(this.getMobId())) {
            if (this.hasPassenger(passenger)) {
                Vec3 headTopOffset = this.getLocatorHeadTopOffset();
                callback.accept(
                        passenger,
                        this.getX() + headTopOffset.x,
                        this.getY() + headTopOffset.y,
                        this.getZ() + headTopOffset.z
                );
                DataDrivenMarioEntity bottom = this.getTowerBottomGoomba();
                // Tous les Goombas de la tour (base, intermédiaires et sommet) restent 100% alignés
                // avec le corps du Goomba du bas et regardent droit devant ensemble !
                riderGoomba.setYRot(bottom.getYRot());
                riderGoomba.yBodyRot = bottom.yBodyRot;
                riderGoomba.yHeadRot = bottom.yHeadRot;
                riderGoomba.yRotO = bottom.yRotO;
                riderGoomba.yBodyRotO = bottom.yBodyRotO;
                riderGoomba.yHeadRotO = bottom.yHeadRotO;
                riderGoomba.setXRot(bottom.getXRot());
                riderGoomba.xRotO = bottom.xRotO;
                riderGoomba.fallDistance = 0.0F;
            }
            return;
        }
        super.positionRider(passenger, callback);
    }

    public DataDrivenMarioEntity getTowerBottomGoomba() {
        DataDrivenMarioEntity current = this;
        int safety = 0;
        while (current.getVehicle() instanceof DataDrivenMarioEntity vehicleGoomba && safety++ < MAX_TOWER_TRAVERSAL) {
            current = vehicleGoomba;
        }
        return current;
    }

    public DataDrivenMarioEntity getTowerTopGoomba() {
        DataDrivenMarioEntity current = this;
        int safety = 0;
        while (!current.getPassengers().isEmpty()
                && current.getPassengers().get(0) instanceof DataDrivenMarioEntity passengerGoomba
                && safety++ < MAX_TOWER_TRAVERSAL) {
            current = passengerGoomba;
        }
        return current;
    }

    public int getTowerSize() {
        DataDrivenMarioEntity current = this.getTowerBottomGoomba();
        int count = 1;
        while (!current.getPassengers().isEmpty()
                && current.getPassengers().get(0) instanceof DataDrivenMarioEntity passengerGoomba
                && count < MAX_TOWER_TRAVERSAL) {
            count++;
            current = passengerGoomba;
        }
        return count;
    }

    /**
     * Calcule la hauteur totale en blocs de toute la tour de Goombas (sans limite de hauteur : 2, 10, 20+ Goombas).
     * Permet d'afficher UN SEUL sprite "?" ou "!" tout en haut de la tour considérée comme une entité unique !
     */
    public float getTowerTotalHeight() {
        DataDrivenMarioEntity current = this.getTowerBottomGoomba();
        float totalHeight = current.getBbHeight();
        int safety = 0;
        while (!current.getPassengers().isEmpty()
                && current.getPassengers().get(0) instanceof DataDrivenMarioEntity passengerGoomba
                && safety++ < MAX_TOWER_TRAVERSAL) {
            totalHeight += passengerGoomba.getBbHeight();
            current = passengerGoomba;
        }
        return totalHeight;
    }

    public boolean isGoomba() {
        return "goomba".equalsIgnoreCase(this.getMobId());
    }

    public boolean isInGoombaTower() {
        return this.isPassenger() || this.isVehicle();
    }

    @Override
    public @Nullable SpawnGroupData finalizeSpawn(
            ServerLevelAccessor level,
            DifficultyInstance difficulty,
            MobSpawnType reason,
            @Nullable SpawnGroupData spawnData,
            @Nullable CompoundTag dataTag
    ) {
        this.initRandomScaleAndTimersIfNeeded();
        // Le spawn en petit groupe ou en pile de Goombas ne s'applique QUE lors du spawn naturel !
        if (reason == MobSpawnType.NATURAL || reason == MobSpawnType.CHUNK_GENERATION) {
            spawnNaturalGroup(level);
        } else {
            this.packSpawnChecked = true;
        }
        return super.finalizeSpawn(level, difficulty, reason, spawnData, dataTag);
    }

    protected boolean shouldInitializeScaleFromDefinition() {
        return true;
    }

    protected void syncBaseScaleFromCurrent() {
        this.baseScale = this.getMobScale();
        this.scaleInitialized = true;
    }

    void initRandomScaleAndTimersIfNeeded() {
        if (this.scaleInitialized || this.level().isClientSide() || this.definition == null) {
            return;
        }
        this.scaleInitialized = true;

        if (this.shouldInitializeScaleFromDefinition()) {
            float min = this.definition.min_scale > 0 ? this.definition.min_scale : 1.0F;
            float max = this.definition.max_scale >= min ? this.definition.max_scale : min;
            if (Math.abs(max - min) > 0.001F) {
                float randomScale = min + this.random.nextFloat() * (max - min);
                this.setMobScale(randomScale);
            } else {
                this.setMobScale(min);
            }
        }
        this.baseScale = this.getMobScale();

        if (this.definition.behavior != null && this.definition.behavior.vanish_watched_max_seconds > 0) {
            int minTicks = Math.max(20, Math.round(this.definition.behavior.vanish_watched_min_seconds * 20.0F));
            int maxTicks = Math.max(minTicks, Math.round(this.definition.behavior.vanish_watched_max_seconds * 20.0F));
            this.vanishAfterWatchedTicks = minTicks + this.random.nextInt(maxTicks - minTicks + 1);
        }

        if (this.definition.behavior != null && this.definition.behavior.hostile_range_max > 0.0F) {
            float minR = Math.max(1.0F, this.definition.behavior.hostile_range_min);
            float maxR = Math.max(minR, this.definition.behavior.hostile_range_max);
            this.hostileDetectionRange = minR + this.random.nextFloat() * (maxR - minR);
        } else if (this.definition.stats != null) {
            this.hostileDetectionRange = (float) this.definition.stats.follow_range;
        }
        this.ambientQuirkCooldown = 1800 + this.random.nextInt(3000);
    }

    protected void trySpawnPackCompanions(ServerLevelAccessor level) {
        if (this.packSpawnChecked || level.isClientSide() || this.definition == null || this.definition.behavior == null) {
            return;
        }
        this.packSpawnChecked = true;

        int minPack = Math.max(1, this.definition.behavior.pack_spawn_min);
        int maxPack = Math.max(minPack, this.definition.behavior.pack_spawn_max);
        if (maxPack <= 1) {
            return;
        }

        ServerLevel serverLevel = level.getLevel();
        int totalInPack = minPack + this.random.nextInt(maxPack - minPack + 1);
        int extraToSpawn = totalInPack - 1;

        for (int i = 0; i < extraToSpawn; i++) {
            double angle = (2.0D * Math.PI * (i + 1)) / totalInPack + (this.random.nextDouble() * 0.5D - 0.25D);
            double radius = 2.5D + this.random.nextDouble() * 2.5D;
            double sx = this.getX() + Math.cos(angle) * radius;
            double sz = this.getZ() + Math.sin(angle) * radius;
            int baseY = Mth.floor(this.getY());
            BlockPos candidate = null;
            for (int dy = 2; dy >= -2; dy--) {
                BlockPos check = BlockPos.containing(sx, baseY + dy, sz);
                if (!level.getBlockState(check.below()).getCollisionShape(level, check.below()).isEmpty()
                        && level.getBlockState(check).getCollisionShape(level, check).isEmpty()
                        && level.getFluidState(check).isEmpty()) {
                    candidate = check;
                    break;
                }
            }
            if (candidate == null) {
                continue;
            }

            Entity created = this.getType().create(serverLevel);
            if (created instanceof DataDrivenMarioEntity companion) {
                companion.packSpawnChecked = true;
                companion.initRandomScaleAndTimersIfNeeded();
                companion.moveTo(candidate.getX() + 0.5D, candidate.getY(), candidate.getZ() + 0.5D, this.random.nextFloat() * 360.0F, 0.0F);
                if (level.noCollision(companion)) {
                    level.addFreshEntity(companion);
                }
            }
        }
    }

    @Override
    public void addAdditionalSaveData(CompoundTag compound) {
        super.addAdditionalSaveData(compound);
        compound.putFloat("MarioScale", this.getMobScale());
        compound.putBoolean("MarioScaleInit", this.scaleInitialized);
        compound.putBoolean("MarioPackChecked", this.packSpawnChecked);
        compound.putInt("MarioVanishTicks", this.vanishAfterWatchedTicks);
        compound.putFloat("MarioHostileRange", this.hostileDetectionRange);
        compound.putFloat("MarioBaseScale", this.baseScale);
        compound.putString("MarioMobPowerUp", this.getMobPowerUp());
        compound.putInt("MarioStarTicks", this.starPowerTicks);
        compound.putBoolean("MarioTowerDismountFallImmune", this.towerDismountFallImmune);
        compound.putInt("MarioDescendingTowerTicks", this.descendingTowerTicks);
        compound.putInt("MarioLedgeAssaultTicks", this.ledgeAssaultTicks);
        compound.putInt("MarioTowerTopSettlingTicks", this.towerTopSettlingTicks);
        compound.putInt("MarioTargetInvestigateTicks", this.targetInvestigateTicks);
        compound.putInt("MarioGoombaState", this.getGoombaState());
        compound.putInt("MarioGoombaStateTicks", this.goombaStateTicks);
        compound.putBoolean("MarioInShell", this.entityData.get(DATA_IN_SHELL));
        compound.putBoolean("MarioIsCrushed", this.entityData.get(DATA_IS_CRUSHED));
        compound.putInt("MarioCrushedTicks", this.crushedTicks);
        compound.putBoolean("MarioExistedAtNight", this.existedAtNight);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag compound) {
        super.readAdditionalSaveData(compound);
        if (compound.contains("MarioGoombaState")) {
            this.setGoombaState(compound.getInt("MarioGoombaState"));
        }
        if (compound.contains("MarioGoombaStateTicks")) {
            this.goombaStateTicks = compound.getInt("MarioGoombaStateTicks");
        }
        if (compound.contains("MarioTargetInvestigateTicks")) {
            this.targetInvestigateTicks = compound.getInt("MarioTargetInvestigateTicks");
        }
        if (compound.contains("MarioTowerTopSettlingTicks")) {
            this.towerTopSettlingTicks = compound.getInt("MarioTowerTopSettlingTicks");
        }
        if (compound.contains("MarioTowerDismountFallImmune")) {
            this.towerDismountFallImmune = compound.getBoolean("MarioTowerDismountFallImmune");
        }
        if (compound.contains("MarioDescendingTowerTicks")) {
            this.descendingTowerTicks = compound.getInt("MarioDescendingTowerTicks");
        }
        if (compound.contains("MarioLedgeAssaultTicks")) {
            this.ledgeAssaultTicks = compound.getInt("MarioLedgeAssaultTicks");
        }
        if (compound.contains("MarioScale")) {
            this.scaleInitialized = !compound.contains("MarioScaleInit") || compound.getBoolean("MarioScaleInit");
            this.setMobScale(compound.getFloat("MarioScale"));
        }
        if (compound.contains("MarioBaseScale")) {
            this.baseScale = compound.getFloat("MarioBaseScale");
        } else if (compound.contains("MarioScale")) {
            this.baseScale = compound.getFloat("MarioScale");
        }
        if (compound.contains("MarioMobPowerUp")) {
            this.setMobPowerUp(compound.getString("MarioMobPowerUp"));
        }
        if (compound.contains("MarioStarTicks")) {
            this.starPowerTicks = compound.getInt("MarioStarTicks");
        }
        if (compound.contains("MarioPackChecked")) {
            this.packSpawnChecked = compound.getBoolean("MarioPackChecked");
        }
        if (compound.contains("MarioVanishTicks")) {
            this.vanishAfterWatchedTicks = compound.getInt("MarioVanishTicks");
        }
        if (compound.contains("MarioHostileRange")) {
            this.hostileDetectionRange = compound.getFloat("MarioHostileRange");
        }
        if (compound.contains("MarioInShell")) {
            this.entityData.set(DATA_IN_SHELL, compound.getBoolean("MarioInShell"));
        }
        if (compound.contains("MarioIsCrushed")) {
            this.entityData.set(DATA_IS_CRUSHED, compound.getBoolean("MarioIsCrushed"));
        }
        if (compound.contains("MarioCrushedTicks")) {
            this.crushedTicks = compound.getInt("MarioCrushedTicks");
        }
        if (compound.contains("MarioExistedAtNight")) {
            this.existedAtNight = compound.getBoolean("MarioExistedAtNight");
        }
    }

    @Override
    public void updateDynamicGameEventListener(BiConsumer<DynamicGameEventListener<?>, ServerLevel> listenerConsumer) {
        if (this.level() instanceof ServerLevel serverLevel) {
            listenerConsumer.accept(this.marioSoundListener, serverLevel);
        }
    }

    @Override
    protected void registerGoals() {
    }

    protected void setupGoalsFromDefinition() {
        if (this.definition == null || this.definition.behavior == null) {
            return;
        }

        String aiType = this.definition.behavior.ai_type != null
                ? this.definition.behavior.ai_type.trim().toLowerCase(Locale.ROOT)
                : "hostile";

        double walkSpeedMod = this.getNavigationSpeedModifier(this.getTargetWalkSpeed());
        double runSpeedMod = this.getNavigationSpeedModifier(this.getTargetRunSpeed());

        switch (aiType) {
            case "passive" -> {
                this.goalSelector.addGoal(0, new FloatGoal(this));
                this.goalSelector.addGoal(1, new PanicGoal(this, runSpeedMod));
                this.goalSelector.addGoal(3, new WaterAvoidingRandomStrollGoal(this, walkSpeedMod));
                this.goalSelector.addGoal(5, new LookAtPlayerGoal(this, Player.class, 8.0F));
                this.goalSelector.addGoal(6, new RandomLookAroundGoal(this));
            }
            case "neutral" -> {
                this.goalSelector.addGoal(0, new FloatGoal(this));
                this.goalSelector.addGoal(2, new MeleeAttackGoal(this, runSpeedMod, false));
                this.goalSelector.addGoal(4, new WaterAvoidingRandomStrollGoal(this, walkSpeedMod));
                this.goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 8.0F));
                this.goalSelector.addGoal(7, new RandomLookAroundGoal(this));
                this.targetSelector.addGoal(1, new HurtByTargetGoal(this));
            }
            case "stationary" -> {
                this.goalSelector.addGoal(1, new MeleeAttackGoal(this, 0.0D, true) {
                    @Override
                    public boolean canUse() {
                        return DataDrivenMarioEntity.this.getAlertState() != ALERT_QUESTION && super.canUse();
                    }
                });
                this.goalSelector.addGoal(2, new LookAtPlayerGoal(this, Player.class, 10.0F) {
                    @Override
                    public boolean canUse() {
                        return DataDrivenMarioEntity.this.getAlertState() != ALERT_QUESTION && super.canUse();
                    }
                });
                this.targetSelector.addGoal(1, new HurtByTargetGoal(this));
            }
            case "ghost" -> {
                this.setNoGravity(true);
            }
            default -> { // "hostile" (Goomba, Koopa...)
                // Vitesses calibrées depuis mobs.json et les formules d'animation Blockbench :
                // - walk (formule Blockbench: 90*0.09/16 = 0.50625 m/s) : vitesse de marche naturelle synchronisée avec les pieds
                // - run (formule Blockbench: 90*0.45/16 = 2.53125 m/s) : sprint rush agressif parfaitement synchronisé
                boolean customPursuit = usesCustomPursuit();
                double chaseSpeed = this.getNavigationSpeedModifier(this.getTargetRunSpeed());
                double strollSpeed = this.getNavigationSpeedModifier(this.getTargetWalkSpeed());
                this.goalSelector.addGoal(0, new FloatGoal(this) {
                    @Override
                    public boolean canUse() {
                        return !DataDrivenMarioEntity.this.isPassenger() && super.canUse();
                    }
                });
                this.goalSelector.addGoal(2, new MeleeAttackGoal(this, chaseSpeed, false) {
                    @Override
                    public boolean canUse() {
                        if (customPursuit) return false;
                        return !DataDrivenMarioEntity.this.isPassenger()
                                && DataDrivenMarioEntity.this.getAlertState() != ALERT_QUESTION
                                && !DataDrivenMarioEntity.this.entityData.get(DATA_IN_SHELL)
                                && DataDrivenMarioEntity.this.goombaAlertHopTicks <= 0
                                && super.canUse();
                    }

                    @Override
                    public boolean canContinueToUse() {
                        if (customPursuit) return false;
                        return !DataDrivenMarioEntity.this.isPassenger()
                                && DataDrivenMarioEntity.this.getAlertState() != ALERT_QUESTION
                                && !DataDrivenMarioEntity.this.entityData.get(DATA_IN_SHELL)
                                && DataDrivenMarioEntity.this.goombaAlertHopTicks <= 0
                                && super.canContinueToUse();
                    }

                    @Override
                    public void tick() {
                        super.tick();
                        this.mob.getNavigation().setSpeedModifier(DataDrivenMarioEntity.this.getNavigationSpeedModifier(DataDrivenMarioEntity.this.getTargetRunSpeed()));
                    }

                    @Override
                    protected void checkAndPerformAttack(LivingEntity enemy, double distToEnemySqr) {
                        // Pour un mob à dégâts de contact (ex: Goomba), MeleeAttackGoal sert uniquement à la poursuite :
                        // il ne doit JAMAIS frapper le joueur à 1.8 bloc de portée en plein saut au-dessus de sa tête !
                        if (DataDrivenMarioEntity.this.definition != null
                                && DataDrivenMarioEntity.this.definition.behavior != null
                                && DataDrivenMarioEntity.this.definition.behavior.contact_damage) {
                            return;
                        }
                        if (enemy instanceof Player player && DataDrivenMarioEntity.this.isPlayerAboveStompLine(player)) {
                            return;
                        }
                        super.checkAndPerformAttack(enemy, distToEnemySqr);
                    }
                });
                // En Vanilla, RandomStrollGoal bloque la marche si this.mob.isVehicle() est vrai !
                // Ici, le Goomba du bas d'une tour (!isPassenger()) DOIT pouvoir patrouiller tout en portant sa tour !
                this.goalSelector.addGoal(4, new WaterAvoidingRandomStrollGoal(this, strollSpeed) {
                    @Override
                    public boolean canUse() {
                        if (DataDrivenMarioEntity.this.isPassenger()
                                || DataDrivenMarioEntity.this.entityData.get(DATA_IN_SHELL)
                                || DataDrivenMarioEntity.this.getAlertState() == ALERT_QUESTION
                                || DataDrivenMarioEntity.this.targetInvestigateTicks > 0
                                || DataDrivenMarioEntity.this.goombaAlertHopTicks > 0
                                || DataDrivenMarioEntity.this.getTarget() != null
                                || !DataDrivenMarioEntity.this.canRoam()) {
                            return false;
                        }
                        if (!this.forceTrigger && DataDrivenMarioEntity.this.getRandom().nextInt(reducedTickDelay(this.interval)) != 0) {
                            return false;
                        }
                        Vec3 pos = this.getPosition();
                        if (pos == null) {
                            return false;
                        }
                        this.wantedX = pos.x;
                        this.wantedY = pos.y;
                        this.wantedZ = pos.z;
                        this.forceTrigger = false;
                        return true;
                    }

                    @Override
                    public void start() {
                        super.start();
                        this.mob.getNavigation().setSpeedModifier(DataDrivenMarioEntity.this.getNavigationSpeedModifier(DataDrivenMarioEntity.this.getTargetWalkSpeed()));
                    }

                    @Override
                    public void tick() {
                        super.tick();
                        this.mob.getNavigation().setSpeedModifier(DataDrivenMarioEntity.this.getNavigationSpeedModifier(DataDrivenMarioEntity.this.getTargetWalkSpeed()));
                    }

                    @Override
                    public boolean canContinueToUse() {
                        return !DataDrivenMarioEntity.this.isPassenger()
                                && !DataDrivenMarioEntity.this.entityData.get(DATA_IN_SHELL)
                                && DataDrivenMarioEntity.this.getAlertState() != ALERT_QUESTION
                                && DataDrivenMarioEntity.this.targetInvestigateTicks <= 0
                                && DataDrivenMarioEntity.this.goombaAlertHopTicks <= 0
                                && DataDrivenMarioEntity.this.getTarget() == null
                                && DataDrivenMarioEntity.this.canRoam()
                                && !DataDrivenMarioEntity.this.getNavigation().isDone();
                    }
                });
                if (!customPursuit) {
                    this.goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 8.0F) {
                        @Override
                        public boolean canUse() {
                            return !DataDrivenMarioEntity.this.isPassenger()
                                    && !DataDrivenMarioEntity.this.entityData.get(DATA_IN_SHELL)
                                    && DataDrivenMarioEntity.this.getAlertState() != ALERT_QUESTION
                                    && super.canUse();
                        }
                    });
                }
                this.goalSelector.addGoal(7, new RandomLookAroundGoal(this) {
                    @Override
                    public boolean canUse() {
                        return !DataDrivenMarioEntity.this.isPassenger()
                                && !DataDrivenMarioEntity.this.entityData.get(DATA_IN_SHELL)
                                && DataDrivenMarioEntity.this.getAlertState() != ALERT_QUESTION
                                && DataDrivenMarioEntity.this.canRoam()
                                && super.canUse();
                    }
                });
                this.targetSelector.addGoal(1, new HurtByTargetGoal(this));
                // Tous les mobs hostiles utilisent la détection auditive et visuelle progressive (? puis ! + alerte en meute)
            }
        }
    }

    @Override
    protected PlayState predicateMovement(AnimationState<BaseMarioGeoEntity> state) {
        if (net.mario.mario_overworld.util.MarioFreezeManager.isFrozen(this)) {
            state.getController().setAnimationSpeed(0.0D);
            return PlayState.CONTINUE;
        }
        // Réactiver aussi les états spéciaux au dégel.
        state.getController().setAnimationSpeed(1.0D);
        if (this.entityData.get(DATA_IS_CRUSHED)) {
            return state.setAndContinue(CRUSHED_ANIM);
        }
        if (this.entityData.get(DATA_SHELL_SPINNING)) {
            return state.setAndContinue(SHELL_SPIN_ANIM);
        }
        if (this.entityData.get(DATA_IN_SHELL)) {
            return state.setAndContinue(SHELL_ANIM);
        }
        if (this.entityData.get(DATA_IS_SHY)) {
            return state.setAndContinue(SHY_ANIM);
        }
        return selectLocomotion(state);
    }

    protected PlayState selectLocomotion(AnimationState<BaseMarioGeoEntity> state) {
        if (isChasing() || getGoombaState() == GOOMBA_STATE_PANIC) return state.setAndContinue(WALK_ANIM);
        return super.predicateMovement(state);
    }

    @Override
    protected PlayState predicateQuirk(AnimationState<BaseMarioGeoEntity> state) {
        if (net.mario.mario_overworld.util.MarioFreezeManager.isFrozen(this)) {
            state.getController().setAnimationSpeed(0.0D);
            return PlayState.CONTINUE;
        }
        state.getController().setAnimationSpeed(1.0D);
        if (!state.getController().isPlayingTriggeredAnimation()) {
            return PlayState.STOP;
        }
        // RÈGLE D'OR : Dans une tour, SEUL celui au sommet peut jouer "quirk" !
        // Tout passager intermédiaire ou base d'une tour ne joue JAMAIS "quirk", juste "idle".
        if (this.isInGoombaTower() && this.getTowerTopGoomba() != this) {
            return PlayState.STOP;
        }
        DataDrivenMarioEntity base = this.getTowerBottomGoomba();
        // Quirk est un stack : elle s'additionne avec n'importe quelle animation ("idle", "walk", etc.) !
        // On ne coupe Quirk QUE si le Goomba est écrasé ou s'il engage un combat actif ("!" / poursuite).
        if (!this.isQuirkActive()
                || this.isCrushed()
                || this.entityData.get(DATA_IS_CHASING)
                || base.getAlertState() == ALERT_EXCLAMATION) {
            return PlayState.STOP;
        }
        return PlayState.CONTINUE;
    }

    private boolean canPhaseThroughWalls() {
        if (this.definition == null || this.definition.behavior == null) {
            return false;
        }
        return this.definition.behavior.phase_through_walls
                || "ghost".equalsIgnoreCase(this.definition.behavior.ai_type);
    }

    @Override
    public void tick() {
        if (this.canPhaseThroughWalls()) {
            this.noPhysics = true;
            this.setNoGravity(true);
        }

        // Détection prioritaire du Stomp AVANT super.tick() pour intercepter le joueur dès son arrivée sur la tête du mob !
        if (!this.level().isClientSide() && this.tryDetectPlayerStomp()) {
            super.tick();
            return;
        }

        // Si ce Goomba porte une tour et s'apprête à monter/sauter sous un plafond bas (ex: bloc de brique à 2 blocs du sol),
        // bloque l'impulsion verticale pour empêcher la tête du Goomba supérieur de traverser le bloc !
        if (!this.isPassenger() && this.isVehicle() && this.getDeltaMovement().y > 0.0D) {
            if (!hasTowerCeilingClearance(this.getDeltaMovement().y + 0.08D)) {
                Vec3 vel = this.getDeltaMovement();
                this.setDeltaMovement(vel.x, 0.0D, vel.z);
            }
        }

        super.tick();

        if (!this.level().isClientSide()) {
            if (!this.scaleInitialized) {
                this.initRandomScaleAndTimersIfNeeded();
            }
            // Nettoyage immédiat d'une cible joueur qui passe en créatif, spectateur ou qui meurt :
            // empêche tout son d'alerte, boucle d'aggro ou poursuite hors Survie !
            if (this.getTarget() instanceof Player p && (!p.isAlive() || p.isCreative() || p.isSpectator())) {
                this.setTarget(null);
                this.entityData.set(DATA_IS_CHASING, false);
                this.clearAlertState();
            }

            // Vérification de cible en temps réel pour TOUS les mobs (Goomba, Koopa, etc.) :
            // Rayon de 20.0m en détection directe, étendu à 64.0m via l'intel partagé en meute
            LivingEntity activeTarget = this.shouldUseDataDrivenTargetMaintenance() ? this.getTarget() : null;
            if (activeTarget != null) {
                double targetDistSq = this.distanceToSqr(activeTarget);
                boolean hasActivePackIntel = this.packIntelTicks > 0 && this.packIntelTargetId == activeTarget.getId();
                double maxTargetDistSq = hasActivePackIntel ? 4096.0D : 400.0D;
                if (targetDistSq > maxTargetDistSq) {
                    this.setTarget(null);
                    this.entityData.set(DATA_IS_CHASING, false);
                    this.clearAlertState();
                } else if (!usesCustomPursuit() && !this.canPhaseThroughWalls()) {
                    // Pour les autres mobs non-fantômes (ex: Koopa) : ligne de vue, intel de meute ou sons maintiennent la poursuite
                    if (this.hasLineOfSight(activeTarget) || hasActivePackIntel) {
                        this.unseenCombatTicks = 0;
                        this.lastKnownTargetPos = activeTarget.position();
                    } else {
                        boolean hearsTarget = this.distanceTo(activeTarget) <= this.getEffectiveAudibleRange(activeTarget);
                        if (hearsTarget) {
                            this.lastKnownTargetPos = activeTarget.position();
                        }
                        this.unseenCombatTicks++;
                        int maxGrace = hearsTarget ? 60 : 40;
                        if (this.unseenCombatTicks > maxGrace) {
                            this.setTarget(null);
                            this.entityData.set(DATA_IS_CHASING, false);
                            this.clearAlertState();
                            if (this.lastKnownTargetPos != null) {
                                this.triggerQuestionAlert();
                                this.suspiciousPauseTicks = 12;
                                this.suspiciousAdvanceTicks = 100;
                            }
                        }
                    }
                }
            }

            preventUnsafeDrop();
        }

        if (!this.level().isClientSide()) {
            if (this.quirkDurationTicks > 0) {
                if (this.isCrushed() || this.entityData.get(DATA_IS_CHASING) || this.getAlertState() == ALERT_EXCLAMATION
                        || (this.isInGoombaTower() && this.getTowerTopGoomba() != this)) {
                    this.quirkDurationTicks = 0;
                    this.entityData.set(DATA_IS_QUIRK, false);
                } else {
                    this.quirkDurationTicks--;
                    if (this.quirkDurationTicks == 0) {
                        this.entityData.set(DATA_IS_QUIRK, false);
                    }
                }
            }
        }

        if (this.stompCooldown > 0) {
            this.stompCooldown--;
        }
        if (this.aggroSoundCooldown > 0) {
            this.aggroSoundCooldown--;
        }
        if (this.questionSoundCooldown > 0) {
            this.questionSoundCooldown--;
        }
        if (this.contactDamageCooldown > 0) {
            this.contactDamageCooldown--;
        }
        if (this.patrolTurnCooldown > 0) {
            this.patrolTurnCooldown--;
        }
        tickTowerTimers();
        if (this.questionCooldown > 0) {
            this.questionCooldown--;
        }
        if (this.unconfirmedSuspectCooldown > 0) {
            this.unconfirmedSuspectCooldown--;
            if (this.unconfirmedSuspectCooldown == 0) {
                this.unconfirmedSuspectId = -1;
            }
        }
        if (this.towerObserverSightTicks > 0) {
            this.towerObserverSightTicks--;
        }
        if (this.packIntelTicks > 0) {
            this.packIntelTicks--;
            if (this.packIntelTicks == 0) {
                this.packIntelTargetPos = null;
                this.packIntelTargetVel = Vec3.ZERO;
                this.packIntelTargetId = -1;
                this.packIntelSpotterId = -1;
            }
        }
        if (this.retaliationTicks > 0) {
            this.retaliationTicks--;
            if (this.retaliationTicks == 0) {
                this.retaliationTargetId = -1;
            }
        }
        if (this.lastExclamationCooldownTicks > 0) {
            this.lastExclamationCooldownTicks--;
            if (this.lastExclamationCooldownTicks == 0) {
                this.lastExclamationTargetId = -1;
            }
        }
        if (this.packBroadcastCooldown > 0) {
            this.packBroadcastCooldown--;
        }
        if (this.starPowerTicks > 0) {
            this.starPowerTicks--;
            if (this.level() instanceof ServerLevel serverLevel && (this.tickCount % 2 == 0)) {
                serverLevel.sendParticles(
                        ParticleTypes.END_ROD,
                        this.getX() + (this.random.nextDouble() - 0.5D) * 0.6D,
                        this.getY() + this.random.nextDouble() * this.getBbHeight(),
                        this.getZ() + (this.random.nextDouble() - 0.5D) * 0.6D,
                        1,
                        0.0D,
                        0.02D,
                        0.0D,
                        0.01D
                );
            }
            if (this.starPowerTicks == 0 && "super_star".equalsIgnoreCase(this.getMobPowerUp())) {
                this.loseMobPowerUp();
            }
        }
        if (!this.level().isClientSide()) {
            if (this.isPassenger()) {
                // Un Goomba passager n'affiche JAMAIS son propre "?" ou "!" : seul le Goomba du bas porte l'état d'alerte de la tour !
                if (this.entityData.get(DATA_ALERT_STATE) != ALERT_NONE || this.entityData.get(DATA_ALERT_TICKS) != 0) {
                    this.entityData.set(DATA_ALERT_STATE, ALERT_NONE);
                    this.entityData.set(DATA_ALERT_TICKS, 0);
                }
            } else {
                int currentAlertTicks = this.entityData.get(DATA_ALERT_TICKS);
                if (currentAlertTicks > 0) {
                    boolean holdQuestionForInvestigation = this.entityData.get(DATA_ALERT_STATE) == ALERT_QUESTION
                            && (this.suspiciousPauseTicks > 0 || this.suspiciousAdvanceTicks > 0)
                            && currentAlertTicks <= 12;
                    if (!holdQuestionForInvestigation) {
                        currentAlertTicks--;
                        this.entityData.set(DATA_ALERT_TICKS, currentAlertTicks);
                    }
                    if (currentAlertTicks == 0) {
                        if (this.entityData.get(DATA_ALERT_STATE) == ALERT_EXCLAMATION) {
                            this.entityData.set(DATA_ALERT_STATE, ALERT_NONE);
                        } else if (this.entityData.get(DATA_ALERT_STATE) == ALERT_QUESTION) {
                            this.clearAlertState();
                            this.questionCooldown = 50;
                        }
                    }
                } else if (this.entityData.get(DATA_ALERT_STATE) != ALERT_NONE) {
                    this.clearAlertState();
                }
            }
        }

        // Gestion de l'état écrasé ("crushed") façon Mario : aplati au sol puis disparaît en fumée blanche avec pièces
        if (this.isCrushed()) {
            this.tickCrushedState();
            return;
        }

        if (net.mario.mario_overworld.util.MarioFreezeManager.isFrozen(this)) {
            this.setDeltaMovement(0.0D, Math.min(0.0D, this.getDeltaMovement().y), 0.0D);
            this.getNavigation().stop();
            return;
        }

        if (this.isNoAi()) {
            return;
        }

        if (this.definition == null || this.definition.behavior == null) {
            return;
        }

        if (this.level().isClientSide()) {
            int light = this.getDynamicLightLevel();
            if (light > 0 && this.isAlive()) {
                int lightId = this.getId();
                double lx = this.getX();
                double ly = this.getY() + 0.5D;
                double lz = this.getZ();
                long gameTime = this.level().getGameTime();
                EnvExecutor.runInEnv(Env.CLIENT, () -> () ->
                        net.mario.mario_overworld.client.compat.DynamicLightTracker.updateEntityLight(
                                lightId, lx, ly, lz, light, gameTime));
            }
        }

        // 1. Comportement Fantôme (Boo) : uniquement envers les joueurs en Survie / Aventure !
        if ("ghost".equalsIgnoreCase(this.definition.behavior.ai_type) && !this.level().isClientSide()) {
            this.tickGhostBehavior();
        } else if (!this.level().isClientSide()) {
            tickSpeciesBehavior();
        }

        // 2. Détection prioritaire du Stomp (saut sur la tête) AVANT les dégâts de contact
        if (!this.level().isClientSide() && this.tryDetectPlayerStomp()) {
            return;
        }

        // 3. Dégâts de contact permanents (en Survie, comme dans les jeux Mario)
        if (this.isAlive() && !this.level().isClientSide() && this.contactDamageCooldown <= 0
                && (this.definition.behavior.contact_damage || "ghost".equalsIgnoreCase(this.definition.behavior.ai_type))) {
            this.tickContactDamage();
        }

        // 4. Comportement Carapace (Koopa)
        if (this.entityData.get(DATA_IN_SHELL)) {
            this.tickShellPhysics();
        }
    }

    /**
     * Vérifie qu'aucun bloc solide (ex: bloc de brique sous les pieds du joueur) ne sépare les pieds du joueur
     * de la tête du Goomba ! Empêche d'écraser un Goomba (ou une pile de Goombas) qui passe SOUS le bloc sur lequel se tient le joueur.
     */
    public boolean hasDirectStompClearance(Player player) {
        if (player == null) {
            return false;
        }
        net.minecraft.world.phys.AABB pBox = player.getBoundingBox();
        net.minecraft.world.phys.AABB mBox = this.getBoundingBox();
        double overlapMinX = Math.max(pBox.minX, mBox.minX);
        double overlapMaxX = Math.min(pBox.maxX, mBox.maxX);
        double overlapMinZ = Math.max(pBox.minZ, mBox.minZ);
        double overlapMaxZ = Math.min(pBox.maxZ, mBox.maxZ);
        double checkX = overlapMaxX > overlapMinX ? (overlapMinX + overlapMaxX) * 0.5D : this.getX();
        double checkZ = overlapMaxZ > overlapMinZ ? (overlapMinZ + overlapMaxZ) * 0.5D : this.getZ();

        double minY = this.getY() + (this.getBbHeight() * 0.45D);
        double maxY = pBox.minY - 0.02D;
        if (maxY <= minY) {
            return true;
        }
        net.minecraft.world.phys.AABB verticalClearanceBox = new net.minecraft.world.phys.AABB(
                checkX - 0.08D,
                minY,
                checkZ - 0.08D,
                checkX + 0.08D,
                maxY,
                checkZ + 0.08D
        );
        return this.level().noCollision(null, verticalClearanceBox);
    }

    /**
     * Vérifie si le joueur se trouve horizontalement au-dessus de la tête du mob (et non simplement collé sur le côté).
     */
    public boolean isPlayerHorizontallyOverMob(Player player) {
        if (player == null) {
            return false;
        }
        net.minecraft.world.phys.AABB pBox = player.getBoundingBox();
        net.minecraft.world.phys.AABB mBox = this.getBoundingBox();
        return pBox.maxX > mBox.minX + 0.04D
                && pBox.minX < mBox.maxX - 0.04D
                && pBox.maxZ > mBox.minZ + 0.04D
                && pBox.minZ < mBox.maxZ - 0.04D;
    }

    /**
     * Vérifie si le joueur est en l'air et positionné au-dessus de la tête du mob (zone de Stomp Mario).
     */
    public boolean isPlayerAboveStompLine(Player player) {
        if (player == null || player.onGround()) {
            return false;
        }
        return this.isPlayerHorizontallyOverMob(player)
                && player.getBoundingBox().minY >= this.getY() + (this.getBbHeight() * 0.55D)
                && this.hasDirectStompClearance(player);
    }

    /**
     * Vérifie de manière fiable côté Client ET côté Serveur si le joueur est en train d'atterrir sur la tête de ce mob :
     * - Le joueur DOIT être en l'air (!player.onGround()) : un joueur posé au sol a toujours deltaMovement.y = -0.0784 (gravité au repos)
     *   et ne doit JAMAIS écraser un Goomba qui l'attaque au sol ou depuis un bloc en contrebas !
     * - Aucun bloc solide ne doit séparer les pieds du joueur de la tête du Goomba (hasDirectStompClearance).
     * - Le joueur DOIT être horizontalement au-dessus de la tête du Goomba (pas sur le côté).
     * - Le joueur DOIT être en phase descendante (fallDistance > 0.05F, deltaMovement.y < -0.02D ou dY < -0.015D) et non en train de monter.
     */
    public boolean isPlayerStompingFromAbove(Player player) {
        if (player == null || !player.isAlive() || player.isSpectator()) {
            return false;
        }

        boolean groundPounding = player instanceof net.mario.mario_overworld.util.MarioPlayerCoinAccess access
                && access.mario_overworld$isGroundPounding();

        // Un mob gelé dans un bloc de glace sert de plateforme solide sur laquelle le joueur peut monter ;
        // seule une Charge au sol (Ground Pound) brise le glaçon par le dessus !
        if (net.mario.mario_overworld.util.MarioFreezeManager.isFrozen(this) && !groundPounding) {
            return false;
        }

        // Un joueur posé au sol n'est JAMAIS en train de sauter sur la tête d'un Goomba !
        if (player.onGround() && !groundPounding) {
            return false;
        }

        if (!this.isPlayerHorizontallyOverMob(player)) {
            return false;
        }

        double playerMinY = player.getBoundingBox().minY;
        double stompMinY = this.getY() + (this.getBbHeight() * 0.55D);
        double stompMaxY = this.getY() + this.getBbHeight() + 0.25D;
        if (playerMinY < stompMinY || playerMinY > stompMaxY) {
            return false;
        }

        // Vérifie qu'il n'y a pas de bloc solide (ex: brique sous les pieds du joueur) entre le joueur et le Goomba !
        if (!this.hasDirectStompClearance(player)) {
            return false;
        }

        if (groundPounding) {
            return true;
        }

        double prevY = player instanceof net.mario.mario_overworld.util.MarioPlayerCoinAccess access
                ? access.mario_overworld$getPrevY()
                : player.yo;
        double dyYo = player.getY() - player.yo;
        double dyPrev = player.getY() - prevY;

        // Si le joueur est en train de monter (première moitié du saut), il n'écrase pas le mob
        if (player.getDeltaMovement().y > 0.02D || dyYo > 0.01D || dyPrev > 0.01D) {
            return false;
        }

        return player.fallDistance > 0.05F
                || player.getDeltaMovement().y < -0.02D
                || dyYo < -0.015D
                || dyPrev < -0.015D;
    }

    private int losCacheTick = Integer.MIN_VALUE;
    private int losCacheTargetId = -1;
    private boolean losCacheResult = false;
    private int lastStompCheckTick = Integer.MIN_VALUE;

    @Override
    public boolean hasLineOfSight(Entity target) {
        if (target == null) return false;
        if (!this.level().isClientSide()) {
            int tid = target.getId();
            if (this.losCacheTick == this.tickCount && this.losCacheTargetId == tid) {
                return this.losCacheResult;
            }
            boolean res = super.hasLineOfSight(target);
            this.losCacheTick = this.tickCount;
            this.losCacheTargetId = tid;
            this.losCacheResult = res;
            return res;
        }
        return super.hasLineOfSight(target);
    }

    private boolean tryDetectPlayerStomp() {
        if (this.level().isClientSide() || !this.isAlive() || this.isCrushed() || this.definition == null || this.definition.behavior == null
                || !this.definition.behavior.stompable || this.stompCooldown > 0) {
            return false;
        }
        if (this.lastStompCheckTick == this.tickCount) {
            return false;
        }
        this.lastStompCheckTick = this.tickCount;
        if (this.level() instanceof ServerLevel serverLevel) {
            List<Player> airborne = GoombaTickCache.getAirbornePlayers(serverLevel);
            if (airborne.isEmpty()) {
                return false;
            }
            net.minecraft.world.phys.AABB stompBox = this.getBoundingBox().inflate(0.05D, 0.28D, 0.05D);
            for (Player p : airborne) {
                if (p.getBoundingBox().intersects(stompBox) && this.isPlayerStompingFromAbove(p)) {
                    this.onStompedBy(p);
                    return true;
                }
            }
            return false;
        }
        return false;
    }

    @Override
    public void playerTouch(Player player) {
        if (this.isAlive() && !this.isCrushed() && this.definition != null && this.definition.behavior != null
                && this.definition.behavior.stompable && this.stompCooldown <= 0 && this.isPlayerStompingFromAbove(player)) {
            this.onStompedBy(player);
            return;
        }
        super.playerTouch(player);
    }

    private void tickCrushedState() {
        this.getNavigation().stop();
        this.setTarget(null);
        this.setDeltaMovement(0.0D, Math.min(0.0D, this.getDeltaMovement().y), 0.0D);

        if (!this.level().isClientSide()) {
            this.crushedTicks++;
            if (this.crushedTicks >= 10) {
                if (this.level() instanceof ServerLevel serverLevel) {
                    serverLevel.sendParticles(
                            ParticleTypes.POOF,
                            this.getX(),
                            this.getY() + 0.2D,
                            this.getZ(),
                            14,
                            0.28D,
                            0.12D,
                            0.28D,
                            0.03D
                    );
                    serverLevel.sendParticles(
                            ParticleTypes.CLOUD,
                            this.getX(),
                            this.getY() + 0.15D,
                            this.getZ(),
                            6,
                            0.22D,
                            0.08D,
                            0.22D,
                            0.02D
                    );
                }
                this.spawnCoinDrops(0);
                this.spawnSpeciesDrops(null, 0);
                this.discard();
            }
        }
    }

    protected boolean usesProgressiveSoundAndSightAI() {
        if (this.definition == null || this.definition.behavior == null) {
            return false;
        }
        String aiType = this.definition.behavior.ai_type != null
                ? this.definition.behavior.ai_type.trim().toLowerCase(Locale.ROOT)
                : "hostile";
        if ("ghost".equals(aiType) || "passive".equals(aiType)) {
            return false;
        }
        return "hostile".equals(aiType) || "stationary".equals(aiType);
    }

    private boolean isSamePackSpecies(DataDrivenMarioEntity other) {
        if (other == null || !other.isAlive() || other.isCrushed()) {
            return false;
        }
        String myId = this.getMobId();
        if (myId.isEmpty() || !myId.equalsIgnoreCase(other.getMobId())) {
            return false;
        }
        if (other.entityData.get(DATA_IN_SHELL)) {
            return false;
        }
        if (other.definition == null || other.definition.behavior == null) {
            return true;
        }
        String aiType = other.definition.behavior.ai_type != null
                ? other.definition.behavior.ai_type.trim().toLowerCase(Locale.ROOT)
                : "hostile";
        return "hostile".equals(aiType);
    }

    public boolean isContactDamageOnlyMob() {
        if (this.definition != null && this.definition.behavior != null) {
            return this.definition.behavior.contact_damage
                    || "ghost".equalsIgnoreCase(this.definition.behavior.ai_type);
        }
        return false;
    }

    double getNoticeableConfirmDistance(LivingEntity candidate) {
        boolean isSneaking = candidate instanceof Player p && (p.isShiftKeyDown() || p.isCrouching());
        boolean isSprinting = candidate instanceof Player p && p.isSprinting();
        if (isSneaking) {
            return 4.2D;
        }
        return isSprinting ? 9.5D : 7.5D;
    }

    /**
     * Diffuse en chaîne (effet meute de loups) les renseignements de la cible (ID, position, vitesse)
     * à tous les alliés de la même espèce dans un rayon de 20 blocs, qui les retransmettent de proche en proche.
     */
    public void broadcastTargetIntelToPack(LivingEntity target) {
        if (this.level().isClientSide() || target == null || !this.isValidAttackTarget(target) || !this.isSamePackSpecies(this)) {
            return;
        }
        if (this.packBroadcastCooldown > 0) {
            return;
        }
        if (this.distanceToSqr(target) > 4096.0D) {
            return;
        }
        this.packBroadcastCooldown = 20;
        Vec3 pos = target.position();
        Vec3 vel = target.getDeltaMovement();
        DataDrivenMarioEntity root = this.getTowerBottomGoomba();
        root.packIntelTargetId = target.getId();
        root.packIntelTargetPos = pos;
        root.packIntelTargetVel = vel != null ? vel : Vec3.ZERO;
        root.packIntelTicks = 200;
        root.lastKnownTargetPos = pos;
        if (root instanceof GoombaEntity goomba) {
            GoombaPackAI.relay(goomba, target, pos, vel, this::isSamePackSpecies);
            return;
        }

        Queue<DataDrivenMarioEntity> queue = new ArrayDeque<>();
        Set<Integer> visited = new HashSet<>();
        queue.add(root);
        visited.add(root.getId());

        int chainBudget = 64;
        while (!queue.isEmpty() && chainBudget > 0) {
            DataDrivenMarioEntity sender = queue.poll();
            List<DataDrivenMarioEntity> nearbyAllies = this.level().getEntitiesOfClass(
                    DataDrivenMarioEntity.class,
                    sender.getBoundingBox().inflate(20.0D, 12.0D, 20.0D),
                    this::isSamePackSpecies
            );
            for (DataDrivenMarioEntity ally : nearbyAllies) {
                DataDrivenMarioEntity driver = ally.getTowerBottomGoomba();
                if (driver == null || !driver.isAlive() || driver.isCrushed() || !visited.add(driver.getId())) {
                    continue;
                }
                if (driver.distanceToSqr(pos.x, pos.y, pos.z) > 4096.0D) {
                    continue;
                }
                driver.receivePackTargetIntel(target, pos, vel, sender);
                queue.add(driver);
                chainBudget--;
                if (chainBudget <= 0) {
                    break;
                }
            }
        }
    }

    /**
     * Réception des renseignements tactiques de meute : un Goomba informé par un congénère enregistre la cible
     * (ID, position 3D, vitesse, cible observée) et prend immédiatement l'aggro complète avec cri + signal '!',
     * même sans ligne de vue directe, exactement comme une meute de loups qui répond à l'appel.
     */
    public void receivePackTargetIntel(LivingEntity target, Vec3 targetPos, Vec3 targetVel, DataDrivenMarioEntity spotter) {
        if (!this.isValidAttackTarget(target) || targetPos == null || this.isCrushed()) {
            return;
        }
        DataDrivenMarioEntity bottom = this.getTowerBottomGoomba();
        if (bottom != this) {
            bottom.receivePackTargetIntel(target, targetPos, targetVel, spotter);
            return;
        }
        double distSq = this.distanceToSqr(targetPos.x, targetPos.y, targetPos.z);
        if (distSq > 4096.0D) {
            return;
        }

        wakeOnThreat();
        this.targetInvestigateTicks = 0;
        this.suspiciousPauseTicks = 0;
        this.suspiciousAdvanceTicks = 0;
        this.suspiciousSoundPos = null;
        this.postChaseLookoutTicks = 0;
        this.postChaseLookoutPos = null;
        this.suspiciousTargetId = -1;
        this.ambientQuirkActiveTicks = 0;
        this.quirkDurationTicks = 0;
        this.entityData.set(DATA_IS_QUIRK, false);

        this.packIntelTargetId = target.getId();
        this.packIntelTargetPos = targetPos;
        this.packIntelTargetVel = targetVel != null ? targetVel : Vec3.ZERO;
        this.packIntelTicks = 200;
        this.packIntelSpotterId = spotter != null ? spotter.getId() : -1;
        this.lastKnownTargetPos = targetPos;
        this.setObservedEntityId(target.getId());
        this.setObservedBlockPos(BlockPos.containing(targetPos));

        double dx = targetPos.x - this.getX();
        double dz = targetPos.z - this.getZ();
        if (dx * dx + dz * dz > 0.001D) {
            float targetYaw = (float) (Math.atan2(dz, dx) * (180.0D / Math.PI)) - 90.0F;
            this.setYRot(targetYaw);
            this.yBodyRot = targetYaw;
            this.yHeadRot = targetYaw;
        }

        boolean wasAlreadyChasing = this.entityData.get(DATA_IS_CHASING) && this.getTarget() == target;
        this.entityData.set(DATA_IS_CHASING, true);
        this.setTarget(target);
        this.towerEngagedInCombat = true;
        this.unseenCombatTicks = 0;

        if (!wasAlreadyChasing && !this.isInWater() && canReactToAlert()) {
            onTargetAlert();
            this.entityData.set(DATA_ALERT_STATE, ALERT_EXCLAMATION);
            this.entityData.set(DATA_ALERT_TICKS, EXCLAMATION_DURATION_TICKS);
            this.goombaAlertHopTicks = alertHopDuration();
            this.triggerTowerSurprisedAnim();
            this.broadcastExclamationSound();
        }

        DataDrivenMarioEntity current = this;
        int safety = 0;
        while (!current.getPassengers().isEmpty()
                && current.getPassengers().get(0) instanceof DataDrivenMarioEntity passenger
                && safety++ < MAX_TOWER_TRAVERSAL) {
            if (passenger.getGoombaState() == GOOMBA_STATE_SLEEPING) {
                passenger.setGoombaState(GOOMBA_STATE_IDLE);
            }
            passenger.targetInvestigateTicks = 0;
            passenger.postChaseLookoutTicks = 0;
            passenger.postChaseLookoutPos = null;
            passenger.suspiciousTargetId = -1;
            passenger.ambientQuirkActiveTicks = 0;
            passenger.quirkDurationTicks = 0;
            passenger.entityData.set(DATA_IS_QUIRK, false);
            passenger.packIntelTargetId = this.packIntelTargetId;
            passenger.packIntelTargetPos = this.packIntelTargetPos;
            passenger.packIntelTargetVel = this.packIntelTargetVel;
            passenger.packIntelTicks = this.packIntelTicks;
            passenger.packIntelSpotterId = this.packIntelSpotterId;
            passenger.lastKnownTargetPos = this.lastKnownTargetPos;
            passenger.setObservedEntityId(target.getId());
            passenger.setObservedBlockPos(BlockPos.containing(targetPos));
            passenger.entityData.set(DATA_IS_CHASING, true);
            passenger.setTarget(target);
            int passengerState = passenger.getGoombaState();
            boolean passengerCanAlert = !passenger.isInWater()
                    && passengerState != GOOMBA_STATE_PANIC
                    && passengerState != GOOMBA_STATE_STUNNED
                    && passengerState != GOOMBA_STATE_FACEPLANT;
            if (!wasAlreadyChasing && passengerCanAlert) {
                passenger.setGoombaState(GOOMBA_STATE_ALERTED);
            }
            current = passenger;
        }
    }

    protected void tickHostileNonGoombaBehavior() {
        if (this.entityData.get(DATA_IN_SHELL) || this.isCrushed()) {
            return;
        }
        boolean isStationary = this.definition != null && this.definition.behavior != null
                && "stationary".equalsIgnoreCase(this.definition.behavior.ai_type);

        if (this.goombaAlertHopTicks > 0) {
            this.goombaAlertHopTicks--;
            this.getNavigation().stop();
            LivingEntity target = this.getTarget();
            if (target != null) {
                this.faceWorldPosSmooth(target.position(), 1.0F);
            }
            return;
        }

        LivingEntity activeTarget = this.getTarget();
        if (activeTarget != null && this.isValidAttackTarget(activeTarget)) {
            this.entityData.set(DATA_IS_CHASING, true);
            if (this.hasLineOfSight(activeTarget) && this.tickCount % 10 == (Math.abs(this.getId()) % 10)) {
                this.broadcastTargetIntelToPack(activeTarget);
            }
            return;
        } else {
            if (activeTarget != null) {
                this.setTarget(null);
            }
            if (this.entityData.get(DATA_IS_CHASING)) {
                this.entityData.set(DATA_IS_CHASING, false);
            }
        }

        if (this.targetInvestigateTicks > 0) {
            this.targetInvestigateTicks--;
            if (!isStationary) {
                this.advanceTowardSuspectedPos();
            }
            LivingEntity spotted = this.findVisibleSuspectInRange(14.0D, false);
            if (spotted != null) {
                this.targetInvestigateTicks = 0;
                this.triggerExclamationAlert(spotted, true);
            } else if (this.targetInvestigateTicks == 0) {
                this.lastKnownTargetPos = null;
                this.clearAlertState();
            }
            return;
        }

        double detectRange = this.hostileDetectionRange > 0.0F ? this.hostileDetectionRange : 16.0D;
        this.tickProgressiveSuspicionAndSight(isStationary, Math.min(20.0D, Math.max(8.0D, detectRange)));
    }

    void faceWorldPosSmooth(Vec3 pos, float lerpFactor) {
        if (pos == null) {
            return;
        }
        double dx = pos.x - this.getX();
        double dz = pos.z - this.getZ();
        if (dx * dx + dz * dz <= 0.0004D) {
            return;
        }
        float desiredYaw = (float) (Math.atan2(dz, dx) * (180.0D / Math.PI)) - 90.0F;
        float turnedYaw = lerpFactor >= 1.0F ? desiredYaw : Mth.rotLerp(lerpFactor, this.getYRot(), desiredYaw);
        this.setYRot(turnedYaw);
        this.yBodyRot = turnedYaw;
        this.yHeadRot = turnedYaw;
    }

    @Nullable
    private LivingEntity findVisibleSuspectInRange(double range, boolean requireCone) {
        List<LivingEntity> candidates = this.level().getEntitiesOfClass(
                LivingEntity.class,
                this.getBoundingBox().inflate(range, 12.0D, range),
                e -> this.isValidAttackTarget(e) && this.distanceToSqr(e) <= range * range && this.hasLineOfSight(e)
        );
        if (candidates.isEmpty()) {
            return null;
        }
        candidates.sort(Comparator.comparingDouble(this::distanceToSqr));
        if (!requireCone) {
            return candidates.get(0);
        }
        Vec3 lookVec = Vec3.directionFromRotation(this.getXRot(), this.getYHeadRot()).normalize();
        for (LivingEntity c : candidates) {
            Vec3 toTarget = c.getEyePosition().subtract(this.getEyePosition());
            double lenSq = toTarget.lengthSqr();
            double dot = lenSq > 0.0001D ? lookVec.dot(toTarget.normalize()) : 1.0D;
            boolean isSneaking = c instanceof Player p && (p.isShiftKeyDown() || p.isCrouching());
            double maxVisualDist = isSneaking ? 8.0D : range;
            if (dot >= 0.15D && this.distanceTo(c) <= maxVisualDist) {
                return c;
            }
        }
        return null;
    }

    void advanceTowardSuspectedPos() {
        if (this.lastKnownTargetPos == null && this.suspiciousSoundPos != null) {
            this.lastKnownTargetPos = this.suspiciousSoundPos;
        }
        if (this.lastKnownTargetPos == null) {
            this.getNavigation().stop();
            return;
        }
        if (this.suspiciousAdvanceTicks > 0) {
            this.suspiciousAdvanceTicks--;
        }
        double distSq = this.distanceToSqr(this.lastKnownTargetPos);
        if (distSq <= 2.25D) {
            this.getNavigation().stop();
            this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
            this.suspiciousAdvanceTicks = Math.min(this.suspiciousAdvanceTicks, 18);
            return;
        }
        double toX = this.lastKnownTargetPos.x - this.getX();
        double toZ = this.lastKnownTargetPos.z - this.getZ();
        if (!canInvestigatePosition(toX, toZ)) {
            this.getNavigation().stop();
            this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
            this.suspiciousAdvanceTicks = Math.min(this.suspiciousAdvanceTicks, 18);
            return;
        }
        if (this.getNavigation().isDone() || this.tickCount % 12 == 0) {
            this.getNavigation().moveTo(
                    this.lastKnownTargetPos.x,
                    this.lastKnownTargetPos.y,
                    this.lastKnownTargetPos.z,
                    this.getNavigationSpeedModifier(this.getTargetWalkSpeed())
            );
        }
    }

    void tickProgressiveSuspicionAndSight(boolean isStationary, double detectionRange) {
        // 1. Phase de doute / investigation ("?") :
        // D'abord arrêt de ~1.4s en regardant la source, puis avancée vers le lieu suspecté tout en gardant "?" !
        // Passage en "!" uniquement lorsque la cible est vue directement et suffisamment proche pour être remarquée.
        if (this.getAlertState() == ALERT_QUESTION) {
            if (this.postChaseLookoutTicks > 0) {
                return;
            }

            Entity rawSuspect = this.suspiciousTargetId != -1 ? this.level().getEntity(this.suspiciousTargetId) : null;
            LivingEntity suspect = (rawSuspect instanceof LivingEntity living && this.isValidAttackTarget(living)) ? living : null;
            boolean canSeeSuspect = suspect != null && this.hasLineOfSight(suspect);
            LivingEntity seenCandidate = canSeeSuspect
                    ? suspect
                    : this.findVisibleSuspectInRange(detectionRange, false);

            if (suspect != null) {
                double suspectDist = this.distanceTo(suspect);
                if (canSeeSuspect && suspectDist <= this.getNoticeableConfirmDistance(suspect)) {
                    this.lastKnownTargetPos = suspect.position();
                } else if (!canSeeSuspect && suspectDist <= this.getEffectiveAudibleRange(suspect)) {
                    this.lastKnownTargetPos = suspect.position();
                }
            } else if (seenCandidate != null && this.distanceTo(seenCandidate) <= this.getNoticeableConfirmDistance(seenCandidate)) {
                this.suspiciousTargetId = seenCandidate.getId();
                this.lastKnownTargetPos = seenCandidate.position();
                suspect = seenCandidate;
                canSeeSuspect = true;
            }

            Vec3 lookTarget = (suspect != null && (canSeeSuspect || this.suspiciousPauseTicks > 0))
                    ? suspect.position()
                    : (this.lastKnownTargetPos != null ? this.lastKnownTargetPos : this.suspiciousSoundPos);
            this.faceWorldPosSmooth(lookTarget, 0.24F);

            if (this.suspiciousPauseTicks > 0) {
                this.suspiciousPauseTicks--;
                this.getNavigation().stop();
                this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
            } else {
                this.suspiciousAdvancedSteps++;
                if (isStationary) {
                    this.suspiciousAdvanceTicks = Math.max(0, this.suspiciousAdvanceTicks - 2);
                } else {
                    this.advanceTowardSuspectedPos();
                }
            }

            LivingEntity confirmTarget = canSeeSuspect ? suspect : seenCandidate;
            if (confirmTarget != null && (confirmTarget == suspect ? canSeeSuspect : this.hasLineOfSight(confirmTarget)) && this.distanceTo(confirmTarget) <= detectionRange) {
                double dist = this.distanceTo(confirmTarget);
                double horizDist = Math.sqrt(this.distanceToSqr(confirmTarget.getX(), this.getY(), confirmTarget.getZ()));
                double heightDiff = confirmTarget.getY() - this.getY();
                boolean reflexContact = horizDist <= 1.65D && Math.abs(heightDiff) <= 1.5D;
                boolean wakeConfirmed = this.wokeFromSleepToAttack && this.suspiciousPauseTicks <= 0;
                boolean soundSightConfirmed = this.suspiciousFromSound && this.suspiciousPauseTicks <= 0;
                boolean closeConfirmedAfterAdvance = this.suspiciousPauseTicks <= 0
                        && (isStationary || this.suspiciousAdvancedSteps >= 8)
                        && dist <= this.getNoticeableConfirmDistance(confirmTarget);

                if (reflexContact || wakeConfirmed || soundSightConfirmed || closeConfirmedAfterAdvance) {
                    this.suspiciousPauseTicks = 0;
                    this.suspiciousAdvanceTicks = 0;
                    this.suspiciousAdvancedSteps = 0;
                    this.wokeFromSleepToAttack = false;
                    this.suspiciousFromSound = false;
                    this.triggerExclamationAlert(confirmTarget, true);
                    return;
                }
            }

            if (this.getAlertTicks() <= 1 && this.suspiciousPauseTicks <= 0 && this.suspiciousAdvanceTicks <= 0) {
                if (suspect != null) {
                    this.unconfirmedSuspectId = suspect.getId();
                    this.unconfirmedSuspectCooldown = 100;
                }
                this.clearAlertState();
                this.questionCooldown = 60;
            }
            return;
        }

        // 2. Recherche de cibles à portée visuelle ou auditive continue (mouvement non-furtif, échelonnée)
        if (((this.tickCount + this.getId()) & 3) != 0) {
            return;
        }
        List<LivingEntity> pool = (this.level() instanceof ServerLevel sl && this instanceof GoombaEntity)
                ? GoombaTickCache.getNonGoombaLiving(sl, this.getBoundingBox().inflate(detectionRange, 16.0D, detectionRange))
                : this.level().getEntitiesOfClass(
                        LivingEntity.class,
                        this.getBoundingBox().inflate(detectionRange, 16.0D, detectionRange),
                        e -> this.isValidAttackTarget(e)
                                && isWithinScanRange(e)
                                && this.distanceToSqr(e) <= detectionRange * detectionRange
                );
        double maxDistSq = detectionRange * detectionRange;
        LivingEntity candidate = null;
        double bestDistSq = Double.MAX_VALUE;
        for (LivingEntity e : pool) {
            double dSq = this.distanceToSqr(e);
            if (dSq <= maxDistSq && dSq < bestDistSq && this.isValidAttackTarget(e) && isWithinScanRange(e)) {
                bestDistSq = dSq;
                candidate = e;
            }
        }
        if (candidate == null) {
            return;
        }
        if (this.unconfirmedSuspectId != -1 && candidate.getId() == this.unconfirmedSuspectId && this.unconfirmedSuspectCooldown > 0) {
            return;
        }

        double dist = this.distanceTo(candidate);
        double horizDist = Math.sqrt(this.distanceToSqr(candidate.getX(), this.getY(), candidate.getZ()));
        double heightDiff = candidate.getY() - this.getY();
        boolean hasLoS = this.hasLineOfSight(candidate);

        Vec3 lookVec = Vec3.directionFromRotation(this.getXRot(), this.getYHeadRot()).normalize();
        Vec3 toTarget = candidate.getEyePosition().subtract(this.getEyePosition());
        double dot = toTarget.lengthSqr() > 0.0001D ? lookVec.dot(toTarget.normalize()) : 1.0D;

        boolean inPeripheralOrFrontCone = dot >= 0.15D;
        boolean isSneaking = (candidate instanceof Player player && (player.isShiftKeyDown() || player.isCrouching()));
        double audibleRange = this.getEffectiveAudibleRange(candidate);
        boolean soundHeard = dist <= audibleRange;

        if (hasLoS && horizDist <= 1.65D && Math.abs(heightDiff) <= 1.5D) {
            this.lastKnownTargetPos = candidate.position();
            this.triggerExclamationAlert(candidate, true);
            return;
        }

        if (this.questionCooldown <= 0) {
            double maxVisualDist = isSneaking ? 8.0D : detectionRange;
            boolean visualSpotted = hasLoS && inPeripheralOrFrontCone && dist <= maxVisualDist;
            if (visualSpotted || soundHeard) {
                this.lastKnownTargetPos = candidate.position();
                boolean heardOnly = soundHeard && !visualSpotted;
                this.suspiciousSoundPos = heardOnly ? candidate.position() : null;
                this.triggerQuestionAlert(candidate);
                this.suspiciousFromSound = heardOnly;
            }
        }
    }

    /** Liste non vide, première entité conservée en cas d'égalité. */
    protected <E extends Entity> E nearestEntity(List<E> entities) {
        E best = entities.get(0);
        double distance = distanceToSqr(best);
        for (int i = 1; i < entities.size(); i++) {
            E candidate = entities.get(i);
            double d = distanceToSqr(candidate);
            if (d < distance) {
                best = candidate;
                distance = d;
            }
        }
        return best;
    }

    public void consumePowerUpItem(ItemStack stack) {
        if (stack.isEmpty()) {
            return;
        }
        var item = stack.getItem();
        if (item == ModItems.SUPER_MUSHROOM.get()) {
            this.applyMobPowerUp("super_mushroom");
        } else if (item == ModItems.BLUE_MUSHROOM.get()) {
            this.applyMobPowerUp("blue_mushroom");
        } else if (item == ModItems.GOLDEN_MUSHROOM.get()) {
            this.applyMobPowerUp("golden_mushroom");
        } else if (item == ModItems.SUPER_STAR.get()) {
            this.applyMobPowerUp("super_star");
        } else if (item == ModItems.ONE_UP_MUSHROOM.get()) {
            this.applyMobPowerUp("one_up_mushroom");
        }
    }

    public void applyMobPowerUp(String powerUp) {
        if (this.level().isClientSide()) {
            return;
        }
        this.setMobPowerUp(powerUp);
        SoundEvent sfx = ModSounds.getPowerUpSound();
        float soundPitch = 1.0F;

        AttributeInstance maxHealthAttr = this.getAttribute(Attributes.MAX_HEALTH);
        if (maxHealthAttr != null) {
            maxHealthAttr.removeModifier(MOB_POWERUP_HEALTH_UUID);
        }

        if ("super_mushroom".equalsIgnoreCase(powerUp)) {
            this.setMobScale(this.baseScale * 1.7F);
            if (maxHealthAttr != null) {
                maxHealthAttr.addTransientModifier(new AttributeModifier(
                        MOB_POWERUP_HEALTH_UUID,
                        "Mario mob powerup health",
                        0.5D,
                        AttributeModifier.Operation.MULTIPLY_TOTAL
                ));
            }
            this.setHealth(Math.min(this.getMaxHealth(), this.getHealth() + 4.0F));
            soundPitch = 1.0F;
        } else if ("blue_mushroom".equalsIgnoreCase(powerUp)) {
            this.setMobScale(this.baseScale * 0.55F);
            soundPitch = 1.45F;
        } else if ("golden_mushroom".equalsIgnoreCase(powerUp)) {
            this.setMobScale(this.baseScale * 1.8F);
            if (maxHealthAttr != null) {
                maxHealthAttr.addTransientModifier(new AttributeModifier(
                        MOB_POWERUP_HEALTH_UUID,
                        "Mario mob powerup health",
                        1.0D,
                        AttributeModifier.Operation.MULTIPLY_TOTAL
                ));
            }
            this.setHealth(this.getMaxHealth());
            soundPitch = 1.1F;
        } else if ("super_star".equalsIgnoreCase(powerUp)) {
            this.starPowerTicks = 200;
            soundPitch = 1.25F;
        } else if ("one_up_mushroom".equalsIgnoreCase(powerUp)) {
            this.setHealth(this.getMaxHealth());
            soundPitch = 1.2F;
        } else {
            this.setMobScale(this.baseScale);
            return;
        }

        if (this.level() instanceof ServerLevel serverLevel) {
            this.level().playSound(null, this.getX(), this.getY(), this.getZ(), sfx, SoundSource.NEUTRAL, 1.0F, soundPitch);
            serverLevel.sendParticles(
                    ParticleTypes.COMPOSTER,
                    this.getX(),
                    this.getY() + (this.getBbHeight() * 0.5D),
                    this.getZ(),
                    15,
                    0.4D,
                    0.4D,
                    0.4D,
                    0.05D
            );
        }
    }

    public void loseMobPowerUp() {
        if (!this.hasMobPowerUp()) {
            return;
        }
        this.setMobPowerUp("none");
        this.starPowerTicks = 0;
        AttributeInstance maxHealthAttr = this.getAttribute(Attributes.MAX_HEALTH);
        if (maxHealthAttr != null) {
            maxHealthAttr.removeModifier(MOB_POWERUP_HEALTH_UUID);
            if (this.getHealth() > this.getMaxHealth()) {
                this.setHealth(this.getMaxHealth());
            }
        }
        this.setMobScale(this.baseScale);
        this.stompCooldown = 15;
        this.invulnerableTime = 15;

        if (this.level() instanceof ServerLevel serverLevel) {
            SoundEvent loseSfx = ModSounds.getPowerUpLoseSound();
            this.level().playSound(null, this.getX(), this.getY(), this.getZ(), loseSfx, SoundSource.NEUTRAL, 1.0F, 1.0F);
            serverLevel.sendParticles(
                    ParticleTypes.POOF,
                    this.getX(),
                    this.getY() + (this.getBbHeight() * 0.5D),
                    this.getZ(),
                    12,
                    0.35D,
                    0.35D,
                    0.35D,
                    0.05D
            );
        }
    }

    public void broadcastQuestionSound() {
        if (this.level().isClientSide() || this.questionSoundCooldown > 0) {
            return;
        }
        String questionSound = (this.definition != null && this.definition.sounds != null && !this.definition.sounds.question.isBlank())
                ? this.definition.sounds.question
                : "entity.mario.question";
        SoundEvent event = ModSounds.getOrNull(questionSound);
        if (event == null) {
            return;
        }

        // Calcule le volume dynamique selon la distance au joueur le plus proche :
        // Plus la distance est grande, plus le volume est amplifié (jusqu'à 3.6F / portée ~58 blocs)
        // pour que le joueur éloigné entende distinctement qu'il pénètre sur un terrain délicat !
        Player nearestPlayer = this.level().getNearestPlayer(this, 64.0D);
        double dist = nearestPlayer != null ? this.distanceTo(nearestPlayer) : 16.0D;
        float volume;
        if (dist <= 4.0D) {
            volume = 1.35F;
        } else {
            volume = (float) Math.min(3.6F, 1.35F + ((dist - 4.0D) / 11.0D));
        }

        double soundY = this.getY() + this.getTowerTotalHeight() + 0.45D;
        this.level().playSound(null, this.getX(), soundY, this.getZ(), event, SoundSource.HOSTILE, volume, 1.0F);

        // Anti-spam absolu : cooldown sur cette entité, toute sa tour et toute la meute dans 24 blocs !
        this.questionSoundCooldown = 55;
        DataDrivenMarioEntity current = this.getTowerBottomGoomba();
        int safety = 0;
        while (current != null && safety++ < MAX_TOWER_TRAVERSAL) {
            current.questionSoundCooldown = 55;
            if (!current.getPassengers().isEmpty() && current.getPassengers().get(0) instanceof DataDrivenMarioEntity nextGoomba) {
                current = nextGoomba;
            } else {
                break;
            }
        }
        List<DataDrivenMarioEntity> nearbyPack = this.level().getEntitiesOfClass(
                DataDrivenMarioEntity.class,
                this.getBoundingBox().inflate(24.0D, 16.0D, 24.0D),
                e -> e != this && this.isSamePackSpecies(e)
        );
        for (DataDrivenMarioEntity ally : nearbyPack) {
            ally.questionSoundCooldown = Math.max(ally.questionSoundCooldown, 45);
        }
    }

    public void broadcastExclamationSound() {
        if (this.level().isClientSide() || this.aggroSoundCooldown > 0) {
            return;
        }
        String exclamationSound = (this.definition != null && this.definition.sounds != null && !this.definition.sounds.exclamation.isBlank())
                ? this.definition.sounds.exclamation
                : "entity.mario.exclamation";
        SoundEvent event = ModSounds.getOrNull(exclamationSound);
        if (event == null) {
            return;
        }

        Player nearestPlayer = this.level().getNearestPlayer(this, 64.0D);
        double dist = nearestPlayer != null ? this.distanceTo(nearestPlayer) : 16.0D;
        float volume;
        if (dist <= 4.0D) {
            volume = 1.45F;
        } else {
            volume = (float) Math.min(3.6F, 1.45F + ((dist - 4.0D) / 11.0D));
        }

        double soundY = this.getY() + this.getTowerTotalHeight() + 0.45D;
        float pitch = 0.92F + this.random.nextFloat() * 0.16F;
        this.level().playSound(null, this.getX(), soundY, this.getZ(), event, SoundSource.HOSTILE, volume, pitch);

        // Anti-spam sur cette entité et les passagers de sa propre tour uniquement
        // (les autres Goombas de la meute crient aussi en chaîne lors de l'alerte générale)
        this.aggroSoundCooldown = 45;
        DataDrivenMarioEntity current = this.getTowerBottomGoomba();
        int safety = 0;
        while (current != null && safety++ < MAX_TOWER_TRAVERSAL) {
            current.aggroSoundCooldown = 45;
            if (!current.getPassengers().isEmpty() && current.getPassengers().get(0) instanceof DataDrivenMarioEntity nextGoomba) {
                current = nextGoomba;
            } else {
                break;
            }
        }
    }

    public void triggerQuestionAlert() {
        DataDrivenMarioEntity bottom = this.getTowerBottomGoomba();
        if (bottom != this) {
            bottom.triggerQuestionAlert();
            return;
        }
        if (this.isCrushed() || this.entityData.get(DATA_IS_CHASING) || this.getTarget() != null) {
            return;
        }
        // Si déjà en phase d'interrogation active, ne pas réinitialiser les ticks ni rejouer le SFX
        if (this.getAlertState() == ALERT_QUESTION && this.getAlertTicks() > 0) {
            return;
        }
        this.suspiciousTargetId = -1;
        this.suspiciousPauseTicks = QUESTION_PAUSE_TICKS;
        this.suspiciousAdvanceTicks = 120;
        this.suspiciousAdvancedSteps = 0;
        this.suspiciousFromSound = false;
        this.wokeFromSleepToAttack = false;
        this.ambientQuirkActiveTicks = 0;
        this.entityData.set(DATA_ALERT_STATE, ALERT_QUESTION);
        this.entityData.set(DATA_ALERT_TICKS, QUESTION_DURATION_TICKS);
        onSuspicion();
        this.getNavigation().stop();
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);

        this.triggerTowerQuirkAnim();
        this.broadcastQuestionSound();
    }

    public void triggerQuestionAlert(LivingEntity suspect) {
        if (!this.isValidAttackTarget(suspect)) {
            return;
        }
        DataDrivenMarioEntity bottom = this.getTowerBottomGoomba();
        if (bottom != this) {
            bottom.triggerQuestionAlert(suspect);
            return;
        }
        if (this.isCrushed() || this.entityData.get(DATA_IS_CHASING) || this.getTarget() != null) {
            return;
        }
        // Si déjà en phase d'interrogation active, on met juste à jour l'ID du suspect sans relancer le son ni le timer
        if (this.getAlertState() == ALERT_QUESTION && this.getAlertTicks() > 0) {
            this.suspiciousTargetId = suspect.getId();
            return;
        }
        this.suspiciousTargetId = suspect.getId();
        this.suspiciousPauseTicks = QUESTION_PAUSE_TICKS;
        this.suspiciousAdvanceTicks = 120;
        this.suspiciousAdvancedSteps = 0;
        this.suspiciousFromSound = false;
        this.wokeFromSleepToAttack = false;
        if (this.lastKnownTargetPos == null) {
            this.lastKnownTargetPos = suspect.position();
        }
        this.ambientQuirkActiveTicks = 0;
        this.entityData.set(DATA_ALERT_STATE, ALERT_QUESTION);
        this.entityData.set(DATA_ALERT_TICKS, QUESTION_DURATION_TICKS);
        onSuspicion();
        this.getNavigation().stop();
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);

        // Propage le signal de suspicion à tous les Goombas de la tour
        DataDrivenMarioEntity currentQ = this;
        int safetyQ = 0;
        while (!currentQ.getPassengers().isEmpty()
                && currentQ.getPassengers().get(0) instanceof DataDrivenMarioEntity passengerGoomba
                && safetyQ++ < MAX_TOWER_TRAVERSAL) {
            passengerGoomba.suspiciousTargetId = suspect.getId();
            passengerGoomba.ambientQuirkActiveTicks = 0;
            currentQ = passengerGoomba;
        }

        // Joue l'animation "quirk" superposée avec "idle" sur le Goomba (et sur les Goombas de sa tour) !
        this.triggerTowerQuirkAnim();
        this.broadcastQuestionSound();
    }

    public void triggerExclamationAlert(LivingEntity target, boolean alertNearbyPack) {
        if (!this.isValidAttackTarget(target)) {
            return;
        }
        boolean hasPackIntel = this.packIntelTicks > 0 && this.packIntelTargetId == target.getId();
        double maxRange = hasPackIntel ? 64.0D : this.getGoombaDetectionRange();
        if (this.distanceToSqr(target) > maxRange * maxRange) {
            return;
        }
        if (!this.canPhaseThroughWalls() && !hasPackIntel && !this.hasGoombaSight(target)) {
            return;
        }
        DataDrivenMarioEntity bottom = this.getTowerBottomGoomba();
        if (bottom != this) {
            bottom.triggerExclamationAlert(target, alertNearbyPack);
            return;
        }
        if (this.isCrushed()) {
            return;
        }
        onTargetAlert();

        Vec3 targetPos = target.position();
        Vec3 targetVel = target.getDeltaMovement();
        this.lastKnownTargetPos = targetPos;
        this.packIntelTargetId = target.getId();
        this.packIntelTargetPos = targetPos;
        this.packIntelTargetVel = targetVel != null ? targetVel : Vec3.ZERO;
        this.packIntelTicks = Math.max(this.packIntelTicks, 200);
        this.setObservedEntityId(target.getId());
        this.setObservedBlockPos(target.blockPosition());

        // Si ce Goomba est déjà en état d'alerte '!', ou s'il poursuit déjà activement cette cible
        // (sans être en train de résoudre un doute '?'), il est déjà pleinement engagé en combat !
        // Les sauts, changements d'altitude ou mouvements de la cible ne doivent JAMAIS relancer le saut d'arrêt,
        // ni rejouer l'animation de surprise ("surprised") ou le SFX d'alerte.
        if (this.getAlertState() == ALERT_EXCLAMATION) {
            if (alertNearbyPack) {
                this.broadcastTargetIntelToPack(target);
            }
            return;
        }
        if (this.entityData.get(DATA_IS_CHASING)
                && this.getTarget() == target
                && this.getAlertState() != ALERT_QUESTION) {
            if (alertNearbyPack) {
                this.broadcastTargetIntelToPack(target);
            }
            return;
        }
        // Anti-boucle d'exclamation sur dégâts répétés (ex: gaz, poison, feu) :
        // si le Goomba s'est déjà exclamé face à cette même cible récemment, il reprend la poursuite sans se figer !
        if (this.lastExclamationCooldownTicks > 0 && this.lastExclamationTargetId == target.getId()) {
            this.entityData.set(DATA_IS_CHASING, true);
            this.setTarget(target);
            if (alertNearbyPack) {
                this.broadcastTargetIntelToPack(target);
            }
            return;
        }

        this.lastExclamationTargetId = target.getId();
        this.lastExclamationCooldownTicks = 120;
        this.suspiciousTargetId = -1;
        this.suspiciousPauseTicks = 0;
        this.suspiciousAdvanceTicks = 0;
        this.suspiciousAdvancedSteps = 0;
        this.suspiciousFromSound = false;
        this.wokeFromSleepToAttack = false;
        this.suspiciousSoundPos = null;
        this.ambientQuirkActiveTicks = 0;
        this.quirkDurationTicks = 0;
        this.entityData.set(DATA_IS_QUIRK, false);
        this.entityData.set(DATA_IS_CHASING, true);
        this.setTarget(target);
        this.entityData.set(DATA_ALERT_STATE, ALERT_EXCLAMATION);
        this.entityData.set(DATA_ALERT_TICKS, EXCLAMATION_DURATION_TICKS);
        this.goombaAlertHopTicks = alertHopDuration();

        // Propage immédiatement l'état d'aggro, la cible et le regard de la cible à TOUS les Goombas de la tour !
        DataDrivenMarioEntity currentE = this;
        int safetyE = 0;
        while (!currentE.getPassengers().isEmpty()
                && currentE.getPassengers().get(0) instanceof DataDrivenMarioEntity passengerGoomba
                && safetyE++ < MAX_TOWER_TRAVERSAL) {
            passengerGoomba.lastKnownTargetPos = targetPos;
            passengerGoomba.packIntelTargetId = target.getId();
            passengerGoomba.packIntelTargetPos = targetPos;
            passengerGoomba.packIntelTargetVel = this.packIntelTargetVel;
            passengerGoomba.packIntelTicks = Math.max(passengerGoomba.packIntelTicks, 200);
            passengerGoomba.setObservedEntityId(target.getId());
            passengerGoomba.setObservedBlockPos(target.blockPosition());
            passengerGoomba.entityData.set(DATA_IS_CHASING, true);
            passengerGoomba.setTarget(target);
            passengerGoomba.suspiciousTargetId = -1;
            passengerGoomba.ambientQuirkActiveTicks = 0;
            passengerGoomba.quirkDurationTicks = 0;
            passengerGoomba.entityData.set(DATA_IS_QUIRK, false);
            passengerGoomba.onTargetAlert();
            currentE = passengerGoomba;
        }

        // Tourne immédiatement le Goomba vers la cible et joue son animation "surprised" !
        double dx = target.getX() - this.getX();
        double dz = target.getZ() - this.getZ();
        float targetYaw = (float) (Math.atan2(dz, dx) * (180.0D / Math.PI)) - 90.0F;
        this.setYRot(targetYaw);
        this.yBodyRot = targetYaw;
        this.yHeadRot = targetYaw;

        this.getNavigation().stop();
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
        this.triggerTowerSurprisedAnim();

        this.broadcastExclamationSound();

        if (alertNearbyPack) {
            this.broadcastTargetIntelToPack(target);
        }
    }

    @Override
    protected boolean suppressMovingAnimation() {
        if (this.isCrushed()) return true;
        int st = this.getGoombaState();
        return st == GOOMBA_STATE_STUNNED || st == GOOMBA_STATE_FACEPLANT || st == GOOMBA_STATE_SLEEPING;
    }

    @Override
    public void playActionAnim(String animName) {
        if ("attack".equals(animName) && !this.isGoomba()) {
            return;
        }
        super.playActionAnim(animName);
    }

    @Override
    public void playQuirkAnim() {
        if (!this.level().isClientSide()) {
            if (!this.isGoomba()) {
                return;
            }
            // RÈGLE D'OR : Dans une tour, SEUL celui au sommet peut jouer "quirk" !
            if (this.isInGoombaTower() && this.getTowerTopGoomba() != this) {
                return;
            }
            this.entityData.set(DATA_IS_QUIRK, true);
            this.quirkDurationTicks = 50;
            super.playQuirkAnim();
        }
    }

    private void triggerTowerQuirkAnim() {
        // Dans une tour, SEUL celui au sommet peut jouer "quirk" !
        DataDrivenMarioEntity top = this.getTowerTopGoomba();
        if (top != null) {
            top.playQuirkAnim();
        }
    }

    protected void triggerTowerSurprisedAnim() {
    }

    protected void tickStationaryAlertCountdown() {
        if (this.getAlertState() == ALERT_QUESTION) {
            if (this.suspiciousPauseTicks > 0) {
                this.suspiciousPauseTicks--;
            }
            this.suspiciousAdvanceTicks = 0;
        }
    }

    protected void clearAlertState() {
        this.suspiciousTargetId = -1;
        this.suspiciousPauseTicks = 0;
        this.suspiciousAdvanceTicks = 0;
        this.suspiciousAdvancedSteps = 0;
        this.suspiciousFromSound = false;
        this.wokeFromSleepToAttack = false;
        this.suspiciousSoundPos = null;
        this.entityData.set(DATA_ALERT_STATE, ALERT_NONE);
        this.entityData.set(DATA_ALERT_TICKS, 0);
        onAlertCleared();
        this.packIntelTicks = 0;
        this.packIntelTargetPos = null;
        this.packIntelTargetVel = Vec3.ZERO;
        this.packIntelTargetId = -1;
        this.packIntelSpotterId = -1;
        this.unseenCombatTicks = 0;
        if (this.ambientQuirkActiveTicks <= 0) {
            this.quirkDurationTicks = 0;
            this.entityData.set(DATA_IS_QUIRK, false);
        }

        DataDrivenMarioEntity currentC = this;
        int safetyC = 0;
        while (!currentC.getPassengers().isEmpty()
                && currentC.getPassengers().get(0) instanceof DataDrivenMarioEntity passengerGoomba
                && safetyC++ < MAX_TOWER_TRAVERSAL) {
            passengerGoomba.suspiciousTargetId = -1;
            passengerGoomba.entityData.set(DATA_ALERT_STATE, ALERT_NONE);
            passengerGoomba.entityData.set(DATA_ALERT_TICKS, 0);
            passengerGoomba.packIntelTicks = 0;
            passengerGoomba.packIntelTargetPos = null;
            passengerGoomba.packIntelTargetVel = Vec3.ZERO;
            passengerGoomba.packIntelTargetId = -1;
            passengerGoomba.packIntelSpotterId = -1;
            if (passengerGoomba.ambientQuirkActiveTicks <= 0) {
                passengerGoomba.quirkDurationTicks = 0;
                passengerGoomba.entityData.set(DATA_IS_QUIRK, false);
            }
            currentC = passengerGoomba;
        }
    }

    private void tickContactDamage() {
        if (this.isCrushed() || (this.entityData.get(DATA_IN_SHELL) && !this.entityData.get(DATA_SHELL_SPINNING))) {
            return;
        }
        boolean isGhostMob = this.definition != null && this.definition.behavior != null
                && "ghost".equalsIgnoreCase(this.definition.behavior.ai_type);
        if (isGhostMob && this.entityData.get(DATA_IS_SHY)) {
            return;
        }
        net.minecraft.world.phys.AABB contactBox = this.getBoundingBox().inflate(0.06D);
        List<LivingEntity> collidingTargets;
        if (this.level() instanceof ServerLevel sl && this instanceof GoombaEntity) {
            List<LivingEntity> pool = GoombaTickCache.getNonGoombaLiving(sl, contactBox);
            if (pool.isEmpty()) return;
            collidingTargets = pool;
        } else {
            collidingTargets = this.level().getEntitiesOfClass(
                    LivingEntity.class,
                    contactBox,
                    e -> this.isValidAttackTarget(e) && (!isGhostMob || e instanceof Player)
            );
        }
        for (LivingEntity victim : collidingTargets) {
            if (!this.isValidAttackTarget(victim) || (isGhostMob && !(victim instanceof Player))) {
                continue;
            }
            // Si le joueur est au-dessus de la ligne de Stomp (ou en période de grâce de rebond, ou en Charge au sol),
            // il écrase le mob et ne subit JAMAIS de dégâts de contact !
            if (victim instanceof Player playerVictim) {
                DataDrivenMarioEntity topOfTower = this.getTowerTopGoomba();
                boolean inStompGrace = playerVictim instanceof net.mario.mario_overworld.util.MarioPlayerCoinAccess coinAccess
                        && (coinAccess.mario_overworld$isGroundPounding() || coinAccess.mario_overworld$getStompGraceTicks() > 0);
                if (this.definition.behavior.stompable
                        && (this.stompCooldown > 0
                        || topOfTower.stompCooldown > 0
                        || inStompGrace
                        || this.isPlayerStompingFromAbove(playerVictim))) {
                    if (!this.isCrushed() && this.stompCooldown <= 0 && this.isPlayerStompingFromAbove(playerVictim)) {
                        this.onStompedBy(playerVictim);
                    }
                    continue;
                }
            }
            float damage = (float) this.getAttributeValue(Attributes.ATTACK_DAMAGE);
            String mobPowerUp = this.getMobPowerUp();
            if ("super_star".equalsIgnoreCase(mobPowerUp)) {
                damage += 8.0F;
            } else if ("golden_mushroom".equalsIgnoreCase(mobPowerUp)) {
                damage += 3.0F;
            } else if ("super_mushroom".equalsIgnoreCase(mobPowerUp)) {
                damage += 2.0F;
            }
            if (victim.hurt(this.damageSources().mobAttack(this), damage)) {
                this.contactDamageCooldown = 10;
                this.goombaTacklingTicks = 0;
                if (this.retaliationTargetId == victim.getId()) {
                    this.retaliationTicks = Math.max(this.retaliationTicks, 240);
                }
                if (this.definition != null && this.definition.sounds != null) {
                    this.playConfiguredSound(this.definition.sounds.attack, 1.0F, 1.0F);
                }
                // Si le Goomba est en pleine poursuite / sprint rush ("DATA_IS_CHASING"), AUCUN recul arrière !
                // Il colle à sa cible pour continuer de lui foncer dessus et ré-attaquer immédiatement.
                if (!this.entityData.get(DATA_IS_CHASING)) {
                    DataDrivenMarioEntity base = this.getTowerBottomGoomba();
                    Vec3 away = base.position().subtract(victim.position()).multiply(1.0D, 0.0D, 1.0D);
                    if (away.lengthSqr() > 0.001D) {
                        Vec3 recoil = away.normalize().scale(0.18D);
                        base.setDeltaMovement(recoil.x, base.getDeltaMovement().y, recoil.z);
                    }
                }
            }
        }
    }

    private boolean canPlayerSeeGhost(Player player) {
        Vec3 eyePos = player.getEyePosition();
        Vec3 ghostCenter = this.getBoundingBox().getCenter();
        Vec3 toGhost = ghostCenter.subtract(eyePos).normalize();
        Vec3 playerLook = player.getViewVector(1.0F).normalize();

        if (playerLook.dot(toGhost) <= 0.35D) {
            return false;
        }

        if (player.hasLineOfSight(this)) {
            return true;
        }

        HitResult hit = this.level().clip(new ClipContext(
                eyePos,
                ghostCenter,
                ClipContext.Block.VISUAL,
                ClipContext.Fluid.NONE,
                player
        ));
        return hit.getType() == HitResult.Type.MISS
                || hit.getLocation().distanceToSqr(ghostCenter) <= 1.5D;
    }

    private void tickGhostBehavior() {
        if (!this.level().isDay()) {
            this.existedAtNight = true;
        }

        // 1. Si le Boo était là pendant la nuit et que le jour se lève : il fait son animation "shy" et disparaît après 5 à 10s !
        // (Cela évite qu'un Boo invoqué avec un œuf de spawn en pleine journée pour tester soit bloqué en "shy" en permanence)
        if (this.definition.behavior.vanish_in_daylight && this.existedAtNight && this.level().isDay()) {
            this.entityData.set(DATA_IS_SHY, true);
            this.entityData.set(DATA_IS_CHASING, false);
            this.getNavigation().stop();
            this.setDeltaMovement(Vec3.ZERO);

            int limitTicks = this.vanishAfterWatchedTicks > 0 ? this.vanishAfterWatchedTicks : 140;
            this.watchedTicks++;
            if (this.watchedTicks >= limitTicks) {
                this.vanishWithSilentSmoke();
            }
            return;
        }

        double detectionRange = this.hostileDetectionRange > 0.0F
                ? this.hostileDetectionRange
                : (this.definition.stats != null ? this.definition.stats.follow_range : 12.0D);
        double maxDistSq = detectionRange * detectionRange;

        // Cible uniquement les joueurs en Survie / Aventure dans le rayon de détection du Boo (5 à 15 blocs)
        List<Player> nearbyPlayers = this.level().getEntitiesOfClass(
                Player.class,
                this.getBoundingBox().inflate(detectionRange),
                p -> !p.isSpectator() && !p.isCreative() && p.isAlive() && this.distanceToSqr(p) <= maxDistSq
        );

        Player nearestPlayer = null;
        double closestDistSq = Double.MAX_VALUE;
        for (Player p : nearbyPlayers) {
            double d = this.distanceToSqr(p);
            if (d < closestDistSq) {
                closestDistSq = d;
                nearestPlayer = p;
            }
        }

        if (nearestPlayer != null) {
            // Joue le rire d'aggro du Boo lorsqu'il repère le joueur !
            if (!this.hasGhostAggro) {
                this.hasGhostAggro = true;
                if (this.aggroSoundCooldown <= 0 && this.definition.sounds != null) {
                    this.playConfiguredSound(this.definition.sounds.aggro, 0.45F, 0.95F + this.random.nextFloat() * 0.1F);
                    this.aggroSoundCooldown = 100;
                }
            }

            boolean isWatched = this.canPlayerSeeGhost(nearestPlayer);

            // Tourne toujours le Boo vers le joueur
            double dx = nearestPlayer.getX() - this.getX();
            double dz = nearestPlayer.getZ() - this.getZ();
            float targetYaw = (float) (Math.atan2(dz, dx) * (180.0D / Math.PI)) - 90.0F;
            this.setYRot(targetYaw);
            this.yBodyRot = targetYaw;
            this.yHeadRot = targetYaw;

            this.entityData.set(DATA_IS_SHY, isWatched);

            if (isWatched) {
                // Le joueur regarde le Boo : il se fige sur place et joue "shy"
                this.entityData.set(DATA_IS_CHASING, false);
                this.getNavigation().stop();
                this.setDeltaMovement(Vec3.ZERO);

                // Compte à rebours de disparition (5 à 10 secondes d'observation)
                if (this.vanishAfterWatchedTicks > 0) {
                    this.watchedTicks++;
                    if (this.watchedTicks >= this.vanishAfterWatchedTicks) {
                        this.vanishWithSilentSmoke();
                    }
                }
            } else {
                // Dès que le joueur arrête de regarder le Boo, son timer de disparition repart immédiatement à 0 !
                this.watchedTicks = 0;

                // Le joueur a le dos tourné : les Boos l'encerclent et viennent toucher sa hitbox directement !
                double dist = Math.sqrt(closestDistSq);
                Vec3 targetPos = this.computeEncirclementTarget(nearestPlayer, dist);
                Vec3 toTarget = targetPos.subtract(this.position());
                if (toTarget.lengthSqr() > 0.01D) {
                    this.entityData.set(DATA_IS_CHASING, true);
                    double speed = (this.getTargetRunSpeed() / 20.0D) * this.getMobScale();
                    this.setDeltaMovement(toTarget.normalize().scale(speed));
                } else {
                    this.entityData.set(DATA_IS_CHASING, false);
                    this.setDeltaMovement(Vec3.ZERO);
                }
            }
        } else {
            // Aucun joueur en Survie à proximité (ex: joueur en Créatif) :
            // Les Boos naviguent tranquillement entre eux avec un rythme de groupe sans trop s'éloigner !
            this.hasGhostAggro = false;
            this.watchedTicks = 0;
            this.tickGhostGroupWander();
        }
    }

    /**
     * Fait naviguer tranquillement les Boos ensemble selon un rythme de groupe (cohésion + séparation + altitude douce)
     * lorsqu'ils ne poursuivent pas de joueur en Survie (ex: en mode Créatif).
     */
    private void tickGhostGroupWander() {
        this.entityData.set(DATA_IS_SHY, false);
        this.entityData.set(DATA_IS_CHASING, false);

        if (this.wanderChangeTimer <= 0) {
            this.wanderChangeTimer = 50 + this.random.nextInt(60);
            this.wanderHeadingRad += (this.random.nextDouble() - 0.5D) * (Math.PI * 0.65D);
        } else {
            this.wanderChangeTimer--;
        }

        List<DataDrivenMarioEntity> groupBoos = this.level().getEntitiesOfClass(
                DataDrivenMarioEntity.class,
                this.getBoundingBox().inflate(18.0D),
                e -> e.isAlive() && e.getType() == this.getType()
        );

        Vec3 groupCenter = this.position();
        double sharedHeading = this.wanderHeadingRad;
        Vec3 separation = Vec3.ZERO;

        if (groupBoos.size() > 1) {
            groupBoos.sort(Comparator.comparingInt(Entity::getId));
            DataDrivenMarioEntity leader = groupBoos.get(0);
            // Tous les Boos du groupe suivent le rythme général du leader avec une légère ondulation individuelle
            sharedHeading = leader.wanderHeadingRad + Math.sin((this.tickCount + this.getId() * 17) * 0.04D) * 0.4D;

            double sumX = 0.0D;
            double sumY = 0.0D;
            double sumZ = 0.0D;
            for (DataDrivenMarioEntity mate : groupBoos) {
                sumX += mate.getX();
                sumY += mate.getY();
                sumZ += mate.getZ();

                if (mate != this) {
                    Vec3 away = this.position().subtract(mate.position());
                    double dist = away.length();
                    if (dist > 0.001D && dist < 1.8D) {
                        separation = separation.add(away.normalize().scale((1.8D - dist) * 0.65D));
                    }
                }
            }
            groupCenter = new Vec3(sumX / groupBoos.size(), sumY / groupBoos.size(), sumZ / groupBoos.size());
        }

        // Direction de croisière du groupe
        Vec3 moveDir = new Vec3(Math.cos(sharedHeading), 0.0D, Math.sin(sharedHeading));

        // Force de cohésion : empêche un Boo de s'éloigner à plus de ~3.8 blocs du cœur de son groupe
        Vec3 toCenter = groupCenter.subtract(this.position());
        double distToCenter = toCenter.horizontalDistance();
        if (distToCenter > 3.2D) {
            double pullStrength = Math.min(1.4D, (distToCenter - 3.2D) * 0.35D);
            moveDir = moveDir.add(toCenter.normalize().scale(pullStrength));
        }

        // Ajoute l'espacement doux entre Boos proches
        moveDir = moveDir.add(separation);

        // Maintient une altitude agréable (entre 1.5 et 3.5 blocs au-dessus du sol) avec un léger flottement sinusoïdal
        BlockPos groundPos = this.level().getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, this.blockPosition());
        double desiredY = groundPos.getY() + 2.0D + Math.sin((this.tickCount + this.getId() * 13) * 0.06D) * 0.45D;
        double verticalCorrection = Mth.clamp((desiredY - this.getY()) * 0.15D, -0.25D, 0.25D);

        Vec3 finalDir = new Vec3(moveDir.x, verticalCorrection, moveDir.z);
        if (finalDir.lengthSqr() > 0.001D) {
            finalDir = finalDir.normalize();
        }

        double wanderSpeed = (this.getTargetWalkSpeed() / 20.0D) * this.getMobScale();
        Vec3 newVelocity = this.getDeltaMovement().scale(0.75D).add(finalDir.scale(wanderSpeed * 0.25D));
        this.setDeltaMovement(newVelocity);

        if (newVelocity.horizontalDistanceSqr() > 0.0002D) {
            float targetYaw = (float) (Math.atan2(newVelocity.z, newVelocity.x) * (180.0D / Math.PI)) - 90.0F;
            float smoothYaw = Mth.rotLerp(0.18F, this.getYRot(), targetYaw);
            this.setYRot(smoothYaw);
            this.yBodyRot = smoothYaw;
            this.yHeadRot = smoothYaw;
        }
    }

    /**
     * Calcule une trajectoire d'encerclement autour du joueur lorsque plusieurs Boos attaquent ensemble,
     * afin que le joueur ne puisse jamais tous les regarder en même temps !
     */
    private Vec3 computeEncirclementTarget(Player targetPlayer, double currentDist) {
        Vec3 playerCenter = new Vec3(targetPlayer.getX(), targetPlayer.getY() + 0.5D, targetPlayer.getZ());

        if (this.definition.behavior == null || !this.definition.behavior.encircle_player || currentDist <= 3.5D) {
            return playerCenter;
        }

        List<DataDrivenMarioEntity> packMembers = this.level().getEntitiesOfClass(
                DataDrivenMarioEntity.class,
                targetPlayer.getBoundingBox().inflate(24.0D),
                e -> e.isAlive() && e.getType() == this.getType()
        );

        if (packMembers.size() <= 1) {
            return playerCenter;
        }

        packMembers.sort(Comparator.comparingInt(Entity::getId));
        int myIndex = packMembers.indexOf(this);
        if (myIndex < 0) {
            myIndex = 0;
        }

        // Répartit les Boos en cercle (ex: 120° d'écart à 3 Boos, 90° d'écart à 4 Boos) autour du joueur
        double desiredAngle = (2.0D * Math.PI * myIndex) / packMembers.size();
        double ringRadius = Math.min(currentDist * 0.65D, 4.5D);

        double offsetX = Math.cos(desiredAngle) * ringRadius;
        double offsetZ = Math.sin(desiredAngle) * ringRadius;

        return playerCenter.add(offsetX, 0.0D, offsetZ);
    }

    /**
     * Fait disparaître le Boo sans mourir, avec son cri de disparition et un nuage de fumée d'explosion.
     */
    private void vanishWithSilentSmoke() {
        if (this.definition != null && this.definition.sounds != null && !this.definition.sounds.vanish.isBlank()) {
            this.playConfiguredSound(this.definition.sounds.vanish, 0.45F, 1.0F);
        }
        if (this.level() instanceof ServerLevel serverLevel) {
            serverLevel.sendParticles(
                    ParticleTypes.EXPLOSION,
                    this.getX(),
                    this.getY() + (this.getBbHeight() * 0.5D),
                    this.getZ(),
                    2,
                    0.15D,
                    0.15D,
                    0.15D,
                    0.0D
            );
            serverLevel.sendParticles(
                    ParticleTypes.POOF,
                    this.getX(),
                    this.getY() + (this.getBbHeight() * 0.5D),
                    this.getZ(),
                    25,
                    0.35D,
                    0.35D,
                    0.35D,
                    0.04D
            );
        }
        this.discard();
    }

    private void tickShellPhysics() {
        this.getNavigation().stop();
        if (this.entityData.get(DATA_SHELL_SPINNING)) {
            if (this.horizontalCollision) {
                this.shellVelocity = new Vec3(-this.shellVelocity.x, this.shellVelocity.y, -this.shellVelocity.z);
                if (this.definition != null && this.definition.sounds != null) {
                    this.playConfiguredSound(this.definition.sounds.stomp, 0.8F, 1.2F);
                }
            }
            this.setDeltaMovement(this.shellVelocity.x, this.getDeltaMovement().y, this.shellVelocity.z);

            if (!this.level().isClientSide()) {
                List<LivingEntity> hitEntities = this.level().getEntitiesOfClass(
                        LivingEntity.class,
                        this.getBoundingBox().inflate(0.25D),
                        e -> e != this && e.isAlive()
                );
                for (LivingEntity victim : hitEntities) {
                    victim.hurt(this.damageSources().mobAttack(this), 6.0F);
                }
            }
        } else {
            // La carapace immobile reste sur place pour permettre au joueur de faire Clic Droit et la ramasser !
            this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
        }
    }

    public void onStompedBy(Player player) {
        if (this.level().isClientSide() || this.isCrushed() || this.stompCooldown > 0) {
            return;
        }

        // Si le Goomba a l'Étoile (Super Star), il est invincible et inflige des dégâts au joueur qui tente de lui sauter dessus !
        if ("super_star".equalsIgnoreCase(this.getMobPowerUp())) {
            this.stompCooldown = 12;
            player.hurt(this.damageSources().mobAttack(this), 6.0F);
            Vec3 knock = player.position().subtract(this.position()).normalize().scale(0.5D);
            player.setDeltaMovement(knock.x, 0.4D, knock.z);
            player.hurtMarked = true;
            return;
        }

        // Si le Goomba a un Super Champignon (ou autre power-up multi-stades) :
        // Le 1er saut lui retire son power-up (dégonflement / son lose / délai d'invulnérabilité) !
        // Le joueur rebondit normalement, et le Goomba n'est PAS écrasé.
        if (this.hasMobPowerUp()) {
            this.stompCooldown = 15;
            if (player instanceof net.mario.mario_overworld.util.MarioPlayerCoinAccess graceAccess) {
                graceAccess.mario_overworld$setStompGraceTicks(12);
            }
            double bounce = this.definition.behavior.stomp_bounce > 0 ? this.definition.behavior.stomp_bounce : 0.50D;
            if (net.mario.mario_overworld.powerup.MarioPowerUpManager.isMiniMario(player)) {
                bounce *= 1.55D;
            } else if (net.mario.mario_overworld.powerup.MarioPowerUpManager.hasActivePowerUp(player)) {
                bounce *= 1.25D;
            }
            Vec3 motion = player.getDeltaMovement();
            player.setDeltaMovement(motion.x, bounce, motion.z);
            player.fallDistance = 0.0F;
            player.hurtMarked = true;
            if (!this.level().isClientSide() && player instanceof ServerPlayer serverPlayer) {
                serverPlayer.connection.send(new ClientboundSetEntityMotionPacket(serverPlayer));
            }
            this.loseMobPowerUp();
            return;
        }

        this.stompCooldown = 10;

        if (player instanceof net.mario.mario_overworld.util.MarioPlayerCoinAccess graceAccess) {
            graceAccess.mario_overworld$setStompGraceTicks(10);
        }

        boolean groundPounding = player instanceof net.mario.mario_overworld.util.MarioPlayerCoinAccess coinAccess
                && coinAccess.mario_overworld$isGroundPounding()
                && !this.definition.behavior.shell_on_stomp;

        if (groundPounding && player instanceof net.mario.mario_overworld.util.MarioPlayerCoinAccess coinAccess) {
            // En Charge au sol (Ground Pound), comme pour les briques vides :
            // Le joueur pulvérise le Goomba et CONTINUE sa descente verticale à travers toute la tour de Goombas !
            coinAccess.mario_overworld$resetGroundPoundPeakY(player.getY());
            player.setDeltaMovement(0.0D, -1.4D, 0.0D);
            player.fallDistance = 0.0F;
            player.hurtMarked = true;
        } else {
            double bounce = this.definition.behavior.stomp_bounce > 0 ? this.definition.behavior.stomp_bounce : 0.50D;
            if (net.mario.mario_overworld.powerup.MarioPowerUpManager.isMiniMario(player)) {
                bounce *= 1.55D; // Rebond ultra-léger et flottant en Mini Mario
            } else if (net.mario.mario_overworld.powerup.MarioPowerUpManager.hasActivePowerUp(player)) {
                bounce *= 1.25D; // Rebond augmenté en Super Mario
            }
            Vec3 motion = player.getDeltaMovement();
            player.setDeltaMovement(motion.x, bounce, motion.z);
            player.fallDistance = 0.0F;
            player.hurtMarked = true;
        }

        if (!this.level().isClientSide()) {
            // Synchronisation réseau explicite du rebond (ou de la descente en Charge au sol) en multijoueur !
            if (player instanceof ServerPlayer serverPlayer) {
                serverPlayer.connection.send(new ClientboundSetEntityMotionPacket(serverPlayer));
            }
            if (net.mario.mario_overworld.util.MarioFreezeManager.isFrozen(this)) {
                net.mario.mario_overworld.util.MarioFreezeManager.shatterFreeze(this, player, true);
                if (!this.isAlive()) {
                    return;
                }
            }
            float stompPitch = 1.0F + 0.12F * Math.min(8, this.stompComboPitchStep);
            this.playConfiguredSound(this.definition.sounds.stomp, 1.0F, stompPitch);

            if (this.definition.behavior.shell_on_stomp) {
                if (!this.entityData.get(DATA_IN_SHELL)) {
                    // 1er saut : Koopa rentre dans sa carapace (prête à être ramassée d'un Clic Droit !)
                    this.entityData.set(DATA_IN_SHELL, true);
                    this.entityData.set(DATA_SHELL_SPINNING, false);
                } else {
                    // 2e saut : Le joueur shoote dans la carapace !
                    Vec3 dir = player.getLookAngle().multiply(1, 0, 1).normalize();
                    if (dir.lengthSqr() < 0.001D) {
                        dir = new Vec3(1.0D, 0.0D, 0.0D);
                    }
                    KoopaShellEntity launchedShell = new KoopaShellEntity(
                            this.level(),
                            this.getX(),
                            this.getY() + 0.1D,
                            this.getZ(),
                            player,
                            dir.scale(0.85D)
                    );
                    this.level().addFreshEntity(launchedShell);
                    this.discard();
                }
            } else {
                if (this instanceof GoombaEntity goomba && player instanceof net.minecraft.server.level.ServerPlayer sp) {
                    goomba.recordDefeat(sp, true);
                }
                // Si ce Goomba était posé sur un autre Goomba :
                // - En saut normal : on protège brièvement (6 ticks) celui d'en dessous pour enchaîner un rebond propre.
                // - En Charge au sol : aucun délai (0 tick) pour que le joueur écrase toute la pile d'un seul trait !
                if (this.getVehicle() instanceof DataDrivenMarioEntity belowGoomba) {
                    belowGoomba.stompCooldown = groundPounding ? 0 : 6;
                    belowGoomba.stompComboPitchStep = this.stompComboPitchStep + 1;
                    belowGoomba.stompComboResetTicks = 40;
                    this.stopRiding();
                }

                // Comme pour les briques vides : si on écrase un Goomba qui porte d'autres Goombas au-dessus de lui,
                // tous les Goombas empilés au-dessus sont écrasés en cascade en même temps !
                if (this.isVehicle()) {
                    this.crushPassengersAbove(player instanceof ServerPlayer sp ? sp : null);
                }

                this.crushGoombaNow();
            }
        }
    }

    /**
     * Écrase immédiatement ce Goomba sur place ("crushed") façon Super Mario Bros.
     */
    public void crushGoombaNow() {
        if (this.isCrushed()) {
            return;
        }
        this.clearAlertState();
        this.entityData.set(DATA_OBSERVED_PLAYER_ID, -1);
        this.entityData.set(DATA_IS_CRUSHED, true);
        this.crushedTicks = 1;
        this.getNavigation().stop();
        this.setTarget(null);
        this.setDeltaMovement(0.0D, Math.min(0.0D, this.getDeltaMovement().y), 0.0D);
    }

    /**
     * Écrase en cascade tous les Goombas empilés au-dessus de ce Goomba !
     */
    public void crushPassengersAbove() {
        this.crushPassengersAbove(null);
    }

    public void crushPassengersAbove(@Nullable ServerPlayer stompPlayer) {
        if (!this.isVehicle()) {
            return;
        }
        for (Entity passenger : List.copyOf(this.getPassengers())) {
            passenger.stopRiding();
            if (passenger instanceof DataDrivenMarioEntity upperGoomba && upperGoomba.isAlive() && !upperGoomba.isCrushed()) {
                if (stompPlayer != null && upperGoomba instanceof GoombaEntity riderGoomba) {
                    riderGoomba.recordDefeat(stompPlayer, true);
                }
                upperGoomba.crushPassengersAbove(stompPlayer);
                upperGoomba.crushGoombaNow();
            }
        }
    }

    @Override
    public void die(DamageSource damageSource) {
        if (!this.level().isClientSide()) {
            this.entityData.set(DATA_OBSERVED_PLAYER_ID, -1);
        }
        // Si on tue un Goomba qui porte d'autres Goombas au-dessus de lui (épée, carapace, boule de feu...),
        // tous les Goombas empilés au-dessus de lui sont éliminés en cascade !
        if (!this.level().isClientSide() && this.isVehicle()) {
            for (Entity passenger : List.copyOf(this.getPassengers())) {
                passenger.stopRiding();
                if (passenger instanceof DataDrivenMarioEntity upperGoomba && upperGoomba.isAlive() && !upperGoomba.isCrushed()) {
                    upperGoomba.invulnerableTime = 0;
                    upperGoomba.hurt(damageSource, 100.0F);
                }
            }
        }
        super.die(damageSource);
    }

    /**
     * Appelé lorsqu'un bloc Mario (? ou Brique) situé juste sous les pieds du mob est frappé par en-dessous :
     * Comme dans Super Mario Bros., le Goomba (et les éventuels Goombas empilés sur lui) est projeté en l'air et éliminé !
     */
    public void knockedOutFromBelow(@Nullable Player player) {
        if (this.level().isClientSide() || !this.isAlive() || this.isCrushed()) {
            return;
        }
        if (this.isVehicle()) {
            for (Entity passenger : List.copyOf(this.getPassengers())) {
                passenger.stopRiding();
                if (passenger instanceof DataDrivenMarioEntity stackedGoomba) {
                    stackedGoomba.knockedOutFromBelow(player);
                }
            }
        }
        if (this.definition != null && this.definition.sounds != null) {
            this.playConfiguredSound(this.definition.sounds.stomp, 0.95F, 1.05F);
        }
        this.setDeltaMovement((this.random.nextDouble() - 0.5D) * 0.18D, 0.46D, (this.random.nextDouble() - 0.5D) * 0.18D);
        if (this.definition != null && this.definition.behavior != null && this.definition.behavior.shell_on_stomp) {
            this.entityData.set(DATA_IN_SHELL, true);
            this.entityData.set(DATA_SHELL_SPINNING, false);
        } else {
            DamageSource src = player != null ? this.damageSources().playerAttack(player) : this.damageSources().generic();
            this.hurt(src, 100.0F);
        }
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (this.starPowerTicks > 0 && !source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return false;
        }
        Entity attacker = source.getEntity();
        resetSiegeOnHit(attacker);
        if (this.isCrushed() && !source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return false;
        }
        wakeOnThreat();
        if (attacker instanceof LivingEntity livingAttacker
                && livingAttacker != this
                && !this.level().isClientSide()) {
            boolean skipCreativePlayer = livingAttacker instanceof Player player
                    && (player.isCreative() || player.isSpectator());
            if (!skipCreativePlayer && !isPackAlly(livingAttacker)) {
                boolean alreadyChasingAttacker = this.getTarget() == livingAttacker
                        && this.entityData.get(DATA_IS_CHASING);
                this.registerRetaliationTarget(livingAttacker, 300);
                reactToAttacker(livingAttacker, alreadyChasingAttacker);
            }
        }
        if ("goomba".equalsIgnoreCase(this.getMobId()) && source.is(net.minecraft.world.damagesource.DamageTypes.CRAMMING)) {
            return false;
        }
        if (this.isPassenger() && this.isInGoombaTower() && source.is(net.minecraft.world.damagesource.DamageTypes.IN_WALL)) {
            if (!this.level().isClientSide()) {
                this.stopRiding();
            }
            return false;
        }
        boolean damaged = super.hurt(source, amount);
        if (damaged && isAlive() && isInGoombaTower() && !level().isClientSide()) {
            handleTowerDamage(source, amount, attacker);
        }
        return damaged;
    }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        // Clic droit sur un Koopa dans sa carapace : le joueur ramasse la carapace dans son inventaire !
        if (this.entityData.get(DATA_IN_SHELL) && !this.entityData.get(DATA_SHELL_SPINNING) && this.isAlive()) {
            if (!this.level().isClientSide()) {
                ItemStack shellStack = new ItemStack(ModItems.KOOPA_SHELL.get());
                if (!player.getInventory().add(shellStack)) {
                    player.drop(shellStack, false);
                }
                if (this.definition != null && this.definition.sounds != null) {
                    this.playConfiguredSound(this.definition.sounds.stomp, 0.9F, 1.1F);
                }
                this.discard();
            }
            return InteractionResult.sidedSuccess(this.level().isClientSide());
        }
        return super.mobInteract(player, hand);
    }

    @Override
    public boolean doHurtTarget(Entity target) {
        if (this.isCrushed() || (this.entityData.get(DATA_IN_SHELL) && !this.entityData.get(DATA_SHELL_SPINNING))) {
            return false;
        }
        // Goomba et Boo infligent exclusivement des dégâts par contact physique de leur hitbox (aucune attaque de mêlée à distance)
        if (this.isContactDamageOnlyMob()) {
            return false;
        }
        if (target instanceof Player player && this.definition != null && this.definition.behavior != null && this.definition.behavior.stompable) {
            boolean inStompGrace = player instanceof net.mario.mario_overworld.util.MarioPlayerCoinAccess coinAccess
                    && (coinAccess.mario_overworld$isGroundPounding() || coinAccess.mario_overworld$getStompGraceTicks() > 0);
            if (this.stompCooldown > 0 || inStompGrace || this.isPlayerStompingFromAbove(player)) {
                if (this.stompCooldown <= 0 && this.isPlayerStompingFromAbove(player)) {
                    this.onStompedBy(player);
                }
                return false;
            }
        }
        boolean result = super.doHurtTarget(target);
        if (result) {
            this.goombaTacklingTicks = 0;
            this.contactDamageCooldown = 10;
            this.playActionAnim("attack");
            if (this.definition != null && this.definition.sounds != null) {
                this.playConfiguredSound(this.definition.sounds.attack, 1.0F, 1.0F);
            }
        }
        return result;
    }

    @Override
    public boolean isInWall() {
        if (this.canPhaseThroughWalls()) {
            return false;
        }
        return super.isInWall();
    }

    public void prepareTowerDismountFallImmunity() {
        this.towerDismountFallImmune = true;
        this.towerDismountWasInAir = false;
        this.fallDistance = 0.0F;
        this.setOnGround(false);
    }


    @Override
    public boolean causeFallDamage(float fallDistance, float multiplier, DamageSource source) {
        if (this.isNoGravity() || this.canPhaseThroughWalls()) {
            return false;
        }
        if (this.towerDismountFallImmune || this.isInGoombaTower() || this.dismountHopTicks > 0 || this.stackJumpTicks > 0 || this.descendingTowerTicks > 0) {
            this.towerDismountFallImmune = false;
            this.fallDistance = 0.0F;
            return false;
        }
        return super.causeFallDamage(fallDistance, multiplier, source);
    }

    @Override
    protected void dropFromLootTable(DamageSource damageSource, boolean hitByPlayer) {
        // Empêche le drop de l'œuf de spawn
    }

    @Override
    protected void dropCustomDeathLoot(DamageSource damageSource, int looting, boolean recentlyHitIn) {
        super.dropCustomDeathLoot(damageSource, looting, recentlyHitIn);
        this.spawnCoinDrops(looting);
        this.spawnSpeciesDrops(damageSource, looting);
    }

    public boolean isPlayerMaskedFromGoomba(Player player) {
        return false;
    }

    protected void spawnSpeciesDrops(@Nullable DamageSource damageSource, int looting) {
    }

    private void spawnCoinDrops(int looting) {
        if (this.level().isClientSide() || this.definition == null || this.definition.behavior == null) {
            return;
        }

        int minCoins = Math.max(0, this.definition.behavior.coins_drop_min);
        int maxCoins = Math.max(minCoins, this.definition.behavior.coins_drop_max);
        if (maxCoins <= 0) {
            return;
        }

        int coinsToDrop = minCoins + this.random.nextInt(maxCoins - minCoins + 1) + looting;
        for (int i = 0; i < coinsToDrop; i++) {
            double angle = (2.0D * Math.PI * i) / Math.max(1, coinsToDrop) + (this.random.nextDouble() * 0.35D);
            double vx = Math.cos(angle) * 0.16D;
            double vy = 0.28D + this.random.nextDouble() * 0.08D;
            double vz = Math.sin(angle) * 0.16D;

            ItemEntity coinEntity = new ItemEntity(
                    this.level(),
                    this.getX(),
                    this.getY() + 0.35D,
                    this.getZ(),
                    new ItemStack(ModItems.COIN.get(), 1)
            );
            coinEntity.setDeltaMovement(vx, vy, vz);
            coinEntity.setPickUpDelay(4);
            this.level().addFreshEntity(coinEntity);
        }
    }

    protected void playConfiguredSound(String soundKey, float volume, float pitch) {
        SoundEvent event = ModSounds.getOrNull(soundKey);
        if (event != null && !this.level().isClientSide()) {
            this.level().playSound(null, this.blockPosition(), event, SoundSource.HOSTILE, volume, pitch);
        }
    }

    @Override
    protected @Nullable SoundEvent getAmbientSound() {
        return this.definition != null && this.definition.sounds != null
                ? ModSounds.getOrNull(this.definition.sounds.ambient)
                : null;
    }

    @Override
    protected @Nullable SoundEvent getHurtSound(DamageSource damageSource) {
        return this.definition != null && this.definition.sounds != null
                ? ModSounds.getOrNull(this.definition.sounds.hurt)
                : null;
    }

    @Override
    protected @Nullable SoundEvent getDeathSound() {
        return this.definition != null && this.definition.sounds != null
                ? ModSounds.getOrNull(this.definition.sounds.death)
                : null;
    }

    private boolean isEnvironmentalLoudEvent(GameEvent event) {
        return event == GameEvent.EXPLODE
                || event == GameEvent.LIGHTNING_STRIKE
                || event == GameEvent.PRIME_FUSE
                || event == GameEvent.PROJECTILE_LAND
                || event == GameEvent.NOTE_BLOCK_PLAY
                || event == GameEvent.JUKEBOX_PLAY;
    }

    protected double getSoundEventRadius(GameEvent event, @Nullable LivingEntity actor) {
        if (event == GameEvent.EXPLODE || event == GameEvent.LIGHTNING_STRIKE || event == GameEvent.PRIME_FUSE) {
            return 20.0D;
        }
        if (event == GameEvent.BLOCK_DESTROY || event == GameEvent.BLOCK_PLACE
                || event == GameEvent.PROJECTILE_SHOOT || event == GameEvent.PROJECTILE_LAND
                || event == GameEvent.ENTITY_DAMAGE || event == GameEvent.ENTITY_DIE
                || event == GameEvent.NOTE_BLOCK_PLAY || event == GameEvent.INSTRUMENT_PLAY
                || event == GameEvent.JUKEBOX_PLAY) {
            return 16.0D;
        }
        if (event == GameEvent.CONTAINER_OPEN || event == GameEvent.CONTAINER_CLOSE
                || event == GameEvent.BLOCK_OPEN || event == GameEvent.BLOCK_CLOSE
                || event == GameEvent.BLOCK_ACTIVATE || event == GameEvent.BLOCK_DEACTIVATE
                || event == GameEvent.ENTITY_INTERACT
                || event == GameEvent.FLUID_PICKUP || event == GameEvent.FLUID_PLACE
                || event == GameEvent.EAT || event == GameEvent.DRINK
                || event == GameEvent.SHEAR || event == GameEvent.TELEPORT
                || event == GameEvent.SPLASH) {
            return 12.0D;
        }
        if (event == GameEvent.HIT_GROUND || event == GameEvent.ELYTRA_GLIDE) {
            if (actor instanceof Player p && (p.isShiftKeyDown() || p.isCrouching())) {
                return 0.0D;
            }
            return (actor instanceof Player p && p.isSprinting()) ? 14.0D : 9.0D;
        }
        if (event == GameEvent.STEP || event == GameEvent.SWIM || event == GameEvent.FLAP) {
            if (actor instanceof Player p && (p.isShiftKeyDown() || p.isCrouching())) {
                return 0.0D;
            }
            return (actor instanceof Player p && p.isSprinting()) ? 11.0D : 6.0D;
        }
        return 0.0D;
    }

    protected boolean isLoudWakeSoundEvent(GameEvent event, @Nullable LivingEntity actor) {
        if (event == GameEvent.STEP || event == GameEvent.SWIM || event == GameEvent.FLAP) {
            return actor instanceof Player p && p.isSprinting();
        }
        if (event == GameEvent.HIT_GROUND || event == GameEvent.ELYTRA_GLIDE) {
            return !(actor instanceof Player p && (p.isShiftKeyDown() || p.isCrouching()));
        }
        return this.getSoundEventRadius(event, actor) >= 12.0D;
    }

    protected boolean onSoundEventHeard(GameEvent event, GameEvent.Context context, Vec3 pos) {
        if (!this.isAlive() || this.isCrushed() || this.isNoAi()
                || net.mario.mario_overworld.util.MarioFreezeManager.isFrozen(this)
                || this.entityData.get(DATA_IN_SHELL) || this.definition == null || this.definition.behavior == null) {
            return false;
        }
        String aiType = this.definition.behavior.ai_type != null
                ? this.definition.behavior.ai_type.trim().toLowerCase(Locale.ROOT)
                : "hostile";
        if ("ghost".equals(aiType) || "passive".equals(aiType)) {
            return false;
        }
        if (this.isPassenger()) {
            return false;
        }
        DataDrivenMarioEntity bottom = this.getTowerBottomGoomba();
        if (bottom != this) {
            return bottom.onSoundEventHeard(event, context, pos);
        }
        if ((this.entityData.get(DATA_IS_CHASING) || this.getTarget() != null)
                && (context == null || context.sourceEntity() != this.getTarget())) {
            return false;
        }
        if (!canReactToAlert()) {
            return false;
        }

        Entity sourceEntity = context != null ? context.sourceEntity() : null;
        if (sourceEntity instanceof DataDrivenMarioEntity || sourceEntity instanceof KoopaShellEntity) {
            return false;
        }
        LivingEntity actor = null;
        if (sourceEntity instanceof LivingEntity living) {
            actor = living;
        } else if (sourceEntity instanceof Projectile projectile && projectile.getOwner() instanceof LivingEntity owner) {
            actor = owner;
        }
        if (actor instanceof DataDrivenMarioEntity) {
            return false;
        }
        if (actor != null && !this.isValidAttackTarget(actor)) {
            return false;
        }
        if (actor == null && !this.isEnvironmentalLoudEvent(event)) {
            return false;
        }

        double radius = this.getSoundEventRadius(event, actor);
        if (radius <= 0.0D || this.distanceToSqr(pos.x, pos.y, pos.z) > radius * radius) {
            return false;
        }

        if (this.entityData.get(DATA_IS_CHASING) || this.getTarget() != null) {
            if (actor != null && actor == this.getTarget()) {
                this.lastKnownTargetPos = actor.position();
            }
            return false;
        }

        boolean loudNoise = this.isLoudWakeSoundEvent(event, actor);
        if (this.getGoombaState() == GOOMBA_STATE_SLEEPING) {
            if (!loudNoise) {
                return false;
            }
            wakeFromSleepWithSuspicion(actor, pos);
            return true;
        }

        if (this.getAlertState() == ALERT_NONE && this.questionCooldown <= 0) {
            this.lastKnownTargetPos = pos;
            this.suspiciousSoundPos = pos;
            if (actor != null) {
                this.triggerQuestionAlert(actor);
            } else {
                this.triggerQuestionAlert();
            }
            this.lastKnownTargetPos = pos;
            this.suspiciousSoundPos = pos;
            this.suspiciousFromSound = true;
            this.faceWorldPosSmooth(pos, 1.0F);
            return true;
        }
        if (this.getAlertState() == ALERT_QUESTION) {
            this.lastKnownTargetPos = pos;
            this.suspiciousSoundPos = pos;
            if (actor != null) {
                this.suspiciousTargetId = actor.getId();
            }
            this.suspiciousFromSound = true;
            return true;
        }
        return false;
    }

    private class MarioSoundEventListener implements GameEventListener {
        private final PositionSource positionSource = new EntityPositionSource(DataDrivenMarioEntity.this, 0.5F);

        @Override
        public PositionSource getListenerSource() {
            return this.positionSource;
        }

        @Override
        public int getListenerRadius() {
            return 20;
        }

        @Override
        public boolean handleGameEvent(ServerLevel serverLevel, GameEvent event, GameEvent.Context context, Vec3 pos) {
            return DataDrivenMarioEntity.this.onSoundEventHeard(event, context, pos);
        }
    }
}
