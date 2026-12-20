package com.mentalfrostbyte.jello.network.ui;

import com.mentalfrostbyte.jello.i18n.JelloNumbers;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.network.NetModels.Presence;
import com.mentalfrostbyte.jello.network.NetModels.State;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Locale;

/** The words the boards use for presence, places, times and distances. */
public final class Describe {
    private Describe() {
    }

    public static String dimension(String id) {
        return switch (id) {
            case "minecraft:overworld" -> JelloText.t("orbit.describe.overworld", "Overworld");
            case "minecraft:the_nether" -> JelloText.t("orbit.describe.nether", "Nether");
            case "minecraft:the_end" -> JelloText.t("orbit.describe.end", "The End");
            case "" -> "";
            default -> {
                String path = id.substring(id.indexOf(':') + 1).replace('_', ' ');
                yield path.isEmpty() ? "" : path.substring(0, 1).toUpperCase(Locale.ROOT) + path.substring(1);
            }
        };
    }

    /** "Pinegrove SMP · Overworld", "In the launcher", "Last seen 3 h ago". */
    public static String place(Presence presence) {
        if (presence.state() == State.OFFLINE) {
            return lastSeen(presence.lastSeenAt());
        }

        return switch (presence.activity()) {
            case "launcher" -> JelloText.t("orbit.describe.launcher", "In the launcher");
            case "menu" -> JelloText.t("orbit.describe.menu", "In the main menu");
            case "singleplayer" -> join(JelloText.t("orbit.describe.singleplayer", "Singleplayer"), dimension(presence.dimension()));
            case "multiplayer" -> presence.server() == null ? JelloText.t("orbit.describe.multiplayer", "In a multiplayer game")
                    : join(presence.server().name(), dimension(presence.dimension()));
            default -> presence.state() == State.IN_GAME ? JelloText.t("orbit.describe.inGame", "In game") : JelloText.t("orbit.describe.online", "Online");
        };
    }

    /** "Playing Skyfall Creative", for a toast. */
    public static String activity(Presence presence) {
        if (presence.server() != null) {
            return JelloText.t("orbit.describe.playing", "Playing {0}", presence.server().name());
        }

        return place(presence);
    }

    private static String join(String first, String second) {
        return second.isEmpty() ? first : first + " · " + second;
    }

    public static String lastSeen(long at) {
        if (at <= 0) {
            return JelloText.t("orbit.describe.offline", "Offline");
        }

        long minutes = Math.max(0, (System.currentTimeMillis() - at) / 60_000);
        if (minutes < 2) {
            return JelloText.t("orbit.describe.lastSeenNow", "Last seen just now");
        }

        if (minutes < 60) {
            return JelloText.t("orbit.describe.lastSeenMin", "Last seen {0} min ago", minutes);
        }

        if (minutes < 24 * 60) {
            return JelloText.t("orbit.describe.lastSeenHour", "Last seen {0} h ago", minutes / 60);
        }

        return JelloText.t("orbit.describe.lastSeen", "Last seen {0}", dayInText(at));
    }

    /** "Today", "Yesterday", "3 days ago" or a date. */
    public static String day(long at) {
        LocalDate then = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate();
        long days = ChronoUnit.DAYS.between(then, LocalDate.now());
        if (days <= 0) {
            return JelloText.t("orbit.describe.today", "Today");
        }

        if (days == 1) {
            return JelloText.t("orbit.describe.yesterday", "Yesterday");
        }

        return days < 14 ? JelloText.t("orbit.describe.daysAgo", "{0} days ago", days) : JelloNumbers.date(then);
    }

    /** The same inside a line: "today", "3 days ago", "16 Dec 2026". Only the first letter changes: "vor 3 Tagen". */
    public static String dayInText(long at) {
        String day = day(at);
        return day.substring(0, 1).toLowerCase(Locale.ROOT) + day.substring(1);
    }

    /** "October 2026". */
    public static String month(long at) {
        return JelloNumbers.month(Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()));
    }

    public static String distance(double blocks) {
        return blocks < 1000 ? Math.round(blocks) + " m" : String.format(Locale.ROOT, "%.1f km", blocks / 1000.0);
    }
}
