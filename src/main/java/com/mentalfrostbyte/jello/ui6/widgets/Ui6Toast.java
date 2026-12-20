package com.mentalfrostbyte.jello.ui6.widgets;

import com.mentalfrostbyte.jello.ui6.layout.Ui6Rect;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.UnaryOperator;

/** A notification card: build it, then {@link Ui6Toasts#show} it. Keep the object to dismiss it early. */
public final class Ui6Toast {
    record Action(String label, boolean primary, Runnable run) {
    }

    final String title;
    @Nullable String kicker;
    @Nullable String body;
    @Nullable String hint;
    @Nullable Ui6Icon icon;
    @Nullable BiConsumer<Ui6Context, Ui6Rect> art;
    final List<Action> actions = new ArrayList<>();
    float duration = 6.0F;
    boolean bottom;
    float age;
    boolean leaving;

    public Ui6Toast(String title) {
        this.title = title;
    }

    /** A short line above the title ("FRIEND ONLINE"). */
    public Ui6Toast kicker(String text) {
        this.kicker = text;
        return this;
    }

    /** Up to two lines under the title. */
    public Ui6Toast body(String text) {
        this.body = text;
        return this;
    }

    /** A last quiet line: in game there is no pointer, so say which key acts ("Press J to open"). */
    public Ui6Toast hint(String text) {
        this.hint = text;
        return this;
    }

    public Ui6Toast icon(Ui6Icon glyph) {
        this.icon = glyph;
        return this;
    }

    /** Draws the square at the left instead of an icon (a player head, a thumbnail). */
    public Ui6Toast art(BiConsumer<Ui6Context, Ui6Rect> draw) {
        this.art = draw;
        return this;
    }

    /** A button. Clickable while any screen is open (chat included); choosing one dismisses the toast. */
    public Ui6Toast action(String label, boolean primary, Runnable run) {
        this.actions.add(new Action(label, primary, run));
        return this;
    }

    public Ui6Toast seconds(float seconds) {
        this.duration = seconds;
        return this;
    }

    /** Stack at the bottom right instead of the top right. */
    public Ui6Toast atBottom() {
        this.bottom = true;
        return this;
    }

    /** Runs the buttons and the art through {@code wrap}: the plugin API catches a plugin's errors with it. */
    public void wrapCallbacks(UnaryOperator<Runnable> wrap) {
        this.actions.replaceAll(action -> new Action(action.label(), action.primary(), wrap.apply(action.run())));
        BiConsumer<Ui6Context, Ui6Rect> draw = this.art;
        if (draw != null) {
            this.art = (ui, rect) -> wrap.apply(() -> draw.accept(ui, rect)).run();
        }
    }
}
