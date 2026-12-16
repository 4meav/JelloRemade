package com.mentalfrostbyte.jello.network.ui;

import com.mentalfrostbyte.jello.network.NetModels.Presence;
import com.mentalfrostbyte.jello.network.NetModels.State;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Locale;

/** The words the boards use for presence, places, times and distances. */
public final class Describe {
    private Describe() {
    }

    public static String dimension(String id) {
        return switch (id) {
            case "minecraft:overworld" -> "Overworld";
            case "minecraft:the_nether" -> "Nether";
            case "minecraft:the_end" -> "The End";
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
            case "launcher" -> "In the launcher";
            case "menu" -> "In the main menu";
            case "singleplayer" -> join("Singleplayer", dimension(presence.dimension()));
            case "multiplayer" -> presence.server() == null ? "In a multiplayer game"
                    : join(presence.server().name(), dimension(presence.dimension()));
            default -> presence.state() == State.IN_GAME ? "In game" : "Online";
        };
    }

    /** "Playing Skyfall Creative", for a toast. */
    public static String activity(Presence presence) {
        if (presence.server() != null) {
            return "Playing " + presence.server().name();
        }

        return place(presence);
    }

    private static String join(String first, String second) {
        return second.isEmpty() ? first : first + " · " + second;
    }

    public static String lastSeen(long at) {
        if (at <= 0) {
            return "Offline";
        }

        long minutes = Math.max(0, (System.currentTimeMillis() - at) / 60_000);
        if (minutes < 2) {
            return "Last seen just now";
        }

        if (minutes < 60) {
            return "Last seen " + minutes + " min ago";
        }

        if (minutes < 24 * 60) {
            return "Last seen " + minutes / 60 + " h ago";
        }

        return "Last seen " + day(at).toLowerCase(Locale.ROOT);
    }

    /** "Today", "Yesterday", "3 days ago" or a date. */
    public static String day(long at) {
        LocalDate then = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate();
        long days = ChronoUnit.DAYS.between(then, LocalDate.now());
        if (days <= 0) {
            return "Today";
        }

        if (days == 1) {
            return "Yesterday";
        }

        return days < 14 ? days + " days ago" : DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH).format(then);
    }

    /** "October 2026". */
    public static String month(long at) {
        return DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)
                .format(Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()));
    }

    public static String distance(double blocks) {
        return blocks < 1000 ? Math.round(blocks) + " m" : String.format(Locale.ROOT, "%.1f km", blocks / 1000.0);
    }
}
