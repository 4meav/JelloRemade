package com.mentalfrostbyte.jello.optivisuals;

import com.mentalfrostbyte.SigmaMod;
import java.io.BufferedReader;
import java.io.IOException;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.PreparableReloadListener;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.Mth;

/**
 * Visuals, Natural textures (lane M3): noise-like block textures are turned and mirrored per face, picked from the
 * block's position, so large areas of grass, sand or stone-like ground stop showing a repeating grid.
 * <p>Which textures, and how: a resource pack's {@code optifine/natural.properties} when the top pack has one (OptiFine's
 * format, {@code texture = 4 | 2 | F | 4F | 2F}: four turns, two turns, mirrored), otherwise the built-in list below.
 * Read on every resource reload, before the models are baked.
 */
public final class NaturalTextures {
    public static final int ROTATE_4 = 1;
    public static final int ROTATE_2 = 2;
    public static final int FLIP = 4;

    private static final Identifier PROPERTIES = Identifier.withDefaultNamespace("optifine/natural.properties");

    /** Tops and all-round ground textures turn and mirror; sides only mirror, so a grass edge stays on top. */
    private static final String[][] BUILT_IN = {
            {"4F", "grass_block_top", "dirt", "coarse_dirt", "rooted_dirt", "sand", "red_sand", "gravel", "clay", "netherrack", "end_stone",
                    "bedrock", "snow", "mycelium_top", "podzol_top", "soul_sand", "soul_soil", "moss_block", "mud", "crimson_nylium",
                    "warped_nylium"},
            {"F", "grass_block_side", "grass_block_side_overlay", "grass_block_snow", "mycelium_side", "podzol_side", "dirt_path_side",
                    "crimson_nylium_side", "warped_nylium_side"},
    };

    /** Texture (e.g. {@code minecraft:block/dirt}) → its mode bits; replaced whole on each reload. */
    private static volatile Map<Identifier, Integer> modes = builtIn();

    private NaturalTextures() {
    }

    /** The reload's data loader: reads the top pack's {@code natural.properties}, or keeps the built-in list. */
    public static CompletableFuture<Map<Identifier, Integer>> load(PreparableReloadListener.SharedState state, Executor executor) {
        return CompletableFuture.supplyAsync(() -> read(state.resourceManager()), executor);
    }

    static void apply(Map<Identifier, Integer> loaded) {
        modes = loaded;
    }

    /** The mode bits of a texture, 0 if it is not a natural one. */
    public static int mode(Identifier texture) {
        Integer mode = modes.get(texture);
        return mode != null ? mode : 0;
    }

    private static Map<Identifier, Integer> read(ResourceManager resources) {
        Optional<Resource> resource = resources.getResource(PROPERTIES);
        if (resource.isEmpty()) {
            return builtIn();
        }
        Map<Identifier, Integer> map = new HashMap<>();
        try (BufferedReader reader = resource.get().openAsReader()) {
            String line;
            while ((line = reader.readLine()) != null) {
                line = line.strip();
                int eq = line.indexOf('=');
                if (line.isEmpty() || line.startsWith("#") || eq <= 0) {
                    continue;
                }
                Identifier texture = texture(line.substring(0, eq).strip());
                int mode = parseMode(line.substring(eq + 1).strip());
                if (texture != null && mode != 0) {
                    map.put(texture, mode);
                }
            }
        } catch (IOException | RuntimeException e) {
            SigmaMod.LOGGER.warn("Natural textures: could not read {} ({}), using the built-in list", PROPERTIES, e.toString());
            return builtIn();
        }
        return map;
    }

    /** {@code grass_block_top}, {@code block/grass_block_top} or {@code minecraft:block/grass_block_top}. */
    private static Identifier texture(String key) {
        String name = key.toLowerCase(Locale.ROOT);
        String namespace = "minecraft";
        int colon = name.indexOf(':');
        if (colon >= 0) {
            namespace = name.substring(0, colon);
            name = name.substring(colon + 1);
        }
        if (name.endsWith(".png")) {
            name = name.substring(0, name.length() - 4);
        }
        if (!name.contains("/")) {
            name = "block/" + name;
        }
        return Identifier.tryParse(namespace + ":" + name);
    }

    static int parseMode(String value) {
        int mode = 0;
        for (int i = 0; i < value.length(); i++) {
            switch (Character.toUpperCase(value.charAt(i))) {
                case '4' -> mode |= ROTATE_4;
                case '2' -> mode |= ROTATE_2;
                case 'F' -> mode |= FLIP;
                default -> {
                }
            }
        }
        return mode;
    }

    private static Map<Identifier, Integer> builtIn() {
        Map<Identifier, Integer> map = new HashMap<>();
        for (String[] group : BUILT_IN) {
            int mode = parseMode(group[0]);
            for (int i = 1; i < group.length; i++) {
                map.put(Identifier.withDefaultNamespace("block/" + group[i]), mode);
            }
        }
        return map;
    }

    /**
     * How a face at a block turns: bits 0-1 the quarter turns, bit 2 mirrored. The same block and face always get the
     * same answer, so a grass side's base and overlay turn together.
     */
    public static int pick(int mode, int x, int y, int z, Direction face) {
        long seed = Mth.getSeed(x, y, z) ^ (face.ordinal() + 1) * 0x9E3779B97F4A7C15L;
        seed ^= seed >>> 29;
        int turns = 0;
        if ((mode & ROTATE_4) != 0) {
            turns = (int) (seed & 3);
        } else if ((mode & ROTATE_2) != 0) {
            turns = (int) (seed & 1) * 2;
        }
        boolean flip = (mode & FLIP) != 0 && ((seed >>> 2) & 1) != 0;
        return turns | (flip ? 4 : 0);
    }
}
