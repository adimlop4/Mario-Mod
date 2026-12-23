package net.mario.mario_overworld.client.particle.snowstorm;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.mario.mario_overworld.Mario_overworld;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * Définition complète d'un effet de particule Snowstorm (.particle.json, Bedrock 1.10.0).
 */
@Environment(EnvType.CLIENT)
public final class SnowstormParticleDefinition {
    public enum MaterialType {
        ALPHA,
        BLEND,
        ADD
    }

    public enum EmitterShape {
        POINT,
        SPHERE
    }

    public record ColorStop(float stop, float r, float g, float b, float a) {
    }

    public final String identifier;
    public final MaterialType material;
    public final ResourceLocation texture;

    // Émetteur
    public final boolean instantRate;
    public final MolangExpr spawnRate;
    public final int maxParticles;
    public final boolean looping;
    public final float activeTime;
    public final float sleepTime;
    public final EmitterShape shape;
    public final MolangExpr[] shapeOffset;
    public final MolangExpr shapeRadius;
    public final boolean surfaceOnly;
    public final String shapeDirectionMode;
    public final MolangExpr[] shapeDirectionVec;

    // Particule : durée de vie & mouvement
    public final MolangExpr maxLifetime;
    public final MolangExpr[] initialSpeed;
    public final boolean initialSpeedIsVector;
    public final MolangExpr initialRotation;
    public final MolangExpr initialRotationRate;
    public final MolangExpr[] linearAcceleration;
    public final MolangExpr linearDrag;
    public final MolangExpr rotationAcceleration;
    public final MolangExpr rotationDrag;

    // Tourbillon optionnel autour du support (mario:particle_motion_swirl)
    public final float swirlTangentSpeed;
    public final float swirlRadialPull;
    public final float swirlTurbulence;
    public final float swirlOrbitRadius;

    // Apparence billboard & UV / flipbook
    public final MolangExpr sizeX;
    public final MolangExpr sizeY;
    public final int textureWidth;
    public final int textureHeight;
    public final float uvX;
    public final float uvY;
    public final float uvWidth;
    public final float uvHeight;
    public final boolean flipbook;
    public final float flipbookStepX;
    public final float flipbookStepY;
    public final float flipbookFps;
    public final int flipbookMaxFrame;
    public final boolean flipbookStretchToLifetime;
    public final boolean flipbookLoop;

    // Couleur / dégradé
    public final MolangExpr tintInterpolant;
    public final List<ColorStop> colorGradient;

