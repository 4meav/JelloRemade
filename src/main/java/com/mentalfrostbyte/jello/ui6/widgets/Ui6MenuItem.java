package com.mentalfrostbyte.jello.ui6.widgets;

import org.jspecify.annotations.Nullable;

/** One line of a {@link Ui6Menu}. */
public record Ui6MenuItem(String label, @Nullable Ui6Icon icon, @Nullable String hint, boolean danger, boolean checked,
                          Runnable action) {
    public static Ui6MenuItem of(String label, Runnable action) {
        return new Ui6MenuItem(label, null, null, false, false, action);
    }

    public static Ui6MenuItem of(Ui6Icon icon, String label, Runnable action) {
        return new Ui6MenuItem(label, icon, null, false, false, action);
    }

    /** A shortcut or a count at the right. */
    public Ui6MenuItem withHint(String text) {
        return new Ui6MenuItem(this.label, this.icon, text, this.danger, this.checked, this.action);
    }

    public Ui6MenuItem asDanger() {
        return new Ui6MenuItem(this.label, this.icon, this.hint, true, this.checked, this.action);
    }

    public Ui6MenuItem asChecked(boolean on) {
        return new Ui6MenuItem(this.label, this.icon, this.hint, this.danger, on, this.action);
    }
}
