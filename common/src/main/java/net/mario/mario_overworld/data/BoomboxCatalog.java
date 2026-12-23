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
 * Catalogue commun (serveur + client) des cassettes de la Boombox, lu depuis
 * {@code assets/mario_overworld/boombox/tracks.json}.
 * Séparé de la SoundBox : les musiques de Boombox sont destinées à tourner en boucle continue.
 */
public final class BoomboxCatalog {
    public static final int DEFAULT_PRICE = 15;
    private static final String PATH = "/assets/" + Mario_overworld.MOD_ID + "/boombox/tracks.json";

    public record TrackEntry(
            String id,
            String title,
            String game,
            String composer,
            String producer,
            String soundKey,
            int price
    ) {
    }

    private static List<TrackEntry> tracks = null;

    private BoomboxCatalog() {
    }

    public static String defaultSoundKey(String id) {
        return "music.boombox." + id;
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
        try (InputStream stream = BoomboxCatalog.class.getResourceAsStream(PATH)) {
            if (stream == null) {
                Mario_overworld.LOGGER.error("BoomboxCatalog: {} introuvable", PATH);
            } else {
                try (InputStreamReader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
                    JsonObject root = JsonParser.parseReader(reader).getAsJsonObject();
                    result.addAll(parseJson(root));
                }
            }
        } catch (Exception e) {
            Mario_overworld.LOGGER.error("BoomboxCatalog: erreur de lecture de {} : {}", PATH, e.getMessage());
        }
        tracks = Collections.unmodifiableList(result);
    }

    public static List<TrackEntry> parseJson(JsonObject root) {
        List<TrackEntry> result = new ArrayList<>();
        if (root == null) {
            return result;
        }
        JsonArray array = root.getAsJsonArray("tracks");
        if (array == null) {
            return result;
        }
        for (JsonElement el : array) {
            if (!el.isJsonObject()) {
                continue;
            }
            JsonObject o = el.getAsJsonObject();
            String id = str(o, "id", "").trim();
            if (id.isEmpty()) {
                continue;
            }
            String soundKey = str(o, "sound", "").trim();
            if (soundKey.isEmpty()) {
                soundKey = defaultSoundKey(id);
            }
            int price = Math.max(1, num(o, "price", DEFAULT_PRICE));
            result.add(new TrackEntry(
                    id,
                    str(o, "title", id),
                    str(o, "game", "Super Mario"),
                    str(o, "composer", "Nintendo"),
                    str(o, "producer", "Nintendo"),
                    soundKey,
                    price
            ));
        }
        return result;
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