    private SnowstormParticleDefinition(
            String identifier,
            MaterialType material,
            ResourceLocation texture,
            boolean instantRate,
            MolangExpr spawnRate,
            int maxParticles,
            boolean looping,
            float activeTime,
            float sleepTime,
            EmitterShape shape,
            MolangExpr[] shapeOffset,
            MolangExpr shapeRadius,
            boolean surfaceOnly,
            String shapeDirectionMode,
            MolangExpr[] shapeDirectionVec,
            MolangExpr maxLifetime,
            MolangExpr[] initialSpeed,
            boolean initialSpeedIsVector,
            MolangExpr initialRotation,
            MolangExpr initialRotationRate,
            MolangExpr[] linearAcceleration,
            MolangExpr linearDrag,
            MolangExpr rotationAcceleration,
            MolangExpr rotationDrag,
            float swirlTangentSpeed,
            float swirlRadialPull,
            float swirlTurbulence,
            float swirlOrbitRadius,
            MolangExpr sizeX,
            MolangExpr sizeY,
            int textureWidth,
            int textureHeight,
            float uvX,
            float uvY,
            float uvWidth,
            float uvHeight,
            boolean flipbook,
            float flipbookStepX,
            float flipbookStepY,
            float flipbookFps,
            int flipbookMaxFrame,
            boolean flipbookStretchToLifetime,
            boolean flipbookLoop,
            MolangExpr tintInterpolant,
            List<ColorStop> colorGradient
    ) {
        this.identifier = identifier;
        this.material = material;
        this.texture = texture;
        this.instantRate = instantRate;
        this.spawnRate = spawnRate;
        this.maxParticles = maxParticles;
        this.looping = looping;
        this.activeTime = activeTime;
        this.sleepTime = sleepTime;
        this.shape = shape;
        this.shapeOffset = shapeOffset;
        this.shapeRadius = shapeRadius;
        this.surfaceOnly = surfaceOnly;
        this.shapeDirectionMode = shapeDirectionMode;
        this.shapeDirectionVec = shapeDirectionVec;
        this.maxLifetime = maxLifetime;
        this.initialSpeed = initialSpeed;
        this.initialSpeedIsVector = initialSpeedIsVector;
        this.initialRotation = initialRotation;
        this.initialRotationRate = initialRotationRate;
        this.linearAcceleration = linearAcceleration;
        this.linearDrag = linearDrag;
        this.rotationAcceleration = rotationAcceleration;
        this.rotationDrag = rotationDrag;
        this.swirlTangentSpeed = swirlTangentSpeed;
        this.swirlRadialPull = swirlRadialPull;
        this.swirlTurbulence = swirlTurbulence;
        this.swirlOrbitRadius = swirlOrbitRadius;
        this.sizeX = sizeX;
        this.sizeY = sizeY;
        this.textureWidth = textureWidth;
        this.textureHeight = textureHeight;
        this.uvX = uvX;
        this.uvY = uvY;
        this.uvWidth = uvWidth;
        this.uvHeight = uvHeight;
        this.flipbook = flipbook;
        this.flipbookStepX = flipbookStepX;
        this.flipbookStepY = flipbookStepY;
        this.flipbookFps = flipbookFps;
        this.flipbookMaxFrame = flipbookMaxFrame;
        this.flipbookStretchToLifetime = flipbookStretchToLifetime;
        this.flipbookLoop = flipbookLoop;
        this.tintInterpolant = tintInterpolant;
        this.colorGradient = colorGradient;
    }

