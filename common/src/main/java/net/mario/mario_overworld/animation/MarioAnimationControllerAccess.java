package net.mario.mario_overworld.animation;

import software.bernie.geckolib.core.animatable.GeoAnimatable;
import software.bernie.geckolib.core.animation.EasingType;

import java.util.Set;

/**
 * Interface d'accès interne aux contrôleurs d'animation GeckoLib pour piloter proprement
 * les transitions inter-animations et le fondu de sortie des contrôleurs superposés.
 */
public interface MarioAnimationControllerAccess {

    void mario_overworld$setJustStarting(boolean justStarting);

    EasingType mario_overworld$getOverrideEasing(GeoAnimatable animatable);

    boolean mario_overworld$isActivelyAnimating();

    Set<String> mario_overworld$getActiveAnimatedBoneNames();
}
