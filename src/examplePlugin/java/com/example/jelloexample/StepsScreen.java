package com.example.jelloexample;

import com.mentalfrostbyte.jello.plugin.api.PluginScreen;
import com.mentalfrostbyte.jello.ui6.Ui6Theme;
import com.mentalfrostbyte.jello.ui6.Ui6Tokens;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.layout.Ui6Rect;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Controls;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Dialog;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Icon;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Palette;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Toast;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Widgets;

import java.util.Locale;

/** The plugin's own screen: the count, the way to the next milestone, the plugin's settings and a reset. */
final class StepsScreen extends PluginScreen {
    private static final float WIDTH = 620.0F;
    private static final float HEIGHT = 352.0F;
    private static final float PAD = 36.0F;

    private boolean asking;

    StepsScreen() {
        super("Steps");
    }

    private static String text(String key, String english, Object... args) {
        return ExamplePlugin.context.text(key, english, args);
    }

    private static String number(long value) {
        return String.format(Locale.getDefault(), "%,d", value);
    }

    @Override
    protected void draw(Ui6Context ui) {
        if (ExamplePlugin.FAIL.equals("screen")) {
            throw new IllegalStateException("Test failure in a screen (-Djello.examplePlugin.fail=screen)");
        }
        Ui6Palette colors = ui.palette();
        ui.dimWorld(0.45F);
        float x = Math.round((ui.width() - WIDTH) * 0.5F);
        float y = Math.round((ui.height() - HEIGHT) * 0.5F);
        Ui6Widgets.card(ui.canvas(), x, y, WIDTH, HEIGHT);

        ui.text(Ui6Context.light(), text("steps.title", "Steps"), x + PAD, y + 26.0F, 34.0F, colors.ink());
        if (Ui6Widgets.iconButton(ui, "close", Ui6Icon.CLOSE, x + WIDTH - 52.0F, y + 20.0F, 32.0F, Ui6Widgets.ButtonKind.SECONDARY)) {
            this.onClose();
        }

        long blocks = StepCounter.blocks();
        long milestone = StepCounter.milestone();
        long into = blocks % milestone;
        float ringX = x + PAD + 76.0F;
        float ringY = y + 170.0F;
        Ui6Controls.progressRing(ui, ringX, ringY, 76.0F, 10.0F, ui.anim.value01("ring", 0, (float) into / milestone, Ui6Tokens.spring("gentle")));
        ui.textMiddle(Ui6Context.light(), number(blocks), ringX, ringY - 8.0F, 38.0F, colors.ink(), Ui6Canvas.Align.CENTER);
        ui.textMiddle(Ui6Context.regular(), text("steps.blocks", "blocks"), ringX, ringY + 24.0F, 15.0F, colors.muted(), Ui6Canvas.Align.CENTER);

        float left = x + PAD + 192.0F;
        float right = x + WIDTH - PAD;
        ui.textMiddle(Ui6Context.medium(), text("steps.next", "{0} to the next milestone", number(milestone - into)), left, y + 112.0F, 18.0F, colors.ink());
        ui.textMiddle(Ui6Context.regular(), StepCounter.active() ? text("steps.counting", "Counting now") : text("steps.off", "Step Counter is off"),
                left, y + 136.0F, 15.0F, StepCounter.active() ? Ui6Theme.accent() : colors.muted());
        Ui6Widgets.divider(ui, left, y + 160.0F, right - left);

        ui.textMiddle(Ui6Context.regular(), text("steps.chat", "Milestones in chat"), left, y + 188.0F, 16.0F, colors.ink());
        boolean chat = ExamplePlugin.chatMilestones.getCurrentValue();
        boolean picked = Ui6Controls.toggle(ui, "chat", chat, right - Ui6Controls.toggleWidth(), y + 188.0F - Ui6Controls.toggleHeight() * 0.5F);
        if (picked != chat) {
            ExamplePlugin.chatMilestones.setCurrentValue(picked);
        }

        ui.textMiddle(Ui6Context.regular(), text("steps.units", "Units"), left, y + 230.0F, 16.0F, colors.ink());
        int unit = ExamplePlugin.units.getModeIndex();
        int chosen = Ui6Controls.segmented(ui, "units", new String[]{text("steps.units.blocks", "Blocks"), text("steps.units.km", "Kilometres")},
                unit, right - 210.0F, y + 214.0F, 210.0F, 32.0F);
        if (chosen != unit) {
            ExamplePlugin.units.setModeByIndex(chosen);
        }

        String reset = text("steps.reset", "Reset");
        float wide = Ui6Widgets.buttonWidth(ui, null, reset, 36.0F);
        if (Ui6Widgets.button(ui, "reset", reset, right - wide, y + HEIGHT - PAD - 36.0F, wide, 36.0F, Ui6Widgets.ButtonKind.SECONDARY)) {
            this.asking = true;
        }
        Ui6Dialog.show(ui, "ask", this.asking, 380.0F, 176.0F, box -> this.ask(ui, box), () -> this.asking = false);
    }

    private void ask(Ui6Context ui, Ui6Rect box) {
        Ui6Palette colors = ui.palette();
        ui.text(Ui6Context.medium(), text("steps.ask.title", "Start again from 0?"), box.x() + 24.0F, box.y() + 22.0F, 20.0F, colors.ink());
        ui.paragraph(Ui6Context.regular(), text("steps.ask.body", "You walked {0} blocks so far.", number(StepCounter.blocks())),
                box.x() + 24.0F, box.y() + 56.0F, box.w() - 48.0F, 15.0F, colors.muted(), 2);
        float y = box.y() + box.h() - 24.0F - 36.0F;
        float half = (box.w() - 48.0F - 12.0F) * 0.5F;
        if (Ui6Widgets.button(ui, "keep", text("steps.ask.keep", "Keep it"), box.x() + 24.0F, y, half, 36.0F, Ui6Widgets.ButtonKind.TONAL)) {
            this.asking = false;
        }
        if (Ui6Widgets.button(ui, "sure", text("steps.reset", "Reset"), box.x() + 36.0F + half, y, half, 36.0F, Ui6Widgets.ButtonKind.PRIMARY)) {
            long before = StepCounter.blocks();
            StepCounter.reset();
            this.asking = false;
            ExamplePlugin.context.toast(new Ui6Toast(text("steps.toast", "Step count reset"))
                    .body(text("steps.toast.body", "It was {0} blocks.", number(before)))
                    .action(text("steps.toast.undo", "Undo"), true, () -> StepCounter.set(before)));
        }
    }
}
