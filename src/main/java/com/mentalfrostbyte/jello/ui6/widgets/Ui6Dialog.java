package com.mentalfrostbyte.jello.ui6.widgets;

import com.mentalfrostbyte.jello.ui6.GlassStyle;
import com.mentalfrostbyte.jello.ui6.Ui6Tokens;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.input.Ui6Input;
import com.mentalfrostbyte.jello.ui6.layout.Ui6Rect;

import java.util.function.Consumer;

/**
 * Modal layers: a centred dialog, or a sheet that slides in from the right. The screen behind is blurred and dimmed and
 * takes no input; a click outside or Escape calls {@code dismiss}.
 *
 * <p>Call every frame, open or not, so it can animate away. {@code content} is drawn inside the given rectangle, on top of
 * the whole screen.
 */
public final class Ui6Dialog {
    private record Key(Object id) {
    }

    private record Outside(Object id) {
    }

    private record Panel(Object id) {
    }

    private Ui6Dialog() {
    }

    public static void show(Ui6Context ui, Object id, boolean open, float w, float h, Consumer<Ui6Rect> content,
                            Runnable dismiss) {
        ui.overlay(() -> {
            float t = ui.anim.appear(new Key(id), 0, open, Ui6Tokens.spring("snappy"));
            if (!open && t <= 0.01F) {
                return;
            }

            Ui6Rect rect = new Ui6Rect(Math.round((ui.width() - w) * 0.5F), Math.round((ui.height() - h) * 0.5F), w, h);
            layer(ui, id, open, t, 0.45F, rect, dismiss);
            Ui6Canvas c = ui.canvas();
            c.push();
            c.opacity(t);
            c.scaleAbout(0.96F + 0.04F * t, rect.centerX(), rect.centerY());
            panel(ui, open, rect, content);
            c.pop();
        });
    }

    public static void sheet(Ui6Context ui, Object id, boolean open, float w, Consumer<Ui6Rect> content, Runnable dismiss) {
        ui.overlay(() -> {
            float t = ui.anim.appear(new Key(id), 0, open, Ui6Tokens.spring("gentle"));
            if (!open && t <= 0.01F) {
                return;
            }

            Ui6Rect rect = new Ui6Rect(ui.width() - (w + 12.0F) * t, 12.0F, w, ui.height() - 24.0F);
            layer(ui, id, open, t, 0.25F, rect, dismiss);
            panel(ui, open, rect, content);
        });
    }

    /** The blurred scrim and the input blockers under a panel. */
    private static void layer(Ui6Context ui, Object id, boolean open, float t, float dim, Ui6Rect rect, Runnable dismiss) {
        Ui6Canvas c = ui.canvas();
        c.beginGlassLayer();
        c.push();
        c.opacity(t);
        c.glass(0.0F, 0.0F, ui.width(), ui.height(), 0.0F, new GlassStyle(0xFF0B1220, dim, 1.2F, 0.0F, 0.0F, null));
        c.pop();
        if (open) {
            Ui6Input.State outside = ui.input.block(new Outside(id), 0.0F, 0.0F, ui.width(), ui.height());
            Panel panel = new Panel(id);
            ui.input.block(panel, rect.x(), rect.y(), rect.w(), rect.h());
            ui.input.escapable(panel);
            if (outside.clicked() || ui.input.escaped(panel)) {
                dismiss.run();
            }
        }
    }

    private static void panel(Ui6Context ui, boolean open, Ui6Rect rect, Consumer<Ui6Rect> content) {
        Ui6Canvas c = ui.canvas();
        c.shadow(rect.x(), rect.y(), rect.w(), rect.h(), 16.0F, Ui6Tokens.shadow("popover"));
        c.roundRect(rect.x(), rect.y(), rect.w(), rect.h(), 16.0F, ui.palette().surface());
        // While it animates away its widgets are drawn but must not react.
        if (!open) {
            ui.input.pushClip(0.0F, 0.0F, 0.0F, 0.0F);
        }

        content.accept(rect);
        if (!open) {
            ui.input.popClip();
        }
    }
}
