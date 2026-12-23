package net.mario.mario_overworld.mixin;

import com.eliotlash.mclib.utils.Interpolations;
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
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.AnimationProcessor;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.core.animation.EasingType;
import software.bernie.geckolib.core.keyframe.AnimationPoint;
import software.bernie.geckolib.core.keyframe.BoneAnimationQueue;
import software.bernie.geckolib.core.state.BoneSnapshot;

import java.util.Collection;
import java.util.Collections;
import net.mario.mario_overworld.animation.ManagerBlendTracker;
import net.mario.mario_overworld.animation.ManagerBlendTracker.BonePose;
import net.mario.mario_overworld.animation.ManagerBlendTracker.OverlayReleaseState;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Améliore le post-traitement des poses dans AnimationProcessor :
 * 1. Les bones Step / plans faciaux 2D (blink de Toad, bouches/yeux de Goomba et Boo) reviennent au repos
 *    en 0 tick (snap franc) dès que l'animation se termine, sans jamais traverser le visage en glissant.
 * 2. Les bones squelettiques continus relâchés reviennent au repos via Ease-In-Out Sine (~3.5 ticks)
 *    avec plus court chemin angulaire au lieu d'un retour linéaire sec d'1 tick.
 * 3. Lorsqu'un contrôleur superposé (ex: quirk, attack, surprised, hi, bite) s'arrête au-dessus d'un
 *    contrôleur de base toujours actif (ex: idle/walk), un fondu de sortie fluide évite tout à-coup visuel.
 */
@Mixin(value = AnimationProcessor.class, remap = false)
public abstract class AnimationProcessorMixin<T extends GeoAnimatable> {

    @Shadow
    @Final
    private Map<String, CoreGeoBone> bones;

    @Shadow
    public boolean reloadAnimations;

    @Unique
    private static final Map<AnimatableManager<?>, ManagerBlendTracker> MARIO_OVERWORLD$BLEND_TRACKERS =
            Collections.synchronizedMap(new WeakHashMap<>());

    @Shadow
    public abstract Collection<CoreGeoBone> getRegisteredBones();

    @Shadow
    private void resetBoneTransformationMarkers() {
    }

    @Shadow
    private Map<String, BoneSnapshot> updateBoneSnapshots(Map<String, BoneSnapshot> snapshots) {
        return null;
    }

