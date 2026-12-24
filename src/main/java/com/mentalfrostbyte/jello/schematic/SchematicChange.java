package com.mentalfrostbyte.jello.schematic;

import com.mentalfrostbyte.jello.i18n.JelloText;
import net.minecraft.core.Direction;
import org.jspecify.annotations.Nullable;

/**
 * A change of the placed schematic as somebody asked for it ("use spruce instead of oak"), done by {@link #apply()}.
 *
 * @param from   {@link Kind#SWAP}: what is there, as typed
 * @param to     {@link Kind#SWAP}: what it becomes, as typed
 * @param all    {@link Kind#SWAP}: also what is made of the named block (its stairs, slabs, walls)
 * @param repeat {@link Kind#REPEAT}: the row or grid
 */
public record SchematicChange(Kind kind, String from, String to, boolean all, @Nullable Repeat repeat) {
    public enum Kind {
        SWAP, CLEAR_SWAPS, REPEAT, REPEAT_OFF
    }

    public static SchematicChange swap(String from, String to, boolean all) {
        return new SchematicChange(Kind.SWAP, from, to, all, null);
    }

    public static SchematicChange repeat(Repeat repeat) {
        return new SchematicChange(Kind.REPEAT, "", "", false, repeat);
    }

    public static SchematicChange of(Kind kind) {
        return new SchematicChange(kind, "", "", false, null);
    }

    /**
     * A row, or with {@code way2} a grid, from numbers somebody typed.
     *
     * @throws IllegalArgumentException with what is wrong with them, for the player
     */
    public static SchematicChange repeat(long times, Direction way, long gap, long times2, @Nullable Direction way2, long gap2) {
        return repeat(times, way, gap, times2, way2, gap2, false);
    }

    /** The same with every other copy mirrored. */
    public static SchematicChange repeat(long times, Direction way, long gap, long times2, @Nullable Direction way2, long gap2, boolean mirrored) {
        if (times < 1 || times2 < 1 || times * times2 > Repeat.MAX_COPIES || times > Repeat.MAX_COPIES || times2 > Repeat.MAX_COPIES) {
            throw new IllegalArgumentException(JelloText.t("schematic.repeat.times", "Build it 1 to {0} times", Repeat.MAX_COPIES));
        }
        if (gap < 0 || gap2 < 0 || gap > Repeat.MAX_GAP || gap2 > Repeat.MAX_GAP) {
            throw new IllegalArgumentException(JelloText.t("schematic.repeat.gapSize", "The gap can be 0 to {0} blocks", Repeat.MAX_GAP));
        }
        if (way2 != null && way2.getAxis() == way.getAxis()) {
            throw new IllegalArgumentException(JelloText.t("schematic.repeat.cross", "A grid goes two ways that cross, like east and south"));
        }
        if (mirrored && Repeat.sideways(way, way2) == null) {
            throw new IllegalArgumentException(JelloText.t("schematic.repeat.mirrorUp", "Only a row that goes sideways can be mirrored"));
        }
        return repeat(new Repeat(way, (int) times, (int) gap, way2, (int) times2, (int) gap2, mirrored));
    }

    /** "Use spruce instead of oak", for a card or a list. */
    public String label() {
        return switch (this.kind) {
            case SWAP -> JelloText.t("schematic.change.swap", "Use {0} instead of {1}", this.to.replace('_', ' '), this.from.replace('_', ' '));
            case CLEAR_SWAPS -> JelloText.t("schematic.change.clearSwaps", "Use the schematic’s own blocks");
            case REPEAT -> this.repeat == null ? "" : SchematicHelper.describe(this.repeat);
            case REPEAT_OFF -> JelloText.t("schematic.change.repeatOff", "Build it once");
        };
    }

    public SchematicHelper.Result apply() {
        SchematicHelper helper = SchematicHelper.get();
        return switch (this.kind) {
            case SWAP -> helper.swap(this.from, this.to, this.all);
            case CLEAR_SWAPS -> helper.clearSwaps();
            case REPEAT -> helper.repeat(this.repeat == null ? Repeat.NONE : this.repeat);
            case REPEAT_OFF -> helper.repeatOff();
        };
    }
}
