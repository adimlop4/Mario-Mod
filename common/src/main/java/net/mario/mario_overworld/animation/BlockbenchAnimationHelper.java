package net.mario.mario_overworld.animation;

import com.eliotlash.mclib.math.Constant;
import com.eliotlash.mclib.math.IValue;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonPrimitive;
import it.unimi.dsi.fastutil.doubles.Double2DoubleFunction;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.apache.commons.lang3.math.NumberUtils;
import software.bernie.geckolib.core.animation.EasingType;
import software.bernie.geckolib.core.keyframe.AnimationPoint;
import software.bernie.geckolib.core.keyframe.BoneAnimation;
import software.bernie.geckolib.core.keyframe.Keyframe;
import software.bernie.geckolib.core.keyframe.KeyframeLocation;
import software.bernie.geckolib.core.keyframe.KeyframeStack;
import software.bernie.geckolib.core.molang.MolangException;
import software.bernie.geckolib.core.molang.MolangParser;
import software.bernie.geckolib.core.molang.expressions.MolangValue;
import software.bernie.geckolib.core.object.Axis;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Reproduit fidèlement les interpolations de Blockbench dans GeckoLib 4 :
 * - "Smooth" (Catmull-Rom exacte via THREE.SplineCurve)
 * - "Step" (paliers francs sans dérive flottante ni glissement lors des transitions ou resets)
 * - Transitions inter-animations fluides (cross-fade Ease-In-Out Sine vers l'animation cible en mouvement,
 *   retour le plus court sur les angles de rotation, et snap instantané des plans faciaux 2D).
 */
public final class BlockbenchAnimationHelper {

    private static final ThreadLocal<Boolean> CURRENT_ANIMATION_LOOP = ThreadLocal.withInitial(() -> Boolean.FALSE);

