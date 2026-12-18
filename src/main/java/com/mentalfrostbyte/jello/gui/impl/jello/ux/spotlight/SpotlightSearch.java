package com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight;

import com.mentalfrostbyte.jello.i18n.JelloText;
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
 *   results, recent ones, suggestions for right now, the actions and screens, and the nearest places.</li>
 *   <li>A query starting with "." lists commands, with a "Run" row for the typed line.</li>
 *   <li>Otherwise each visible item is matched by {@link Fuzzy} on its title, then its alt text at half weight, then
 *   (three letters or more, at a word start) its description, always below any title or alt match. Pinned results
 *   get +120 and recent ones up to +90; a setting gets +40 while its module is on and half its module's recent bonus,
 *   so "range" puts the Range of the module you use first. Equal scores keep top-level settings before a mode's, then
 *   shorter titles, then alphabetical order. Groups (one per kind) are ordered by their best result; each shows a few
 *   rows and a "Show N more" row that expands it. An item's {@code boost} (a friend on your server, a place nearby, the
 *   party you are in) is added to its score.</li>
 *   <li>A quick answer ({@link QuickAnswer}) always comes first and starts selected.</li>
 *   <li>When nothing matches: what you may have meant (one or two typos forgiven), what can be done anyway, and
 *   things to try.</li>
 * </ul>
 */
public final class SpotlightSearch {
    public enum RowType {HEADER, ITEM, MORE, MESSAGE, CHIPS}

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
        /** For a message row: its second line. */
        public String detail;
        /** For a chips row: queries to try. */
        public List<String> chips;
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
        /** Where the plugin chip starts ({@link PaletteItem#chip}); 0 when the row has none. */
        public float viewChipX;
        public String viewHint;
        public long viewHintAt;
        public float viewLaidOutFor = -1;
        /** The inline buttons' x and width pairs, from the card's left edge. */
        public float[] viewButtons;

        public boolean selectable() {
            return this.type != RowType.HEADER && this.type != RowType.MESSAGE;
        }

