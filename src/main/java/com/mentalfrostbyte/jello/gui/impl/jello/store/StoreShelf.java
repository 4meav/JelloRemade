package com.mentalfrostbyte.jello.gui.impl.jello.store;

import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiIcon;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords;
import com.mentalfrostbyte.jello.plugin.store.StoreEntry;
import com.mentalfrostbyte.jello.plugin.store.StoreListing;
import com.mentalfrostbyte.jello.plugin.store.StorePower;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.jspecify.annotations.Nullable;

/** What the plugin store shows of its plugins: the sections, the kinds, the search, and what each card offers. */
final class StoreShelf {
    enum Section {
        DISCOVER, INSTALLED, UPDATES;

        String label() {
            return switch (this) {
                case DISCOVER -> AiWords.t("store.discover", "Discover");
                case INSTALLED -> AiWords.t("store.installed", "Installed");
                case UPDATES -> AiWords.t("store.updates", "Updates");
            };
        }
    }

    enum Kind {
        WORLD("world"), HUD("hud"), COMBAT("combat"), MUSIC("music"), AI("ai");

        /** The word in the store's list. */
        final String word;

        Kind(String word) {
            this.word = word;
        }

        String label() {
            return switch (this) {
                case WORLD -> AiWords.t("store.kind.world", "World and map");
                case HUD -> AiWords.t("store.kind.hud", "HUD");
                case COMBAT -> AiWords.t("store.kind.combat", "Combat");
                case MUSIC -> AiWords.t("store.kind.music", "Music");
                case AI -> AiWords.t("store.kind.ai", "Jello AI");
            };
        }
    }

    /** A plugin's picture: a glyph on a tile of two colours. */
    enum Tile {
        MAP(AiIcon.MAP, 0xFF3D99F6, 0xFF6A5BE8),
        CHAT(AiIcon.CHAT, 0xFF34C759, 0xFF1B9A8A),
        CLOCK(AiIcon.CLOCK, 0xFFF5A524, 0xFFE5534B),
        EYE(AiIcon.EYE, 0xFFE8508F, 0xFF8E3FE0),
        SHIELD(AiIcon.SHIELD, 0xFF69707C, 0xFF3A3F48),
        TARGET(AiIcon.CROSSHAIR, 0xFFE5534B, 0xFF8E2F5E),
        LIST(AiIcon.LIST, 0xFF14998A, 0xFF2E6FD0),
        PLAY(AiIcon.PLAY, 0xFF3CCF7E, 0xFF169A5A),
        SPARK(AiIcon.SPARK, 0xFF3D99F6, 0xFF34C759),
        BOX(AiIcon.BOX, 0xFF8A93A3, 0xFF5A6270);

        final AiIcon icon;
        final int light;
        final int dark;

        Tile(AiIcon icon, int light, int dark) {
            this.icon = icon;
            this.light = light;
            this.dark = dark;
        }

        /** The one the list names, else the one of its kind, else a box. */
        static Tile of(@Nullable StoreListing listing) {
            if (listing == null) {
                return BOX;
            }
            for (Tile tile : values()) {
                if (tile.name().toLowerCase(Locale.ROOT).equals(listing.icon())) {
                    return tile;
                }
            }
            return switch (listing.kind()) {
                case "world" -> MAP;
                case "hud" -> LIST;
                case "combat" -> TARGET;
                case "music" -> PLAY;
                case "ai" -> SPARK;
                default -> BOX;
            };
        }
    }

    /** What a card has at its right. */
    enum Offer {
        INSTALL, DOWNLOADING, UPDATE, RESTART, ON, OFF, STOPPED, NOT_HERE, TRY_AGAIN,
        /** Installed, and there is nothing to say about its switch. */
        INSTALLED
    }

    private StoreShelf() {
    }

    static Offer offer(StoreEntry plugin, @Nullable StorePower power) {
        return switch (plugin.state()) {
            case AVAILABLE -> Offer.INSTALL;
            case DOWNLOADING -> Offer.DOWNLOADING;
            case UPDATE_READY -> Offer.UPDATE;
            case WAITING_FOR_RESTART -> plugin.canUpdate() ? Offer.UPDATE : Offer.RESTART;
            case NOT_COMPATIBLE -> Offer.NOT_HERE;
            case FAILED -> Offer.TRY_AGAIN;
            case INSTALLED -> power == null ? Offer.INSTALLED : switch (power.state()) {
                case ON -> Offer.ON;
                case OFF -> Offer.OFF;
                case FAILED -> Offer.STOPPED;
                case RESTART -> Offer.RESTART;
            };
        };
    }

    /** It is in the mods folder and stays there. */
    static boolean installed(StoreEntry plugin) {
        return plugin.installed() != null && plugin.waiting() != StoreEntry.Waiting.REMOVE;
    }

