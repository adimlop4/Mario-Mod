package net.mario.mario_overworld.data;

/**
 * Définition JSON complète d'un mob dans assets/mario_overworld/mobs.json.
 * Permet d'ajouter des créatures 3D Blockbench + sons FL Studio sans toucher au code Java.
 */
public class MobDefinition {
    public String id = "goomba";
    public String category = "monster"; // "monster", "creature", "ambient", "water_creature"
    public float width = 0.7f;
    public float height = 0.75f;
    public float min_scale = 1.0f;
    public float max_scale = 1.0f;
    public float shadow_radius = 0.4f;
    public boolean turns_head = true;
    /**
     * Si true : charge automatiquement "<id>_emissive.png" par-dessus "<id>.png".
     * Uniquement les pixels dessinés dans "<id>_emissive.png" brillent dans le noir et avec les Shaders !
     */
    public boolean emissive_layer = false;
    public boolean glow_layer = false;
    /**
     * Intensité de lumière dynamique (0 à 15) projetée autour du mob (et de son œuf en main)
     * avec les mods Dynamic Lights (LambDynamicLights / RyoamicLights) et les Shaders.
     */
    public int dynamic_light_level = 0;
    public boolean fire_immune = false;

    public boolean hasEmissiveLayer() {
        return emissive_layer || glow_layer;
    }

    public SpawnEggConfig spawn_egg = new SpawnEggConfig();
    public StatsConfig stats = new StatsConfig();
    public BehaviorConfig behavior = new BehaviorConfig();
    public SoundsConfig sounds = new SoundsConfig();

    public static class SpawnEggConfig {
        public boolean enabled = true;
        /**
         * Si true : désactive la teinte automatique de Minecraft (utilise #FFFFFF)
         * pour afficher ta propre texture pixel-art 2D dans l'inventaire avec ses vraies couleurs !
         */
        public boolean custom_visual = false;
        /**
         * Si true : affiche l'icône 2D dans l'inventaire, MAIS affiche un modèle 3D Blockbench animé
         * (geo/item/<id>_spawn_egg.geo.json + textures/item/<id>_spawn_egg_3d.png) quand l'œuf est tenu en main !
         */
        public boolean hand_3d = false;
        public String primary_color = "#8B4513";
        public String secondary_color = "#F5DEB3";

        public int getPrimaryColorInt() {
            if (custom_visual) {
                return 0xFFFFFF;
            }
            return parseHexColor(primary_color, 0x8B4513);
        }

        public int getSecondaryColorInt() {
            if (custom_visual) {
                return 0xFFFFFF;
            }
            return parseHexColor(secondary_color, 0xF5DEB3);
        }

        private static int parseHexColor(String hex, int fallback) {
            if (hex == null || hex.isBlank()) {
                return fallback;
            }
            String clean = hex.trim();
            if (clean.startsWith("#")) {
                clean = clean.substring(1);
            } else if (clean.startsWith("0x") || clean.startsWith("0X")) {
                clean = clean.substring(2);
            }
            try {
                return Integer.parseInt(clean, 16);
            } catch (NumberFormatException e) {
                return fallback;
            }
        }
    }

    public static class StatsConfig {
        public double max_health = 10.0;
        public double movement_speed = 0.23;
        /**
         * Vitesse de marche nominale en blocs/seconde (m/s), directement convertible depuis la formule Blockbench.
         * Formule Blockbench : (speed_bb / 16.0) blocs/seconde. Ex: pour -q.anim_time*90*0.09 -> 90*0.09/16 = 0.50625.
         */
        public double walk_speed = 0.50625;
        /**
         * Vitesse de course nominale en blocs/seconde (m/s), directement convertible depuis la formule Blockbench.
         * Formule Blockbench : (speed_bb / 16.0) blocs/seconde. Ex: pour -q.anim_time*90*0.45 -> 90*0.45/16 = 2.53125.
         */
        public double run_speed = 2.53125;
        public double attack_damage = 3.0;
        public double armor = 0.0;
        public double knockback_resistance = 0.0;
        public double follow_range = 16.0;
    }

    public static class BehaviorConfig {
        /**
         * Types d'IA disponibles :
         * - "hostile"    : Poursuit et attaque le joueur à vue (ex: Goomba, Shy Guy)
         * - "neutral"    : Pacifique sauf s'il est attaqué (ex: Wiggler, Taupe Topi)
         * - "passive"    : Fuit quand il est frappé (ex: Toad, Yoshi)
         * - "stationary" : Ne se déplace pas, mord les joueurs proches (ex: Plante Piranha)
         * - "ghost"      : Flotte vers le joueur mais s'arrête et se cache ("shy") si le joueur le regarde (ex: Boo)
         */
        public String ai_type = "hostile";
        public boolean capturable = true;
        public boolean contact_damage = false;
        public boolean phase_through_walls = false;
        public boolean encircle_player = false;
        public int pack_spawn_min = 1;
        public int pack_spawn_max = 1;
        public float hostile_range_min = 0.0f;
        public float hostile_range_max = 0.0f;
        public float vanish_watched_min_seconds = 0.0f;
        public float vanish_watched_max_seconds = 0.0f;
        public boolean vanish_in_daylight = false;
        public int coins_drop_min = 2;
        public int coins_drop_max = 4;
        public boolean stompable = true;
        public float stomp_damage = 10.0f;
        public double stomp_bounce = 0.48;
        public boolean shell_on_stomp = false;
    }

    public static class SoundsConfig {
        public String ambient = "";
        public String hurt = "";
        public String death = "";
        public String stomp = "";
        public String attack = "";
        public String aggro = "";
        public String vanish = "";
        public String question = "";
        public String exclamation = "";
    }
}
