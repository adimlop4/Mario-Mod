package net.mario.mario_overworld.mixin;

import com.eliotlash.mclib.math.IValue;
import net.mario.mario_overworld.animation.BlockbenchAnimationHelper;
import net.mario.mario_overworld.animation.MarioAnimationControllerAccess;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import software.bernie.geckolib.core.animatable.GeoAnimatable;
import software.bernie.geckolib.core.animatable.model.CoreGeoBone;
import software.bernie.geckolib.core.animatable.model.CoreGeoModel;
import software.bernie.geckolib.core.animation.Animation;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.AnimationProcessor;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.core.animation.EasingType;
import software.bernie.geckolib.core.keyframe.BoneAnimation;
import software.bernie.geckolib.core.keyframe.BoneAnimationQueue;
import software.bernie.geckolib.core.keyframe.Keyframe;
import software.bernie.geckolib.core.keyframe.KeyframeStack;
import software.bernie.geckolib.core.molang.MolangParser;
import software.bernie.geckolib.core.molang.MolangQueries;
import software.bernie.geckolib.core.object.Axis;
import software.bernie.geckolib.core.object.PlayState;
import software.bernie.geckolib.core.state.BoneSnapshot;

import java.util.Collection;
import java.util.HashSet;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.function.Function;

/**
 * Refonte complète des transitions inter-animations GeckoLib :
 * 1. Cross-fade vivant : l'animation cible avance déjà pendant la transition (aucun gel robotique à t=0)
 *    et enchaîne en State.RUNNING sans réinitialiser la phase (continuité parfaite de vitesse et de position).
 * 2. Courbe Ease-In-Out Sine et plus court chemin angulaire [-PI, +PI] sur les rotations.
 * 3. Les canaux Step et les plans faciaux discrets (bouches, yeux, paupières) basculent instantanément (0 tick).
 * 4. Les bones animés par l'animation précédente mais absents de la nouvelle reviennent en douceur
 *    sur la même durée de transition (au lieu de claquer en 1 tick).
 */
@Mixin(value = AnimationController.class, remap = false)
public abstract class AnimationControllerMixin<T extends GeoAnimatable> implements MarioAnimationControllerAccess {

    @Shadow
    @Final
    protected T animatable;

    @Shadow
    @Final
    protected Map<String, BoneAnimationQueue> boneAnimationQueues;

    @Shadow
    @Final
    protected Map<String, BoneSnapshot> boneSnapshots;

    @Shadow
    protected Queue<AnimationProcessor.QueuedAnimation> animationQueue;

    @Shadow
    protected boolean isJustStarting;

    @Shadow
    protected boolean needsAnimationReload;

    @Shadow
    protected boolean shouldResetTick;

    @Shadow
    private boolean justStopped;

    @Shadow
    protected boolean justStartedTransition;

    @Shadow
    protected double transitionLength;

    @Shadow
    protected AnimationProcessor.QueuedAnimation currentAnimation;

    @Shadow
    protected AnimationController.State animationState;

    @Shadow
    protected double lastPollTime;

    @Shadow
    protected Function<T, EasingType> overrideEasingTypeFunction;

    @Shadow
    protected CoreGeoModel<T> lastModel;

    @Shadow
    public abstract double getAnimationSpeed();

    @Shadow
    protected double tickOffset;

    @Unique
    private double mario_overworld$lastSeekTime = Double.NaN;

    @Unique
    private double mario_overworld$accumulatedTick = 0.0D;

    @Unique
    private final Set<String> mario_overworld$previousAnimatedBones = new HashSet<>();

    @Unique
    private final Set<String> mario_overworld$activeAnimatedBones = new HashSet<>();

    @Unique
    private Animation mario_overworld$snapshotCapturedForAnimation = null;

    @Shadow
    protected abstract double adjustTick(double tick);

    @Shadow
    protected abstract PlayState handleAnimationState(AnimationState<T> state);

    @Shadow
    public abstract AnimationController.State getAnimationState();

    @Shadow
    private void createInitialQueues(Collection<CoreGeoBone> modelRendererList) {
    }

    @Shadow
    private void processCurrentAnimation(double adjustedTick, double seekTime, boolean crashWhenCantFindBone) {
    }

    @Shadow
    private void resetEventKeyFrames() {
    }

