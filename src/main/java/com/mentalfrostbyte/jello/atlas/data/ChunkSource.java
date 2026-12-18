package com.mentalfrostbyte.jello.atlas.data;

import org.jspecify.annotations.Nullable;

/** Where map pictures read chunks from: the live store, or a fixed set such as a timeline snapshot. */
public interface ChunkSource {
    /** The chunk, or null where unexplored. Implementations say which threads may call this and whether it can block. */
    @Nullable ChunkData chunk(String dimension, int chunkX, int chunkZ);
}
