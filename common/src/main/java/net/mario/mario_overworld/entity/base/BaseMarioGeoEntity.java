package net.mario.mario_overworld.entity.base;

import net.mario.mario_overworld.util.MarioFreezeManager;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.level.Level;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.core.object.PlayState;
import software.bernie.geckolib.util.GeckoLibUtil;

/**
 * Classe de base pour les créatures 3D Blockbench propulsées par GeckoLib 4.
 * Conventions d'animations Blockbench reconnues automatiquement :
 * - "idle"       : Animation en boucle à l'arrêt
 * - "walk"       : Animation en boucle en déplacement
 * - "attack"     : Animation ponctuelle d'attaque
 * - "stomp"      : Animation ponctuelle d'écrasement
 * - "shy"        : Animation en boucle quand un Boo se cache les yeux
 * - "shell"      : Animation en boucle quand un Koopa est rentré dans sa carapace
 * - "shell_spin" : Animation en boucle quand la carapace tourne à toute vitesse
 */
public abstract class BaseMarioGeoEntity extends PathfinderMob implements GeoEntity {
    public static final String MOVEMENT_CONTROLLER = "movement";
    public static final String QUIRK_CONTROLLER = "quirk";
    public static final String ACTION_CONTROLLER = "action";

    protected static final RawAnimation IDLE_ANIM = RawAnimation.begin().thenLoop("idle");
    protected static final RawAnimation WALK_ANIM = RawAnimation.begin().thenLoop("walk");
    protected static final RawAnimation RUN_ANIM = RawAnimation.begin().thenLoop("run");
    protected static final RawAnimation SHY_ANIM = RawAnimation.begin().thenLoop("shy");
    protected static final RawAnimation SHELL_ANIM = RawAnimation.begin().thenLoop("shell");
    protected static final RawAnimation SHELL_SPIN_ANIM = RawAnimation.begin().thenLoop("shell_spin");

    protected static final RawAnimation ATTACK_ANIM = RawAnimation.begin().thenPlay("attack");
    protected static final RawAnimation STOMP_ANIM = RawAnimation.begin().thenPlayAndHold("stomp");
    protected static final RawAnimation CRUSHED_ANIM = RawAnimation.begin().thenPlayAndHold("crushed");
    protected static final RawAnimation SURPRISED_ANIM = RawAnimation.begin().thenPlay("surprised");
    protected static final RawAnimation QUIRK_ANIM = RawAnimation.begin().thenPlay("quirk");

    private static final EntityDataAccessor<Boolean> DATA_MOVING =
            SynchedEntityData.defineId(BaseMarioGeoEntity.class, EntityDataSerializers.BOOLEAN);
    private int serverMoveGraceTicks = 0;

    private final AnimatableInstanceCache geoCache = GeckoLibUtil.createInstanceCache(this);

    protected BaseMarioGeoEntity(EntityType<? extends PathfinderMob> entityType, Level level) {
        super(entityType, level);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        this.entityData.define(DATA_MOVING, false);
    }

    @Override
    public void tick() {
        super.tick();
        if (!this.level().isClientSide()) {
            double dx = this.getX() - this.xo;
            double dz = this.getZ() - this.zo;
            double movedSq = dx * dx + dz * dz;
            double velSq = this.getDeltaMovement().horizontalDistanceSqr();
            boolean activelyMoving = !this.isPassenger()
                    && !this.suppressMovingAnimation()
                    && (movedSq > 0.00003D || velSq > 0.00004D || (!this.getNavigation().isDone() && velSq > 0.000008D));
            if (this.suppressMovingAnimation()) {
                this.serverMoveGraceTicks = 0;
            } else if (activelyMoving) {
                this.serverMoveGraceTicks = 3;
            } else if (this.serverMoveGraceTicks > 0) {
                this.serverMoveGraceTicks--;
            }
            boolean shouldSyncMoving = this.serverMoveGraceTicks > 0;
            if (this.entityData.get(DATA_MOVING) != shouldSyncMoving) {
                this.entityData.set(DATA_MOVING, shouldSyncMoving);
            }
        }
    }

    protected boolean suppressMovingAnimation() {
        return false;
    }

    public boolean isActuallyMoving(AnimationState<BaseMarioGeoEntity> state) {
        if (this.isPassenger()) {
            return false;
        }
        if (this.entityData.get(DATA_MOVING) || state.isMoving()) {
            return true;
        }
        double dx = this.getX() - this.xo;
        double dz = this.getZ() - this.zo;
        return (dx * dx + dz * dz) > 0.00003D || this.walkAnimation.speed() > 0.015F;
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, MOVEMENT_CONTROLLER, 4, this::predicateMovement));

        // Contrôleur superposé à "idle" permettant de jouer "quirk" (regard gauche/droite + clignement des paupières)
        // par-dessus l'animation "idle" (lors d'un "?" ou de manière spontanée hors contexte).
        controllers.add(new AnimationController<>(this, QUIRK_CONTROLLER, 3, this::predicateQuirk)
                .receiveTriggeredAnimations()
                .triggerableAnim("quirk", QUIRK_ANIM));

        controllers.add(new AnimationController<>(this, ACTION_CONTROLLER, 2, state -> {
                    if (MarioFreezeManager.isFrozen(this)) {
                        state.getController().setAnimationSpeed(0.0D);
                        return PlayState.CONTINUE;
                    }
                    state.getController().setAnimationSpeed(1.0D);
                    return state.getController().isPlayingTriggeredAnimation() ? PlayState.CONTINUE : PlayState.STOP;
                })
                .receiveTriggeredAnimations()
                .triggerableAnim("attack", ATTACK_ANIM)
                .triggerableAnim("stomp", STOMP_ANIM)
                .triggerableAnim("crushed", CRUSHED_ANIM)
                .triggerableAnim("surprised", SURPRISED_ANIM));
    }

    protected PlayState predicateMovement(AnimationState<BaseMarioGeoEntity> state) {
        if (MarioFreezeManager.isFrozen(this)) {
            state.getController().setAnimationSpeed(0.0D);
            return PlayState.CONTINUE;
        }
        state.getController().setAnimationSpeed(1.0D);
        if (this.isActuallyMoving(state)) {
            return state.setAndContinue(WALK_ANIM);
        }
        return state.setAndContinue(IDLE_ANIM);
    }

    protected PlayState predicateQuirk(AnimationState<BaseMarioGeoEntity> state) {
        if (MarioFreezeManager.isFrozen(this)) {
            state.getController().setAnimationSpeed(0.0D);
            return PlayState.CONTINUE;
        }
        state.getController().setAnimationSpeed(1.0D);
        return PlayState.STOP;
    }

    public void playActionAnim(String animName) {
        if (!this.level().isClientSide()) {
            this.triggerAnim(ACTION_CONTROLLER, animName);
        }
    }

    public void playQuirkAnim() {
        if (!this.level().isClientSide()) {
            this.triggerAnim(QUIRK_CONTROLLER, "quirk");
        }
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return this.geoCache;
    }
}
