package com.mentalfrostbyte.jello.ai.storage;

import com.mentalfrostbyte.jello.i18n.JelloText;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Which group an item belongs to when nothing says where it goes ("ores", "wood", "food"), by its id alone, so it needs
 * no game. A group's id is also the word a sign or a rule may use for it.
 */
public final class StorageGroups {
    public static final String ORES = "ores";
    public static final String WOOD = "wood";
    public static final String STONE = "stone";
    public static final String EARTH = "earth";
    public static final String FOOD = "food";
    public static final String FARMING = "farming";
    public static final String REDSTONE = "redstone";
    public static final String TOOLS = "tools";
    public static final String BUILDING = "building";
    public static final String COLOUR = "colour";
    public static final String MOBS = "mobs";
    public static final String MAGIC = "magic";
    public static final String HOME = "home";
    public static final String MISC = "misc";

    public static final List<String> ALL = List.of(ORES, WOOD, STONE, EARTH, FOOD, FARMING, REDSTONE, TOOLS, BUILDING,
            COLOUR, MOBS, MAGIC, HOME, MISC);

    private static final Set<String> TREES = Set.of("oak", "spruce", "birch", "jungle", "acacia", "dark_oak", "mangrove", "cherry",
            "pale_oak", "crimson", "warped", "bamboo");
    private static final Set<String> COLOURS = Set.of("white", "light_gray", "gray", "black", "brown", "red", "orange", "yellow",
            "lime", "green", "cyan", "light_blue", "blue", "purple", "magenta", "pink");

    private static final Map<String, Set<String>> ITEMS = Map.ofEntries(
            Map.entry(ORES, Set.of("diamond", "emerald", "coal", "charcoal", "lapis_lazuli", "quartz", "amethyst_shard", "netherite_scrap",
                    "ancient_debris", "iron_block", "gold_block", "diamond_block", "emerald_block", "coal_block", "lapis_block",
                    "copper_block", "netherite_block", "amethyst_block", "quartz_block")),
            Map.entry(FOOD, Set.of("apple", "golden_apple", "enchanted_golden_apple", "bread", "cookie", "cake", "pumpkin_pie", "beef",
                    "porkchop", "chicken", "mutton", "rabbit", "cod", "salmon", "tropical_fish", "pufferfish", "baked_potato", "dried_kelp",
                    "honey_bottle", "glow_berries", "sweet_berries", "melon_slice", "golden_carrot", "chorus_fruit")),
            Map.entry(FARMING, Set.of("wheat", "carrot", "potato", "poisonous_potato", "beetroot", "sugar_cane", "cactus", "bamboo",
                    "cocoa_beans", "nether_wart", "melon", "pumpkin", "carved_pumpkin", "bone_meal", "hay_block", "kelp", "egg",
                    "blue_egg", "brown_egg", "mangrove_propagule", "crimson_fungus", "warped_fungus", "brown_mushroom", "red_mushroom",
                    "pitcher_pod", "sugar", "honeycomb", "seagrass", "vine", "sea_pickle", "dried_kelp_block", "composter", "beehive")),
            Map.entry(REDSTONE, Set.of("repeater", "comparator", "piston", "sticky_piston", "observer", "hopper", "dispenser", "dropper",
                    "lever", "tripwire_hook", "target", "daylight_detector", "note_block", "rail", "tnt", "slime_block", "honey_block",
                    "sculk_sensor", "calibrated_sculk_sensor", "crafter", "trapped_chest", "lightning_rod", "minecart")),
            Map.entry(TOOLS, Set.of("bow", "crossbow", "trident", "mace", "shield", "elytra", "shears", "fishing_rod", "flint_and_steel",
                    "brush", "spyglass", "compass", "recovery_compass", "clock", "lead", "name_tag", "bucket", "arrow", "spectral_arrow",
                    "tipped_arrow", "firework_rocket", "totem_of_undying", "saddle", "turtle_helmet", "wolf_armor", "carrot_on_a_stick",
                    "warped_fungus_on_a_stick", "wind_charge")),
            Map.entry(EARTH, Set.of("dirt", "coarse_dirt", "rooted_dirt", "grass_block", "podzol", "mycelium", "mud", "sand", "red_sand",
                    "gravel", "clay", "clay_ball", "flint", "soul_sand", "soul_soil", "snow_block", "snowball", "ice", "packed_ice",
                    "blue_ice", "moss_block", "crimson_nylium", "warped_nylium")),
            Map.entry(MOBS, Set.of("rotten_flesh", "bone", "bone_block", "string", "spider_eye", "gunpowder", "leather", "feather",
                    "slime_ball", "ink_sac", "glow_ink_sac", "rabbit_hide", "rabbit_foot", "phantom_membrane", "ender_pearl", "shulker_shell",
                    "nautilus_shell", "prismarine_shard", "prismarine_crystals", "turtle_scute", "armadillo_scute", "magma_cream",
                    "ghast_tear", "blaze_rod", "breeze_rod", "wither_skeleton_skull", "nether_star", "cobweb", "resin_clump")),
            Map.entry(MAGIC, Set.of("potion", "splash_potion", "lingering_potion", "glass_bottle", "experience_bottle", "enchanted_book",
                    "blaze_powder", "fermented_spider_eye", "glistering_melon_slice", "dragon_breath", "brewing_stand", "cauldron",
                    "enchanting_table", "ender_eye", "beacon", "conduit", "heart_of_the_sea", "end_crystal", "anvil", "chipped_anvil",
                    "damaged_anvil")),
            Map.entry(HOME, Set.of("chest", "barrel", "ender_chest", "crafting_table", "furnace", "blast_furnace", "smoker", "stonecutter",
                    "smithing_table", "fletching_table", "cartography_table", "loom", "grindstone", "lectern", "bookshelf",
                    "chiseled_bookshelf", "book", "writable_book", "written_book", "paper", "map", "filled_map", "painting", "item_frame",
                    "glow_item_frame", "armor_stand", "flower_pot", "decorated_pot", "torch", "soul_torch", "lantern", "soul_lantern",
                    "campfire", "soul_campfire", "candle", "bell", "jukebox", "glowstone", "glowstone_dust", "sea_lantern", "shroomlight",
                    "end_rod", "bundle")),
            Map.entry(WOOD, Set.of("stick", "ladder", "bowl")),
            Map.entry(BUILDING, Set.of("glass", "glass_pane", "tinted_glass", "brick", "bricks", "iron_bars", "iron_door", "iron_trapdoor",
                    "terracotta", "scaffolding", "sponge", "wet_sponge", "nether_brick")));

