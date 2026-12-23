package net.mario.mario_overworld.data;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.mario.mario_overworld.Mario_overworld;
import org.jetbrains.annotations.Nullable;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Catalogue commun (serveur + client) des musiques de la SoundBox (lecture non bouclée selon durée/ambiance),
 * lu depuis {@code assets/mario_overworld/soundbox/tracks.json}.
 */
public final class SoundBoxCatalog {
    private static final String PATH = "/assets/" + Mario_overworld.MOD_ID + "/soundbox/tracks.json";

    public record TrackEntry(
            String id,
            String title,
            String game,
            String composer,
            String producer,
            int durationTicks,
            String category
    ) {
    }

    private static List<TrackEntry> tracks = null;

    private SoundBoxCatalog() {
    }

    public static synchronized List<TrackEntry> getAllTracks() {
        if (tracks == null) {
            reload();
        }
        return tracks;
    }

    public static @Nullable TrackEntry getById(@Nullable String id) {
        if (id == null || id.isEmpty()) {
            return null;
        }
        for (TrackEntry entry : getAllTracks()) {
            if (entry.id().equals(id)) {
                return entry;
            }
        }
        return null;
    }

    public static synchronized void reload() {
        List<TrackEntry> result = new ArrayList<>();
        try (InputStream stream = SoundBoxCatalog.class.getResourceAsStream(PATH)) {
            if (stream == null) {
                Mario_overworld.LOGGER.error("SoundBoxCatalog: {} introuvable", PATH);
            } else {
                try (InputStreamReader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
                    JsonObject root = JsonParser.parseReader(reader).getAsJsonObject();
                    JsonArray array = root.getAsJsonArray("tracks");
                    if (array != null) {
                        for (JsonElement el : array) {
                            if (!el.isJsonObject()) {
                                continue;
                            }
                            JsonObject o = el.getAsJsonObject();
                            String id = str(o, "id", "").trim();
                            if (id.isEmpty()) {
                                continue;
                            }
                            int ticks = num(o, "durationTicks", 0);
                            if (ticks <= 0) {
                                ticks = num(o, "durationSeconds", 0) * 20;
                            }
                            result.add(new TrackEntry(
                                    id,
                                    str(o, "title", id),
                                    str(o, "game", "Super Mario"),
                                    str(o, "composer", "Nintendo"),
                                    str(o, "producer", "Nintendo"),
                                    ticks,
                                    str(o, "category", "DAY_GENERAL")
                            ));
                        }
                    }
                }
            }
        } catch (Exception e) {
            Mario_overworld.LOGGER.error("SoundBoxCatalog: erreur de lecture de {} : {}", PATH, e.getMessage());
        }
        tracks = Collections.unmodifiableList(result);
    }

    private static String str(JsonObject o, String key, String fallback) {
        JsonElement el = o.get(key);
        return el != null && el.isJsonPrimitive() ? el.getAsString() : fallback;
    }

    private static int num(JsonObject o, String key, int fallback) {
        JsonElement el = o.get(key);
        return el != null && el.isJsonPrimitive() && el.getAsJsonPrimitive().isNumber() ? el.getAsInt() : fallback;
    }
}
