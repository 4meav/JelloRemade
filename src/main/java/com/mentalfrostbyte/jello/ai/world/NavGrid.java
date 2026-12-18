package com.mentalfrostbyte.jello.ai.world;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The live nav cache (plan 3.1, 3.4): sections by key and loaded columns. Writers (the cache's worker and the client
 * thread) swap whole sections atomically; readers (the planner thread) always see a consistent section. Memory only.
 */
public final class NavGrid implements NavWorld {
    private final NavTable table;
    private final Map<Long, NavSection> sections = new ConcurrentHashMap<>();
    private final Map<Long, ColumnSummary> columns = new ConcurrentHashMap<>();
    private final int minY;
    private final int maxY;

    public NavGrid(NavTable table, int minY, int maxY) {
        this.table = table;
        this.minY = minY;
        this.maxY = maxY;
    }

    @Override
    public NavTable table() {
        return this.table;
    }

    @Override
    public NavSection section(int sx, int sy, int sz) {
        return this.sections.get(NavWorld.sectionKey(sx, sy, sz));
    }

    @Override
    public int minY() {
        return this.minY;
    }

    @Override
    public int maxY() {
        return this.maxY;
    }

    @Override
    public boolean columnLoaded(int x, int z) {
        ColumnSummary summary = this.columns.get(NavWorld.columnKey(x >> 4, z >> 4));
        return summary != null && summary.loaded();
    }

    public void put(int sx, int sy, int sz, NavSection section) {
        this.sections.put(NavWorld.sectionKey(sx, sy, sz), section);
    }

    /** Swaps one block's id (block update packets). Ignored when the section is not cached. */
    public void setId(int x, int y, int z, int id) {
        long key = NavWorld.sectionKey(x >> 4, y >> 4, z >> 4);
        this.sections.computeIfPresent(key, (k, section) -> section.with(x & 15, y & 15, z & 15, id));
    }

    /** Swaps several ids in one section with one copy. Ignored when the section is not cached. */
    public void setIds(long sectionKey, int n, int[] indexes, int[] ids) {
        this.sections.computeIfPresent(sectionKey, (k, section) -> section.with(n, indexes, ids));
    }

    public boolean hasSection(long sectionKey) {
        return this.sections.containsKey(sectionKey);
    }

    /** Puts a column's summary; marks it loaded. */
    public void putColumn(int cx, int cz, ColumnSummary summary) {
        this.columns.put(NavWorld.columnKey(cx, cz), summary);
    }

    public ColumnSummary column(int cx, int cz) {
        return this.columns.get(NavWorld.columnKey(cx, cz));
    }

    /** Drops a column's sections; keeps its summary (marked unloaded) for long trips and Explore. */
    public void unloadColumn(int cx, int cz) {
        for (int sy = this.minY >> 4; sy < this.maxY + 15 >> 4; sy++) {
            this.sections.remove(NavWorld.sectionKey(cx, sy, cz));
        }
        this.columns.computeIfPresent(NavWorld.columnKey(cx, cz), (k, summary) -> summary.unloaded());
    }

    /** Drops summaries farther than {@code radius} chunks from a chunk (keeps memory bounded). */
    public void trimColumns(int cx, int cz, int radius) {
        this.columns.entrySet().removeIf(e -> {
            long key = e.getKey();
            int x = (int) (key >> 32);
            int z = (int) key;
            return Math.abs(x - cx) > radius || Math.abs(z - cz) > radius;
        });
    }

    public void clear() {
        this.sections.clear();
        this.columns.clear();
    }

    public int sectionCount() {
        return this.sections.size();
    }

    public int loadedColumns() {
        int n = 0;
        for (ColumnSummary summary : this.columns.values()) {
            if (summary.loaded()) {
                n++;
            }
        }
        return n;
    }

    public Map<Long, ColumnSummary> columns() {
        return this.columns;
    }

    /** Approximate bytes held, for the engine card. */
    public long bytes() {
        long total = 0;
        for (NavSection section : this.sections.values()) {
            total += section.bytes() + 48;
        }
        return total + this.columns.size() * (long) ColumnSummary.BYTES;
    }
}