    /** Words a sign or a player may use for a group. */
    private static final Map<String, String> WORDS = Map.ofEntries(Map.entry("ore", ORES), Map.entry("metal", ORES), Map.entry("metals", ORES),
            Map.entry("mineral", ORES), Map.entry("minerals", ORES), Map.entry("ingots", ORES), Map.entry("gems", ORES),
            Map.entry("valuables", ORES), Map.entry("woods", WOOD), Map.entry("logs and planks", WOOD), Map.entry("stones", STONE),
            Map.entry("rock", STONE), Map.entry("rocks", STONE), Map.entry("soil", EARTH), Map.entry("dirt and sand", EARTH),
            Map.entry("farm", FARMING), Map.entry("crops", FARMING), Map.entry("seeds", FARMING), Map.entry("plants", FARMING),
            Map.entry("foods", FOOD), Map.entry("redstone stuff", REDSTONE), Map.entry("gear", TOOLS), Map.entry("equipment", TOOLS),
            Map.entry("weapons", TOOLS), Map.entry("armor", TOOLS), Map.entry("armour", TOOLS), Map.entry("combat", TOOLS),
            Map.entry("tool", TOOLS), Map.entry("blocks", BUILDING), Map.entry("building blocks", BUILDING),
            Map.entry("decoration", HOME), Map.entry("furniture", HOME), Map.entry("lights", HOME), Map.entry("color", COLOUR),
            Map.entry("colors", COLOUR), Map.entry("colours", COLOUR), Map.entry("dyes", COLOUR), Map.entry("mob drops", MOBS),
            Map.entry("mob", MOBS), Map.entry("drops", MOBS), Map.entry("potions", MAGIC), Map.entry("brewing", MAGIC),
            Map.entry("enchanting", MAGIC), Map.entry("other", MISC), Map.entry("others", MISC), Map.entry("miscellaneous", MISC),
            Map.entry("junk", MISC), Map.entry("random", MISC), Map.entry("stuff", MISC));

    private StorageGroups() {
    }

