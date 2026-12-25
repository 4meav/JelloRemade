package com.mentalfrostbyte.jello.gui.impl.jello.hub;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import com.mentalfrostbyte.jello.util.JelloFolder;
import com.mojang.logging.LogUtils;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** How often each of Home's "Jump to" places was opened, kept in Jello's folder: the most used five show. */
public final class HubUse {
    private static final Gson GSON = new Gson();
    private static Map<String, Integer> counts;

    private HubUse() {
    }

    private static Path file() {
        return JelloFolder.dir().resolve("hub.json");
    }

    private static Map<String, Integer> counts() {
        if (counts == null) {
            counts = new HashMap<>();
            if (Files.isRegularFile(file())) {
                try {
                    Map<String, Integer> read = GSON.fromJson(Files.readString(file()), new TypeToken<Map<String, Integer>>() {
                    }.getType());
                    if (read != null) {
                        read.forEach((id, n) -> {
                            if (id != null && n != null) {
                                counts.put(id, n);
                            }
                        });
                    }
                } catch (IOException | RuntimeException e) {
                    LogUtils.getLogger().warn("Jello Hub: hub.json can't be read, starting over", e);
                }
            }
        }

        return counts;
    }

    public static void used(String id) {
        counts().merge(id, 1, Integer::sum);
        try {
            Files.createDirectories(file().getParent());
            Files.writeString(file(), GSON.toJson(counts));
        } catch (IOException e) {
            LogUtils.getLogger().warn("Jello Hub: hub.json can't be saved", e);
        }
    }

    /** True the first time it is asked about {@code id} on this computer. */
    public static boolean first(String id) {
        if (counts().containsKey(id)) {
            return false;
        }

        used(id);
        return true;
    }

    /** {@code ids} with the most used first; as given where they are even. */
    static List<String> sorted(List<String> ids) {
        return sorted(ids, counts());
    }

    static List<String> sorted(List<String> ids, Map<String, Integer> counts) {
        List<String> out = new ArrayList<>(ids);
        out.sort(Comparator.comparingInt((String id) -> counts.getOrDefault(id, 0)).reversed());
        return out;
    }
}
