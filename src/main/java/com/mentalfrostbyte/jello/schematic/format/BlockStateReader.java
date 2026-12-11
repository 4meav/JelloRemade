package com.mentalfrostbyte.jello.schematic.format;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.datafixers.DSL;
import com.mojang.serialization.Dynamic;
import net.minecraft.SharedConstants;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.util.datafix.fixes.BlockStateData;
import net.minecraft.util.datafix.fixes.References;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

/**
 * Turns the block states a schematic file stores into 26.3 {@link BlockState}s. States saved by an older game version
 * go through Minecraft's DataFixer first (renames such as {@code grass} → {@code short_grass}, property changes).
 * Pre-1.13 numeric ids use the flattening table ({@link BlockStateData}) and then the same fixer. Unknown blocks
 * become air and are collected in {@link #unknown()}. One reader per file; results are cached per distinct entry.
 */
public final class BlockStateReader {
    /** First data version with flattened block states (17w47a); the legacy table produces states of this version. */
    static final int FLATTENING_VERSION = 1451;
    /** Data version assumed when a post-1.13 format does not record one (1.13.2). */
    static final int DEFAULT_MODERN_VERSION = 1631;

    private static final BlockState AIR = Blocks.AIR.defaultBlockState();

    private final int dataVersion;
    private final int currentVersion;
    private final Set<String> unknown = new TreeSet<>();
    private final Map<String, BlockState> cache = new HashMap<>();
    private final Map<Integer, BlockState> legacyCache = new HashMap<>();

    /** @param dataVersion the file's data version; 0 or less means "current" (no fixing) */
    public BlockStateReader(int dataVersion) {
        this.currentVersion = currentDataVersion();
        this.dataVersion = dataVersion <= 0 ? this.currentVersion : dataVersion;
    }

    public static int currentDataVersion() {
        return SharedConstants.getCurrentVersion().dataVersion().version();
    }

    public int dataVersion() {
        return this.dataVersion;
    }

    public Set<String> unknown() {
        return this.unknown;
    }

    /** A {@code {Name, Properties}} compound (Litematica palettes, structure palettes). */
    public BlockState fromTag(CompoundTag tag) {
        String key = tag.toString();
        BlockState cached = this.cache.get(key);
        if (cached != null) {
            return cached;
        }
        CompoundTag fixed = this.dataVersion < this.currentVersion ? fixTag(tag, this.dataVersion, this.currentVersion) : tag;
        BlockState state = this.readTag(fixed);
        this.cache.put(key, state);
        return state;
    }

    /** A flat state string, e.g. {@code minecraft:oak_stairs[facing=north,half=top]} (Sponge palettes). */
    public BlockState fromString(String text) {
        BlockState cached = this.cache.get(text);
        if (cached != null) {
            return cached;
        }
        String fixed = text;
        if (this.dataVersion < this.currentVersion) {
            fixed = update(References.FLAT_BLOCK_STATE, StringTag.valueOf(text), this.dataVersion, this.currentVersion)
                    .asString().result().orElse(text);
        }
        BlockState state = this.parseFlat(fixed);
        this.cache.put(text, state);
        return state;
    }

    /** A pre-1.13 numeric id and metadata (MCEdit/Schematica). */
    public BlockState fromLegacy(int id, int meta) {
        int key = id << 4 | (meta & 15);
        BlockState cached = this.legacyCache.get(key);
        if (cached != null) {
            return cached;
        }
        BlockState state = AIR;
        if (id != 0) {
            Tag legacy = legacyTag(key);
            if (legacy instanceof CompoundTag compound && isAirName(compound) && meta != 0) {
                legacy = legacyTag(id << 4);
            }
            if (legacy instanceof CompoundTag compound && !isAirName(compound)) {
                state = this.readTag(fixTag(compound, FLATTENING_VERSION, this.currentVersion));
            } else {
                this.unknown.add("#" + id + ":" + meta);
            }
        }
        this.legacyCache.put(key, state);
        return state;
    }

    private static Tag legacyTag(int idAndMeta) {
        Dynamic<?> dynamic = BlockStateData.getTag(idAndMeta);
        return dynamic.convert(NbtOps.INSTANCE).getValue();
    }

    private static boolean isAirName(CompoundTag tag) {
        return "minecraft:air".equals(nameOf(tag, "minecraft:air"));
    }

    /** Block id of a state compound: {@code id} (26.x) or {@code Name} (every older version and tool). */
    private static String nameOf(CompoundTag tag, String fallback) {
        return tag.getString("id").or(() -> tag.getString("Name")).orElse(fallback);
    }

    /**
     * Reads {@code {id, properties}} (26.x, what {@code NbtUtils} now reads) and {@code {Name, Properties}} (older
     * files that did not need fixing). Unknown properties and values are skipped.
     */
    private BlockState readTag(CompoundTag tag) {
        String name = nameOf(tag, "");
        if (!knownBlock(name)) {
            this.unknown.add(name.isEmpty() ? "?" : name);
            return AIR;
        }
        Block block = BuiltInRegistries.BLOCK.getValue(Identifier.tryParse(name));
        BlockState state = block.defaultBlockState();
        CompoundTag properties = tag.getCompound("properties").or(() -> tag.getCompound("Properties")).orElse(null);
        if (properties != null) {
            for (String key : properties.keySet()) {
                Property<?> property = block.getStateDefinition().getProperty(key);
                String value = properties.getStringOr(key, "");
                if (property != null) {
                    state = with(state, property, value);
                }
            }
        }
        return state;
    }

    private static <T extends Comparable<T>> BlockState with(BlockState state, Property<T> property, String value) {
        Optional<T> parsed = property.getValue(value);
        return parsed.isPresent() ? state.setValue(property, parsed.get()) : state;
    }

    private BlockState parseFlat(String text) {
        try {
            return BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK, text, false).blockState();
        } catch (CommandSyntaxException e) {
            int bracket = text.indexOf('[');
            String name = bracket < 0 ? text : text.substring(0, bracket);
            if (knownBlock(name)) {
                // Known block with a property 26.3 does not have: keep the block, default state.
                Identifier id = Identifier.tryParse(name);
                return BuiltInRegistries.BLOCK.getValue(id).defaultBlockState();
            }
            this.unknown.add(name);
            return AIR;
        }
    }

    private static boolean knownBlock(String name) {
        Identifier id = Identifier.tryParse(name);
        if (id == null) {
            return false;
        }
        Optional<Block> block = BuiltInRegistries.BLOCK.getOptional(id);
        return block.isPresent();
    }

    static CompoundTag fixTag(CompoundTag tag, int from, int to) {
        Tag fixed = update(References.BLOCK_STATE, tag, from, to).getValue();
        return fixed instanceof CompoundTag compound ? compound : tag;
    }

    private static Dynamic<Tag> update(DSL.TypeReference type, Tag value, int from, int to) {
        return DataFixers.getDataFixer().update(type, new Dynamic<>(NbtOps.INSTANCE, value), from, to);
    }
}