    public static SnowstormParticleDefinition fromJson(JsonObject root, String defaultNamespace) {
        if (root == null) {
            root = new JsonObject();
        }
        JsonObject effect = (root.has("particle_effect") && root.get("particle_effect").isJsonObject())
                ? root.getAsJsonObject("particle_effect")
                : root;
        JsonObject desc = (effect.has("description") && effect.get("description").isJsonObject())
                ? effect.getAsJsonObject("description")
                : new JsonObject();
        String identifier = (desc.has("identifier") && desc.get("identifier").isJsonPrimitive())
                ? desc.get("identifier").getAsString()
                : defaultNamespace + ":unknown";

        MaterialType material = MaterialType.BLEND;
        ResourceLocation texture = Mario_overworld.id("textures/particle/snowstorm_flame.png");
        if (desc.has("basic_render_parameters")) {
            JsonObject renderParams = desc.getAsJsonObject("basic_render_parameters");
            if (renderParams.has("material")) {
                String mat = renderParams.get("material").getAsString();
                if (mat.contains("add")) {
                    material = MaterialType.ADD;
                } else if (mat.contains("alpha")) {
                    material = MaterialType.ALPHA;
                } else {
                    material = MaterialType.BLEND;
                }
            }
            if (renderParams.has("texture")) {
                texture = resolveTextureLocation(renderParams.get("texture").getAsString(), defaultNamespace);
            }
        }

        JsonObject comp = effect.has("components") ? effect.getAsJsonObject("components") : new JsonObject();

        boolean instantRate = comp.has("minecraft:emitter_rate_instant");
        MolangExpr spawnRate = MolangExpr.constant(20.0F);
        int maxParticles = 64;
        if (instantRate) {
            JsonObject rate = comp.getAsJsonObject("minecraft:emitter_rate_instant");
            spawnRate = MolangExpr.parse(rate.get("num_particles"), MolangExpr.constant(16.0F));
            maxParticles = 128;
        } else if (comp.has("minecraft:emitter_rate_steady")) {
            JsonObject rate = comp.getAsJsonObject("minecraft:emitter_rate_steady");
            spawnRate = MolangExpr.parse(rate.get("spawn_rate"), MolangExpr.constant(20.0F));
            if (rate.has("max_particles")) {
                maxParticles = Math.max(1, rate.get("max_particles").getAsInt());
            }
        }

        boolean looping = true;
        float activeTime = 1.0F;
        float sleepTime = 0.0F;
        if (comp.has("minecraft:emitter_lifetime_once")) {
            looping = false;
            JsonObject lt = comp.getAsJsonObject("minecraft:emitter_lifetime_once");
            if (lt.has("active_time")) {
                activeTime = Math.max(0.05F, lt.get("active_time").getAsFloat());
            }
        } else if (comp.has("minecraft:emitter_lifetime_looping")) {
            looping = true;
            JsonObject lt = comp.getAsJsonObject("minecraft:emitter_lifetime_looping");
            if (lt.has("active_time")) {
                activeTime = Math.max(0.05F, lt.get("active_time").getAsFloat());
            }
            if (lt.has("sleep_time")) {
                sleepTime = Math.max(0.0F, lt.get("sleep_time").getAsFloat());
            }
        }

        EmitterShape shape = EmitterShape.POINT;
        MolangExpr[] shapeOffset = new MolangExpr[]{MolangExpr.ZERO, MolangExpr.ZERO, MolangExpr.ZERO};
        MolangExpr shapeRadius = MolangExpr.constant(0.25F);
        boolean surfaceOnly = false;
        String shapeDirectionMode = "outwards";
        MolangExpr[] shapeDirectionVec = null;
        if (comp.has("minecraft:emitter_shape_sphere")) {
            shape = EmitterShape.SPHERE;
            JsonObject sp = comp.getAsJsonObject("minecraft:emitter_shape_sphere");
            shapeOffset = parseVec3(sp.get("offset"), shapeOffset);
            shapeRadius = MolangExpr.parse(sp.get("radius"), shapeRadius);
            surfaceOnly = sp.has("surface_only") && sp.get("surface_only").getAsBoolean();
            if (sp.has("direction")) {
                JsonElement dirEl = sp.get("direction");
                if (dirEl.isJsonArray()) {
                    shapeDirectionMode = "vector";
                    shapeDirectionVec = parseVec3(dirEl, new MolangExpr[]{MolangExpr.ZERO, MolangExpr.ONE, MolangExpr.ZERO});
                } else {
                    shapeDirectionMode = dirEl.getAsString();
                }
            }
        } else if (comp.has("minecraft:emitter_shape_point")) {
            shape = EmitterShape.POINT;
            JsonObject pt = comp.getAsJsonObject("minecraft:emitter_shape_point");
            shapeOffset = parseVec3(pt.get("offset"), shapeOffset);
            if (pt.has("direction") && pt.get("direction").isJsonArray()) {
                shapeDirectionMode = "vector";
                shapeDirectionVec = parseVec3(pt.get("direction"), new MolangExpr[]{MolangExpr.ZERO, MolangExpr.ONE, MolangExpr.ZERO});
            }
        }

        MolangExpr maxLifetime = MolangExpr.constant(0.5F);
        if (comp.has("minecraft:particle_lifetime_expression")) {
            JsonObject lt = comp.getAsJsonObject("minecraft:particle_lifetime_expression");
            maxLifetime = MolangExpr.parse(lt.get("max_lifetime"), maxLifetime);
        }

        MolangExpr[] initialSpeed = new MolangExpr[]{MolangExpr.constant(1.0F), MolangExpr.ZERO, MolangExpr.ZERO};
        boolean initialSpeedIsVector = false;
        if (comp.has("minecraft:particle_initial_speed")) {
            JsonElement spEl = comp.get("minecraft:particle_initial_speed");
            if (spEl.isJsonArray()) {
                initialSpeed = parseVec3(spEl, initialSpeed);
                initialSpeedIsVector = true;
            } else {
                initialSpeed[0] = MolangExpr.parse(spEl, initialSpeed[0]);
            }
        }

        MolangExpr initialRotation = MolangExpr.ZERO;
        MolangExpr initialRotationRate = MolangExpr.ZERO;
        if (comp.has("minecraft:particle_initial_spin")) {
            JsonObject spin = comp.getAsJsonObject("minecraft:particle_initial_spin");
            initialRotation = MolangExpr.parse(spin.get("rotation"), MolangExpr.ZERO);
            initialRotationRate = MolangExpr.parse(spin.get("rotation_rate"), MolangExpr.ZERO);
        }

        MolangExpr[] linearAcc = new MolangExpr[]{MolangExpr.ZERO, MolangExpr.ZERO, MolangExpr.ZERO};
        MolangExpr linearDrag = MolangExpr.ZERO;
        MolangExpr rotAcc = MolangExpr.ZERO;
        MolangExpr rotDrag = MolangExpr.ZERO;
        if (comp.has("minecraft:particle_motion_dynamic")) {
            JsonObject dyn = comp.getAsJsonObject("minecraft:particle_motion_dynamic");
            linearAcc = parseVec3(dyn.get("linear_acceleration"), linearAcc);
            linearDrag = MolangExpr.parse(dyn.get("linear_drag_coefficient"), MolangExpr.ZERO);
            rotAcc = MolangExpr.parse(dyn.get("rotation_acceleration"), MolangExpr.ZERO);
            rotDrag = MolangExpr.parse(dyn.get("rotation_drag_coefficient"), MolangExpr.ZERO);
        }

        float swirlTangent = 0.0F;
        float swirlRadial = 0.0F;
        float swirlTurb = 0.0F;
        float swirlOrbit = 0.25F;
        if (comp.has("mario:particle_motion_swirl")) {
            JsonObject sw = comp.getAsJsonObject("mario:particle_motion_swirl");
            swirlTangent = sw.has("tangent_speed") ? sw.get("tangent_speed").getAsFloat() : 0.0F;
            swirlRadial = sw.has("radial_pull") ? sw.get("radial_pull").getAsFloat() : 0.0F;
            swirlTurb = sw.has("turbulence") ? sw.get("turbulence").getAsFloat() : 0.0F;
            swirlOrbit = sw.has("orbit_radius") ? sw.get("orbit_radius").getAsFloat() : 0.25F;
        }

        MolangExpr sizeX = MolangExpr.constant(0.15F);
        MolangExpr sizeY = MolangExpr.constant(0.15F);
        int texW = 16;
        int texH = 16;
        float uvX = 0.0F;
        float uvY = 0.0F;
        float uvW = 16.0F;
        float uvH = 16.0F;
        boolean flipbook = false;
        float fbStepX = 0.0F;
        float fbStepY = 0.0F;
        float fbFps = 8.0F;
        int fbMaxFrame = 1;
        boolean fbStretch = false;
        boolean fbLoop = false;

        if (comp.has("minecraft:particle_appearance_billboard")) {
            JsonObject bb = comp.getAsJsonObject("minecraft:particle_appearance_billboard");
            if (bb.has("size") && bb.get("size").isJsonArray()) {
                JsonArray arr = bb.getAsJsonArray("size");
                if (arr.size() >= 2) {
                    sizeX = MolangExpr.parse(arr.get(0), sizeX);
                    sizeY = MolangExpr.parse(arr.get(1), sizeY);
                }
            }
            if (bb.has("uv")) {
                JsonObject uvObj = bb.getAsJsonObject("uv");
                texW = uvObj.has("texture_width") ? Math.max(1, uvObj.get("texture_width").getAsInt()) : 16;
                texH = uvObj.has("texture_height") ? Math.max(1, uvObj.get("texture_height").getAsInt()) : 16;
                uvW = texW;
                uvH = texH;
                if (uvObj.has("uv") && uvObj.get("uv").isJsonArray()) {
                    JsonArray uvArr = uvObj.getAsJsonArray("uv");
                    if (uvArr.size() >= 2) {
                        uvX = uvArr.get(0).getAsFloat();
                        uvY = uvArr.get(1).getAsFloat();
                    }
                }
                if (uvObj.has("uv_size") && uvObj.get("uv_size").isJsonArray()) {
                    JsonArray sizeArr = uvObj.getAsJsonArray("uv_size");
                    if (sizeArr.size() >= 2) {
                        uvW = sizeArr.get(0).getAsFloat();
                        uvH = sizeArr.get(1).getAsFloat();
                    }
                }
                if (uvObj.has("flipbook")) {
                    flipbook = true;
                    JsonObject fb = uvObj.getAsJsonObject("flipbook");
                    if (fb.has("base_UV") && fb.get("base_UV").isJsonArray()) {
                        JsonArray bArr = fb.getAsJsonArray("base_UV");
                        if (bArr.size() >= 2) {
                            uvX = bArr.get(0).getAsFloat();
                            uvY = bArr.get(1).getAsFloat();
                        }
                    }
                    if (fb.has("size_UV") && fb.get("size_UV").isJsonArray()) {
                        JsonArray sArr = fb.getAsJsonArray("size_UV");
                        if (sArr.size() >= 2) {
                            uvW = sArr.get(0).getAsFloat();
                            uvH = sArr.get(1).getAsFloat();
                        }
                    }
                    if (fb.has("step_UV") && fb.get("step_UV").isJsonArray()) {
                        JsonArray stArr = fb.getAsJsonArray("step_UV");
                        if (stArr.size() >= 2) {
                            fbStepX = stArr.get(0).getAsFloat();
                            fbStepY = stArr.get(1).getAsFloat();
                        }
                    }
                    fbFps = fb.has("frames_per_second") ? fb.get("frames_per_second").getAsFloat() : 8.0F;
                    fbMaxFrame = fb.has("max_frame") ? Math.max(1, fb.get("max_frame").getAsInt()) : 1;
                    fbStretch = fb.has("stretch_to_lifetime") && fb.get("stretch_to_lifetime").getAsBoolean();
                    fbLoop = fb.has("loop") && fb.get("loop").getAsBoolean();
                }
            }
        }

        MolangExpr tintInterpolant = MolangExpr.ZERO;
        List<ColorStop> gradient = new ArrayList<>();
        if (comp.has("minecraft:particle_appearance_tinting")) {
            JsonObject tint = comp.getAsJsonObject("minecraft:particle_appearance_tinting");
            if (tint.has("color")) {
                JsonElement colEl = tint.get("color");
                if (colEl.isJsonObject()) {
                    JsonObject colObj = colEl.getAsJsonObject();
                    tintInterpolant = MolangExpr.parse(colObj.get("interpolant"), MolangExpr.ZERO);
                    if (colObj.has("gradient") && colObj.get("gradient") != null && !colObj.get("gradient").isJsonNull()) {
                        JsonElement gradEl = colObj.get("gradient");
                        if (gradEl.isJsonObject()) {
                            for (Map.Entry<String, JsonElement> entry : gradEl.getAsJsonObject().entrySet()) {
                                try {
                                    float stop = Float.parseFloat(entry.getKey());
                                    float[] rgba = parseColor(entry.getValue());
                                    gradient.add(new ColorStop(stop, rgba[0], rgba[1], rgba[2], rgba[3]));
                                } catch (NumberFormatException ignored) {
                                }
                            }
                            gradient.sort(Comparator.comparingDouble(ColorStop::stop));
                        } else if (gradEl.isJsonArray()) {
                            JsonArray arr = gradEl.getAsJsonArray();
                            int len = arr.size();
                            for (int i = 0; i < len; i++) {
                                float stop = len > 1 ? (i / (float) (len - 1)) : 0.0F;
                                float[] rgba = parseColor(arr.get(i));
                                gradient.add(new ColorStop(stop, rgba[0], rgba[1], rgba[2], rgba[3]));
                            }
                        }
                    }
                } else {
                    float[] rgba = parseColor(colEl);
                    gradient.add(new ColorStop(0.0F, rgba[0], rgba[1], rgba[2], rgba[3]));
                }
            }
        }
        if (gradient.isEmpty()) {
            gradient.add(new ColorStop(0.0F, 1.0F, 1.0F, 1.0F, 1.0F));
        }

        return new SnowstormParticleDefinition(
                identifier,
                material,
                texture,
                instantRate,
                spawnRate,
                maxParticles,
                looping,
                activeTime,
                sleepTime,
                shape,
                shapeOffset,
                shapeRadius,
                surfaceOnly,
                shapeDirectionMode,
                shapeDirectionVec,
                maxLifetime,
                initialSpeed,
                initialSpeedIsVector,
                initialRotation,
                initialRotationRate,
                linearAcc,
                linearDrag,
                rotAcc,
                rotDrag,
                swirlTangent,
                swirlRadial,
                swirlTurb,
                swirlOrbit,
                sizeX,
                sizeY,
                texW,
                texH,
                uvX,
                uvY,
                uvW,
                uvH,
                flipbook,
                fbStepX,
                fbStepY,
                fbFps,
                fbMaxFrame,
                fbStretch,
                fbLoop,
                tintInterpolant,
                gradient
        );
    }

