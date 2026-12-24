package com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.jobs.NeedsLook;
import com.mentalfrostbyte.jello.ai.jobs.NeedsPlan;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiIcon;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiLook;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords;
import com.mentalfrostbyte.jello.schematic.PlacementView;
import com.mentalfrostbyte.jello.schematic.SchematicHelper;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Scroll;
import org.jspecify.annotations.Nullable;

import java.util.List;

/** The Materials tab (board R6): what the build still needs, how it gets each thing, and in which order. */
final class AiSchematicNeeds {
    private static final float ROW = 66.0F;
    private static final float STEP = 50.0F;

    private @Nullable NeedsPlan of;
    private NeedsLook look = new NeedsLook(List.of(), List.of(), -1.0);

    /** Something has to be fetched, dug or made for it. */
    boolean some() {
        return this.look.fetches();
    }

    void draw(Ui6Context ui, PlacementView view, float x, float y) {
        NeedsPlan plan = SchematicHelper.get().needs();
        if (plan != null && plan != this.of) { // worked out again about once a second
            this.of = plan;
            this.look = NeedsLook.of(plan, AiSchematicsScreen.left(view));
        }

        float left = x + AiSchematicsScreen.LEFT;
        AiKit.sect(ui, AiWords.t("ai.schem.col_item", "Item"), left, y + 90.0F);
        AiKit.sect(ui, AiWords.t("ai.schem.col_needs", "Needs"), x + 620.0F, y + 90.0F);
        AiKit.sect(ui, AiWords.t("ai.schem.col_how", "How it gets it"), x + 720.0F, y + 90.0F);

        List<NeedsLook.Line> lines = this.look.lines();
        float top = y + 110.0F;
        float h = AiSchematicsScreen.H - 110.0F - 90.0F;
        Ui6Scroll scroll = Ui6Scroll.of(ui, "schem-needs");
        float at = top + 4.0F - scroll.begin(ui, "schem-needs", x + 300.0F, top, 822.0F, h, lines.size() * ROW + 4.0F);
        for (int i = 0; i < lines.size(); i++) {
            if (at + ROW > top && at < top + h) {
                line(ui, lines.get(i), x, at);
            }

            at += ROW;
        }

        scroll.end(ui);
        if (lines.isEmpty()) {
            boolean looking = plan == null || plan.looking();
            AiKit.text(ui, AiLook.ui(), looking ? AiWords.t("ai.schem.needs_looking", "Looking what is there already …")
                    : AiWords.t("ai.schem.needs_none", "Nothing: every block is there already"), left, y + 128.0F, 16.0F, AiLook.muted());
        }

        this.steps(ui, plan, x + 1150.0F, y + 82.0F);
    }

    private static void line(Ui6Context ui, NeedsLook.Line line, float x, float y) {
        AiKit.item(ui, line.item(), x + 310.0F, y + 15.0F, 28.0F);
        AiKit.textFit(ui, AiLook.ui(), AiKit.itemName(line.item()), x + 350.0F, y + 19.0F, 16.0F, AiLook.ink(), 256.0F);
        AiKit.text(ui, AiLook.medium(), AiWords.num(line.need()), x + 620.0F, y + 18.0F, 17.0F, AiLook.ink());
        AiIcon icon = switch (line.mark()) {
            case HAVE -> AiIcon.CHECK;
            case GET -> AiIcon.SPARK;
            case LACKS -> AiIcon.WARN;
        };
        icon.draw(ui.canvas(), x + 720.0F, y + 19.0F, 20.0F, switch (line.mark()) {
            case HAVE -> AiLook.successInk();
            case GET -> AiLook.accent();
            case LACKS -> AiLook.warnInk();
        });
        boolean two = !line.sub().isEmpty();
        AiKit.textFit(ui, AiLook.ui(), line.title(), x + 752.0F, y + (two ? 10.0F : 19.0F), 16.0F, AiLook.ink(), 358.0F);
        if (two) {
            AiKit.textFit(ui, AiLook.ui(), line.sub(), x + 752.0F, y + 32.0F, 13.0F, AiLook.muted(), 358.0F);
        }

        AiKit.divH(ui, x + 310.0F, y + 61.0F, 800.0F);
    }

    private void steps(Ui6Context ui, @Nullable NeedsPlan plan, float x, float y) {
        AiKit.tile(ui, x, y, 420.0F, 430.0F);
        AiKit.sect(ui, AiWords.t("ai.schem.steps", "What Jello AI will do"), x + 26.0F, y + 24.0F);
        List<String> steps = this.look.lines().isEmpty() ? List.of() : this.look.steps();
        float top = y + 52.0F;
        float h = 262.0F;
        float step = steps.size() == 6 ? 43.0F : STEP; // six still fit, closer together
        Ui6Scroll scroll = Ui6Scroll.of(ui, "schem-steps");
        float at = top + 6.0F - scroll.begin(ui, "schem-steps", x + 4.0F, top, 412.0F, h, steps.size() * step + 4.0F);
        for (int i = 0; i < steps.size(); i++) {
            if (at + 28.0F > top && at < top + h) {
                ui.canvas().roundRect(x + 26.0F, at, 28.0F, 28.0F, 14.0F, AiLook.accentSoft());
                ui.textMiddle(AiLook.ui(), String.valueOf(i + 1), x + 40.0F, at + 14.0F, 14.0F, AiLook.accent(), Ui6Canvas.Align.CENTER);
                AiKit.textFit(ui, AiLook.ui(), steps.get(i), x + 68.0F, at + 4.0F, 16.0F, AiLook.ink(), 330.0F);
            }

            at += step;
        }

        scroll.end(ui);
        if (plan == null || plan.looking()) {
            AiKit.text(ui, AiLook.ui(), AiWords.t("ai.schem.looking", "Still looking around …"), x + 26.0F, y + 336.0F, 13.0F, AiLook.muted());
        } else if (this.look.ticks() >= 0.0 && !steps.isEmpty()) {
            AiKit.text(ui, AiLook.ui(), AiWords.t("ai.schem.about", "About"), x + 26.0F, y + 330.0F, 13.0F, AiLook.muted());
            AiKit.text(ui, AiLook.medium(), AiWords.about(this.look.ticks()), x + 26.0F, y + 348.0F, 28.0F, AiLook.ink());
        } else if (!steps.isEmpty()) {
            AiKit.text(ui, AiLook.ui(), AiWords.t("ai.schem.no_time", "How long depends on what it finds"), x + 26.0F, y + 336.0F, 13.0F, AiLook.muted());
        }

        int unopened = plan == null ? 0 : plan.unopened().size();
        if (unopened > 0) {
            AiKit.textFit(ui, AiLook.ui(), unopened == 1 ? AiWords.t("ai.schem.unopened_one", "1 chest it hasn't seen inside: it looks there first")
                    : AiWords.t("ai.schem.unopened", "{0} chests it hasn't seen inside: it looks there first", unopened), x + 26.0F, y + 396.0F, 13.0F, AiLook.muted(), 370.0F);
        }

        if (JelloAi.get().legit()) {
            AiKit.para(ui, AiWords.t("ai.gather.notLegit", "Jello gets a build's materials in Jello, not in Jello Legit"), x, y + 446.0F, 420.0F, 14.0F, 20.0F,
                    AiLook.muted(), Ui6Canvas.Align.LEFT, 2, AiLook.ui());
        }
    }
}
