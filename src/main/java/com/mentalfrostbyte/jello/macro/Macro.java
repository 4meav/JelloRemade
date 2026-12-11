package com.mentalfrostbyte.jello.macro;

import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * A named macro: a key (a Minecraft key name such as {@code key.keyboard.g}, or null when unbound) and the lines it
 * runs in order. Lines are validated with {@link MacroStep#parse} before they are added.
 */
public final class Macro {
    private final String name;
    private @Nullable String key;
    private final List<MacroStep> steps = new ArrayList<>();

    Macro(String name, @Nullable String key) {
        this.name = name;
        this.key = key;
    }

    public String name() {
        return this.name;
    }

    public @Nullable String key() {
        return this.key;
    }

    void setKey(@Nullable String key) {
        this.key = key;
    }

    public List<MacroStep> steps() {
        return Collections.unmodifiableList(this.steps);
    }

    void add(MacroStep step) {
        this.steps.add(step);
    }

    MacroStep removeAt(int index) {
        return this.steps.remove(index);
    }
}
