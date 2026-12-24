package com.mentalfrostbyte.jello.ai.design;

import com.google.gson.JsonObject;
import com.mentalfrostbyte.jello.i18n.JelloText;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * A building that checked out: its name, its operations with every block looked up, and the JSON it was read from (what
 * a change starts from). {@link DesignParser} makes it, {@link DesignExpander} turns it into blocks.
 * <p>Coordinates: x runs east, z runs south, y 0 is the first layer above the ground. The front looks south.
 */
public record Design(String name, List<Op> ops, JsonObject source) {
    /** Longest side, in blocks. */
    public static final int MAX_SIDE = 48;
    /** Most blocks one design places. */
    public static final int MAX_BLOCKS = 20_000;

    public Design {
        ops = List.copyOf(ops);
    }

    /** One operation. Later ones replace what earlier ones put in the same place. */
    public sealed interface Op {
    }

    public enum Part {
        /** Every cell. */
        SOLID,
        /** All six sides. */
        HOLLOW,
        /** The four upright sides. */
        WALLS
    }

    /** A box, both corners included; a single block is a box of one. */
    public record Box(Part part, BlockPos min, BlockPos max, BlockState block) implements Op {
    }

    /** A straight line of blocks. */
    public record Line(BlockPos from, BlockPos to, BlockState block) implements Op {
    }

    public enum RoofStyle {
        GABLE, HIP, FLAT
    }

    /**
     * A roof on walls whose outline is {@code min} to {@code max}; its y is the layer on top of the walls.
     *
     * @param block    stairs (they are turned to face the ridge), or any block for steps of whole blocks
     * @param overhang how far it reaches past the walls; a sloping roof comes down one layer for each
     * @param alongX   gable: the ridge runs along x
     * @param top      the ridge's block where the two slopes leave one row
     * @param gable    gable: fills the wall under each end, or null to leave it open
     */
    public record Roof(RoofStyle style, BlockPos min, BlockPos max, BlockState block, int overhang, boolean alongX,
                       BlockState top, @Nullable BlockState gable) implements Op {
    }

    /** Steps going up toward {@code climb}; {@code width} goes to the right of someone climbing. */
    public record Steps(BlockPos at, Direction climb, int steps, int width, BlockState block, @Nullable BlockState under)
            implements Op {
    }

    /** {@code ops} drawn {@code times} times, each moved by {@code step} from the one before. */
    public record Repeat(int times, BlockPos step, List<Op> ops) implements Op {
        public Repeat {
            ops = List.copyOf(ops);
        }
    }

    /** {@code ops} drawn as they are and once more mirrored: {@code x' = twice - x} (or z). */
    public record Mirrored(boolean x, int twice, List<Op> ops) implements Op {
        public Mirrored {
            ops = List.copyOf(ops);
        }
    }

    /**
     * Something in an answer that Jello doesn't build.
     *
     * @param where   the operation ("ops[3]"), or "" for the whole design
     * @param kind    what kind of problem
     * @param subject the block's name for the block kinds, else ""
     * @param message in English, for the model that fixes it
     */
    public record Problem(String where, Kind kind, String subject, String message) {
        public enum Kind {
            FORM, UNKNOWN_BLOCK, NOT_ALLOWED, TOO_BIG, TOO_MANY, EMPTY,
            /** A torch, ladder or door with nothing to hold it. Left out when it can't be fixed. */
            LOOSE
        }

        public String line() {
            return this.where.isEmpty() ? this.message : this.where + ": " + this.message;
        }

        /** For the player. */
        public String shown() {
            return switch (this.kind) {
                case UNKNOWN_BLOCK -> JelloText.t("ai.design.problem.unknown", "It uses “{0}”, which isn't a block.", this.subject);
                case NOT_ALLOWED -> JelloText.t("ai.design.problem.notAllowed", "It uses {0}, which you can't get in survival or place by hand.", this.subject);
                case TOO_BIG -> JelloText.t("ai.design.problem.tooBig", "It is bigger than {0} blocks on a side.", MAX_SIDE);
                case TOO_MANY -> JelloText.t("ai.design.problem.tooMany", "It takes more than {0} blocks.", String.format("%,d", MAX_BLOCKS));
                case EMPTY -> JelloText.t("ai.design.problem.empty", "It has no blocks.");
                case FORM, LOOSE -> JelloText.t("ai.design.problem.form", "Part of it isn't something Jello can draw.");
            };
        }
    }
}