    @Override
    public void mario_overworld$setJustStarting(boolean justStarting) {
        this.isJustStarting = justStarting;
    }

    @Override
    public EasingType mario_overworld$getOverrideEasing(GeoAnimatable animatable) {
        @SuppressWarnings("unchecked")
        T castAnimatable = (T) animatable;
        return this.overrideEasingTypeFunction != null ? this.overrideEasingTypeFunction.apply(castAnimatable) : null;
    }

    @Override
    public boolean mario_overworld$isActivelyAnimating() {
        return this.animationState == AnimationController.State.RUNNING
                || this.animationState == AnimationController.State.TRANSITIONING;
    }

    @Override
    public Set<String> mario_overworld$getActiveAnimatedBoneNames() {
        return this.mario_overworld$activeAnimatedBones;
    }

    @Inject(method = "adjustTick", at = @At("HEAD"), cancellable = true)
    private void mario_overworld$accumulatePhaseTick(double tick, org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<Double> cir) {
        if (this.shouldResetTick) {
            this.shouldResetTick = false;
            this.tickOffset = tick;
            this.mario_overworld$lastSeekTime = tick;
            this.mario_overworld$accumulatedTick = 0.0D;
            cir.setReturnValue(0.0D);
            return;
        }
        if (Double.isNaN(this.mario_overworld$lastSeekTime) || tick < this.mario_overworld$lastSeekTime) {
            this.mario_overworld$lastSeekTime = tick;
        }
        double delta = Math.max(0.0D, tick - this.mario_overworld$lastSeekTime);
        this.mario_overworld$lastSeekTime = tick;
        double speed = Math.max(0.0D, this.getAnimationSpeed());
        if (speed > 0.0D) {
            this.mario_overworld$accumulatedTick += delta * speed;
        }
        cir.setReturnValue(this.mario_overworld$accumulatedTick);
    }

