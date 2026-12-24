package com.mentalfrostbyte.jello.schematic;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The blocks a {@link Placement} shows as other blocks: "oak planks become spruce planks". The schematic file never
 * changes; {@link PlacementView} puts the swaps on its palette, so the preview, the progress, the materials, the
 * Printer and the build all see the new blocks. Keys are the file's own blocks, values what stands there instead.
 * Immutable. What the player types becomes pairs in {@link SwapFinder}.
 */
public final class Swaps {
    public static final Swaps NONE = new Swaps(Map.of());

    private final Map<Block, Block> blocks;

    private Swaps(Map<Block, Block> blocks) {
        this.blocks = Collections.unmodifiableMap(blocks);
    }

    /** The file's block to the block that takes its place, in the order they were made. */
    public Map<Block, Block> blocks() {
        return this.blocks;
    }

    public boolean isEmpty() {
        return this.blocks.isEmpty();
    }

    /**
     * These swaps with {@code more} on top. {@code more} names blocks as they look now: after "oak becomes spruce",
     * "spruce becomes birch" also turns the file's oak into birch. All of {@code more} happens at once, so two blocks
     * can change places.
     */
    public Swaps with(Map<Block, Block> more) {
        Map<Block, Block> out = new LinkedHashMap<>();
        this.blocks.forEach((from, to) -> out.put(from, more.getOrDefault(to, to)));
        more.forEach(out::putIfAbsent);
        out.entrySet().removeIf(e -> e.getKey() == e.getValue());
        return out.isEmpty() ? NONE : new Swaps(out);
    }

    /** These with the file's own blocks {@code own} as they are to be now, whatever they were: a block to itself is no swap. */
    Swaps set(Map<Block, Block> own) {
        Map<Block, Block> out = new LinkedHashMap<>(this.blocks);
        out.putAll(own);
        out.entrySet().removeIf(e -> e.getKey() == e.getValue());
        return out.isEmpty() ? NONE : new Swaps(out);
    }

    /** Without the swap of the file's block {@code from}. */
    public Swaps without(Block from) {
        if (!this.blocks.containsKey(from)) {
            return this;
        }
        Map<Block, Block> out = new LinkedHashMap<>(this.blocks);
        out.remove(from);
        return out.isEmpty() ? NONE : new Swaps(out);
    }

    /** What stands for {@code state}: facing, half, shape, axis, water and the rest stay where the new block has them. */
    public BlockState apply(BlockState state) {
        Block to = this.blocks.get(state.getBlock());
        return to == null ? state : to.withPropertiesOf(state);
    }

    public JsonObject toJson() {
        JsonObject json = new JsonObject();
        this.blocks.forEach((from, to) -> json.addProperty(id(from), id(to)));
        return json;
    }

    /** Reads {@link #toJson()}; a block this game doesn't know drops its own swap only. */
    public static Swaps fromJson(JsonObject json) {
        Map<Block, Block> out = new LinkedHashMap<>();
        for (Map.Entry<String, JsonElement> e : json.entrySet()) {
            Block from = block(e.getKey());
            Block to = e.getValue().isJsonPrimitive() ? block(e.getValue().getAsString()) : null;
            if (from != null && to != null && from != to) {
                out.put(from, to);
            }
        }
        return out.isEmpty() ? NONE : new Swaps(out);
    }

    static String id(Block block) {
        return BuiltInRegistries.BLOCK.getKey(block).toString();
    }

    static @Nullable Block block(String id) {
        Identifier key = Identifier.tryParse(id);
        return key == null || !BuiltInRegistries.BLOCK.containsKey(key) ? null : BuiltInRegistries.BLOCK.getValue(key);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof Swaps s && s.blocks.equals(this.blocks);
    }

    @Override
    public int hashCode() {
        return this.blocks.hashCode();
    }

    @Override
    public String toString() {
        return this.toJson().toString();
    }
}
