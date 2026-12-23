package net.mario.mario_overworld.client.model;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.mario.mario_overworld.Mario_overworld;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import org.jetbrains.annotations.Nullable;

import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chargeur automatique de Locators Blockbench depuis tous les fichiers {@code geo/**&#47;*.geo.json}.
 * GeckoLib ignore le champ {@code "locators"} dans ses BakedGeoModel : cette classe le rend accessible
 * par modèle et par bone pour n'importe quel bloc, item ou entité du mod.
 */
@Environment(EnvType.CLIENT)
public final class BlockbenchLocatorLoader
        extends SimplePreparableReloadListener<Map<ResourceLocation, Map<String, List<BlockbenchLocator>>>> {

    public static final BlockbenchLocatorLoader INSTANCE = new BlockbenchLocatorLoader();

    // Map<geoModelLocation, Map<boneName, List<BlockbenchLocator>>>
    private static final Map<ResourceLocation, Map<String, List<BlockbenchLocator>>> LOCATORS_BY_MODEL =
            new ConcurrentHashMap<>();
    private static volatile boolean initialized = false;

    private BlockbenchLocatorLoader() {
    }

    @Override
    protected Map<ResourceLocation, Map<String, List<BlockbenchLocator>>> prepare(
            ResourceManager resourceManager,
            ProfilerFiller profiler
    ) {
        return loadAll(resourceManager);
    }

    @Override
    protected void apply(
            Map<ResourceLocation, Map<String, List<BlockbenchLocator>>> prepared,
            ResourceManager resourceManager,
            ProfilerFiller profiler
    ) {
        LOCATORS_BY_MODEL.clear();
        LOCATORS_BY_MODEL.putAll(prepared);
        initialized = true;
        int totalLocators = prepared.values().stream()
                .flatMap(m -> m.values().stream())
                .mapToInt(List::size)
                .sum();
        Mario_overworld.LOGGER.info("Loaded {} Blockbench locator(s) across {} geo model(s).", totalLocators, prepared.size());
    }

    public static List<BlockbenchLocator> getLocatorsForBone(ResourceLocation geoModelLocation, String boneName) {
        ensureLoaded();
        Map<String, List<BlockbenchLocator>> byBone = LOCATORS_BY_MODEL.get(geoModelLocation);
        if (byBone == null) {
            return List.of();
        }
        return byBone.getOrDefault(boneName, List.of());
    }

    public static @Nullable BlockbenchLocator getLocator(ResourceLocation geoModelLocation, String locatorName) {
        ensureLoaded();
        Map<String, List<BlockbenchLocator>> byBone = LOCATORS_BY_MODEL.get(geoModelLocation);
        if (byBone == null) {
            return null;
        }
        for (List<BlockbenchLocator> list : byBone.values()) {
            for (BlockbenchLocator locator : list) {
                if (locator.name().equals(locatorName)) {
                    return locator;
                }
            }
        }
        return null;
    }

    private static void ensureLoaded() {
        if (!initialized) {
            synchronized (LOCATORS_BY_MODEL) {
                if (!initialized) {
                    Minecraft mc = Minecraft.getInstance();
                    if (mc != null && mc.getResourceManager() != null) {
                        LOCATORS_BY_MODEL.clear();
                        LOCATORS_BY_MODEL.putAll(loadAll(mc.getResourceManager()));
                        initialized = true;
                    }
                }
            }
        }
    }

    private static Map<ResourceLocation, Map<String, List<BlockbenchLocator>>> loadAll(ResourceManager resourceManager) {
        Map<ResourceLocation, Map<String, List<BlockbenchLocator>>> result = new HashMap<>();
        Map<ResourceLocation, Resource> resources = resourceManager.listResources(
                "geo",
                loc -> loc.getPath().endsWith(".geo.json")
        );

        for (Map.Entry<ResourceLocation, Resource> entry : resources.entrySet()) {
            ResourceLocation modelLoc = entry.getKey();
            try (Reader reader = new InputStreamReader(entry.getValue().open(), StandardCharsets.UTF_8)) {
                JsonElement parsed = JsonParser.parseReader(reader);
                if (!parsed.isJsonObject()) {
                    continue;
                }
                Map<String, List<BlockbenchLocator>> byBone = parseGeoJson(parsed.getAsJsonObject());
                if (!byBone.isEmpty()) {
                    result.put(modelLoc, Collections.unmodifiableMap(byBone));
                }
            } catch (Exception e) {
                Mario_overworld.LOGGER.warn("Failed to parse Blockbench locators in {}: {}", modelLoc, e.getMessage());
            }
        }
        return result;
    }

    private static Map<String, List<BlockbenchLocator>> parseGeoJson(JsonObject root) {
        Map<String, List<BlockbenchLocator>> byBone = new HashMap<>();
        JsonArray geometries = root.getAsJsonArray("minecraft:geometry");
        if (geometries == null) {
            return byBone;
        }
        for (JsonElement geoEl : geometries) {
            if (!geoEl.isJsonObject()) {
                continue;
            }
            JsonArray bones = geoEl.getAsJsonObject().getAsJsonArray("bones");
            if (bones == null) {
                continue;
            }
            for (JsonElement boneEl : bones) {
                if (!boneEl.isJsonObject()) {
                    continue;
                }
                JsonObject boneObj = boneEl.getAsJsonObject();
                if (!boneObj.has("name") || !boneObj.has("locators")) {
                    continue;
                }
                String boneName = boneObj.get("name").getAsString();
                JsonObject locatorsObj = boneObj.getAsJsonObject("locators");
                if (locatorsObj == null) {
                    continue;
                }

                List<BlockbenchLocator> boneLocators = new ArrayList<>();
                for (Map.Entry<String, JsonElement> locEntry : locatorsObj.entrySet()) {
                    BlockbenchLocator locator = parseLocatorEntry(locEntry.getKey(), boneName, locEntry.getValue());
                    if (locator != null) {
                        boneLocators.add(locator);
                    }
                }
                if (!boneLocators.isEmpty()) {
                    byBone.put(boneName, Collections.unmodifiableList(boneLocators));
                }
            }
        }
        return byBone;
    }

    private static @Nullable BlockbenchLocator parseLocatorEntry(String name, String boneName, JsonElement value) {
        if (value.isJsonArray()) {
            JsonArray arr = value.getAsJsonArray();
            if (arr.size() >= 3) {
                return new BlockbenchLocator(
                        name, boneName,
                        arr.get(0).getAsFloat(),
                        arr.get(1).getAsFloat(),
                        arr.get(2).getAsFloat(),
                        0.0F, 0.0F, 0.0F
                );
            }
        } else if (value.isJsonObject()) {
            JsonObject obj = value.getAsJsonObject();
            JsonArray offset = obj.getAsJsonArray("offset");
            if (offset != null && offset.size() >= 3) {
                float rx = 0.0F, ry = 0.0F, rz = 0.0F;
                JsonArray rot = obj.getAsJsonArray("rotation");
                if (rot != null && rot.size() >= 3) {
                    rx = rot.get(0).getAsFloat();
                    ry = rot.get(1).getAsFloat();
                    rz = rot.get(2).getAsFloat();
                }
                return new BlockbenchLocator(
                        name, boneName,
                        offset.get(0).getAsFloat(),
                        offset.get(1).getAsFloat(),
                        offset.get(2).getAsFloat(),
                        rx, ry, rz
                );
            }
        }
        return null;
    }
}
