package com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs;

import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What Go to reads from typed text (round 2 board {@code r2-g5}): coordinates in any of the usual forms, and the words
 * for a bearing.
 */
final class GoToParse {
    private static final Pattern NUMBER = Pattern.compile("[-+]?\\d+(?:\\.\\d+)?");
    private static final Pattern LABELLED = Pattern.compile("\\b([xyz])\\s*[:=]?\\s*([-+]?\\d+(?:\\.\\d+)?)");

    /** Coordinates: {@code y} is null when only X and Z were given (Go to then takes the column). */
    record Coords(int x, @Nullable Integer y, int z) {
    }

    private GoToParse() {
    }

    /**
     * Reads {@code 120 64 -340}, {@code 120, -340}, {@code x120 z-340}, {@code X: 120 Y: 64 Z: -340} and F3's
     * {@code XYZ: 120.5 / 64 / -340.3} or {@code Block: 120 64 -340}. Null when it is none of them.
     */
    static @Nullable Coords coords(String typed) {
        String s = typed.trim().toLowerCase(Locale.ROOT).replace('−', '-');
        if (s.isEmpty()) {
            return null;
        }

        s = s.replaceFirst("^(xyz|block|looking at|targeted block)\\s*:", "").trim();
        Integer lx = null;
        Integer ly = null;
        Integer lz = null;
        Matcher labelled = LABELLED.matcher(s);
        int found = 0;
        while (labelled.find()) {
            int v = floor(labelled.group(2));
            switch (labelled.group(1)) {
                case "x" -> lx = v;
                case "y" -> ly = v;
                default -> lz = v;
            }

            found++;
        }

        if (found > 0) {
            return lx != null && lz != null && found == (ly == null ? 2 : 3) ? new Coords(lx, ly, lz) : null;
        }

        // bare numbers: everything else may only be separators
        if (!s.matches("[-+0-9.,/\\s]+")) {
            return null;
        }

        List<Integer> numbers = new ArrayList<>();
        Matcher m = NUMBER.matcher(s);
        while (m.find()) {
            numbers.add(floor(m.group()));
        }

        return switch (numbers.size()) {
            case 2 -> new Coords(numbers.get(0), null, numbers.get(1));
            case 3 -> new Coords(numbers.get(0), numbers.get(1), numbers.get(2));
            default -> null;
        };
    }

    private static int floor(String number) {
        return (int) Math.floor(Double.parseDouble(number));
    }

    /** The compass bearing (0 north, 90 east) the player faces at Minecraft yaw {@code yaw}. */
    static float bearing(float yaw) {
        float b = (yaw + 180.0F) % 360.0F;
        return b < 0.0F ? b + 360.0F : b;
    }

    /** "north", "north-east" and so on for a bearing. */
    static String compass(float bearing) {
        String[] names = {"north", "north-east", "east", "south-east", "south", "south-west", "west", "north-west"};
        int i = Math.floorMod(Math.round(bearing / 45.0F), 8);
        return names[i];
    }

    /** The bearing in {@code words} ("north-west", "nw", "322"), or NaN. */
    static float bearing(String words) {
        String s = words.trim().toLowerCase(Locale.ROOT).replace(' ', '-');
        String[][] names = {{"north", "n"}, {"north-east", "ne"}, {"east", "e"}, {"south-east", "se"}, {"south", "s"},
                {"south-west", "sw"}, {"west", "w"}, {"north-west", "nw"}};
        for (int i = 0; i < names.length; i++) {
            if (s.equals(names[i][0]) || s.equals(names[i][1]) || s.equals(names[i][0].replace("-", ""))) {
                return i * 45.0F;
            }
        }

        if (s.matches("\\d{1,3}(\\.\\d+)?°?")) {
            float b = Float.parseFloat(s.replace("°", ""));
            return b < 360.0F ? b : Float.NaN;
        }

        return Float.NaN;
    }

    /** The block {@code distance} blocks from {@code (x, z)} at {@code bearing}: {x, z}. */
    static int[] ahead(double x, double z, float bearing, int distance) {
        double r = Math.toRadians(bearing);
        return new int[]{(int) Math.floor(x + Math.sin(r) * distance), (int) Math.floor(z - Math.cos(r) * distance)};
    }
}
