package com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs;

import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiActions;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit.Btn;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiLook;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords;
import com.mentalfrostbyte.jello.module.impl.world.Printer;
import com.mentalfrostbyte.jello.pathing.BuildEngine;
import com.mentalfrostbyte.jello.pathing.PathingService;
import com.mentalfrostbyte.jello.schematic.BuildProgress;
import com.mentalfrostbyte.jello.schematic.Placement;
import com.mentalfrostbyte.jello.schematic.PlacementView;
import com.mentalfrostbyte.jello.schematic.Schematic;
import com.mentalfrostbyte.jello.schematic.SchematicManager;
import com.mentalfrostbyte.jello.schematic.build.SchematicBuilder;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6TextModel;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** The Place tab: where the schematic stands and which way, what shows of it, and who builds it. */
final class AiSchematicPlace {
    private static final List<Rotation> TURNS = List.of(Rotation.NONE, Rotation.CLOCKWISE_90, Rotation.CLOCKWISE_180, Rotation.COUNTERCLOCKWISE_90);
    private static final List<Mirror> MIRRORS = List.of(Mirror.NONE, Mirror.LEFT_RIGHT, Mirror.FRONT_BACK);

    private final Ui6TextModel[] origin = {number(), number(), number()};
    private final Ui6TextModel from = number();
    private final Ui6TextModel to = number();

    private static Ui6TextModel number() {
        return new Ui6TextModel().maxLength(9);
    }

    void draw(Ui6Context ui, PlacementView view, float x, float y) {
        SchematicManager manager = SchematicManager.get();
        Placement placement = view.placement();
        float left = x + AiSchematicsScreen.LEFT;
        float right = x + AiSchematicsScreen.RIGHT;
        AiKit.textFit(ui, AiLook.ui(), about(view.schematic()), left, y + 68.0F, 13.0F, AiLook.muted(), 590.0F);

        float ry = y + 92.0F;
        AiAreaScreen.option(ui, left, ry, AiWords.t("ai.schem.position", "Position"), AiWords.t("ai.schem.position_sub", "Where its corner is"));
        BlockPos at = placement.origin();
        int[] now = {at.getX(), at.getY(), at.getZ()};
        boolean typed = false;
        for (int i = 0; i < 3; i++) {
            typed |= field(ui, "schem-origin" + i, this.origin[i], String.valueOf(now[i]), right - 250.0F + i * 86.0F, ry + 4.0F);
        }

        if (typed) {
            Integer px = parse(this.origin[0].text());
            Integer py = parse(this.origin[1].text());
            Integer pz = parse(this.origin[2].text());
            if (px != null && py != null && pz != null) {
                move(placement, new BlockPos(px, py, pz));
            }
        }

        ry += AiSchematicsScreen.ROW;
        AiAreaScreen.option(ui, left, ry, AiWords.t("ai.schem.move", "Move it"), AiWords.t("ai.schem.move_sub", "Its corner goes there"));
        String look = AiWords.t("ai.schem.where_look", "Where I look");
        String stand = AiWords.t("ai.schem.where_stand", "Where I stand");
        float bx = right - AiKit.buttonWidth(ui, Btn.SEC, look, null, true);
        if (AiKit.button(ui, "schem-look", bx, ry + 6.0F, Btn.SEC, look, null, true, true)) {
            BlockPos looked = lookedAt();
            if (looked == null) {
                AiActions.toast(AiWords.t("screens.schematics.lookFirst", "Look at a block first"), null);
            } else {
                move(placement, looked);
            }
        }

        bx -= 10.0F + AiKit.buttonWidth(ui, Btn.SEC, stand, null, true);
        Minecraft mc = Minecraft.getInstance();
        if (AiKit.button(ui, "schem-stand", bx, ry + 6.0F, Btn.SEC, stand, null, true, mc.player != null) && mc.player != null) {
            move(placement, mc.player.blockPosition());
        }

        ry += AiSchematicsScreen.ROW;
        AiAreaScreen.option(ui, left, ry, AiWords.t("ai.schem.turn", "Turn"), AiWords.t("ai.schem.turn_sub", "Clockwise, seen from above"));
        int turn = TURNS.indexOf(placement.rotation());
        int turned = seg(ui, "schem-turn", right, ry, TURNS.stream().map(Placement::rotationLabel).toArray(String[]::new), turn);
        if (turned != turn) {
            placement.setRotation(TURNS.get(turned));
            manager.changed();
        }

        ry += AiSchematicsScreen.ROW;
        AiAreaScreen.option(ui, left, ry, AiWords.t("ai.schem.mirror", "Mirror"), AiWords.t("ai.schem.mirror_sub", "Doors and stairs turn with it"));
        int mirror = MIRRORS.indexOf(placement.mirror());
        int mirrored = seg(ui, "schem-mirror", right, ry, MIRRORS.stream().map(Placement::mirrorLabel).toArray(String[]::new), mirror);
        if (mirrored != mirror) {
            placement.setMirror(MIRRORS.get(mirrored));
            manager.changed();
        }

        ry += AiSchematicsScreen.ROW;
        this.layers(ui, view, left, right, ry);

        ry += AiSchematicsScreen.ROW;
        AiAreaScreen.option(ui, left, ry, AiWords.t("ai.schem.preview", "In the world"), AiWords.t("ai.schem.preview_sub", "What shows before it is built"));
        String[] shows = {AiWords.t("ai.schem.preview_off", "Nothing"), AiWords.t("ai.schem.preview_box", "Its box"),
                AiWords.t("ai.schem.preview_blocks", "Box and blocks")};
        int shown = !manager.previewEnabled() ? 0 : manager.ghostsEnabled() ? 2 : 1;
        int show = seg(ui, "schem-preview", right, ry, shows, shown);
        if (show != shown) {
            manager.setPreviewEnabled(show > 0);
            if (show > 0) {
                manager.setGhostsEnabled(show == 2);
            }
        }

        ry += AiSchematicsScreen.ROW;
        engine(ui, left, right, ry);

        ry += AiSchematicsScreen.ROW;
        AiAreaScreen.option(ui, left, ry, AiWords.t("ai.schem.print", "Print"), AiWords.t("ai.schem.print_sub", "The Printer places what is around you as you walk"));
        Printer printer = AiSchematicsScreen.printer();
        boolean printing = printer != null && printer.isEnabled();
        if (AiKit.toggle(ui, "schem-print", right - 46.0F, ry + 8.5F, printing, true) != printing) {
            print(printer);
        }

        progress(ui, left, y + AiSchematicsScreen.H - 74.0F);
    }

