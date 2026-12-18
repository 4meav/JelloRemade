package com.mentalfrostbyte.jello.module.impl.world.redstone;

import com.mentalfrostbyte.jello.i18n.JelloText;
import net.minecraft.core.Direction;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ComparatorBlock;
import net.minecraft.world.level.block.ObserverBlock;
import net.minecraft.world.level.block.RedstoneWireBlock;
import net.minecraft.world.level.block.RepeaterBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ComparatorMode;
import org.jspecify.annotations.Nullable;

import java.util.Locale;
import java.util.Set;

/**
 * What Redstone Lens shows for a block, from its block state alone (what the game already has): the strength on dust,
 * the delay on a repeater, the mode and output of a comparator, the pulse of an observer.
 */
public final class RedstoneParts {
    public enum Kind { DUST, REPEATER, COMPARATOR, OBSERVER }

    /**
     * One label: {@code main} in white, {@code sub} after it in grey (or null). {@code strength} is the dust's 0–15, or
     * -1 for the other parts.
     */
    public record Label(Kind kind, String main, @Nullable String sub, int strength) {
    }

    /** Redstone parts that are not signal sources but are still what you hold when building redstone. */
    private static final Set<Block> OTHER_PARTS = Set.of(Blocks.PISTON, Blocks.STICKY_PISTON, Blocks.REDSTONE_LAMP,
            Blocks.DROPPER, Blocks.DISPENSER, Blocks.HOPPER, Blocks.NOTE_BLOCK, Blocks.CRAFTER, Blocks.POWERED_RAIL,
            Blocks.ACTIVATOR_RAIL);

    private static final int GREY = 0xFF8A8F98;
    private static final int WEAK = 0x8E241C;
    private static final int STRONG = 0xFF4A3D;

    private RedstoneParts() {
    }

    public static @Nullable Kind kind(BlockState state) {
        Block block = state.getBlock();
        if (block instanceof RedstoneWireBlock) {
            return Kind.DUST;
        }
        if (block instanceof RepeaterBlock) {
            return Kind.REPEATER;
        }
        if (block instanceof ComparatorBlock) {
            return Kind.COMPARATOR;
        }
        if (block instanceof ObserverBlock) {
            return Kind.OBSERVER;
        }
        return null;
    }

    public static boolean isPart(BlockState state) {
        return kind(state) != null;
    }

    /**
     * The label for {@code state}, or null when it is not a part Redstone Lens labels. {@code front} is the block a
     * comparator puts its signal into: the game does not send a comparator's output to the client, so it is read from
     * dust there; without dust, an unlit comparator outputs 0 and a lit one shows its mode alone.
     */
    public static @Nullable Label label(BlockState state, @Nullable BlockState front) {
        Kind kind = kind(state);
        if (kind == null) {
            return null;
        }
        return switch (kind) {
            case DUST -> {
                int power = state.getValue(RedstoneWireBlock.POWER);
                yield new Label(kind, Integer.toString(power), null, power);
            }
            case REPEATER -> state.getValue(RepeaterBlock.LOCKED)
                    ? new Label(kind, JelloText.t("redstonelens.locked", "Locked"), null, -1)
                    : new Label(kind, ticks(state.getValue(RepeaterBlock.DELAY)), seconds(state.getValue(RepeaterBlock.DELAY)), -1);
            case COMPARATOR -> {
                String mode = state.getValue(ComparatorBlock.MODE) == ComparatorMode.SUBTRACT
                        ? JelloText.t("redstonelens.subtract", "Subtract") : JelloText.t("redstonelens.compare", "Compare");
                int out = front != null && front.getBlock() instanceof RedstoneWireBlock ? front.getValue(RedstoneWireBlock.POWER)
                        : state.getValue(ComparatorBlock.POWERED) ? -1 : 0;
                yield new Label(kind, mode, out < 0 ? null : JelloText.t("redstonelens.out", "out {0}", out), -1);
            }
            case OBSERVER -> new Label(kind, JelloText.t("redstonelens.pulse", "Pulse"), ticks(1), -1);
        };
    }

    /** Where a comparator puts its signal: the side opposite the one it faces. */
    public static Direction comparatorOutput(BlockState state) {
        return state.getValue(ComparatorBlock.FACING).getOpposite();
    }

    /** The line under the crosshair: the part's name, then what its label says. */
    public static String[] line(Label label) {
        return switch (label.kind()) {
            case DUST -> new String[]{JelloText.t("redstonelens.dust", "Redstone dust"),
                    " · " + JelloText.t("redstonelens.strength", "strength {0}", label.strength())};
            case REPEATER -> new String[]{JelloText.t("redstonelens.repeater", "Repeater"), " · " + rest(label)};
            case COMPARATOR -> new String[]{JelloText.t("redstonelens.comparator", "Comparator"), " · " + rest(label)};
            case OBSERVER -> new String[]{JelloText.t("redstonelens.observer", "Observer"),
                    " · " + JelloText.t("redstonelens.pulseline", "pulse {0}", ticks(1))};
        };
    }

    private static String rest(Label label) {
        return label.sub() == null ? label.main() : label.main() + " · " + label.sub();
    }

    /** "1 tick", "3 ticks": redstone ticks, a tenth of a second each. */
    static String ticks(int n) {
        return n == 1 ? JelloText.t("redstonelens.tick", "{0} tick", n) : JelloText.t("redstonelens.ticks", "{0} ticks", n);
    }

    static String seconds(int redstoneTicks) {
        return JelloText.t("redstonelens.seconds", "{0} s", String.format(Locale.ROOT, "%.1f", redstoneTicks / 10.0));
    }

    /** Grey at 0, then dark red at 1 to bright red at 15; opaque. */
    public static int colour(int strength) {
        if (strength <= 0) {
            return GREY;
        }
        float t = (Math.min(15, strength) - 1) / 14.0F;
        int r = Math.round(((WEAK >> 16) & 0xFF) + (((STRONG >> 16) & 0xFF) - ((WEAK >> 16) & 0xFF)) * t);
        int g = Math.round(((WEAK >> 8) & 0xFF) + (((STRONG >> 8) & 0xFF) - ((WEAK >> 8) & 0xFF)) * t);
        int b = Math.round((WEAK & 0xFF) + ((STRONG & 0xFF) - (WEAK & 0xFF)) * t);
        return 0xFF000000 | r << 16 | g << 8 | b;
    }

    /**
     * True for redstone and the blocks you build redstone with: anything that gives a signal (levers, buttons, plates,
     * torches, repeaters, comparators, observers, ...) and the parts that take one (pistons, lamps, droppers, ...).
     */
    public static boolean redstoneItem(ItemStack stack) {
        return !stack.isEmpty() && redstoneItem(stack.getItem());
    }

    static boolean redstoneItem(Item item) {
        if (item == Items.REDSTONE) {
            return true;
        }
        if (!(item instanceof BlockItem blockItem)) {
            return false;
        }
        Block block = blockItem.getBlock();
        return block.defaultBlockState().isSignalSource() || OTHER_PARTS.contains(block);
    }
}
