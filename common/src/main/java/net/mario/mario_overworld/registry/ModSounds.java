package net.mario.mario_overworld.registry;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.architectury.registry.registries.DeferredRegister;
import dev.architectury.registry.registries.RegistrySupplier;
import net.mario.mario_overworld.Mario_overworld;
import net.mario.mario_overworld.data.BoomboxCatalog;
import net.mario.mario_overworld.data.MobCatalogLoader;
import net.mario.mario_overworld.data.MobDefinition;
import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import org.jetbrains.annotations.Nullable;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Registre automatique des sons.
 * Lit automatiquement toutes les clés de "assets/mario_overworld/sounds.json" et de "mobs.json"
 * pour les enregistrer dans Minecraft sans avoir besoin de coder en Java !
 */
public final class ModSounds {
    public static final DeferredRegister<SoundEvent> SOUND_EVENTS =
            DeferredRegister.create(Mario_overworld.MOD_ID, Registries.SOUND_EVENT);

    private static final Map<String, RegistrySupplier<SoundEvent>> REGISTERED_SOUNDS = new LinkedHashMap<>();

    public static final RegistrySupplier<SoundEvent> POWER_UP = registerSound("item.power_up.use");
    public static final RegistrySupplier<SoundEvent> POWER_UP_SWITCH = registerSound("item.power_up.switch");
    public static final RegistrySupplier<SoundEvent> POWER_UP_LOSE = registerSound("item.power_up.lose");
    public static final RegistrySupplier<SoundEvent> POWER_UP_FLOWER = registerSound("power_up");
    public static final RegistrySupplier<SoundEvent> POWER_DOWN = registerSound("power_down");
    public static final RegistrySupplier<SoundEvent> FIREBALL_SHOOT = registerSound("fireball_shoot");
    public static final RegistrySupplier<SoundEvent> ICEBALL_SHOOT = registerSound("iceball_shoot");
    public static final RegistrySupplier<SoundEvent> ICE_FREEZE = registerSound("ice_freeze");
    public static final RegistrySupplier<SoundEvent> ICE_SHATTER = registerSound("ice_shatter");
    public static final RegistrySupplier<SoundEvent> ITEM_BOX_ROLL = registerSound("item.item_box.roll");
    public static final RegistrySupplier<SoundEvent> ITEM_BOX_OBTAIN = registerSound("item.item_box.obtain");

    private ModSounds() {
    }

    public static SoundEvent getPowerUpSound() {
        SoundEvent event = POWER_UP != null ? POWER_UP.getOrNull() : null;
        if (event == null) {
            event = getOrNull("item.power_up.use");
        }
        return event != null ? event : SoundEvents.PLAYER_LEVELUP;
    }

    public static SoundEvent getPowerUpSwitchSound() {
        SoundEvent event = POWER_UP_SWITCH != null ? POWER_UP_SWITCH.getOrNull() : null;
        if (event == null) {
            event = getOrNull("item.power_up.switch");
        }
        return event != null ? event : SoundEvents.AMETHYST_BLOCK_CHIME;
    }

    public static SoundEvent getPowerUpLoseSound() {
        SoundEvent event = POWER_UP_LOSE != null ? POWER_UP_LOSE.getOrNull() : null;
        if (event == null) {
            event = getOrNull("item.power_up.lose");
        }
        return event != null ? event : SoundEvents.ITEM_BREAK;
    }

    public static SoundEvent getPowerUpFlowerSound() {
        SoundEvent event = POWER_UP_FLOWER != null ? POWER_UP_FLOWER.getOrNull() : null;
        if (event == null) {
            event = getOrNull("power_up");
        }
        return event != null ? event : getPowerUpSound();
    }

    public static SoundEvent getPowerDownSound() {
        SoundEvent event = POWER_DOWN != null ? POWER_DOWN.getOrNull() : null;
        if (event == null) {
            event = getOrNull("power_down");
        }
        return event != null ? event : getPowerUpLoseSound();
    }

    public static SoundEvent getFireballShootSound() {
        SoundEvent event = FIREBALL_SHOOT != null ? FIREBALL_SHOOT.getOrNull() : null;
        if (event == null) {
            event = getOrNull("fireball_shoot");
        }
        return event != null ? event : SoundEvents.BLAZE_SHOOT;
    }

