package com.mentalfrostbyte.jello.module.impl.player.b5qol;

import com.mentalfrostbyte.jello.managers.util.profile.Profile;
import com.mentalfrostbyte.jello.managers.util.profile.ProfileRules;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The Per server tab's rows, read from and written to the profiles' own server rules ({@link Profile#servers}), which
 * the profile switcher already acts on as you join: a server row per rule, then Singleplayer worlds, then Any other
 * server (the rule {@code *}, which every server matches and every other rule outranks). Pure, for the tests.
 */
public final class PerServer {
    public static final String ANY = "*";

    /** A rule and the profile that holds it (null: none, the game keeps the current profile). */
    public record Row(String rule, @Nullable Profile profile) {
        public boolean isServer() {
            return !this.rule.equals(ProfileRules.SINGLEPLAYER) && !this.rule.equals(ANY);
        }
    }

    private PerServer() {
    }

    /** The server rules of all profiles in profile order, then singleplayer and any other server. */
    public static List<Row> rows(List<Profile> profiles) {
        List<Row> rows = new ArrayList<>();
        List<String> seen = new ArrayList<>();
        for (Profile profile : profiles) {
            for (String rule : profile.servers) {
                if (!rule.equals(ProfileRules.SINGLEPLAYER) && !rule.equals(ANY) && !seen.contains(rule)) {
                    seen.add(rule);
                    rows.add(new Row(rule, profile));
                }
            }
        }
        rows.add(new Row(ProfileRules.SINGLEPLAYER, holder(profiles, ProfileRules.SINGLEPLAYER)));
        rows.add(new Row(ANY, holder(profiles, ANY)));
        return rows;
    }

    public static @Nullable Profile holder(List<Profile> profiles, String rule) {
        for (Profile profile : profiles) {
            if (profile.servers.contains(rule)) {
                return profile;
            }
        }
        return null;
    }

    /**
     * Gives {@code rule} to {@code to} alone (null: to no profile, which removes the row of a server). Returns the
     * profiles whose rules changed, to be written.
     */
    public static List<Profile> assign(List<Profile> profiles, String rule, @Nullable Profile to) {
        List<Profile> changed = new ArrayList<>();
        for (Profile profile : profiles) {
            if (profile != to && profile.servers.remove(rule)) {
                changed.add(profile);
            }
        }
        if (to != null && !to.servers.contains(rule)) {
            to.servers.add(rule);
            changed.add(to);
        }
        return changed;
    }

    /** The tile's letter: the host's first letter or digit after a mc., play. or www. prefix. */
    public static String letter(String rule) {
        String host = rule.toLowerCase(Locale.ROOT);
        for (String prefix : new String[]{"*.", "mc.", "play.", "www."}) {
            if (host.startsWith(prefix) && host.length() > prefix.length()) {
                host = host.substring(prefix.length());
            }
        }
        for (int i = 0; i < host.length(); i++) {
            char c = host.charAt(i);
            if (Character.isLetterOrDigit(c)) {
                return String.valueOf(Character.toUpperCase(c));
            }
        }
        return "?";
    }
}
