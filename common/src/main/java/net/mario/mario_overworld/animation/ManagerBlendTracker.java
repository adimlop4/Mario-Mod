package net.mario.mario_overworld.animation;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/** État des transitions par instance GeckoLib, accessible depuis la classe transformée. */
public final class ManagerBlendTracker {
    public final Map<String, BonePose> previousFramePoses = new HashMap<>();
    public final Map<String, Set<String>> lastDrivenBonesByController = new HashMap<>();
    public final Map<String, OverlayReleaseState> releasingBones = new HashMap<>();

    public record BonePose(
            float rotX, float rotY, float rotZ,
            float posX, float posY, float posZ,
            float scaleX, float scaleY, float scaleZ
    ) {
    }

    public record OverlayReleaseState(BonePose pose, double startTick) {
    }
}
