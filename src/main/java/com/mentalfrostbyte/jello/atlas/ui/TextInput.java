package com.mentalfrostbyte.jello.atlas.ui;

import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Icon;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6TextField;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6TextModel;
import org.jspecify.annotations.Nullable;

import java.util.function.Supplier;

/** A one-line field of the Atlas: the UI 6 kit's text field, with its id and text kept here. */
public final class TextInput {
    final Ui6TextModel model = new Ui6TextModel();
    private final String id;
    /** Looked up each time the field is drawn, so a translated hint follows a change of language. */
    private final Supplier<String> placeholder;
    private final @Nullable Ui6Icon icon;

    public TextInput(String id, Supplier<String> placeholder, int limit, @Nullable Ui6Icon icon) {
        this.id = id;
        this.placeholder = placeholder;
        this.icon = icon;
        this.model.maxLength(limit);
    }

    /** A field whose hint is the same in every language ("", numbers). */
    public TextInput(String id, String placeholder, int limit, @Nullable Ui6Icon icon) {
        this(id, () -> placeholder, limit, icon);
    }

    Object id() {
        return this.id;
    }

    public String text() {
        return this.model.text();
    }

    public void set(String value) {
        this.model.setText(value);
    }

    /** Draws the field; {@link #submitted} then says whether Enter was pressed in it. */
    public void draw(Paint p, Ui6Context ui, float x, float y, float w, float h) {
        p.kit(ui, () -> Ui6TextField.draw(ui, this.id, this.model, x, y, w, h, this.placeholder.get(), this.icon));
    }

    boolean submitted() {
        return this.model.submitted();
    }
}
