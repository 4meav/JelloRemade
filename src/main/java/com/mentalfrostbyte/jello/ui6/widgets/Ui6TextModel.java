package com.mentalfrostbyte.jello.ui6.widgets;

import org.jspecify.annotations.Nullable;

import java.util.function.Predicate;

/** What a text field holds between frames: the text, the caret and the selection. Keep one per field. */
public final class Ui6TextModel {
    String text = "";
    int caret;
    /** The other end of the selection; equal to {@link #caret} when nothing is selected. */
    int anchor;
    float scroll;
    long lastEdit;
    boolean submitted;
    private int maxLength = 256;
    private @Nullable Predicate<String> accepts;
    @Nullable String keyHint;

    public Ui6TextModel() {
    }

    public Ui6TextModel(String text) {
        this.setText(text);
    }

    public String text() {
        return this.text;
    }

    public void setText(String newText) {
        this.text = newText.length() > this.maxLength ? newText.substring(0, this.maxLength) : newText;
        this.caret = this.text.length();
        this.anchor = this.caret;
    }

    public Ui6TextModel maxLength(int length) {
        this.maxLength = length;
        return this;
    }

    /** Refuses edits whose resulting text fails {@code filter} (a number box: {@code s -> s.matches("-?\\d*")}). */
    public Ui6TextModel accepts(Predicate<String> filter) {
        this.accepts = filter;
        return this;
    }

    /** A key cap shown at the right of the empty, unfocused field ("/"). */
    public Ui6TextModel keyHint(String key) {
        this.keyHint = key;
        return this;
    }

    /** True with the caret after the last character and nothing selected. */
    public boolean caretAtEnd() {
        return this.caret == this.text.length() && this.anchor == this.caret;
    }

    /** True on the frame Enter was pressed in the field. */
    public boolean submitted() {
        return this.submitted;
    }

    public void selectAll() {
        this.anchor = 0;
        this.caret = this.text.length();
    }

    public String selectedText() {
        return this.text.substring(Math.min(this.caret, this.anchor), Math.max(this.caret, this.anchor));
    }

    /** Replaces the selection (or inserts at the caret); refused whole when the filter says no. */
    void insert(String part) {
        int from = Math.min(this.caret, this.anchor);
        int to = Math.max(this.caret, this.anchor);
        String clean = part.replace("\r", "").replace('\n', ' ').replace('\t', ' ');
        int room = this.maxLength - (this.text.length() - (to - from));
        if (clean.length() > room) {
            clean = clean.substring(0, Math.max(0, room));
        }

        String next = this.text.substring(0, from) + clean + this.text.substring(to);
        if (this.accepts == null || this.accepts.test(next)) {
            this.text = next;
            this.caret = from + clean.length();
            this.anchor = this.caret;
        }
    }

    /** The position one character (or word) before or after {@code at}. */
    int step(int at, boolean forward, boolean word) {
        int i = at;
        if (word) {
            if (forward) {
                while (i < this.text.length() && this.text.charAt(i) != ' ') {
                    i++;
                }

                while (i < this.text.length() && this.text.charAt(i) == ' ') {
                    i++;
                }
            } else {
                while (i > 0 && this.text.charAt(i - 1) == ' ') {
                    i--;
                }

                while (i > 0 && this.text.charAt(i - 1) != ' ') {
                    i--;
                }
            }

            return i;
        }

        if (forward) {
            return i >= this.text.length() ? i : this.text.offsetByCodePoints(i, 1);
        }

        return i <= 0 ? 0 : this.text.offsetByCodePoints(i, -1);
    }
}
