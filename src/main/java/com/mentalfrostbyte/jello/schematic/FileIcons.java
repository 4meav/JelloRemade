package com.mentalfrostbyte.jello.schematic;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The small picture of a file in a list: the block it has most of. A file is read for it once, in the background, when
 * a list first shows it; until then, and for a file too big to read just for that, there is none.
 */
public final class FileIcons {
    /** Bytes on disk; a file like that takes a second or more to read. */
    private static final long MOST = 2L * 1024L * 1024L;
    private static final String NONE = "";
    private static final Map<String, String> KNOWN = new ConcurrentHashMap<>();
    private static @Nullable ExecutorService reader;

    private FileIcons() {
    }

    /** An item id, or null. Asks for the file when nobody has yet: cheap, for every frame. */
    public static @Nullable String of(SchematicManager.SchematicFile file) {
        String key = file.relative() + "|" + file.modified();
        String known = KNOWN.get(key);
        if (known != null) {
            return known.isEmpty() ? null : known;
        }
        Schematic loaded = SchematicManager.get().schematic(file.relative());
        if (loaded != null) {
            KNOWN.put(key, icon(loaded));
        } else {
            KNOWN.put(key, NONE);
            if (file.size() <= MOST) {
                read(key, file);
            }
        }
        return null;
    }

    private static void read(String key, SchematicManager.SchematicFile file) {
        if (reader == null) {
            reader = Executors.newSingleThreadExecutor(work -> {
                Thread thread = new Thread(work, "Jello schematic icons");
                thread.setDaemon(true);
                thread.setPriority(Thread.MIN_PRIORITY);
                return thread;
            });
        }
        reader.execute(() -> {
            try {
                KNOWN.put(key, icon(SchematicLoader.load(file.path())));
            } catch (IOException | RuntimeException e) {
                // No picture; picking the file says what is wrong with it.
            }
        });
    }

    /** The item it takes most of, "" without one. */
    static String icon(Schematic schematic) {
        Map<Item, Long> counts = new HashMap<>();
        for (int i = 0; i < schematic.palette().size(); i++) {
            Item item = Materials.itemFor(schematic.palette().get(i));
            if (item instanceof BlockItem) {
                counts.merge(item, schematic.paletteCount(i) * Materials.itemCount(schematic.palette().get(i)), Long::sum);
            }
        }
        return counts.entrySet().stream().max(Map.Entry.comparingByValue()).map(e -> BuiltInRegistries.ITEM.getKey(e.getKey()).toString()).orElse(NONE);
    }
}
