package com.mentalfrostbyte.jello.ai.design;

import com.mentalfrostbyte.jello.ai.api.JobSpec.Design.Action;
import org.jspecify.annotations.Nullable;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Tells "make a small oak cabin" from "make 10 torches", "build walls round 7 by 7" and "build the schematic", for the
 * reader without a model.
 */
public final class DesignWords {
    private static final Pattern SCHEMATIC = Pattern.compile("\\b(?:schematics?|litematics?|schem)\\b");
    private static final Pattern BUILDING = Pattern.compile("\\b(?:cabin|cottage|shed|bridge|watch ?tower|tower|(?:animal|cow|sheep|pig|horse|chicken) pen"
            + "|pen|corral|paddock)\\b");
    private static final Pattern HOUSE = Pattern.compile("\\b(?:house|hut)\\b");
    private static final Pattern PARTS = Pattern.compile("\\b(?:porch|veranda|roof|doors?|windows?)\\b");
    private static final Pattern BOX = Pattern.compile("\\d+ x \\d+ x \\d+");

    private DesignWords() {
    }

    /**
     * What a part of a request asks of the designer, or null when it is for another job.
     *
     * @param verb    its first word
     * @param rest    the words after it, in small letters, sizes as "7 x 9"
     * @param current the name of the design that is up, or null
     */
    public static @Nullable Action action(String verb, String rest, @Nullable String current) {
        if (SCHEMATIC.matcher(rest).find()) {
            return null;
        }
        if (verb.equals("design")) {
            return current != null && rest.startsWith("change ") ? Action.CHANGE : Action.NEW;
        }
        boolean makes = verb.equals("make") || verb.equals("build");
        if (current != null) {
            String name = current.toLowerCase(Locale.ROOT);
            String what = rest.replaceFirst("^(?:the |this |that |my )", "");
            if (makes && (rest.matches("it|this|that|the design|this design") || !what.equals(rest) && !what.isBlank() && (" " + name).endsWith(" " + what))) {
                return Action.BUILD;
            }
            String kind = Pattern.quote(name.substring(name.lastIndexOf(' ') + 1));
            boolean about = rest.matches("(?:it|this|(?:the|this|that|my) (?:design|building|roof|walls?|porch|" + kind + "|" + Pattern.quote(name) + ")) .+");
            if (verb.equals("make") && about || verb.matches("use|add|change") || verb.equals("remove") && PARTS.matcher(rest).find()) {
                return Action.CHANGE;
            }
        }
        boolean box = BOX.matcher(rest).find() && !PARTS.matcher(rest).find(); // "a 7 x 7 x 5 house": a plain shell
        return makes && (BUILDING.matcher(rest).find() || HOUSE.matcher(rest).find() && !box) ? Action.NEW : null;
    }

    /** The words the designer gets for {@link #action}. */
    public static String text(String verb, String rest) {
        return verb.equals("design") ? rest.replaceFirst("^change ", "") : verb + " " + rest;
    }
}
