package com.mentalfrostbyte.jello.ai.design;

import com.mentalfrostbyte.jello.schematic.Materials;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.GameMasterBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;
import org.jspecify.annotations.Nullable;

import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** Reads "oak_log[axis=x]" and says no to anything unknown, unobtainable or for operators. Never guesses. */
final class DesignBlocks {
    private static final Pattern FORM = Pattern.compile("(?:([a-z0-9_.-]+):)?([a-z0-9_./-]+)(?:\\[([^\\[\\]]*)])?");
    /** Blocks with an item that survival never gives, or that no click puts down as they are. */
    private static final Set<String> NEVER = Set.of("bedrock", "barrier", "light", "structure_void", "end_portal_frame", "spawner",
            "trial_spawner", "vault", "reinforced_deepslate", "budding_amethyst", "petrified_oak_slab", "farmland", "dirt_path",
            "chorus_plant", "frogspawn", "suspicious_sand", "suspicious_gravel", "player_head", "player_wall_head");

    record Read(@Nullable BlockState state, Design.Problem.@Nullable Kind kind, String subject, String message) {
        static Read ok(BlockState state) {
            return new Read(state, null, "", "");
        }

        static Read bad(Design.Problem.Kind kind, String subject, String message) {
            return new Read(null, kind, subject, message);
        }
    }

    private DesignBlocks() {
    }

    static Read read(String text) {
        Matcher m = FORM.matcher(text.strip());
        if (!m.matches()) {
            return Read.bad(Design.Problem.Kind.FORM, "", "\"" + text + "\" is not a block id such as oak_planks or oak_log[axis=x]");
        }
        Identifier id = Identifier.tryParse((m.group(1) == null ? "minecraft" : m.group(1)) + ":" + m.group(2));
        Optional<Block> found = id == null ? Optional.empty() : BuiltInRegistries.BLOCK.getOptional(id);
        if (found.isEmpty()) {
            return Read.bad(Design.Problem.Kind.UNKNOWN_BLOCK, m.group(2), "there is no block called \"" + m.group(2) + "\"");
        }
        Block block = found.get();
        if (!allowed(block)) {
            return Read.bad(Design.Problem.Kind.NOT_ALLOWED, m.group(2), "\"" + m.group(2) + "\" can't be used: survival players can't get or place it");
        }
        BlockState state = block.defaultBlockState();
        if (m.group(3) != null && !m.group(3).isBlank()) {
            for (String pair : m.group(3).split(",")) {
                String[] kv = pair.split("=", -1);
                Property<?> property = kv.length == 2 ? block.getStateDefinition().getProperty(kv[0].strip()) : null;
                if (property == null) {
                    return Read.bad(Design.Problem.Kind.FORM, "", "\"" + m.group(2) + "\" has no state \"" + pair.strip() + "\"; it has "
                            + block.getStateDefinition().getProperties().stream().map(Property::getName).sorted().collect(Collectors.joining(", ")));
                }
                BlockState next = with(state, property, kv[1].strip());
                if (next == null) {
                    return Read.bad(Design.Problem.Kind.FORM, "", "\"" + kv[1].strip() + "\" is no value for " + property.getName() + " of \""
                            + m.group(2) + "\"");
                }
                state = next;
            }
        }
        if (state.hasProperty(BlockStateProperties.WATERLOGGED) && state.getValue(BlockStateProperties.WATERLOGGED)) {
            if (m.group(3) != null && m.group(3).contains("waterlogged")) {
                return Read.bad(Design.Problem.Kind.FORM, "", "leave waterlogged out: Jello places no water");
            }
            state = state.setValue(BlockStateProperties.WATERLOGGED, false);
        }
        return Read.ok(state);
    }

    /** Air (to cut a hole), or a block that a survival player can hold and put down. */
    static boolean allowed(Block block) {
        if (block.defaultBlockState().isAir()) {
            return true;
        }
        String path = BuiltInRegistries.BLOCK.getKey(block).getPath();
        return !(block instanceof GameMasterBlock) && !NEVER.contains(path) && !path.startsWith("infested_") && !path.startsWith("test_")
                && Materials.itemFor(block.defaultBlockState()) instanceof BlockItem;
    }

    private static <T extends Comparable<T>> @Nullable BlockState with(BlockState state, Property<T> property, String value) {
        return property.getValue(value).map(v -> state.setValue(property, v)).orElse(null);
    }

    static String id(BlockState state) {
        return BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
    }
}
