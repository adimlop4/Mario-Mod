package net.mario.mario_overworld.entity.custom;

import net.mario.mario_overworld.entity.base.BaseMarioGeoEntity;
import software.bernie.geckolib.core.object.PlayState;
import software.bernie.geckolib.core.animation.AnimationState;
import net.mario.mario_overworld.block.MarioBlockContent;
import net.mario.mario_overworld.block.MarioBrickBlock;
import net.mario.mario_overworld.block.MarioBumpableBlock;
import net.mario.mario_overworld.block.QuestionBlock;
import net.mario.mario_overworld.data.MobDefinition;
import net.mario.mario_overworld.powerup.MarioPowerUpManager;
import net.mario.mario_overworld.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Queue;
import java.util.Set;

/** IA de meute, tours, assauts et sauvetages des Goombas. */
public class GoombaEntity extends HostileMarioEntity {
    private Vec3 lastObserverTargetPos = Vec3.ZERO;
    private Vec3 lastObserverTargetVel = Vec3.ZERO;
    private int stackingTargetId = -1;
    private int towerGlanceTicks = 0;
    private int towerGlanceTargetId = -1;
    private int powerUpItemTargetId = -1;
    private BlockPos powerUpBlockTarget = null;
    private int assistMode = 0;
    private int ambientGazeCooldown = 40;
    private int ambientGazeTicks = 0;
    private int ambientGazeTargetId = -1;
    private BlockPos ambientGazeBlock = null;
    private int descendingTowerBaseId = -1;
    // Liens locaux à la tour d'assaut. Les identifiants ne survivent pas au rechargement du monde.
    @Nullable private Vec3 assaultLanding;
    private static final double LEDGE_STEP = 0.4D;
    private int assaultBaseId = -1;
    private int assaultEnemyId = -1;
    private int returnDeadline;
    private boolean returningToTower;
    private final Set<Integer> deployedGoombas = new HashSet<>();
    private int rescueDutyBaseId = -1;
    private int rescueDutyTicks = 0;
    private BlockPos rescueDutyStagingPos = null;
    // Côté Goomba coincé : base de la tour-ascenseur qu'il a appelée (gardée stable entre deux appels)
    private int rescueCalledBaseId = -1;
    private int siegeStuckTicks = 0;
    private int siegeAttemptPhase = 0; // 0 = approche initiale, 1 = recherche d'une autre approche, 2 = abandon (non atteignable)
    private BlockPos failedStagingPos = null;
    private int nextPowerUpBlockScan;
    private int cachedStrandedTick = -1;
    private boolean cachedStrandedResult = false;
    private int cachedStagingTick = -1;
    private int cachedStagingTargetId = -1;
    @Nullable
    private BlockPos cachedStagingPos = null;
    private int goombaTackleCooldown = 0;
    private int bonkCooldown = 0;
    private int goomnutEatTicks = 0;
    private int stackAttemptCooldown = 0;
    private int towerNoUtilityTicks = 0;
    private int towerDisassembleStepCooldown = 0;
    private int reinforcementRallyCooldown = 0;
    private int rescueRallyCooldown = 0;
    private int rescueDutyStrandedId = -1;
    private int unreachableTargetId = -1;
    private BlockPos unreachableTargetPos = null;
    private int powerUpSeekCooldown = 0;
    private int powerUpBlockWaitTicks = 0;

    public GoombaEntity(EntityType<? extends PathfinderMob> entityType, Level level, MobDefinition definition) {
        super(entityType, level, definition);
    }