    @Inject(method = "tickAnimation", at = @At("HEAD"), cancellable = true)
    private void mario_overworld$tickAnimationWithSmoothResetsAndOverlayFadeOut(
            T animatable,
            CoreGeoModel<T> model,
            AnimatableManager<T> animatableManager,
            double animTime,
            AnimationState<T> state,
            boolean crashWhenCantFindBone,
            CallbackInfo ci
    ) {
        ci.cancel();

        Map<String, BoneSnapshot> boneSnapshots = this.updateBoneSnapshots(animatableManager.getBoneSnapshotCollection());
        ManagerBlendTracker tracker = MARIO_OVERWORLD$BLEND_TRACKERS.computeIfAbsent(animatableManager, k -> new ManagerBlendTracker());

        // Seuls les os pilotés par une superposition peuvent démarrer un fondu.
        Map<String, BonePose> previousFramePoses = tracker.previousFramePoses;
        previousFramePoses.clear();
        if (this.reloadAnimations) {
            tracker.lastDrivenChannelsByController.clear();
            tracker.releasingBones.clear();
        }
        for (Map<String, Integer> boneMasks : tracker.lastDrivenChannelsByController.values()) {
            for (String name : boneMasks.keySet()) {
                BoneSnapshot s = boneSnapshots.get(name);
                if (s == null || previousFramePoses.containsKey(name)) continue;
                previousFramePoses.put(name, new BonePose(
                        s.getRotX(), s.getRotY(), s.getRotZ(),
                        s.getOffsetX(), s.getOffsetY(), s.getOffsetZ(),
                        s.getScaleX(), s.getScaleY(), s.getScaleZ()));
            }
        }

        int controllerIndex = 0;
        for (AnimationController<T> controller : animatableManager.getAnimationControllers().values()) {
            MarioAnimationControllerAccess access = (MarioAnimationControllerAccess) controller;
            String controllerKey = controller.getName();

            if (this.reloadAnimations) {
                controller.forceAnimationReset();
                controller.getBoneAnimationQueues().clear();
            }

            access.mario_overworld$setJustStarting(animatableManager.isFirstTick());

            state.withController(controller);
            controller.process(model, state, this.bones, boneSnapshots, animTime, crashWhenCantFindBone);

            Map<String, Integer> overlayChannels = (controllerIndex > 0 && access.mario_overworld$isActivelyAnimating())
                    ? new java.util.HashMap<>() : null;

            EasingType easingType = access.mario_overworld$getOverrideEasing(animatable);

            for (BoneAnimationQueue boneAnimation : controller.getBoneAnimationQueues().values()) {
                CoreGeoBone bone = boneAnimation.bone();
                BoneSnapshot snapshot = boneSnapshots.get(bone.getName());
                BoneSnapshot initialSnapshot = bone.getInitialSnapshot();

                AnimationPoint rotXPoint = boneAnimation.rotationXQueue().poll();
                AnimationPoint rotYPoint = boneAnimation.rotationYQueue().poll();
                AnimationPoint rotZPoint = boneAnimation.rotationZQueue().poll();
                AnimationPoint posXPoint = boneAnimation.positionXQueue().poll();
                AnimationPoint posYPoint = boneAnimation.positionYQueue().poll();
                AnimationPoint posZPoint = boneAnimation.positionZQueue().poll();
                AnimationPoint scaleXPoint = boneAnimation.scaleXQueue().poll();
                AnimationPoint scaleYPoint = boneAnimation.scaleYQueue().poll();
                AnimationPoint scaleZPoint = boneAnimation.scaleZQueue().poll();

                int drivenMask = 0;
                if (rotXPoint != null && rotYPoint != null && rotZPoint != null) {
                    bone.setRotX((float) EasingType.lerpWithOverride(rotXPoint, easingType) + initialSnapshot.getRotX());
                    bone.setRotY((float) EasingType.lerpWithOverride(rotYPoint, easingType) + initialSnapshot.getRotY());
                    bone.setRotZ((float) EasingType.lerpWithOverride(rotZPoint, easingType) + initialSnapshot.getRotZ());
                    snapshot.updateRotation(bone.getRotX(), bone.getRotY(), bone.getRotZ());
                    snapshot.startRotAnim();
                    bone.markRotationAsChanged();
                    drivenMask |= ManagerBlendTracker.MASK_ROT;
                }

                if (posXPoint != null && posYPoint != null && posZPoint != null) {
                    bone.setPosX((float) EasingType.lerpWithOverride(posXPoint, easingType));
                    bone.setPosY((float) EasingType.lerpWithOverride(posYPoint, easingType));
                    bone.setPosZ((float) EasingType.lerpWithOverride(posZPoint, easingType));
                    snapshot.updateOffset(bone.getPosX(), bone.getPosY(), bone.getPosZ());
                    snapshot.startPosAnim();
                    bone.markPositionAsChanged();
                    drivenMask |= ManagerBlendTracker.MASK_POS;
                }

                if (scaleXPoint != null && scaleYPoint != null && scaleZPoint != null) {
                    bone.setScaleX((float) EasingType.lerpWithOverride(scaleXPoint, easingType));
                    bone.setScaleY((float) EasingType.lerpWithOverride(scaleYPoint, easingType));
                    bone.setScaleZ((float) EasingType.lerpWithOverride(scaleZPoint, easingType));
                    snapshot.updateScale(bone.getScaleX(), bone.getScaleY(), bone.getScaleZ());
                    snapshot.startScaleAnim();
                    bone.markScaleAsChanged();
                    drivenMask |= ManagerBlendTracker.MASK_SCALE;
                }

                if (overlayChannels != null && drivenMask != 0) {
                    overlayChannels.merge(bone.getName(), drivenMask, (a, b) -> a | b);
                }
            }

            if (controllerIndex > 0 && overlayChannels != null) {
                tracker.lastDrivenChannelsByController.put(controllerKey, overlayChannels);
                for (String name : overlayChannels.keySet()) {
                    tracker.releasingBones.remove(name);
                }
            } else if (controllerIndex > 0) {
                Map<String, Integer> released = tracker.lastDrivenChannelsByController.remove(controllerKey);
                if (released != null) {
                    for (var entry : released.entrySet()) {
                        String name = entry.getKey();
                        BonePose pose = previousFramePoses.get(name);
                        if (pose != null && !BlockbenchAnimationHelper.shouldSnapBoneReset(name)) {
                            tracker.releasingBones.put(name, new OverlayReleaseState(pose, animTime, entry.getValue()));
                        }
                    }
                }
            }

            controllerIndex++;
        }

        this.reloadAnimations = false;
        double smoothResetTicks = Math.max(animatable.getBoneResetTime(), BlockbenchAnimationHelper.DEFAULT_SMOOTH_RESET_TICKS);

        for (CoreGeoBone bone : this.getRegisteredBones()) {
            String boneName = bone.getName();
            boolean snapReset = BlockbenchAnimationHelper.shouldSnapBoneReset(boneName);
            BoneSnapshot initialSnapshot = bone.getInitialSnapshot();
            BoneSnapshot saveSnapshot = boneSnapshots.get(boneName);

            // Applique le fondu de sortie d'un contrôleur superposé sur les bones repris par le contrôleur de base
            OverlayReleaseState release = tracker.releasingBones.get(boneName);
            if (release != null) {
                double elapsed = animTime - release.startTick();
                if (snapReset || elapsed >= BlockbenchAnimationHelper.DEFAULT_SMOOTH_RESET_TICKS || elapsed < 0.0D) {
                    tracker.releasingBones.remove(boneName);
                } else {
                    double w = BlockbenchAnimationHelper.easeInOutSine(elapsed / BlockbenchAnimationHelper.DEFAULT_SMOOTH_RESET_TICKS);
                    int mask = release.channelMask();
                    if ((mask & ManagerBlendTracker.MASK_ROT) != 0 && bone.hasRotationChanged()) {
                        double startRX = BlockbenchAnimationHelper.shortestAngleStart(release.pose().rotX(), bone.getRotX());
                        double startRY = BlockbenchAnimationHelper.shortestAngleStart(release.pose().rotY(), bone.getRotY());
                        double startRZ = BlockbenchAnimationHelper.shortestAngleStart(release.pose().rotZ(), bone.getRotZ());
                        bone.setRotX((float) Interpolations.lerp(startRX, bone.getRotX(), w));
                        bone.setRotY((float) Interpolations.lerp(startRY, bone.getRotY(), w));
                        bone.setRotZ((float) Interpolations.lerp(startRZ, bone.getRotZ(), w));
                        saveSnapshot.updateRotation(bone.getRotX(), bone.getRotY(), bone.getRotZ());
                    }
                    if ((mask & ManagerBlendTracker.MASK_POS) != 0 && bone.hasPositionChanged()) {
                        bone.setPosX((float) Interpolations.lerp(release.pose().posX(), bone.getPosX(), w));
                        bone.setPosY((float) Interpolations.lerp(release.pose().posY(), bone.getPosY(), w));
                        bone.setPosZ((float) Interpolations.lerp(release.pose().posZ(), bone.getPosZ(), w));
                        saveSnapshot.updateOffset(bone.getPosX(), bone.getPosY(), bone.getPosZ());
                    }
                    if ((mask & ManagerBlendTracker.MASK_SCALE) != 0 && bone.hasScaleChanged()) {
                        bone.setScaleX((float) Interpolations.lerp(release.pose().scaleX(), bone.getScaleX(), w));
                        bone.setScaleY((float) Interpolations.lerp(release.pose().scaleY(), bone.getScaleY(), w));
                        bone.setScaleZ((float) Interpolations.lerp(release.pose().scaleZ(), bone.getScaleZ(), w));
                        saveSnapshot.updateScale(bone.getScaleX(), bone.getScaleY(), bone.getScaleZ());
                    }
                }
            }

            if (!bone.hasRotationChanged()) {
                if (saveSnapshot.isRotAnimInProgress()) {
                    saveSnapshot.stopRotAnim(animTime);
                }
                double rawPct = snapReset || smoothResetTicks <= 0.0D
                        ? 1.0D
                        : Math.min(Math.max(0.0D, (animTime - saveSnapshot.getLastResetRotationTick()) / smoothResetTicks), 1.0D);
                double easedPct = rawPct >= 1.0D ? 1.0D : BlockbenchAnimationHelper.easeInOutSine(rawPct);

                double startRX = BlockbenchAnimationHelper.shortestAngleStart(saveSnapshot.getRotX(), initialSnapshot.getRotX());
                double startRY = BlockbenchAnimationHelper.shortestAngleStart(saveSnapshot.getRotY(), initialSnapshot.getRotY());
                double startRZ = BlockbenchAnimationHelper.shortestAngleStart(saveSnapshot.getRotZ(), initialSnapshot.getRotZ());

                bone.setRotX((float) Interpolations.lerp(startRX, initialSnapshot.getRotX(), easedPct));
                bone.setRotY((float) Interpolations.lerp(startRY, initialSnapshot.getRotY(), easedPct));
                bone.setRotZ((float) Interpolations.lerp(startRZ, initialSnapshot.getRotZ(), easedPct));
                saveSnapshot.updateRotation(bone.getRotX(), bone.getRotY(), bone.getRotZ());
            }

            if (!bone.hasPositionChanged()) {
                if (saveSnapshot.isPosAnimInProgress()) {
                    saveSnapshot.stopPosAnim(animTime);
                }
                double rawPct = snapReset || smoothResetTicks <= 0.0D
                        ? 1.0D
                        : Math.min(Math.max(0.0D, (animTime - saveSnapshot.getLastResetPositionTick()) / smoothResetTicks), 1.0D);
                double easedPct = rawPct >= 1.0D ? 1.0D : BlockbenchAnimationHelper.easeInOutSine(rawPct);

                bone.setPosX((float) Interpolations.lerp(saveSnapshot.getOffsetX(), initialSnapshot.getOffsetX(), easedPct));
                bone.setPosY((float) Interpolations.lerp(saveSnapshot.getOffsetY(), initialSnapshot.getOffsetY(), easedPct));
                bone.setPosZ((float) Interpolations.lerp(saveSnapshot.getOffsetZ(), initialSnapshot.getOffsetZ(), easedPct));
                saveSnapshot.updateOffset(bone.getPosX(), bone.getPosY(), bone.getPosZ());
            }

            if (!bone.hasScaleChanged()) {
                if (saveSnapshot.isScaleAnimInProgress()) {
                    saveSnapshot.stopScaleAnim(animTime);
                }
                double rawPct = snapReset || smoothResetTicks <= 0.0D
                        ? 1.0D
                        : Math.min(Math.max(0.0D, (animTime - saveSnapshot.getLastResetScaleTick()) / smoothResetTicks), 1.0D);
                double easedPct = rawPct >= 1.0D ? 1.0D : BlockbenchAnimationHelper.easeInOutSine(rawPct);

                bone.setScaleX((float) Interpolations.lerp(saveSnapshot.getScaleX(), initialSnapshot.getScaleX(), easedPct));
                bone.setScaleY((float) Interpolations.lerp(saveSnapshot.getScaleY(), initialSnapshot.getScaleY(), easedPct));
                bone.setScaleZ((float) Interpolations.lerp(saveSnapshot.getScaleZ(), initialSnapshot.getScaleZ(), easedPct));
                saveSnapshot.updateScale(bone.getScaleX(), bone.getScaleY(), bone.getScaleZ());
            }
        }

        this.resetBoneTransformationMarkers();
        ((AnimatableManagerAccessor) animatableManager).mario_overworld$finishFirstTick();
    }
}
