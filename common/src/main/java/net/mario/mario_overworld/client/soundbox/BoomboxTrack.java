package net.mario.mario_overworld.client.soundbox;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.mario.mario_overworld.Mario_overworld;
import net.mario.mario_overworld.data.BoomboxCatalog;
import net.mario.mario_overworld.registry.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.sounds.SoundEvent;
import org.jetbrains.annotations.Nullable;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Catalogue client des cassettes de la Boombox Mario, chargé dynamiquement depuis :
 * {@code assets/mario_overworld/boombox/tracks.json}
 * <p>
 * Toutes les musiques de ce catalogue sont jouées en boucle continue dans la Boombox.
 */
@Environment(EnvType.CLIENT)
public final class BoomboxTrack {
    private static final String TRACKS_RESOURCE_PATH = "boombox/tracks.json";
    private static List<BoomboxTrack> loadedTracks = null;

    private final String id;
    private final String soundKey;
    private final String title;
    private final String game;
    private final String composer;
    private final String producer;
    private final int price;

    private BoomboxTrack(BoomboxCatalog.TrackEntry entry) {
        this.id = entry.id();
        this.soundKey = entry.soundKey();
        this.title = entry.title();
        this.game = entry.game();
        this.composer = entry.composer();
        this.producer = entry.producer();
        this.price = entry.price();
    }

    public String getId() {
        return id;
    }

    public String getSoundKey() {
        return soundKey;
    }

    public String getTitle() {
        return title;
    }

    public String getTitleTranslationKey() {
        return "boombox." + Mario_overworld.MOD_ID + ".track." + id;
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

    public int getPrice() {
        return price;
    }

    public SoundEvent getSoundEvent() {
        SoundEvent registered = ModSounds.getOrNull(soundKey);
        return registered != null ? registered : SoundEvent.createVariableRangeEvent(Mario_overworld.id(soundKey));
    }

    public static synchronized List<BoomboxTrack> getAllTracks() {
        if (loadedTracks == null) {
            reload();
        }
        return loadedTracks;
    }

    public static @Nullable BoomboxTrack getById(@Nullable String id) {
        if (id == null || id.isEmpty()) {
            return null;
        }
        for (BoomboxTrack track : getAllTracks()) {
            if (track.id.equals(id)) {
                return track;
            }
        }
        return null;
    }

    public static synchronized void reload() {
        List<BoomboxTrack> parsed = loadFromResources();
        loadedTracks = Collections.unmodifiableList(parsed);
        Mario_overworld.LOGGER.info("Boombox: {} piste(s) chargée(s) depuis {}", parsed.size(), TRACKS_RESOURCE_PATH);
    }

    private static List<BoomboxTrack> loadFromResources() {
        try (InputStream stream = openTracksStream()) {
            if (stream == null) {
                Mario_overworld.LOGGER.error("Boombox: Fichier {} introuvable !", TRACKS_RESOURCE_PATH);
                return List.of();
            }
            try (InputStreamReader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
                JsonObject root = JsonParser.parseReader(reader).getAsJsonObject();
                List<BoomboxCatalog.TrackEntry> entries = BoomboxCatalog.parseJson(root);
                List<BoomboxTrack> result = new ArrayList<>(entries.size());
                for (BoomboxCatalog.TrackEntry entry : entries) {
                    result.add(new BoomboxTrack(entry));
                }
                return result;
            }
        } catch (Exception e) {
            Mario_overworld.LOGGER.error("Boombox: Erreur lors du chargement de {} : {}", TRACKS_RESOURCE_PATH, e.getMessage());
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
        return BoomboxTrack.class.getResourceAsStream(classpathPath);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof BoomboxTrack other)) return false;
        return Objects.equals(id, other.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }
}