    static boolean in(StoreEntry plugin, Section section) {
        return switch (section) {
            case DISCOVER -> plugin.listing() != null;
            // One on its way out is still shown: this is where it can be kept.
            case INSTALLED -> plugin.installed() != null;
            case UPDATES -> plugin.canUpdate();
        };
    }

    /** The plugins of a section and kind (null: all) that have every word of {@code search}, in the list's order. */
    static List<StoreEntry> pick(List<StoreEntry> plugins, Section section, @Nullable Kind kind, String search) {
        String[] words = search.toLowerCase(Locale.ROOT).strip().split("\\s+");
        List<StoreEntry> out = new ArrayList<>();
        for (StoreEntry plugin : plugins) {
            if (in(plugin, section) && (kind == null || plugin.listing() != null && plugin.listing().kind().equals(kind.word)) && matches(plugin, words)) {
                out.add(plugin);
            }
        }
        return out;
    }

    private static boolean matches(StoreEntry plugin, String[] words) {
        StoreListing l = plugin.listing();
        String text = (plugin.title() + ' ' + plugin.id() + (l == null ? "" : ' ' + l.summary() + ' ' + l.author() + ' ' + l.about())).toLowerCase(Locale.ROOT);
        for (String word : words) {
            if (!text.contains(word)) {
                return false;
            }
        }
        return true;
    }

    /** The plugin for the big place at the top: the first one the list features, else the first that runs here; or null. */
    static @Nullable StoreEntry featured(List<StoreEntry> plugins) {
        StoreEntry first = null;
        for (StoreEntry plugin : plugins) {
            if (plugin.listing() == null || plugin.state() == StoreEntry.State.NOT_COMPATIBLE) {
                continue;
            }
            if (plugin.listing().featured()) {
                return plugin;
            }
            if (first == null) {
                first = plugin;
            }
        }
        return first;
    }

    /** What a restart would do, in one line, or "" when nothing waits for one. {@code switched} plugins were turned on or off. */
    static String restartLine(List<StoreEntry> plugins, int switched) {
        int starts = 0;
        int all = switched;
        for (StoreEntry plugin : plugins) {
            if (plugin.waiting() != null) {
                all++;
                starts += plugin.waiting() == StoreEntry.Waiting.START ? 1 : 0;
            }
        }
        if (all == 0) {
            return "";
        }
        if (starts == all) {
            return all == 1 ? AiWords.t("store.restart.one", "1 plugin starts working after a restart. You can keep playing first.")
                    : AiWords.t("store.restart.many", "{0} plugins start working after a restart. You can keep playing first.", all);
        }
        return all == 1 ? AiWords.t("store.restart.change", "1 plugin changes after a restart. You can keep playing first.")
                : AiWords.t("store.restart.changes", "{0} plugins change after a restart. You can keep playing first.", all);
    }

    /** One line of "What it can use". */
    record Use(AiIcon icon, String label) {
    }

    /** The lines for the words in the list; the last one always says whether it goes online. */
    static List<Use> uses(StoreListing listing) {
        List<Use> uses = new ArrayList<>();
        for (String word : listing.uses()) {
            switch (word) {
                case "atlas" -> uses.add(new Use(AiIcon.MAP, AiWords.t("store.use.atlas", "Adds a layer to the Atlas")));
                case "modules" -> uses.add(new Use(AiIcon.BOX, AiWords.t("store.use.modules", "Adds modules and HUD elements")));
                case "screens" -> uses.add(new Use(AiIcon.LIST, AiWords.t("store.use.screens", "Adds its own screen and commands")));
                case "world" -> uses.add(new Use(AiIcon.EYE, AiWords.t("store.use.world", "Reads the world around you")));
                case "chat" -> uses.add(new Use(AiIcon.CHAT, AiWords.t("store.use.chat", "Reads or writes chat")));
                case "acts" -> uses.add(new Use(AiIcon.NAV, AiWords.t("store.use.acts", "Moves or acts for you")));
                default -> {
                }
            }
        }
        uses.add(listing.uses().contains("online") ? new Use(AiIcon.WARN, AiWords.t("store.use.online", "Goes online"))
                : listing.uses().contains("offline") ? new Use(AiIcon.LOCK, AiWords.t("store.use.offline", "Doesn't go online"))
                : new Use(AiIcon.LOCK, AiWords.t("store.use.unsaid", "Doesn't say whether it goes online")));
        return uses;
    }

    /** Where its page is: "GitHub", "Modrinth", else the address's host. */
    static String source(String page) {
        String host = page.replaceFirst("^https://(www\\.)?", "").replaceFirst("[/?#].*", "");
        return switch (host) {
            case "github.com" -> "GitHub";
            case "modrinth.com" -> "Modrinth";
            default -> host;
        };
    }
}
