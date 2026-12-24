package com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.jobs.NeedsLook;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit.Btn;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiLook;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords;
import com.mentalfrostbyte.jello.schematic.Placement;
import com.mentalfrostbyte.jello.schematic.PlacementView;
import com.mentalfrostbyte.jello.schematic.Repeat;
import com.mentalfrostbyte.jello.schematic.SchematicHelper;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import org.jspecify.annotations.Nullable;

import java.util.List;

/** The Repeat tab (board R5): the build several times in a row or a grid. Every change is there at once. */
final class AiSchematicRepeat {
    private static final List<Direction> SIDES = List.of(Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST);

    /** What the rows show. A {@link Repeat} of one copy keeps no direction and no second row, these do. */
    private Direction way = Direction.EAST;
    private int times = 1;
    private int gap;
    private int gap2;
    private boolean second;
    private Direction way2 = Direction.SOUTH;
    private int times2 = 2;
    private boolean mirrored;

    private @Nullable Placement of;
    private @Nullable Repeat seen;
    private String problem = "";

    void draw(Ui6Context ui, PlacementView view, float x, float y) {
        this.sync(view.placement());
        float left = x + AiSchematicsScreen.LEFT;
        float right = x + AiSchematicsScreen.RIGHT;
        boolean changed = false;

        float ry = y + 92.0F;
        AiAreaScreen.option(ui, left, ry, AiWords.t("ai.schem.times", "How many"), AiWords.t("ai.schem.times_sub", "The first one counts too"));
        int n = stepper(ui, "schem-times", right, ry, this.times, 1, Repeat.MAX_COPIES);
        changed |= n != this.times;
        this.times = n;

        ry += AiSchematicsScreen.ROW;
        AiAreaScreen.option(ui, left, ry, AiWords.t("ai.schem.way", "Direction"), AiWords.t("ai.schem.way_sub", "Which way the row goes"));
        List<Direction> ways = this.way == Direction.DOWN ? List.of(Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST, Direction.UP, Direction.DOWN)
                : List.of(Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST, Direction.UP);
        Direction to = ways.get(AiSchematicPlace.seg(ui, "schem-way", right, ry, names(ways), ways.indexOf(this.way)));
        if (to != this.way) {
            this.way = to;
            if (this.way2.getAxis() == to.getAxis()) {
                this.way2 = to.getAxis() == Direction.Axis.X ? Direction.SOUTH : Direction.EAST;
            }

            changed = true;
        }

        ry += AiSchematicsScreen.ROW;
        AiAreaScreen.option(ui, left, ry, AiWords.t("ai.schem.gap", "Gap"), AiWords.t("ai.schem.gap_sub", "Empty blocks between two"));
        n = stepper(ui, "schem-gap", right, ry, this.gap, 0, Repeat.MAX_GAP);
        if (n != this.gap) {
            this.gap = n;
            this.gap2 = n;
            changed = true;
        }

        ry += AiSchematicsScreen.ROW;
        AiAreaScreen.option(ui, left, ry, AiWords.t("ai.schem.second", "Second row"), AiWords.t("ai.schem.second_sub", "Also repeat to the side, for a grid"));
        boolean second = AiKit.toggle(ui, "schem-second", right - 46.0F, ry + 8.5F, this.second, true);
        changed |= second != this.second;
        this.second = second;
        if (second) {
            ry += AiSchematicsScreen.ROW;
            AiAreaScreen.option(ui, left, ry, AiWords.t("ai.schem.rows", "How many rows"), AiWords.t("ai.schem.rows_sub", "And to which side"));
            n = stepper(ui, "schem-times2", right, ry, this.times2, 2, Repeat.MAX_COPIES);
            changed |= n != this.times2;
            this.times2 = n;
            List<Direction> sides = SIDES.stream().filter(d -> d.getAxis() != this.way.getAxis()).toList();
            Direction side = sides.get(AiSchematicPlace.seg(ui, "schem-way2", right - STEPPER - 16.0F, ry, names(sides), Math.max(0, sides.indexOf(this.way2))));
            changed |= side != this.way2;
            this.way2 = side;
        }

        ry += AiSchematicsScreen.ROW;
        boolean can = second || this.way.getAxis().isHorizontal();
        AiAreaScreen.option(ui, left, ry, AiWords.t("ai.schem.mirrored", "Mirror every other one"), can
                ? AiWords.t("ai.schem.mirrored_sub", "For houses that face each other") : AiWords.t("ai.schem.mirrored_up", "Not for a row that only goes up or down"));
        boolean mirror = AiKit.toggle(ui, "schem-mirrored", right - 46.0F, ry + 8.5F, this.mirrored && can, can);
        if (can && mirror != this.mirrored) {
            this.mirrored = mirror;
            changed = true;
        }

        if (changed) {
            this.apply();
        }

        ry += 82.0F;
        Vec3i size = view.size();
        AiSchematicsScreen.fact(ui, AiWords.t("ai.schem.fact_blocks", "Blocks"), AiWords.num(view.visibleBlockCount()), left, ry, 180.0F);
        AiSchematicsScreen.fact(ui, AiWords.t("ai.schem.fact_size", "Whole size"), AiSchematicsScreen.size(size.getX(), size.getY(), size.getZ()), left + 190.0F, ry, 180.0F);
        long still = AiSchematicsScreen.left(view);
        AiSchematicsScreen.fact(ui, AiWords.t("ai.schem.fact_time", "Time"), still == 0 ? AiWords.t("ai.schem.time_none", "it's all there")
                : !AiSchematicsScreen.jelloBuilds() ? "—" : AiWords.roughly(NeedsLook.building(still)), left + 380.0F, ry, 200.0F);
        if (!this.problem.isEmpty()) {
            AiKit.para(ui, this.problem, left, ry + 58.0F, 560.0F, 14.0F, 20.0F, AiLook.danger(), Ui6Canvas.Align.LEFT, 2, AiLook.ui());
        }
    }

