package com.mentalfrostbyte.jello.gui.impl.jello.store;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mentalfrostbyte.jello.gui.impl.jello.store.StoreShelf.Kind;
import com.mentalfrostbyte.jello.gui.impl.jello.store.StoreShelf.Offer;
import com.mentalfrostbyte.jello.gui.impl.jello.store.StoreShelf.Section;
import com.mentalfrostbyte.jello.plugin.store.StoreEntry;
import com.mentalfrostbyte.jello.plugin.store.StoreEntry.State;
import com.mentalfrostbyte.jello.plugin.store.StoreEntry.Waiting;
import com.mentalfrostbyte.jello.plugin.store.StoreListing;
import com.mentalfrostbyte.jello.plugin.store.StorePower;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Which plugins the store shows where, and what their cards offer. */
class StoreShelfTest {
    private static StoreListing listing(String id, String title, String kind, boolean featured, String... uses) {
        return new StoreListing(id, title, "Does things", "Somebody", "1.0.0", "26.4.1", "", 1, id + ".jar", "", "", 1L, "MIT",
                "https://github.com/me/x", "", false, kind, "", featured, "", "", List.of(uses));
    }

    private static StoreEntry entry(StoreListing l, State state, String installed, Waiting waiting, boolean canUpdate) {
        return new StoreEntry(l.id(), l.title(), l, state, "", 0.0F, installed, waiting, false, canUpdate, false);
    }

    private final StoreEntry map = entry(listing("map", "Seed map", "world", false), State.AVAILABLE, null, null, false);
    private final StoreEntry chat = entry(listing("chat", "Chat tools", "hud", true), State.INSTALLED, "1.0.0", null, false);
    private final StoreEntry boss = entry(listing("boss", "Boss timers", "combat", false), State.UPDATE_READY, "0.9.0", null, true);
    private final StoreEntry gone = entry(listing("gone", "Going", "", false), State.WAITING_FOR_RESTART, "1.0.0", Waiting.REMOVE, false);
    private final StoreEntry own = new StoreEntry("own", "My own", null, State.INSTALLED, "", 0.0F, "1", null, false, false, false);
    private final List<StoreEntry> all = List.of(this.map, this.chat, this.boss, this.gone, this.own);

    private List<String> pick(Section section, Kind kind, String search) {
        return StoreShelf.pick(this.all, section, kind, search).stream().map(StoreEntry::id).toList();
    }

    @Test
    void sectionsKindsAndSearchNarrowTheCards() {
        assertEquals(List.of("map", "chat", "boss", "gone"), this.pick(Section.DISCOVER, null, " "));
        assertEquals(List.of("chat", "boss", "gone", "own"), this.pick(Section.INSTALLED, null, ""));
        assertEquals(List.of("boss"), this.pick(Section.UPDATES, null, ""));
        assertEquals(List.of("chat"), this.pick(Section.DISCOVER, Kind.HUD, ""));
        assertEquals(List.of("chat"), this.pick(Section.DISCOVER, null, "TOOLS chat"));
        assertEquals(List.of(), this.pick(Section.DISCOVER, Kind.WORLD, "chat"));
        assertFalse(StoreShelf.installed(this.gone), "it is not counted");
    }

    @Test
    void cardsOfferWhatCanBeDone() {
        assertEquals(Offer.INSTALL, StoreShelf.offer(this.map, null));
        assertEquals(Offer.UPDATE, StoreShelf.offer(this.boss, new StorePower(StorePower.State.ON, true, true, "")));
        assertEquals(Offer.RESTART, StoreShelf.offer(this.gone, null));
        assertEquals(Offer.INSTALLED, StoreShelf.offer(this.chat, null));
        assertEquals(Offer.ON, StoreShelf.offer(this.chat, new StorePower(StorePower.State.ON, true, true, "")));
        assertEquals(Offer.OFF, StoreShelf.offer(this.chat, new StorePower(StorePower.State.OFF, false, true, "")));
        assertEquals(Offer.STOPPED, StoreShelf.offer(this.chat, new StorePower(StorePower.State.FAILED, false, false, "x")));
    }

    @Test
    void theBannerIsAFeaturedOneThatRunsHere() {
        assertEquals("chat", StoreShelf.featured(this.all).id());
        StoreEntry old = entry(listing("old", "Old", "", true), State.NOT_COMPATIBLE, null, null, false);
        assertEquals("map", StoreShelf.featured(List.of(old, this.map)).id());
        assertNull(StoreShelf.featured(List.of(old, this.own)));
    }

    @Test
    void theRestartRowCountsWhatWaits() {
        StoreEntry start = entry(listing("a", "A", "", false), State.WAITING_FOR_RESTART, "1.0.0", Waiting.START, false);
        assertEquals("", StoreShelf.restartLine(List.of(this.map, this.chat), 0));
        assertTrue(StoreShelf.restartLine(List.of(start), 0).startsWith("1 plugin starts"));
        assertTrue(StoreShelf.restartLine(List.of(start, start), 0).startsWith("2 plugins start "));
        assertTrue(StoreShelf.restartLine(List.of(start, this.gone), 0).startsWith("2 plugins change"));
        assertTrue(StoreShelf.restartLine(List.of(), 1).startsWith("1 plugin changes"));
    }

    @Test
    void thePageAlwaysSaysWhetherItGoesOnline() {
        assertEquals(List.of("Adds a layer to the Atlas", "Doesn't go online"),
                StoreShelf.uses(listing("a", "A", "", false, "offline", "atlas", "later")).stream().map(StoreShelf.Use::label).toList());
        assertEquals("Goes online", StoreShelf.uses(listing("a", "A", "", false, "online", "offline")).getLast().label());
        assertEquals("Doesn't say whether it goes online", StoreShelf.uses(listing("a", "A", "", false)).getLast().label());
        assertEquals("GitHub", StoreShelf.source("https://github.com/me/x"));
        assertEquals("example.org", StoreShelf.source("https://www.example.org/x?y"));
    }
}
