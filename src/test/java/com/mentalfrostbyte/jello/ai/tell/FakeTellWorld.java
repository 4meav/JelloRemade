package com.mentalfrostbyte.jello.ai.tell;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** A small world: a few places, ores and common blocks, three mobs, two players online. */
final class FakeTellWorld implements TellWorld {
    static final String SELF = "Alex";

    ResourceKey<Level> dimension = Level.OVERWORLD;
    final List<Place> places = new ArrayList<>(List.of(
            new Place("Home", new BlockPos(100, 70, -200), true, Level.OVERWORLD, true),
            new Place("Village", new BlockPos(-340, 68, 512), true, Level.OVERWORLD, false),
            new Place("Old Mine", new BlockPos(40, 12, 60), true, Level.OVERWORLD, false),
            new Place("Nether Hub", new BlockPos(12, 80, -25), true, Level.NETHER, false)));
    final List<String> recent = new ArrayList<>(List.of("Village", "120 64 -30"));
    final List<String> online = new ArrayList<>(List.of(SELF, "Steve"));
    BlockPos feet = new BlockPos(10, 64, 20);
    Direction facing = Direction.NORTH;
    @Nullable String inventory = "pickaxe: iron, free slots: 5-9, torches: yes, food: yes";

    private static final Set<String> BLOCKS = Set.of("minecraft:stone", "minecraft:oak_log", "minecraft:sand",
            "minecraft:ancient_debris", "minecraft:nether_quartz_ore", "minecraft:nether_gold_ore", "minecraft:oak_planks",
            "minecraft:stone_bricks", "minecraft:dirt", "minecraft:glass", "minecraft:gold_block", "minecraft:chest");

    @Override
    public ResourceKey<Level> dimension() {
        return this.dimension;
    }

    @Override
    public List<Place> places() {
        return this.places;
    }

    @Override
    public List<String> recentPlaces() {
        return this.recent;
    }

    @Nullable String schematic = "House";

    @Override
    public @Nullable String schematic() {
        return this.schematic;
    }

    @Override
    public BlockKind blockKind(String blockId) {
        return switch (blockId) {
            case "minecraft:air" -> BlockKind.AIR;
            case "minecraft:water", "minecraft:lava" -> BlockKind.LIQUID;
            case "minecraft:bedrock" -> BlockKind.UNBREAKABLE;
            default -> BLOCKS.contains(blockId) || (blockId.startsWith("minecraft:") && blockId.endsWith("_ore"))
                    ? BlockKind.OK : BlockKind.MISSING;
        };
    }

    @Override
    public String blockName(String blockId) {
        return pretty(blockId);
    }

    @Override
    public EntityKind entityKind(String entityId) {
        return switch (entityId) {
            case "minecraft:zombie", "minecraft:cow", "minecraft:villager" -> EntityKind.MOB;
            case "minecraft:boat", "minecraft:arrow" -> EntityKind.NOT_MOB;
            default -> EntityKind.MISSING;
        };
    }

    @Override
    public String entityName(String entityId) {
        return pretty(entityId);
    }

    @Override
    public List<String> onlinePlayers() {
        return this.online;
    }

    @Override
    public String selfName() {
        return SELF;
    }

    @Nullable Place chest = new Place("Chest", new BlockPos(12, 64, 22), true, Level.OVERWORLD, false);

    @Override
    public @Nullable Place chest(boolean take, List<String> items) {
        return this.chest;
    }

    @Override
    public int minY() {
        return -64;
    }

    @Override
    public int maxY() {
        return 320;
    }

    @Override
    public BlockPos feet() {
        return this.feet;
    }

    @Override
    public Direction facing() {
        return this.facing;
    }

    @Nullable String design;

    @Override
    public @Nullable String design() {
        return this.design;
    }

    @Override
    public @Nullable String inventorySummary() {
        return this.inventory;
    }

    /** "minecraft:iron_ore" → "Iron Ore". */
    static String pretty(String id) {
        String path = id.substring(id.indexOf(':') + 1);
        StringBuilder out = new StringBuilder();
        for (String word : path.split("_")) {
            if (!word.isEmpty()) {
                out.append(out.length() > 0 ? " " : "").append(word.substring(0, 1).toUpperCase(Locale.ROOT)).append(word.substring(1));
            }
        }
        return out.toString();
    }
}