    public static SoundEvent getIceballShootSound() {
        SoundEvent event = ICEBALL_SHOOT != null ? ICEBALL_SHOOT.getOrNull() : null;
        if (event == null) {
            event = getOrNull("iceball_shoot");
        }
        return event != null ? event : SoundEvents.SNOWBALL_THROW;
    }

    public static SoundEvent getIceFreezeSound() {
        SoundEvent event = ICE_FREEZE != null ? ICE_FREEZE.getOrNull() : null;
        if (event == null) {
            event = getOrNull("ice_freeze");
        }
        return event != null ? event : SoundEvents.GLASS_PLACE;
    }

    public static SoundEvent getIceShatterSound() {
        SoundEvent event = ICE_SHATTER != null ? ICE_SHATTER.getOrNull() : null;
        if (event == null) {
            event = getOrNull("ice_shatter");
        }
        return event != null ? event : SoundEvents.GLASS_BREAK;
    }

    public static SoundEvent getItemBoxRollSound() {
        SoundEvent event = ITEM_BOX_ROLL != null ? ITEM_BOX_ROLL.getOrNull() : null;
        if (event == null) {
            event = getOrNull("item.item_box.roll");
        }
        return event != null ? event : SoundEvents.EXPERIENCE_ORB_PICKUP;
    }

    public static SoundEvent getItemBoxObtainSound() {
        SoundEvent event = ITEM_BOX_OBTAIN != null ? ITEM_BOX_OBTAIN.getOrNull() : null;
        if (event == null) {
            event = getOrNull("item.item_box.obtain");
        }
        return event != null ? event : SoundEvents.PLAYER_LEVELUP;
    }

    /**
     * Enregistre (ou récupère s'il existe déjà) un SoundEvent sous "mario_overworld:<name>".
     */
    public static synchronized RegistrySupplier<SoundEvent> registerSound(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        String cleanName = name.trim();
        return REGISTERED_SOUNDS.computeIfAbsent(
                cleanName,
                key -> SOUND_EVENTS.register(key, () -> SoundEvent.createVariableRangeEvent(Mario_overworld.id(key)))
        );
    }

    /**
     * Récupère un SoundEvent enregistré à partir de son identifiant dans sounds.json / mobs.json.
     */
    public static @Nullable SoundEvent getOrNull(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        RegistrySupplier<SoundEvent> supplier = REGISTERED_SOUNDS.get(name.trim());
        return supplier != null ? supplier.getOrNull() : null;
    }

    public static void register() {
        autoRegisterFromSoundsJson();
        autoRegisterFromMobsJson();
        autoRegisterFromBoomboxCatalog();
        SOUND_EVENTS.register();
    }

    private static void autoRegisterFromSoundsJson() {
        String path = "/assets/" + Mario_overworld.MOD_ID + "/sounds.json";
        try (InputStream stream = ModSounds.class.getResourceAsStream(path)) {
            if (stream != null) {
                try (InputStreamReader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
                    JsonElement element = JsonParser.parseReader(reader);
                    if (element != null && element.isJsonObject()) {
                        JsonObject root = element.getAsJsonObject();
                        for (String key : root.keySet()) {
                            registerSound(key);
                        }
                    }
                }
            }
        } catch (Exception e) {
            Mario_overworld.LOGGER.error("Erreur lors de la lecture automatique de sounds.json :", e);
        }
    }

    private static void autoRegisterFromMobsJson() {
        for (MobDefinition def : MobCatalogLoader.getDefinitions()) {
            if (def.sounds != null) {
                registerSound(def.sounds.ambient);
                registerSound(def.sounds.hurt);
                registerSound(def.sounds.death);
                registerSound(def.sounds.stomp);
                registerSound(def.sounds.attack);
                registerSound(def.sounds.aggro);
                registerSound(def.sounds.vanish);
                registerSound(def.sounds.question);
                registerSound(def.sounds.exclamation);
            }
        }
    }

    private static void autoRegisterFromBoomboxCatalog() {
        for (BoomboxCatalog.TrackEntry entry : BoomboxCatalog.getAllTracks()) {
            registerSound(entry.soundKey());
        }
    }
}