    @Inject(method = "process", at = @At("HEAD"), cancellable = true)
    private void mario_overworld$processSmoothTransitions(
            CoreGeoModel<T> model,
            AnimationState<T> state,
            Map<String, CoreGeoBone> bones,
            Map<String, BoneSnapshot> snapshots,
            final double seekTime,
            boolean crashWhenCantFindBone,
            CallbackInfo ci
    ) {
        ci.cancel();

        double adjustedTick = this.adjustTick(seekTime);
        this.lastModel = model;

        // Fin de la transition : on bascule en RUNNING SANS remettre adjustedTick à 0,
        // car l'animation cible avançait déjà en direct pendant toute la transition !
        if (this.animationState == AnimationController.State.TRANSITIONING && adjustedTick >= this.transitionLength) {
            this.animationState = AnimationController.State.RUNNING;
        }

        boolean wasJustStopped = this.justStopped;
        PlayState playState = this.handleAnimationState(state);

        if (playState == PlayState.STOP || (this.currentAnimation == null && this.animationQueue.isEmpty())) {
            this.animationState = AnimationController.State.STOPPED;
            this.justStopped = true;
            return;
        }

        this.createInitialQueues(bones.values());

        if (this.justStartedTransition && (this.shouldResetTick || this.justStopped)) {
            this.justStopped = false;
            adjustedTick = this.adjustTick(seekTime);
            if (this.currentAnimation == null) {
                this.animationState = AnimationController.State.TRANSITIONING;
            }
        } else if (this.currentAnimation == null) {
            this.shouldResetTick = true;
            this.animationState = AnimationController.State.TRANSITIONING;
            this.justStartedTransition = true;
            this.needsAnimationReload = false;
            this.justStopped = false;
            adjustedTick = this.adjustTick(seekTime);
        } else if (wasJustStopped) {
            // Reprise depuis PlayState.STOP avec la même RawAnimation : lance une transition douce au lieu de claquer
            this.justStopped = false;
            this.shouldResetTick = true;
            this.animationState = AnimationController.State.TRANSITIONING;
            this.justStartedTransition = true;
            this.mario_overworld$snapshotCapturedForAnimation = null;
            adjustedTick = this.adjustTick(seekTime);
        } else if (this.animationState != AnimationController.State.TRANSITIONING) {
            this.animationState = AnimationController.State.RUNNING;
        }

        // Si transitionLength == 0 ou au tout premier tick d'apparition du mob : démarrage direct sans latence d'1 frame
        if (this.animationState == AnimationController.State.TRANSITIONING
                && (this.transitionLength <= 0.0D || this.isJustStarting)) {
            if (this.justStartedTransition || this.currentAnimation == null) {
                AnimationProcessor.QueuedAnimation polled = this.animationQueue.poll();
                if (polled != null) {
                    this.currentAnimation = polled;
                }
                this.justStartedTransition = false;
                this.lastPollTime = seekTime;
                this.resetEventKeyFrames();
            }
            if (this.currentAnimation == null) {
                this.animationState = AnimationController.State.STOPPED;
                return;
            }
            this.animationState = AnimationController.State.RUNNING;
            this.mario_overworld$recordAnimatedBones(this.currentAnimation.animation());
            this.mario_overworld$snapshotCapturedForAnimation = this.currentAnimation.animation();
            this.processCurrentAnimation(adjustedTick, seekTime, crashWhenCantFindBone);
            return;
        }

        if (this.getAnimationState() == AnimationController.State.RUNNING) {
            if (this.currentAnimation != null) {
                this.mario_overworld$recordAnimatedBones(this.currentAnimation.animation());
                this.mario_overworld$snapshotCapturedForAnimation = this.currentAnimation.animation();
            }
            this.processCurrentAnimation(adjustedTick, seekTime, crashWhenCantFindBone);
            if (this.animationState == AnimationController.State.TRANSITIONING && this.currentAnimation != null) {
                // Passage automatique à l'étape suivante d'une RawAnimation multi-stages
                this.mario_overworld$captureTransitionSnapshots(snapshots);
                this.mario_overworld$snapshotCapturedForAnimation = this.currentAnimation.animation();
            }
            return;
        }

        if (this.animationState == AnimationController.State.TRANSITIONING) {
            if (this.justStartedTransition || this.currentAnimation == null) {
                this.justStartedTransition = false;
                this.lastPollTime = seekTime;
                if (!this.animationQueue.isEmpty()) {
                    this.currentAnimation = this.animationQueue.poll();
                }
                this.resetEventKeyFrames();
                if (this.currentAnimation == null) {
                    return;
                }
                this.mario_overworld$captureTransitionSnapshots(snapshots);
                this.mario_overworld$snapshotCapturedForAnimation = this.currentAnimation.animation();
            } else if (this.currentAnimation != null
                    && this.mario_overworld$snapshotCapturedForAnimation != this.currentAnimation.animation()) {
                this.mario_overworld$previousAnimatedBones.addAll(this.mario_overworld$activeAnimatedBones);
                this.mario_overworld$captureTransitionSnapshots(snapshots);
                this.mario_overworld$snapshotCapturedForAnimation = this.currentAnimation.animation();
            }

            if (this.currentAnimation != null) {
                this.mario_overworld$applyLiveCrossFade(adjustedTick, bones, crashWhenCantFindBone);
            }
        }
    }

    @Unique
    private void mario_overworld$captureTransitionSnapshots(Map<String, BoneSnapshot> masterSnapshots) {
        this.boneSnapshots.clear();
        for (Map.Entry<String, BoneSnapshot> entry : masterSnapshots.entrySet()) {
            this.boneSnapshots.put(entry.getKey(), BoneSnapshot.copy(entry.getValue()));
        }
    }

    @Unique
    private Animation mario_overworld$recordedAnimation;

    @Unique
    private void mario_overworld$recordAnimatedBones(Animation animation) {
        // Les pistes d'une même animation GeckoLib ne changent pas entre deux images.
        if (animation == this.mario_overworld$recordedAnimation) return;
        this.mario_overworld$recordedAnimation = animation;
        this.mario_overworld$activeAnimatedBones.clear();
        if (animation != null && animation.boneAnimations() != null) {
            for (BoneAnimation boneAnim : animation.boneAnimations()) {
                this.mario_overworld$activeAnimatedBones.add(boneAnim.boneName());
            }
        }
        this.mario_overworld$previousAnimatedBones.clear();
        this.mario_overworld$previousAnimatedBones.addAll(this.mario_overworld$activeAnimatedBones);
    }

