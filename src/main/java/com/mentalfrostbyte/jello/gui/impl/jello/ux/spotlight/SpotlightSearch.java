package com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * The Spotlight's ranking, without drawing: turns a query into grouped rows. Runs once per change of the query (or of
 * the index), never per frame; the rows are pooled and reused, so a long list costs no allocation while it is drawn.
 * <ul>
 *   <li>A blank query shows nothing, like the 1.16 Spotlight; {@link #browse} (Down on the empty bar) lists pinned
 *   results, recent ones, the actions and the nearest waypoints.</li>
 *   <li>A query starting with "." lists commands, with a "Run" row for the typed line.</li>
 *   <li>Otherwise each visible item is matched by {@link Fuzzy} on its title, then its alt text at half weight, then
 *   (three letters or more, at a word start) its description, always below any title or alt match. Pinned results
 *   get +120 and recent ones up to +90; a setting gets +40 while its module is on and half its module's recent bonus,
 *   so "range" puts the Range of the module you use first. Equal scores keep top-level settings before a mode's, then
 *   shorter titles, then alphabetical order. Groups (one per kind) are ordered by their best result; each shows a few
 *   rows and a "Show N more" row that expands it.</li>
 * </ul>
 */
public final class SpotlightSearch {
    public enum RowType {HEADER, ITEM, MORE}

    /** One row of the list. The view may cache its layout in the {@code view*} fields; the search resets them. */
    public static final class Row {
        public RowType type;
        /** The group's kind (headers, "more" rows) or the item's. */
        public PaletteItem.Kind kind;
        /** Header text ("MODULES", "PINNED") or the "Show 12 more" label. */
        public String label;
        public PaletteItem item;
        /** Matched indices in {@code item.title}, for highlighting. */
        public int[] matches = NONE;
        public int score;
        /** For a "more" row: how many results it hides. */
        public int hidden;
        /** Position and height in list space, set by the view. */
        public float y;
        public float h;
        /**
         * View cache, so drawing a row allocates nothing: the title split into matched and unmatched runs with their x
         * offsets, the x of each path segment and of the title, the cut subtitle and its x, the right-hand hint and
         * when it was read, and the width the row was laid out for (-1: not yet).
         */
        public String[] viewRuns;
        public boolean[] viewRunMatched;
        public float[] viewRunX;
        public float[] viewPathX;
        public float viewTitleX;
        public String viewSubtitle;
        public float viewSubtitleX;
        public String viewHint;
        public long viewHintAt;
        public float viewLaidOutFor = -1;

        public boolean selectable() {
            return this.type != RowType.HEADER;
        }

        void reset() {
            this.type = null;
            this.kind = null;
            this.label = null;
            this.item = null;
            this.matches = NONE;
            this.score = 0;
            this.hidden = 0;
            this.y = 0;
            this.h = 0;
            this.viewRuns = null;
            this.viewRunMatched = null;
            this.viewRunX = null;
            this.viewPathX = null;
            this.viewTitleX = 0;
            this.viewSubtitle = null;
            this.viewSubtitleX = 0;
            this.viewHint = null;
            this.viewHintAt = 0;
            this.viewLaidOutFor = -1;
        }
    }

    static final int[] NONE = new int[0];
    static final int PIN_BONUS = 120;
    static final int RECENT_BONUS = 90;
    static final int RECENT_STEP = 10;
    static final int ACTIVE_BONUS = 40;
    /** Description matches sit below every title or alt match. */
    static final int DESCRIPTION_BASE = -500;
    /** Rows a group shows before its "Show N more" row. */
    private static final Map<PaletteItem.Kind, Integer> GROUP_LIMIT = new EnumMap<>(PaletteItem.Kind.class);

    static {
        GROUP_LIMIT.put(PaletteItem.Kind.ACTION, 4);
        GROUP_LIMIT.put(PaletteItem.Kind.MODULE, 6);
        GROUP_LIMIT.put(PaletteItem.Kind.SETTING, 6);
        GROUP_LIMIT.put(PaletteItem.Kind.WAYPOINT, 5);
        GROUP_LIMIT.put(PaletteItem.Kind.COMMAND, 6);
        GROUP_LIMIT.put(PaletteItem.Kind.FRIEND, 4);
    }

    private final List<Row> rows = new ArrayList<>();
    private final List<Row> pool = new ArrayList<>();
    private final Set<PaletteItem.Kind> expanded = EnumSet.noneOf(PaletteItem.Kind.class);
    private final Map<PaletteItem.Kind, List<Scored>> groups = new EnumMap<>(PaletteItem.Kind.class);
    private int used;
    private String lastQuery = "";
    private boolean browse;

    /** A match: the item, its score and its highlighted indices. */
    private record Scored(PaletteItem item, int score, int[] matches) {
    }

    /** The rows of the last search, top to bottom. */
    public List<Row> rows() {
        return this.rows;
    }

    /** True while the blank query lists suggestions instead of nothing. */
    public boolean browsing() {
        return this.browse;
    }

    public void setBrowse(boolean browse) {
        this.browse = browse;
    }

    /** Shows every result of {@code kind} (the "Show N more" row). */
    public void expand(PaletteItem.Kind kind) {
        this.expanded.add(kind);
    }

    /**
     * Ranks {@code all} for {@code query} into {@link #rows()}.
     *
     * @param pinned  whether a key is pinned
     * @param recents keys of recently run results, most recent first
     */
    public void search(String query, List<PaletteItem> all, Predicate<String> pinned, List<String> recents) {
        String q = query == null ? "" : query;
        if (!q.equals(this.lastQuery)) {
            // a new query collapses the groups again; browse ends once something is typed
            this.expanded.clear();
            if (!q.isBlank()) {
                this.browse = false;
            }
            this.lastQuery = q;
        }
        this.recycle();
        if (q.startsWith(".")) {
            this.commands(q, all);
        } else if (q.isBlank()) {
            if (this.browse) {
                this.suggestions(all, pinned, recents);
            }
        } else {
            this.ranked(q.toLowerCase(Locale.ROOT).trim(), all, pinned, recents);
        }
    }

    // ---- the three modes ----

    private void commands(String q, List<PaletteItem> all) {
        if (q.trim().length() > 1) {
            this.header(PaletteItem.Kind.COMMAND, "COMMAND");
            this.item(PaletteIndex.commandLine(q), 0, NONE);
        }
        if (q.indexOf(' ') > 0) {
            return;
        }
        String head = q.substring(1).toLowerCase(Locale.ROOT).trim();
        List<Scored> commands = new ArrayList<>();
        for (PaletteItem item : all) {
            if (item.kind != PaletteItem.Kind.COMMAND || !item.isVisible()) {
                continue;
            }
            item.prepare();
            if (head.isEmpty()) {
                commands.add(new Scored(item, 0, NONE));
                continue;
            }
            Fuzzy.Match m = Fuzzy.matchLower(head, item.title.substring(1), item.titleLower.substring(1));
            if (m != null) {
                commands.add(new Scored(item, m.score(), shift(m.indices(), 1)));
            }
        }
        commands.sort(ORDER);
        this.group(PaletteItem.Kind.COMMAND, PaletteItem.Kind.COMMAND.header, commands);
    }

    private void suggestions(List<PaletteItem> all, Predicate<String> pinned, List<String> recents) {
        Map<String, PaletteItem> byKey = new HashMap<>();
        for (PaletteItem item : all) {
            byKey.putIfAbsent(item.key, item);
        }
        List<PaletteItem> shown = new ArrayList<>();
        List<Scored> pins = new ArrayList<>();
        for (PaletteItem item : all) {
            if (pinned.test(item.key) && item.isVisible()) {
                pins.add(new Scored(item, 0, NONE));
                shown.add(item);
            }
        }
        this.list(PaletteItem.Kind.ACTION, "PINNED", pins);
        List<Scored> recent = new ArrayList<>();
        for (String key : recents) {
            PaletteItem item = byKey.get(key);
            if (item != null && item.isVisible() && !shown.contains(item) && recent.size() < 5) {
                recent.add(new Scored(item, 0, NONE));
                shown.add(item);
            }
        }
        this.list(PaletteItem.Kind.ACTION, "RECENT", recent);
        List<Scored> actions = new ArrayList<>();
        List<PaletteItem> waypoints = new ArrayList<>();
        for (PaletteItem item : all) {
            if (shown.contains(item) || !item.isVisible()) {
                continue;
            }
            if (item.kind == PaletteItem.Kind.ACTION) {
                actions.add(new Scored(item, 0, NONE));
            } else if (item.kind == PaletteItem.Kind.WAYPOINT) {
                waypoints.add(item);
            }
        }
        this.list(PaletteItem.Kind.ACTION, PaletteItem.Kind.ACTION.header, actions);
        waypoints.sort(Comparator.comparingDouble(PaletteItem::distanceSort));
        List<Scored> nearby = new ArrayList<>();
        for (int i = 0; i < Math.min(3, waypoints.size()); i++) {
            nearby.add(new Scored(waypoints.get(i), 0, NONE));
        }
        this.list(PaletteItem.Kind.WAYPOINT, "NEARBY WAYPOINTS", nearby);
    }

    private void ranked(String q, List<PaletteItem> all, Predicate<String> pinned, List<String> recents) {
        if (q.isEmpty()) {
            return;
        }
        Map<String, Integer> recentRank = new HashMap<>();
        for (int i = 0; i < recents.size(); i++) {
            recentRank.putIfAbsent(recents.get(i), i);
        }
        for (List<Scored> group : this.groups.values()) {
            group.clear();
        }
        for (PaletteItem item : all) {
            if (!item.isVisible()) {
                continue;
            }
            item.prepare();
            int score;
            int[] matches;
            Fuzzy.Match m = Fuzzy.matchLower(q, item.title, item.titleLower);
            if (m != null) {
                score = m.score();
                matches = m.indices();
            } else {
                Fuzzy.Match alt = item.altLower.isEmpty() ? null : Fuzzy.matchLower(q, item.alt, item.altLower);
                if (alt != null) {
                    score = alt.score() / 2;
                } else {
                    int at = q.length() < 3 || item.descriptionLower.isEmpty() ? -1 : Fuzzy.wordIndex(q, item.description, item.descriptionLower);
                    if (at < 0) {
                        continue;
                    }
                    score = DESCRIPTION_BASE + Math.max(0, 200 - at);
                }
                matches = NONE;
            }
            if (pinned.test(item.key)) {
                score += PIN_BONUS;
            }
            Integer rank = recentRank.get(item.key);
            if (rank != null) {
                score += Math.max(0, RECENT_BONUS - RECENT_STEP * rank);
            }
            if (item.active != null && item.active.getAsBoolean()) {
                score += ACTIVE_BONUS;
            }
            Integer parentRank = item.parentKey == null ? null : recentRank.get(item.parentKey);
            if (parentRank != null) {
                score += Math.max(0, RECENT_BONUS - RECENT_STEP * parentRank) / 2;
            }
            this.groups.computeIfAbsent(item.kind, k -> new ArrayList<>()).add(new Scored(item, score, matches));
        }
        List<PaletteItem.Kind> order = new ArrayList<>();
        for (Map.Entry<PaletteItem.Kind, List<Scored>> entry : this.groups.entrySet()) {
            if (!entry.getValue().isEmpty()) {
                entry.getValue().sort(ORDER);
                order.add(entry.getKey());
            }
        }
        order.sort(Comparator.comparingInt((PaletteItem.Kind k) -> -this.groups.get(k).get(0).score()).thenComparingInt(Enum::ordinal));
        for (PaletteItem.Kind kind : order) {
            this.group(kind, kind.header, this.groups.get(kind));
        }
    }

    // ---- building rows ----

    /** Best score first; then top-level settings before a mode's, shorter titles, then by title (a stable order). */
    private static final Comparator<Scored> ORDER = Comparator.comparingInt((Scored s) -> -s.score())
            .thenComparingInt(s -> s.item().path.length)
            .thenComparingInt(s -> s.item().title.length())
            .thenComparing(s -> s.item().titleLower == null ? s.item().title : s.item().titleLower)
            .thenComparing(s -> s.item().key);

    /** A group with its limit and a "Show N more" row. */
    private void group(PaletteItem.Kind kind, String header, List<Scored> items) {
        if (items.isEmpty()) {
            return;
        }
        int limit = this.expanded.contains(kind) ? Integer.MAX_VALUE : GROUP_LIMIT.getOrDefault(kind, 5);
        this.header(kind, header);
        int shown = Math.min(limit, items.size());
        for (int i = 0; i < shown; i++) {
            Scored s = items.get(i);
            this.item(s.item(), s.score(), s.matches());
        }
        if (items.size() > shown) {
            Row more = this.next();
            more.type = RowType.MORE;
            more.kind = kind;
            more.hidden = items.size() - shown;
            more.label = "Show " + more.hidden + " more";
        }
    }

    /** A group shown whole (pinned, recent, actions). */
    private void list(PaletteItem.Kind kind, String header, List<Scored> items) {
        if (items.isEmpty()) {
            return;
        }
        this.header(kind, header);
        for (Scored s : items) {
            this.item(s.item(), s.score(), s.matches());
        }
    }

    private void header(PaletteItem.Kind kind, String label) {
        Row row = this.next();
        row.type = RowType.HEADER;
        row.kind = kind;
        row.label = label;
    }

    private void item(PaletteItem item, int score, int[] matches) {
        Row row = this.next();
        row.type = RowType.ITEM;
        row.kind = item.kind;
        row.item = item;
        row.score = score;
        row.matches = matches;
    }

    private Row next() {
        Row row;
        if (this.used < this.pool.size()) {
            row = this.pool.get(this.used);
        } else {
            row = new Row();
            this.pool.add(row);
        }
        this.used++;
        row.reset();
        this.rows.add(row);
        return row;
    }

    private void recycle() {
        this.rows.clear();
        this.used = 0;
    }

    private static int[] shift(int[] indices, int by) {
        int[] out = new int[indices.length];
        for (int i = 0; i < indices.length; i++) {
            out[i] = indices[i] + by;
        }
        return out;
    }
}