    /** Takes over what the placement has when it isn't from here: another file, a chat command. */
    private void sync(Placement placement) {
        Repeat r = placement.repeat();
        if (this.of == placement && r.equals(this.seen)) {
            return;
        }

        this.of = placement;
        this.seen = r;
        this.problem = "";
        this.times = r.times();
        this.way = r.way();
        this.gap = r.gap();
        this.second = r.way2() != null;
        this.gap2 = this.second ? r.gap2() : r.gap();
        this.mirrored = r.mirrored();
        if (r.way2() != null) {
            this.way2 = r.way2();
            this.times2 = r.times2();
        } else {
            this.way2 = r.way().getAxis() == Direction.Axis.X ? Direction.SOUTH : Direction.EAST;
            this.times2 = 2;
        }
    }

    private void apply() {
        Repeat wanted = new Repeat(this.way, this.times, this.gap, this.second ? this.way2 : null, this.second ? this.times2 : 1, this.gap2, this.mirrored);
        SchematicHelper.Result result = SchematicHelper.get().repeat(wanted);
        this.problem = result.ok() ? "" : result.text(); // refused: the world keeps the last one that worked
        if (this.of != null) {
            this.seen = this.of.repeat();
        }
    }

    private static String[] names(List<Direction> ways) {
        return ways.stream().map(way -> switch (way) {
            case NORTH -> AiWords.t("ai.schem.north", "North");
            case EAST -> AiWords.t("ai.schem.east", "East");
            case SOUTH -> AiWords.t("ai.schem.south", "South");
            case WEST -> AiWords.t("ai.schem.west", "West");
            case UP -> AiWords.t("ai.schem.up", "Up");
            case DOWN -> AiWords.t("ai.schem.down", "Down");
        }).toArray(String[]::new);
    }

    private static final float BUTTON = 38.0F;
    private static final float STEPPER = BUTTON * 2.0F + 46.0F;

    /** The board's − n +, right-aligned; Shift counts in tens. */
    private static int stepper(Ui6Context ui, Object id, float right, float ry, int value, int min, int max) {
        int step = com.mentalfrostbyte.jello.gui.impl.jello.ai.AiScreen.shift() ? 10 : 1;
        String minus = "−";
        String plus = "+";
        int out = value;
        float x = right - STEPPER;
        if (AiKit.button(ui, AiKit.part(id, "less"), x, ry + 6.0F, Btn.SEC, minus, null, true, value > min, (BUTTON - ui.textWidth(AiLook.ui(), minus, 14.0F)) / 2.0F)) {
            out = Math.max(min, value - step);
        }

        ui.textMiddle(AiLook.medium(), String.valueOf(value), right - STEPPER / 2.0F, ry + 22.0F, 19.0F, AiLook.ink(), Ui6Canvas.Align.CENTER);
        if (AiKit.button(ui, AiKit.part(id, "more"), right - BUTTON, ry + 6.0F, Btn.SEC, plus, null, true, value < max, (BUTTON - ui.textWidth(AiLook.ui(), plus, 14.0F)) / 2.0F)) {
            out = Math.min(max, value + step);
        }

        return out;
    }
}
