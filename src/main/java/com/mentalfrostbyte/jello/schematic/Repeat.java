package com.mentalfrostbyte.jello.schematic;

import com.google.gson.JsonObject;
import com.mentalfrostbyte.jello.i18n.JelloText;
import net.minecraft.core.Direction;
import org.jspecify.annotations.Nullable;

/**
 * A {@link Placement} built several times in a row: {@code times} copies in all (the first is the placement itself),
 * going {@code way} with {@code gap} empty blocks between them; with a second way it is a grid. The ways are the
 * world's, so turning the schematic turns each copy but not the row. {@link PlacementView} does the folding: to everyone
 * else the row is one bigger schematic, and the gaps are "leave it as it is".
 *
 * @param way2   the grid's other way, or null for a single row
 * @param times2 rows of the grid, 1 for a single row
 */
public record Repeat(Direction way, int times, int gap, @Nullable Direction way2, int times2, int gap2) {
    /** Copies in all, and empty blocks between two. */
    public static final int MAX_COPIES = 100;
    public static final int MAX_GAP = 64;
    /** Cells of the whole row's box: past it a progress scan would take too long. */
    public static final long MAX_CELLS = 2_000_000L;

    public static final Repeat NONE = new Repeat(Direction.EAST, 1, 0, null, 1, 0);

    public Repeat {
        times = Math.clamp(times, 1, MAX_COPIES);
        gap = Math.clamp(gap, 0, MAX_GAP);
        if (way2 == null || times2 <= 1 || way2.getAxis() == way.getAxis()) {
            way2 = null;
            times2 = 1;
            gap2 = 0;
        }
        times2 = Math.clamp(times2, 1, MAX_COPIES);
        gap2 = Math.clamp(gap2, 0, MAX_GAP);
    }

    public static Repeat row(Direction way, int times, int gap) {
        return new Repeat(way, times, gap, null, 1, 0);
    }

    public int copies() {
        return this.times * this.times2;
    }

    public boolean isNone() {
        return this.copies() <= 1;
    }

    /** Copies along {@code axis}, 1 when the row doesn't go that way. */
    int times(Direction.Axis axis) {
        return this.way.getAxis() == axis ? this.times : this.way2 != null && this.way2.getAxis() == axis ? this.times2 : 1;
    }

    /** From one copy to the next along {@code axis}, signed; {@code size} is one copy's length there. */
    int step(Direction.Axis axis, int size) {
        if (this.way.getAxis() == axis) {
            return this.way.getAxisDirection().getStep() * (size + this.gap);
        }
        return this.way2 != null && this.way2.getAxis() == axis ? this.way2.getAxisDirection().getStep() * (size + this.gap2) : 0;
    }

    /** Length of the whole row along {@code axis}. */
    private long length(Direction.Axis axis, int size) {
        return size + (this.times(axis) - 1L) * Math.abs(this.step(axis, size));
    }

    /**
     * Why a schematic whose box is {@code x} by {@code y} by {@code z} in the world can't be repeated like this, or null
     * when it can.
     */
    public @Nullable String refusal(int x, int y, int z) {
        if (this.copies() > MAX_COPIES) {
            return JelloText.t("schematic.repeat.copies", "{0} copies are too many: {1} at most", this.copies(), MAX_COPIES);
        }
        long cells = this.length(Direction.Axis.X, x) * this.length(Direction.Axis.Y, y) * this.length(Direction.Axis.Z, z);
        return this.isNone() || cells <= MAX_CELLS ? null
                : JelloText.t("schematic.repeat.big", "That row is too big: fewer copies or a smaller gap");
    }

    public JsonObject toJson() {
        JsonObject json = new JsonObject();
        json.addProperty("way", this.way.getName());
        json.addProperty("times", this.times);
        json.addProperty("gap", this.gap);
        if (this.way2 != null) {
            json.addProperty("way2", this.way2.getName());
            json.addProperty("times2", this.times2);
            json.addProperty("gap2", this.gap2);
        }
        return json;
    }

    /** Reads {@link #toJson()}; {@link #NONE} without a direction. */
    public static Repeat fromJson(JsonObject json) {
        Direction way = json.has("way") ? Direction.byName(json.get("way").getAsString()) : null;
        if (way == null) {
            return NONE;
        }
        return new Repeat(way, number(json, "times", 1), number(json, "gap", 0),
                json.has("way2") ? Direction.byName(json.get("way2").getAsString()) : null, number(json, "times2", 1), number(json, "gap2", 0));
    }

    private static int number(JsonObject json, String key, int otherwise) {
        return json.has(key) ? json.get(key).getAsInt() : otherwise;
    }
}
