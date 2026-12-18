package com.mentalfrostbyte.jello.module.impl.world.b5;

import com.mentalfrostbyte.jello.atlas.Atlas;
import com.mentalfrostbyte.jello.atlas.data.ChunkData;
import com.mentalfrostbyte.jello.atlas.data.TerrainStore;
import com.mentalfrostbyte.jello.atlas.route.RouteSession;
import com.mentalfrostbyte.jello.atlas.ui.AtlasScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/**
 * Portal Linker's only window into Atlas: the surface colours of an area of any dimension, and centring the open map
 * on a place. Kept in one
 * class because the store is being reworked; nothing else in this package touches it.
 */
final class AtlasPeek {
    /** Where the map has not been seen (the minimap's background). */
    static final int UNSEEN = 0xFF20324A;

    private AtlasPeek() {
    }

    /** Whether Atlas has a store open (a world is loaded and Atlas is set up). */
    static boolean available() {
        return Atlas.get() != null && Atlas.get().store() != null;
    }

    /** Goes up when the stored map changes. */
    static long revision() {
        TerrainStore store = available() ? Atlas.get().store() : null;
        return store == null ? 0L : store.revision();
    }

    /**
     * Fills {@code argb} (row by row, {@code width} x {@code height}) with the surface colours of the area whose top-left
     * corner is (minX, minZ), {@code step} blocks a pixel. Regions not in memory are asked for and drawn as unseen.
     *
     * @return whether every seen chunk was in memory (nothing is still loading), and how many pixels are seen
     */
    static Fill fill(ResourceKey<Level> dimension, double minX, double minZ, double step, int width, int height, int[] argb) {
        TerrainStore store = available() ? Atlas.get().store() : null;
        String dim = RouteSession.dimensionId(dimension);
        boolean complete = true;
        int seen = 0;
        for (int py = 0; py < height; py++) {
            int z = (int) Math.floor(minZ + (py + 0.5) * step);
            for (int px = 0; px < width; px++) {
                int x = (int) Math.floor(minX + (px + 0.5) * step);
                int color = UNSEEN;
                if (store != null && store.has(dim, x >> 4, z >> 4)) {
                    if (store.isLoaded(dim, x >> 4, z >> 4)) {
                        ChunkData chunk = store.chunk(dim, x >> 4, z >> 4);
                        if (chunk != null) {
                            color = 0xFF000000 | chunk.color[(x & 15) + (z & 15) * 16];
                            seen++;
                        }
                    } else {
                        store.request(dim, x >> 4, z >> 4);
                        complete = false;
                    }
                }
                argb[py * width + px] = color;
            }
        }
        return new Fill(complete, seen);
    }

    record Fill(boolean complete, int seen) {
    }

    /** Centres an open Atlas on a column of {@code dimension}, through its public {@code showAt}. */
    static void showAt(Screen screen, ResourceKey<Level> dimension, double x, double z) {
        if (screen instanceof AtlasScreen atlas) {
            atlas.showAt(dimension, x, z);
        }
    }
}