    @Override
    public boolean isPlayerMaskedFromGoomba(Player player) {
        if (player == null) {
            return false;
        }
        ItemStack headItem = player.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD);
        if (!headItem.is(ModItems.GOOMBA_MASK.get())) {
            return false;
        }
        return this.getLastHurtByMob() != player && this.getTarget() != player;
    }

    @Override
    protected void spawnSpeciesDrops(@Nullable DamageSource damageSource, int looting) {
        if (this.level().isClientSide()) {
            return;
        }
        boolean burned = this.isOnFire() || (damageSource != null && damageSource.is(net.minecraft.tags.DamageTypeTags.IS_FIRE));
        int shroomCount = 1 + (looting > 0 ? this.random.nextInt(looting + 1) : 0);
        ItemStack shroomStack = new ItemStack(burned ? ModItems.ROASTED_SHROOM.get() : ModItems.DRIED_SHROOM.get(), shroomCount);
        this.spawnAtLocation(shroomStack, 0.25F);

        float nutChance = 0.05F + 0.02F * looting;
        if (this.random.nextFloat() < nutChance) {
            this.spawnAtLocation(new ItemStack(ModItems.GOOMNUT.get(), 1), 0.25F);
        }

        boolean playerKill = damageSource == null || damageSource.getEntity() instanceof Player;
        if (playerKill) {
            float maskChance = 0.05F + 0.02F * looting;
            if (this.random.nextFloat() < maskChance) {
                this.spawnAtLocation(new ItemStack(ModItems.GOOMBA_MASK.get(), 1), 0.25F);
            }
        }
    }

    @Override
    protected PlayState selectLocomotion(AnimationState<BaseMarioGeoEntity> state) {
        GoombaEntity base = getTowerBottomGoomba();
        if (base.getAlertState() == ALERT_EXCLAMATION
                && base.getAlertTicks() > EXCLAMATION_DURATION_TICKS - SURPRISED_DURATION_TICKS) {
            return PlayState.STOP;
        }
        if (isChasing() || getGoombaState() == GOOMBA_STATE_PANIC) {
            return state.setAndContinue(isActuallyMoving(state) ? RUN_ANIM : IDLE_ANIM);
        }
        if (isPassenger()) return state.setAndContinue(IDLE_ANIM);
        if (isActuallyMoving(state)) return state.setAndContinue(WALK_ANIM);
        return super.selectLocomotion(state);
    }

    @Override
    protected void triggerTowerSurprisedAnim() {
        GoombaEntity current = this.getTowerBottomGoomba();
        int safety = 0;
        while (current != null && safety++ < MAX_TOWER_TRAVERSAL) {
            current.playActionAnim("surprised");
            if (!current.getPassengers().isEmpty() && current.getPassengers().get(0) instanceof GoombaEntity nextGoomba) {
                current = nextGoomba;
            } else {
                break;
            }
        }
    }

    @Override
    public boolean isContactDamageOnlyMob() {
        return true;
    }

    @Override
    protected boolean usesProgressiveSoundAndSightAI() {
        return false;
    }

    /**
     * Condition de spawn naturel du Goomba dans l'Overworld (plaines, forêts, prairies, savanes) :
     * - Apparaît à la surface sur des blocs solides (jour et nuit, hors mode Paisible).
     */
    public static boolean canGoombaNaturalSpawn(
            EntityType<DataDrivenMarioEntity> type,
            ServerLevelAccessor level,
            MobSpawnType spawnType,
            BlockPos pos,
            RandomSource random
    ) {
        if (level.getDifficulty() == Difficulty.PEACEFUL) {
            return false;
        }
        // Uniquement à la surface de l'Overworld (jamais dans les souterrains / grottes profondes) :
        // 1. Doit être au niveau du sol de surface extérieur le plus haut
        int surfaceY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos.getX(), pos.getZ());
        if (pos.getY() < surfaceY - 1) {
            return false;
        }
        // 2. Doit être sous ciel ouvert ou avec une bonne exposition au ciel (pas sous un plafond de roche souterrain)
        if (!level.canSeeSky(pos) && level.getBrightness(LightLayer.SKY, pos) < 4) {
            return false;
        }
        // 3. Bloc sous les pieds solide et hors de tout fluide
        BlockPos below = pos.below();
        return level.getBlockState(below).isSolidRender(level, below) && level.getFluidState(pos).isEmpty();
    }

    @Override
    protected void spawnNaturalGroup(ServerLevelAccessor level) {
        if (random.nextFloat() < 0.22F) trySpawnGoombaTower(level);
        else super.spawnNaturalGroup(level);
    }

    @Override
    protected boolean canRoam() {
        return !isStrandedAtDangerousHeight() && !isRescueTowerInService()
                && rescueDutyStrandedId == -1 && towerTopSettlingTicks <= 0
                && !isTargetedForStacking() && stackingTargetId == -1 && stackJumpTicks <= 0;
    }

    @Override
    protected void reactToAttacker(LivingEntity livingAttacker, boolean alreadyChasingAttacker) {
        List<GoombaEntity> nearbyAllies = this.level().getEntitiesOfClass(
                GoombaEntity.class,
                this.getBoundingBox().inflate(20.0D, 12.0D, 20.0D),
                e -> e != this && e.isAlive() && !e.isCrushed() && e.isGoomba()
        );
        for (GoombaEntity ally : nearbyAllies) {
            ally.registerRetaliationTarget(livingAttacker, 240);
        }
        if (!alreadyChasingAttacker) {
            this.triggerExclamationAlert(livingAttacker, true);
        } else if (!this.isPassenger()) {
            this.setTarget(livingAttacker);
        }
    }

    @Override
    protected void resetSiegeOnHit(Entity attacker) {
        if (attacker != null && this.unreachableTargetId == attacker.getId()) {
            this.clearUnreachableTargetStatus();
            List<GoombaEntity> nearbyAllies = this.level().getEntitiesOfClass(
                    GoombaEntity.class,
                    this.getBoundingBox().inflate(24.0D, 16.0D, 24.0D),
                    e -> e.isAlive() && !e.isCrushed() && "goomba".equalsIgnoreCase(e.getMobId())
            );
            for (GoombaEntity ally : nearbyAllies) {
                ally.clearUnreachableTargetStatus();
            }
        }
    }

    @Override
    protected void handleTowerDamage(DamageSource source, float amount, Entity attacker) {
        GoombaEntity bottom = this.getTowerBottomGoomba();
        LivingEntity livingAttacker = attacker instanceof LivingEntity living ? living : null;
        boolean heavyHit = source.is(net.minecraft.tags.DamageTypeTags.IS_PROJECTILE)
                || source.is(net.minecraft.tags.DamageTypeTags.IS_EXPLOSION)
                || amount >= 2.0F
                || livingAttacker != null;
        if (bottom.isVehicle() && !bottom.isRescueTowerInService() && bottom.rescueDutyStrandedId == -1 && heavyHit) {
            if (this == bottom || source.is(net.minecraft.tags.DamageTypeTags.IS_EXPLOSION)) {
                bottom.collapseTowerJenga(livingAttacker);
            } else if (livingAttacker != null) {
                bottom.explodeTowerIntoFlock(livingAttacker);
            }
        }
    }

    @Override
    protected void preventUnsafeDrop() {
        // Garde-fou physique anti-suicide : autorise le glissement tangentiel sur l'axe sûr en combat
        // (contournement des coins de cavités), sinon bloque tout élan horizontal vers une chute >= 3.25 blocs.
        if ("goomba".equalsIgnoreCase(this.getMobId()) && this.onGround() && !this.isPassenger()) {
            Vec3 vel = this.getDeltaMovement();
            if (vel.horizontalDistanceSqr() > 0.0001D && this.isDangerousDropAhead(vel.x, vel.z, SAFE_GOOMBA_DROP_HEIGHT)) {
                if (this.getTarget() != null && Math.abs(vel.x) > 0.001D && !this.isDangerousDropAhead(vel.x, 0.0D, SAFE_GOOMBA_DROP_HEIGHT)) {
                    this.setDeltaMovement(vel.x, vel.y, 0.0D);
                } else if (this.getTarget() != null && Math.abs(vel.z) > 0.001D && !this.isDangerousDropAhead(0.0D, vel.z, SAFE_GOOMBA_DROP_HEIGHT)) {
                    this.setDeltaMovement(0.0D, vel.y, vel.z);
                } else {
                    this.setDeltaMovement(0.0D, vel.y, 0.0D);
                    if (this.getTarget() == null) {
                        this.getNavigation().stop();
                    }
                }
            }
        }
    }

    @Override
    protected void tickTowerTimers() {
        if (this.stackAttemptCooldown > 0) {
            this.stackAttemptCooldown--;
        }
        if (this.stackJumpTicks > 0) {
            this.stackJumpTicks--;
        }
        if (this.towerTopSettlingTicks > 0) {
            this.towerTopSettlingTicks--;
            if (this.towerTopSettlingTicks == 0 && this.isPassenger() && this.level() instanceof ServerLevel serverLevel) {
                // Confirmation visuelle : le Goomba est officiellement bien installé et stabilisé au sommet de la tour !
                serverLevel.sendParticles(
                        ParticleTypes.HAPPY_VILLAGER,
                        this.getX(),
                        this.getY() + this.getBbHeight() + 0.15D,
                        this.getZ(),
                        2,
                        0.15D,
                        0.1D,
                        0.15D,
                        0.0D
                );
            }
        }
        if (this.towerDisassembleStepCooldown > 0) {
            this.towerDisassembleStepCooldown--;
        }
        if (this.dismountHopTicks > 0) {
            this.dismountHopTicks--;
            if (this.onGround() && this.towerDismountWasInAir) {
                // Atterrissage réussi sur la plateforme : fin immédiate du saut pour reprendre la course sans délai !
                this.setDeltaMovement(0.0D, Math.min(0.0D, this.getDeltaMovement().y), 0.0D);
                this.dismountHopTicks = 0;
            } else {
                this.getNavigation().stop();
            }
        }
        if (this.towerDismountFallImmune) {
            if (!this.onGround()) {
                this.towerDismountWasInAir = true;
                this.fallDistance = 0.0F;
            } else if (this.towerDismountWasInAir) {
                this.towerDismountFallImmune = false;
                this.towerDismountWasInAir = false;
                this.fallDistance = 0.0F;
            }
        }
        if (this.ledgeAssaultTicks > 0) {
            this.ledgeAssaultTicks--;
        }
        if (this.reinforcementRallyCooldown > 0) {
            this.reinforcementRallyCooldown--;
        }
        if (this.rescueRallyCooldown > 0) {
            this.rescueRallyCooldown--;
        }
        if (this.powerUpSeekCooldown > 0) {
            this.powerUpSeekCooldown--;
        }
    }

    @Override
    protected boolean isUnreachable(LivingEntity target) {
        if (unreachableTargetId != target.getId()) return false;
        if (!canGoombaOrTowerReachTarget(target)) return true;
        clearUnreachableTargetStatus();
        return false;
    }

    /**
     * Vérifie si la colonne verticale sous (px, pz) possède un sol solide sûr dans une chute de maxDrop blocs,
     * sans bloc ou fluide mortel (lave, feu, cactus, magma...).
     */
    public boolean isSafeGroundColumn(double px, double myY, double pz, double maxDrop) {
        if (this.level() == null) {
            return true;
        }
        int startY = Mth.floor(myY - 0.05D);
        int minSafeY = Mth.floor(myY - maxDrop - 0.25D);
        for (int y = startY; y >= minSafeY; y--) {
            BlockPos pos = BlockPos.containing(px, y, pz);
            BlockState state = this.level().getBlockState(pos);
            BlockState aboveState = this.level().getBlockState(pos.above());
            if (isHazardousBlockOrFluid(state) || isHazardousBlockOrFluid(aboveState)) {
                return false;
            }
            if (!state.getCollisionShape(this.level(), pos).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    /**
     * Détermine si ce Goomba dispose d'un chemin sécurisé praticable à pied (descente jusqu'à 3 blocs max,
     * sans dégât de chute, ou suffisamment d'espace ouvert praticable pour contourner une cavité).
     * S'il peut descendre ou se déplacer librement, il n'est PAS coincé et ne doit JAMAIS appeler d'aide !
     */
    public boolean hasSafeDescentPath() {
        BlockPos start = this.blockPosition();
        int startY = start.getY();

        Queue<BlockPos> queue = new ArrayDeque<>();
        Set<BlockPos> visited = new HashSet<>();

        queue.add(start);
        visited.add(start);

        int maxNodes = 64;
        int visitedCount = 0;

        while (!queue.isEmpty() && visitedCount++ < maxNodes) {
            BlockPos current = queue.poll();

            if (current.getY() <= startY - 2 || visited.size() >= 24 || current.distSqr(start) >= 36.0D) {
                return true;
            }

            for (Direction dir : Direction.Plane.HORIZONTAL) {
                BlockPos nextHoriz = current.relative(dir);

                for (int dy : new int[]{-3, -2, -1, 0, 1}) {
                    BlockPos candidate = nextHoriz.above(dy);
                    if (visited.contains(candidate)) {
                        continue;
                    }
                    if (Math.abs(candidate.getX() - start.getX()) > 10 || Math.abs(candidate.getZ() - start.getZ()) > 10) {
                        continue;
                    }
                    if (this.isWalkableSpace(candidate)
                            && !isHazardousBlockOrFluid(this.level().getBlockState(candidate.below()))
                            && !isHazardousBlockOrFluid(this.level().getBlockState(candidate))) {
                        if (dy == 1) {
                            BlockPos headroom = current.above(2);
                            if (!this.level().getBlockState(headroom).getCollisionShape(this.level(), headroom).isEmpty()) {
                                continue;
                            }
                        } else if (dy < 0) {
                            boolean clearColumn = true;
                            for (int clearY = candidate.getY(); clearY <= current.getY() + 1; clearY++) {
                                BlockPos colCheck = new BlockPos(nextHoriz.getX(), clearY, nextHoriz.getZ());
                                if (!this.level().getBlockState(colCheck).getCollisionShape(this.level(), colCheck).isEmpty()) {
                                    clearColumn = false;
                                    break;
                                }
                            }
                            if (!clearColumn) {
                                continue;
                            }
                        }
                        visited.add(candidate);
                        queue.add(candidate);
                        if (candidate.getY() <= startY - 2 || visited.size() >= 24 || candidate.distSqr(start) >= 36.0D) {
                            return true;
                        }
                        break;
                    }
                }
            }
        }

        return false;
    }

    @Override
    protected boolean canInvestigatePosition(double dx, double dz) {
        return !isDangerousDropAhead(dx, dz, SAFE_GOOMBA_DROP_HEIGHT)
                && Math.abs(lastKnownTargetPos.y - getY()) <= 4.0D;
    }

    @Override
    protected boolean tryAllyCollision(DataDrivenMarioEntity other) {
        if (!(other instanceof GoombaEntity otherMario)) return false;
        if (this.level().isClientSide() || !this.isGoomba() || !otherMario.isGoomba()
                || this.bonkCooldown > 0 || otherMario.bonkCooldown > 0
                || this.stackingTargetId != -1 || otherMario.stackingTargetId != -1) {
            return false;
        }
        boolean tackleOrPanic = this.goombaTacklingTicks > 0 || otherMario.goombaTacklingTicks > 0
                || this.getGoombaState() == GOOMBA_STATE_PANIC || otherMario.getGoombaState() == GOOMBA_STATE_PANIC;
        boolean sameTargetChase = this.getTarget() != null && this.getTarget() == otherMario.getTarget()
                && this.goombaTacklingTicks <= 0 && otherMario.goombaTacklingTicks <= 0;
        if (!tackleOrPanic || sameTargetChase) {
            return false;
        }
        Vec3 away = this.position().subtract(otherMario.position());
        away = new Vec3(away.x, 0.0D, away.z);
        if (away.lengthSqr() < 0.0001D) {
            away = new Vec3(this.random.nextDouble() - 0.5D, 0.0D, this.random.nextDouble() - 0.5D);
        }
        Vec3 dir = away.normalize();
        this.setDeltaMovement(dir.x * 0.36D, 0.24D, dir.z * 0.36D);
        otherMario.setDeltaMovement(-dir.x * 0.36D, 0.24D, -dir.z * 0.36D);
        this.hasImpulse = true;
        otherMario.hasImpulse = true;
        this.bonkCooldown = 40;
        otherMario.bonkCooldown = 40;
        this.goombaTacklingTicks = 0;
        otherMario.goombaTacklingTicks = 0;
        this.setGoombaState(GOOMBA_STATE_STUNNED);
        this.goombaStateTicks = 20;
        otherMario.setGoombaState(GOOMBA_STATE_STUNNED);
        otherMario.goombaStateTicks = 20;
        this.level().playSound(null, this.getX(), this.getY(), this.getZ(),
                net.minecraft.sounds.SoundEvents.PLAYER_ATTACK_KNOCKBACK,
                net.minecraft.sounds.SoundSource.HOSTILE, 0.75F, 1.35F);
        return true;
    }

    @Override
    public GoombaEntity getTowerBottomGoomba() {
        GoombaEntity current = this;
        int safety = 0;
        while (current.getVehicle() instanceof GoombaEntity vehicleGoomba && safety++ < MAX_TOWER_TRAVERSAL) {
            current = vehicleGoomba;
        }
        return current;
    }

    @Override
    public GoombaEntity getTowerTopGoomba() {
        GoombaEntity current = this;
        int safety = 0;
        while (!current.getPassengers().isEmpty()
                && current.getPassengers().get(0) instanceof GoombaEntity passengerGoomba
                && safety++ < MAX_TOWER_TRAVERSAL) {
            current = passengerGoomba;
        }
        return current;
    }

    /**
     * Fait apparaître directement une pile de Goombas (Goomba Tower de 2 à 4 Goombas, comme dans Super Mario 3D World / Odyssey).
     */
    private void trySpawnGoombaTower(ServerLevelAccessor level) {
        if (this.packSpawnChecked || level.isClientSide()) {
            return;
        }
        this.packSpawnChecked = true;

        // Probabilités fidèles aux jeux Mario : 65% pile de 2, 25% pile de 3, 10% pile de 4 (max)
        float roll = this.random.nextFloat();
        int towerHeight = roll < 0.65F ? 2 : (roll < 0.90F ? 3 : MAX_GOOMBA_TOWER_HEIGHT);

        ServerLevel serverLevel = level.getLevel();
        GoombaEntity currentTop = this;
        for (int i = 1; i < towerHeight; i++) {
            Vec3 headTopOffset = currentTop.getLocatorHeadTopOffset();
            double spawnX = currentTop.getX() + headTopOffset.x;
            double spawnY = currentTop.getY() + headTopOffset.y;
            double spawnZ = currentTop.getZ() + headTopOffset.z;
            BlockPos headPos = BlockPos.containing(spawnX, spawnY + 0.5D, spawnZ);
            if (!level.getBlockState(headPos).getCollisionShape(level, headPos).isEmpty()) {
                break;
            }
            Entity created = this.getType().create(serverLevel);
            if (created instanceof GoombaEntity upperGoomba) {
                upperGoomba.packSpawnChecked = true;
                upperGoomba.initRandomScaleAndTimersIfNeeded();
                upperGoomba.moveTo(spawnX, spawnY, spawnZ, this.getYRot(), 0.0F);
                level.addFreshEntity(upperGoomba);
                upperGoomba.startRiding(currentTop, true);
                upperGoomba.towerGlanceTicks = 12;
                upperGoomba.towerGlanceTargetId = currentTop.getId();
                currentTop.towerGlanceTicks = 12;
                currentTop.towerGlanceTargetId = upperGoomba.getId();
                currentTop = upperGoomba;
            }
        }
    }

    /**
     * Vérifie de manière absolue qu'AUCUN bloc solide ou obstruant ne se trouve au-dessus de la tour.
     * Empêche catégoriquement tout empilement sous un plafond, des dalles, des escaliers, des feuilles ou un surplomb,
     * afin qu'aucun Goomba ne soit étouffé, éjecté ou ne tombe par obstruction.
     */
    @Override
    public boolean hasTowerCeilingClearance(double upwardOffset) {
        GoombaEntity top = this.getTowerTopGoomba();
        double requiredClearance = Math.max(1.50D, upwardOffset);

        // 1. Vérification par AABB sur l'empreinte horizontale au-dessus de la tête du sommet.
        // Marge de 0.08D sur les bords pour éviter les faux positifs dus aux parois verticales ou rebords adjacents.
        net.minecraft.world.phys.AABB topBox = top.getBoundingBox();
        double halfW = Math.max(0.18D, (top.getBbWidth() * 0.5D) - 0.08D);
        double minX = top.getX() - halfW;
        double maxX = top.getX() + halfW;
        double minZ = top.getZ() - halfW;
        double maxZ = top.getZ() + halfW;

        net.minecraft.world.phys.AABB ceilingCheck = new net.minecraft.world.phys.AABB(
                minX,
                topBox.maxY - 0.02D,
                minZ,
                maxX,
                topBox.maxY + requiredClearance,
                maxZ
        );
        if (!this.level().noCollision(null, ceilingCheck)) {
            return false;
        }

        // 2. Vérification rigoureuse bloc par bloc dans toute la colonne verticale au-dessus du sommet
        int startY = (int) Math.floor(top.getY() + top.getBbHeight() - 0.05D);
        int endY = (int) Math.ceil(top.getY() + top.getBbHeight() + requiredClearance);
        int minBlockX = (int) Math.floor(minX + 0.02D);
        int maxBlockX = (int) Math.floor(maxX - 0.02D);
        int minBlockZ = (int) Math.floor(minZ + 0.02D);
        int maxBlockZ = (int) Math.floor(maxZ - 0.02D);

        for (int bx = minBlockX; bx <= maxBlockX; bx++) {
            for (int bz = minBlockZ; bz <= maxBlockZ; bz++) {
                for (int y = startY; y <= endY; y++) {
                    BlockPos checkPos = new BlockPos(bx, y, bz);
                    BlockState state = this.level().getBlockState(checkPos);
                    if (!state.getCollisionShape(this.level(), checkPos).isEmpty()) {
                        return false; // Bloc solide ou partiel détecté au-dessus : interdiction de s'empiler !
                    }
                }
            }
        }

        return true;
    }

    /**
     * Comportement authentique et tactique du Goomba et des Tours de Goombas (Goomba Towers) :
     * - La tour fonctionne comme une entité unifiée :
     *   * Le Goomba tout en bas (base) contrôle 100 % des déplacements (marche, demi-tour, saut de surprise, course d'attaque)
     *     et porte l'unique point d'interrogation "?" ou d'exclamation "!" affiché au sommet de la tour.
     *   * Les Goombas perchés au-dessus ne marchent pas (ils sont portés), mais agissent comme des vigies en hauteur :
     *     ils observent la cible par-dessus les obstacles et envoient des messages d'observation / d'alerte à l'IA du Goomba d'en bas !
     */
    @Override
    protected void tickSpeciesBehavior() {
        // Si ce Goomba est perché sur la tête d'un autre Goomba :
        // Il ne bouge pas par lui-même, observe les alentours ou la cible depuis sa hauteur,
        // et envoie ses messages d'observation à l'IA du Goomba d'en dessous !
        if (this.isPassenger()) {
            this.getNavigation().stop();
            GoombaEntity bottom = this.getTowerBottomGoomba();
            if (bottom != this && bottom.isAlive() && !bottom.isCrushed()) {
                GoombaEntity top = bottom.getTowerTopGoomba();
                // Tous les Goombas de la tour (base, intermédiaires et sommet) restent 100% alignés
                // avec l'orientation du Goomba du bas et regardent droit devant ensemble !
                this.setYRot(bottom.getYRot());
                this.yBodyRot = bottom.yBodyRot;
                this.yHeadRot = bottom.yHeadRot;
                this.yRotO = bottom.yRotO;
                this.yBodyRotO = bottom.yBodyRotO;
                this.yHeadRotO = bottom.yHeadRotO;
                this.setXRot(bottom.getXRot());
                this.xRotO = bottom.xRotO;
                this.fallDistance = 0.0F;

                boolean bottomSleeping = bottom.getGoombaState() == GOOMBA_STATE_SLEEPING;
                if (this == top && !bottomSleeping) {
                    // Le Goomba du sommet agit comme Vigie et Commandant de la tour : il donne les signaux à bottom !
                    this.tickGoombaTowerCommander(bottom);
                }

                // Si la cible du passager n'est plus valide (joueur passé en créatif, spectateur ou mort), on la nettoie immédiatement
                if (this.getTarget() instanceof Player p && (!p.isAlive() || p.isCreative() || p.isSpectator())) {
                    this.setTarget(null);
                }

                // Si la tour poursuit déjà une cible, synchronise la cible sur ce passager pour le regard et l'aggro
                if (bottom.getTarget() instanceof Player bottomTarget && bottomTarget.isAlive() && !bottomTarget.isCreative() && !bottomTarget.isSpectator()) {
                    if (this.getTarget() != bottomTarget) {
                        this.setTarget(bottomTarget);
                    }
                } else if (bottom.getTarget() == null && this.getTarget() != null) {
                    this.setTarget(null);
                }
                this.entityData.set(DATA_IS_CHASING, bottom.entityData.get(DATA_IS_CHASING));
                if (bottom.getAlertState() == ALERT_QUESTION) {
                    this.suspiciousTargetId = bottom.suspiciousTargetId;
                }
                // Observation et signalement vers bottom (suspendus si la tour dort)
                if (!bottomSleeping) {
                    this.tickGoombaTowerObserver(bottom);
                    this.tickGoombaAmbientQuirk();
                    this.updateObservedPlayer();
                } else if (this.getGoombaState() != GOOMBA_STATE_SLEEPING) {
                    this.setGoombaState(GOOMBA_STATE_SLEEPING);
                }
            } else {
                this.stopRiding();
            }
            return;
        }

        this.updateObservedPlayer();

        // Si ce Goomba est en cours de descente le long de la colonne d'une tour alliée pour regagner le sol :
        if (assaultLanding != null) {
            if (dismountHopTicks > 0 && !onGround() && getY() >= assaultLanding.y - 0.5D) {
                // Corriger la dérive au contact de la cible sans modifier la gravité ni traverser les blocs.
                Vec3 velocity = getDeltaMovement();
                Vec3 remaining = assaultLanding.subtract(position()).multiply(1, 0, 1);
                double speed = Math.min(0.42D, remaining.length() * 0.42D);
                Vec3 steering = remaining.normalize().scale(speed);
                setDeltaMovement(steering.x, velocity.y, steering.z);
                return;
            }
            assaultLanding = null;
        }
        if (!deployedGoombas.isEmpty() && holdAssaultTower()) return;
        if (assaultBaseId != -1 && stackJumpTicks == 0 && descendingTowerTicks == 0 && returnFromAssault()) return;

        if (this.descendingTowerTicks > 0) {
            this.tickGoombaTowerDescent();
            return;
        }

        // Si ce Goomba est en plein saut balistique vers le sommet d'une tour alliée :
        if (this.stackJumpTicks > 0) {
            this.towerDismountFallImmune = true;
            if (this.onGround() && this.getDeltaMovement().y <= 0.05D) {
                // Il a touché le sol en retombant au lieu de la tête de son allié : il a raté sa cible !
                this.stackJumpTicks = 0;
                this.stackingTargetId = -1;
                this.stackAttemptCooldown = 30;
                this.fallDistance = 0.0F;
            } else if (this.stackingTargetId != -1) {
                Entity rawBase = this.level().getEntity(this.stackingTargetId);
                if (rawBase instanceof GoombaEntity allyBase
                        && allyBase.isAlive()
                        && !allyBase.isCrushed()
                        && (allyBase.getTowerSize() > 1 || allyBase.onGround())) {
                    GoombaEntity topGoomba = allyBase.getTowerTopGoomba();
                    double topHeadY = topGoomba.getY() + topGoomba.getBbHeight();
                    double vertDiff = this.getY() - topHeadY;
                    double horizDistSq = this.distanceToSqr(topGoomba.getX(), this.getY(), topGoomba.getZ());

                    // Guidage aérodynamique actif en vol : converge en continu vers le centre exact (X, Z) de la tête
                    double airDx = topGoomba.getX() - this.getX();
                    double airDz = topGoomba.getZ() - this.getZ();
                    double airDist = Math.sqrt(airDx * airDx + airDz * airDz);
                    Vec3 curVel = this.getDeltaMovement();
                    if (airDist > 0.002D) {
                        double desiredSpeed = Math.min(0.65D, airDist * 0.85D);
                        double targetVx = (airDx / airDist) * desiredSpeed;
                        double targetVz = (airDz / airDist) * desiredSpeed;
                        this.setDeltaMovement(
                                curVel.x * 0.20D + targetVx * 0.80D,
                                curVel.y,
                                curVel.z * 0.20D + targetVz * 0.80D
                        );
                    } else {
                        this.setDeltaMovement(0.0D, curVel.y, 0.0D);
                    }

                    // 1. Zone d'accroche au sommet :
                    // Capture fluide et robuste :
                    // - Soit proche de la tête (vertDiff entre -0.80D et +1.10D) avec descente ou faible montée (vy <= 0.60D)
                    // - Soit franchissement du plan de la tête entre yo et y
                    boolean crossedHead = (this.yo >= topHeadY - 0.40D && this.getY() <= topHeadY + 0.60D)
                            || (this.yo <= topHeadY + 0.40D && this.getY() >= topHeadY - 0.60D);
                    boolean nearHead = (vertDiff >= -0.90D && vertDiff <= 1.25D);

                    if (horizDistSq <= (returningToTower ? 0.16D : 2.25D) && (crossedHead || nearHead)
                            && getDeltaMovement().y <= (returningToTower ? 0.0D : 0.65D)) {
                        // Double vérification plafond : uniquement pour les renforts venant du sol, PAS pour un Goomba descendant d'une plateforme !
                        if (returningToTower && allyBase.getId() == assaultBaseId) {
                            setPos(topGoomba.getX(), topHeadY, topGoomba.getZ());
                            beginTowerDescent(allyBase);
                            return;
                        }
                        boolean isDescendingPerched = (this.rescueCalledBaseId != -1 || allyBase.rescueDutyStrandedId == this.getId() || this.isOnElevatedPlatform() || this.isStrandedAtDangerousHeight());
                        if (!isDescendingPerched && !allyBase.hasTowerCeilingClearance(this.getBbHeight() + 0.75D)) {
                            this.stackJumpTicks = 0;
                            this.stackingTargetId = -1;
                            this.stackAttemptCooldown = 60;
                            return;
                        }
                        this.stackJumpTicks = 0;
                        this.stackingTargetId = -1;
                        this.rescueCalledBaseId = -1;
                        this.clearRescueDuty();
                        this.stackAttemptCooldown = 120;
                        this.clearAlertState();
                        this.setDeltaMovement(Vec3.ZERO);
                        this.fallDistance = 0.0F; // Atterrissage réussi sur la tête alliée !
                        this.towerDismountFallImmune = false;
                        this.setPos(topGoomba.getX(), topHeadY, topGoomba.getZ());
                        this.startRiding(topGoomba, true);
                        this.towerTopSettlingTicks = TOWER_SETTLE_DURATION_TICKS;
                        topGoomba.towerTopSettlingTicks = TOWER_SETTLE_DURATION_TICKS;
                        allyBase.towerTopSettlingTicks = TOWER_SETTLE_DURATION_TICKS;
                        GoombaEntity driver = allyBase.getTowerBottomGoomba();
                        if (driver.rescueDutyStrandedId == this.getId()) {
                            driver.clearRescueDuty();
                        }

                        // En patrouille calme (sans joueur ciblé), ils s'échangent un très bref regard vertical (12 ticks).
                        // En plein combat, ils n'échangent aucun regard entre eux et fixent directement le joueur !
                        LivingEntity combatTarget = this.getTarget() != null ? this.getTarget() : driver.getTarget();
                        if (combatTarget == null && this.suspiciousTargetId != -1) {
                            Entity suspect = this.level().getEntity(this.suspiciousTargetId);
                            if (suspect instanceof LivingEntity living) {
                                combatTarget = living;
                            }
                        }

                        if (combatTarget == null) {
                            this.towerGlanceTicks = 12;
                            this.towerGlanceTargetId = topGoomba.getId();
                            topGoomba.towerGlanceTicks = 12;
                            topGoomba.towerGlanceTargetId = this.getId();
                        } else {
                            this.towerGlanceTicks = 0;
                            topGoomba.towerGlanceTicks = 0;
                        }

                        // Transmission immédiate de la cible et de l'alerte au conducteur (base de la tour) :
                        if (combatTarget != null && combatTarget.isAlive() && this.isValidAttackTarget(combatTarget)) {
                            boolean driverWasChasing = driver.entityData.get(DATA_IS_CHASING) && driver.getTarget() == combatTarget;
                            driver.setTarget(combatTarget);
                            driver.entityData.set(DATA_IS_CHASING, true);
                            driver.towerEngagedInCombat = true;
                            driver.towerNoUtilityTicks = 0;
                            if (!driverWasChasing) {
                                driver.triggerExclamationAlert(combatTarget, true);
                            }
                        } else {
                            driver.towerEngagedInCombat = false;
                            driver.towerNoUtilityTicks = 0;
                        }

                        if (this.definition != null && this.definition.sounds != null) {
                            float buildPitch = Math.min(2.0F, 1.0F + 0.10F * Math.max(0, driver.getTowerSize() - 1));
                            this.playConfiguredSound(this.definition.sounds.stomp, 0.75F, buildPitch);
                        }
                        return;
                    }

                    // 2. Zone d'approche finale au sommet (dans les ~1.5 blocs au-dessus ou en-dessous) :
                    // Décélération verticale et aspiration magnétique pour atterrir en douceur sans rebondir ni dépasser
                    if (horizDistSq <= 2.5D && vertDiff >= -1.2D && vertDiff <= 2.2D) {
                        double snapDx = (topGoomba.getX() - this.getX()) * 0.80D;
                        double snapDz = (topGoomba.getZ() - this.getZ()) * 0.80D;
                        double approachVy = (vertDiff < 0)
                                ? Math.min(0.42D, Math.max(0.12D, -vertDiff * 0.50D + 0.12D))
                                : Math.max(-0.35D, -vertDiff * 0.45D);
                        this.setDeltaMovement(snapDx, approachVy, snapDz);
                        this.hasImpulse = true;
                    }
                    // 3. Ascension rapide le long de la colonne (tour >= 2 Goombas) :
                    // Impulsion verticale puissante et adaptée à la hauteur pour une montée à ~1 Goomba/sec
                    else if (allyBase.getTowerSize() >= 2 && horizDistSq <= 3.2D && this.getY() < topHeadY - 1.0D) {
                        double neededRise = Math.max(0.5D, topHeadY - this.getY());
                        double desiredClimbVy = Math.min(1.45D, Math.max(0.45D, 0.40D + Math.sqrt(neededRise) * 0.22D));
                        double climbDx = (topGoomba.getX() - this.getX()) * 0.70D;
                        double climbDz = (topGoomba.getZ() - this.getZ()) * 0.70D;
                        this.setDeltaMovement(climbDx, desiredClimbVy, climbDz);
                        this.hasImpulse = true;
                    }
                } else {
                    this.stackJumpTicks = 0;
                    this.stackingTargetId = -1;
                }
            }
        }

        // Si la tour (ou le Goomba de base) attend un Goomba en plein saut depuis les hauteurs :
        // Elle s'arrête net et lève les yeux au ciel pour l'attraper en toute sécurité !
        // La poursuite et le ralliement ne doivent pas effacer la cible du saut en plein vol.
        if (stackJumpTicks > 0 && returningToTower) return;

        GoombaEntity incomingJumper = this.getIncomingJumper();
        if (incomingJumper != null) {
            this.getNavigation().stop();
            this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
            this.getLookControl().setLookAt(incomingJumper.getX(), incomingJumper.getY(), incomingJumper.getZ(), 45.0F, 45.0F);
            return;
        }

        // Si le Goomba au sommet est en cours d'installation / stabilisation sur la tête :
        // La tour maintient son équilibre immobile pour lui permettre de s'installer fermement !
        if (this.towerTopSettlingTicks > 0) {
            this.getNavigation().stop();
            this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
            return;
        }

        if (this.goombaTackleCooldown > 0) {
            this.goombaTackleCooldown--;
        }
        if (this.bonkCooldown > 0) {
            this.bonkCooldown--;
        }
        if (this.stompComboResetTicks > 0) {
            this.stompComboResetTicks--;
            if (this.stompComboResetTicks == 0) {
                this.stompComboPitchStep = 0;
            }
        }

        // États STUNNED (étourdi après Bonk/Jenga) ou FACEPLANT (charge ratée)
        int currentGoombaState = this.getGoombaState();
        if (currentGoombaState == GOOMBA_STATE_STUNNED || currentGoombaState == GOOMBA_STATE_FACEPLANT) {
            if (this.goombaStateTicks > 0) {
                this.goombaStateTicks--;
                this.getNavigation().stop();
                this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
                return;
            } else {
                this.setGoombaState(GOOMBA_STATE_IDLE);
            }
        }

        if (this.goombaTacklingTicks > 0) {
            this.goombaTacklingTicks--;
            if (this.horizontalCollision || this.goombaTacklingTicks == 0) {
                this.goombaTacklingTicks = 0;
                this.setGoombaState(GOOMBA_STATE_FACEPLANT);
                this.goombaStateTicks = 22;
                this.getNavigation().stop();
                this.setDeltaMovement(0.0D, Math.min(0.0D, this.getDeltaMovement().y), 0.0D);
                this.level().playSound(null, this.getX(), this.getY(), this.getZ(),
                        net.minecraft.sounds.SoundEvents.PLAYER_SMALL_FALL,
                        net.minecraft.sounds.SoundSource.HOSTILE, 0.8F, 0.9F);
                return;
            }
        }

        // Panique aquatique : les Goombas ne savent pas nager et paniquent dans l'eau
        if (this.isInWater() && !this.isPassenger()) {
            this.setGoombaState(GOOMBA_STATE_PANIC);
            this.goombaStateTicks = Math.max(this.goombaStateTicks, 20);
        }

        // État de PANIQUE (ex: mort d'un Alpha ou dans l'eau) : fuite aléatoire / vers la terre ferme + particules
        if (this.getGoombaState() == GOOMBA_STATE_PANIC) {
            if (this.goombaStateTicks > 0) {
                this.goombaStateTicks--;
                this.setTarget(null);
                this.entityData.set(DATA_IS_CHASING, false);
                if (this.level() instanceof ServerLevel serverLevel && this.tickCount % 4 == 0) {
                    serverLevel.sendParticles(
                            net.minecraft.core.particles.ParticleTypes.SPLASH,
                            this.getX(),
                            this.getY() + this.getBbHeight() + 0.1D,
                            this.getZ(),
                            2,
                            0.25D, 0.1D, 0.25D,
                            0.02D
                    );
                }
                if (!this.isPassenger()) {
                    if (this.isInWater()) {
                        if (this.horizontalCollision || this.random.nextFloat() < 0.25F) {
                            this.setDeltaMovement(this.getDeltaMovement().x, Math.max(this.getDeltaMovement().y, 0.28D), this.getDeltaMovement().z);
                        }
                        BlockPos dryPos = this.findNearestDryLandPos(6);
                        if (dryPos != null) {
                            this.getNavigation().moveTo(dryPos.getX() + 0.5D, dryPos.getY(), dryPos.getZ() + 0.5D,
                                    this.getNavigationSpeedModifier(this.getTargetRunSpeed()));
                        } else if (this.getNavigation().isDone() || this.tickCount % 10 == 0) {
                            double angle = this.random.nextDouble() * Math.PI * 2.0D;
                            this.getNavigation().moveTo(this.getX() + Math.cos(angle) * 6.0D, this.getY() + 1.0D,
                                    this.getZ() + Math.sin(angle) * 6.0D, this.getNavigationSpeedModifier(this.getTargetRunSpeed()));
                        }
                    } else if (this.getNavigation().isDone() || this.tickCount % 12 == 0) {
                        double angle = this.random.nextDouble() * Math.PI * 2.0D;
                        double rx = this.getX() + Math.cos(angle) * 8.0D;
                        double rz = this.getZ() + Math.sin(angle) * 8.0D;
                        this.getNavigation().moveTo(rx, this.getY(), rz, this.getNavigationSpeedModifier(this.getTargetRunSpeed()));
                    }
                }
                return;
            } else {
                this.setGoombaState(GOOMBA_STATE_IDLE);
            }
        }

        // Distraction par Goomnut au sol
        if (this.goomnutEatTicks > 0) {
            this.goomnutEatTicks--;
            this.getNavigation().stop();
            this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
            return;
        }
        if (!this.isPassenger() && this.getTarget() == null && !this.entityData.get(DATA_IS_CHASING)
                && this.tickGoomnutDistraction()) {
            return;
        }

        // Sommeil empilé nocturne (GOOMBA_STATE_SLEEPING)
        if (this.tickGoombaNightSleep()) {
            return;
        }

        if (this.getAlertState() == ALERT_QUESTION) {
            int desiredQState = (this.suspiciousPauseTicks > 0 || this.postChaseLookoutTicks > 0)
                    ? GOOMBA_STATE_SUSPICIOUS
                    : GOOMBA_STATE_SEARCHING;
            if (this.getGoombaState() != desiredQState && this.getGoombaState() != GOOMBA_STATE_PANIC) {
                this.setGoombaState(desiredQState);
            }
        } else if (this.targetInvestigateTicks > 0 && this.getGoombaState() != GOOMBA_STATE_SEARCHING) {
            this.setGoombaState(GOOMBA_STATE_SEARCHING);
        } else if (this.targetInvestigateTicks <= 0
                && this.getAlertState() == ALERT_NONE
                && !this.entityData.get(DATA_IS_CHASING)
                && this.getTarget() == null
                && (this.getGoombaState() == GOOMBA_STATE_SEARCHING
                    || this.getGoombaState() == GOOMBA_STATE_ALERTED
                    || this.getGoombaState() == GOOMBA_STATE_SUSPICIOUS)) {
            this.setGoombaState(GOOMBA_STATE_IDLE);
        }

        // Mission de sauvetage d'un allié coincé en hauteur : PRIORITAIRE sur l'attaque du joueur !
        // (seuls les Goombas affectés au groupe de sauvetage l'exécutent, les autres continuent le combat)
        if (this.tickGoombaRescueDuty()) {
            return;
        }

        // Détection sensorielle :
        // Si c'est un Goomba solo (!isVehicle()), il effectue sa propre détection sensorielle.
        // Si c'est la base d'une tour (isVehicle()), elle se contente d'exécuter la motricité (marcher, sauter)
        // et prend 100% de ses ordres de ciblage et d'alerte du Goomba tout en haut (la tourelle commandante) !
        if (!this.isVehicle()) {
            this.tickGoombaDetection();
        }

        LivingEntity target = this.getTarget();
        boolean validTarget = this.isValidAttackTarget(target)
                && this.isWithinGoombaPursuitRange(target);

        if (validTarget && target != null) {
            this.towerEngagedInCombat = true;
            if (!this.entityData.get(DATA_IS_CHASING)) {
                this.triggerExclamationAlert(target, true);
            }

            // Priorité absolue : Attaquer l'ennemi !
            // Si ce Goomba perché attendait une tour de sauvetage et repère un ennemi à son niveau ou accessible :
            // il annule l'attente de sauvetage pour pourchasser l'ennemi immédiatement.
            double heightDiffToTarget = target.getY() - this.getY();
            if (heightDiffToTarget > -SAFE_GOOMBA_DROP_HEIGHT && heightDiffToTarget < 1.85D) {
                this.cancelRescueCalled();
            }

            // Si ce Goomba a la cible en visuel direct, il transmet régulièrement des coordonnées fraîches à toute la meute
            if (this.hasLineOfSight(target) && this.tickCount % 10 == (Math.abs(this.getId()) % 10)) {
                this.broadcastTargetIntelToPack(target);
            }

            if (this.goombaAlertHopTicks > 0) {
                this.goombaAlertHopTicks--;
                this.getNavigation().stop();
                double dx = target.getX() - this.getX();
                double dz = target.getZ() - this.getZ();
                float targetYaw = (float) (Math.atan2(dz, dx) * (180.0D / Math.PI)) - 90.0F;
                this.setYRot(targetYaw);
                this.yBodyRot = targetYaw;
                this.yHeadRot = targetYaw;
                return;
            }

            double heightDiff = target.getY() - this.getY();
            boolean targetElevated = heightDiff >= 1.85D;
            float currentTowerHeight = this.getTowerTotalHeight();
            boolean towerTooShort = currentTowerHeight < heightDiff - 0.25D;

            // Si la cible est en contrebas (>= 3.25 blocs plus bas) ET que le Goomba est véritablement isolé sans chemin autour/en bas :
            // il s'arrête au bord du précipice, tente de sauter sur une tour en bas ou appelle des secours.
            // S'il a un chemin de contournement / de descente, on laisse tickGoombaTacticalPursuit le guider !
            if (heightDiff <= -SAFE_GOOMBA_DROP_HEIGHT) {
                this.ledgeAssaultTicks = 0;
                if ((this.isAtBrinkOfCliffToward(target) || this.isDangerousDropAhead(target.getX() - this.getX(), target.getZ() - this.getZ(), SAFE_GOOMBA_DROP_HEIGHT))
                        && this.isStrandedAtDangerousHeight()) {
                    this.getNavigation().stop();
                    this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
                    this.getLookControl().setLookAt(target, 45.0F, 45.0F);
                    double dx = target.getX() - this.getX();
                    double dz = target.getZ() - this.getZ();
                    if (dx * dx + dz * dz > 0.001D) {
                        float lookYaw = (float) (Math.atan2(dz, dx) * (180.0D / Math.PI)) - 90.0F;
                        this.setYRot(lookYaw);
                        this.yBodyRot = lookYaw;
                        this.yHeadRot = lookYaw;
                    }

                    // S'il y a une tour en bas au pied de la falaise, il peut sauter dessus pour descendre en douceur :
                    if (this.tryAutonomousJumpOntoTowerBelow(7.0D)) {
                        return;
                    }
                    // Sinon, organise un sauvetage ou attend en sécurité au bord de la falaise
                    this.tickGoombaStrandedRescueRally();
                    return;
                }
            }

            // RÈGLE D'OR : Dès qu'un ennemi est à une hauteur directement accessible (-3.25 à +1.85 blocs),
            // la tour explose pour attaquer en meute (elle n'explose jamais si l'ennemi est tombé dans un précipice >= 3.25 blocs).
            if (heightDiff > -SAFE_GOOMBA_DROP_HEIGHT && heightDiff < 1.85D && this.isVehicle() && !this.isRescueTowerInService() && this.rescueDutyStrandedId == -1 && this.powerUpBlockTarget == null) {
                if (this.explodeTowerIntoFlock(target)) {
                    return;
                }
            }

            // Si la cible est perchée en hauteur (au moins 2 blocs) et que la tour (ou le Goomba solo) est trop basse pour l'atteindre :
            // La base sonne le ralliement des renforts dans toute la zone (jusqu'à 32 blocs) pour agrandir la tour !
            if (targetElevated && towerTooShort && this.ledgeAssaultTicks <= 0) {
                this.tickGoombaReinforcementRally(target);
            }

            // Charge / Plaquage (Tackle) : uniquement à courte portée (1.6m à 2.6m) au même niveau.
            // Si la cible esquive ou si le Goomba percute un mur -> FACEPLANT
            if (!this.isVehicle() && !this.isPassenger() && this.onGround()
                    && this.goombaTackleCooldown <= 0 && this.goombaTacklingTicks <= 0
                    && Math.abs(heightDiff) < 1.2D && this.hasLineOfSight(target)) {
                double distSqToTarget = this.distanceToSqr(target);
                if (distSqToTarget >= 2.56D && distSqToTarget <= 6.76D) {
                    Vec3 toTarget = new Vec3(target.getX() - this.getX(), 0.0D, target.getZ() - this.getZ());
                    if (toTarget.lengthSqr() > 0.001D) {
                        Vec3 dir = toTarget.normalize();
                        if (!this.isDangerousDropAhead(dir.x, dir.z, SAFE_GOOMBA_DROP_HEIGHT)) {
                            this.setDeltaMovement(dir.x * 0.56D, 0.20D, dir.z * 0.56D);
                            this.hasImpulse = true;
                            this.goombaTacklingTicks = 10;
                            this.goombaTackleCooldown = 160;
                            float yaw = (float) (Math.atan2(dir.z, dir.x) * (180.0D / Math.PI)) - 90.0F;
                            this.setYRot(yaw);
                            this.yBodyRot = yaw;
                            this.yHeadRot = yaw;
                        }
                    }
                }
            }

            // Si ce Goomba porte une tour : gestion du désassemblage tactique et de l'assaut en courte échelle
            if (this.isVehicle()) {
                this.tickGoombaTowerDisassembly(target);
            }

            // Gestion intelligente du blocage de siège en tour (recherche d'un autre flanc puis abandon de l'agression) :
            if (!targetElevated || this.powerUpBlockTarget != null) {
                this.siegeStuckTicks = 0;
                this.siegeAttemptPhase = 0;
                this.failedStagingPos = null;
            } else if (targetElevated) {
                boolean isTower = this.isVehicle() || this.getTowerSize() > 1;
                boolean canClimb = isTower && this.canTowerClimbToLedge(target);

                if (!canClimb && deployedGoombas.isEmpty() && (isTower || isPrimarySiegeTower(target))) {
                    BlockPos staging = this.findGroundStagingPos(target);
                    double distSqToStaging = this.distanceToSqr(staging.getX() + 0.5D, this.getY(), staging.getZ() + 0.5D);
                    boolean isImmobile = distSqToStaging <= 1.2D
                            || this.getDeltaMovement().horizontalDistanceSqr() < 0.002D
                            || this.getNavigation().isDone();

                    // Si la tour (ou le Goomba solo) est au pied du perchoir et qu'aucun Goomba n'est en train de grimper en ce moment :
                    if (isImmobile && !this.hasActiveClimber() && this.towerTopSettlingTicks <= 0) {
                        this.siegeStuckTicks++;

                        if (this.siegeStuckTicks >= 80) { // ~4 secondes d'attente immobile au pied du perchoir
                            if (this.siegeAttemptPhase == 0 && isTower) {
                                // 1. Recherche d'un autre moyen de monter (autre flanc / autre côté du perchoir) :
                                this.siegeAttemptPhase = 1;
                                this.siegeStuckTicks = 0;
                                this.failedStagingPos = this.blockPosition();
                                if (this.definition != null && this.definition.sounds != null) {
                                    this.playConfiguredSound(this.definition.sounds.ambient, 0.90F, 1.35F);
                                }
                                if (this.level() instanceof ServerLevel serverLevel) {
                                    serverLevel.sendParticles(
                                            ParticleTypes.ANGRY_VILLAGER,
                                            this.getX(),
                                            this.getY() + this.getTowerTotalHeight() + 0.35D,
                                            this.getZ(),
                                            4,
                                            0.25D,
                                            0.15D,
                                            0.25D,
                                            0.0D
                                    );
                                }
                            } else {
                                // 2. Échec répété ou solo : abandon de l'agression, démontage en meute et retour au calme !
                                this.giveUpAggressionOnUnreachableTarget(target);
                                return;
                            }
                        }
                    } else if (this.hasActiveClimber() || this.towerTopSettlingTicks > 0) {
                        this.siegeStuckTicks = 0;
                    }
                } else {
                    this.siegeStuckTicks = 0;
                }
            }

            // Évaluation tactique Power-Up : Si la cible domine (armure/équipement/power-up ou Goombas en sous-nombre),
            // et qu'un power-up (ou bloc ? contenant un power-up avantageux) est à proximité, le Goomba va chercher à le prendre !
            if (this.tickGoombaPowerUpSeeking(target)) {
                return;
            }

            // 1. Vérifie si ce Goomba solo a un BUT PRÉCIS de sauter sur un allié pour former/agrandir une pile :
            if (!this.isInGoombaTower() && this.stackJumpTicks <= 0 && this.tickGoombaTacticalStacking(target)) {
                return;
            }

            // 2. Sinon, poursuite tactique (staging ground au pied du perchoir si la cible est perchée, ou tenaille au sol) :
            if (this.stackJumpTicks <= 0 && this.dismountHopTicks <= 0) {
                this.tickGoombaTacticalPursuit(target);
            }
        } else {
            boolean wasChasing = this.entityData.get(DATA_IS_CHASING);
            LivingEntity lostTarget = this.getTarget();
            if (wasChasing || lostTarget != null) {
                this.entityData.set(DATA_IS_CHASING, false);
                this.setTarget(null);
                this.clearAlertState();

                // Nettoie aussi la cible et l'aggro sur TOUS les passagers de la tour pour stopper immédiatement tout signal sonore
                GoombaEntity current = this;
                int safety = 0;
                while (!current.getPassengers().isEmpty()
                        && current.getPassengers().get(0) instanceof GoombaEntity passengerGoomba
                        && safety++ < MAX_TOWER_TRAVERSAL) {
                    passengerGoomba.setTarget(null);
                    passengerGoomba.entityData.set(DATA_IS_CHASING, false);
                    passengerGoomba.clearAlertState();
                    current = passengerGoomba;
                }

                if (wasChasing) {
                    if (this.lastKnownTargetPos != null) {
                        // Une cible s'est cachée ou a disparu des capteurs !
                        // Les Goombas vont se déplacer eux-mêmes (de façon neutre, pas agressive) au dernier endroit enregistré où la cible a été aperçue ou entendue.
                        this.targetInvestigateTicks = 160; // 8 secondes de recherche
                        this.postChaseLookoutTicks = 0;
                        this.getNavigation().moveTo(
                                this.lastKnownTargetPos.x,
                                this.lastKnownTargetPos.y,
                                this.lastKnownTargetPos.z,
                                this.getNavigationSpeedModifier(this.getTargetWalkSpeed())
                        );

                        List<GoombaEntity> nearbyComrades = this.level().getEntitiesOfClass(
                                GoombaEntity.class,
                                this.getBoundingBox().inflate(18.0D, 10.0D, 18.0D),
                                e -> e != this && e.isAlive() && !e.isCrushed() && "goomba".equalsIgnoreCase(e.getMobId())
                        );
                        for (GoombaEntity comrade : nearbyComrades) {
                            if (comrade.postChaseLookoutTicks <= 0 && (comrade.entityData.get(DATA_IS_CHASING) || comrade.getTarget() == null || comrade.getTarget() == lostTarget)) {
                                comrade.entityData.set(DATA_IS_CHASING, false);
                                comrade.setTarget(null);
                                comrade.clearAlertState();
                                comrade.lastKnownTargetPos = this.lastKnownTargetPos;
                                comrade.targetInvestigateTicks = 160;
                                comrade.postChaseLookoutTicks = 0;
                                comrade.getNavigation().moveTo(
                                        this.lastKnownTargetPos.x,
                                        this.lastKnownTargetPos.y,
                                        this.lastKnownTargetPos.z,
                                        comrade.getNavigationSpeedModifier(comrade.getTargetWalkSpeed())
                                );
                            }
                        }
                    } else {
                        // Pas d'endroit précis enregistré : vigie en tour pour observer les alentours
                        this.postChaseLookoutTicks = 160; // 8 secondes de vigie
                        this.postChaseLookoutPos = this.position();
                        this.triggerQuestionAlert();

                        List<GoombaEntity> nearbyComrades = this.level().getEntitiesOfClass(
                                GoombaEntity.class,
                                this.getBoundingBox().inflate(18.0D, 10.0D, 18.0D),
                                e -> e != this && e.isAlive() && !e.isCrushed() && "goomba".equalsIgnoreCase(e.getMobId())
                        );
                        for (GoombaEntity comrade : nearbyComrades) {
                            if (comrade.postChaseLookoutTicks <= 0 && (comrade.entityData.get(DATA_IS_CHASING) || comrade.getTarget() == null)) {
                                comrade.entityData.set(DATA_IS_CHASING, false);
                                comrade.setTarget(null);
                                comrade.postChaseLookoutTicks = 160;
                                comrade.postChaseLookoutPos = this.position();
                                comrade.triggerQuestionAlert();
                            }
                        }
                    }
                }
            }

            // Déplacement neutre vers le dernier endroit vu ou entendu d'une cible qui s'est cachée :
            if (this.targetInvestigateTicks > 0) {
                this.targetInvestigateTicks--;
                if (this.lastKnownTargetPos != null) {
                    double distSq = this.distanceToSqr(this.lastKnownTargetPos);
                    double walkSpeedMod = this.getNavigationSpeedModifier(this.getTargetWalkSpeed());
                    if (distSq > 2.0D && (!this.getNavigation().isInProgress() || this.tickCount % 20 == 0)) {
                        this.getNavigation().moveTo(
                                this.lastKnownTargetPos.x,
                                this.lastKnownTargetPos.y,
                                this.lastKnownTargetPos.z,
                                walkSpeedMod
                        );
                    }
                    if (distSq <= 2.0D) {
                        if (this.targetInvestigateTicks > 60) {
                            this.targetInvestigateTicks = 60;
                            if (this.getAlertState() == ALERT_NONE) {
                                this.triggerQuestionAlert();
                            }
                        }
                        this.getNavigation().stop();
                        this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
                    }
                    if (this.targetInvestigateTicks == 0) {
                        this.lastKnownTargetPos = null;
                        this.clearAlertState();
                        this.setGoombaState(GOOMBA_STATE_IDLE);
                    }
                } else {
                    this.targetInvestigateTicks = 0;
                    this.clearAlertState();
                    this.setGoombaState(GOOMBA_STATE_IDLE);
                }
            }

            // Tour d'observation post-perte d'agro :
            if (this.postChaseLookoutTicks > 0) {
                this.postChaseLookoutTicks--;
                if (this.postChaseLookoutTicks == 0) {
                    // Le délai de recherche est expiré : la tour a fini sa tâche de surveillance sans trouver d'ennemi !
                    this.postChaseLookoutPos = null;
                    if (this.isVehicle()) {
                        this.explodeTowerIntoFlock(null);
                    }
                    this.clearAlertState();
                } else if (this.tickGoombaPostChaseLookout()) {
                    return;
                }
            }

            // Retour sur l'herbe des Goombas suspendus sur une plateforme après le combat :
            if (this.tickGoombaStrandedPlatformReturn()) {
                return;
            }

            // En patrouille calme : si ce Goomba est perché en hauteur et risquerait de mourir de chute,
            // il s'arrête au bord et organise un sauvetage en tour-ascenseur avec les autres Goombas !
            if (this.isStrandedAtDangerousHeight() || this.isOnElevatedPlatform()) {
                this.getNavigation().stop();
                this.tickGoombaStrandedRescueRally();
                return;
            }

            // Détection proactive par les Goombas au sol d'un congénère coincé en hauteur :
            if (this.getTarget() == null && !this.isInGoombaTower() && this.rescueDutyStrandedId == -1 && this.tickCount % 10 == (Math.abs(this.getId()) % 10)) {
                List<GoombaEntity> strandedAllies = this.level().getEntitiesOfClass(
                        GoombaEntity.class,
                        this.getBoundingBox().inflate(32.0D, 32.0D, 32.0D),
                        e -> e != this && e.isAlive() && !e.isCrushed() && !e.isPassenger()
                                && "goomba".equalsIgnoreCase(e.getMobId())
                                && e.getY() >= this.getY() + SAFE_GOOMBA_DROP_HEIGHT
                                && e.isStrandedAtDangerousHeight()
                );
                if (!strandedAllies.isEmpty()) {
                    GoombaEntity stranded = strandedAllies.get(0);
                    BlockPos staging = stranded.findRescueStagingPosBelow();
                    if (staging != null) {
                        this.assignRescueDuty(stranded, this, staging);
                    }
                }
            }

            // En patrouille calme : si ce Goomba est recruté pour participer à une tour de sauvetage au sol,
            // il poursuit son empilement vers la tour de secours !
            if (this.stackingTargetId != -1) {
                Entity rawRescueTarget = this.level().getEntity(this.stackingTargetId);
                if (rawRescueTarget instanceof GoombaEntity rescueTarget && rescueTarget.isAlive() && !rescueTarget.isCrushed()) {
                    if (this.tickGoombaTacticalStacking(null)) {
                        return;
                    }
                } else {
                    this.stackingTargetId = -1;
                }
            }

            // Si la tour avait été formée ou engagée en combat et qu'il n'y a plus de cible (hors doute "?"),
            // elle n'a plus d'utilité et se désassemble progressivement pour reprendre la patrouille !
            if (this.isVehicle()) {
                this.tickGoombaTowerDisassembly(null);
            } else {
                this.towerEngagedInCombat = false;
                this.towerNoUtilityTicks = 0;
            }

            // Pendant la phase d'interrogation ("?"), le Goomba observe sur place pendant ~1.4s puis avance vers le lieu suspecté
            if (this.getAlertState() == ALERT_QUESTION) {
                if (this.rescueDutyStrandedId == -1) {
                    if (this.suspiciousPauseTicks > 0 || this.postChaseLookoutTicks > 0 || this.lastKnownTargetPos == null) {
                        this.getNavigation().stop();
                    }
                    return;
                }
            }

            // Animation "quirk" jouée spontanément hors contexte (toujours superposée avec "idle") pour donner plus de vie au Goomba !
            this.tickGoombaAmbientQuirk();
            if (this.ambientQuirkActiveTicks > 0) {
                this.getNavigation().stop();
                return;
            }

            // En patrouille calme : si deux Goombas (ou deux tours) au sol se rentrent dedans, ils font demi-tour (comme dans Super Mario Bros.)
            if (this.patrolTurnCooldown <= 0 && this.getDeltaMovement().horizontalDistanceSqr() > 0.0005D) {
                List<GoombaEntity> bumpedGoombas = this.level().getEntitiesOfClass(
                        GoombaEntity.class,
                        this.getBoundingBox().inflate(0.15D),
                        e -> e != this
                                && !e.isPassenger()
                                && e.getTowerBottomGoomba() != this
                                && e.isAlive()
                                && !e.isCrushed()
                                && "goomba".equalsIgnoreCase(e.getMobId())
                );
                if (!bumpedGoombas.isEmpty()) {
                    this.patrolTurnCooldown = 35;
                    float reversedYaw = Mth.wrapDegrees(this.getYRot() + 180.0F);
                    this.setYRot(reversedYaw);
                    this.yBodyRot = reversedYaw;
                    this.yHeadRot = reversedYaw;
                    double rad = Math.toRadians(reversedYaw + 90.0D);
                    this.getNavigation().moveTo(
                            this.getX() + Math.cos(rad) * 4.0D,
                            this.getY(),
                            this.getZ() + Math.sin(rad) * 4.0D,
                            this.getNavigationSpeedModifier(this.getTargetWalkSpeed())
                    );
                }
            }
        }
    }

    /**
     * Rôle de COMMANDANT de la tour (Goomba tout en haut) :
     * - Il sert de vigie et de poste de commandement grâce à sa position surélevée.
     * - Il détecte les ennemis, les suspects et les congénères perchés à grande distance (jusqu'à 36 blocs).
     * - Il transmet immédiatement ses signaux d'attaque ('!'), de doute ('?') et de ciblage au Goomba du bas (bottom).
     * - Le Goomba du bas reçoit les signaux et manœuvre la tour (marche, sprint, saut).
     * - Tous les Goombas restent 100% alignés et regardent droit devant ensemble !
     */
    private void tickGoombaTowerCommander(GoombaEntity bottom) {
        this.fallDistance = 0.0F;
        LivingEntity combatTarget = this.getTarget();

        // 1. Validation de la cible actuelle
        if (combatTarget != null) {
            if (!combatTarget.isAlive() || !this.isValidAttackTarget(combatTarget)
                    || (combatTarget instanceof Player p && (p.isCreative() || p.isSpectator()))) {
                combatTarget = null;
                this.setTarget(null);
            }
        }

        // Si bottom a une cible valide mais pas top, top l'adopte
        if (combatTarget == null && bottom.getTarget() != null && bottom.getTarget().isAlive() && this.isValidAttackTarget(bottom.getTarget())) {
            combatTarget = bottom.getTarget();
            this.setTarget(combatTarget);
        }

        // 2. Détection panoramique en hauteur si aucune cible n'est active (rayon max 20m en temps réel)
        if (combatTarget == null && this.tickCount % 4 == (Math.abs(this.getId()) % 4)) {
            List<LivingEntity> potentialTargets = this.level().getEntitiesOfClass(
                    LivingEntity.class,
                    this.getBoundingBox().inflate(20.0D, 12.0D, 20.0D),
                    e -> this.isValidAttackTarget(e) && this.distanceToSqr(e) <= 400.0D
            );
            if (!potentialTargets.isEmpty()) {
                potentialTargets.sort(Comparator.comparingDouble(this::distanceToSqr));
                for (LivingEntity candidate : potentialTargets) {
                    double dist = this.distanceTo(candidate);
                    if (dist > 20.0D) {
                        continue;
                    }
                    if (this.hasLineOfSight(candidate)) {
                        // Si la tour n'est pas déjà engagée en combat :
                        if (!bottom.entityData.get(DATA_IS_CHASING) && bottom.getTarget() == null) {
                            double horizDist = Math.sqrt(this.distanceToSqr(candidate.getX(), this.getY(), candidate.getZ()));
                            if (horizDist <= 2.2D && Math.abs(candidate.getY() - this.getY()) <= 1.5D) {
                                // Contact réflexe immédiat au corps-à-corps
                                combatTarget = candidate;
                                this.setTarget(combatTarget);
                            } else if (bottom.getAlertState() == ALERT_NONE && bottom.questionCooldown <= 0) {
                                if (this.unconfirmedSuspectId == -1 || candidate.getId() != this.unconfirmedSuspectId || this.unconfirmedSuspectCooldown <= 0) {
                                    // Détection visuelle à distance : RÉACTION "?" OBLIGATOIRE D'ABORD puis avancée après 1-2s !
                                    bottom.lastKnownTargetPos = candidate.position();
                                    bottom.triggerQuestionAlert(candidate);
                                    break;
                                }
                            }
                        } else {
                            combatTarget = candidate;
                            this.setTarget(combatTarget);
                            break;
                        }
                    } else {
                        // Pas de vue directe (obstacle/mur), mais bruit de cible audible (course / sprint / pas) :
                        // Alerte '?' et orientation vers le son, SANS attaquer !
                        double audibleRange = getTargetAudibleSoundRange(candidate);
                        if (dist <= audibleRange && bottom.getAlertState() == ALERT_NONE && bottom.questionCooldown <= 0) {
                            bottom.lastKnownTargetPos = candidate.position();
                            bottom.suspiciousSoundPos = candidate.position();
                            bottom.triggerQuestionAlert(candidate);
                            break;
                        }
                    }
                }
            }
        }

        // 3. Transmission des signaux et ordres de combat à bottom
        if (combatTarget != null) {
            this.entityData.set(DATA_IS_CHASING, true);
            boolean driverWasChasing = bottom.entityData.get(DATA_IS_CHASING) && bottom.getTarget() == combatTarget;
            bottom.setTarget(combatTarget);
            bottom.entityData.set(DATA_IS_CHASING, true);
            bottom.towerEngagedInCombat = true;
            bottom.towerNoUtilityTicks = 0;
            bottom.receiveTowerObserverTargetReport(combatTarget);
            if (this.tickCount % 10 == (Math.abs(this.getId()) % 10)) {
                this.broadcastTargetIntelToPack(combatTarget);
            }
            if (!driverWasChasing && bottom.getAlertState() != ALERT_EXCLAMATION) {
                bottom.triggerExclamationAlert(combatTarget, true);
            }
        } else {
            this.entityData.set(DATA_IS_CHASING, false);
            if (bottom.getTarget() != null && !bottom.getTarget().isAlive()) {
                bottom.setTarget(null);
                bottom.entityData.set(DATA_IS_CHASING, false);
            }

            if (bottom.getAlertState() == ALERT_QUESTION) {
                Entity suspect = bottom.suspiciousTargetId != -1 ? this.level().getEntity(bottom.suspiciousTargetId) : null;
                LivingEntity livingSuspect = (suspect instanceof LivingEntity living && this.isValidAttackTarget(living)) ? living : null;
                boolean hasSight = livingSuspect != null && this.hasLineOfSight(livingSuspect);
                if (hasSight) {
                    bottom.lastKnownTargetPos = livingSuspect.position();
                } else if (livingSuspect != null && this.distanceTo(livingSuspect) <= bottom.getEffectiveAudibleRange(livingSuspect)) {
                    bottom.lastKnownTargetPos = livingSuspect.position();
                }

                Vec3 lookTarget = livingSuspect != null && (hasSight || bottom.suspiciousPauseTicks > 0)
                        ? livingSuspect.position()
                        : (bottom.lastKnownTargetPos != null ? bottom.lastKnownTargetPos : bottom.suspiciousSoundPos);
                if (lookTarget != null) {
                    double dx = lookTarget.x - bottom.getX();
                    double dz = lookTarget.z - bottom.getZ();
                    if (dx * dx + dz * dz > 0.001D) {
                        float desiredYaw = (float) (Math.atan2(dz, dx) * (180.0D / Math.PI)) - 90.0F;
                        float turnedYaw = Mth.rotLerp(0.24F, bottom.getYRot(), desiredYaw);
                        bottom.setYRot(turnedYaw);
                        bottom.yBodyRot = turnedYaw;
                        bottom.yHeadRot = turnedYaw;
                    }
                }

                if (bottom.suspiciousPauseTicks > 0) {
                    bottom.suspiciousPauseTicks--;
                    bottom.getNavigation().stop();
                    bottom.setDeltaMovement(0.0D, bottom.getDeltaMovement().y, 0.0D);
                } else {
                    bottom.suspiciousAdvancedSteps++;
                    bottom.advanceTowardSuspectedPos();
                }

                if (livingSuspect != null && hasSight && this.distanceToSqr(livingSuspect) <= 400.0D) {
                    double dist = this.distanceTo(livingSuspect);
                    double horizDist = Math.sqrt(this.distanceToSqr(livingSuspect.getX(), bottom.getY(), livingSuspect.getZ()));
                    double noticeableDist = bottom.getNoticeableConfirmDistance(livingSuspect);
                    boolean reflexContact = horizDist <= 1.65D && Math.abs(livingSuspect.getY() - bottom.getY()) <= 1.5D;
                    boolean wakeConfirmed = bottom.wokeFromSleepToAttack && bottom.suspiciousPauseTicks <= 0;
                    boolean soundSightConfirmed = bottom.suspiciousFromSound && bottom.suspiciousPauseTicks <= 0;
                    boolean closeConfirmedAfterDelay = bottom.suspiciousPauseTicks <= 0
                            && bottom.suspiciousAdvancedSteps >= 8
                            && dist <= noticeableDist;
                    if (reflexContact || wakeConfirmed || soundSightConfirmed || closeConfirmedAfterDelay) {
                        bottom.suspiciousPauseTicks = 0;
                        bottom.suspiciousAdvanceTicks = 0;
                        bottom.wokeFromSleepToAttack = false;
                        bottom.suspiciousFromSound = false;
                        bottom.triggerExclamationAlert(livingSuspect, true);
                    }
                } else if (livingSuspect == null && bottom.lastKnownTargetPos == null && bottom.suspiciousSoundPos == null) {
                    bottom.clearAlertState();
                }
            }
        }
    }

    /**
     * RÈGLE D'OR : Uniquement et uniquement après avoir perdu de vue un ennemi qu'ils pourchassaient,
     * quand ils perdent l'agro, les Goombas s'assemblent en tour pour voir s'il n'est pas dans les parages.
     * Le Goomba du sommet scrute les alentours (jusqu'à 36 blocs) :
     * - S'il repère l'ennemi : signal '!' transmis à la base, reprise immédiate de la chasse !
     * - Si le délai expire (8 secondes) sans le trouver : la tour a fini sa tâche et EXPLOSE en meute !
     */
    private boolean tickGoombaPostChaseLookout() {
        if (!"goomba".equalsIgnoreCase(this.getMobId())) {
            return false;
        }

        // Si ce Goomba est passager d'une tour, son rôle de vigie est assuré au sommet
        if (this.isPassenger()) {
            return true;
        }

        Vec3 searchCenter = this.postChaseLookoutPos != null ? this.postChaseLookoutPos : this.position();

        // 1. Détection d'un ennemi réapparu dans les parages depuis le haut de la tour (rayon max 20m) :
        GoombaEntity topGoomba = this.getTowerTopGoomba();
        List<LivingEntity> targets = this.level().getEntitiesOfClass(
                LivingEntity.class,
                topGoomba.getBoundingBox().inflate(20.0D, 12.0D, 20.0D),
                e -> this.isValidAttackTarget(e) && topGoomba.distanceToSqr(e) <= 400.0D
        );
        if (!targets.isEmpty()) {
            LivingEntity foundTarget = topGoomba.nearestEntity(targets);
            if (topGoomba.hasLineOfSight(foundTarget) && topGoomba.distanceToSqr(foundTarget) <= 400.0D) {
                this.postChaseLookoutTicks = 0;
                this.postChaseLookoutPos = null;
                this.setTarget(foundTarget);
                this.entityData.set(DATA_IS_CHASING, true);
                this.triggerExclamationAlert(foundTarget, true);
                return true;
            }
        }

        // 2. Si le compte à rebours de recherche est expiré :
        // La tour a fini sa tâche de surveillance sans trouver d'ennemi : elle EXPLOSE en meute !
        if (this.postChaseLookoutTicks <= 0) {
            this.postChaseLookoutPos = null;
            if (this.isVehicle()) {
                this.explodeTowerIntoFlock(null);
            }
            this.clearAlertState();
            return false;
        }

        // 3. Assemblage en tour de vigie autour du point de perte de vue :
        List<GoombaEntity> bases = this.level().getEntitiesOfClass(
                GoombaEntity.class,
                new AABB(searchCenter.x - 16.0D, searchCenter.y - 6.0D, searchCenter.z - 16.0D,
                        searchCenter.x + 16.0D, searchCenter.y + 6.0D, searchCenter.z + 16.0D),
                e -> e.isAlive() && !e.isCrushed() && !e.isPassenger() && "goomba".equalsIgnoreCase(e.getMobId())
                        && e.postChaseLookoutTicks > 0
        );

        if (bases.isEmpty()) {
            return false;
        }

        bases.sort(Comparator.comparingInt(GoombaEntity::getTowerSize).reversed()
                .thenComparingDouble(e -> e.distanceToSqr(searchCenter)));
        GoombaEntity chosenBase = bases.get(0);

        if (this == chosenBase) {
            // Rôle de BASE : se tenir stable au point de recherche et porter la tour de vigie
            double distSq = this.distanceToSqr(searchCenter.x, this.getY(), searchCenter.z);
            double walkSpeedMod = this.getNavigationSpeedModifier(this.getTargetWalkSpeed());
            if (distSq > 0.8D) {
                this.getMoveControl().setWantedPosition(searchCenter.x, this.getY(), searchCenter.z, walkSpeedMod);
            } else {
                this.getNavigation().stop();
                this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
            }
            return true;
        }

        // Rôle d'EMPILEUR : courir vers la base et sauter dessus pour élever la tour de guet (max 4 Goombas)
        if (chosenBase.getTowerSize() >= 4) {
            double angle = (Math.abs(this.getId()) % 8) * (Math.PI / 4.0D);
            double guardX = chosenBase.getX() + Math.cos(angle) * 2.0D;
            double guardZ = chosenBase.getZ() + Math.sin(angle) * 2.0D;
            if (this.distanceToSqr(guardX, this.getY(), guardZ) > 0.6D) {
                double walkSpeedMod = this.getNavigationSpeedModifier(this.getTargetWalkSpeed());
                this.getNavigation().moveTo(guardX, this.getY(), guardZ, walkSpeedMod);
            } else {
                this.getNavigation().stop();
            }
            return true;
        }

        this.stackingTargetId = chosenBase.getId();
        this.stackAttemptCooldown = 0;
        this.tickGoombaTacticalStacking(null);
        return true;
    }

    /**
     * Exécuté par chaque Goomba perché dans une tour (passager) :
     * - Observe activement la cible (ou le suspect) depuis sa hauteur élevée (+1 à +3 blocs)
     * - Envoie des messages à l'IA du Goomba d'en dessous (position exacte de la cible vue d'en haut, ou signal "?" / "!")
     */
    private void tickGoombaTowerObserver(GoombaEntity bottom) {
        // 1. Si la tour poursuit déjà une cible ou examine un suspect ("?"), ce Goomba perché l'observe et renseigne le Goomba du bas !
        LivingEntity focusEntity = bottom.getTarget();
        if (focusEntity == null && bottom.getAlertState() == ALERT_QUESTION && bottom.suspiciousTargetId != -1) {
            Entity rawSuspect = this.level().getEntity(bottom.suspiciousTargetId);
            if (rawSuspect instanceof LivingEntity suspect && this.isValidAttackTarget(suspect)) {
                focusEntity = suspect;
            }
        }

        if (focusEntity != null && this.isValidAttackTarget(focusEntity)) {
            // Le Goomba perché reste aligné avec le corps de la tour (les yeux se chargent d'observer la cible)
            this.setYRot(bottom.getYRot());
            this.yBodyRot = bottom.yBodyRot;
            this.yHeadRot = bottom.yHeadRot;
            this.yRotO = bottom.yRotO;
            this.yBodyRotO = bottom.yBodyRotO;
            this.yHeadRotO = bottom.yHeadRotO;
            this.setXRot(0.0F);
            this.xRotO = 0.0F;
            this.fallDistance = 0.0F;

            // Grâce à sa position surélevée, il vérifie s'il voit la cible par-dessus les blocs/obstacles
            if (this.hasLineOfSight(focusEntity)) {
                double dist = this.distanceTo(focusEntity);
                if (dist <= 20.0D) {
                    // Envoie les coordonnées et le vecteur vitesse de la cible à l'IA du Goomba d'en bas !
                    bottom.receiveTowerObserverTargetReport(focusEntity);

                    // Si la tour était seulement en doute ("?") et que ce Goomba perché voit clairement la cible :
                    if (bottom.getAlertState() == ALERT_QUESTION) {
                        boolean isSprinting = (focusEntity instanceof Player p && p.isSprinting());
                        if (dist <= 2.8D || (isSprinting && dist <= 5.5D) || bottom.getAlertTicks() <= 25) {
                            bottom.receiveTowerExclamationSignal(focusEntity);
                        }
                    }
                }
            }
            return;
        }

        // 2. En patrouille : les Goombas perchés scrutent les alentours depuis leur hauteur et préviennent le Goomba du bas !
        if (this.tickCount % 4 != (Math.abs(this.getId()) % 4)) {
            return;
        }

        List<LivingEntity> nearbyTargets = this.level().getEntitiesOfClass(
                LivingEntity.class,
                this.getBoundingBox().inflate(20.0D, 12.0D, 20.0D),
                e -> this.isValidAttackTarget(e) && this.distanceToSqr(e) <= 400.0D
        );
        if (nearbyTargets.isEmpty()) {
            return;
        }

        LivingEntity candidate = this.nearestEntity(nearbyTargets);
        double dist = this.distanceTo(candidate);
        if (dist > 20.0D) {
            return;
        }
        boolean hasLoS = this.hasLineOfSight(candidate);

        Vec3 lookVec = Vec3.directionFromRotation(this.getXRot(), this.getYHeadRot()).normalize();
        Vec3 toTarget = candidate.getEyePosition().subtract(this.getEyePosition()).normalize();
        double dot = toTarget.lengthSqr() > 0.0001D ? lookVec.dot(toTarget) : 1.0D;

        boolean inDirectFrontCone = dot >= 0.50D;
        boolean inPeripheralCone = dot >= 0.15D;
        boolean isSneaking = (candidate instanceof Player p && (p.isShiftKeyDown() || p.isCrouching()));
        boolean isSprinting = (candidate instanceof Player p && p.isSprinting());
        double audibleRange = getTargetAudibleSoundRange(candidate);
        boolean soundHeard = dist <= audibleRange;

        if (hasLoS && dist <= 2.5D) {
            bottom.receiveTowerExclamationSignal(candidate);
        } else if (bottom.questionCooldown <= 0 && bottom.getAlertState() == ALERT_NONE) {
            if (this.unconfirmedSuspectId == -1 || candidate.getId() != this.unconfirmedSuspectId || this.unconfirmedSuspectCooldown <= 0) {
                double maxVisualDist = isSneaking ? 8.0D : 20.0D;
                boolean glimpsedFromTower = hasLoS && (inDirectFrontCone || inPeripheralCone) && dist <= maxVisualDist;
                boolean heardFromTower = soundHeard;
                if (glimpsedFromTower || heardFromTower) {
                    bottom.receiveTowerQuestionSignal(candidate);
                }
            }
        }
    }

    /**
     * Message envoyé par un Goomba perché (vigie) au Goomba du bas lorsqu'il maintient la cible en visuel depuis le haut de la tour.
     */
    public void receiveTowerObserverTargetReport(LivingEntity target) {
        if (!this.isValidAttackTarget(target) || this.distanceToSqr(target) > 400.0D) {
            return;
        }
        this.towerObserverSightTicks = 25;
        this.lastObserverTargetPos = target.position();
        this.lastObserverTargetVel = target.getDeltaMovement();
        if (this.getTarget() == null || !this.entityData.get(DATA_IS_CHASING)) {
            if (this.hasGoombaSight(target)) {
                this.setTarget(target);
                this.entityData.set(DATA_IS_CHASING, true);
                this.towerEngagedInCombat = true;
            }
        }
    }

    /**
     * Message envoyé par un Goomba perché au Goomba du bas lorsqu'il entend ou aperçoit quelque chose de suspect ("?").
     */
    public void receiveTowerQuestionSignal(LivingEntity suspect) {
        if (!this.isValidAttackTarget(suspect)) {
            return;
        }
        GoombaEntity bottom = this.getTowerBottomGoomba();
        if (bottom.getAlertState() == ALERT_NONE && !bottom.entityData.get(DATA_IS_CHASING)) {
            bottom.triggerQuestionAlert(suspect);
        }
    }

    /**
     * Message envoyé par un Goomba perché au Goomba du bas lorsqu'il a 100 % repéré la cible ("!").
     */
    public void receiveTowerExclamationSignal(LivingEntity target) {
        if (!this.isValidAttackTarget(target) || this.distanceToSqr(target) > 400.0D) {
            return;
        }
        if (!this.hasGoombaSight(target)) {
            return;
        }
        GoombaEntity bottom = this.getTowerBottomGoomba();
        boolean alreadyChasing = bottom.entityData.get(DATA_IS_CHASING) && bottom.getTarget() == target;
        bottom.setTarget(target);
        bottom.entityData.set(DATA_IS_CHASING, true);
        bottom.towerEngagedInCombat = true;
        if (!alreadyChasing && bottom.getAlertState() != ALERT_EXCLAMATION) {
            bottom.triggerExclamationAlert(target, true);
        }
    }

    /**
     * Vérifie si une cible est à portée de combat du Goomba (20m en détection directe, 64m via l'alerte en chaîne de la meute).
     * Prend en compte la ligne de vue sans obstacle, les sons de course et l'intel de meute.
     */
    @Override
    public void stopRiding() {
        if (this.getVehicle() instanceof GoombaEntity) {
            this.prepareTowerDismountFallImmunity();
        }
        super.stopRiding();
    }

    @Override
    protected void removePassenger(Entity passenger) {
        if (passenger instanceof GoombaEntity marioPassenger) {
            marioPassenger.prepareTowerDismountFallImmunity();
        }
        super.removePassenger(passenger);
    }
    @Override
    protected boolean usesCustomPursuit() {
        return true;
    }

    @Override
    protected boolean isPackAlly(Entity entity) {
        return entity instanceof GoombaEntity;
    }

    @Override
    protected boolean canReactToAlert() {
        int state = getGoombaState();
        return state != GOOMBA_STATE_PANIC && state != GOOMBA_STATE_STUNNED && state != GOOMBA_STATE_FACEPLANT;
    }

    @Override
    protected int alertHopDuration() {
        return SURPRISED_DURATION_TICKS;
    }

    @Override
    protected void wakeOnThreat() {
        if (getGoombaState() == GOOMBA_STATE_SLEEPING) {
            setGoombaState(GOOMBA_STATE_IDLE);
            setXRot(0.0F);
        }
    }

    @Override
    protected void onSuspicion() {
        if (getGoombaState() != GOOMBA_STATE_PANIC) setGoombaState(GOOMBA_STATE_SUSPICIOUS);
    }

    @Override
    protected void onTargetAlert() {
        if (getGoombaState() != GOOMBA_STATE_PANIC) setGoombaState(GOOMBA_STATE_ALERTED);
    }

    @Override
    protected void onAlertCleared() {
        if (getGoombaState() != GOOMBA_STATE_PANIC && getGoombaState() != GOOMBA_STATE_FACEPLANT) {
            setGoombaState(targetInvestigateTicks > 0 ? GOOMBA_STATE_SEARCHING : GOOMBA_STATE_IDLE);
        }
    }

    @Override
    protected boolean isWithinScanRange(LivingEntity target) {
        if (target == null || !target.isAlive()) {
            return false;
        }
        boolean hasPackIntel = this.packIntelTicks > 0 && this.packIntelTargetId == target.getId();
        double maxRange = hasPackIntel ? 64.0D : this.getGoombaDetectionRange();
        if (this.distanceToSqr(target) > maxRange * maxRange) {
            return false;
        }
        double dy = Math.abs(target.getY() - this.getY());
        return dy <= (hasPackIntel ? 24.0D : 16.0D);
    }

    private boolean isWithinGoombaPursuitRange(LivingEntity target) {
        if (!this.isWithinScanRange(target)) {
            return false;
        }
        boolean hasPackIntel = this.packIntelTicks > 0 && this.packIntelTargetId == target.getId();

        // 2. Prise en compte de la vue directe sans obstacle (hasGoombaSight)
        boolean hasSight = this.hasGoombaSight(target);
        if (hasSight) {
            this.unseenCombatTicks = 0;
            this.lastKnownTargetPos = target.position();
            return true;
        }

        if (hasPackIntel) {
            this.unseenCombatTicks = 0;
            this.lastKnownTargetPos = this.packIntelTargetPos != null ? this.packIntelTargetPos : target.position();
            return true;
        }

        // Si la cible passe derrière un obstacle (mur, bloc opaque) :
        // Les sons émis par la cible (sprint, pas) influencent la persistance de l'attention
        double audibleRange = this.getEffectiveAudibleRange(target);
        boolean hearsSound = this.distanceTo(target) <= audibleRange;
        if (hearsSound) {
            this.lastKnownTargetPos = target.position();
        }

        this.unseenCombatTicks++;
        int maxUnseenGrace = hearsSound ? 60 : 40;
        return this.unseenCombatTicks <= maxUnseenGrace;
    }

    /**
     * Système de détection sensorielle Mario en 2 étapes pour le Goomba :
     * - Étape "?" (question.png + question.ogg) : Le Goomba entend un bruit derrière lui ou aperçoit une silhouette
     *   au loin / accroupie sans être sûr à 100 %. Il s'arrête, affiche "?" au-dessus de sa tête et se tourne pour vérifier.
     * - Étape "!" (exclamation.png + exclamation.ogg) : Le joueur est 100 % repéré ! Le Goomba fait son petit bond de surprise,
     *   affiche "!" au-dessus de sa tête avec le SFX exclamation.ogg, alerte ses alliés proches en chaîne et passe à l'attaque ("run").
     */
    private void tickGoombaDetection() {
        // Déjà en pleine poursuite active
        LivingEntity activeTarget = this.getTarget();
        if (this.entityData.get(DATA_IS_CHASING) && activeTarget != null
                && this.isValidAttackTarget(activeTarget)
                && this.isWithinGoombaPursuitRange(activeTarget)) {
            return;
        }

        // Si le Goomba est en train de marcher vers le dernier endroit connu après avoir perdu une poursuite :
        if (this.targetInvestigateTicks > 0) {
            List<LivingEntity> visibleTargets = this.level().getEntitiesOfClass(
                    LivingEntity.class,
                    this.getBoundingBox().inflate(16.0D, 12.0D, 16.0D),
                    e -> this.isValidAttackTarget(e) && this.hasLineOfSight(e) && this.hasGoombaSight(e)
            );
            if (!visibleTargets.isEmpty()) {
                LivingEntity spotted = this.nearestEntity(visibleTargets);
                this.targetInvestigateTicks = 0;
                this.lastKnownTargetPos = spotted.position();
                this.triggerExclamationAlert(spotted, true);
                return;
            }
            return;
        }

        this.tickProgressiveSuspicionAndSight(false, this.getGoombaDetectionRange());
    }

    public @Nullable ItemEntity findNearbyPowerUpItem(double radius) {
        List<ItemEntity> items = this.level().getEntitiesOfClass(
                ItemEntity.class,
                this.getBoundingBox().inflate(radius, 6.0D, radius),
                e -> e.isAlive() && this.isBeneficialPowerUpItem(e.getItem())
        );
        if (items.isEmpty()) {
            return null;
        }
        return this.nearestEntity(items);
    }

    public @Nullable BlockPos findNearbyPowerUpBlock(double radius) {
        BlockPos origin = this.blockPosition();
        int r = (int) Math.ceil(radius);
        BlockPos bestPos = null;
        double closestDistSq = Double.MAX_VALUE;
        BlockPos.MutableBlockPos check = new BlockPos.MutableBlockPos();

        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                double x = origin.getX() + dx + 0.5D - getX();
                double z = origin.getZ() + dz + 0.5D - getZ();
                if (x * x + z * z >= closestDistSq) continue;
                for (int dy = 0; dy <= 8; dy++) {
                    check.setWithOffset(origin, dx, dy, dz);
                    BlockState state = this.level().getBlockState(check);
                    MarioBlockContent content = null;
                    if (state.getBlock() instanceof QuestionBlock) {
                        content = state.getValue(QuestionBlock.CONTENT);
                    } else if (state.getBlock() instanceof MarioBrickBlock) {
                        content = state.getValue(MarioBrickBlock.CONTENT);
                    }
                    if (content != null && this.isBeneficialPowerUpContent(content)) {
                        BlockPos under = check.below();
                        // La colonne sous le bloc doit être libre jusqu'au sol (pour s'y tenir seul ou y ériger une tour)
                        if (this.level().getBlockState(under).getCollisionShape(this.level(), under).isEmpty()
                                && this.findGroundUnderPowerUpBlock(check) != null) {
                            double distSq = this.distanceToSqr(check.getX() + 0.5D, check.getY(), check.getZ() + 0.5D);
                            if (distSq < closestDistSq) {
                                closestDistSq = distSq;
                                bestPos = check.immutable();
                            }
                        }
                    }
                }
            }
        }
        return bestPos;
    }

    /**
     * Cherche le sol (position où se tenir) directement sous un bloc à power-up, à 10 blocs maximum en dessous.
     * Retourne null si la colonne est obstruée ou s'il n'y a pas de sol praticable.
     */
    @Nullable
    private BlockPos findGroundUnderPowerUpBlock(BlockPos block) {
        for (int depth = 1; depth <= 10; depth++) {
            BlockPos check = block.below(depth);
            if (!this.level().getBlockState(check).getCollisionShape(this.level(), check).isEmpty()) {
                // Sol trouvé : on se tient juste au-dessus (il faut au moins 1 bloc d'air pour le Goomba)
                return depth >= 2 ? check.above() : null;
            }
        }
        return null;
    }

    private boolean isBeneficialPowerUpContent(MarioBlockContent content) {
        return content == MarioBlockContent.SUPER_MUSHROOM
                || content == MarioBlockContent.BLUE_MUSHROOM
                || content == MarioBlockContent.GOLDEN_MUSHROOM
                || content == MarioBlockContent.STAR
                || content == MarioBlockContent.ONE_UP;
    }

    private boolean isBeneficialPowerUpItem(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        var item = stack.getItem();
        return item == ModItems.SUPER_MUSHROOM.get()
                || item == ModItems.BLUE_MUSHROOM.get()
                || item == ModItems.GOLDEN_MUSHROOM.get()
                || item == ModItems.SUPER_STAR.get()
                || item == ModItems.ONE_UP_MUSHROOM.get();
    }

    private boolean isBlockStillPowerUp(BlockPos pos) {
        BlockState state = this.level().getBlockState(pos);
        MarioBlockContent content = null;
        if (state.getBlock() instanceof QuestionBlock) {
            content = state.getValue(QuestionBlock.CONTENT);
        } else if (state.getBlock() instanceof MarioBrickBlock) {
            content = state.getValue(MarioBrickBlock.CONTENT);
        }
        return content != null && this.isBeneficialPowerUpContent(content);
    }

    public boolean isPlayerOverpowering(Player player) {
        if (player == null || player.isCreative() || player.isSpectator() || !player.isAlive()) {
            return false;
        }
        if (player.getArmorValue() >= 10) {
            return true;
        }
        if (player.getMainHandItem().isDamageableItem()) {
            return true;
        }
        if (MarioPowerUpManager.hasActivePowerUp(player)) {
            return true;
        }
        List<GoombaEntity> localGoombas = this.level().getEntitiesOfClass(
                GoombaEntity.class,
                this.getBoundingBox().inflate(20.0D, 10.0D, 20.0D),
                e -> e.isAlive() && !e.isCrushed() && "goomba".equalsIgnoreCase(e.getMobId())
        );
        return localGoombas.size() <= 2;
    }

    /**
     * Recherche tactique de power-ups par le Goomba :
     * 1. Ramasse un item power-up au sol (Super Champi, Champi Bleu, Étoile...)
     * 2. Ou se place sous un Bloc ? / Bloc de Briques contenant un power-up et saute pour le percuter par en dessous !
     */
    private boolean tickGoombaPowerUpSeeking(@Nullable LivingEntity target) {
        if (target != null && !this.isValidAttackTarget(target)) {
            target = null;
        }
        if (this.hasMobPowerUp() || this.isPassenger() || this.powerUpSeekCooldown > 0) {
            this.powerUpItemTargetId = -1;
            this.powerUpBlockTarget = null;
            return false;
        }

        if (target != null) {
            boolean overpowering = (target instanceof Player player && this.isPlayerOverpowering(player))
                    || target instanceof IronGolem;
            if (!overpowering) {
                this.powerUpItemTargetId = -1;
                this.powerUpBlockTarget = null;
                return false;
            }
        }

        // 1. Item power-up au sol
        ItemEntity nearbyItem = this.findNearbyPowerUpItem(16.0D);
        if (nearbyItem != null && nearbyItem.isAlive()) {
            this.powerUpItemTargetId = nearbyItem.getId();
            this.powerUpBlockTarget = null;
            double distSq = this.distanceToSqr(nearbyItem);
            if (distSq <= 2.2D) {
                this.consumePowerUpItem(nearbyItem.getItem());
                nearbyItem.getItem().shrink(1);
                if (nearbyItem.getItem().isEmpty()) {
                    nearbyItem.discard();
                }
                this.powerUpItemTargetId = -1;
                this.powerUpSeekCooldown = 80;
                return true;
            }
            this.getNavigation().moveTo(nearbyItem, this.getNavigationSpeedModifier(this.getTargetRunSpeed()));
            return true;
        }

        // 2. Bloc ? ou Bloc de Briques contenant un power-up avantageux
        if (this.powerUpBlockTarget == null || !this.isBlockStillPowerUp(this.powerUpBlockTarget)) {
            this.powerUpBlockTarget = null;
            if (tickCount < nextPowerUpBlockScan) return false;
            this.powerUpBlockTarget = this.findNearbyPowerUpBlock(10.0D);
            // Les objets au sol restent prioritaires à chaque tick.
            if (powerUpBlockTarget == null) nextPowerUpBlockScan = tickCount + 16 + (getId() & 7);
        }

        if (this.powerUpBlockTarget != null) {
            BlockPos targetBlock = this.powerUpBlockTarget;
            BlockPos groundPos = this.findGroundUnderPowerUpBlock(targetBlock);
            if (groundPos == null) {
                this.powerUpBlockTarget = null;
                this.powerUpSeekCooldown = 40;
                return false;
            }
            double targetX = targetBlock.getX() + 0.5D;
            double targetZ = targetBlock.getZ() + 0.5D;
            double horizDistSq = this.distanceToSqr(targetX, this.getY(), targetZ);

            if (horizDistSq > 0.65D) {
                if (this.getNavigation().isDone() || this.tickCount % 10 == (Math.abs(this.getId()) % 10)) {
                    this.getNavigation().moveTo(targetX, groundPos.getY(), targetZ, this.getNavigationSpeedModifier(this.getTargetRunSpeed()));
                }
                return true;
            }

            this.getNavigation().stop();
            this.getLookControl().setLookAt(targetX, targetBlock.getY(), targetZ, 30.0F, 60.0F);

            // Comme pour atteindre un joueur perché : si le bloc est trop haut pour un simple saut,
            // les Goombas s'empilent sous le bloc jusqu'à ce que le sommet de la tour puisse le percuter !
            double towerHeight = this.getTowerTotalHeight();
            double headGap = targetBlock.getY() - (this.getY() + towerHeight);
            if (headGap > 2.0D) {
                int extraNeeded = (int) Math.ceil((headGap - 1.8D) / Math.max(0.5D, this.getBbHeight()));
                int helpersOnDuty = this.countPendingRescueHelpers();
                if (helpersOnDuty < extraNeeded && this.tickCount % 20 == (Math.abs(this.getId()) % 20)) {
                    helpersOnDuty += this.recruitBlockAssistants(extraNeeded - helpersOnDuty);
                }
                this.powerUpBlockWaitTicks++;
                // Personne pour aider (ou tour bloquée trop longtemps) : abandon du bloc
                if ((helpersOnDuty == 0 && this.powerUpBlockWaitTicks >= 60) || this.powerUpBlockWaitTicks >= 400) {
                    this.powerUpBlockTarget = null;
                    this.powerUpBlockWaitTicks = 0;
                    this.powerUpSeekCooldown = 120;
                    return false;
                }
                return true;
            }
            this.powerUpBlockWaitTicks = 0;

            // Assez haut : toute la tour (ou le Goomba seul) bondit pour que le Goomba du sommet percute le bloc !
            if (this.onGround()) {
                double vy = Math.min(0.65D, 0.42D + (Math.max(0.0D, headGap) * 0.12D));
                this.setDeltaMovement(0.0D, vy, 0.0D);
                this.hasImpulse = true;
            }

            if (this.getY() + this.getTowerTotalHeight() >= targetBlock.getY() - 0.25D && this.getDeltaMovement().y >= 0.0D) {
                BlockState state = this.level().getBlockState(targetBlock);
                if (state.getBlock() instanceof MarioBumpableBlock bumpable) {
                    bumpable.onBumpedFromBelow(this.level(), targetBlock, null);
                }
                this.powerUpBlockTarget = null;
                this.powerUpSeekCooldown = 20;
            }
            return true;
        }

        return false;
    }

    /**
     * Recrute des Goombas proches pour s'empiler sous ce Goomba afin d'atteindre un bloc à power-up trop haut.
     * Les Goombas calmes viennent en priorité ; parmi ceux en combat, au plus la moitié quitte l'attaque.
     *
     * @return nombre de Goombas recrutés
     */
    private int recruitBlockAssistants(int count) {
        if (count <= 0) {
            return 0;
        }
        List<GoombaEntity> allies = this.level().getEntitiesOfClass(
                GoombaEntity.class,
                this.getBoundingBox().inflate(16.0D, 3.0D, 16.0D),
                e -> e != this
                        && e.isAlive()
                        && !e.isCrushed()
                        && !e.isPassenger()
                        && "goomba".equalsIgnoreCase(e.getMobId())
                        && e.getTowerBottomGoomba() != this
        );
        List<GoombaEntity> calm = new java.util.ArrayList<>();
        List<GoombaEntity> fighting = new java.util.ArrayList<>();
        int fightingTotal = 0;
        for (GoombaEntity ally : allies) {
            boolean inCombat = ally.isEngagedInCombat();
            if (inCombat) {
                fightingTotal++;
            }
            if (ally.isVehicle() || ally.rescueDutyStrandedId != -1 || ally.powerUpBlockTarget != null) {
                continue;
            }
            if (inCombat) {
                fighting.add(ally);
            } else {
                calm.add(ally);
            }
        }
        Comparator<GoombaEntity> byDistance = Comparator.comparingDouble(this::distanceToSqr);
        calm.sort(byDistance);
        fighting.sort(byDistance);

        int recruited = 0;
        for (GoombaEntity ally : calm) {
            if (recruited >= count) {
                return recruited;
            }
            ally.assignBlockAssistDuty(this);
            recruited++;
        }
        int fightingCap = (fightingTotal + 1) / 2;
        int fightingRecruited = 0;
        for (GoombaEntity ally : fighting) {
            if (recruited >= count || fightingRecruited >= fightingCap) {
                break;
            }
            ally.assignBlockAssistDuty(this);
            recruited++;
            fightingRecruited++;
        }
        return recruited;
    }

    /**
     * Déclenche périodiquement l'animation "quirk" hors contexte (toujours superposée avec "idle")
     * lorsque le Goomba est calme, afin de lui donner plus de vie (regards à gauche/droite et clignement des paupières).
     */
    private void tickGoombaAmbientQuirk() {
        // Dans une tour, SEUL celui au sommet peut jouer "quirk" !
        if (this.isInGoombaTower() && this.getTowerTopGoomba() != this) {
            this.ambientQuirkActiveTicks = 0;
            return;
        }
        GoombaEntity base = this.getTowerBottomGoomba();
        if (this.isCrushed()
                || this.entityData.get(DATA_IS_CHASING)
                || base.getAlertState() != ALERT_NONE
                || base.getTarget() != null
                || this.stackJumpTicks > 0
                || this.dismountHopTicks > 0) {
            this.ambientQuirkActiveTicks = 0;
            return;
        }

        if (this.ambientQuirkActiveTicks > 0) {
            this.ambientQuirkActiveTicks--;
            return;
        }

        if (this.ambientQuirkCooldown > 0) {
            this.ambientQuirkCooldown--;
            return;
        }

        // Le Goomba superpose "quirk" pendant 2.5s (50 ticks) très rarement (1 à 2 fois toutes les 5 min = 3000 à 6000 ticks)
        this.ambientQuirkActiveTicks = QUESTION_DURATION_TICKS;
        this.ambientQuirkCooldown = 3000 + this.random.nextInt(3001);
        this.playQuirkAnim();
    }

    /**
     * Désassemblage intelligent d'une pile de Goombas lorsqu'elle n'a plus d'utilité :
     * 1. Hors combat / Dans la nature sans danger :
     *    - Dès qu'il n'y a plus aucun danger (cible éliminée, fuite ou tour sauvage), après ~3 secondes (60 ticks)
     *      de calme (sans doute "?"), les Goombas empilés sautent un par un au sol (14 ticks d'écart)
     *      pour reprendre leur patrouille individuelle et éviter de grosses tours persistantes dans la nature !
     * 2. En plein combat :
     *    - Plafond bas / passage trop étroit : si la cible passe sous un obstacle qui bloque le haut de la tour,
     *      le Goomba du sommet saute vers l'avant pour passer sous le plafond et continuer la poursuite.
     *    - Courte échelle (cible perchée en hauteur) : dès que la tour atteint l'élévation de la cible,
     *      le Goomba du sommet saute directement sur le perchoir pour l'envahir et l'attaquer !
     *    - Cible redescendue au sol : si une grande tour a été formée pour atteindre la cible en hauteur
     *      mais que celle-ci est revenue au sol, ou si la tour est seule au même niveau que la cible et qu'il vaut mieux
     *      se séparer pour l'encercler en tenaille (flanking), les Goombas perchés sautent sur les flancs gauche/droit !
     */
    private void tickGoombaTowerDisassembly(@Nullable LivingEntity target) {
        LivingEntity effectiveTarget = (this.isValidAttackTarget(target)
                && ((this.packIntelTicks > 0 && this.packIntelTargetId == target.getId() && this.distanceToSqr(target) <= 4096.0D)
                    || (this.distanceToSqr(target) <= 400.0D && this.hasGoombaSight(target)))) ? target : null;
        if (effectiveTarget == null && this.getTarget() != null && this.isValidAttackTarget(this.getTarget())
                && ((this.packIntelTicks > 0 && this.packIntelTargetId == this.getTarget().getId() && this.distanceToSqr(this.getTarget()) <= 4096.0D)
                    || (this.distanceToSqr(this.getTarget()) <= 400.0D && this.hasGoombaSight(this.getTarget())))) {
            effectiveTarget = this.getTarget();
        }

        if (this.isPassenger() || !this.isVehicle() || this.towerDisassembleStepCooldown > 0) {
            return;
        }

        // RÈGLE D'OR : Une tour ne doit pas se désassembler tant qu'elle n'a pas vérifié le danger dans un axe de 360° !
        if (this.isTowerDangerDetectedIn360(3.2D, 1.85D)) {
            this.towerNoUtilityTicks = 0;
            return;
        }
        // Tour érigée pour percuter un bloc à power-up en hauteur : elle reste assemblée jusqu'au coup de tête !
        if (this.powerUpBlockTarget != null) {
            this.towerNoUtilityTicks = 0;
            return;
        }

        // Si le sommet de la tour est en cours d'installation ou qu'un Goomba monte : maintien de l'assemblage !
        if (this.towerTopSettlingTicks > 0 || this.hasActiveClimber()) {
            this.towerNoUtilityTicks = 0;
            return;
        }

        // Si cette tour est activement déployée en mission de sauvetage d'un Goomba perché au-dessus,
        // elle reste stable au sol pour lui permettre de monter à bord et ne se désassemble JAMAIS prématurément !
        if (this.isRescueTowerInService() || this.rescueDutyStrandedId != -1) {
            this.towerNoUtilityTicks = 0;
            return;
        }

        // Cas 1 : Plus aucun danger ni cible active (fin du combat / perte de vue / passage en créatif / tour sauvage dans la nature)
        if (effectiveTarget == null) {
            // Si des Goombas alliés sont encore sur la plateforme en hauteur ou en cours de descente :
            // La tour RESTE EN ATTENTE ACTIVE au point A pour leur permettre de redescendre tous sains et saufs !
            if (this.hasAlliesAwaitingDescentOnPlatform()) {
                this.towerNoUtilityTicks = 0;
                this.getNavigation().stop();
                this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
                GoombaEntity topGoomba = this.getTowerTopGoomba();
                this.getLookControl().setLookAt(topGoomba.getX(), topGoomba.getY() + topGoomba.getBbHeight() + 2.0D, topGoomba.getZ(), 30.0F, 30.0F);
                return;
            }

            // Si la tour poursuit néanmoins un joueur (ex: joueur en mode créatif lors de tests ou joueur repéré) :
            // Explosion de la pile en meute !
            if (this.getTarget() instanceof Player playerTarget) {
                if (this.explodeTowerIntoFlock(playerTarget)) {
                    return;
                }
            }
            if (this.getAlertState() == ALERT_QUESTION || this.targetInvestigateTicks > 0) {
                this.towerNoUtilityTicks = 0;
                return;
            }
            this.towerNoUtilityTicks++;
            if (this.towerNoUtilityTicks >= 10) {
                if (this.explodeTowerIntoFlock(null)) {
                    this.towerEngagedInCombat = false;
                    this.towerNoUtilityTicks = 0;
                }
            }
            return;
        }

        // Cas 2 : En pleine poursuite d'une cible
        double heightDiff = effectiveTarget.getY() - this.getY();
        boolean targetElevated = heightDiff >= 1.85D;
        double dist = this.distanceTo(effectiveTarget);
        int towerSize = this.getTowerSize();
        GoombaEntity topGoomba = this.getTowerTopGoomba();

        // RÈGLE D'OR : Si la tour poursuit un ennemi à un niveau accessible (non perché au-dessus d'elle) :
        // TOUS les Goombas de la pile sont jetés de la pile d'un coup (comme une explosion, sans aucun dégât de chute)
        // et se mettent au sol pour l'assaillir en meute !
        if (effectiveTarget != null && !targetElevated) {
            if (this.explodeTowerIntoFlock(effectiveTarget)) {
                return;
            }
        }

        // 2A. Passage bas / plafond qui bloque le haut de la tour alors que la cible est plus bas :
        Vec3 toTargetHoriz = new Vec3(effectiveTarget.getX() - this.getX(), 0.0D, effectiveTarget.getZ() - this.getZ());
        boolean blockedByLowCeiling = false;
        if (heightDiff <= 0.80D && toTargetHoriz.lengthSqr() > 0.01D) {
            Vec3 stepForward = toTargetHoriz.normalize().scale(0.65D);
            BlockPos upperHeadCheck = BlockPos.containing(
                    topGoomba.getX() + stepForward.x,
                    topGoomba.getY() + (topGoomba.getBbHeight() * 0.5D),
                    topGoomba.getZ() + stepForward.z
            );
            BlockPos baseFeetCheck = BlockPos.containing(
                    this.getX() + stepForward.x,
                    this.getY() + 0.2D,
                    this.getZ() + stepForward.z
            );
            if (!this.level().getBlockState(upperHeadCheck).getCollisionShape(this.level(), upperHeadCheck).isEmpty()
                    && this.level().getBlockState(baseFeetCheck).getCollisionShape(this.level(), baseFeetCheck).isEmpty()) {
                blockedByLowCeiling = true;
            }
        }

        if (blockedByLowCeiling) {
            this.towerNoUtilityTicks += 4;
            if (this.towerNoUtilityTicks >= 16) {
                this.dismountTopGoombaFromTower(effectiveTarget, true);
                this.towerDisassembleStepCooldown = 12;
                this.towerNoUtilityTicks = 0;
            }
            return;
        }

        // 2B. Si la cible est en hauteur (heightDiff >= 1.10D) :
        if (targetElevated) {
            // Si cette tour n'est pas la tour principale et qu'une tour alliée STRICTEMENT plus grande existe à proximité :
            // elle se désassemble pour que ses Goombas rejoignent la tour principale !
            List<GoombaEntity> tallerTowers = this.level().getEntitiesOfClass(
                    GoombaEntity.class,
                    this.getBoundingBox().inflate(32.0D, 18.0D, 32.0D),
                    e -> e != this && e.isAlive() && !e.isCrushed() && !e.isPassenger() && e.isVehicle()
                            && "goomba".equalsIgnoreCase(e.getMobId())
                            && e.getTowerSize() > this.getTowerSize()
            );
            if (!tallerTowers.isEmpty()) {
                this.dismountTopGoombaFromTower(effectiveTarget, false);
                this.towerDisassembleStepCooldown = 12;
                return;
            }

            float totalHeight = this.getTowerTotalHeight();
            // COURTE ÉCHELLE : Dès que la tour peut atteindre l'élévation de la cible perchée !
            // Garder assez de porteurs pour le retour, en tenant compte des tailles individuelles.
            if (topGoomba.getY() >= effectiveTarget.getY() - LEDGE_STEP) {
                Vec3 landingSpot = this.findLedgeLandingPos(effectiveTarget);
                if (landingSpot != null) {
                    LedgeJumpTrajectory trajectory = topGoomba.calculateLedgeJumpTrajectory(topGoomba.position(), landingSpot);
                    if (trajectory != null) {
                        this.dismountTopGoombaOntoLedge(effectiveTarget, landingSpot, trajectory);
                        this.towerDisassembleStepCooldown = 8;
                        this.towerNoUtilityTicks = 0;
                        return;
                    }
                }

                // Repositionnement actif de la pile de Goombas au bord de là où elle doit monter :
                BlockPos ledgeGround = this.findLedgeGroundApproachPos(effectiveTarget);
                if (ledgeGround != null) {
                    double targetX = ledgeGround.getX() + 0.5D;
                    double targetZ = ledgeGround.getZ() + 0.5D;
                    if (this.distanceToSqr(targetX, this.getY(), targetZ) > 0.15D) {
                        this.getMoveControl().setWantedPosition(targetX, this.getY(), targetZ, this.getNavigationSpeedModifier(this.getTargetWalkSpeed()));
                        double dx = effectiveTarget.getX() - this.getX();
                        double dz = effectiveTarget.getZ() - this.getZ();
                        float lookYaw = (float) (Math.atan2(dz, dx) * (180.0D / Math.PI)) - 90.0F;
                        this.setYRot(lookYaw);
                        this.yBodyRot = lookYaw;
                        this.yHeadRot = lookYaw;
                    }
                }
            }

            // Si la tour est bien plus haute que nécessaire :
            if (towerSize > 2 && totalHeight > heightDiff + 2.0D) {
                this.towerNoUtilityTicks++;
                if (this.towerNoUtilityTicks >= 40) {
                    this.dismountTopGoombaFromTower(effectiveTarget, false);
                    this.towerDisassembleStepCooldown = 14;
                    this.towerNoUtilityTicks = 0;
                }
            } else {
                this.towerNoUtilityTicks = 0;
            }
            return;
        }

        // 2C. La cible est redescendue au niveau du sol (heightDiff < 1.10D) :
        // Si la tour de Goombas poursuit un joueur au sol, TOUS les Goombas sont jetés
        // de la pile d'un coup (comme une explosion, sans aucun dégât de chute) pour l'assaillir au sol !
        // Cela évite que les Goombas descendent un par un lentement.
        if (effectiveTarget instanceof Player) {
            this.towerNoUtilityTicks++;
            if (dist <= 8.5D || this.towerNoUtilityTicks >= 12) {
                if (this.explodeTowerIntoFlock(effectiveTarget)) {
                    this.towerNoUtilityTicks = 0;
                    return;
                }
            }
        }

        boolean tallTowerNoLongerNeeded = towerSize >= 3 && effectiveTarget.onGround();
        boolean shouldSplitToFlank = false;
        if (!tallTowerNoLongerNeeded && dist > 2.8D) {
            if (dist > 6.2D) {
                shouldSplitToFlank = true;
            } else {
                final LivingEntity finalTarget = effectiveTarget;
                List<GoombaEntity> otherGroundChasers = this.level().getEntitiesOfClass(
                        GoombaEntity.class,
                        this.getBoundingBox().inflate(8.5D, 2.5D, 8.5D),
                        e -> e != this
                                && !e.isPassenger()
                                && e.isAlive()
                                && !e.isCrushed()
                                && "goomba".equalsIgnoreCase(e.getMobId())
                                && e.getTarget() == finalTarget
                );
                if (otherGroundChasers.isEmpty()) {
                    shouldSplitToFlank = true;
                }
            }
        }

        if (tallTowerNoLongerNeeded || shouldSplitToFlank) {
            this.towerNoUtilityTicks++;
            int threshold = tallTowerNoLongerNeeded ? 20 : 35;
            if (this.towerNoUtilityTicks >= threshold) {
                if (this.explodeTowerIntoFlock(effectiveTarget)) {
                    this.towerDisassembleStepCooldown = 15;
                    this.towerNoUtilityTicks = 0;
                }
            }
        } else {
            this.towerNoUtilityTicks = Math.max(0, this.towerNoUtilityTicks - 1);
        }
    }

    public static class LedgeJumpTrajectory {
        public final Vec3 initialVelocity;
        public final int flightTicks;

        public LedgeJumpTrajectory(Vec3 initialVelocity, int flightTicks) {
            this.initialVelocity = initialVelocity;
            this.flightTicks = flightTicks;
        }
    }

    /**
     * Calcule la trajectoire balistique discrète exacte nécessaire pour qu'un Goomba saute
     * avec précision sur le centre d'un bloc sans tomber dans le vide ni heurter d'obstacle.
     * Prend en compte la gravité (0.08) et la friction de l'air (0.91 en horizontal, 0.98 en vertical) de Minecraft.
     */
    @Nullable
    public LedgeJumpTrajectory calculateLedgeJumpTrajectory(Vec3 startPos, Vec3 targetPos) {
        double dx = targetPos.x - startPos.x;
        double dz = targetPos.z - startPos.z;
        double horizDist = Math.sqrt(dx * dx + dz * dz);
        double dy = targetPos.y - startPos.y;

        // Si la distance horizontale est trop grande (> 2.85 blocs), le saut est impossible sans risquer de rater le bloc et tomber
        if (horizDist > 2.85D) {
            return null;
        }

        // Si la différence de hauteur est trop importante :
        // Un Goomba ne peut pas sauter plus haut que 1.85 bloc depuis sa position.
        // Si le perchoir est plus haut, la tour doit recruter un autre Goomba d'abord !
        if (dy > 1.85D || dy < -6.0D) {
            return null;
        }

        // Si la tour est déjà quasi au-dessus du bloc (< 0.25 bloc), un simple petit pas en avant suffit
        if (horizDist < 0.25D) {
            double vh = 0.12D;
            double dirX = horizDist > 0.01D ? (dx / horizDist) : 0.0D;
            double dirZ = horizDist > 0.01D ? (dz / horizDist) : 0.0D;
            return new LedgeJumpTrajectory(new Vec3(dirX * vh, 0.28D, dirZ * vh), 8);
        }

        double normX = dx / horizDist;
        double normZ = dz / horizDist;

        LedgeJumpTrajectory bestTraj = null;
        double bestScore = Double.MAX_VALUE;

        // Teste les temps de vol réalistes (entre 7 et 16 ticks = 0.35s à 0.80s)
        for (int T = 7; T <= 16; T++) {
            // Vitesse horizontale initiale requise pour parcourir exactement horizDist en T ticks :
            // D(T) = vh * (1 - 0.91^T) / 0.09
            double vh0 = horizDist * (0.09D / (1.0D - Math.pow(0.91D, T)));
            if (vh0 > 0.58D) {
                continue; // Vitesse de propulsion trop violente, risque de dérapage
            }

            // Calcul des coefficients verticaux discrets Minecraft :
            // v_y(k+1) = (v_y(k) - 0.08) * 0.98
            double sumMu = 0.0D;
            double muK = 1.0D;
            double gravityDrop = 0.0D;
            double currentGravTerm = 0.0D;

            for (int k = 0; k < T; k++) {
                sumMu += muK;
                if (k > 0) {
                    currentGravTerm = (currentGravTerm + 0.08D) * 0.98D;
                    gravityDrop += currentGravTerm;
                }
                muK *= 0.98D;
            }

            // vy0 requis pour atteindre au moins dy à la fin des T ticks :
            double rawVy0 = (dy + gravityDrop) / sumMu;
            double vy0 = dy <= 0.2D ? Math.max(0.24D, Math.min(0.38D, rawVy0)) : rawVy0;

            // Le Goomba doit effectuer une impulsion ascendante crédible et sécurisée
            if (vy0 < 0.18D || vy0 > 0.62D) {
                continue;
            }

            // SIMULATION DE LA TRAJECTOIRE TICK PAR TICK :
            // Vérifie qu'aucun bloc solide n'obstrue la parabole (plafond, coin de mur, etc.)
            // et que l'arc s'élève bien au-dessus du niveau du sol pour franchir le rebord !
            double simX = startPos.x;
            double simY = startPos.y;
            double simZ = startPos.z;
            double simVx = normX * vh0;
            double simVy = vy0;
            double simVz = normZ * vh0;
            boolean collisionDetected = false;
            double maxY = simY;

            for (int step = 0; step < T; step++) {
                simX += simVx;
                simY += simVy;
                simZ += simVz;
                if (simY > maxY) {
                    maxY = simY;
                }

                // Pour les étapes intermédiaires en l'air, vérifie les collisions
                if (step < T - 1) {
                    AABB boxAtStep = this.getBoundingBox().move(simX - startPos.x, simY - startPos.y, simZ - startPos.z);
                    if (!this.level().noCollision(this, boxAtStep)) {
                        collisionDetected = true;
                        break;
                    }
                }

                simVy = (simVy - 0.08D) * 0.98D;
                simVx *= 0.91D;
                simVz *= 0.91D;
            }

            if (collisionDetected) {
                continue;
            }

            // L'apogée du saut doit franchir le niveau de la plateforme avec une marge de sécurité
            double minRequiredPeak = Math.max(startPos.y, targetPos.y) + 0.10D;
            if (maxY < minRequiredPeak) {
                continue;
            }

            // Préfère la trajectoire dont l'impulsion verticale est la plus proche du saut naturel Mario (0.42)
            double score = Math.abs(vy0 - 0.42D) + (Math.abs(vh0 - 0.32D) * 0.5D);
            if (score < bestScore) {
                bestScore = score;
                bestTraj = new LedgeJumpTrajectory(new Vec3(normX * vh0, vy0, normZ * vh0), T);
            }
        }

        return bestTraj;
    }

    /**
     * Mécanique de courte échelle : le Goomba tout en haut de la tour se désassemble et saute
     * directement sur le rebord / perchoir où se trouve la cible perchée pour l'envahir et l'attaquer !
     */
    private void dismountTopGoombaOntoLedge(LivingEntity target, Vec3 landingSpot, LedgeJumpTrajectory trajectory) {
        if (!this.isValidAttackTarget(target)) {
            return;
        }
        GoombaEntity topGoomba = this.getTowerTopGoomba();
        if (topGoomba == this || !topGoomba.isPassenger()) {
            return;
        }

        Vec3 topStartPos = topGoomba.position();
        topGoomba.stopRiding();
        topGoomba.setPos(topStartPos.x, topStartPos.y, topStartPos.z);

        topGoomba.assaultLanding = landingSpot;
        topGoomba.dismountHopTicks = trajectory.flightTicks + 4;
        this.dismountHopTicks = 0;
        topGoomba.stackAttemptCooldown = 240;
        topGoomba.stackingTargetId = -1;
        if (landingSpot.y - getY() >= SAFE_GOOMBA_DROP_HEIGHT) {
            deployedGoombas.add(topGoomba.getId());
            topGoomba.assaultBaseId = getId();
            topGoomba.assaultEnemyId = target.getId();
            topGoomba.returnDeadline = topGoomba.tickCount + 600;
        }
        topGoomba.ledgeAssaultTicks = 240; // 12 secondes d'assaut direct ininterrompu sur le perchoir
        this.stackAttemptCooldown = 10;
        topGoomba.prepareTowerDismountFallImmunity();

        // Impulsion balistique précise calculée pour atterrir exactement au centre du bloc
        topGoomba.setDeltaMovement(trajectory.initialVelocity);
        topGoomba.hasImpulse = true;
        topGoomba.hurtMarked = true;

        topGoomba.setTarget(target);
        topGoomba.entityData.set(DATA_IS_CHASING, true);
        topGoomba.getNavigation().stop();

        // Orientation immédiate vers la cible
        double dx = landingSpot.x - topStartPos.x;
        double dz = landingSpot.z - topStartPos.z;
        float targetYaw = (float) (Math.atan2(dz, dx) * (180.0D / Math.PI)) - 90.0F;
        topGoomba.setYRot(targetYaw);
        topGoomba.yBodyRot = targetYaw;
        topGoomba.yHeadRot = targetYaw;

        if (this.definition != null && this.definition.sounds != null) {
            this.playConfiguredSound(this.definition.sounds.stomp, 0.85F, 1.25F);
        }
    }

    /**
     * Recherche un bloc praticable sur le perchoir de la cible où le Goomba peut atterrir lors de la courte échelle.
     */
    @Nullable
    private Vec3 findLedgeLandingPos(LivingEntity target) {
        GoombaEntity topGoomba = this.getTowerTopGoomba();
        BlockPos topPos = topGoomba.blockPosition();
        BlockPos targetPos = target.blockPosition();
        int targetY = targetPos.getY();

        BlockPos bestPos = null;
        double closestDistSq = Double.MAX_VALUE;

        // Recherche en priorité dans un rayon atteignable (<= 2.80 blocs) autour du haut de la tour au niveau de la plateforme
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                double horizD = Math.sqrt(dx * dx + dz * dz);
                if (horizD > 2.80D) continue;
                for (int dy = -2; dy <= 2; dy++) {
                    BlockPos candidate = new BlockPos(topPos.getX() + dx, targetY + dy, topPos.getZ() + dz);
                    if (this.isWalkableLedge(candidate)) {
                        double dToTop = topGoomba.distanceToSqr(candidate.getX() + 0.5D, candidate.getY(), candidate.getZ() + 0.5D);
                        double dToTarget = target.distanceToSqr(candidate.getX() + 0.5D, candidate.getY(), candidate.getZ() + 0.5D);
                        // Viser à côté de la cible : un golem au bord repousse les arrivants dans le vide.
                        double score = dToTop + dToTarget * 0.25D;
                        double reach = (target.getBbWidth() + topGoomba.getBbWidth()) * 0.5D;
                        double offsetX = Math.abs(candidate.getX() + 0.5D - target.getX());
                        double offsetZ = Math.abs(candidate.getZ() + 0.5D - target.getZ());
                        if (offsetX < reach && offsetZ < reach) score += offsetX + offsetZ < 0.5D ? 8.0D : 3.0D;
                        if (dToTop > 2.85D * 2.85D && (dx * dx + dz * dz) > 4) continue;
                        if (score < closestDistSq) {
                            closestDistSq = score;
                            bestPos = candidate;
                        }
                    }
                }
            }
        }

        // Fallback : recherche autour de la cible à portée de saut
        if (bestPos == null) {
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    double horizD = Math.sqrt((targetPos.getX() + dx - topPos.getX()) * (targetPos.getX() + dx - topPos.getX())
                            + (targetPos.getZ() + dz - topPos.getZ()) * (targetPos.getZ() + dz - topPos.getZ()));
                    if (horizD > 2.80D) continue;
                    for (int dy = -2; dy <= 1; dy++) {
                        BlockPos candidate = targetPos.offset(dx, dy, dz);
                        if (this.isWalkableLedge(candidate)) {
                            double d = topGoomba.distanceToSqr(candidate.getX() + 0.5D, candidate.getY(), candidate.getZ() + 0.5D);
                            if (d < closestDistSq) {
                                closestDistSq = d;
                                bestPos = candidate;
                            }
                        }
                    }
                }
            }
        }

        if (bestPos != null) {
            BlockPos below = bestPos.below();
            VoxelShape shape = this.level().getBlockState(below).getCollisionShape(this.level(), below);
            double surfaceY = shape.isEmpty() ? (double) bestPos.getY() : (below.getY() + shape.max(Direction.Axis.Y));
            return new Vec3(bestPos.getX() + 0.5D, surfaceY, bestPos.getZ() + 0.5D);
        }
        return null;
    }

    private boolean isWalkableLedge(BlockPos pos) {
        BlockPos below = pos.below();
        return !this.level().getBlockState(below).getCollisionShape(this.level(), below).isEmpty()
                && this.level().getBlockState(pos).getCollisionShape(this.level(), pos).isEmpty()
                && this.level().getBlockState(pos.above()).getCollisionShape(this.level(), pos.above()).isEmpty();
    }

    /**
     * Recherche la position au sol la plus proche directement adjacente au rebord extérieur
     * de la plateforme de la cible (1 à 2 blocs du vide en plein air) pour y caler la tour.
     */
    @Nullable
    public BlockPos findLedgeGroundApproachPos(LivingEntity target) {
        BlockPos targetPos = target.blockPosition();
        int targetY = targetPos.getY();
        int minY = Math.max(this.level().getMinBuildHeight(), this.blockPosition().getY() - 4);
        BlockPos bestGround = null;
        double bestDistSq = Double.MAX_VALUE;

        for (int r = 1; r <= 16; r++) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.abs(dx) != r && Math.abs(dz) != r) continue;
                    BlockPos candidateLedge = targetPos.offset(dx, 0, dz);
                    if (this.isWalkableLedge(candidateLedge)) {
                        for (Direction dir : Direction.Plane.HORIZONTAL) {
                            BlockPos neighbor = candidateLedge.relative(dir);
                            if (this.level().getBlockState(neighbor).getCollisionShape(this.level(), neighbor).isEmpty()) {
                                for (int y = targetY - 1; y >= minY; y--) {
                                    BlockPos check = new BlockPos(neighbor.getX(), y, neighbor.getZ());
                                    if (!this.level().getBlockState(check).getCollisionShape(this.level(), check).isEmpty()) {
                                        BlockPos stand = check.above();
                                        if (stand.getY() < targetY && this.isWalkableSpace(stand) && this.hasVerticalClearance(stand, targetY + 2)) {
                                            double d = this.distanceToSqr(stand.getX() + 0.5D, this.getY(), stand.getZ() + 0.5D);
                                            if (d < bestDistSq) {
                                                bestDistSq = d;
                                                bestGround = stand;
                                            }
                                        }
                                        break;
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (bestGround != null) {
                return bestGround;
            }
        }
        return bestGround;
    }

    /**
     * "Explosion" spectaculaire de la tour de Goombas :
     * Lors de la poursuite d'un joueur au sol ou d'un désassemblage tactique, TOUS les Goombas
     * de la pile sont catapultés simultanément dans les airs en éventail / étoile radiale !
     * Ils atterrissent au sol sans aucun dégât de chute (immunité absolue) et se ruent ensemble
     * sur la cible, évitant ainsi la descente fastidieuse un par un.
     */
    public boolean explodeTowerIntoFlock(@Nullable LivingEntity target) {
        if (!"goomba".equalsIgnoreCase(this.getMobId()) || this.isPassenger() || !this.isVehicle()) {
            return false;
        }

        // RÈGLE D'OR : Une tour ne doit pas se désassembler tant qu'elle n'a pas vérifié le danger dans un axe de 360° !
        // Si un précipice ou danger est à proximité, la tour reste unie et assemblée pour préserver tous les Goombas !
        if (this.isTowerDangerDetectedIn360(3.2D, 1.85D)) {
            return false;
        }

        // 1. Collecter tous les Goombas passagers de la tour de bas en haut
        List<GoombaEntity> riders = new ArrayList<>();
        GoombaEntity current = this;
        int safety = 0;
        while (!current.getPassengers().isEmpty()
                && current.getPassengers().get(0) instanceof GoombaEntity passengerGoomba
                && safety++ < MAX_TOWER_TRAVERSAL) {
            riders.add(passengerGoomba);
            current = passengerGoomba;
        }

        if (riders.isEmpty()) {
            return false;
        }

        LivingEntity effectiveTarget = (this.isValidAttackTarget(target) && this.distanceToSqr(target) <= 400.0D && this.hasGoombaSight(target)) ? target : null;
        double baseAngle;
        if (effectiveTarget != null) {
            double toX = effectiveTarget.getX() - this.getX();
            double toZ = effectiveTarget.getZ() - this.getZ();
            baseAngle = Math.atan2(toZ, toX);
        } else {
            baseAngle = this.random.nextDouble() * 2.0D * Math.PI;
        }

        int count = riders.size();

        // 2. Démonter chaque passager de haut en bas en lui donnant son impulsion d'éjection en cloche
        for (int i = count - 1; i >= 0; i--) {
            GoombaEntity rider = riders.get(i);
            Vec3 riderPos = rider.position();

            rider.prepareTowerDismountFallImmunity();
            rider.stopRiding();
            rider.setPos(riderPos.x, riderPos.y, riderPos.z);
            rider.dismountHopTicks = 24;
            rider.stackAttemptCooldown = 140;

            // Calcul de l'angle d'éjection pour chaque Goomba :
            // Si poursuite d'un ennemi : éventail harmonieux vers la cible
            // Si fin d'agression / aucun but : répartition uniforme radiale à 360° en étoile où toutes les directions sont distinctes
            double angle;
            if (effectiveTarget != null) {
                double spreadOffset = count > 1
                        ? ((i + 1) - (count + 1) / 2.0D) * (Math.PI / Math.max(2, count))
                        : ((this.random.nextBoolean() ? 1.0D : -1.0D) * (Math.PI / 4.0D));
                angle = baseAngle + spreadOffset + ((this.random.nextDouble() - 0.5D) * 0.25D);
            } else {
                double step = (2.0D * Math.PI) / count;
                double jitter = (this.random.nextDouble() - 0.5D) * (step * 0.30D);
                angle = baseAngle + (i * step) + jitter;
            }
            double dirX = Math.cos(angle);
            double dirZ = Math.sin(angle);

            // Vitesse horizontale dynamique (façon pop / explosion) + impulsion verticale en cloche
            double hopSpeed = 0.40D + (this.random.nextDouble() * 0.18D);
            double hopVy = 0.38D + (0.04D * Math.min(i, 5)); // Les étages du haut sont catapultés avec une belle trajectoire

            rider.setDeltaMovement(dirX * hopSpeed, hopVy, dirZ * hopSpeed);
            rider.hasImpulse = true;
            rider.hurtMarked = true;
            rider.fallDistance = 0.0F;

            // Rotation du regard vers la direction de son saut
            float riderYaw = (float) (Math.atan2(dirZ, dirX) * (180.0D / Math.PI)) - 90.0F;
            rider.setYRot(riderYaw);
            rider.yBodyRot = riderYaw;
            rider.yHeadRot = riderYaw;

            if (effectiveTarget != null) {
                rider.setTarget(effectiveTarget);
                rider.entityData.set(DATA_IS_CHASING, true);
                rider.towerEngagedInCombat = true;
            } else {
                rider.setTarget(null);
                rider.entityData.set(DATA_IS_CHASING, false);
                rider.clearAlertState();
            }
        }

        // 3. Ajustement de la base
        this.dismountHopTicks = 14;
        this.stackAttemptCooldown = 120;
        this.towerNoUtilityTicks = 0;
        this.towerDisassembleStepCooldown = 25;
        if (effectiveTarget != null) {
            this.setTarget(effectiveTarget);
            this.entityData.set(DATA_IS_CHASING, true);
            this.towerEngagedInCombat = true;
        }

        // 4. Effets audiovisuels : bruit d'explosion / pop cartoon et particules
        if (this.level() instanceof ServerLevel serverLevel) {
            serverLevel.sendParticles(
                    ParticleTypes.POOF,
                    this.getX(),
                    this.getY() + 0.8D,
                    this.getZ(),
                    25,
                    0.6D,
                    1.2D,
                    0.6D,
                    0.05D
            );
            serverLevel.sendParticles(
                    ParticleTypes.CLOUD,
                    this.getX(),
                    this.getY() + 1.2D,
                    this.getZ(),
                    12,
                    0.4D,
                    0.8D,
                    0.4D,
                    0.08D
            );
        }

        if (this.definition != null && this.definition.sounds != null) {
            this.playConfiguredSound(this.definition.sounds.stomp, 0.95F, 1.40F);
            this.playConfiguredSound(this.definition.sounds.attack, 0.85F, 1.25F);
        }
        return true;
    }

    /**
     * Effondrement "Jenga" : quand la base d'une tour est frappée, tous les Goombas empilés au-dessus
     * basculent et s'éparpillent de façon chaotique en étant étourdis 2 secondes (40 ticks).
     */
    public boolean collapseTowerJenga(@Nullable LivingEntity attacker) {
        if (!this.isGoomba() || this.isPassenger() || !this.isVehicle()) {
            return false;
        }
        List<GoombaEntity> riders = new ArrayList<>();
        GoombaEntity current = this;
        int safety = 0;
        while (!current.getPassengers().isEmpty()
                && current.getPassengers().get(0) instanceof GoombaEntity passengerGoomba
                && safety++ < MAX_TOWER_TRAVERSAL) {
            riders.add(passengerGoomba);
            current = passengerGoomba;
        }
        if (riders.isEmpty()) {
            return false;
        }
        for (int i = riders.size() - 1; i >= 0; i--) {
            GoombaEntity rider = riders.get(i);
            Vec3 riderPos = rider.position();
            rider.prepareTowerDismountFallImmunity();
            rider.stopRiding();
            rider.setPos(riderPos.x, riderPos.y, riderPos.z);
            rider.dismountHopTicks = 24;
            rider.stackAttemptCooldown = 140;
            double angle = this.random.nextDouble() * Math.PI * 2.0D;
            double speed = 0.25D + this.random.nextDouble() * 0.25D;
            double vy = 0.28D + 0.06D * Math.min(i, 4);
            rider.setDeltaMovement(Math.cos(angle) * speed, vy, Math.sin(angle) * speed);
            rider.hasImpulse = true;
            rider.hurtMarked = true;
            rider.fallDistance = 0.0F;
            rider.setGoombaState(GOOMBA_STATE_STUNNED, 40);
            if (attacker != null && rider.isValidAttackTarget(attacker)) {
                rider.setTarget(attacker);
            }
        }
        this.dismountHopTicks = 14;
        this.stackAttemptCooldown = 120;
        this.setGoombaState(GOOMBA_STATE_STUNNED, 40);
        this.level().playSound(null, this.getX(), this.getY(), this.getZ(),
                net.minecraft.sounds.SoundEvents.GENERIC_EXPLODE,
                net.minecraft.sounds.SoundSource.HOSTILE, 0.55F, 1.4F);
        return true;
    }

    @Nullable
    private BlockPos findNearestDryLandPos(int radius) {
        BlockPos origin = this.blockPosition();
        BlockPos best = null;
        double bestDistSq = Double.MAX_VALUE;
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                for (int dy = -1; dy <= 2; dy++) {
                    BlockPos pos = origin.offset(dx, dy, dz);
                    if (this.level().getFluidState(pos).isEmpty()
                            && this.level().getFluidState(pos.below()).isEmpty()
                            && this.level().getBlockState(pos.below()).isSolidRender(this.level(), pos.below())
                            && this.level().getBlockState(pos).isAir()) {
                        double dSq = pos.distSqr(origin);
                        if (dSq < bestDistSq) {
                            bestDistSq = dSq;
                            best = pos;
                        }
                    }
                }
            }
        }
        return best;
    }

    private boolean tickGoomnutDistraction() {
        List<net.minecraft.world.entity.item.ItemEntity> goomnuts = this.level().getEntitiesOfClass(
                net.minecraft.world.entity.item.ItemEntity.class,
                this.getBoundingBox().inflate(12.0D, 4.0D, 12.0D),
                item -> item.isAlive() && !item.getItem().isEmpty()
                        && "goomnut".equals(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item.getItem().getItem()).getPath())
        );
        if (goomnuts.isEmpty()) {
            return false;
        }
        net.minecraft.world.entity.item.ItemEntity nut = this.nearestEntity(goomnuts);
        if (this.getGoombaState() == GOOMBA_STATE_SLEEPING) {
            this.setGoombaState(GOOMBA_STATE_IDLE);
        }
        double distSq = this.distanceToSqr(nut);
        if (distSq <= 2.0D) {
            this.getNavigation().stop();
            nut.getItem().shrink(1);
            if (nut.getItem().isEmpty()) {
                nut.discard();
            }
            this.goomnutEatTicks = 40;
            this.level().playSound(null, this.getX(), this.getY(), this.getZ(),
                    net.minecraft.sounds.SoundEvents.GENERIC_EAT,
                    net.minecraft.sounds.SoundSource.NEUTRAL, 0.9F, 1.0F);
            if (this.level() instanceof ServerLevel serverLevel) {
                serverLevel.sendParticles(ParticleTypes.HAPPY_VILLAGER,
                        this.getX(), this.getY() + this.getBbHeight() + 0.2D, this.getZ(),
                        5, 0.3D, 0.2D, 0.3D, 0.02D);
            }
            return true;
        }
        this.getNavigation().moveTo(nut, this.getNavigationSpeedModifier(this.getTargetWalkSpeed()));
        return true;
    }

    @Override
    protected void wakeFromSleepWithSuspicion(@Nullable LivingEntity actor, Vec3 sourcePos) {
        GoombaEntity bottom = this.getTowerBottomGoomba();
        if (bottom != this) {
            bottom.wakeFromSleepWithSuspicion(actor, sourcePos);
            return;
        }
        if (this.getGoombaState() == GOOMBA_STATE_SLEEPING) {
            this.setGoombaState(GOOMBA_STATE_SUSPICIOUS);
            this.setXRot(0.0F);
        }
        GoombaEntity cur = this;
        int s = 0;
        while (!cur.getPassengers().isEmpty() && cur.getPassengers().get(0) instanceof GoombaEntity p && s++ < MAX_TOWER_TRAVERSAL) {
            if (p.getGoombaState() == GOOMBA_STATE_SLEEPING) {
                p.setGoombaState(GOOMBA_STATE_IDLE);
            }
            cur = p;
        }
        this.questionCooldown = 0;
        this.unconfirmedSuspectId = -1;
        this.unconfirmedSuspectCooldown = 0;
        this.lastKnownTargetPos = sourcePos;
        this.suspiciousSoundPos = sourcePos;
        if (actor != null && this.isValidAttackTarget(actor)) {
            this.triggerQuestionAlert(actor);
        } else {
            this.triggerQuestionAlert();
        }
        this.lastKnownTargetPos = sourcePos;
        this.suspiciousSoundPos = sourcePos;
        this.suspiciousPauseTicks = 22;
        this.suspiciousAdvanceTicks = 100;
        this.suspiciousAdvancedSteps = 0;
        this.wokeFromSleepToAttack = true;
        this.faceWorldPosSmooth(sourcePos, 1.0F);
    }

    @Nullable
    private Player findWakeUpPlayerForSleepingMob() {
        List<Player> nearbyPlayers = this.level().getEntitiesOfClass(
                Player.class,
                this.getBoundingBox().inflate(6.5D, 3.0D, 6.5D),
                p -> p.isAlive() && !p.isCreative() && !p.isSpectator() && !this.isPlayerMaskedFromGoomba(p)
        );
        Player closestCulprit = null;
        double closestDistSq = Double.MAX_VALUE;
        for (Player player : nearbyPlayers) {
            double distSq = this.distanceToSqr(player);
            boolean isSneaking = player.isShiftKeyDown() || player.isCrouching();
            boolean tooCloseWhileSneaking = isSneaking && distSq <= 2.0D * 2.0D;
            double audibleRange = getPlayerAudibleSoundRange(player);
            boolean noisyOrUnstealthedClose = !isSneaking && (distSq <= 4.5D * 4.5D || (audibleRange > 0.0D && distSq <= audibleRange * audibleRange));
            if ((tooCloseWhileSneaking || noisyOrUnstealthedClose) && distSq < closestDistSq) {
                closestDistSq = distSq;
                closestCulprit = player;
            }
        }
        return closestCulprit;
    }

    private boolean tickGoombaNightSleep() {
        boolean isNight = !this.level().isDay();
        boolean currentlySleeping = this.getGoombaState() == GOOMBA_STATE_SLEEPING;
        if (!isNight && !currentlySleeping) {
            return false;
        }
        Player wakeCulprit = this.findWakeUpPlayerForSleepingMob();

        if (currentlySleeping) {
            if (wakeCulprit != null) {
                this.wakeFromSleepWithSuspicion(wakeCulprit, wakeCulprit.position());
                return false;
            }
            if (!isNight || this.isInWater() || this.getTarget() != null || this.getAlertState() != ALERT_NONE) {
                this.setGoombaState(GOOMBA_STATE_IDLE);
                this.setXRot(0.0F);
                GoombaEntity cur = this;
                int s = 0;
                while (!cur.getPassengers().isEmpty() && cur.getPassengers().get(0) instanceof GoombaEntity p && s++ < MAX_TOWER_TRAVERSAL) {
                    p.setGoombaState(GOOMBA_STATE_IDLE);
                    p.setXRot(0.0F);
                    cur = p;
                }
                return false;
            }
            this.getNavigation().stop();
            this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
            this.setXRot(35.0F);
            GoombaEntity cur = this;
            int s = 0;
            while (!cur.getPassengers().isEmpty() && cur.getPassengers().get(0) instanceof GoombaEntity p && s++ < MAX_TOWER_TRAVERSAL) {
                p.setGoombaState(GOOMBA_STATE_SLEEPING);
                cur = p;
            }
            return true;
        }

        if (isNight && !this.isInWater() && this.onGround() && wakeCulprit == null
                && this.getTarget() == null && this.getAlertState() == ALERT_NONE
                && this.targetInvestigateTicks <= 0 && this.getGoombaState() == GOOMBA_STATE_IDLE) {
            if (!this.isPassenger() && !this.isVehicle()) {
                // Cherche un Goomba endormi à proximité pour s'empiler dessus pour dormir
                List<GoombaEntity> sleepingBases = this.level().getEntitiesOfClass(
                        GoombaEntity.class,
                        this.getBoundingBox().inflate(6.0D, 2.0D, 6.0D),
                        e -> e != this && e.isAlive() && !e.isCrushed() && e.isGoomba() && !e.isPassenger()
                                && e.getGoombaState() == GOOMBA_STATE_SLEEPING && e.getTowerSize() < 3
                );
                if (!sleepingBases.isEmpty()) {
                    GoombaEntity base = sleepingBases.get(0);
                    if (this.distanceToSqr(base) <= 2.25D && base.hasTowerCeilingClearance(1.0D)) {
                        GoombaEntity top = base.getTowerTopGoomba();
                        this.startRiding(top, true);
                        this.setGoombaState(GOOMBA_STATE_SLEEPING);
                        return true;
                    }
                    if (base.hasTowerCeilingClearance(1.0D)) {
                        this.getNavigation().moveTo(base, this.getNavigationSpeedModifier(this.getTargetWalkSpeed()));
                        return true;
                    }
                }
            }
            if (this.tickCount % 40 == (Math.abs(this.getId()) % 40) && this.random.nextFloat() < 0.25F) {
                this.setGoombaState(GOOMBA_STATE_SLEEPING);
                this.getNavigation().stop();
                return true;
            }
        }
        return false;
    }

    /**
     * Fait sauter proprement le Goomba situé tout en haut de la tour vers le sol (sur le flanc ou vers l'avant)
     * afin qu'il poursuive la cible en tenaille ou reprenne sa patrouille.
     */
    private void dismountTopGoombaFromTower(@Nullable LivingEntity target, boolean hopForward) {
        // RÈGLE D'OR : Une tour ne doit pas se désassembler tant qu'elle n'a pas vérifié le danger dans un axe de 360° !
        if (this.isTowerDangerDetectedIn360(3.2D, 1.85D)) {
            return;
        }
        LivingEntity effectiveTarget = (this.isValidAttackTarget(target) && this.distanceToSqr(target) <= 400.0D && this.hasGoombaSight(target)) ? target : null;
        GoombaEntity topGoomba = this.getTowerTopGoomba();
        if (topGoomba == this || !topGoomba.isPassenger()) {
            return;
        }

        Vec3 topStartPos = topGoomba.position();
        topGoomba.stopRiding();
        topGoomba.setPos(topStartPos.x, topStartPos.y, topStartPos.z);
        topGoomba.dismountHopTicks = 18;
        this.dismountHopTicks = 12;
        boolean targetElevated = (target != null && target.getY() - this.getY() >= 1.85D);
        topGoomba.stackAttemptCooldown = targetElevated ? 5 : 160;
        this.stackAttemptCooldown = targetElevated ? 10 : 120;
        topGoomba.prepareTowerDismountFallImmunity();

        double hopSpeed = 0.28D;
        double hopVy = 0.30D;
        double dirX;
        double dirZ;

        if (effectiveTarget != null) {
            double toX = effectiveTarget.getX() - this.getX();
            double toZ = effectiveTarget.getZ() - this.getZ();
            double len = Math.max(0.001D, Math.sqrt(toX * toX + toZ * toZ));
            double normX = toX / len;
            double normZ = toZ / len;

            if (hopForward) {
                dirX = normX;
                dirZ = normZ;
            } else {
                // Saute en diagonale sur le flanc gauche ou droit pour encercler immédiatement la cible !
                double sideSign = (topGoomba.getId() % 2 == 0) ? 1.0D : -1.0D;
                double perpX = -normZ * sideSign;
                double perpZ = normX * sideSign;
                dirX = (normX * 0.55D) + (perpX * 0.85D);
                dirZ = (normZ * 0.55D) + (perpZ * 0.85D);
            }

            topGoomba.setTarget(effectiveTarget);
            topGoomba.entityData.set(DATA_IS_CHASING, true);
        } else {
            double angle = this.random.nextDouble() * (Math.PI * 2.0D);
            dirX = Math.cos(angle);
            dirZ = Math.sin(angle);
            hopSpeed = 0.22D;
            topGoomba.setTarget(null);
            topGoomba.entityData.set(DATA_IS_CHASING, false);
            topGoomba.clearAlertState();
        }

        topGoomba.setDeltaMovement(dirX * hopSpeed, hopVy, dirZ * hopSpeed);
        topGoomba.hasImpulse = true;
        topGoomba.hurtMarked = true;
        if (this.definition != null && this.definition.sounds != null) {
            this.playConfiguredSound(this.definition.sounds.ambient, 0.65F, 1.35F);
        }
    }

    /**
     * Détermine si ce Goomba (ou cette tour) est la tour de siège primaire au pied du perchoir de la cible :
     * - C'est la tour qui a la plus grande hauteur de Goombas et qui dispose d'un espace dégagé en plein air.
     * - En cas d'égalité de hauteur, c'est celle qui est la plus proche de la base du perchoir.
     */
    public boolean isPrimarySiegeTower(LivingEntity target) {
        return !isPassenger() && isValidAttackTarget(target) && findSiegeBase(target) == this;
    }

    // Même classement pour le chef et les renforts, indépendamment de l'ordre des ticks.
    @Nullable
    private GoombaEntity findSiegeBase(LivingEntity target) {
        GoombaEntity best = null;
        int bestSize = 0;
        double bestDistance = Double.MAX_VALUE;
        for (GoombaEntity candidate : level().getEntitiesOfClass(GoombaEntity.class,
                getBoundingBox().inflate(32, 18, 32),
                e -> e.isGoomba() && e.isAlive() && !e.isCrushed() && !e.isPassenger()
                        && (e.onGround() || e.isVehicle()) && e.stackJumpTicks == 0
                        && e.assaultBaseId == -1 && e.rescueDutyStrandedId == -1
                        && (e.getTarget() == null || e.getTarget() == target)
                        && target.getY() - e.getY() >= 1.85D && e.distanceToSqr(target) <= 400.0D)) {
            int size = candidate.getTowerSize();
            double distance = candidate.distanceToSqr(target.getX(), candidate.getY(), target.getZ());
            if (size < bestSize || (size == bestSize && (distance > bestDistance
                    || (distance == bestDistance && best != null && candidate.getId() > best.getId())))) continue;
            if (!candidate.hasVerticalSiegeClearance(target.getY() - candidate.getY() + 0.85D)) continue;
            best = candidate;
            bestSize = size;
            bestDistance = distance;
        }
        return best;
    }

    /**
     * Appel de renforts à grande échelle (rayon de 32 blocs) pour former une tour d'assaut (courte échelle) :
     * Lorsque la cible est perchée en hauteur hors de portée de la tour actuelle (ou du Goomba solo),
     * la base de la tour sonne le ralliement pour recruter tous les Goombas des environs afin d'agrandir la tour !
     */
    private void tickGoombaReinforcementRally(LivingEntity target) {
        if (this.isPassenger() || this.reinforcementRallyCooldown > 0 || !this.isValidAttackTarget(target) || this.distanceToSqr(target) > 400.0D) {
            return;
        }
        this.reinforcementRallyCooldown = 25;

        if (!this.isPrimarySiegeTower(target)) {
            return;
        }

        List<GoombaEntity> availableAllies = this.level().getEntitiesOfClass(
                GoombaEntity.class,
                this.getBoundingBox().inflate(32.0D, 18.0D, 32.0D),
                e -> e != this
                        && e.isAlive()
                        && !e.isCrushed()
                        && !e.isPassenger()
                        && "goomba".equalsIgnoreCase(e.getMobId())
                        && e.getTowerBottomGoomba() != this
                        && e.ledgeAssaultTicks <= 0
                        && (target.getY() - e.getY() >= 1.85D)
        );

        boolean ralliedAny = false;
        for (GoombaEntity ally : availableAllies) {
            if (ally.stackingTargetId != this.getId()) {
                if (ally.getTowerSize() > this.getTowerSize()) {
                    continue;
                }
                ally.stackingTargetId = this.getId();
                ally.stackAttemptCooldown = 0;
                ally.receivePackTargetIntel(target, target.position(), target.getDeltaMovement(), this);
                ralliedAny = true;
            }
        }

        if (ralliedAny && (this.tickCount % 60 < 25)) {
            if (this.definition != null && this.definition.sounds != null) {
                this.playConfiguredSound(this.definition.sounds.ambient, 0.85F, 1.4F);
            }
            if (this.level() instanceof ServerLevel serverLevel) {
                serverLevel.sendParticles(
                        ParticleTypes.ANGRY_VILLAGER,
                        this.getX(),
                        this.getY() + this.getTowerTotalHeight() + 0.35D,
                        this.getZ(),
                        3,
                        0.25D,
                        0.15D,
                        0.25D,
                        0.0D
                );
            }
        }
    }

    /**
     * Trouve la position au sol optimale (staging ground) pour ériger la tour de siège vers la cible :
     * - Si la cible est perchée sur une plateforme en surplomb (ex: tenue par un pilier central) :
     *   Recherche les rebords (ledges) extérieurs de la plateforme où le vide descend jusqu'au sol en PLEIN AIR.
     *   Le Goomba se positionne en plein air au pied du rebord pour que la tour puisse s'élever librement
     *   sans AUCUN plafond jusqu'à l'élévation de la cible, puis franchir le rebord !
     * - Si la cible est sur un pilier ou mur plein : bloc au sol praticable en plein air adjacent au pilier.
     */
    public BlockPos findGroundStagingPos(LivingEntity target) {
        BlockPos targetPos = target.blockPosition();
        int targetY = targetPos.getY();
        int minY = Math.max(this.level().getMinBuildHeight(), this.blockPosition().getY() - 6);

        GoombaEntity base = findSiegeBase(target);
        if (base != null && base != this) return base.blockPosition();

        // 1. Recherche intelligente des colonnes en plein air directement adjacentes aux rebords de la plateforme de la cible
        BlockPos bestOpenGround = null;
        double bestScore = Double.MAX_VALUE;

        // Scan en anneaux concentriques autour de la cible jusqu'à 22 blocs de distance horizontale
        for (int r = 1; r <= 22; r++) {
            boolean foundLedgeAtThisRadius = false;
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.abs(dx) != r && Math.abs(dz) != r) {
                        continue;
                    }
                    int colX = targetPos.getX() + dx;
                    int colZ = targetPos.getZ() + dz;

                    // Cherche le sol le plus haut en descendant depuis le niveau de la cible
                    for (int y = targetY; y >= minY; y--) {
                        BlockPos check = new BlockPos(colX, y, colZ);
                        BlockState state = this.level().getBlockState(check);
                        if (!state.getCollisionShape(this.level(), check).isEmpty()) {
                            BlockPos standPos = check.above();
                            if (standPos.getY() < targetY && this.isWalkableSpace(standPos)) {
                                // CONDITION CRUCIALE : La colonne au-dessus de standPos doit être 100% EN PLEIN AIR
                                // (zéro bloc solide/plafond) jusqu'au niveau de la cible + 1 bloc !
                                if (this.hasVerticalClearance(standPos, targetY + 1)) {
                                    // Si la tour cherche un autre moyen de monter (phase 1), on évite le flanc/secteur ayant échoué
                                    if (this.siegeAttemptPhase == 1 && this.failedStagingPos != null) {
                                        double distFromFailedSq = standPos.distSqr(this.failedStagingPos);
                                        if (distFromFailedSq < 16.0D) {
                                            break;
                                        }
                                    }
                                    boolean nearLedge = this.isAdjacentToPlatformLedge(standPos, targetY);
                                    double distToPlayerSq = (dx * dx) + (dz * dz);
                                    // Tie-breaker déterministe pour synchroniser 100% de la meute sur le même point d'assaut
                                    double tieBreaker = (Math.atan2(dz, dx) + Math.PI) * 0.05D;
                                    double score = distToPlayerSq + (nearLedge ? 0.0D : 400.0D) + tieBreaker;
                                    if (score < bestScore) {
                                        bestScore = score;
                                        bestOpenGround = standPos;
                                        if (nearLedge) {
                                            foundLedgeAtThisRadius = true;
                                        }
                                    }
                                }
                            }
                            break;
                        }
                    }
                }
            }
            if (bestOpenGround != null && foundLedgeAtThisRadius) {
                return bestOpenGround;
            }
        }

        if (bestOpenGround != null) {
            return bestOpenGround;
        }

        // 2. Si aucune colonne 100% dégagée n'est trouvée (ex: plafond bas dans une grotte fermée),
        // recherche la position au sol ayant la HAUTEUR SOUS PLAFOND MAXIMALE !
        BlockPos bestMaxClearanceGround = null;
        int maxClearanceFound = 0;
        double minPenalty = Double.MAX_VALUE;

        for (int dx = -6; dx <= 6; dx++) {
            for (int dz = -6; dz <= 6; dz++) {
                int colX = targetPos.getX() + dx;
                int colZ = targetPos.getZ() + dz;
                for (int y = targetY; y >= minY; y--) {
                    BlockPos check = new BlockPos(colX, y, colZ);
                    BlockState state = this.level().getBlockState(check);
                    if (!state.getCollisionShape(this.level(), check).isEmpty()) {
                        BlockPos standPos = check.above();
                        if (standPos.getY() < targetY && this.isWalkableSpace(standPos)) {
                            if (this.siegeAttemptPhase == 1 && this.failedStagingPos != null) {
                                double distFromFailedSq = standPos.distSqr(this.failedStagingPos);
                                if (distFromFailedSq < 16.0D) {
                                    break;
                                }
                            }
                            int clearance = this.getColumnClearanceHeight(standPos, targetY + 1);
                            double distSq = this.distanceToSqr(standPos.getX() + 0.5D, standPos.getY(), standPos.getZ() + 0.5D);
                            if (clearance > maxClearanceFound || (clearance == maxClearanceFound && distSq < minPenalty)) {
                                maxClearanceFound = clearance;
                                minPenalty = distSq;
                                bestMaxClearanceGround = standPos;
                            }
                        }
                        break;
                    }
                }
            }
        }

        return bestMaxClearanceGround != null ? bestMaxClearanceGround : this.blockPosition();
    }

    public boolean isAdjacentToPlatformLedge(BlockPos standPos, int playerY) {
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                if (dx == 0 && dz == 0) continue;
                for (int dy = -2; dy <= 2; dy++) {
                    BlockPos candidate = new BlockPos(standPos.getX() + dx, playerY + dy, standPos.getZ() + dz);
                    if (this.isWalkableLedge(candidate)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    public boolean hasVerticalClearance(BlockPos groundPos, int targetY) {
        int startY = groundPos.getY();
        int endY = Math.max(startY + 2, targetY);
        for (int y = startY; y <= endY; y++) {
            BlockPos check = new BlockPos(groundPos.getX(), y, groundPos.getZ());
            if (!this.level().getBlockState(check).getCollisionShape(this.level(), check).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    public int getColumnClearanceHeight(BlockPos groundPos, int maxY) {
        int count = 0;
        for (int y = groundPos.getY(); y <= maxY; y++) {
            BlockPos check = new BlockPos(groundPos.getX(), y, groundPos.getZ());
            if (!this.level().getBlockState(check).getCollisionShape(this.level(), check).isEmpty()) {
                break;
            }
            count++;
        }
        return count;
    }

    public boolean hasVerticalSiegeClearance(double neededHeight) {
        int targetY = (int) Math.ceil(this.getY() + neededHeight);
        return this.hasVerticalClearance(this.blockPosition(), targetY);
    }

    private boolean isWalkableSpace(BlockPos pos) {
        BlockPos below = pos.below();
        return !this.level().getBlockState(below).getCollisionShape(this.level(), below).isEmpty()
                && this.level().getBlockState(pos).getCollisionShape(this.level(), pos).isEmpty()
                && this.level().getBlockState(pos.above()).getCollisionShape(this.level(), pos.above()).isEmpty();
    }

    public boolean isTargetedForStacking() {
        return !this.level().getEntitiesOfClass(
                GoombaEntity.class,
                this.getBoundingBox().inflate(16.0D, 8.0D, 16.0D),
                e -> e != this && e.isAlive() && !e.isCrushed() && !e.isPassenger() && e.stackingTargetId == this.getId()
        ).isEmpty();
    }

    public void clearUnreachableTargetStatus() {
        this.unreachableTargetId = -1;
        this.unreachableTargetPos = null;
        this.siegeAttemptPhase = 0;
        this.siegeStuckTicks = 0;
        this.failedStagingPos = null;
    }

    /**
     * Vérifie si cette tour peut directement franchir le perchoir et sauter sur la cible (courte échelle).
     */
    public boolean canTowerClimbToLedge(LivingEntity target) {
        if (!"goomba".equalsIgnoreCase(this.getMobId()) || (!this.isVehicle() && this.getTowerSize() <= 1)) {
            return false;
        }
        double heightDiff = target.getY() - this.getY();
        if (heightDiff < 1.10D) {
            return true;
        }
        if (getTowerTopGoomba().getY() < target.getY() - LEDGE_STEP) {
            return false;
        }
        Vec3 landingSpot = this.findLedgeLandingPos(target);
        if (landingSpot == null) {
            return false;
        }
        GoombaEntity topGoomba = this.getTowerTopGoomba();
        return topGoomba.calculateLedgeJumpTrajectory(topGoomba.position(), landingSpot) != null;
    }

    /**
     * Détermine si ce Goomba (ou une tour dans les environs) est capable d'atteindre le joueur / la cible :
     * - Si le joueur descend au sol ou sur une marche basse (< 1.85 blocs)
     * - Si le joueur s'est déplacé de son perchoir initial (> 3 blocs)
     * - Si un chemin praticable vers la cible existe à pied
     * - Si une tour de Goombas est assez haute pour sauter sur la plateforme
     */
    public boolean canGoombaOrTowerReachTarget(LivingEntity target) {
        if (target == null || !target.isAlive()) {
            return false;
        }

        double heightDiff = target.getY() - this.getY();

        // 1. Cible revenue au sol ou à faible dénivelé (< 1.85 blocs) : directement atteignable
        if (heightDiff < 1.85D) {
            return true;
        }

        // 2. La cible a quitté son perchoir initial (déplacement > 3 blocs du perchoir inaccessible)
        if (this.unreachableTargetPos != null) {
            double dx = target.getX() - (this.unreachableTargetPos.getX() + 0.5D);
            double dy = target.getY() - this.unreachableTargetPos.getY();
            double dz = target.getZ() - (this.unreachableTargetPos.getZ() + 0.5D);
            if ((dx * dx + dz * dz) > 9.0D || Math.abs(dy) >= 1.5D) {
                return true;
            }
        }

        // 3. Un chemin praticable existe pour monter à pied (rampe, escalier)
        Path reachPath = this.getNavigation().createPath(target, 0);
        if (reachPath != null && reachPath.canReach()) {
            return true;
        }

        // 4. Une tour (celle-ci ou une tour alliée proche) peut atteindre le perchoir
        GoombaEntity base = this.getTowerBottomGoomba();
        if (base.isVehicle() && base.canTowerClimbToLedge(target)) {
            return true;
        }

        List<GoombaEntity> towers = this.level().getEntitiesOfClass(
                GoombaEntity.class,
                this.getBoundingBox().inflate(24.0D, 16.0D, 24.0D),
                e -> e != this && e.isAlive() && !e.isCrushed() && !e.isPassenger() && e.isVehicle() && "goomba".equalsIgnoreCase(e.getMobId())
        );
        for (GoombaEntity towerBase : towers) {
            if (towerBase.canTowerClimbToLedge(target)) {
                return true;
            }
        }

        return false;
    }

    /**
     * Abandon de l'agression lorsqu'une cible perchée est inaccessible même après avoir cherché un autre flanc :
     * Les Goombas arrêtent d'être agressifs, la tour se désassemble et ils reprennent leur patrouille paisible.
     */
    public void giveUpAggressionOnUnreachableTarget(LivingEntity target) {
        this.unreachableTargetId = target.getId();
        this.unreachableTargetPos = target.blockPosition();
        this.siegeAttemptPhase = 2;
        this.siegeStuckTicks = 0;

        this.setTarget(null);
        this.entityData.set(DATA_IS_CHASING, false);
        this.clearAlertState();
        this.towerEngagedInCombat = false;
        this.towerNoUtilityTicks = 0;

        // Propage l'abandon à tous les passagers de la tour
        GoombaEntity current = this;
        int safety = 0;
        while (!current.getPassengers().isEmpty()
                && current.getPassengers().get(0) instanceof GoombaEntity passenger
                && safety++ < MAX_TOWER_TRAVERSAL) {
            passenger.setTarget(null);
            passenger.entityData.set(DATA_IS_CHASING, false);
            passenger.clearAlertState();
            passenger.unreachableTargetId = target.getId();
            passenger.unreachableTargetPos = target.blockPosition();
            passenger.siegeAttemptPhase = 2;
            current = passenger;
        }

        // Si c'est une tour, elle a fini sa tâche et explose en étoile sans dégâts de chute !
        if (this.isVehicle()) {
            this.explodeTowerIntoFlock(null);
        }

        // Propage également aux alliés proches au sol
        List<GoombaEntity> nearbyAllies = this.level().getEntitiesOfClass(
                GoombaEntity.class,
                this.getBoundingBox().inflate(24.0D, 12.0D, 24.0D),
                e -> e != this && e.isAlive() && !e.isCrushed() && "goomba".equalsIgnoreCase(e.getMobId())
        );
        for (GoombaEntity ally : nearbyAllies) {
            if (ally.getTarget() == target) {
                ally.setTarget(null);
                ally.entityData.set(DATA_IS_CHASING, false);
                ally.clearAlertState();
                ally.unreachableTargetId = target.getId();
                ally.unreachableTargetPos = target.blockPosition();
                ally.siegeAttemptPhase = 2;
            }
            if (ally.stackingTargetId == this.getId()) {
                ally.stackingTargetId = -1;
            }
        }

        if (this.definition != null && this.definition.sounds != null) {
            this.playConfiguredSound(this.definition.sounds.ambient, 0.85F, 0.90F);
        }
        if (this.level() instanceof ServerLevel serverLevel) {
            serverLevel.sendParticles(
                    ParticleTypes.SMOKE,
                    this.getX(),
                    this.getY() + this.getTowerTotalHeight() + 0.3D,
                    this.getZ(),
                    6,
                    0.3D,
                    0.2D,
                    0.3D,
                    0.02D
            );
        }
    }

    /**
     * Indique si cette tour est actuellement déployée au pied d'une falaise pour secourir un Goomba perché en hauteur.
     * Tant que le Goomba n'a pas sauté à bord ou est en vol vers la tour, la tour ne se désassemble pas !
     */
    public boolean isRescueTowerInService() {
        if (!"goomba".equalsIgnoreCase(this.getMobId()) || this.isPassenger()) {
            return false;
        }
        return !this.level().getEntitiesOfClass(
                GoombaEntity.class,
                this.getBoundingBox().inflate(6.0D, 24.0D, 6.0D),
                e -> e != this
                        && e.isAlive()
                        && !e.isCrushed()
                        && !e.isPassenger()
                        && !e.isVehicle()
                        && "goomba".equalsIgnoreCase(e.getMobId())
                        && ((e.getY() > this.getY() + this.getTowerTotalHeight() - 0.5D && (e.isStrandedAtDangerousHeight() || e.isOnElevatedPlatform()))
                            || (e.stackJumpTicks > 0 && e.stackingTargetId == this.getId()))
        ).isEmpty();
    }

    // Une tour reste disponible tant que ses assaillants en ont besoin, même après la mort de la cible.
    private boolean holdAssaultTower() {
        deployedGoombas.removeIf(id -> !(level().getEntity(id) instanceof GoombaEntity ally)
                || !ally.isAlive() || ally.isCrushed() || ally.assaultBaseId != getId()
                || ally.tickCount > ally.returnDeadline || distanceToSqr(ally) > 32 * 32);
        if (deployedGoombas.isEmpty()) {
            if (!isVehicle() || isValidAttackTarget(getTarget()) || hasActiveClimber()) return false;
            // Une dispersion en éventail peut renvoyer le dernier porteur sur le perchoir.
            // Démonter la colonne par le haut, en utilisant le même couloir de descente.
            GoombaEntity top = getTowerTopGoomba();
            if (top == this) return false;
            Vec3 start = top.position();
            top.stopRiding();
            top.setPos(start);
            top.assaultBaseId = getId();
            top.assaultEnemyId = -1;
            top.returnDeadline = top.tickCount + 80;
            top.beginTowerDescent(this);
            deployedGoombas.add(top.getId());
        }
        for (int id : deployedGoombas) {
            if (level().getEntity(id) instanceof GoombaEntity ally
                    && ally.hasAssaultEnemyAbove(this)) return false;
        }
        getNavigation().stop();
        setDeltaMovement(0, getDeltaMovement().y, 0);
        targetInvestigateTicks = postChaseLookoutTicks = 0;
        return true;
    }

    private boolean hasAssaultEnemyAbove(GoombaEntity base) {
        Entity enemy = level().getEntity(assaultEnemyId);
        return isValidAttackTarget(enemy) && enemy.getY() - base.getY() >= 1.85D
                && base.distanceToSqr(enemy) <= 400.0D;
    }

    private void beginTowerDescent(GoombaEntity base) {
        stackJumpTicks = 0;
        stackingTargetId = -1;
        descendingTowerBaseId = base.getId();
        descendingTowerTicks = 80;
        getNavigation().stop();
        setDeltaMovement(Vec3.ZERO);
        fallDistance = 0;
    }

    private boolean returnLaneBusy(GoombaEntity incoming) {
        for (int id : deployedGoombas) {
            if (id != incoming.getId() && level().getEntity(id) instanceof GoombaEntity other
                    && (other.descendingTowerTicks > 0 || other.stackJumpTicks > 0)) return true;
        }
        return hasActiveClimber();
    }

    private boolean returnFromAssault() {
        if (!(level().getEntity(assaultBaseId) instanceof GoombaEntity base)
                || !base.isAlive() || base.isCrushed() || base.isPassenger()
                || !base.deployedGoombas.contains(getId()) || tickCount > returnDeadline) {
            assaultBaseId = -1;
            returningToTower = false;
            return false;
        }
        if (!onGround() || dismountHopTicks > 0) return false;
        if (getY() - base.getY() < SAFE_GOOMBA_DROP_HEIGHT) {
            assaultBaseId = -1;
            returningToTower = false;
            if (getY() - base.getY() < 1.0D) {
                // Saut manqué : réintégrer la file au lieu de poursuivre au pied du mur.
                ledgeAssaultTicks = 0;
                stackAttemptCooldown = Math.min(20, stackAttemptCooldown);
            }
            return false;
        }
        if (hasAssaultEnemyAbove(base)
                || (isValidAttackTarget(getTarget()) && Math.abs(getTarget().getY() - getY()) < 1.85D)) {
            returnDeadline = tickCount + 600;
            returningToTower = false;
            return false;
        }
        ledgeAssaultTicks = targetInvestigateTicks = postChaseLookoutTicks = 0;
        setTarget(null);
        entityData.set(DATA_IS_CHASING, false);
        clearAlertState();
        returningToTower = true;
        if (base.returnLaneBusy(this)) {
            getNavigation().stop();
            setDeltaMovement(0, getDeltaMovement().y, 0);
            return true;
        }
        if (tryAutonomousJumpOntoTowerBelow(SAFE_GOOMBA_DROP_HEIGHT)) {
            getNavigation().stop();
            return true;
        }
        if (tickCount % 8 == 0) {
            BlockPos edge = findPlatformLedgeAdjacentTo(base.getTowerTopGoomba().position());
            if (edge != null) getNavigation().moveTo(edge.getX() + 0.5D, edge.getY(), edge.getZ() + 0.5D,
                    getNavigationSpeedModifier(getTargetWalkSpeed()));
        }
        return true;
    }

    /**
     * Détermine si ce Goomba se trouve perché en hauteur au bord d'un précipice ou sur un pilier isolé,
     * où toute tentative de descente directe entraînerait des dégâts de chute ou la mort (>= 2 blocs de vide),
     * et où aucune pente douce / escalier ne lui permet de descendre à pied en sécurité.
     */
    public boolean isStrandedAtDangerousHeight() {
        if (!"goomba".equalsIgnoreCase(this.getMobId())) {
            return false;
        }
        if (this.cachedStrandedTick == this.tickCount) {
            return this.cachedStrandedResult;
        }
        this.cachedStrandedTick = this.tickCount;
        if (!this.isAlive() || this.isCrushed() || this.isPassenger() || this.isVehicle()) {
            this.cachedStrandedResult = false;
            return false;
        }
        if (!this.onGround() || this.stackJumpTicks > 0 || this.dismountHopTicks > 0 || this.ledgeAssaultTicks > 0) {
            this.cachedStrandedResult = false;
            return false;
        }

        // RÈGLE D'OR : S'il existe des blocs / marches par lesquels le Goomba peut descendre à pied,
        // il N'EST PAS COINCÉ et ne doit en aucun cas appeler de congénères pour lui faire une tour !
        if (this.hasSafeDescentPath()) {
            this.cachedStrandedResult = false;
            return false;
        }

        // Si aucun chemin de descente ni d'espace ouvert n'existe, on vérifie un dénivelé dangereux (>= 3.25 blocs) :
        BlockPos myPos = this.blockPosition();
        int myY = myPos.getY();

        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                if (dx == 0 && dz == 0) continue;
                BlockPos colTop = myPos.offset(dx, 0, dz);
                if (this.level().getBlockState(colTop).getCollisionShape(this.level(), colTop).isEmpty()
                        && this.level().getBlockState(colTop.below()).getCollisionShape(this.level(), colTop.below()).isEmpty()) {
                    for (int dropY = myY - 1; dropY >= myY - 24; dropY--) {
                        BlockPos checkPos = new BlockPos(colTop.getX(), dropY, colTop.getZ());
                        if (!this.level().getBlockState(checkPos).getCollisionShape(this.level(), checkPos).isEmpty()) {
                            double dropDist = myY - (dropY + 1);
                            if (dropDist >= SAFE_GOOMBA_DROP_HEIGHT) {
                                this.cachedStrandedResult = true;
                                return true;
                            }
                            break;
                        }
                    }
                }
            }
        }

        this.cachedStrandedResult = false;
        return false;
    }

    /**
     * Après un assaut en hauteur lorsque toutes les cibles sur la plateforme ont été vaincues :
     * Les Goombas sur la plateforme en hauteur ne sautent JAMAIS dans le vide (pas d'immunité artificielle aux falaises).
     * Ils rejoignent le rebord adjacent à la tour de Goombas alliée restée en attente au point A,
     * et redescendent par la tour jusqu'au sol en toute sécurité pour reprendre leur patrouille sur l'herbe !
     */
    private boolean tickGoombaStrandedPlatformReturn() {
        if (!"goomba".equalsIgnoreCase(this.getMobId()) || this.isPassenger() || this.isVehicle()) {
            return false;
        }
        if (!this.onGround() || this.stackJumpTicks > 0 || this.dismountHopTicks > 0 || this.descendingTowerTicks > 0) {
            return false;
        }

        // Si une cible vivante est encore présente dans les parages, le combat continue
        LivingEntity currentTarget = this.getTarget();
        if (currentTarget != null && currentTarget.isAlive() && this.isValidAttackTarget(currentTarget)) {
            return false;
        }
        List<LivingEntity> liveEnemies = this.level().getEntitiesOfClass(
                LivingEntity.class,
                this.getBoundingBox().inflate(24.0D, 16.0D, 24.0D),
                this::isValidAttackTarget
        );
        if (!liveEnemies.isEmpty()) {
            return false;
        }

        // Vérifie si le Goomba est sur une plateforme élevée ou perché à une hauteur dangereuse
        if (!this.isOnElevatedPlatform() && !this.isStrandedAtDangerousHeight()) {
            return false;
        }

        // Si une tour de secours est prête et alignée en bas : saut autonome balistique immédiat !
        if (this.tryAutonomousJumpOntoTowerBelow(4.5D)) {
            return true;
        }

        // Recherche la tour alliée de descente qui attend au point A
        GoombaEntity tower = this.findNearestAlliedTowerForDescent();
        if (tower == null) {
            return false; // Pas de tour à portée : reste en sécurité sur la plateforme sans sauter dans le vide !
        }

        // Fin des hostilités : réinitialise les états de combat
        this.setTarget(null);
        this.entityData.set(DATA_IS_CHASING, false);
        this.ledgeAssaultTicks = 0;
        this.clearAlertState();
        this.stackingTargetId = -1;
        this.clearRescueDuty();

        GoombaEntity topGoomba = tower.getTowerTopGoomba();
        double topHeadY = topGoomba.getY() + topGoomba.getBbHeight();
        Vec3 towerTop = new Vec3(topGoomba.getX(), topHeadY, topGoomba.getZ());

        // Bloc du rebord de la plateforme adjacent à la tête de la tour
        BlockPos ledgePos = this.findPlatformLedgeAdjacentTo(towerTop);
        if (ledgePos == null) {
            ledgePos = BlockPos.containing(towerTop.x, this.getY(), towerTop.z);
        }

        double walkX = ledgePos.getX() + 0.5D;
        double walkZ = ledgePos.getZ() + 0.5D;

        // Se dirige vers le rebord qui mène à la tour
        double moveSpeedMod = this.getNavigationSpeedModifier(this.getTargetWalkSpeed());
        this.getNavigation().moveTo(walkX, this.getY(), walkZ, moveSpeedMod);
        if (!this.getNavigation().isInProgress()) {
            this.getMoveControl().setWantedPosition(walkX, this.getY(), walkZ, moveSpeedMod);
        }
        return true;
    }

    /**
     * Descente contrôlée et sécurisée d'un Goomba le long de la colonne d'une tour alliée jusqu'au sol :
     * Zéro dégât de chute (descente via une tour), guidage magnétique au centre de la colonne
     * et atterrissage propre au point A !
     */
    private void tickGoombaTowerDescent() {
        if (this.descendingTowerTicks > 0) {
            this.descendingTowerTicks--;
        }
        this.towerDismountFallImmune = true;
        this.fallDistance = 0.0F;

        Entity rawTower = this.descendingTowerBaseId != -1 ? this.level().getEntity(this.descendingTowerBaseId) : null;
        GoombaEntity towerBase = (rawTower instanceof GoombaEntity base && base.isAlive() && !base.isCrushed())
                ? base.getTowerBottomGoomba()
                : null;

        double targetX = towerBase != null ? towerBase.getX() : this.getX();
        double targetZ = towerBase != null ? towerBase.getZ() : this.getZ();
        double groundY = towerBase != null ? towerBase.getY() : this.getY();

        // Guidage magnétique vers l'axe central de la colonne
        double dX = targetX - this.getX();
        double dZ = targetZ - this.getZ();
        double dHoriz = Math.sqrt(dX * dX + dZ * dZ);
        double corrSpeed = Math.min(0.35D, Math.max(0.08D, dHoriz * 0.75D));
        double vx = dHoriz > 0.02D ? (dX / dHoriz) * corrSpeed : 0.0D;
        double vz = dHoriz > 0.02D ? (dZ / dHoriz) * corrSpeed : 0.0D;

        // Vitesse de descente contrôlée le long de la tour (environ 11 blocs/sec)
        double descentVy = -0.55D;

        // Atterrissage au sol au point A
        boolean reachedGround = (this.onGround() && this.getY() <= groundY + 1.2D) || this.getY() <= groundY + 0.35D;
        if (reachedGround) {
            this.descendingTowerTicks = 0;
            this.descendingTowerBaseId = -1;
            assaultBaseId = -1;
            returningToTower = false;
            this.towerDismountFallImmune = false;
            this.towerDismountWasInAir = false;
            this.fallDistance = 0.0F;
            this.stackAttemptCooldown = 100;
            if (this.getTarget() != null && this.isValidAttackTarget(this.getTarget())) {
                this.entityData.set(DATA_IS_CHASING, true);
                this.triggerExclamationAlert(this.getTarget(), true);
            } else {
                this.clearAlertState();
            }

            // Pas de dégagement vers l'extérieur pour libérer la zone de réception
            double outAngle = this.random.nextDouble() * 2.0D * Math.PI;
            this.setDeltaMovement(Math.cos(outAngle) * 0.25D, 0.0D, Math.sin(outAngle) * 0.25D);
            this.hasImpulse = true;

            if (this.definition != null && this.definition.sounds != null) {
                this.playConfiguredSound(this.definition.sounds.stomp, 0.85F, 1.25F);
            }
        } else {
            this.setDeltaMovement(vx, descentVy, vz);
            this.hasImpulse = true;
        }
    }

    public boolean isOnElevatedPlatform() {
        // Une plateforme n'est considérée dangereusement isolée que si le Goomba est véritablement
        // bloqué sans aucun chemin praticable pour descendre à pied vers le sol inférieur !
        return this.isStrandedAtDangerousHeight();
    }

    @Nullable
    private GoombaEntity findNearestAlliedTowerForDescent() {
        List<GoombaEntity> towers = this.level().getEntitiesOfClass(
                GoombaEntity.class,
                this.getBoundingBox().inflate(32.0D, 32.0D, 32.0D),
                e -> {
                    if (!e.isAlive() || e.isCrushed() || e.isPassenger() || !e.isVehicle()
                            || !"goomba".equalsIgnoreCase(e.getMobId())
                            || e.getY() >= this.getY() - 1.5D) {
                        return false;
                    }
                    GoombaEntity top = e.getTowerTopGoomba();
                    double topHeadY = top.getY() + top.getBbHeight();
                    double dropToTop = this.getY() - topHeadY;
                    return dropToTop >= -1.2D && dropToTop <= 2.6D;
                }
        );
        if (towers.isEmpty()) {
            return null;
        }
        towers.sort(Comparator.comparingDouble(t -> {
            GoombaEntity top = t.getTowerTopGoomba();
            double topHeadY = top.getY() + top.getBbHeight();
            double dy = Math.abs(this.getY() - topHeadY);
            double dHorizSq = this.distanceToSqr(top.getX(), this.getY(), top.getZ());
            return dHorizSq + (dy * dy * 2.0D);
        }));
        return towers.get(0);
    }

    @Nullable
    private BlockPos findPlatformLedgeAdjacentTo(Vec3 towerTop) {
        BlockPos feet = this.blockPosition();
        BlockPos bestPos = null;
        double bestDistSq = Double.MAX_VALUE;
        BlockPos topBlock = BlockPos.containing(towerTop);
        int platformY = feet.getY();

        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                for (int dy = -2; dy <= 2; dy++) {
                    BlockPos candidate = new BlockPos(topBlock.getX() + dx, platformY + dy, topBlock.getZ() + dz);
                    if (this.isWalkableLedge(candidate)) {
                        double dHoriz = (candidate.getX() + 0.5D - towerTop.x) * (candidate.getX() + 0.5D - towerTop.x)
                                + (candidate.getZ() + 0.5D - towerTop.z) * (candidate.getZ() + 0.5D - towerTop.z);
                        if (dHoriz < bestDistSq) {
                            bestDistSq = dHoriz;
                            bestPos = candidate;
                        }
                    }
                }
            }
        }
        return bestPos;
    }

    public boolean hasAlliesAwaitingDescentOnPlatform() {
        if (!"goomba".equalsIgnoreCase(this.getMobId())) {
            return false;
        }
        GoombaEntity base = this.getTowerBottomGoomba();
        double groundY = base.getY();
        List<GoombaEntity> perchedAllies = base.level().getEntitiesOfClass(
                GoombaEntity.class,
                base.getBoundingBox().inflate(36.0D, 36.0D, 36.0D),
                e -> e != base && e.isAlive() && !e.isCrushed() && !e.isPassenger()
                        && "goomba".equalsIgnoreCase(e.getMobId())
                        && (e.descendingTowerTicks > 0 || (e.getY() >= groundY + SAFE_GOOMBA_DROP_HEIGHT && (e.isOnElevatedPlatform() || e.isStrandedAtDangerousHeight())))
        );
        return !perchedAllies.isEmpty();
    }

    private static class PlatformEdge {
        final BlockPos walkPos;
        final BlockPos dropPos;
        PlatformEdge(BlockPos walkPos, BlockPos dropPos) {
            this.walkPos = walkPos;
            this.dropPos = dropPos;
        }
    }

    @Nullable
    private PlatformEdge findNearestPlatformEdge(BlockPos origin) {
        PlatformEdge bestEdge = null;
        double bestDistSq = Double.MAX_VALUE;

        for (int r = 1; r <= 32; r++) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.abs(dx) != r && Math.abs(dz) != r) continue;
                    BlockPos check = origin.offset(dx, 0, dz);
                    if (this.level().getBlockState(check).getCollisionShape(this.level(), check).isEmpty()
                            && this.level().getBlockState(check.below()).getCollisionShape(this.level(), check.below()).isEmpty()) {
                        BlockPos adjacentWalkable = null;
                        for (Direction dir : Direction.Plane.HORIZONTAL) {
                            BlockPos neighbor = check.relative(dir);
                            BlockPos neighborBelow = neighbor.below();
                            if (!this.level().getBlockState(neighborBelow).getCollisionShape(this.level(), neighborBelow).isEmpty()
                                    && this.level().getBlockState(neighbor).getCollisionShape(this.level(), neighbor).isEmpty()) {
                                adjacentWalkable = neighbor;
                                break;
                            }
                        }
                        if (adjacentWalkable != null) {
                            double dSq = origin.distSqr(adjacentWalkable);
                            if (dSq < bestDistSq) {
                                bestDistSq = dSq;
                                bestEdge = new PlatformEdge(adjacentWalkable, check);
                            }
                        }
                    }
                }
            }
            if (bestEdge != null) {
                return bestEdge;
            }
        }
        return null;
    }

    /**
     * Recherche si un Goomba en hauteur ou au sol est actuellement en plein saut / ascension vers cette tour.
     */
    @Nullable
    public GoombaEntity getIncomingJumper() {
        if (!"goomba".equalsIgnoreCase(this.getMobId())) {
            return null;
        }
        GoombaEntity base = this.getTowerBottomGoomba();
        List<GoombaEntity> jumpers = this.level().getEntitiesOfClass(
                GoombaEntity.class,
                base.getBoundingBox().inflate(14.0D, 36.0D, 14.0D),
                e -> e != this
                        && e.isAlive()
                        && !e.isCrushed()
                        && e.stackJumpTicks > 0
                        && e.stackingTargetId == base.getId()
        );
        return jumpers.isEmpty() ? null : jumpers.get(0);
    }

    public boolean isWaitingToCatchJumper() {
        return this.getIncomingJumper() != null;
    }

    public boolean hasActiveClimber() {
        return this.getIncomingJumper() != null;
    }

    /**
     * Vérifie si le Goomba actuellement au sommet de la tour est 100% bien installé :
     * - Il est vivant, non écrasé, stable, passager effectif du Goomba en-dessous.
     * - Son délai de stabilisation d'installation (TOWER_SETTLE_DURATION_TICKS) est complètement terminé.
     * - Il n'est pas en train de sauter ou de descendre.
     */
    public boolean isTopGoombaProperlyInstalled() {
        GoombaEntity base = this.getTowerBottomGoomba();
        GoombaEntity top = base.getTowerTopGoomba();

        // Si la tour n'a pas encore de passager (un seul Goomba au sol), la base est le sommet
        if (!base.isVehicle()) {
            return base.isAlive() && !base.isCrushed() && (base.onGround() || base.getDeltaMovement().y <= 0.05D);
        }

        // Le Goomba du sommet doit être vivant, non écrasé et effectivement passager
        if (!top.isPassenger() || !top.isAlive() || top.isCrushed()) {
            return false;
        }

        // Le véhicule sous ses pieds doit être vivant
        Entity vehicle = top.getVehicle();
        if (!(vehicle instanceof GoombaEntity vehicleGoomba) || !vehicleGoomba.isAlive() || vehicleGoomba.isCrushed()) {
            return false;
        }

        // La stabilisation de l'installation doit être terminée sur le sommet et sur la base
        if (top.towerTopSettlingTicks > 0 || base.towerTopSettlingTicks > 0) {
            return false;
        }

        // Pas en phase de saut ou de descente
        if (top.dismountHopTicks > 0 || top.stackJumpTicks > 0) {
            return false;
        }

        return true;
    }

    /**
     * Parmi tous les Goombas au sol ayant pour cible d'empilement cette tour,
     * désigne le prochain Goomba autorisé à monter (le plus proche de la base, tie-break par ID).
     */
    @Nullable
    public GoombaEntity getNextAuthorizedClimber() {
        GoombaEntity base = this.getTowerBottomGoomba();
        List<GoombaEntity> candidates = this.level().getEntitiesOfClass(
                GoombaEntity.class,
                base.getBoundingBox().inflate(16.0D, 24.0D, 16.0D),
                e -> e != base
                        && e.isAlive()
                        && !e.isCrushed()
                        && !e.isPassenger()
                        && "goomba".equalsIgnoreCase(e.getMobId())
                        && e.stackingTargetId == base.getId()
                        && e.stackAttemptCooldown <= 0
                        && e.onGround()
        );
        if (candidates.isEmpty()) {
            return null;
        }
        candidates.sort(Comparator
                .comparingDouble((GoombaEntity e) -> e.distanceToSqr(base))
                .thenComparingInt(Entity::getId));
        return candidates.get(0);
    }

    /**
     * Vérifie si un Goomba donné a l'autorisation de monter (sauter / escalader) sur cette tour.
     * Règles absolues :
     * 1. Un seul Goomba à la fois peut monter vers la tour.
     * 2. Le Goomba au sommet doit être bien installé avant que le suivant ne puisse démarrer.
     */
    public boolean canClimbOntoTower(GoombaEntity climber) {
        if (!"goomba".equalsIgnoreCase(this.getMobId())) {
            return false;
        }
        GoombaEntity base = this.getTowerBottomGoomba();

        // PRIORITÉ ABSOLUE : Si c'est le Goomba perché en hauteur qui descend sur la tour de sauvetage :
        boolean isPerchedStranded = climber != null && climber.getY() >= base.getY() + SAFE_GOOMBA_DROP_HEIGHT
                && (climber.isOnElevatedPlatform() || climber.isStrandedAtDangerousHeight() || base.rescueDutyStrandedId == climber.getId());
        if (isPerchedStranded) {
            GoombaEntity top = base.getTowerTopGoomba();
            if (!top.isAlive() || top.isCrushed()) {
                return false;
            }
            GoombaEntity incoming = base.getIncomingJumper();
            if (incoming != null && incoming != climber) {
                return false;
            }
            return true;
        }

        // 1. Règle absolue pour renforts au sol : UNE TOUR NE DOIT JAMAIS SE STACKER S'IL Y A DES BLOCS AU-DESSUS !
        // Vérifie qu'aucun bloc solide n'obstrue la colonne au-dessus du sommet
        double climberHeight = climber != null ? climber.getBbHeight() : base.getBbHeight();
        if (!base.hasTowerCeilingClearance(climberHeight + 0.75D)) {
            return false;
        }
        if (!base.hasUnobstructedSkyAbove(base.getY() + base.getTowerTotalHeight() + 3.0D)) {
            return false;
        }

        // 1bis. La base doit d'abord avoir rejoint son point de rassemblement au pied de la falaise
        // Quand le sommet dépasse déjà le rebord, libérer la voie pour le saut d'assaut.
        LivingEntity enemy = base.getTarget();
        if (enemy != null && enemy.isAlive() && enemy.getY() - base.getY() >= 1.85D
                && base.getTowerTopGoomba().getY() >= enemy.getY() - LEDGE_STEP) return false;

        if (base.rescueDutyStagingPos != null) {
            BlockPos sp = base.rescueDutyStagingPos;
            if (base.distanceToSqr(sp.getX() + 0.5D, sp.getY(), sp.getZ() + 0.5D) > 2.5D) {
                return false;
            }
        }

        // 1ter. RÈGLE STRICTE ANTI-SURTOUR DE SAUVETAGE :
        // Si cette tour est déployée en mission de sauvetage pour un Goomba coincé en hauteur :
        // Dès que le sommet de la tour arrive à portée de saut sécurisée (dropToTop <= 3.5 blocs)
        // ou si la tour risque d'égaler/dépasser le perchoir : STOP ABSOLU pour les renforts au sol !
        if (base.rescueDutyStrandedId != -1) {
            Entity rawStranded = base.level().getEntity(base.rescueDutyStrandedId);
            if (rawStranded instanceof GoombaEntity stranded && stranded.isAlive() && !stranded.isCrushed()) {
                if (climber != stranded) {
                    GoombaEntity top = base.getTowerTopGoomba();
                    double topHeadY = top.getY() + top.getBbHeight();
                    double dropToTop = stranded.getY() - topHeadY;
                    if (dropToTop <= 3.5D) {
                        return false;
                    }
                }
            }
        }

        // 1quater. Fin de combat : si des alliés sont encore perchés sur la plateforme et attendent pour redescendre,
        // les Goombas au sol ne doivent pas monter sur la tour à contre-sens !
        if (base.getTarget() == null && base.rescueDutyStrandedId == -1 && base.hasAlliesAwaitingDescentOnPlatform()) {
            if (climber != null && climber.getY() <= base.getY() + 3.0D) {
                return false;
            }
        }

        // 2. Le sommet de la tour doit être 100% installé et stabilisé
        if (!base.isTopGoombaProperlyInstalled()) {
            return false;
        }

        // 3. Un seul à la fois : aucun autre Goomba ne doit être en plein vol / saut / escalade
        GoombaEntity activeClimber = base.getIncomingJumper();
        if (activeClimber != null && activeClimber != climber) {
            return false;
        }

        // 4. Si aucun Goomba n'est en vol, seul le premier de la file a le droit de sauter.
        if (activeClimber == null) {
            GoombaEntity nextInLine = base.getNextAuthorizedClimber();
            if (nextInLine != null && nextInLine != climber) {
                return false;
            }
        }

        return true;
    }

    /**
     * Vérifie de manière absolue qu'AUCUN bloc ne se trouve au-dessus de la tour (colonne d'air 100% libre vers le ciel).
     * La pile ne peut ni s'ériger, ni appeler un Goomba coincé, ni recevoir un saut s'il y a des blocs au-dessus d'elle.
     */
    public boolean hasUnobstructedSkyAbove(double upToY) {
        GoombaEntity top = this.getTowerTopGoomba();

        double topCenterX = top.getX();
        double topCenterZ = top.getZ();
        double halfWidth = Math.max(0.18D, (top.getBbWidth() * 0.5D) - 0.08D);
        double minX = topCenterX - halfWidth;
        double maxX = topCenterX + halfWidth;
        double minZ = topCenterZ - halfWidth;
        double maxZ = topCenterZ + halfWidth;
        double startY = top.getY() + top.getBbHeight();
        double endY = startY + Math.max(1.8D, Math.min(6.0D, upToY - startY));

        // Aucun bloc solide dans la colonne au-dessus du sommet jusqu'à la hauteur requise
        AABB columnBox = new AABB(minX, startY, minZ, maxX, endY, maxZ);
        return this.level().noCollision(null, columnBox);
    }

    /**
     * Détermine si cette tour est située au bord des blocs de la falaise (au pied immédiat du perchoir).
     */
    public boolean isTowerAtCliffBase(GoombaEntity base) {
        BlockPos strandedPos = this.blockPosition();
        BlockPos basePos = base.blockPosition();
        int cliffY = strandedPos.getY();

        // Distance horizontale : la tour doit être au pied de la falaise (max 3.2 blocs)
        double horizDistSq = base.distanceToSqr(strandedPos.getX() + 0.5D, base.getY(), strandedPos.getZ() + 0.5D);
        if (horizDistSq > 10.5D) {
            return false;
        }

        // Vérifie qu'elle est "au bord des blocs" : au moins une colonne horizontale voisine possède la paroi de la falaise
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) continue;
                for (int y = Math.max(basePos.getY() + 1, cliffY - 3); y <= cliffY; y++) {
                    BlockPos check = new BlockPos(basePos.getX() + dx, y, basePos.getZ() + dz);
                    if (!this.level().getBlockState(check).getCollisionShape(this.level(), check).isEmpty()) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /**
     * Vérifie si le Goomba en hauteur se trouve VRAIMENT au bord de tomber (au bord extrême du vide)
     * dans la direction de la cible / tour :
     * - Il est debout sur un bloc solide.
     * - Devant lui (0.42 bloc dans la direction du saut), les blocs sous ses pas disparaissent (vide / chute >= 2 blocs).
     * - S'il a encore plusieurs blocs sous lui devant, il ne doit PAS sauter !
     */
    public boolean isAtBrinkOfCliffToward(Entity target) {
        if (!this.onGround()) {
            return false;
        }
        double dx = target.getX() - this.getX();
        double dz = target.getZ() - this.getZ();
        double horizLen = Math.sqrt(dx * dx + dz * dz);
        if (horizLen < 0.01D) {
            return false;
        }
        double dirX = dx / horizLen;
        double dirZ = dz / horizLen;
        return this.isAtBrinkOfCliffDirection(dirX, dirZ);
    }

    public boolean isAtBrinkOfCliffDirection(double dirX, double dirZ) {
        if (!this.onGround()) {
            return false;
        }
        double len = Math.sqrt(dirX * dirX + dirZ * dirZ);
        if (len < 0.001D) {
            return false;
        }
        double nx = dirX / len;
        double nz = dirZ / len;
        return !this.isSafeGroundColumn(this.getX() + nx * 0.45D, this.getY(), this.getZ() + nz * 0.45D, SAFE_GOOMBA_DROP_HEIGHT);
    }

    /**
     * Vérifie si un déplacement dans la direction (dirX, dirZ) mènerait directement à une chute dangereuse (falaise, ravin, vide >= maxDrop).
     * Autorise les descentes naturelles de 1 à 3 blocs (0 dégât de chute) tout en évitant les cavités mortelles et les fluides dangereux !
     */
    public boolean isDangerousDropAhead(double dirX, double dirZ, double maxDrop) {
        if (!this.onGround() || this.stackJumpTicks > 0 || this.dismountHopTicks > 0) {
            return false;
        }
        double len = Math.sqrt(dirX * dirX + dirZ * dirZ);
        if (len < 0.001D) {
            return false;
        }
        double nx = dirX / len;
        double nz = dirZ / len;
        double allowedDrop = Math.max(maxDrop, SAFE_GOOMBA_DROP_HEIGHT);

        double px1 = this.getX() + nx * 0.38D;
        double pz1 = this.getZ() + nz * 0.38D;
        if (!this.isSafeGroundColumn(px1, this.getY(), pz1, allowedDrop)) {
            return true;
        }

        double px2 = this.getX() + nx * 0.62D;
        double pz2 = this.getZ() + nz * 0.62D;
        return !this.isSafeGroundColumn(px2, this.getY(), pz2, allowedDrop + 0.75D);
    }

    /**
     * Vérifie le danger dans un axe complet de 360° autour de la tour de Goombas (rayons 0.8m à checkRadius, 16 directions radiales).
     * RÈGLE D'OR : Une tour ne doit pas se désassembler tant qu'elle n'a pas vérifié le danger dans un axe de 360° !
     * Si un précipice, un ravin, du vide, de la lave, du feu ou un sol dangereux (> 1.85m de dénivelé) est détecté dans son axe de 360°,
     * la tour refuse formellement de se désassembler afin de préserver l'intégrité de ses membres.
     *
     * @param checkRadius Rayon de vérification radiale (ex: 3.2m).
     * @param maxDrop Tolérance de dénivelé sécurisé pour un atterrissage (ex: 1.85m).
     * @return true si un danger ou un précipice est détecté dans le périmètre à 360° (interdiction de désassembler).
     */
    public boolean isTowerDangerDetectedIn360(double checkRadius, double maxDrop) {
        if (!this.onGround()) {
            return true; // En l'air ou en chute : jamais de désassemblage !
        }
        if (this.level() == null) {
            return true;
        }

        double myX = this.getX();
        double myY = this.getY();
        double myZ = this.getZ();

        // 16 directions radiales couvrant 360 degrés (tous les 22.5°)
        int angleSteps = 16;
        double[] radii = new double[]{0.8D, 1.5D, 2.3D, checkRadius};

        for (int i = 0; i < angleSteps; i++) {
            double angle = (i * 2.0D * Math.PI) / angleSteps;
            double cos = Math.cos(angle);
            double sin = Math.sin(angle);

            for (double r : radii) {
                double px = myX + cos * r;
                double pz = myZ + sin * r;
                BlockPos probeFeet = BlockPos.containing(px, myY - 0.2D, pz);

                // 1. Détection de blocs / fluides mortels (Lave, Feu, Cactus, Poudreuse, Magma, etc.)
                BlockState stateAtFeet = this.level().getBlockState(probeFeet);
                BlockState stateAbove = this.level().getBlockState(probeFeet.above());
                if (isHazardousBlockOrFluid(stateAtFeet) || isHazardousBlockOrFluid(stateAbove)) {
                    return true;
                }

                // 2. Détection de falaise / vide / chute dangereuse :
                // Sol au même niveau :
                if (!stateAtFeet.getCollisionShape(this.level(), probeFeet).isEmpty()) {
                    continue;
                }
                // Sol 1 bloc plus bas (marche normale de 1 bloc) :
                BlockPos drop1 = probeFeet.below();
                BlockState stateDrop1 = this.level().getBlockState(drop1);
                if (isHazardousBlockOrFluid(stateDrop1)) {
                    return true;
                }
                if (!stateDrop1.getCollisionShape(this.level(), drop1).isEmpty()) {
                    continue;
                }
                // Sol 2 blocs plus bas (si maxDrop >= 2.0D) :
                if (maxDrop >= 2.0D) {
                    BlockPos drop2 = drop1.below();
                    BlockState stateDrop2 = this.level().getBlockState(drop2);
                    if (isHazardousBlockOrFluid(stateDrop2)) {
                        return true;
                    }
                    if (!stateDrop2.getCollisionShape(this.level(), drop2).isEmpty()) {
                        continue;
                    }
                }

                // Aucun sol solide praticable dans la tolérance : précipice ou vide dans cet angle de 360° !
                return true;
            }
        }
        return false;
    }

    private static boolean isHazardousBlockOrFluid(BlockState state) {
        if (state == null) return false;
        if (!state.getFluidState().isEmpty() && state.getFluidState().is(net.minecraft.tags.FluidTags.LAVA)) {
            return true;
        }
        return state.is(net.minecraft.world.level.block.Blocks.LAVA)
                || state.is(net.minecraft.world.level.block.Blocks.FIRE)
                || state.is(net.minecraft.world.level.block.Blocks.SOUL_FIRE)
                || state.is(net.minecraft.world.level.block.Blocks.CAMPFIRE)
                || state.is(net.minecraft.world.level.block.Blocks.SOUL_CAMPFIRE)
                || state.is(net.minecraft.world.level.block.Blocks.CACTUS)
                || state.is(net.minecraft.world.level.block.Blocks.SWEET_BERRY_BUSH)
                || state.is(net.minecraft.world.level.block.Blocks.POWDER_SNOW)
                || state.is(net.minecraft.world.level.block.Blocks.MAGMA_BLOCK)
                || state.is(net.minecraft.world.level.block.Blocks.WITHER_ROSE);
    }

    /**
     * Saut autonome direct vers une tour (ou un Goomba allié) située en contrebas :
     * Le Goomba s'élance avec une trajectoire balistique visible soumise à la gravité de Minecraft.
     * Pas de téléportation : si les Goombas en bas attendent et ne bougent pas, il atterrit en douceur sur la tête.
     * Si la tour est perturbée, repoussée ou bouge, le Goomba rate la tour, s'écrase au sol et subit les dégâts de chute réels !
     */
    public boolean tryAutonomousJumpOntoTowerBelow() {
        return this.tryAutonomousJumpOntoTowerBelow(6.5D);
    }

    public boolean tryAutonomousJumpOntoTowerBelow(double maxDrop) {
        if (!"goomba".equalsIgnoreCase(this.getMobId())) {
            return false;
        }
        if (!this.isAlive() || this.isCrushed() || this.isPassenger() || this.isVehicle()) {
            return false;
        }

        List<GoombaEntity> towersBelow = this.level().getEntitiesOfClass(
                GoombaEntity.class,
                this.getBoundingBox().inflate(6.0D, 24.0D, 6.0D),
                e -> e != this
                        && e.isAlive()
                        && !e.isCrushed()
                        && !e.isPassenger()
                        && "goomba".equalsIgnoreCase(e.getMobId())
                        && e.getY() < this.getY()
        );

        if (towersBelow.isEmpty()) {
            return false;
        }

        GoombaEntity bestBase = null;
        GoombaEntity bestTop = null;
        double bestDistSq = Double.MAX_VALUE;

        for (GoombaEntity base : towersBelow) {
            if (returningToTower && base.getId() != assaultBaseId) continue;
            GoombaEntity topGoomba = base.getTowerTopGoomba();
            double topHeadY = topGoomba.getY() + topGoomba.getBbHeight();
            double dropToTop = this.getY() - topHeadY;

            if (dropToTop >= -1.2D && dropToTop <= maxDrop) {
                // Règle d'or : la tour doit être prête, aucun Goomba ne doit monter en même temps, et le sommet doit être bien installé !
                if (!returningToTower && !base.canClimbOntoTower(this)) {
                    continue;
                }
                // Si la base de la tour est encore en plein déplacement lointain vers le rassemblement, on attend qu'elle approche
                if (base.getDeltaMovement().horizontalDistanceSqr() > 0.08D && !base.getNavigation().isDone() && this.distanceToSqr(topGoomba.getX(), this.getY(), topGoomba.getZ()) > 9.0D) {
                    continue;
                }
                // Règle d'or : la pile doit être au bord des blocs de la falaise (au pied du perchoir) !
                if (!returningToTower && base.rescueDutyStrandedId != this.getId() && !this.isTowerAtCliffBase(base)) {
                    continue;
                }
                double horizDistSq = this.distanceToSqr(topGoomba.getX(), this.getY(), topGoomba.getZ());
                // Distance de saut maîtrisée (max ~3.5 blocs horizontalement pour garantir un atterrissage propre)
                if (horizDistSq <= 12.25D && horizDistSq < bestDistSq) {
                    bestDistSq = horizDistSq;
                    bestBase = base;
                    bestTop = topGoomba;
                }
            }
        }

        if (bestBase == null || bestTop == null) {
            return false;
        }

        double dx = bestTop.getX() - this.getX();
        double dz = bestTop.getZ() - this.getZ();
        double horizLen = Math.max(0.001D, Math.sqrt(dx * dx + dz * dz));

        float jumpYaw = (float) (Math.atan2(dz, dx) * (180.0D / Math.PI)) - 90.0F;
        this.setYRot(jumpYaw);
        this.yBodyRot = jumpYaw;
        this.yHeadRot = jumpYaw;

        this.stackingTargetId = bestBase.getId();
        this.stackAttemptCooldown = 0;

        // Calcul physique balistique :
        // Véritable saut Mario puissant et haut (impulsion verticale de 0.48, franchissant largement le rebord et culminant à +1.44 blocs),
        // suivi d'une descente parabolique ample et maîtrisée vers le sommet de la tour.
        double dropToTop = this.getY() - (bestTop.getY() + bestTop.getBbHeight());
        double effHeight = Math.max(0.1D, dropToTop + 1.44D);
        double fallTicks = Math.sqrt((2.0D * effHeight) / 0.08D);
        double totalTicks = Math.max(8.0D, 6.0D + fallTicks);

        // Vitesse horizontale requise pour atteindre la tête en tenant compte de la traînée dans l'air (0.91 par tick) :
        double dragSum = (1.0D - Math.pow(0.91D, totalTicks)) / 0.09D;
        double jumpSpeed = Math.min(0.75D, Math.max(0.30D, (horizLen * 1.15D) / Math.max(1.0D, dragSum)));

        this.stackJumpTicks = Math.max(35, (int) Math.ceil(totalTicks) + 20);
        this.setDeltaMovement((dx / horizLen) * jumpSpeed, 0.48D, (dz / horizLen) * jumpSpeed);
        this.hasImpulse = true;
        this.hurtMarked = true;

        if (this.definition != null && this.definition.sounds != null) {
            this.playConfiguredSound(this.definition.sounds.ambient, 0.85F, 1.4F);
        }
        return true;
    }

    /**
     * Recherche la position au sol idéale sous le rebord du perchoir (staging ground)
     * ayant une colonne d'air 100% dégagée vers le haut pour ériger la tour-ascenseur de sauvetage.
     */
    @Nullable
    public BlockPos findRescueStagingPosBelow() {
        BlockPos myPos = this.blockPosition();
        int myY = myPos.getY();
        int minY = Math.max(this.level().getMinBuildHeight(), myY - 24);

        // 1. Recherche directe et immédiate au pied du rebord de plateforme le plus proche
        PlatformEdge edge = this.findNearestPlatformEdge(myPos);
        if (edge != null) {
            for (int y = myY - 1; y >= minY; y--) {
                BlockPos check = new BlockPos(edge.dropPos.getX(), y, edge.dropPos.getZ());
                BlockState state = this.level().getBlockState(check);
                if (!state.getCollisionShape(this.level(), check).isEmpty()) {
                    BlockPos standPos = check.above();
                    if (myY - standPos.getY() >= SAFE_GOOMBA_DROP_HEIGHT && this.isWalkableSpace(standPos) && this.hasVerticalClearance(standPos, myY + 2)) {
                        return standPos;
                    }
                    break;
                }
            }
        }

        // 2. Scan élargi en anneaux concentriques jusqu'à 24 blocs de rayon
        BlockPos bestSpot = null;
        double bestDistSq = Double.MAX_VALUE;

        for (int r = 1; r <= 24; r++) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.abs(dx) != r && Math.abs(dz) != r) {
                        continue;
                    }
                    int colX = myPos.getX() + dx;
                    int colZ = myPos.getZ() + dz;

                    for (int y = myY - 1; y >= minY; y--) {
                        BlockPos check = new BlockPos(colX, y, colZ);
                        BlockState state = this.level().getBlockState(check);
                        if (!state.getCollisionShape(this.level(), check).isEmpty()) {
                            BlockPos standPos = check.above();
                            if (myY - standPos.getY() >= SAFE_GOOMBA_DROP_HEIGHT && this.isWalkableSpace(standPos)) {
                                if (!this.hasVerticalClearance(standPos, myY + 2)) {
                                    break;
                                }

                                boolean atCliffBorder = false;
                                for (int nx = -1; nx <= 1 && !atCliffBorder; nx++) {
                                    for (int nz = -1; nz <= 1 && !atCliffBorder; nz++) {
                                        if (nx == 0 && nz == 0) continue;
                                        for (int wy = Math.max(standPos.getY() + 1, myY - 3); wy <= myY; wy++) {
                                            BlockPos wallCheck = new BlockPos(standPos.getX() + nx, wy, standPos.getZ() + nz);
                                            if (!this.level().getBlockState(wallCheck).getCollisionShape(this.level(), wallCheck).isEmpty()) {
                                                atCliffBorder = true;
                                                break;
                                            }
                                        }
                                    }
                                }
                                if (!atCliffBorder) {
                                    break;
                                }

                                double distSq = (dx * dx) + (dz * dz);
                                if (distSq < bestDistSq) {
                                    bestDistSq = distSq;
                                    bestSpot = standPos;
                                }
                            }
                            break;
                        }
                    }
                }
            }
            if (bestSpot != null && bestDistSq <= 4.0D) {
                return bestSpot;
            }
        }
        return bestSpot;
    }

    /**
     * Vrai si ce Goomba poursuit actuellement une cible valide (joueur, villageois, golem...).
     */
    public boolean isEngagedInCombat() {
        LivingEntity currentTarget = this.getTarget();
        return currentTarget != null && this.isValidAttackTarget(currentTarget);
    }

    /**
     * Nombre de sauveteurs encore en route (pas encore empilés sur la tour-ascenseur) pour ce Goomba coincé.
     */
    private int countPendingRescueHelpers() {
        List<GoombaEntity> helpers = this.level().getEntitiesOfClass(
                GoombaEntity.class,
                this.getBoundingBox().inflate(32.0D, 24.0D, 32.0D),
                e -> e != this
                        && e.isAlive()
                        && !e.isCrushed()
                        && !e.isPassenger()
                        && e.rescueDutyStrandedId == this.getId()
                        && e.rescueDutyBaseId != e.getId()
        );
        return helpers.size();
    }

    /**
     * Affecte ce Goomba à une mission de sauvetage (rôle de base de la tour-ascenseur ou d'empileur).
     * La mission est prioritaire sur l'attaque, et se renouvelle tant que le Goomba coincé continue d'appeler à l'aide.
     */
    private void assignRescueDuty(GoombaEntity stranded, GoombaEntity base, BlockPos stagingSpot) {
        boolean newlyAssigned = this.rescueDutyStrandedId != stranded.getId();
        this.assistMode = 0;
        this.rescueDutyStrandedId = stranded.getId();
        this.rescueDutyBaseId = base.getId();
        this.rescueDutyStagingPos = stagingSpot;
        this.rescueDutyTicks = 80;
        if (base != this && this.stackingTargetId != base.getId()) {
            this.stackingTargetId = base.getId();
            this.stackAttemptCooldown = 0;
        }
        if (newlyAssigned && this.level() instanceof ServerLevel serverLevel) {
            // Petit signal visuel : ce Goomba quitte ce qu'il faisait pour aller aider son allié
            serverLevel.sendParticles(
                    ParticleTypes.HAPPY_VILLAGER,
                    this.getX(),
                    this.getY() + this.getBbHeight() + 0.2D,
                    this.getZ(),
                    2,
                    0.15D,
                    0.1D,
                    0.15D,
                    0.0D
            );
        }
    }

    /**
     * Affecte ce Goomba à l'empilement sous un allié qui veut percuter un bloc à power-up trop haut
     * (même principe que la tour d'assaut contre un joueur perché).
     */
    private void assignBlockAssistDuty(GoombaEntity requester) {
        boolean newlyAssigned = this.rescueDutyStrandedId != requester.getId();
        this.assistMode = 1;
        this.rescueDutyStrandedId = requester.getId();
        this.rescueDutyBaseId = requester.getId();
        this.rescueDutyStagingPos = null;
        this.rescueDutyTicks = 120;
        if (this.stackingTargetId != requester.getId()) {
            this.stackingTargetId = requester.getId();
            this.stackAttemptCooldown = 0;
        }
        if (newlyAssigned && this.level() instanceof ServerLevel serverLevel) {
            serverLevel.sendParticles(
                    ParticleTypes.HAPPY_VILLAGER,
                    this.getX(),
                    this.getY() + this.getBbHeight() + 0.2D,
                    this.getZ(),
                    2,
                    0.15D,
                    0.1D,
                    0.15D,
                    0.0D
            );
        }
    }

    /**
     * Annule l'appel de secours émis par ce Goomba perché (ex: lorsqu'il repère un ennemi et passe à l'attaque) :
     * démobilise immédiatement les congénères au sol qui se rassemblaient pour lui.
     */
    public void cancelRescueCalled() {
        if (this.rescueCalledBaseId != -1) {
            Entity rawBase = this.level().getEntity(this.rescueCalledBaseId);
            if (rawBase instanceof GoombaEntity base) {
                base.clearRescueDuty();
            }
            this.rescueCalledBaseId = -1;
        }
    }

    private void clearRescueDuty() {
        this.assistMode = 0;
        if (this.rescueDutyBaseId != -1 && this.stackingTargetId == this.rescueDutyBaseId && this.stackJumpTicks <= 0) {
            this.stackingTargetId = -1;
        }
        this.rescueDutyStrandedId = -1;
        this.rescueDutyBaseId = -1;
        this.rescueDutyStagingPos = null;
        this.rescueDutyTicks = 0;
    }

    /**
     * Mission de sauvetage d'un Goomba coincé en hauteur (prioritaire sur l'attaque du joueur) :
     * - La base se place au pied de la falaise et attend que la tour grandisse.
     * - Les empileurs courent vers la base et sautent dessus pour élever la tour-ascenseur.
     * La mission prend fin dès que le Goomba coincé est descendu (monté sur la tour, ou retombé au sol),
     * et chacun reprend alors son activité (le combat reprend immédiatement si un joueur était ciblé).
     *
     * @return true si la mission a consommé ce tick d'IA
     */
    private boolean tickGoombaRescueDuty() {
        if (this.rescueDutyStrandedId == -1) {
            return false;
        }
        if (this.isPassenger()) {
            // Déjà empilé dans la tour-ascenseur : son rôle est rempli
            this.clearRescueDuty();
            return false;
        }
        if (this.rescueDutyTicks > 0) {
            this.rescueDutyTicks--;
        }

        Entity rawStranded = this.level().getEntity(this.rescueDutyStrandedId);
        Entity rawBase = this.level().getEntity(this.rescueDutyBaseId);
        boolean blockAssist = this.assistMode == 1;
        if (this.rescueDutyTicks <= 0
                || !(rawStranded instanceof GoombaEntity stranded)
                || !stranded.isAlive()
                || stranded.isCrushed()
                || stranded.isPassenger()
                || (!blockAssist && stranded.stackJumpTicks <= 0 && !stranded.isStrandedAtDangerousHeight() && !stranded.isOnElevatedPlatform())
                || (blockAssist && (stranded.powerUpBlockTarget == null
                        || !stranded.hasTowerCeilingClearance(this.getBbHeight() + 0.75D)))
                || !(rawBase instanceof GoombaEntity base)
                || !base.isAlive()
                || base.isCrushed()
                || base.isPassenger()) {
            this.clearRescueDuty();
            return false;
        }

        if (base == this) {
            // Rôle de BASE : se placer au point de rassemblement au pied de la falaise et attendre
            BlockPos spot = this.rescueDutyStagingPos;
            if (spot != null) {
                double targetX = spot.getX() + 0.5D;
                double targetY = spot.getY();
                double targetZ = spot.getZ() + 0.5D;
                double distSq = this.distanceToSqr(targetX, targetY, targetZ);
                if (distSq > 0.08D) {
                    double speedMod = this.getNavigationSpeedModifier(this.getTargetWalkSpeed());
                    if (distSq <= 1.5D) {
                        // Centrage sub-bloc ultra-précis au cœur du point de rassemblement :
                        this.getMoveControl().setWantedPosition(targetX, targetY, targetZ, speedMod);
                    } else if (this.getNavigation().isDone() || this.tickCount % 8 == (Math.abs(this.getId()) % 8)) {
                        this.getNavigation().moveTo(targetX, targetY, targetZ, speedMod);
                    }
                } else {
                    this.getNavigation().stop();
                    this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
                    this.getLookControl().setLookAt(stranded, 30.0F, 30.0F);
                }
            }
            return true;
        }

        // Rôle d'EMPILEUR : rejoindre la base et sauter dessus pour agrandir la tour
        // Si la tour-base a DÉJÀ atteint une hauteur suffisante pour que le Goomba saute dessus (dropToTop <= 2.5D) :
        // Ce Goomba auxiliaire au sol est démobilisé immédiatement pour ne pas sur-élever la tour !
        if (!blockAssist) {
            GoombaEntity top = base.getTowerTopGoomba();
            double topHeadY = top.getY() + top.getBbHeight();
            if (stranded.getY() - topHeadY <= 3.5D) {
                this.clearRescueDuty();
                return false;
            }
        }

        if (this.stackingTargetId != base.getId()) {
            this.stackingTargetId = base.getId();
        }
        if (this.stackJumpTicks > 0) {
            return true;
        }
        if (!this.tickGoombaTacticalStacking(null)) {
            if (this.stackingTargetId == -1) {
                // La base n'est temporairement pas disponible (déjà en train de recevoir un allié...) : on attend à côté
                this.stackingTargetId = base.getId();
            }
            double slotAngle = (Math.abs(this.getId()) % 8) * (Math.PI / 4.0D);
            double waitX = base.getX() + Math.cos(slotAngle) * 2.2D;
            double waitZ = base.getZ() + Math.sin(slotAngle) * 2.2D;
            if (this.distanceToSqr(waitX, this.getY(), waitZ) > 0.6D) {
                if (this.getNavigation().isDone() || this.tickCount % 10 == (Math.abs(this.getId()) % 10)) {
                    double speedMod = (this.getTarget() != null || this.entityData.get(DATA_IS_CHASING))
                            ? this.getNavigationSpeedModifier(this.getTargetRunSpeed())
                            : this.getNavigationSpeedModifier(this.getTargetWalkSpeed());
                    this.getNavigation().moveTo(waitX, this.getY(), waitZ, speedMod);
                }
            } else {
                this.getNavigation().stop();
                this.getLookControl().setLookAt(stranded, 30.0F, 30.0F);
            }
        }
        return true;
    }

    /**
     * Ralliement de sauvetage : lorsqu'un Goomba est perché à une hauteur mortelle,
     * il appelle les Goombas des environs pour qu'ils forment une tour-ascenseur au pied de la falaise.
     * Dès que la tour arrive à son niveau, il saute à son sommet en toute sécurité,
     * puis la tour se désassemble proprement au sol, permettant à tous de descendre sans perdre 1 seul PV !
     */
    private void tickGoombaStrandedRescueRally() {
        // 1. Saut autonome vers la tour de secours :
        // - si la tour est déjà proche (chute courte, peu risquée) -> saut immédiat
        // - si plus aucun renfort n'est en route pour l'agrandir -> saut depuis plus haut (risqué, mais pas d'autre choix)
        int pendingHelpers = this.countPendingRescueHelpers();
        // Saut immédiat sur la tour dès qu'elle est prête
        double maxJumpDrop = (this.getTarget() != null || pendingHelpers <= 0) ? 4.5D : 3.5D;
        if (this.tryAutonomousJumpOntoTowerBelow(maxJumpDrop)) {
            return;
        }

        BlockPos stagingSpot = this.findRescueStagingPosBelow();
        if (stagingSpot != null) {
            double spotCenterX = stagingSpot.getX() + 0.5D;
            double spotCenterZ = stagingSpot.getZ() + 0.5D;
            if (this.getTarget() == null && this.getAlertState() != ALERT_QUESTION) {
                this.getLookControl().setLookAt(
                        spotCenterX,
                        stagingSpot.getY() + 1.0D,
                        spotCenterZ,
                        30.0F,
                        30.0F
                );
            } else if (this.getTarget() != null) {
                this.getLookControl().setLookAt(this.getTarget(), 45.0F, 45.0F);
            }

            // Ajustement de position sur le perchoir :
            // Si aucun ennemi n'est en vue, le Goomba coincé s'approche prudemment du rebord face au point de rassemblement
            // (sans franchir le vide) afin de réduire la distance de saut vers la tour !
            if (this.getTarget() == null && this.getAlertState() != ALERT_QUESTION) {
                double toSpotX = spotCenterX - this.getX();
                double toSpotZ = spotCenterZ - this.getZ();
                double horizDistToSpot = Math.sqrt(toSpotX * toSpotX + toSpotZ * toSpotZ);

                if (this.onGround() && horizDistToSpot > 1.2D) {
                    double stepDirX = toSpotX / horizDistToSpot;
                    double stepDirZ = toSpotZ / horizDistToSpot;
                    double probeX = this.getX() + stepDirX * 0.28D;
                    double probeZ = this.getZ() + stepDirZ * 0.28D;
                    BlockPos probeGround = BlockPos.containing(probeX, this.getY() - 0.2D, probeZ);
                    boolean canStepSafely = !this.level().getBlockState(probeGround).getCollisionShape(this.level(), probeGround).isEmpty();

                    if (canStepSafely && !this.isAtBrinkOfCliffDirection(stepDirX, stepDirZ)) {
                        // Aligne d'abord le corps sur la direction de marche (évite de glisser dans le vide en pivotant)
                        float walkYaw = (float) (Math.atan2(stepDirZ, stepDirX) * (180.0D / Math.PI)) - 90.0F;
                        this.setYRot(walkYaw);
                        this.yBodyRot = walkYaw;
                        this.yHeadRot = walkYaw;
                        // Avance prudemment pas à pas jusqu'à atteindre l'extrême bord de la falaise :
                        this.getMoveControl().setWantedPosition(
                                this.getX() + stepDirX * 0.30D,
                                this.getY(),
                                this.getZ() + stepDirZ * 0.30D,
                                this.getNavigationSpeedModifier(this.getTargetWalkSpeed())
                        );
                    } else {
                        // Arrivé au bord du vide : arrêt net, prêt à sauter
                        this.getNavigation().stop();
                        this.setZza(0.0F);
                        this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
                    }
                } else if (this.onGround()) {
                    // Déjà à proximité immédiate au-dessus du point de rassemblement : s'arrête net et attend sagement
                    this.getNavigation().stop();
                    this.setZza(0.0F);
                    this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
                    double dx = spotCenterX - this.getX();
                    double dz = spotCenterZ - this.getZ();
                    if (dx * dx + dz * dz > 0.001D) {
                        float lookYaw = (float) (Math.atan2(dz, dx) * (180.0D / Math.PI)) - 90.0F;
                        this.setYRot(lookYaw);
                        this.yBodyRot = lookYaw;
                        this.yHeadRot = lookYaw;
                    }
                }
            }
        }

        if (this.rescueRallyCooldown > 0) {
            return;
        }
        this.rescueRallyCooldown = 30;

        if (stagingSpot == null) {
            return;
        }

        List<GoombaEntity> groundAllies = this.level().getEntitiesOfClass(
                GoombaEntity.class,
                new AABB(stagingSpot).inflate(32.0D, 24.0D, 32.0D),
                e -> e != this
                        && e.isAlive()
                        && !e.isCrushed()
                        && !e.isPassenger()
                        && "goomba".equalsIgnoreCase(e.getMobId())
                        && e.getY() < this.getY() - SAFE_GOOMBA_DROP_HEIGHT
        );

        if (groundAllies.isEmpty()) {
            return;
        }

        final BlockPos spot = stagingSpot;
        final double spotX = spot.getX() + 0.5D;
        final double spotZ = spot.getZ() + 0.5D;

        // 2. Choix de la base de la tour-ascenseur (stable d'un appel à l'autre pour éviter les hésitations) :
        GoombaEntity rescueBase = null;
        if (this.rescueCalledBaseId != -1) {
            Entity rawBase = this.level().getEntity(this.rescueCalledBaseId);
            if (rawBase instanceof GoombaEntity existing
                    && groundAllies.contains(existing)
                    && existing.rescueDutyStrandedId == this.getId()) {
                rescueBase = existing;
            }
        }
        if (rescueBase == null) {
            // Préfère un Goomba calme (pas en combat), puis la tour la plus haute, puis le plus proche du point de rassemblement
            groundAllies.sort(Comparator
                    .comparing((GoombaEntity e) -> e.isEngagedInCombat())
                    .thenComparing(Comparator.comparingInt(GoombaEntity::getTowerSize).reversed())
                    .thenComparingDouble(e -> e.distanceToSqr(spotX, spot.getY(), spotZ)));
            rescueBase = groundAllies.get(0);
            this.rescueCalledBaseId = rescueBase.getId();
        }
        rescueBase.assignRescueDuty(this, rescueBase, spot);

        // 3. Nombre de Goombas nécessaires pour que le sommet de la tour arrive à moins de ~2.4 blocs du rebord :
        double dropToGround = this.getY() - spot.getY();
        double targetTowerHeight = Math.max(0.5D, dropToGround - 2.4D);
        double singleHeight = Math.max(0.75D, this.getBbHeight());
        int neededTowerSize = Math.max(1, (int) Math.ceil(targetTowerHeight / singleHeight));
        // Plafond strict : ne jamais créer une tour dont le sommet dépasse la hauteur de la falaise !
        int maxAllowedTowerSize = Math.max(1, (int) Math.floor((dropToGround - 0.8D) / singleHeight));
        neededTowerSize = Math.min(neededTowerSize, maxAllowedTowerSize);

        int helpersNeeded = Math.max(0, neededTowerSize - rescueBase.getTowerSize());

        // Les sauveteurs déjà en route comptent dans l'effectif :
        final GoombaEntity base = rescueBase;
        for (GoombaEntity ally : groundAllies) {
            if (ally != base && ally.rescueDutyStrandedId == this.getId() && !ally.isPassenger()) {
                if (helpersNeeded > 0) {
                    ally.assignRescueDuty(this, base, spot);
                    helpersNeeded--;
                } else {
                    // DÉMOBILISATION : La tour a déjà assez d'aide, ce Goomba est en surplus !
                    ally.clearRescueDuty();
                }
            }
        }

        if (helpersNeeded > 0) {
            // 4. Répartition en deux groupes :
            // - Les Goombas calmes (hors combat) viennent TOUS aider en priorité
            // - Parmi les Goombas en combat, au plus la moitié (arrondie au supérieur) quitte le combat pour aider,
            //   les autres continuent d'attaquer le joueur !
            List<GoombaEntity> calmCandidates = new java.util.ArrayList<>();
            List<GoombaEntity> combatCandidates = new java.util.ArrayList<>();
            int combatTotal = 0;
            for (GoombaEntity ally : groundAllies) {
                if (ally == base || ally.getTowerBottomGoomba() == base) {
                    continue;
                }
                boolean inCombat = ally.isEngagedInCombat();
                if (inCombat) {
                    combatTotal++;
                }
                // Un Goomba qui porte déjà une tour de combat ne peut pas s'empiler : il reste au combat
                if (ally.isVehicle() || ally.rescueDutyStrandedId != -1) {
                    continue;
                }
                if (inCombat) {
                    combatCandidates.add(ally);
                } else {
                    calmCandidates.add(ally);
                }
            }
            Comparator<GoombaEntity> byDistance = Comparator.comparingDouble(e -> e.distanceToSqr(spotX, spot.getY(), spotZ));
            calmCandidates.sort(byDistance);
            combatCandidates.sort(byDistance);

            for (GoombaEntity ally : calmCandidates) {
                if (helpersNeeded <= 0) {
                    break;
                }
                ally.assignRescueDuty(this, base, spot);
                helpersNeeded--;
            }

            int combatRecruitCap = (combatTotal + 1) / 2;
            int combatAlreadyOnDuty = 0;
            for (GoombaEntity ally : groundAllies) {
                if (ally != base && ally.rescueDutyStrandedId == this.getId() && ally.getTarget() != null) {
                    combatAlreadyOnDuty++;
                }
            }
            for (GoombaEntity ally : combatCandidates) {
                if (helpersNeeded <= 0 || combatAlreadyOnDuty >= combatRecruitCap) {
                    break;
                }
                ally.assignRescueDuty(this, base, spot);
                helpersNeeded--;
                combatAlreadyOnDuty++;
            }
        }

        if (this.definition != null && this.definition.sounds != null) {
            this.playConfiguredSound(this.definition.sounds.ambient, 0.85F, 1.45F);
        }
        if (this.level() instanceof ServerLevel serverLevel) {
            serverLevel.sendParticles(
                    ParticleTypes.HAPPY_VILLAGER,
                    this.getX(),
                    this.getY() + this.getBbHeight() + 0.2D,
                    this.getZ(),
                    3,
                    0.2D,
                    0.15D,
                    0.2D,
                    0.0D
            );
        }
    }

    /**
     * Empilement dynamique à but précis (SANS LIMITE DE HAUTEUR quand la cible est en hauteur !) :
     * Un Goomba solo ne cherche à sauter sur la tête d'un allié QUE si :
     *  - Objectif A (Hauteur) : La cible est en hauteur (au moins +1.1 bloc au-dessus des Goombas, ex: sur un bloc, un mur
     *    ou un pilier de 20 blocs de haut !) et la pile alliée n'est pas encore assez haute pour l'atteindre.
     *  - Objectif B (Mur anti-saut en meute au sol) : Au moins 2 Goombas poursuivent la cible au sol à moins de 9 blocs,
     *    et décident tactiquement (~22% de chance périodique) de former une petite tour de 2 ou 3 Goombas pour bloquer son saut.
     *  - Objectif C (Sauvetage d'un Goomba perché) : Empilement en tour-ascenseur sur ordre d'un Goomba perché en hauteur.
     */
    private boolean tickGoombaTacticalStacking(@Nullable LivingEntity target) {
        if (this.stackAttemptCooldown > 0 || this.ledgeAssaultTicks > 0) {
            return false;
        }

        // Si aucune cible de combat : mode sauvetage pacifique ou tour de vigie post-agro
        if (target == null) {
            // Seules les missions de sauvetage pacifique ou tour de vigie autorisent un empilement en temps de paix
            if (this.rescueDutyBaseId == -1 && this.postChaseLookoutTicks <= 0) {
                this.stackingTargetId = -1;
                return false;
            }
            if (this.stackingTargetId == -1) {
                return false;
            }
            if (this.isTargetedForStacking()) {
                this.stackingTargetId = -1;
                this.stackJumpTicks = 0;
                return false;
            }

            Entity rawAlly = this.level().getEntity(this.stackingTargetId);
            if (!(rawAlly instanceof GoombaEntity allyBase)
                    || !allyBase.isAlive()
                    || allyBase.isCrushed()
                    || allyBase.isPassenger()
                    || (allyBase.getTowerSize() == 1 && !allyBase.onGround())
                    || allyBase.stackJumpTicks > 0
                    || allyBase.stackingTargetId == this.getId()
                    || !allyBase.hasTowerCeilingClearance(this.getBbHeight() + 0.75D)
                    || this.distanceToSqr(allyBase.getX(), this.getY(), allyBase.getZ()) > 1024.0D) {
                this.stackingTargetId = -1;
                this.stackAttemptCooldown = 25;
                return false;
            }

            GoombaEntity topGoomba = allyBase.getTowerTopGoomba();
            double distSqToBase = this.distanceToSqr(allyBase.getX(), this.getY(), allyBase.getZ());

            GoombaEntity nextAuthorized = allyBase.getNextAuthorizedClimber();
            boolean isNext = (nextAuthorized == null || nextAuthorized == this);

            // Si ce Goomba est le prochain à monter, il se positionne tout près de la base (1.0 bloc)
            // pour bondir instantanément dès l'autorisation !
            // Sinon, il attend sur son emplacement circulaire (rayon 2.2 blocs) en respectant les hitboxes des autres
            double targetDist = isNext ? 1.0D : 2.2D;
            double slotAngle = (Math.abs(this.getId()) % 8) * (Math.PI / 4.0D);
            double waitX = allyBase.getX() + Math.cos(slotAngle) * targetDist;
            double waitZ = allyBase.getZ() + Math.sin(slotAngle) * targetDist;
            double distSqToWait = this.distanceToSqr(waitX, this.getY(), waitZ);

            if (this.onGround() && allyBase.canClimbOntoTower(this) && distSqToBase <= 16.0D) {
                this.getNavigation().stop();
                double currentTowerHeight = allyBase.getTowerTotalHeight();
                double dx = topGoomba.getX() - this.getX();
                double dz = topGoomba.getZ() - this.getZ();
                double horizLen = Math.max(0.15D, Math.sqrt(dx * dx + dz * dz));
                double vy = Math.min(1.45D, 0.70D + (Math.sqrt(currentTowerHeight) * 0.22D));
                double horizSpeed = Math.min(0.52D, Math.max(0.20D, horizLen * 0.50D));

                this.setDeltaMovement((dx / horizLen) * horizSpeed, vy, (dz / horizLen) * horizSpeed);
                this.hasImpulse = true;
                this.prepareTowerDismountFallImmunity();
                this.stackJumpTicks = Math.max(40, (int) (currentTowerHeight * 5.0D) + 30);
                if (this.definition != null && this.definition.sounds != null) {
                    this.playConfiguredSound(this.definition.sounds.ambient, 0.70F, 1.45F);
                }
                return true;
            } else {
                if (distSqToWait > 0.6D) {
                    double speedMod = this.getNavigationSpeedModifier(this.getTargetWalkSpeed());
                    this.getNavigation().moveTo(waitX, this.getY(), waitZ, speedMod);
                } else {
                    this.getNavigation().stop();
                    this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
                    this.getLookControl().setLookAt(topGoomba.getX(), topGoomba.getY() + topGoomba.getBbHeight(), topGoomba.getZ(), 30.0F, 30.0F);
                }
                return true;
            }
        }

        if (!this.isValidAttackTarget(target)) {
            return false;
        }

        double heightDiff = target.getY() - this.getY();
        boolean targetElevated = heightDiff >= 1.85D;
        // RÈGLE D'OR : La tour doit UNIQUEMENT servir de passerelle entre le sol et une plateforme en hauteur,
        // ou de moyen de descente pour un allié coincé.
        // Quand l'ennemi est à un niveau accessible (au sol ou même élévation), les Goombas ne s'empilent JAMAIS !
        if (!targetElevated) {
            this.stackingTargetId = -1;
            return false;
        }

        GoombaEntity allyBase = findSiegeBase(target);
        if (allyBase == null || allyBase == this || !allyBase.hasTowerCeilingClearance(getBbHeight() + 0.75D)) {
            stackingTargetId = -1;
            return false;
        }
        stackingTargetId = allyBase.getId();

        GoombaEntity topGoomba = allyBase.getTowerTopGoomba();
        GoombaEntity driver = allyBase.getTowerBottomGoomba();
        // Dès que ce Goomba court vers la tour pour s'empiler, il transmet l'intel de la cible au conducteur de la tour :
        if (driver.getTarget() == null || !driver.entityData.get(DATA_IS_CHASING)) {
            driver.receivePackTargetIntel(target, target.position(), target.getDeltaMovement(), this);
        }

        double distSqToBase = this.distanceToSqr(allyBase.getX(), this.getY(), allyBase.getZ());

        GoombaEntity nextAuthorized = allyBase.getNextAuthorizedClimber();
        boolean isNext = (nextAuthorized == null || nextAuthorized == this);

        // Si ce Goomba est le prochain à monter, il se positionne tout près de la base (1.0 bloc)
        // pour bondir instantanément dès l'autorisation !
        // Sinon, il attend sur son emplacement circulaire (rayon 2.2 blocs) en respectant les hitboxes des autres
        double targetDist = isNext ? 1.0D : 2.2D;
        double slotAngle = (Math.abs(this.getId()) % 8) * (Math.PI / 4.0D);
        double waitX = allyBase.getX() + Math.cos(slotAngle) * targetDist;
        double waitZ = allyBase.getZ() + Math.sin(slotAngle) * targetDist;
        double distSqToWait = this.distanceToSqr(waitX, this.getY(), waitZ);

        if (this.onGround() && allyBase.canClimbOntoTower(this) && distSqToBase <= 16.0D) {
            // Saut d'empilement (avec ascension ultra-rapide adaptée le long de la colonne)
            this.getNavigation().stop();
            double currentTowerHeight = allyBase.getTowerTotalHeight();
            double dx = topGoomba.getX() - this.getX();
            double dz = topGoomba.getZ() - this.getZ();
            double horizLen = Math.max(0.15D, Math.sqrt(dx * dx + dz * dz));
            double vy = Math.min(1.45D, 0.70D + (Math.sqrt(currentTowerHeight) * 0.22D));
            double horizSpeed = Math.min(0.52D, Math.max(0.20D, horizLen * 0.50D));

            this.setDeltaMovement((dx / horizLen) * horizSpeed, vy, (dz / horizLen) * horizSpeed);
            this.hasImpulse = true;
            this.prepareTowerDismountFallImmunity();
            this.stackJumpTicks = Math.max(40, (int) (currentTowerHeight * 5.0D) + 30);
            if (this.definition != null && this.definition.sounds != null) {
                this.playConfiguredSound(this.definition.sounds.ambient, 0.70F, 1.45F);
            }
            return true;
        } else {
            if (distSqToWait > 0.6D) {
                double speedMod = (this.getTarget() != null || this.entityData.get(DATA_IS_CHASING))
                        ? this.getNavigationSpeedModifier(this.getTargetRunSpeed())
                        : this.getNavigationSpeedModifier(this.getTargetWalkSpeed());
                this.getNavigation().moveTo(waitX, this.getY(), waitZ, speedMod);
            } else {
                this.getNavigation().stop();
                this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
                this.getLookControl().setLookAt(topGoomba.getX(), topGoomba.getY() + topGoomba.getBbHeight(), topGoomba.getZ(), 30.0F, 30.0F);
            }
            return true;
        }
    }

    /**
     * IA de poursuite optimisée en solo ou en meute :
     * - Si ce Goomba est en assaut direct sur perchoir ou est sur la même plateforme que sa cible :
     *   il charge TOUT DROIT sur la cible avec guidage MoveControl fluide sans micro-bégaiement de pathfinding !
     * - Si la cible est perchée en hauteur (heightDiff >= 1.85D, au moins 2 blocs) : navigue vers le sol
     *   au pied du perchoir (staging ground).
     * - Anticipe le déplacement de la cible au sol et encercle en tenaille.
     * - Saut de déblocage automatique en cas d'obstacle / blocage horizontal.
     */
    private void moveGoombaNavigationTo(double targetX, double targetY, double targetZ, double speed) {
        var followAttr = this.getAttribute(Attributes.FOLLOW_RANGE);
        if (followAttr != null && followAttr.getBaseValue() < 64.0D) {
            followAttr.setBaseValue(64.0D);
        }
        if (!this.getNavigation().moveTo(targetX, targetY, targetZ, speed)) {
            double dx = targetX - this.getX();
            double dz = targetZ - this.getZ();
            double horizDist = Math.sqrt(dx * dx + dz * dz);
            if (horizDist > 12.0D) {
                double stepX = this.getX() + (dx / horizDist) * 12.0D;
                double stepZ = this.getZ() + (dz / horizDist) * 12.0D;
                this.getNavigation().moveTo(stepX, this.getY(), stepZ, speed);
            }
        }
    }

    /**
     * Contourne une cavité ou une chute dangereuse devant le Goomba en validant la sécurité du nœud A* courant
     * puis, si celui-ci frôle un coin de cavité, glisse le long de l'axe sûr / direction tangente.
     */
    private void steerAroundDropToward(double targetX, double targetY, double targetZ, double speedMod, double toX, double toZ) {
        if (!this.getNavigation().isInProgress() || this.getNavigation().isDone() || this.tickCount % 30 == 0) {
            this.moveGoombaNavigationTo(targetX, targetY, targetZ, speedMod);
        }

        double nodeDx = 0.0D;
        double nodeDz = 0.0D;
        boolean hasNodeDir = false;

        net.minecraft.world.level.pathfinder.Path path = this.getNavigation().getPath();
        if (path != null && !this.getNavigation().isDone()) {
            Vec3 nextPos = path.getNextEntityPos(this);
            if (this.distanceToSqr(nextPos.x, this.getY(), nextPos.z) < 0.30D
                    && path.getNextNodeIndex() + 1 < path.getNodeCount()) {
                path.advance();
                nextPos = path.getNextEntityPos(this);
            }
            nodeDx = nextPos.x - this.getX();
            nodeDz = nextPos.z - this.getZ();
            hasNodeDir = (nodeDx * nodeDx + nodeDz * nodeDz) > 0.001D;
            if (hasNodeDir && !this.isDangerousDropAhead(nodeDx, nodeDz, SAFE_GOOMBA_DROP_HEIGHT)) {
                this.getMoveControl().setWantedPosition(nextPos.x, nextPos.y, nextPos.z, speedMod);
                return;
            }
        }

        double safeX = 0.0D;
        double safeZ = 0.0D;
        boolean foundSafe = false;

        if (hasNodeDir) {
            double[][] orthCandidates = Math.abs(nodeDx) >= Math.abs(nodeDz)
                    ? new double[][]{{Math.signum(nodeDx), 0.0D}, {0.0D, Math.signum(nodeDz)}}
                    : new double[][]{{0.0D, Math.signum(nodeDz)}, {Math.signum(nodeDx), 0.0D}};
            for (double[] cand : orthCandidates) {
                if ((cand[0] != 0.0D || cand[1] != 0.0D)
                        && !this.isDangerousDropAhead(cand[0], cand[1], SAFE_GOOMBA_DROP_HEIGHT)) {
                    safeX = cand[0];
                    safeZ = cand[1];
                    foundSafe = true;
                    break;
                }
            }
        }

        if (!foundSafe) {
            double wantX = hasNodeDir ? nodeDx : toX;
            double wantZ = hasNodeDir ? nodeDz : toZ;
            if ((wantX * wantX + wantZ * wantZ) < 1.0E-6D) {
                this.getNavigation().stop();
                return;
            }
            double baseAngle = Math.atan2(wantZ, wantX);
            for (double deg : new double[]{35.0D, -35.0D, 65.0D, -65.0D, 90.0D, -90.0D, 120.0D, -120.0D, 150.0D, -150.0D}) {
                double angle = baseAngle + Math.toRadians(deg);
                double dirX = Math.cos(angle);
                double dirZ = Math.sin(angle);
                if (!this.isDangerousDropAhead(dirX, dirZ, SAFE_GOOMBA_DROP_HEIGHT)) {
                    safeX = dirX;
                    safeZ = dirZ;
                    foundSafe = true;
                    break;
                }
            }
        }

        if (foundSafe) {
            this.getMoveControl().setWantedPosition(
                    this.getX() + safeX * 1.8D,
                    this.getY(),
                    this.getZ() + safeZ * 1.8D,
                    speedMod
            );
            float moveYaw = (float) (Math.atan2(safeZ, safeX) * (180.0D / Math.PI)) - 90.0F;
            this.setYRot(moveYaw);
            this.yBodyRot = moveYaw;
            this.yHeadRot = moveYaw;
            if (this.onGround()) {
                this.setDeltaMovement(safeX * 0.14D, this.getDeltaMovement().y, safeZ * 0.14D);
            }
            return;
        }

        this.getNavigation().stop();
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
    }

    private void tickGoombaTacticalPursuit(LivingEntity target) {
        Vec3 curVel = this.getDeltaMovement();
        if (this.horizontalCollision && this.onGround() && curVel.horizontalDistanceSqr() > 0.001D) {
            if (!this.isDangerousDropAhead(curVel.x, curVel.z, SAFE_GOOMBA_DROP_HEIGHT)) {
                this.jumpFromGround();
            }
        }

        double baseRun = this.getTargetRunSpeed();
        if ("blue_mushroom".equalsIgnoreCase(this.getMobPowerUp())) {
            baseRun *= 1.25D;
        }
        double runSpeed = this.getNavigationSpeedModifier(baseRun);
        double walkSpeed = this.getNavigationSpeedModifier(this.getTargetWalkSpeed());
        double heightDiff = target.getY() - this.getY();
        double dist = this.distanceTo(target);

        // Si la cible est en contrebas (>= 3.25 blocs plus bas) : contournement prudent par pathfinding,
        // jamais de chute suicidaire tout droit dans le vide !
        if (heightDiff <= -SAFE_GOOMBA_DROP_HEIGHT) {
            this.ledgeAssaultTicks = 0;
            double toX = target.getX() - this.getX();
            double toZ = target.getZ() - this.getZ();
            if (this.isDangerousDropAhead(toX, toZ, SAFE_GOOMBA_DROP_HEIGHT) || this.isAtBrinkOfCliffToward(target)) {
                this.steerAroundDropToward(target.getX(), target.getY(), target.getZ(), walkSpeed, toX, toZ);
                return;
            }
            if (this.getNavigation().isDone() || this.tickCount % 10 == (Math.abs(this.getId()) % 10)) {
                this.moveGoombaNavigationTo(target.getX(), target.getY(), target.getZ(), walkSpeed);
            }
            this.getLookControl().setLookAt(target, 45.0F, 45.0F);
            return;
        }

        // 1. Assaut direct sur le perchoir ou cible à une hauteur accessible (-3.25 à +1.85 blocs) :
        // Autorise la descente des marches de 1 à 3 blocs et contourne les cavités profondes !
        if (this.ledgeAssaultTicks > 0 || (heightDiff > -SAFE_GOOMBA_DROP_HEIGHT && heightDiff < 1.85D)) {
            double toX = target.getX() - this.getX();
            double toZ = target.getZ() - this.getZ();
            if (this.isDangerousDropAhead(toX, toZ, SAFE_GOOMBA_DROP_HEIGHT) || this.isAtBrinkOfCliffToward(target)) {
                this.steerAroundDropToward(target.getX(), target.getY(), target.getZ(), runSpeed, toX, toZ);
                return;
            }

            this.getLookControl().setLookAt(target, 45.0F, 45.0F);
            if (dist <= 2.4D && Math.abs(heightDiff) <= 1.25D) {
                this.getNavigation().stop();
                this.getMoveControl().setWantedPosition(target.getX(), target.getY(), target.getZ(), runSpeed * 1.15D);
                if (dist <= 2.2D && this.onGround() && !this.isDangerousDropAhead(toX, toZ, SAFE_GOOMBA_DROP_HEIGHT)) {
                    double hLen = Math.sqrt(toX * toX + toZ * toZ);
                    if (hLen > 0.05D) {
                        double push = Math.min(0.28D, 0.22D * baseRun / 3.0D);
                        this.setDeltaMovement((toX / hLen) * push, this.getDeltaMovement().y, (toZ / hLen) * push);
                    }
                }
            } else if (this.getNavigation().isDone() || this.tickCount % 6 == (Math.abs(this.getId()) % 6)) {
                this.moveGoombaNavigationTo(target.getX(), target.getY(), target.getZ(), runSpeed);
            }
            return;
        }

        if (this.tickCount % 4 != (Math.abs(this.getId()) % 4)) {
            return;
        }

        // 2. Cible perchée en hauteur (au moins 2 blocs plus haut) : rassemblement au pied du perchoir
        if (heightDiff >= 1.85D) {
            BlockPos stagingPos;
            if (this.cachedStagingPos != null
                    && this.cachedStagingTargetId == target.getId()
                    && (this.tickCount - this.cachedStagingTick) < 10) {
                stagingPos = this.cachedStagingPos;
            } else {
                stagingPos = this.findGroundStagingPos(target);
                this.cachedStagingPos = stagingPos;
                this.cachedStagingTargetId = target.getId();
                this.cachedStagingTick = this.tickCount;
            }
            double stagingX = stagingPos.getX() + 0.5D;
            double stagingY = stagingPos.getY();
            double stagingZ = stagingPos.getZ() + 0.5D;
            double distSqToStaging = this.distanceToSqr(stagingX, this.getY(), stagingZ);

            if (distSqToStaging > 0.6D) {
                if (this.getNavigation().isDone() || this.tickCount % 12 == (Math.abs(this.getId()) % 12)) {
                    this.moveGoombaNavigationTo(stagingX, stagingY, stagingZ, runSpeed);
                }
            } else {
                this.getNavigation().stop();
                this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
                // Si la tour porte déjà des Goombas, on la verrouille au centre exact du staging pos pour garantir une colonne parfaitement verticale
                if (this.isVehicle() && distSqToStaging > 0.02D) {
                    this.setPos(stagingX, this.getY(), stagingZ);
                }
                double dx = target.getX() - this.getX();
                double dz = target.getZ() - this.getZ();
                float lookYaw = (float) (Math.atan2(dz, dx) * (180.0D / Math.PI)) - 90.0F;
                this.setYRot(lookYaw);
                this.yBodyRot = lookYaw;
                this.yHeadRot = lookYaw;
            }
            return;
        }

        // 3. Poursuite au sol (cible au loin)
        double toGroundX = target.getX() - this.getX();
        double toGroundZ = target.getZ() - this.getZ();
        if (this.isDangerousDropAhead(toGroundX, toGroundZ, SAFE_GOOMBA_DROP_HEIGHT)) {
            this.steerAroundDropToward(target.getX(), target.getY(), target.getZ(), runSpeed, toGroundX, toGroundZ);
            return;
        }

        if (dist <= 6.0D) {
            this.getMoveControl().setWantedPosition(target.getX(), target.getY(), target.getZ(), runSpeed);
            this.getLookControl().setLookAt(target, 45.0F, 45.0F);
            return;
        }

        // Prédiction du déplacement de la cible (utilise aussi les messages envoyés par les Goombas vigies en haut de la tour et les renseignements de meute !)
        Vec3 targetBasePos;
        Vec3 targetVel;
        if (this.hasLineOfSight(target)) {
            targetBasePos = target.position();
            targetVel = target.getDeltaMovement();
        } else if (this.towerObserverSightTicks > 0 && this.lastObserverTargetPos != null) {
            targetBasePos = this.lastObserverTargetPos;
            targetVel = this.lastObserverTargetVel != null ? this.lastObserverTargetVel : Vec3.ZERO;
        } else if (this.packIntelTicks > 0 && this.packIntelTargetPos != null) {
            targetBasePos = this.packIntelTargetPos;
            targetVel = this.packIntelTargetVel != null ? this.packIntelTargetVel : Vec3.ZERO;
        } else {
            targetBasePos = target.position();
            targetVel = target.getDeltaMovement();
        }
        double leadFactor = Math.min(8.0D, dist * 0.55D);
        double interceptX = targetBasePos.x + targetVel.x * leadFactor;
        double interceptZ = targetBasePos.z + targetVel.z * leadFactor;

        // Répartition en tenaille (flanking) uniquement avec les alliés au même niveau
        List<GoombaEntity> attackers = this.level().getEntitiesOfClass(
                GoombaEntity.class,
                target.getBoundingBox().inflate(12.0D),
                e -> e.isAlive()
                        && !e.isCrushed()
                        && !e.isPassenger()
                        && "goomba".equalsIgnoreCase(e.getMobId())
                        && e.getTarget() == target
                        && Math.abs(e.getY() - this.getY()) <= 1.5D
        );

        if (attackers.size() > 1) {
            attackers.sort(Comparator.comparingInt(Entity::getId));
            int myIndex = attackers.indexOf(this);
            if (myIndex >= 0) {
                double baseAngle = Math.atan2(this.getZ() - target.getZ(), this.getX() - target.getX());
                double spreadOffset = ((myIndex - (attackers.size() - 1) * 0.5D) / attackers.size()) * (Math.PI * 0.65D);
                double flankRadius = Math.min(2.2D, dist * 0.32D);
                interceptX += Math.cos(baseAngle + spreadOffset) * flankRadius;
                interceptZ += Math.sin(baseAngle + spreadOffset) * flankRadius;
            }
        }

        BlockPos checkGround = BlockPos.containing(interceptX, targetBasePos.y - 0.5D, interceptZ);
        if (this.level().getBlockState(checkGround).isAir()) {
            this.moveGoombaNavigationTo(targetBasePos.x, targetBasePos.y, targetBasePos.z, runSpeed);
        } else {
            this.moveGoombaNavigationTo(interceptX, targetBasePos.y, interceptZ, runSpeed);
        }
    }

    @Override
    public void travel(Vec3 travelVector) {
        if (!this.level().isClientSide() && "goomba".equalsIgnoreCase(this.getMobId())
                && this.onGround() && !this.isPassenger()
                && this.stackJumpTicks <= 0 && this.dismountHopTicks <= 0) {
            Vec3 vel = this.getDeltaMovement();
            double headingRad = Math.toRadians(this.getYRot());
            double moveDirX = Math.cos(headingRad) * travelVector.x - Math.sin(headingRad) * travelVector.z;
            double moveDirZ = Math.sin(headingRad) * travelVector.x + Math.cos(headingRad) * travelVector.z;

            boolean dangerousVel = vel.horizontalDistanceSqr() > 0.0001D
                    && this.isDangerousDropAhead(vel.x, vel.z, SAFE_GOOMBA_DROP_HEIGHT);
            boolean dangerousInput = (moveDirX * moveDirX + moveDirZ * moveDirZ) > 0.0001D
                    && this.isDangerousDropAhead(moveDirX, moveDirZ, SAFE_GOOMBA_DROP_HEIGHT);
            if (dangerousVel || dangerousInput) {
                if (this.getTarget() != null) {
                    if (Math.abs(vel.x) > 0.001D && !this.isDangerousDropAhead(vel.x, 0.0D, SAFE_GOOMBA_DROP_HEIGHT)) {
                        this.setDeltaMovement(vel.x, vel.y, 0.0D);
                        super.travel(new Vec3(0.0D, travelVector.y, 0.0D));
                        return;
                    }
                    if (Math.abs(vel.z) > 0.001D && !this.isDangerousDropAhead(0.0D, vel.z, SAFE_GOOMBA_DROP_HEIGHT)) {
                        this.setDeltaMovement(0.0D, vel.y, vel.z);
                        super.travel(new Vec3(0.0D, travelVector.y, 0.0D));
                        return;
                    }
                }
                this.setDeltaMovement(0.0D, vel.y, 0.0D);
                if (this.getTarget() == null) {
                    this.getNavigation().stop();
                    float newYaw = this.getYRot() + 145.0F;
                    this.setYRot(newYaw);
                    this.yBodyRot = newYaw;
                    this.yHeadRot = newYaw;
                }
                super.travel(new Vec3(0.0D, travelVector.y, 0.0D));
                return;
            }
        }
        super.travel(travelVector);
    }

    /**
     * Organisation stricte et vivante du regard du Goomba :
     * 1. PRIORITÉ ABSOLUE : S'il voit ou poursuit une cible (combat, poursuite, alerte '?' ou '!'),
     *    TOUS les Goombas (au sol, dans la tour, conducteur et passagers) la fixent INTISSIBLEMENT !
     *    (Seule micro-exception : les ~6-10 ticks où un Goomba saute physiquement en l'air 'stackJumpTicks > 0'
     *    pour atterrir sur la tête d'un allié).
     * 2. En patrouille calme (aucune cible repérée) :
     *    - S'ils viennent de s'empiler, ils s'échangent un très bref coup d'œil vertical ('towerGlanceTicks').
     *    - S'il court pour former une tour avec un allié ('stackingTargetId'), il regarde cet allié.
     *    - S'il y a un power-up ou un bloc ?, il l'inspecte.
     *    - Sinon, il regarde n'importe où (gaze wandering vivant et naturel géré côté client).
     */
    private void updateObservedPlayer() {
        if (this.level().isClientSide() || !"goomba".equalsIgnoreCase(this.getMobId())) {
            return;
        }

        // Dans une tour de Goombas, tous les membres de la tour regardent au même endroit que la base !
        if (this.isInGoombaTower()) {
            GoombaEntity bottomGoomba = this.getTowerBottomGoomba();
            if (this != bottomGoomba) {
                this.entityData.set(DATA_OBSERVED_PLAYER_ID, bottomGoomba.getObservedEntityId());
                this.entityData.set(DATA_OBSERVED_BLOCK_POS, bottomGoomba.getObservedBlockPos());
                return;
            }
        }

        int currentObservedEntity = -1;
        BlockPos currentObservedBlock = BlockPos.ZERO;

        // PRIORITÉ 1 : Détection d'une cible repérée (combat, poursuite, suspicion ou proximité visuelle)
        LivingEntity spottedTarget = null;

        // A. Cible directe de combat ou cible de la tour (si passager ou conducteur)
        LivingEntity activeCombatTarget = this.getTarget();
        if (activeCombatTarget == null && this.isInGoombaTower()) {
            activeCombatTarget = this.getTowerBottomGoomba().getTarget();
        }
        if (this.isValidAttackTarget(activeCombatTarget)) {
            spottedTarget = activeCombatTarget;
        }
        // B. Alerte active '?' ou '!' (soit locale, soit partagée par la tour unifiée)
        else {
            int suspectId = this.suspiciousTargetId;
            int alertState = this.getAlertState();
            if (this.isInGoombaTower()) {
                GoombaEntity bottomGoomba = this.getTowerBottomGoomba();
                if (alertState == ALERT_NONE) {
                    alertState = bottomGoomba.getAlertState();
                }
                if (suspectId == -1) {
                    suspectId = bottomGoomba.suspiciousTargetId;
                }
            }
            if (alertState != ALERT_NONE && suspectId != -1) {
                Entity suspect = this.level().getEntity(suspectId);
                if (suspect instanceof LivingEntity living && this.isValidAttackTarget(living)) {
                    spottedTarget = living;
                }
            }
        }

        // C. Cible à portée de vue directe / proximité immédiate pour ce Goomba
        if (spottedTarget == null) {
            List<LivingEntity> nearbyTargets = this.level().getEntitiesOfClass(
                    LivingEntity.class,
                    this.getBoundingBox().inflate(18.0D, 12.0D, 18.0D),
                    e -> this.isValidAttackTarget(e) && this.distanceToSqr(e) <= 324.0D
            );
            if (!nearbyTargets.isEmpty()) {
                LivingEntity candidate = this.nearestEntity(nearbyTargets);
                if (this.hasLineOfSight(candidate) && (this.entityData.get(DATA_IS_CHASING) || this.distanceToSqr(candidate) <= 64.0D)) {
                    spottedTarget = candidate;
                }
            }
        }

        // --- ARBITRAGE DU REGARD ---
        if (this.stackJumpTicks > 0 && this.stackingTargetId != -1) {
            // Seule micro-parenthèse : pendant les ~6-10 ticks où le Goomba saute physiquement dans les airs,
            // il regarde vers la tête de son allié pour atterrir avec précision sur son sommet !
            int targetId = this.stackingTargetId;
            Entity rawAlly = this.level().getEntity(targetId);
            if (rawAlly instanceof GoombaEntity ally && ally.isAlive()) {
                currentObservedEntity = ally.getTowerTopGoomba().getId();
            } else {
                currentObservedEntity = targetId;
            }
        } else if (spottedTarget != null) {
            // UNE CIBLE EST REPÉRÉE : TOUS LES YEUX SONT RIVÉS SUR ELLE SANS SE DÉTOURNER !
            // Élimine immédiatement tout regard résiduel entre Goombas
            currentObservedEntity = spottedTarget.getId();
            this.towerGlanceTicks = 0;
            this.towerGlanceTargetId = -1;
            this.ambientGazeTargetId = -1;
            this.ambientGazeBlock = null;
            this.ambientGazeTicks = 0;
        } else if (this.towerGlanceTicks > 0 && this.towerGlanceTargetId != -1) {
            // Patrouille calme (aucun joueur repéré) : très bref regard vertical mutuel au moment de l'empilement
            this.towerGlanceTicks--;
            Entity glanceTarget = this.level().getEntity(this.towerGlanceTargetId);
            if (glanceTarget != null && glanceTarget.isAlive()) {
                currentObservedEntity = this.towerGlanceTargetId;
            } else {
                this.towerGlanceTicks = 0;
                this.towerGlanceTargetId = -1;
            }
        } else if (this.stackingTargetId != -1) {
            // Patrouille calme (aucun joueur repéré) : court vers un allié pour s'empiler
            int targetId = this.stackingTargetId;
            Entity rawAlly = this.level().getEntity(targetId);
            if (rawAlly instanceof GoombaEntity ally && ally.isAlive()) {
                currentObservedEntity = ally.getTowerTopGoomba().getId();
            } else {
                currentObservedEntity = targetId;
            }
        } else if (this.powerUpItemTargetId != -1) {
            // Patrouille calme : inspecte un power-up tombé au sol
            Entity item = this.level().getEntity(this.powerUpItemTargetId);
            if (item != null && item.isAlive()) {
                currentObservedEntity = this.powerUpItemTargetId;
            } else {
                this.powerUpItemTargetId = -1;
            }
        } else if (this.powerUpBlockTarget != null) {
            // Patrouille calme : inspecte un bloc ? ou de briques
            currentObservedBlock = this.powerUpBlockTarget;
        }
        // Sinon : currentObservedEntity reste -1, et le client active le regard errant naturel et vivant.

        if (this.entityData.get(DATA_OBSERVED_PLAYER_ID) != currentObservedEntity) {
            this.entityData.set(DATA_OBSERVED_PLAYER_ID, currentObservedEntity);
        }
        if (!this.entityData.get(DATA_OBSERVED_BLOCK_POS).equals(currentObservedBlock)) {
            this.entityData.set(DATA_OBSERVED_BLOCK_POS, currentObservedBlock);
        }
    }

    public @Nullable BlockPos findNearbyInterestingBlock(double radius) {
        BlockPos origin = this.blockPosition();
        int r = (int) Math.ceil(radius);
        for (int dx = -r; dx <= r; dx += 2) {
            for (int dz = -r; dz <= r; dz += 2) {
                for (int dy = -1; dy <= 2; dy++) {
                    BlockPos check = origin.offset(dx, dy, dz);
                    BlockState state = this.level().getBlockState(check);
                    if (state.getBlock() instanceof QuestionBlock
                            || state.getBlock() instanceof MarioBrickBlock
                            || state.getBlock() instanceof net.mario.mario_overworld.block.PowBlock) {
                        return check;
                    }
                }
            }
        }
        return null;
    }

    public @Nullable ItemEntity findNearbyInterestingItem(double radius) {
        List<ItemEntity> items = this.level().getEntitiesOfClass(
                ItemEntity.class,
                this.getBoundingBox().inflate(radius, 4.0D, radius),
                e -> e.isAlive() && !e.getItem().isEmpty()
        );
        return items.isEmpty() ? null : items.get(0);
    }
}