    private void layers(Ui6Context ui, PlacementView view, float left, float right, float ry) {
        Placement placement = view.placement();
        AiAreaScreen.option(ui, left, ry, AiWords.t("ai.schem.layers", "Layers"),
                AiWords.t("ai.schem.layers_sub", "1 is the bottom, {0} the top", view.schematic().sizeY()));
        String all = AiWords.t("ai.schem.layers_all", "All");
        String top = AiWords.t("screens.schematics.top", "top");
        float aw = AiKit.buttonWidth(ui, Btn.SEC, all, null, true);
        if (AiKit.button(ui, "schem-all", right - aw, ry + 6.0F, Btn.SEC, all, null, true, !placement.allLayers())) {
            placement.setLayers(0, Placement.ALL);
            SchematicManager.get().changed();
        }

        float tx = right - aw - 10.0F - 78.0F;
        boolean typed = field(ui, "schem-to", this.to, placement.layerMax() == Placement.ALL ? top : String.valueOf(placement.layerMax() + 1), tx, ry + 4.0F);
        String word = AiWords.t("ai.schem.layers_to", "to");
        float ww = ui.textWidth(AiLook.ui(), word, 14.0F);
        ui.textMiddle(AiLook.ui(), word, tx - 10.0F - ww, ry + 22.0F, 14.0F, AiLook.muted());
        typed |= field(ui, "schem-from", this.from, String.valueOf(placement.layerMin() + 1), tx - 20.0F - ww - 78.0F, ry + 4.0F);
        String last = this.to.text().trim();
        Integer low = parse(this.from.text());
        Integer high = last.isEmpty() || last.equalsIgnoreCase(top) || last.equalsIgnoreCase("top") ? Integer.valueOf(Placement.ALL) : parse(last);
        if (typed && low != null && high != null && low >= 1 && high >= 1) {
            placement.setLayers(low - 1, high == Placement.ALL ? Placement.ALL : high - 1);
            SchematicManager.get().changed();
        }
    }

