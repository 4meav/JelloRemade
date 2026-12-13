package com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight;

import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxIcons;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight.SpotlightSearch.Row;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight.SpotlightSearch.RowType;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SpotlightSearchTest {
    private static final Predicate<String> NO_PINS = key -> false;

    private static PaletteItem module(String name, String description) {
        PaletteItem item = new PaletteItem(PaletteItem.Kind.MODULE, "module:" + name, name, description, UxIcons.MODULE);
        item.alt = "Combat";
        item.description = description;
        return item;
    }

    private static PaletteItem setting(String module, String name) {
        PaletteItem item = new PaletteItem(PaletteItem.Kind.SETTING, "setting:" + module + "/" + name, name, "", UxIcons.SETTING);
        item.alt = module + " " + name;
        item.path = new String[]{module};
        return item;
    }

    private static PaletteItem action(String key, String title) {
        return new PaletteItem(PaletteItem.Kind.ACTION, "action:" + key, title, "", UxIcons.CHEVRON_RIGHT);
    }

    private static List<String> keys(SpotlightSearch search) {
        List<String> keys = new ArrayList<>();
        for (Row row : search.rows()) {
            keys.add(row.type == RowType.ITEM ? row.item.key : row.type + ":" + row.label);
        }
        return keys;
    }

    @Test
    void aBlankQueryShowsNothingUntilBrowsing() {
        List<PaletteItem> all = List.of(action("open:clickgui", "Open ClickGUI"), module("KillAura", "Attacks entities"));
        SpotlightSearch search = new SpotlightSearch();
        search.search("", all, NO_PINS, List.of());
        assertTrue(search.rows().isEmpty(), "the empty bar, like 1.16");

        search.setBrowse(true);
        search.search("", all, key -> key.equals("module:KillAura"), List.of("action:open:clickgui"));
        assertEquals(List.of("HEADER:PINNED", "module:KillAura", "HEADER:RECENT", "action:open:clickgui"), keys(search));

        search.search("k", all, NO_PINS, List.of());
        assertFalse(search.browsing(), "typing ends browsing");
    }

    @Test
    void settingsMatchByNameAndDescriptionsRankLast() {
        List<PaletteItem> all = List.of(
                module("KillAura", "Attacks entities around you"),
                module("Reach", "Extends your range"),
                setting("KillAura", "Range"),
                setting("KillAura", "Rotations"));
        SpotlightSearch search = new SpotlightSearch();
        search.search("range", all, NO_PINS, List.of());
        assertEquals(List.of("HEADER:SETTINGS", "setting:KillAura/Range", "HEADER:MODULES", "module:Reach"), keys(search),
                "the setting by name first; the module only by its description, after it");
        Row range = search.rows().get(1);
        assertEquals(5, range.matches.length, "the matched letters are highlighted");

        search.search("killaura range", all, NO_PINS, List.of());
        assertTrue(keys(search).contains("setting:KillAura/Range"), "module and setting typed together match the setting");

        search.search("yo", all, NO_PINS, List.of());
        assertFalse(keys(search).contains("module:Reach"), "descriptions need three letters");
        search.search("tends", all, NO_PINS, List.of());
        assertFalse(keys(search).contains("module:Reach"), "and a word start");
    }

    @Test
    void pinsAndRecentsLiftEqualMatches() {
        List<PaletteItem> all = List.of(setting("Aimbot", "Range"), setting("KillAura", "Range"), setting("Reach", "Range"));
        SpotlightSearch search = new SpotlightSearch();
        search.search("range", all, NO_PINS, List.of());
        assertEquals("setting:Aimbot/Range", search.rows().get(1).item.key, "ties keep a stable order");

        search.search("range ", all, NO_PINS, List.of("setting:Reach/Range"));
        assertEquals("setting:Reach/Range", search.rows().get(1).item.key, "a recent result comes first");

        search.search("range", all, key -> key.equals("setting:KillAura/Range"), List.of("setting:Reach/Range"));
        assertEquals("setting:KillAura/Range", search.rows().get(1).item.key, "a pin beats a recent");
    }

    @Test
    void settingsOfModulesInUseComeFirst() {
        PaletteItem aimbotMode = setting("Aimbot", "Range");
        aimbotMode.path = new String[]{"Aimbot", "Basic"};
        PaletteItem autoFarm = setting("AutoFarm", "Range");
        PaletteItem killAura = setting("KillAura", "Range");
        killAura.parentKey = "module:KillAura";
        List<PaletteItem> all = List.of(aimbotMode, autoFarm, killAura);
        SpotlightSearch search = new SpotlightSearch();
        search.search("range", all, NO_PINS, List.of());
        assertEquals(List.of("HEADER:SETTINGS", "setting:AutoFarm/Range", "setting:KillAura/Range", "setting:Aimbot/Range"), keys(search),
                "top-level settings before a mode's");

        search.search("range ", all, NO_PINS, List.of("module:KillAura"));
        assertEquals("setting:KillAura/Range", search.rows().get(1).item.key, "the module just used lifts its settings");

        autoFarm.active = () -> true;
        search.search("range", all, NO_PINS, List.of());
        assertEquals("setting:AutoFarm/Range", search.rows().get(1).item.key, "a module that is on lifts its settings");
    }

    @Test
    void longGroupsCollapseIntoAShowMoreRowAndExpand() {
        List<PaletteItem> all = new ArrayList<>();
        for (int i = 0; i < 140; i++) {
            all.add(setting("Module" + i, "Range"));
        }
        SpotlightSearch search = new SpotlightSearch();
        search.search("range", all, NO_PINS, List.of());
        List<Row> rows = search.rows();
        assertEquals(1 + 6 + 1, rows.size());
        Row more = rows.get(rows.size() - 1);
        assertEquals(RowType.MORE, more.type);
        assertEquals(134, more.hidden);
        assertEquals("Show 134 more", more.label);

        search.expand(PaletteItem.Kind.SETTING);
        search.search("range", all, NO_PINS, List.of());
        assertEquals(1 + 140, search.rows().size(), "expanded: every result, no more row");

        search.search("rang", all, NO_PINS, List.of());
        assertEquals(1 + 6 + 1, search.rows().size(), "a new query collapses it again");
    }

    @Test
    void hiddenResultsAreSkipped() {
        PaletteItem hidden = setting("KillAura", "Range");
        hidden.visible = () -> false;
        SpotlightSearch search = new SpotlightSearch();
        search.search("range", List.of(hidden, setting("Reach", "Range")), NO_PINS, List.of());
        assertEquals(List.of("HEADER:SETTINGS", "setting:Reach/Range"), keys(search));
    }

    @Test
    void rowsAreReusedBetweenSearches() {
        List<PaletteItem> all = List.of(setting("KillAura", "Range"), setting("Reach", "Range"));
        SpotlightSearch search = new SpotlightSearch();
        search.search("range", all, NO_PINS, List.of());
        Row first = search.rows().get(1);
        first.viewSubtitle = "cached";
        search.search("rang", all, NO_PINS, List.of());
        assertSame(first, search.rows().get(1), "the same row object, from the pool");
        assertEquals(null, first.viewSubtitle, "with its view cache reset");
    }

    @Test
    void aDotListsCommandsWithARunRow() {
        PaletteItem help = new PaletteItem(PaletteItem.Kind.COMMAND, "command:help", ".help", "Shows help", UxIcons.COMMAND);
        PaletteItem bind = new PaletteItem(PaletteItem.Kind.COMMAND, "command:bind", ".bind", "Binds a key", UxIcons.COMMAND);
        SpotlightSearch search = new SpotlightSearch();
        search.search(".", List.of(help, bind, module("KillAura", "")), NO_PINS, List.of());
        assertEquals(Set.of("command:help", "command:bind"), Set.copyOf(keys(search).subList(1, 3)));

        search.search(".he", List.of(help, bind), NO_PINS, List.of());
        assertEquals("command-line", search.rows().get(1).item.key, "Run .he first");
        assertEquals("command:help", search.rows().get(3).item.key);
        assertEquals(1, search.rows().get(3).matches[0], "highlights skip the dot");
    }
}