    public float[] sampleColor(float t) {
        if (this.colorGradient.size() == 1) {
            ColorStop s = this.colorGradient.get(0);
            return new float[]{s.r, s.g, s.b, s.a};
        }
        float clamped = Mth.clamp(t, 0.0F, 1.0F);
        ColorStop first = this.colorGradient.get(0);
        if (clamped <= first.stop) {
            return new float[]{first.r, first.g, first.b, first.a};
        }
        for (int i = 0; i < this.colorGradient.size() - 1; i++) {
            ColorStop a = this.colorGradient.get(i);
            ColorStop b = this.colorGradient.get(i + 1);
            if (clamped <= b.stop) {
                float span = Math.max(1.0E-5F, b.stop - a.stop);
                float f = (clamped - a.stop) / span;
                return new float[]{
                        Mth.lerp(f, a.r, b.r),
                        Mth.lerp(f, a.g, b.g),
                        Mth.lerp(f, a.b, b.b),
                        Mth.lerp(f, a.a, b.a)
                };
            }
        }
        ColorStop last = this.colorGradient.get(this.colorGradient.size() - 1);
        return new float[]{last.r, last.g, last.b, last.a};
    }

    private static ResourceLocation resolveTextureLocation(String raw, String defaultNamespace) {
        String ns = defaultNamespace;
        String path = raw;
        int colon = raw.indexOf(':');
        if (colon >= 0) {
            ns = raw.substring(0, colon);
            path = raw.substring(colon + 1);
        }
        if (!path.endsWith(".png")) {
            path = path + ".png";
        }
        return new ResourceLocation(ns, path);
    }

