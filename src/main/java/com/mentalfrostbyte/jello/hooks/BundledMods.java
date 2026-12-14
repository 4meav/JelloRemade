package com.mentalfrostbyte.jello.hooks;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.metadata.ModOrigin;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Which loaded mods are the copies Jello ships (lane G1). The third-party mods are separate jars next to the Jello jar,
 * listed in {@code META-INF/jello/bundled-mods.json} (the same file as {@code build/libs/mods/bundled-mods.json}); a mod
 * the player installed themselves has another file name. Any of these mods may be absent, and nothing here needs one.
 */
public final class BundledMods {
    private static final Logger LOGGER = LoggerFactory.getLogger("Sigma/BundledMods");
    private static final String MANIFEST = "/META-INF/jello/bundled-mods.json";
    private static volatile Map<String, String> files;

    private BundledMods() {
    }

    /** Mod id to jar file name, from a manifest; empty when it cannot be read. */
    static Map<String, String> parse(InputStream manifest) {
        Map<String, String> result = new HashMap<>();
        try (InputStreamReader reader = new InputStreamReader(manifest, StandardCharsets.UTF_8)) {
            for (JsonElement mod : JsonParser.parseReader(reader).getAsJsonObject().getAsJsonArray("mods")) {
                JsonObject entry = mod.getAsJsonObject();
                result.put(entry.get("id").getAsString(), entry.get("file").getAsString());
            }
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("Could not read the bundled mods list", e);
            result.clear();
        }
        return result;
    }

    private static Map<String, String> files() {
        Map<String, String> loaded = files;
        if (loaded == null) {
            try (InputStream in = BundledMods.class.getResourceAsStream(MANIFEST)) {
                loaded = in == null ? Map.of() : parse(in);
            } catch (IOException e) {
                loaded = Map.of();
            }
            files = loaded;
        }
        return loaded;
    }

    /** True when {@code fileName} is the jar the manifest lists for {@code modId}. */
    static boolean listed(Map<String, String> manifest, String modId, String fileName) {
        return fileName.equals(manifest.get(modId));
    }

    /**
     * True when the loaded copy of {@code modId} is one Jello ships: the jar the launcher put in place, or a jar nested
     * in Jello's own jar (older builds). False when the mod is not loaded, or when it is the player's own copy.
     */
    public static boolean provided(String modId) {
        ModContainer container = FabricLoader.getInstance().getModContainer(modId).orElse(null);
        if (container == null) {
            return false;
        }
        if (container.getContainingMod().map(parent -> parent.getMetadata().getId().equals("sigma")).orElse(false)) {
            return true;
        }
        if (container.getOrigin().getKind() != ModOrigin.Kind.PATH) {
            return false;
        }
        Map<String, String> manifest = files();
        for (Path path : container.getOrigin().getPaths()) {
            Path name = path.getFileName();
            if (name != null && listed(manifest, modId, name.toString())) {
                return true;
            }
        }
        return false;
    }
}
