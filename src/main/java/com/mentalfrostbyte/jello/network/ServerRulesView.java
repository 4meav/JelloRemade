package com.mentalfrostbyte.jello.network;

import org.jspecify.annotations.Nullable;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * What the Server rules page shows, without drawing it: one server's modules sorted into off, not covered and allowed,
 * and which servers a search finds.
 */
public final class ServerRulesView {
    /** A Jello Legit module by class name, the name the player sees, and whether the player has it on. */
    public record Mod(String cls, String name, boolean on) {
    }

    public record Row(Mod mod, ServerRules.Verdict verdict) {
    }

    /** Off: its rules turn it off. Unclear: they don't say, or an old ban now only warns. Allowed: they allow it. */
    public record Sections(List<Row> off, List<Row> unclear, List<Row> allowed) {
        public int total() {
            return this.off.size() + this.unclear.size() + this.allowed.size();
        }
    }

    private static final Comparator<Row> ORDER = Comparator.<Row, Boolean>comparing(r -> !r.mod().on())
            .thenComparing(r -> r.mod().name().toLowerCase(Locale.ROOT));

    private ServerRulesView() {
    }

    /**
     * Sorts {@code mods} by what {@code server}'s rules say about them; with {@code onlyOn}, only the ones the player has on.
     * Each list puts the player's own modules first, then goes by name. A server whose rules were not read sorts nothing
     * but the modules that only work where rules allow them.
     */
    public static Sections sections(ServerRules.Book book, ServerRules.@Nullable Server server, List<Mod> mods,
                                    LocalDate today, boolean onlyOn) {
        List<Row> off = new ArrayList<>();
        List<Row> unclear = new ArrayList<>();
        List<Row> allowed = new ArrayList<>();
        for (Mod mod : mods) {
            if (onlyOn && !mod.on()) {
                continue;
            }

            ServerRules.Verdict v = book.verdict(server, mod.cls(), today);
            if (v == null) {
                continue;
            }

            if (v.locks()) {
                off.add(new Row(mod, v));
            } else if (v.warns()) {
                unclear.add(new Row(mod, v));
            } else if (v.kind() == ServerRules.Kind.ALLOWED) {
                allowed.add(new Row(mod, v));
            }
        }

        off.sort(ORDER);
        unclear.sort(ORDER);
        allowed.sort(ORDER);
        return new Sections(off, unclear, allowed);
    }

    /** True when {@code query} is in the server's name or one of its hosts, case ignored; an empty query finds all. */
    public static boolean matches(ServerRules.Server server, String query) {
        String q = query.trim().toLowerCase(Locale.ROOT);
        if (q.isEmpty()) {
            return true;
        }

        return server.name().toLowerCase(Locale.ROOT).contains(q) || server.hosts().stream().anyMatch(h -> h.contains(q));
    }

    /** A class name as words, for modules this mode doesn't load: "ToggleSprint" is "Toggle Sprint", "CPSCounter" "CPS Counter". */
    public static String readable(String cls) {
        StringBuilder out = new StringBuilder(cls.length() + 4);
        for (int i = 0; i < cls.length(); i++) {
            char ch = cls.charAt(i);
            boolean upper = Character.isUpperCase(ch);
            if (i > 0 && upper) {
                boolean prevLower = Character.isLowerCase(cls.charAt(i - 1)) || Character.isDigit(cls.charAt(i - 1));
                boolean nextLower = i + 1 < cls.length() && Character.isLowerCase(cls.charAt(i + 1));
                if (prevLower || (nextLower && Character.isUpperCase(cls.charAt(i - 1)))) {
                    out.append(' ');
                }
            }

            out.append(ch);
        }

        return out.toString();
    }
}