        void reset() {
            this.type = null;
            this.kind = null;
            this.label = null;
            this.item = null;
            this.matches = NONE;
            this.score = 0;
            this.hidden = 0;
            this.detail = null;
            this.chips = null;
            this.y = 0;
            this.h = 0;
            this.viewRuns = null;
            this.viewRunMatched = null;
            this.viewRunX = null;
            this.viewPathX = null;
            this.viewTitleX = 0;
            this.viewSubtitle = null;
            this.viewSubtitleX = 0;
            this.viewChipX = 0;
            this.viewHint = null;
            this.viewHintAt = 0;
            this.viewLaidOutFor = -1;
            this.viewButtons = null;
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
        GROUP_LIMIT.put(PaletteItem.Kind.PLACE, 5);
        GROUP_LIMIT.put(PaletteItem.Kind.PERSON, 4);
        GROUP_LIMIT.put(PaletteItem.Kind.PARTY, 4);
        GROUP_LIMIT.put(PaletteItem.Kind.STUDIO, 5);
        GROUP_LIMIT.put(PaletteItem.Kind.SERVER, 4);
        GROUP_LIMIT.put(PaletteItem.Kind.SCREEN, 5);
        GROUP_LIMIT.put(PaletteItem.Kind.ACTION, 4);
        GROUP_LIMIT.put(PaletteItem.Kind.MODULE, 6);
        GROUP_LIMIT.put(PaletteItem.Kind.SETTING, 6);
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
            this.ranked(q.trim(), all, pinned, recents);
        }
    }

    // ---- the three modes ----

    private void commands(String q, List<PaletteItem> all) {
        if (q.trim().length() > 1) {
            this.header(PaletteItem.Kind.COMMAND, JelloText.t("spotlight.header.command", "COMMAND"));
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
        this.group(PaletteItem.Kind.COMMAND, PaletteItem.Kind.COMMAND.header(), commands);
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
        this.list(PaletteItem.Kind.ACTION, JelloText.t("spotlight.header.pinned", "PINNED"), pins);
        List<Scored> recent = new ArrayList<>();
        for (String key : recents) {
            PaletteItem item = byKey.get(key);
            if (item != null && item.isVisible() && !shown.contains(item) && recent.size() < 5) {
                recent.add(new Scored(item, 0, NONE));
                shown.add(item);
            }
        }
        this.list(PaletteItem.Kind.ACTION, JelloText.t("spotlight.header.recent", "RECENT"), recent);
        List<Scored> suggested = new ArrayList<>();
        for (PaletteItem item : all) {
            if (item.suggested && !shown.contains(item) && item.isVisible() && suggested.size() < 3) {
                suggested.add(new Scored(item, 0, NONE));
                shown.add(item);
            }
        }
        PaletteItem tryIt = PaletteIndex.tryQuickAnswer();
        suggested.add(new Scored(tryIt, 0, NONE));
        this.list(PaletteItem.Kind.ACTION, JelloText.t("spotlight.header.suggested", "SUGGESTED"), suggested);
        List<Scored> actions = new ArrayList<>();
        List<PaletteItem> places = new ArrayList<>();
        for (PaletteItem item : all) {
            if (shown.contains(item) || !item.isVisible()) {
                continue;
            }
            if (item.kind == PaletteItem.Kind.ACTION || item.kind == PaletteItem.Kind.SCREEN) {
                actions.add(new Scored(item, 0, NONE));
            } else if (item.kind == PaletteItem.Kind.PLACE) {
                places.add(item);
            }
        }
        this.list(PaletteItem.Kind.ACTION, PaletteItem.Kind.ACTION.header(), actions);
        places.sort(Comparator.comparingDouble(PaletteItem::distanceSort));
        List<Scored> nearby = new ArrayList<>();
        for (int i = 0; i < Math.min(3, places.size()); i++) {
            nearby.add(new Scored(places.get(i), 0, NONE));
        }
        this.list(PaletteItem.Kind.PLACE, JelloText.t("spotlight.header.nearbyPlaces", "NEARBY PLACES"), nearby);
    }

    private void ranked(String typed, List<PaletteItem> all, Predicate<String> pinned, List<String> recents) {
        String q = typed.toLowerCase(Locale.ROOT);
        if (q.isEmpty()) {
            return;
        }
        PaletteIndex.Quick quick = PaletteIndex.quick(typed);
        if (quick != null) {
            this.header(PaletteItem.Kind.QUICK, JelloText.t("spotlight.header.quickAnswer", "QUICK ANSWER"));
            this.item(quick.answer(), 0, NONE);
            if (!quick.followUps().isEmpty()) {
                this.header(PaletteItem.Kind.ACTION, PaletteItem.Kind.ACTION.header());
                for (PaletteItem item : quick.followUps()) {
                    this.item(item, 0, NONE);
                }
            }
        }
        // B5-AI: Jello AI's answer to a phrase ("mine 32 diamonds", "go home"), above the ranked results
        List<PaletteItem> ai = com.mentalfrostbyte.jello.ai.tell.ui.TellSpotlight.withTell( // B5-TELL: "Tell Jello: …" row last
                com.mentalfrostbyte.jello.gui.impl.jello.ai.AiSpotlight.answer(typed), typed);
        if (!ai.isEmpty()) {
            this.header(PaletteItem.Kind.ACTION, "JELLO AI");
            ai.forEach(item -> this.item(item, 0, NONE));
            for (com.mentalfrostbyte.jello.gui.impl.jello.ai.AiSpotlight.Section section
                    : com.mentalfrostbyte.jello.gui.impl.jello.ai.AiSpotlight.related(typed, all)) {
                this.header(section.kind(), section.kind().header());
                section.items().forEach(item -> this.item(item, 0, NONE));
            }
        }
        List<PaletteItem> typedRows = PaletteIndex.typed(typed);
        for (PaletteItem item : typedRows) {
            this.header(item.kind, item.header != null ? item.header : item.kind.header());
            this.item(item, 0, NONE);
        }
        Map<String, Integer> recentRank = new HashMap<>();
        for (int i = 0; i < recents.size(); i++) {
            recentRank.putIfAbsent(recents.get(i), i);
        }
        for (List<Scored> group : this.groups.values()) {
            group.clear();
        }
        // whether anything matched by more than letters scattered through an alias
        boolean solid = false;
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
                solid = true;
            } else {
                // server names and the like sit in the alias of the new kinds: there only the text as typed counts
                Fuzzy.Match alt = item.altLower.isEmpty() || wholeAlias(item.kind) && !item.altLower.contains(q) ? null
                        : Fuzzy.matchLower(q, item.alt, item.altLower);
                if (alt != null) {
                    score = alt.score() / 2;
                    solid |= item.altLower.contains(q);
                    if (item.keywordBoost > 0 && q.length() >= 4 && Fuzzy.wordIndex(q, item.alt, item.altLower) >= 0) {
                        score += item.keywordBoost;
                    }
                } else {
                    int at = q.length() < 3 || item.descriptionLower.isEmpty() ? -1 : Fuzzy.wordIndex(q, item.description, item.descriptionLower);
                    if (at < 0) {
                        continue;
                    }
                    score = DESCRIPTION_BASE + Math.max(0, 200 - at);
                    solid = true;
                }
                matches = NONE;
            }
            score += item.boost;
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
        if (quick == null && !solid) {
            this.meant(typed, all);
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
            List<Scored> group = this.groups.get(kind);
            String header = group.get(0).item().header;
            this.group(kind, header == null ? kind.header() : header, group);
        }
        if (quick != null) {
            this.header(PaletteItem.Kind.QUICK, JelloText.t("spotlight.header.alsoTry", "ALSO TRY"));
            this.chips(quick.tries());
        } else if (order.isEmpty() && ai.isEmpty() && typedRows.isEmpty()) { // B5-AI: Jello AI's answer is a result
            this.nothing(typed, all);
        }
    }

    /**
     * A likely typo whose only matches are scattered letters ("hoem"): what was probably meant goes first, above
     * them.
     */
    private void meant(String typed, List<PaletteItem> all) {
        if (this.groups.values().stream().allMatch(List::isEmpty)) {
            return; // nothing at all: the "No results" card says it
        }
        List<PaletteItem> meant = Typos.closest(typed, all, 3);
        if (meant.isEmpty()) {
            return;
        }
        this.header(PaletteItem.Kind.ACTION, JelloText.t("spotlight.header.didYouMean", "DID YOU MEAN"));
        for (PaletteItem item : meant) {
            this.item(item, 0, NONE);
        }
        for (List<Scored> group : this.groups.values()) {
            group.removeIf(scored -> meant.contains(scored.item()));
        }
    }

    /** Kinds whose alias holds names and addresses, not other words for the result. */
    private static boolean wholeAlias(PaletteItem.Kind kind) {
        return switch (kind) {
            case PLACE, PERSON, PARTY, STUDIO, SERVER -> true;
            default -> false;
        };
    }

    /** "No results", what may have been meant, what can be done anyway, and things to type. */
    private void nothing(String typed, List<PaletteItem> all) {
        Row message = this.next();
        message.type = RowType.MESSAGE;
        message.kind = PaletteItem.Kind.ACTION;
        message.label = JelloText.t("spotlight.noResultsFor", "No results for \u201c{0}\u201d", typed);
        message.detail = PaletteIndex.searchedPlaces(all);
        List<PaletteItem> meant = Typos.closest(typed, all, 3);
        if (!meant.isEmpty()) {
            this.header(PaletteItem.Kind.ACTION, JelloText.t("spotlight.header.didYouMean", "DID YOU MEAN"));
            for (PaletteItem item : meant) {
                this.item(item, 0, NONE);
            }
        }
        List<PaletteItem> anyway = PaletteIndex.anyway(typed);
        if (!anyway.isEmpty()) {
            this.header(PaletteItem.Kind.ACTION, JelloText.t("spotlight.header.doItAnyway", "DO IT ANYWAY"));
            for (PaletteItem item : anyway) {
                this.item(item, 0, NONE);
            }
        }
        this.header(PaletteItem.Kind.ACTION, JelloText.t("spotlight.header.tryTyping", "TRY TYPING"));
        this.chips(PaletteIndex.tries(all));
    }

    private void chips(List<String> chips) {
        Row row = this.next();
        row.type = RowType.CHIPS;
        row.kind = PaletteItem.Kind.ACTION;
        row.chips = chips;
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
            more.label = JelloText.t("spotlight.showMore", "Show {0} more", more.hidden);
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