    private static void engine(Ui6Context ui, float left, float right, float ry) {
        PathingService pathing = PathingService.get();
        boolean baritone = pathing.buildEngineName().startsWith("Baritone");
        AiAreaScreen.option(ui, left, ry, AiWords.t("screens.schematics.engine.label", "Build with"),
                !SchematicBuilder.get().isAvailable() ? AiWords.t("screens.schematics.noEngine", "Building is off here")
                        : baritone ? AiWords.t("ai.schem.engine_baritone", "Baritone: with what is in your bag")
                        : AiWords.t("ai.schem.engine_jello", "Jello AI: gets blocks from your chests too"));
        BuildEngine[] engines = BuildEngine.values();
        String[] names = {AiWords.t("screens.schematics.engine.auto", "Auto"), "Jello AI", "Baritone"};
        int now = pathing.buildEngine().ordinal();
        int picked = seg(ui, "schem-engine", right, ry, names, now);
        if (picked != now) {
            if (pathing.canBuildWith(engines[picked])) {
                pathing.setBuildEngine(engines[picked]);
            } else {
                AiActions.toast(AiWords.t("ai.schem.no_engine", "{0} isn't here", names[picked]),
                        AiWords.t("ai.schem.no_engine_body", "Install it, or use it in Jello instead of Jello Legit."));
            }
        }
    }

    private static void print(@Nullable Printer printer) {
        if (printer == null) {
            AiActions.toast(AiWords.t("screens.schematics.err.noPrinter", "The Printer module is not installed"), null);
        } else if (printer.isEnabled()) {
            printer.setEnabled(false);
        } else if (printer.isInDevelopment()) {
            AiActions.toast(AiWords.t("screens.schematics.err.printerDev", "The Printer is still in development"), null);
        } else {
            SchematicBuilder.get().stop();
            printer.setEnabled(true);
        }
    }

    /** "Structure · 2 regions · by Pat · 3 unknown block types". */
    private static String about(Schematic s) {
        List<String> out = new ArrayList<>();
        out.add(s.format().displayName());
        if (s.regionCount() > 1) {
            out.add(AiWords.t("screens.schematics.regions", "{0} regions", s.regionCount()));
        }

        if (s.author() != null && !s.author().isBlank()) {
            out.add(AiWords.t("screens.schematics.by", "by {0}", s.author()));
        }

        if (!s.unknownBlocks().isEmpty()) {
            out.add(AiWords.t("screens.schematics.unknown", "{0} unknown block types", s.unknownBlocks().size()));
        }

        return String.join(" · ", out);
    }

    private static void progress(Ui6Context ui, float x, float y) {
        BuildProgress p = SchematicManager.get().progress();
        List<String> out = new ArrayList<>();
        out.add(p.total() == 0L && !p.complete() ? AiWords.t("screens.schematics.checking", "Checking the world...")
                : AiWords.t("screens.schematics.built", "{0}% built", (int) (p.fraction() * 100.0F)));
        out.add(AiWords.t("screens.schematics.of", "{0} of {1}", AiWords.num(p.correct()), AiWords.num(p.total())));
        if (p.wrong() > 0L) {
            out.add(AiWords.t("screens.schematics.wrong", "{0} wrong", AiWords.num(p.wrong())));
        }

        if (p.unloaded() > 0L) {
            out.add(AiWords.t("screens.schematics.notLoaded", "{0} not loaded", AiWords.num(p.unloaded())));
        }

        if (!AiSchematicsScreen.state().isEmpty()) {
            out.add(AiSchematicsScreen.state());
        }

        AiKit.textFit(ui, AiLook.ui(), String.join(" · ", out), x, y, 13.5F, AiLook.muted(), 560.0F);
        AiKit.bar(ui, x, y + 26.0F, 560.0F, p.fraction(), p.done() ? AiLook.success() : AiLook.accent());
    }

    // ------------------------------------------------------------------------------------------------ small things

    /** Right-aligned; returns the choice after this frame. */
    static int seg(Ui6Context ui, Object id, float right, float ry, String[] options, int on) {
        return AiKit.seg(ui, id, right - AiKit.segWidth(ui, options, 14.0F), ry + 4.0F, options, on);
    }

    /** Shows {@code value} until somebody types in it; true when they did this frame. */
    private static boolean field(Ui6Context ui, Object id, Ui6TextModel model, String value, float x, float y) {
        if (!id.equals(ui.input.focus()) && !model.text().equals(value)) {
            model.setText(value);
        }

        String before = model.text();
        AiAreaScreen.numberField(ui, id, model, x, y);
        return !before.equals(model.text());
    }

    private static @Nullable Integer parse(String text) {
        try {
            return Integer.parseInt(text.trim().replace('−', '-'));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static void move(Placement placement, BlockPos to) {
        placement.setOrigin(to);
        SchematicManager.get().changed();
    }

    /** The empty block in front of the face the player looks at, where a block would go. */
    private static @Nullable BlockPos lookedAt() {
        return Minecraft.getInstance().hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
                ? hit.getBlockPos().relative(hit.getDirection()) : null;
    }
}