    /** The group {@code id} ("minecraft:oak_log") belongs to; {@link #MISC} when none fits. */
    public static String of(String id) {
        String p = id.substring(id.indexOf(':') + 1);
        for (Map.Entry<String, Set<String>> e : ITEMS.entrySet()) {
            if (e.getValue().contains(p)) {
                return e.getKey();
            }
        }
        if (p.endsWith("_ore") || p.startsWith("raw_") || p.endsWith("_ingot") || p.endsWith("_nugget")) {
            return ORES;
        }
        if (ends(p, "_pickaxe", "_axe", "_shovel", "_hoe", "_sword", "_spear", "_helmet", "_chestplate", "_leggings", "_boots", "_armor",
                "_harness", "_bucket")) {
            return TOOLS;
        }
        if (p.startsWith("cooked_") || ends(p, "_stew", "_soup")) {
            return FOOD;
        }
        if (ends(p, "_seeds", "_sapling", "_leaves", "_flower")) {
            return FARMING;
        }
        if (p.startsWith("redstone") || ends(p, "_button", "_pressure_plate", "_rail", "_minecart", "_copper_bulb") || p.equals("copper_bulb")) {
            return REDSTONE;
        }
        if (ends(p, "_smithing_template", "_pottery_sherd", "_banner_pattern", "shulker_box") || p.startsWith("music_disc_")) {
            return MISC;
        }
        if (ends(p, "_dye", "_wool", "_carpet", "_concrete", "_concrete_powder", "_terracotta", "_stained_glass", "_stained_glass_pane",
                "_banner", "_bed", "_candle", "_bundle") && COLOURS.stream().anyMatch(c -> p.startsWith(c + "_"))) {
            return COLOUR;
        }
        if (ends(p, "_log", "_wood", "_stem", "_hyphae", "_planks") || TREES.stream().anyMatch(t -> p.startsWith(t + "_") || p.startsWith("stripped_" + t + "_"))) {
            return WOOD;
        }
        if (p.contains("stone") || p.contains("deepslate") || p.contains("granite") || p.contains("diorite") || p.contains("andesite")
                || p.contains("tuff") || p.contains("basalt") || p.contains("calcite") || p.contains("netherrack") || p.contains("obsidian")
                || p.contains("magma_block")) {
            return STONE;
        }
        if (p.contains("brick") || p.contains("copper") || p.contains("quartz") || p.contains("prismarine") || p.contains("purpur") || p.contains("glass")
                || ends(p, "_stairs", "_slab", "_wall")) {
            return BUILDING;
        }
        return MISC;
    }

    private static boolean ends(String p, String... with) {
        for (String w : with) {
            if (p.endsWith(w)) {
                return true;
            }
        }
        return false;
    }

    /** The group a typed word or a sign means ("Ores", "mob drops"), or null. */
    public static @Nullable String word(String said) {
        String w = said.strip().toLowerCase(Locale.ROOT).replace('_', ' ').replaceAll("\\s+", " ");
        return ALL.contains(w) ? w : WORDS.get(w);
    }

    /** Its name for a list ("Ores"). */
    public static String name(String group) {
        return switch (group) {
            case ORES -> JelloText.t("ai.storage.group.ores", "Ores");
            case WOOD -> JelloText.t("ai.storage.group.wood", "Wood");
            case STONE -> JelloText.t("ai.storage.group.stone", "Stone");
            case EARTH -> JelloText.t("ai.storage.group.earth", "Dirt and sand");
            case FOOD -> JelloText.t("ai.storage.group.food", "Food");
            case FARMING -> JelloText.t("ai.storage.group.farming", "Farming");
            case REDSTONE -> JelloText.t("ai.storage.group.redstone", "Redstone");
            case TOOLS -> JelloText.t("ai.storage.group.tools", "Tools");
            case BUILDING -> JelloText.t("ai.storage.group.building", "Building");
            case COLOUR -> JelloText.t("ai.storage.group.colour", "Colours");
            case MOBS -> JelloText.t("ai.storage.group.mobs", "Mob drops");
            case MAGIC -> JelloText.t("ai.storage.group.magic", "Potions and magic");
            case HOME -> JelloText.t("ai.storage.group.home", "Home");
            default -> JelloText.t("ai.storage.group.misc", "Everything else");
        };
    }
}
