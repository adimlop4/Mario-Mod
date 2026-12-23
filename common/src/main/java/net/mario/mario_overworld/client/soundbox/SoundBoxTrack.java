package net.mario.mario_overworld.client.soundbox;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.mario.mario_overworld.Mario_overworld;
import net.mario.mario_overworld.registry.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.sounds.SoundEvent;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

/**
 * Catalogue des musiques de la SoundBox Mario, chargé dynamiquement depuis :
 * {@code assets/mario_overworld/soundbox/tracks.json}
 * <p>
 * Aucune modification Java n'est nécessaire pour ajouter, modifier ou retirer une musique.
 */
@Environment(EnvType.CLIENT)
public final class SoundBoxTrack {
    public enum Category {
        NIGHT,
        NIGHT_AND_WATER,
        DAY_WATER,
        DAY_SNOW,
        DAY_GENERAL,
        CAVE,
        MENU
    }

    private static final String TRACKS_RESOURCE_PATH = "soundbox/tracks.json";
    private static List<SoundBoxTrack> loadedTracks = null;

    private final String id;
    private final String soundKey;
    private final String title;
    private final String game;
    private final String composer;
    private final String producer;
    private final int durationTicks;
    private final Category category;

    private SoundBoxTrack(
            String id,
            String title,
            String game,
            String composer,
            String producer,
            int durationTicks,
            Category category
    ) {
        this.id = id;
        this.soundKey = "music.soundbox." + id;
        this.title = title;
        this.game = game;
        this.composer = composer;
        this.producer = producer;
        this.durationTicks = durationTicks;
        this.category = category;
    }

    public String getId() {
        return id;
    }

    public String getTitle() {
        return title;
    }

    public String getTitleTranslationKey() {
        return "soundbox.mario_overworld.track." + id;
    }

    public String getLocalizedTitle() {
        if (!Language.getInstance().has(getTitleTranslationKey())) {
            return title;
        }
        return Component.translatable(getTitleTranslationKey()).getString();
    }

    public String getGame() {
        return game;
    }

    public String getComposer() {
        return composer;
    }

    public String getProducer() {
        return producer;
    }

    public int getDurationTicks() {
        return durationTicks;
    }

    public Category getCategory() {
        return category;
    }

    public boolean isMenu() {
        return category == Category.MENU;
    }

    public SoundEvent getSoundEvent() {
        SoundEvent registered = ModSounds.getOrNull(soundKey);
        return registered != null ? registered : SoundEvent.createVariableRangeEvent(Mario_overworld.id(soundKey));
    }

    public static synchronized List<SoundBoxTrack> getAllTracks() {
        if (loadedTracks == null) {
            reload();
        }
        return loadedTracks;
    }

    public static synchronized void reload() {
        List<SoundBoxTrack> parsed = loadFromResources();
        loadedTracks = Collections.unmodifiableList(parsed);
        Mario_overworld.LOGGER.info("SoundBox: {} piste(s) chargée(s) depuis {}", parsed.size(), TRACKS_RESOURCE_PATH);
    }

    public static List<SoundBoxTrack> getTracksByCategory(Category category) {
        return getAllTracks().stream()
                .filter(t -> {
                    if (category == Category.NIGHT) {
                        return t.category == Category.NIGHT || t.category == Category.NIGHT_AND_WATER;
                    }
                    if (category == Category.DAY_WATER) {
                        return t.category == Category.DAY_WATER || t.category == Category.NIGHT_AND_WATER;
                    }
                    return t.category == category;
                })
                .toList();
    }

    private static List<SoundBoxTrack> loadFromResources() {
        try (InputStream stream = openTracksStream()) {
            if (stream == null) {
                Mario_overworld.LOGGER.error("SoundBox: Fichier {} introuvable !", TRACKS_RESOURCE_PATH);
                return List.of();
            }
            try (InputStreamReader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
                JsonObject root = JsonParser.parseReader(reader).getAsJsonObject();
                JsonArray tracksArray = root.getAsJsonArray("tracks");
                if (tracksArray == null) {
                    Mario_overworld.LOGGER.error("SoundBox: Clé 'tracks' manquante dans {}", TRACKS_RESOURCE_PATH);
                    return List.of();
                }

                List<SoundBoxTrack> result = new ArrayList<>();
                for (JsonElement element : tracksArray) {
                    if (!element.isJsonObject()) {
                        continue;
                    }
                    SoundBoxTrack track = parseTrack(element.getAsJsonObject());
                    if (track != null) {
                        result.add(track);
                    }
                }
                return result;
            }
        } catch (Exception e) {
            Mario_overworld.LOGGER.error("SoundBox: Erreur lors du chargement de {} : {}", TRACKS_RESOURCE_PATH, e.getMessage());
            return List.of();
        }
    }

    private static InputStream openTracksStream() {
        try {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.getResourceManager() != null) {
                ResourceLocation location = Mario_overworld.id(TRACKS_RESOURCE_PATH);
                Optional<Resource> resource = mc.getResourceManager().getResource(location);
                if (resource.isPresent()) {
                    return resource.get().open();
                }
            }
        } catch (Exception ignored) {
            // Repli sur le classpath ci-dessous
        }
        String classpathPath = "/assets/" + Mario_overworld.MOD_ID + "/" + TRACKS_RESOURCE_PATH;
        return SoundBoxTrack.class.getResourceAsStream(classpathPath);
    }

    private static SoundBoxTrack parseTrack(JsonObject obj) {
        String id = getString(obj, "id", "").trim();
        if (id.isEmpty()) {
            Mario_overworld.LOGGER.warn("SoundBox: Piste ignorée car 'id' est vide dans {}", TRACKS_RESOURCE_PATH);
            return null;
        }

        String title = getString(obj, "title", id);
        String game = getString(obj, "game", "Super Mario");
        String composer = getString(obj, "composer", "Nintendo");
        String producer = getString(obj, "producer", "Nintendo");

        int durationTicks = getInt(obj, "durationTicks", 0);
        if (durationTicks <= 0) {
            int durationSeconds = getInt(obj, "durationSeconds", 0);
            if (durationSeconds > 0) {
                durationTicks = durationSeconds * 20;
            }
        }

        String categoryRaw = getString(obj, "category", "DAY_GENERAL").trim().toUpperCase(Locale.ROOT);
        Category category;
        try {
            category = Category.valueOf(categoryRaw);
        } catch (IllegalArgumentException e) {
            Mario_overworld.LOGGER.warn("SoundBox: Catégorie inconnue '{}' pour '{}', repli sur DAY_GENERAL", categoryRaw, id);
            category = Category.DAY_GENERAL;
        }

        return new SoundBoxTrack(id, title, game, composer, producer, durationTicks, category);
    }

    private static String getString(JsonObject obj, String key, String fallback) {
        JsonElement el = obj.get(key);
        return (el != null && el.isJsonPrimitive()) ? el.getAsString() : fallback;
    }

    private static int getInt(JsonObject obj, String key, int fallback) {
        JsonElement el = obj.get(key);
        if (el != null && el.isJsonPrimitive() && el.getAsJsonPrimitive().isNumber()) {
            return el.getAsInt();
        }
        return fallback;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof SoundBoxTrack other)) return false;
        return Objects.equals(id, other.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }
}
