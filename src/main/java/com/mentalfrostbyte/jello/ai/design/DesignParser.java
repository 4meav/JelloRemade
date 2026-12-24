package com.mentalfrostbyte.jello.ai.design;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.mentalfrostbyte.jello.ai.design.Design.Problem;
import com.mentalfrostbyte.jello.ai.tell.TellText;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Reads the building language (what it holds is in {@link DesignPrompt#SYSTEM}). Strict: a field, block or number that
 * isn't right becomes a {@link Problem} naming the operation, and there is no design. Nothing is guessed or left out.
 */
public final class DesignParser {
    /** Operations in one design, the ones inside repeat and mirror included. */
    static final int MAX_OPS = 300;
    static final int MAX_DEPTH = 3;
    static final int MAX_TIMES = 48;
    static final int MAX_NAME = 40;
    static final int MAX_PALETTE = 40;
    /** Coordinates past this are a mistake whatever the building is. */
    private static final int MAX_COORD = 256;
    private static final int MAX_PROBLEMS = 12;

    /** The design, or null with what is wrong. */
    public record Result(@Nullable Design design, List<Problem> problems) {
        public Result {
            problems = List.copyOf(problems);
        }
    }

    /** Thrown inside one operation; the others are still read, so one repair can fix all. */
    private static final class Bad extends Exception {
        final Problem.Kind kind;
        final String subject;

        Bad(String message) {
            this(Problem.Kind.FORM, "", message);
        }

        Bad(Problem.Kind kind, String subject, String message) {
            super(message, null, false, false);
            this.kind = kind;
            this.subject = subject;
        }
    }

    private final List<Problem> problems = new ArrayList<>();
    private final Map<String, BlockState> palette = new HashMap<>();
    private int count;

    private DesignParser() {
    }

    /** Reads a model's answer: the JSON object in it, with or without a code fence or words around it. */
    public static Result parse(String answer) {
        int start = answer.indexOf('{');
        int end = answer.lastIndexOf('}');
        if (start < 0 || end < start) {
            return new Result(null, List.of(new Problem("", Problem.Kind.FORM, "", "there is no JSON object in the answer")));
        }
        try {
            return parse(JsonParser.parseString(answer.substring(start, end + 1)).getAsJsonObject());
        } catch (JsonParseException | IllegalStateException e) {
            return new Result(null, List.of(new Problem("", Problem.Kind.FORM, "", "the JSON can't be read: "
                    + TellText.oneLine(e.getMessage(), 160))));
        }
    }

    public static Result parse(JsonObject json) {
        DesignParser parser = new DesignParser();
        String name = "";
        List<Design.Op> ops = List.of();
        try {
            only(json, "name", "palette", "ops");
            name = TellText.cut(string(json, "name"), MAX_NAME);
            if (name.isBlank()) {
                throw new Bad("\"name\" is empty");
            }
            parser.palette(json.get("palette"));
        } catch (Bad e) {
            parser.problem("", e);
        }
        try {
            ops = parser.ops(json, "ops", 0);
        } catch (Bad e) {
            parser.problem("", e);
        }
        return parser.problems.isEmpty() ? new Result(new Design(name, ops, json.deepCopy()), List.of()) : new Result(null, parser.problems);
    }

    private void problem(String where, Bad e) {
        if (this.problems.size() < MAX_PROBLEMS) {
            this.problems.add(new Problem(where, e.kind, e.subject, e.getMessage()));
        }
    }

    private void palette(@Nullable JsonElement element) throws Bad {
        if (element == null) {
            return;
        }
        if (!element.isJsonObject() || element.getAsJsonObject().size() > MAX_PALETTE) {
            throw new Bad("\"palette\" must be an object of at most " + MAX_PALETTE + " names, each with a block");
        }
        for (Map.Entry<String, JsonElement> entry : element.getAsJsonObject().entrySet()) {
            String key = entry.getKey();
            try {
                if (!key.matches("[A-Za-z0-9_]{1,32}")) {
                    throw new Bad("palette names are letters, digits and _");
                }
                BlockState state = look(string(element.getAsJsonObject(), key));
                DesignBlocks.Read same = DesignBlocks.read(key.toLowerCase(Locale.ROOT));
                if (same.state() != null && same.state().getBlock() != state.getBlock()) {
                    throw new Bad("\"" + key + "\" is a block of its own; use another name");
                }
                this.palette.put(key, state);
            } catch (Bad e) {
                this.problem("palette." + key, e);
                this.palette.put(key, Blocks.AIR.defaultBlockState()); // its uses aren't problems of their own
            }
        }
    }

    private List<Design.Op> ops(JsonObject in, String field, int depth) throws Bad {
        if (!(in.get(field) instanceof JsonArray array)) {
            throw new Bad("\"" + field + "\" must be a list of operations");
        }
        if (depth > MAX_DEPTH) {
            throw new Bad("repeat and mirror go at most " + MAX_DEPTH + " deep");
        }
        return this.ops(array, depth == 0 ? "ops" : null, "", depth);
    }

    private List<Design.Op> ops(JsonArray array, @Nullable String top, String parent, int depth) throws Bad {
        List<Design.Op> out = new ArrayList<>();
        for (int i = 0; i < array.size(); i++) {
            String where = (top != null ? top : parent + ".ops") + "[" + i + "]";
            if (++this.count > MAX_OPS) {
                throw new Bad("more than " + MAX_OPS + " operations; use bigger shapes, repeat and mirror");
            }
            try {
                if (!array.get(i).isJsonObject()) {
                    throw new Bad("an operation must be an object");
                }
                out.add(this.op(array.get(i).getAsJsonObject(), where, depth));
            } catch (Bad e) {
                this.problem(where, e);
            }
        }
        return out;
    }

    private Design.Op op(JsonObject in, String where, int depth) throws Bad {
        String op = string(in, "op");
        return switch (op) {
            case "box", "hollow", "walls", "floor" -> {
                only(in, "op", "from", "to", "block");
                BlockPos[] box = box(in);
                if (op.equals("floor") && box[0].getY() != box[1].getY()) {
                    throw new Bad("a floor is one layer: from and to need the same y");
                }
                yield new Design.Box(op.equals("hollow") ? Design.Part.HOLLOW : op.equals("walls") ? Design.Part.WALLS : Design.Part.SOLID,
                        box[0], box[1], this.block(in, "block"));
            }
            case "window" -> {
                only(in, "op", "from", "to", "block");
                BlockPos[] box = box(in);
                if (box[0].getX() != box[1].getX() && box[0].getZ() != box[1].getZ()) {
                    throw new Bad("a window lies in one wall: from and to need the same x or the same z");
                }
                yield new Design.Box(Design.Part.SOLID, box[0], box[1], in.has("block") ? this.block(in, "block") : look("glass_pane"));
            }
            case "line" -> {
                only(in, "op", "from", "to", "block");
                yield new Design.Line(pos(in, "from"), pos(in, "to"), this.block(in, "block"));
            }
            case "pillar" -> {
                only(in, "op", "at", "height", "block");
                BlockPos at = pos(in, "at");
                yield new Design.Box(Design.Part.SOLID, at, at.above(number(in, "height", 1, Design.MAX_SIDE) - 1), this.block(in, "block"));
            }
            case "block" -> {
                only(in, "op", "at", "block");
                BlockPos at = pos(in, "at");
                yield new Design.Box(Design.Part.SOLID, at, at, this.block(in, "block"));
            }
            case "door" -> {
                only(in, "op", "at", "outside", "block", "hinge");
                BlockPos at = pos(in, "at");
                BlockState door = this.block(in, "block");
                if (!(door.getBlock() instanceof DoorBlock)) {
                    throw new Bad("a door's block must be a door, such as oak_door");
                }
                // A door faces the way someone walking in looks: away from the outside.
                door = door.setValue(DoorBlock.FACING, side(in, "outside").getOpposite())
                        .setValue(DoorBlock.HALF, net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER)
                        .setValue(DoorBlock.HINGE, in.has("hinge") && choice(in, "hinge", "left", "right").equals("right")
                                ? DoorHingeSide.RIGHT : DoorHingeSide.LEFT);
                yield new Design.Box(Design.Part.SOLID, at, at, door);
            }
            case "bed" -> {
                only(in, "op", "at", "head", "block");
                BlockPos at = pos(in, "at");
                BlockState bed = this.block(in, "block");
                if (!(bed.getBlock() instanceof BedBlock)) {
                    throw new Bad("a bed's block must be a bed, such as red_bed");
                }
                yield new Design.Box(Design.Part.SOLID, at, at, bed.setValue(BedBlock.FACING, side(in, "head"))
                        .setValue(BedBlock.PART, net.minecraft.world.level.block.state.properties.BedPart.FOOT));
            }
            case "stairs" -> {
                only(in, "op", "at", "climb", "steps", "width", "block", "under");
                yield new Design.Steps(pos(in, "at"), side(in, "climb"), number(in, "steps", 1, Design.MAX_SIDE),
                        in.has("width") ? number(in, "width", 1, Design.MAX_SIDE) : 1, this.stairs(in),
                        in.has("under") ? this.block(in, "under") : null);
            }
            case "roof" -> this.roof(in);
            case "repeat" -> {
                only(in, "op", "times", "step", "ops");
                yield new Design.Repeat(number(in, "times", 1, MAX_TIMES), pos(in, "step"), this.inner(in, where, depth));
            }
            case "mirror" -> {
                only(in, "op", "axis", "at", "ops");
                if (!(in.get("at") instanceof JsonPrimitive p) || !p.isNumber() || p.getAsDouble() * 2 != Math.rint(p.getAsDouble() * 2)
                        || Math.abs(p.getAsDouble()) > MAX_COORD) {
                    throw new Bad("\"at\" must be the middle: a whole number, or a half between two blocks");
                }
                yield new Design.Mirrored(choice(in, "axis", "x", "z").equals("x"), (int) Math.rint(p.getAsDouble() * 2),
                        this.inner(in, where, depth));
            }
            default -> throw new Bad("there is no operation \"" + TellText.oneLine(op, 30)
                    + "\"; use box, hollow, walls, floor, roof, line, pillar, door, window, stairs, bed, block, repeat or mirror");
        };
    }

    private List<Design.Op> inner(JsonObject in, String where, int depth) throws Bad {
        if (!(in.get("ops") instanceof JsonArray array) || array.isEmpty()) {
            throw new Bad("\"ops\" must be a list of operations");
        }
        if (depth + 1 > MAX_DEPTH) {
            throw new Bad("repeat and mirror go at most " + MAX_DEPTH + " deep");
        }
        return this.ops(array, null, where, depth + 1);
    }

    private Design.Op roof(JsonObject in) throws Bad {
        only(in, "op", "style", "from", "to", "block", "overhang", "ridge", "top", "gable");
        Design.RoofStyle style = switch (choice(in, "style", "gable", "hip", "flat")) {
            case "gable" -> Design.RoofStyle.GABLE;
            case "hip" -> Design.RoofStyle.HIP;
            default -> Design.RoofStyle.FLAT;
        };
        BlockPos[] box = box(in);
        if (box[0].getY() != box[1].getY()) {
            throw new Bad("a roof's from and to are the outline of the walls, with the same y: the layer on top of them");
        }
        BlockState block = this.block(in, "block");
        boolean stairs = block.getBlock() instanceof StairBlock;
        if (style == Design.RoofStyle.FLAT && stairs) {
            throw new Bad("a flat roof needs a whole block or a slab, not stairs");
        }
        if (style != Design.RoofStyle.GABLE && (in.has("ridge") || in.has("gable"))) {
            throw new Bad("\"ridge\" and \"gable\" are only for a gable roof");
        }
        BlockState top = block;
        if (in.has("top")) {
            top = this.block(in, "top");
        } else if (stairs) {
            DesignBlocks.Read slab = DesignBlocks.read(DesignBlocks.id(block).replaceFirst("_stairs$", "_slab"));
            if (slab.state() == null) {
                throw new Bad("say the \"top\" block for the ridge");
            }
            top = slab.state();
        }
        boolean alongX = in.has("ridge") ? choice(in, "ridge", "x", "z").equals("x")
                : box[1].getX() - box[0].getX() >= box[1].getZ() - box[0].getZ();
        return new Design.Roof(style, box[0], box[1], block, in.has("overhang") ? number(in, "overhang", 0, 2) : 0, alongX, top,
                in.has("gable") ? this.block(in, "gable") : null);
    }

    private BlockState stairs(JsonObject in) throws Bad {
        BlockState block = this.block(in, "block");
        if (!(block.getBlock() instanceof StairBlock)) {
            throw new Bad("\"block\" must be stairs, such as oak_stairs");
        }
        return block;
    }

    /** A palette name, else a block id. */
    private BlockState block(JsonObject in, String field) throws Bad {
        String text = string(in, field);
        BlockState named = this.palette.get(text);
        return named != null ? named : look(text);
    }

    private static BlockState look(String text) throws Bad {
        DesignBlocks.Read read = DesignBlocks.read(TellText.oneLine(text, 200));
        if (read.state() == null) {
            throw new Bad(read.kind() == null ? Problem.Kind.FORM : read.kind(), read.subject(), read.message());
        }
        return read.state();
    }

    // ---- Fields --------------------------------------------------------------------------------------------------

    private static void only(JsonObject in, String... fields) throws Bad {
        Set<String> known = Set.of(fields);
        for (String key : in.keySet()) {
            if (!known.contains(key)) {
                throw new Bad("unknown field \"" + TellText.oneLine(key, 30) + "\"; it takes " + String.join(", ", fields));
            }
        }
    }

    private static String string(JsonObject in, String field) throws Bad {
        if (in.get(field) instanceof JsonPrimitive p && p.isString()) {
            return p.getAsString();
        }
        throw new Bad("\"" + field + "\" is missing or isn't text");
    }

    private static String choice(JsonObject in, String field, String... values) throws Bad {
        String value = string(in, field);
        for (String v : values) {
            if (v.equals(value)) {
                return v;
            }
        }
        throw new Bad("\"" + field + "\" must be one of " + String.join(", ", values));
    }

    private static Direction side(JsonObject in, String field) throws Bad {
        return switch (choice(in, field, "north", "south", "east", "west")) {
            case "north" -> Direction.NORTH;
            case "south" -> Direction.SOUTH;
            case "east" -> Direction.EAST;
            default -> Direction.WEST;
        };
    }

    private static int number(@Nullable JsonElement value, String what, int min, int max) throws Bad {
        if (value instanceof JsonPrimitive p && p.isNumber()) {
            double d = p.getAsDouble();
            if (d == Math.rint(d) && d >= min && d <= max) {
                return (int) d;
            }
        }
        throw new Bad(what + " must be a whole number from " + min + " to " + max);
    }

    private static int number(JsonObject in, String field, int min, int max) throws Bad {
        return number(in.get(field), "\"" + field + "\"", min, max);
    }

    private static BlockPos pos(JsonObject in, String field) throws Bad {
        if (!(in.get(field) instanceof JsonArray a) || a.size() != 3) {
            throw new Bad("\"" + field + "\" must be [x, y, z]");
        }
        return new BlockPos(number(a.get(0), "x of \"" + field + "\"", -MAX_COORD, MAX_COORD),
                number(a.get(1), "y of \"" + field + "\"", -MAX_COORD, MAX_COORD),
                number(a.get(2), "z of \"" + field + "\"", -MAX_COORD, MAX_COORD));
    }

    private static BlockPos[] box(JsonObject in) throws Bad {
        BlockPos a = pos(in, "from");
        BlockPos b = pos(in, "to");
        BlockPos min = new BlockPos(Math.min(a.getX(), b.getX()), Math.min(a.getY(), b.getY()), Math.min(a.getZ(), b.getZ()));
        BlockPos max = new BlockPos(Math.max(a.getX(), b.getX()), Math.max(a.getY(), b.getY()), Math.max(a.getZ(), b.getZ()));
        BlockPos size = max.subtract(min);
        if (size.getX() >= Design.MAX_SIDE || size.getY() >= Design.MAX_SIDE || size.getZ() >= Design.MAX_SIDE) {
            throw new Bad(Problem.Kind.TOO_BIG, "", "bigger than " + Design.MAX_SIDE + " blocks on a side");
        }
        return new BlockPos[]{min, max};
    }
}
