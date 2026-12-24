package com.mentalfrostbyte.jello.ai.tell;

import com.google.gson.JsonObject;
import com.mentalfrostbyte.jello.i18n.JelloText;
import net.minecraft.core.Direction;
import org.jspecify.annotations.Nullable;

import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * {@link PlainReader}'s sentences about the placed schematic: "use spruce instead of oak", "repeat it 5 times to the
 * east with 2 blocks between", "get what the build needs". Reads one part and gives the {@code schematic} tool's input.
 */
final class PlainSchematic {
    private static final String BUILD = "(?:the |this |that |my )?(?:build|schematic|blueprint|building|placement)";
    private static final String IT = "(?:it|this|that|" + BUILD + ")";
    private static final Pattern OWN = Pattern.compile("(?:use|go back to|back to) (?:the |its )*(?:own|original|normal) blocks|(?:clear|undo|remove) (?:all )?(?:the |my )?swaps");
    private static final Pattern USE = Pattern.compile("(?:use|" + "(?:make|build) " + IT + " (?:out )?(?:of|from|with)) (.+?) (?:instead of|in place of|rather than) (.+)");
    /** "replace" and "swap" are also about a box in the world: only with "in the schematic" they are about this. */
    private static final Pattern SWAP = Pattern.compile("(?:(?:swap|replace|exchange) (.+?) (?:with|for|by|to) (.+?) in " + BUILD
            + "|change (.+?) (?:in " + BUILD + " )?(?:to|into) (.+?)(?: in " + BUILD + ")?)");
    private static final Pattern EVERYTHING = Pattern.compile("(?:everything|all) (?:thats )?(?:made (?:out )?)?(?:of |from )?(.+)");
    private static final Pattern ONCE = Pattern.compile("(?:dont repeat " + IT + "|stop repeating " + IT + "|(?:build|place) " + IT + " (?:only |just )?once|repeat off)");
    private static final Pattern REPEAT = Pattern.compile("repeat(?: " + IT + ")?(?= |$)(.*)");
    private static final Pattern GAP = Pattern.compile("(?:gaps? of |spaces? of )?(\\d+) (?:empty )?blocks? (?:apart|of (?:space|gap)|(?:in )?between)(?: (?:them|each|each one|copies))?"
            + "|(?:gap|space) of (\\d+)(?: blocks?)?|(\\d+)(?: blocks?)? gap");
    private static final Pattern GRID = Pattern.compile("(\\d+) x (\\d+)(?: times)?|(\\d+)(?: times)?|\\b(twice)\\b");
    private static final Pattern MATERIALS = Pattern.compile("(?:get|gather|collect|fetch|grab|find) (?:me )?(?:all )?(?:of )?(?:the )?"
            + "(?:(?:what(?:ever)?|everything|stuff|materials|blocks|things|items) (?:that )?" + IT + " (?:still )?(?:needs|takes|is missing)"
            + "|(?:missing )?(?:materials|blocks) (?:for|of) " + BUILD + "|(?:missing )?materials)(?: (?:first|and build it))?");
    private static final Pattern BUILD_IT = Pattern.compile("(?:build|place|construct) (?:" + BUILD + "|it)");

    private PlainSchematic() {
    }

    /**
     * The tool's input, or null when {@code said} isn't about the schematic.
     *
     * @param ways  a direction word's way, null for no such word
     * @param about the part before was about the schematic, so "build it" means that
     * @throws IllegalArgumentException with what is unclear, for the player
     */
    static @Nullable JsonObject read(String said, Function<String, @Nullable Direction> ways, boolean about) {
        Matcher m;
        if (OWN.matcher(said).matches()) {
            return action("own_blocks");
        }
        if (ONCE.matcher(said).matches()) {
            return action("repeat_off");
        }
        if ((m = USE.matcher(said)).matches()) {
            return swap(m.group(2), m.group(1));
        }
        if ((m = SWAP.matcher(said)).matches()) {
            return m.group(1) != null ? swap(m.group(1), m.group(2)) : swap(m.group(3), m.group(4));
        }
        if ((m = REPEAT.matcher(said)).matches()) {
            return repeat(said, m.group(1), ways);
        }
        if (MATERIALS.matcher(said).matches()) {
            return action("gather_and_build");
        }
        return BUILD_IT.matcher(said).matches() && (about || !said.endsWith(" it")) ? action("build") : null;
    }

    private static JsonObject action(String action) {
        JsonObject in = new JsonObject();
        in.addProperty("action", action);
        return in;
    }

    private static JsonObject swap(String from, String to) {
        JsonObject in = action("swap");
        Matcher all = EVERYTHING.matcher(from);
        in.addProperty("from", block(all.matches() ? all.group(1) : from));
        in.addProperty("to", block(to));
        if (all.matches()) {
            in.addProperty("all", true);
        }
        return in;
    }

    private static String block(String said) {
        return said.replaceFirst("^(?:(?:the|a|an|some|all) )+", "").replaceFirst(" (?:for|in) " + BUILD + "$", "").strip();
    }

    private static JsonObject repeat(String whole, String said, Function<String, @Nullable Direction> ways) {
        JsonObject in = action("repeat");
        String left = " " + said + " ";
        Matcher gap = GAP.matcher(left);
        if (gap.find()) {
            in.addProperty("gap", Long.parseLong(gap.group(1) != null ? gap.group(1) : gap.group(2) != null ? gap.group(2) : gap.group(3)));
            left = left.substring(0, gap.start()) + left.substring(gap.end());
        }
        Matcher count = GRID.matcher(left);
        boolean grid = false;
        if (count.find()) {
            grid = count.group(2) != null;
            in.addProperty("times", grid ? Long.parseLong(count.group(1)) : count.group(4) != null ? 2 : Long.parseLong(count.group(3)));
            if (grid) {
                in.addProperty("times2", Long.parseLong(count.group(2)));
                if (in.has("gap")) {
                    in.addProperty("gap2", in.get("gap").getAsLong());
                }
            }
            left = left.substring(0, count.start()) + left.substring(count.end());
        }
        for (String word : left.strip().split("[ ,]+")) {
            Direction way = word.equals("up") ? Direction.UP : word.equals("down") ? Direction.DOWN : ways.apply(word);
            if (way != null && !in.has("direction2")) {
                in.addProperty(in.has("direction") ? "direction2" : "direction", way.getName());
            } else if (!word.matches("|to|the|towards|and|going|in|a|row|line|grid|with|of|times|direction")) {
                throw new IllegalArgumentException(JelloText.t("ai.plain.unclear", "“{0}” isn't clear.", TellText.oneLine(whole, 60)));
            }
        }
        if (!in.has("times") || !in.has("direction") || grid != in.has("direction2")) {
            throw new IllegalArgumentException(grid ? JelloText.t("ai.plain.repeatGrid", "Say both ways, like “repeat it 3 by 2 to the east and south”.")
                    : JelloText.t("ai.plain.repeat", "Say how often and which way, like “repeat it 5 times to the east”."));
        }
        return in;
    }
}