    private static MolangExpr[] parseVec3(JsonElement el, MolangExpr[] fallback) {
        if (el == null || !el.isJsonArray()) {
            return fallback;
        }
        JsonArray arr = el.getAsJsonArray();
        if (arr.size() < 3) {
            return fallback;
        }
        return new MolangExpr[]{
                MolangExpr.parse(arr.get(0), fallback[0]),
                MolangExpr.parse(arr.get(1), fallback[1]),
                MolangExpr.parse(arr.get(2), fallback[2])
        };
    }

    private static float[] parseColor(JsonElement el) {
        if (el.isJsonPrimitive() && el.getAsJsonPrimitive().isString()) {
            String hex = el.getAsString().trim();
            if (hex.startsWith("#")) {
                hex = hex.substring(1);
            }
            if (hex.length() == 6) {
                int rgb = Integer.parseUnsignedInt(hex, 16);
                return new float[]{
                        ((rgb >> 16) & 0xFF) / 255.0F,
                        ((rgb >> 8) & 0xFF) / 255.0F,
                        (rgb & 0xFF) / 255.0F,
                        1.0F
                };
            }
            if (hex.length() == 8) {
                long argb = Long.parseLong(hex, 16);
                return new float[]{
                        ((argb >> 16) & 0xFF) / 255.0F,
                        ((argb >> 8) & 0xFF) / 255.0F,
                        (argb & 0xFF) / 255.0F,
                        ((argb >> 24) & 0xFF) / 255.0F
                };
            }
        } else if (el.isJsonArray()) {
            JsonArray arr = el.getAsJsonArray();
            if (arr.size() >= 3) {
                float r = arr.get(0).getAsFloat();
                float g = arr.get(1).getAsFloat();
                float b = arr.get(2).getAsFloat();
                float a = arr.size() >= 4 ? arr.get(3).getAsFloat() : 1.0F;
                if (r > 1.0F || g > 1.0F || b > 1.0F || a > 1.0F) {
                    r /= 255.0F;
                    g /= 255.0F;
                    b /= 255.0F;
                    if (arr.size() >= 4) {
                        a /= 255.0F;
                    }
                }
                return new float[]{r, g, b, a};
            }
        }
        return new float[]{1.0F, 1.0F, 1.0F, 1.0F};
    }
}
