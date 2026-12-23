package net.mario.mario_overworld.client.particle.snowstorm;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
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
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Charge et met en cache les définitions Snowstorm (.particle.json) depuis assets/<ns>/particles/.
 */
@Environment(EnvType.CLIENT)
public final class SnowstormParticleLoader extends SimplePreparableReloadListener<Map<ResourceLocation, SnowstormParticleDefinition>> {
    private static final Gson GSON = new Gson();
    private static final Map<ResourceLocation, SnowstormParticleDefinition> DEFINITIONS = new ConcurrentHashMap<>();

    public static final SnowstormParticleLoader INSTANCE = new SnowstormParticleLoader();

    private SnowstormParticleLoader() {
    }

    @Override
    protected Map<ResourceLocation, SnowstormParticleDefinition> prepare(ResourceManager resourceManager, ProfilerFiller profiler) {
        return loadAll(resourceManager);
    }

    @Override
    protected void apply(Map<ResourceLocation, SnowstormParticleDefinition> prepared, ResourceManager resourceManager, ProfilerFiller profiler) {
        DEFINITIONS.clear();
        DEFINITIONS.putAll(prepared);
        SnowstormParticleManager.clearAll();
        Mario_overworld.LOGGER.info("Loaded {} Snowstorm particle definitions.", DEFINITIONS.size());
    }

    public static @Nullable SnowstormParticleDefinition get(ResourceLocation id) {
        if (DEFINITIONS.isEmpty()) {
            synchronized (DEFINITIONS) {
                if (DEFINITIONS.isEmpty()) {
                    Minecraft mc = Minecraft.getInstance();
                    if (mc != null && mc.getResourceManager() != null) {
                        DEFINITIONS.putAll(loadAll(mc.getResourceManager()));
                    }
                }
            }
        }
        return DEFINITIONS.get(id);
    }

    private static Map<ResourceLocation, SnowstormParticleDefinition> loadAll(ResourceManager resourceManager) {
        Map<ResourceLocation, SnowstormParticleDefinition> loaded = new HashMap<>();
        Map<ResourceLocation, Resource> resources = resourceManager.listResources(
                "particles",
                loc -> loc.getPath().endsWith(".particle.json")
        );
        for (Map.Entry<ResourceLocation, Resource> entry : resources.entrySet()) {
            ResourceLocation fileLoc = entry.getKey();
            try (Reader reader = new InputStreamReader(entry.getValue().open(), StandardCharsets.UTF_8)) {
                JsonObject json = GSON.fromJson(reader, JsonObject.class);
                if (json == null) {
                    Mario_overworld.LOGGER.warn("Ignoring empty Snowstorm particle JSON {}", fileLoc);
                    continue;
                }
                SnowstormParticleDefinition def = SnowstormParticleDefinition.fromJson(json, fileLoc.getNamespace());

                String path = fileLoc.getPath();
                String shortName = path.substring("particles/".length(), path.length() - ".particle.json".length());
                ResourceLocation fileId = new ResourceLocation(fileLoc.getNamespace(), shortName);
                loaded.put(fileId, def);

                if (def.identifier != null && def.identifier.contains(":")) {
                    ResourceLocation declaredId = ResourceLocation.tryParse(def.identifier);
                    if (declaredId != null) {
                        loaded.put(declaredId, def);
                    }
                }
            } catch (Exception e) {
                Mario_overworld.LOGGER.error("Failed to load Snowstorm particle {}", fileLoc, e);
            }
        }
        return loaded;
    }
}