    /**
     * Ensemble faible des KeyframeStack contenant au moins un segment Step ou discontinu,
     * afin de ne jamais interpoler linéairement ces canaux pendant une transition inter-animations.
     */
    private static final Set<KeyframeStack<?>> STEP_KEYFRAME_STACKS =
            Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));

    /**
     * Noms de bones ayant été animés par des keyframes Step (ex: clignement d'yeux, bouches 2D),
     * pour que leur retour au repos (reset) soit instantané comme dans Blockbench.
     */
    private static final Set<String> STEP_ANIMATED_BONES = ConcurrentHashMap.newKeySet();

    public static final double DEFAULT_SMOOTH_RESET_TICKS = 3.5D;

    public static final EasingType BLOCKBENCH_CATMULLROM = new EasingType() {
        @Override
        public Double2DoubleFunction buildTransformer(Double value) {
            return t -> t;
        }

        @Override
        public double apply(AnimationPoint animationPoint) {
            double length = animationPoint.transitionLength();
            if (length <= 0.0D || animationPoint.currentTick() >= length) {
                return animationPoint.animationEndValue();
            }

            double t = Math.max(0.0D, Math.min(1.0D, animationPoint.currentTick() / length));
            double p1 = animationPoint.animationStartValue();
            double p2 = animationPoint.animationEndValue();
            double p0 = p1;
            double p3 = p2;

            Keyframe<?> keyFrame = animationPoint.keyFrame();
            if (keyFrame != null && keyFrame.easingArgs() != null && keyFrame.easingArgs().size() >= 2) {
                p0 = keyFrame.easingArgs().get(0).get();
                p3 = keyFrame.easingArgs().get(1).get();
            }

            return evaluateCatmullRom(t, p0, p1, p2, p3);
        }
    };

    public static final EasingType HOLD_STEP = new EasingType() {
        @Override
        public Double2DoubleFunction buildTransformer(Double value) {
            return t -> 0.0D;
        }

        @Override
        public double apply(AnimationPoint animationPoint) {
            double length = animationPoint.transitionLength();
            if (length <= 0.0D || animationPoint.currentTick() >= length) {
                return animationPoint.animationEndValue();
            }
            return animationPoint.animationStartValue();
        }
    };

    /**
     * Courbe Ease-In-Out Sine C1-continue (vitesse initiale et finale douce) pour les transitions inter-animations.
     */
    public static final EasingType SMOOTH_TRANSITION_EASING = new EasingType() {
        @Override
        public Double2DoubleFunction buildTransformer(Double value) {
            return BlockbenchAnimationHelper::easeInOutSine;
        }

        @Override
        public double apply(AnimationPoint animationPoint) {
            double length = animationPoint.transitionLength();
            if (length <= 0.0D || animationPoint.currentTick() >= length) {
                return animationPoint.animationEndValue();
            }
            double t = Math.max(0.0D, Math.min(1.0D, animationPoint.currentTick() / length));
            double w = easeInOutSine(t);
            return animationPoint.animationStartValue()
                    + (animationPoint.animationEndValue() - animationPoint.animationStartValue()) * w;
        }
    };

    /**
     * Keyframe sentinelle porteuse de SMOOTH_TRANSITION_EASING pour les AnimationPoints de transition.
     */
    public static final Keyframe<IValue> SMOOTH_TRANSITION_MARKER_KEYFRAME =
            new Keyframe<>(0.0D, new Constant(0.0D), new Constant(0.0D), SMOOTH_TRANSITION_EASING, List.of());

    /**
     * Keyframe sentinelle porteuse de HOLD_STEP pour snapper immédiatement les canaux Step en transition.
     */
    public static final Keyframe<IValue> SNAP_TRANSITION_MARKER_KEYFRAME =
            new Keyframe<>(0.0D, new Constant(0.0D), new Constant(0.0D), EasingType.LINEAR, List.of());

    private BlockbenchAnimationHelper() {
    }

    public static double easeInOutSine(double t) {
        double clamped = Math.max(0.0D, Math.min(1.0D, t));
        return 0.5D * (1.0D - Math.cos(Math.PI * clamped));
    }

    /**
     * Ramène un écart angulaire (en radians) dans [-PI, +PI] pour éviter qu'un os ayant tourné de
     * plusieurs tours complets (ex: Koopa shell_spin) ne rembobine violemment lors d'une transition.
     */
    public static double shortestAngleStart(double startRad, double targetRad) {
        double diff = (startRad - targetRad) % (Math.PI * 2.0D);
        if (diff > Math.PI) {
            diff -= Math.PI * 2.0D;
        } else if (diff < -Math.PI) {
            diff += Math.PI * 2.0D;
        }
        return targetRad + diff;
    }

    /**
     * Détermine si un bone correspond à un plan facial / sprite 2D discret (bouches, paupières, yeux permutés, blush)
     * qui doit basculer instantanément (Step) au lieu de glisser à travers le modèle lors des transitions ou resets.
     */
    public static boolean isDiscreteSnapBone(String boneName) {
        if (boneName == null || boneName.isEmpty()) {
            return false;
        }
        String lower = boneName.toLowerCase(Locale.ROOT);
        return lower.equals("mouth")
                || lower.startsWith("mouth_")
                || lower.equals("teeth")
                || lower.startsWith("tooth")
                || lower.startsWith("eyelid")
                || lower.startsWith("eye_")
                || lower.equals("blush");
    }

    public static boolean shouldSnapChannel(String boneName, KeyframeStack<?> stack) {
        if (isDiscreteSnapBone(boneName)) {
            return true;
        }
        return stack != null && STEP_KEYFRAME_STACKS.contains(stack);
    }

    public static boolean shouldSnapBoneReset(String boneName) {
        if (boneName == null) {
            return false;
        }
        return isDiscreteSnapBone(boneName) || STEP_ANIMATED_BONES.contains(boneName);
    }

    /**
     * Évalue directement la valeur exacte d'une pile d'axe à l'instant {@code tick}
     * (avec support complet de Molang, des rotations en radians et des courbes Catmull-Rom / Step).
     */
    public static double evaluateAxisFramesAtTick(
            List<Keyframe<IValue>> frames,
            double tick,
            boolean isRotation,
            Axis axis,
            EasingType overrideEasing
    ) {
        KeyframeLocation<Keyframe<IValue>> location = findKeyframeLocation(frames, tick);
        Keyframe<IValue> currentFrame = location.keyframe();
        double startValue = currentFrame.startValue().get();
        double endValue = currentFrame.endValue().get();

        if (isRotation) {
            if (!(currentFrame.startValue() instanceof Constant)) {
                startValue = Math.toRadians(startValue);
                if (axis == Axis.X || axis == Axis.Y) {
                    startValue *= -1.0D;
                }
            }
            if (!(currentFrame.endValue() instanceof Constant)) {
                endValue = Math.toRadians(endValue);
                if (axis == Axis.X || axis == Axis.Y) {
                    endValue *= -1.0D;
                }
            }
        }

        AnimationPoint point = new AnimationPoint(
                currentFrame,
                location.startTick(),
                currentFrame.length(),
                startValue,
                endValue
        );
        return EasingType.lerpWithOverride(point, overrideEasing);
    }

    private static KeyframeLocation<Keyframe<IValue>> findKeyframeLocation(List<Keyframe<IValue>> frames, double ageInTicks) {
        double totalFrameTime = 0.0D;
        for (Keyframe<IValue> frame : frames) {
            totalFrameTime += frame.length();
            if (totalFrameTime > ageInTicks) {
                return new KeyframeLocation<>(frame, ageInTicks - (totalFrameTime - frame.length()));
            }
        }
        return new KeyframeLocation<>(frames.get(frames.size() - 1), ageInTicks);
    }

    public static void setCurrentAnimationLoop(boolean isLoop) {
        CURRENT_ANIMATION_LOOP.set(isLoop);
    }

    public static void clearCurrentAnimationLoop() {
        CURRENT_ANIMATION_LOOP.remove();
    }

    public static boolean isCurrentAnimationLoop() {
        return Boolean.TRUE.equals(CURRENT_ANIMATION_LOOP.get());
    }

    /**
     * Formule exacte de THREE.Interpolations.CatmullRom utilisée par Blockbench via THREE.SplineCurve.
     */
    public static double evaluateCatmullRom(double t, double p0, double p1, double p2, double p3) {
        double v0 = (p2 - p0) * 0.5D;
        double v1 = (p3 - p1) * 0.5D;
        double t2 = t * t;
        double t3 = t * t2;

        return (2.0D * p1 - 2.0D * p2 + v0 + v1) * t3
                + (-3.0D * p1 + 3.0D * p2 - 2.0D * v0 - v1) * t2
                + v0 * t
                + p1;
    }

    public static BoneAnimation[] bakeBoneAnimations(JsonObject bonesObj, boolean isLoop) throws MolangException {
        if (bonesObj == null) {
            return new BoneAnimation[0];
        }
        List<BoneAnimation> animations = new ArrayList<>(bonesObj.size());

        for (Map.Entry<String, JsonElement> entry : bonesObj.entrySet()) {
            JsonElement value = entry.getValue();
            if (value == null || value.isJsonNull() || !value.isJsonObject()) {
                continue;
            }
            String boneName = entry.getKey();
            JsonObject entryObj = value.getAsJsonObject();
            KeyframeStack<Keyframe<IValue>> scaleFrames = buildKeyframeStack(boneName, entryObj.get("scale"), false, isLoop);
            KeyframeStack<Keyframe<IValue>> positionFrames = buildKeyframeStack(boneName, entryObj.get("position"), false, isLoop);
            KeyframeStack<Keyframe<IValue>> rotationFrames = buildKeyframeStack(boneName, entryObj.get("rotation"), true, isLoop);

            animations.add(new BoneAnimation(boneName, rotationFrames, positionFrames, scaleFrames));
        }

        return animations.toArray(new BoneAnimation[0]);
    }

    private static KeyframeStack<Keyframe<IValue>> buildKeyframeStack(
            String boneName,
            JsonElement element,
            boolean isForRotation,
            boolean isLoop
    ) throws MolangException {
        List<ParsedKeyframe> keyframes = parseChannelKeyframes(element);
        if (keyframes.isEmpty()) {
            return new KeyframeStack<>();
        }

        keyframes.sort(Comparator.comparingDouble(ParsedKeyframe::time));

        List<Keyframe<IValue>> xFrames = new ObjectArrayList<>();
        List<Keyframe<IValue>> yFrames = new ObjectArrayList<>();
        List<Keyframe<IValue>> zFrames = new ObjectArrayList<>();

        boolean hasStep = buildAxisFrames(keyframes, 0, isForRotation, isLoop, xFrames);
        hasStep |= buildAxisFrames(keyframes, 1, isForRotation, isLoop, yFrames);
        hasStep |= buildAxisFrames(keyframes, 2, isForRotation, isLoop, zFrames);

        KeyframeStack<Keyframe<IValue>> stack = new KeyframeStack<>(xFrames, yFrames, zFrames);
        if (hasStep) {
            STEP_KEYFRAME_STACKS.add(stack);
            if (boneName != null && !boneName.isEmpty()) {
                STEP_ANIMATED_BONES.add(boneName);
            }
        }
        return stack;
    }

    private static boolean buildAxisFrames(
            List<ParsedKeyframe> keyframes,
            int axis,
            boolean isForRotation,
            boolean isLoop,
            List<Keyframe<IValue>> outFrames
    ) {
        boolean negate = isForRotation && (axis == 0 || axis == 1);
        int count = keyframes.size();
        boolean channelHasStep = false;
        double prevCumulativeTicks = 0.0D;

        for (int i = 0; i < count; i++) {
            ParsedKeyframe current = keyframes.get(i);
            double targetCumulativeTicks = Math.max(prevCumulativeTicks, current.time() * 20.0D);
            double lengthTicks = targetCumulativeTicks - prevCumulativeTicks;
            prevCumulativeTicks = prevCumulativeTicks + lengthTicks;

            if (i == 0) {
                IValue value = toGeckoValue(current.pre()[axis], isForRotation, negate);
                outFrames.add(new Keyframe<>(lengthTicks, value, value, EasingType.LINEAR, List.of()));
                if (current.isStep() || current.discontinuous()) {
                    channelHasStep = true;
                }
                continue;
            }

            ParsedKeyframe before = keyframes.get(i - 1);
            IValue startValue = toGeckoValue(before.post()[axis], isForRotation, negate);
            IValue endValue = toGeckoValue(current.pre()[axis], isForRotation, negate);

            EasingType easingType;
            List<IValue> easingArgs;

            boolean isBedrockStepSegment = (current.discontinuous() || current.hasBedrockPrePost())
                    && vectorsEqual(before.postRaw(), current.preRaw(), before.post(), current.pre());

            if (before.isStep() || isBedrockStepSegment) {
                easingType = HOLD_STEP;
                easingArgs = List.of();
                channelHasStep = true;
            } else if (current.explicitEasing() != null) {
                easingType = current.explicitEasing();
                easingArgs = current.explicitEasingArgs();
                if (easingType == HOLD_STEP) {
                    channelHasStep = true;
                }
            } else if (before.isCatmullRom() || current.isCatmullRom()) {
                int beforeIndex = i - 1;
                ParsedKeyframe beforePlus = (beforeIndex - 1 >= 0) ? keyframes.get(beforeIndex - 1) : null;
                ParsedKeyframe afterPlus = (beforeIndex + 2 < count) ? keyframes.get(beforeIndex + 2) : null;

                if (isLoop && count >= 3) {
                    if (beforePlus == null) {
                        beforePlus = keyframes.get(count - 2);
                    }
                    if (afterPlus == null) {
                        afterPlus = keyframes.get(1);
                    }
                }

                IValue p0 = (beforePlus != null && !before.discontinuous())
                        ? toSplineControlValue(beforePlus.post()[axis], isForRotation, negate)
                        : toSplineControlValue(before.post()[axis], isForRotation, negate);
                IValue p3 = (afterPlus != null && !current.discontinuous())
                        ? toSplineControlValue(afterPlus.pre()[axis], isForRotation, negate)
                        : toSplineControlValue(current.pre()[axis], isForRotation, negate);

                easingType = BLOCKBENCH_CATMULLROM;
                easingArgs = List.of(p0, p3);
            } else {
                easingType = EasingType.LINEAR;
                easingArgs = List.of();
            }

            if (current.discontinuous()) {
                channelHasStep = true;
            }

            outFrames.add(new Keyframe<>(lengthTicks, startValue, endValue, easingType, easingArgs));
        }

        ParsedKeyframe last = keyframes.get(count - 1);
        if (last.discontinuous()) {
            IValue postValue = toGeckoValue(last.post()[axis], isForRotation, negate);
            outFrames.add(new Keyframe<>(0.0D, postValue, postValue, HOLD_STEP, List.of()));
            channelHasStep = true;
        }

        return channelHasStep;
    }

    private static List<ParsedKeyframe> parseChannelKeyframes(JsonElement element) throws MolangException {
        if (element == null || element.isJsonNull()) {
            return List.of();
        }

        if (element instanceof JsonPrimitive primitive) {
            element = scalarToVectorArray(primitive);
        }

        if (element instanceof JsonArray array) {
            MolangValue[] vec = parseVector(array);
            List<ParsedKeyframe> single = new ArrayList<>(1);
            single.add(new ParsedKeyframe(0.0D, array, array, vec, vec, false, false, false, false, null, List.of()));
            return single;
        }

        if (element instanceof JsonObject obj) {
            List<ParsedKeyframe> list = new ArrayList<>();

            for (Map.Entry<String, JsonElement> entry : obj.entrySet()) {
                String key = entry.getKey();
                if (key.equals("easing") || key.equals("easingArgs") || key.equals("lerp_mode")) {
                    continue;
                }
                JsonElement kfVal = entry.getValue();
                if (kfVal == null || kfVal.isJsonNull()) {
                    continue;
                }

                double time = NumberUtils.isCreatable(key) ? Double.parseDouble(key) : 0.0D;
                list.add(parseSingleKeyframe(time, kfVal));
            }

            return list;
        }

        throw new JsonParseException("Invalid object type provided to animation channel, got: " + element);
    }

    private static JsonArray scalarToVectorArray(JsonPrimitive primitive) {
        JsonArray array = new JsonArray(3);
        array.add(primitive);
        array.add(primitive);
        array.add(primitive);
        return array;
    }

    private static ParsedKeyframe parseSingleKeyframe(double time, JsonElement element) throws MolangException {
        if (element instanceof JsonPrimitive primitive) {
            element = scalarToVectorArray(primitive);
        }

        if (element instanceof JsonArray array) {
            MolangValue[] vec = parseVector(array);
            return new ParsedKeyframe(time, array, array, vec, vec, false, false, false, false, null, List.of());
        }

        if (element instanceof JsonObject entryObj) {
            JsonArray preRaw;
            JsonArray postRaw;
            MolangValue[] preVec;
            MolangValue[] postVec;
            boolean discontinuous = false;
            boolean hasPreOrPostField = false;

            if (entryObj.has("vector")) {
                preRaw = extractVectorArray(entryObj.get("vector"));
                postRaw = preRaw;
                preVec = parseVector(preRaw);
                postVec = preVec;
            } else {
                JsonArray preArray = entryObj.has("pre") ? extractVectorArray(entryObj.get("pre")) : null;
                JsonArray postArray = entryObj.has("post") ? extractVectorArray(entryObj.get("post")) : null;
                hasPreOrPostField = (preArray != null || postArray != null);

                if (preArray != null && postArray != null) {
                    preRaw = preArray;
                    postRaw = postArray;
                    preVec = parseVector(preArray);
                    postVec = parseVector(postArray);
                    discontinuous = !vectorsEqual(preArray, postArray, preVec, postVec);
                } else if (postArray != null) {
                    preRaw = postArray;
                    postRaw = postArray;
                    preVec = parseVector(postArray);
                    postVec = preVec;
                } else if (preArray != null) {
                    preRaw = preArray;
                    postRaw = preArray;
                    preVec = parseVector(preArray);
                    postVec = preVec;
                } else {
                    throw new JsonParseException("Invalid keyframe data - expected array, found " + entryObj);
                }
            }

            String lerpMode = getOptionalString(entryObj, "lerp_mode");
            String easingName = getOptionalString(entryObj, "easing");

            boolean isCatmullRom = "catmullrom".equals(lerpMode) || "catmullrom".equals(easingName);
            boolean isStep = "step".equals(lerpMode);
            boolean hasBedrockPrePost = hasPreOrPostField && !isCatmullRom && easingName == null;

            List<IValue> explicitEasingArgs = List.of();
            if (entryObj.has("easingArgs") && entryObj.get("easingArgs").isJsonArray()) {
                JsonArray argsArray = entryObj.getAsJsonArray("easingArgs");
                explicitEasingArgs = new ObjectArrayList<>(argsArray.size());
                for (JsonElement arg : argsArray) {
                    explicitEasingArgs.add(new Constant(arg.getAsDouble()));
                }
            }

            EasingType explicitEasing = null;
            if (easingName != null && !"catmullrom".equals(easingName)) {
                if ("step".equals(easingName) && explicitEasingArgs.isEmpty()) {
                    explicitEasing = HOLD_STEP;
                } else {
                    explicitEasing = EasingType.fromJson(entryObj.get("easing"));
                }
            }

            return new ParsedKeyframe(
                    time,
                    preRaw,
                    postRaw,
                    preVec,
                    postVec,
                    discontinuous,
                    hasBedrockPrePost,
                    isCatmullRom,
                    isStep,
                    explicitEasing,
                    explicitEasingArgs
            );
        }

        throw new JsonParseException("Invalid keyframe element: " + element);
    }

    private static JsonArray extractVectorArray(JsonElement element) {
        if (element == null || element.isJsonNull()) {
            throw new JsonParseException("Expected vector JsonArray, got null");
        }
        if (element instanceof JsonPrimitive primitive) {
            return scalarToVectorArray(primitive);
        }
        if (element.isJsonArray()) {
            return element.getAsJsonArray();
        }
        if (element.isJsonObject()) {
            JsonObject obj = element.getAsJsonObject();
            JsonElement vecEl = obj.get("vector");
            if (vecEl != null && !vecEl.isJsonNull()) {
                if (vecEl.isJsonArray()) {
                    return vecEl.getAsJsonArray();
                }
                if (vecEl instanceof JsonPrimitive prim) {
                    return scalarToVectorArray(prim);
                }
            }
        }
        throw new JsonParseException("Expected vector JsonArray, got: " + element);
    }

    private static MolangValue[] parseVector(JsonArray array) throws MolangException {
        if (array.size() < 3) {
            throw new JsonParseException("Expected 3 elements in keyframe vector, got: " + array);
        }
        return new MolangValue[]{
                MolangParser.parseJson(array.get(0)),
                MolangParser.parseJson(array.get(1)),
                MolangParser.parseJson(array.get(2))
        };
    }

    private static boolean vectorsEqual(JsonArray preArr, JsonArray postArr, MolangValue[] preVec, MolangValue[] postVec) {
        for (int i = 0; i < 3; i++) {
            if (preVec[i].isConstant() && postVec[i].isConstant()) {
                if (Math.abs(preVec[i].get() - postVec[i].get()) > 1e-9D) {
                    return false;
                }
            } else if (!preArr.get(i).equals(postArr.get(i))) {
                return false;
            }
        }
        return true;
    }

    private static String getOptionalString(JsonObject obj, String member) {
        if (!obj.has(member)) {
            return null;
        }
        JsonElement el = obj.get(member);
        if (el != null && el.isJsonPrimitive() && el.getAsJsonPrimitive().isString()) {
            return el.getAsString().toLowerCase(Locale.ROOT);
        }
        return null;
    }

    private static IValue toGeckoValue(MolangValue raw, boolean isForRotation, boolean negate) {
        if (isForRotation && raw.isConstant()) {
            return new Constant(Math.toRadians(negate ? -raw.get() : raw.get()));
        }
        return raw;
    }

    private static IValue toSplineControlValue(MolangValue raw, boolean isForRotation, boolean negate) {
        if (!isForRotation) {
            return raw;
        }
        if (raw.isConstant()) {
            return new Constant(Math.toRadians(negate ? -raw.get() : raw.get()));
        }
        return () -> Math.toRadians(negate ? -raw.get() : raw.get());
    }

    private record ParsedKeyframe(
            double time,
            JsonArray preRaw,
            JsonArray postRaw,
            MolangValue[] pre,
            MolangValue[] post,
            boolean discontinuous,
            boolean hasBedrockPrePost,
            boolean isCatmullRom,
            boolean isStep,
            EasingType explicitEasing,
            List<IValue> explicitEasingArgs
    ) {
    }
}