    @Unique
    @SuppressWarnings("unchecked")
    private void mario_overworld$applyLiveCrossFade(
            double adjustedTick,
            Map<String, CoreGeoBone> bones,
            boolean crashWhenCantFindBone
    ) {
        Animation anim = this.currentAnimation.animation();
        double animLength = anim.length();
        double liveTick = adjustedTick;
        if (animLength > 0.0D && liveTick >= animLength) {
            if (this.currentAnimation.loopType() == Animation.LoopType.LOOP) {
                liveTick = liveTick % animLength;
            } else {
                liveTick = animLength;
            }
        }
        final double finalLiveTick = liveTick;
        MolangParser.INSTANCE.setMemoizedValue(MolangQueries.ANIM_TIME, () -> finalLiveTick / 20.0D);

        EasingType overrideEasing = this.overrideEasingTypeFunction != null
                ? this.overrideEasingTypeFunction.apply(this.animatable)
                : null;

        this.mario_overworld$recordedAnimation = null;
        Set<String> targetAnimatedBones = this.mario_overworld$activeAnimatedBones;
        targetAnimatedBones.clear();

        for (BoneAnimation boneAnimation : anim.boneAnimations()) {
            String boneName = boneAnimation.boneName();
            targetAnimatedBones.add(boneName);

            BoneAnimationQueue queue = this.boneAnimationQueues.get(boneName);
            BoneSnapshot startSnapshot = this.boneSnapshots.get(boneName);
            CoreGeoBone bone = bones.get(boneName);

            if (bone == null) {
                if (crashWhenCantFindBone) {
                    throw new RuntimeException("Could not find bone: " + boneName);
                }
                continue;
            }
            if (queue == null) {
                continue;
            }
            if (startSnapshot == null) {
                startSnapshot = BoneSnapshot.copy(bone.getInitialSnapshot());
            }
            BoneSnapshot initialSnapshot = bone.getInitialSnapshot();

            KeyframeStack<Keyframe<IValue>> rotStack = boneAnimation.rotationKeyFrames();
            KeyframeStack<Keyframe<IValue>> posStack = boneAnimation.positionKeyFrames();
            KeyframeStack<Keyframe<IValue>> scaleStack = boneAnimation.scaleKeyFrames();

            if (!rotStack.xKeyframes().isEmpty()) {
                double targetX = BlockbenchAnimationHelper.evaluateAxisFramesAtTick(rotStack.xKeyframes(), finalLiveTick, true, Axis.X, overrideEasing);
                double targetY = BlockbenchAnimationHelper.evaluateAxisFramesAtTick(rotStack.yKeyframes(), finalLiveTick, true, Axis.Y, overrideEasing);
                double targetZ = BlockbenchAnimationHelper.evaluateAxisFramesAtTick(rotStack.zKeyframes(), finalLiveTick, true, Axis.Z, overrideEasing);

                if (BlockbenchAnimationHelper.shouldSnapChannel(boneName, rotStack)) {
                    queue.addRotationXPoint(BlockbenchAnimationHelper.SNAP_TRANSITION_MARKER_KEYFRAME, this.transitionLength, this.transitionLength, targetX, targetX);
                    queue.addRotationYPoint(BlockbenchAnimationHelper.SNAP_TRANSITION_MARKER_KEYFRAME, this.transitionLength, this.transitionLength, targetY, targetY);
                    queue.addRotationZPoint(BlockbenchAnimationHelper.SNAP_TRANSITION_MARKER_KEYFRAME, this.transitionLength, this.transitionLength, targetZ, targetZ);
                } else {
                    double startX = BlockbenchAnimationHelper.shortestAngleStart(startSnapshot.getRotX() - initialSnapshot.getRotX(), targetX);
                    double startY = BlockbenchAnimationHelper.shortestAngleStart(startSnapshot.getRotY() - initialSnapshot.getRotY(), targetY);
                    double startZ = BlockbenchAnimationHelper.shortestAngleStart(startSnapshot.getRotZ() - initialSnapshot.getRotZ(), targetZ);
                    queue.addRotationXPoint(BlockbenchAnimationHelper.SMOOTH_TRANSITION_MARKER_KEYFRAME, adjustedTick, this.transitionLength, startX, targetX);
                    queue.addRotationYPoint(BlockbenchAnimationHelper.SMOOTH_TRANSITION_MARKER_KEYFRAME, adjustedTick, this.transitionLength, startY, targetY);
                    queue.addRotationZPoint(BlockbenchAnimationHelper.SMOOTH_TRANSITION_MARKER_KEYFRAME, adjustedTick, this.transitionLength, startZ, targetZ);
                }
            }

            if (!posStack.xKeyframes().isEmpty()) {
                double targetX = BlockbenchAnimationHelper.evaluateAxisFramesAtTick(posStack.xKeyframes(), finalLiveTick, false, Axis.X, overrideEasing);
                double targetY = BlockbenchAnimationHelper.evaluateAxisFramesAtTick(posStack.yKeyframes(), finalLiveTick, false, Axis.Y, overrideEasing);
                double targetZ = BlockbenchAnimationHelper.evaluateAxisFramesAtTick(posStack.zKeyframes(), finalLiveTick, false, Axis.Z, overrideEasing);

                if (BlockbenchAnimationHelper.shouldSnapChannel(boneName, posStack)) {
                    queue.addPosXPoint(BlockbenchAnimationHelper.SNAP_TRANSITION_MARKER_KEYFRAME, this.transitionLength, this.transitionLength, targetX, targetX);
                    queue.addPosYPoint(BlockbenchAnimationHelper.SNAP_TRANSITION_MARKER_KEYFRAME, this.transitionLength, this.transitionLength, targetY, targetY);
                    queue.addPosZPoint(BlockbenchAnimationHelper.SNAP_TRANSITION_MARKER_KEYFRAME, this.transitionLength, this.transitionLength, targetZ, targetZ);
                } else {
                    queue.addPosXPoint(BlockbenchAnimationHelper.SMOOTH_TRANSITION_MARKER_KEYFRAME, adjustedTick, this.transitionLength, startSnapshot.getOffsetX(), targetX);
                    queue.addPosYPoint(BlockbenchAnimationHelper.SMOOTH_TRANSITION_MARKER_KEYFRAME, adjustedTick, this.transitionLength, startSnapshot.getOffsetY(), targetY);
                    queue.addPosZPoint(BlockbenchAnimationHelper.SMOOTH_TRANSITION_MARKER_KEYFRAME, adjustedTick, this.transitionLength, startSnapshot.getOffsetZ(), targetZ);
                }
            }

            if (!scaleStack.xKeyframes().isEmpty()) {
                double targetX = BlockbenchAnimationHelper.evaluateAxisFramesAtTick(scaleStack.xKeyframes(), finalLiveTick, false, Axis.X, overrideEasing);
                double targetY = BlockbenchAnimationHelper.evaluateAxisFramesAtTick(scaleStack.yKeyframes(), finalLiveTick, false, Axis.Y, overrideEasing);
                double targetZ = BlockbenchAnimationHelper.evaluateAxisFramesAtTick(scaleStack.zKeyframes(), finalLiveTick, false, Axis.Z, overrideEasing);

                if (BlockbenchAnimationHelper.shouldSnapChannel(boneName, scaleStack)) {
                    queue.addScaleXPoint(BlockbenchAnimationHelper.SNAP_TRANSITION_MARKER_KEYFRAME, this.transitionLength, this.transitionLength, targetX, targetX);
                    queue.addScaleYPoint(BlockbenchAnimationHelper.SNAP_TRANSITION_MARKER_KEYFRAME, this.transitionLength, this.transitionLength, targetY, targetY);
                    queue.addScaleZPoint(BlockbenchAnimationHelper.SNAP_TRANSITION_MARKER_KEYFRAME, this.transitionLength, this.transitionLength, targetZ, targetZ);
                } else {
                    queue.addScaleXPoint(BlockbenchAnimationHelper.SMOOTH_TRANSITION_MARKER_KEYFRAME, adjustedTick, this.transitionLength, startSnapshot.getScaleX(), targetX);
                    queue.addScaleYPoint(BlockbenchAnimationHelper.SMOOTH_TRANSITION_MARKER_KEYFRAME, adjustedTick, this.transitionLength, startSnapshot.getScaleY(), targetY);
                    queue.addScaleZPoint(BlockbenchAnimationHelper.SMOOTH_TRANSITION_MARKER_KEYFRAME, adjustedTick, this.transitionLength, startSnapshot.getScaleZ(), targetZ);
                }
            }
        }

        // Accompagne sur la même durée de transition les bones continus de l'animation précédente
        // qui ne figurent plus dans la nouvelle animation (les bones Step/faciaux sont relâchés immédiatement).
        for (String prevBoneName : this.mario_overworld$previousAnimatedBones) {
            if (targetAnimatedBones.contains(prevBoneName) || BlockbenchAnimationHelper.shouldSnapBoneReset(prevBoneName)) {
                continue;
            }
            CoreGeoBone bone = bones.get(prevBoneName);
            BoneAnimationQueue queue = this.boneAnimationQueues.get(prevBoneName);
            BoneSnapshot startSnapshot = this.boneSnapshots.get(prevBoneName);
            if (bone == null || queue == null || startSnapshot == null) {
                continue;
            }
            BoneSnapshot init = bone.getInitialSnapshot();

            double dRotX = BlockbenchAnimationHelper.shortestAngleStart(startSnapshot.getRotX() - init.getRotX(), 0.0D);
            double dRotY = BlockbenchAnimationHelper.shortestAngleStart(startSnapshot.getRotY() - init.getRotY(), 0.0D);
            double dRotZ = BlockbenchAnimationHelper.shortestAngleStart(startSnapshot.getRotZ() - init.getRotZ(), 0.0D);
            if (Math.abs(dRotX) > 1e-4D || Math.abs(dRotY) > 1e-4D || Math.abs(dRotZ) > 1e-4D) {
                queue.addRotationXPoint(BlockbenchAnimationHelper.SMOOTH_TRANSITION_MARKER_KEYFRAME, adjustedTick, this.transitionLength, dRotX, 0.0D);
                queue.addRotationYPoint(BlockbenchAnimationHelper.SMOOTH_TRANSITION_MARKER_KEYFRAME, adjustedTick, this.transitionLength, dRotY, 0.0D);
                queue.addRotationZPoint(BlockbenchAnimationHelper.SMOOTH_TRANSITION_MARKER_KEYFRAME, adjustedTick, this.transitionLength, dRotZ, 0.0D);
            }

            if (Math.abs(startSnapshot.getOffsetX() - init.getOffsetX()) > 1e-4D
                    || Math.abs(startSnapshot.getOffsetY() - init.getOffsetY()) > 1e-4D
                    || Math.abs(startSnapshot.getOffsetZ() - init.getOffsetZ()) > 1e-4D) {
                queue.addPosXPoint(BlockbenchAnimationHelper.SMOOTH_TRANSITION_MARKER_KEYFRAME, adjustedTick, this.transitionLength, startSnapshot.getOffsetX(), init.getOffsetX());
                queue.addPosYPoint(BlockbenchAnimationHelper.SMOOTH_TRANSITION_MARKER_KEYFRAME, adjustedTick, this.transitionLength, startSnapshot.getOffsetY(), init.getOffsetY());
                queue.addPosZPoint(BlockbenchAnimationHelper.SMOOTH_TRANSITION_MARKER_KEYFRAME, adjustedTick, this.transitionLength, startSnapshot.getOffsetZ(), init.getOffsetZ());
            }

            if (Math.abs(startSnapshot.getScaleX() - init.getScaleX()) > 1e-4D
                    || Math.abs(startSnapshot.getScaleY() - init.getScaleY()) > 1e-4D
                    || Math.abs(startSnapshot.getScaleZ() - init.getScaleZ()) > 1e-4D) {
                queue.addScaleXPoint(BlockbenchAnimationHelper.SMOOTH_TRANSITION_MARKER_KEYFRAME, adjustedTick, this.transitionLength, startSnapshot.getScaleX(), init.getScaleX());
                queue.addScaleYPoint(BlockbenchAnimationHelper.SMOOTH_TRANSITION_MARKER_KEYFRAME, adjustedTick, this.transitionLength, startSnapshot.getScaleY(), init.getScaleY());
                queue.addScaleZPoint(BlockbenchAnimationHelper.SMOOTH_TRANSITION_MARKER_KEYFRAME, adjustedTick, this.transitionLength, startSnapshot.getScaleZ(), init.getScaleZ());
            }
        }


    }
}
