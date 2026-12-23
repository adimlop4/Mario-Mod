package net.mario.mario_overworld.data;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import net.mario.mario_overworld.Mario_overworld;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;

/**
 * Chargeur automatique du fichier assets/mario_overworld/mobs.json.
 */
public final class MobCatalogLoader {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String MOBS_JSON_PATH = "/assets/" + Mario_overworld.MOD_ID + "/mobs.json";

    private static List<MobDefinition> cachedDefinitions = null;

    private MobCatalogLoader() {
    }

    public static class MobCatalogFile {
        public List<MobDefinition> mobs = new ArrayList<>();
    }

    public static synchronized List<MobDefinition> getDefinitions() {
        if (cachedDefinitions != null) {
            return cachedDefinitions;
        }

        List<MobDefinition> loaded = new ArrayList<>();
        try (InputStream stream = MobCatalogLoader.class.getResourceAsStream(MOBS_JSON_PATH)) {
            if (stream == null) {
                Mario_overworld.LOGGER.warn("Fichier {} introuvable, aucun mob JSON chargé.", MOBS_JSON_PATH);
            } else {
                try (InputStreamReader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
                    MobCatalogFile catalog = GSON.fromJson(reader, MobCatalogFile.class);
                    if (catalog != null && catalog.mobs != null) {
                        Map<String, MobDefinition> unique = new LinkedHashMap<>();
                        for (MobDefinition def : catalog.mobs) {
                            if (def != null && def.id != null && !def.id.isBlank()) {
                                unique.put(def.id.trim().toLowerCase(), def);
                            }
                        }
                        loaded.addAll(unique.values());
                    }
                }
            }
        } catch (Exception e) {
            Mario_overworld.LOGGER.error("Erreur lors de la lecture de {} :", MOBS_JSON_PATH, e);
        }

        Mario_overworld.LOGGER.info("Chargement de {} mob(s) depuis mobs.json", loaded.size());
        cachedDefinitions = Collections.unmodifiableList(loaded);
        return cachedDefinitions;
    }
}
