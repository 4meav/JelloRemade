package com.mentalfrostbyte.jello.module.settings.impl;

import com.google.gson.JsonObject;
import com.mentalfrostbyte.jello.module.settings.Setting;
import com.mentalfrostbyte.jello.module.settings.SettingType;

import java.util.ArrayList;
import java.util.List;

/**
 * The F3 Customizer's lines: which show, in what order, in what colour and on which side. Saved as
 * {@code "value": ["fps;true;ffffffff;false", ...]}. Unknown ids are dropped on load and missing ones appended.
 */
public class DebugLinesSetting extends Setting<List<String>> {
    /** The colours a line's swatch cycles through. */
    public static final int[] COLORS = {0xFFFFFFFF, 0xFF7FE3FF, 0xFF9BE88A, 0xFFFFD866, 0xFFC9B6FF, 0xFFFF6B63,
            0xFFFFB454, 0xFF7FB2FF, 0xFFC8C8C8};

    public record Line(String id, boolean on, int color, boolean right) {
        public Line toggled() {
            return new Line(this.id, !this.on, this.color, this.right);
        }

        public Line swapped() {
            return new Line(this.id, this.on, this.color, !this.right);
        }

        public Line recoloured() {
            for (int i = 0; i < COLORS.length; i++) {
                if (COLORS[i] == this.color) {
                    return new Line(this.id, this.on, COLORS[(i + 1) % COLORS.length], this.right);
                }
            }
            return new Line(this.id, this.on, COLORS[0], this.right);
        }

        private String save() {
            return this.id + ";" + this.on + ";" + Integer.toHexString(this.color) + ";" + this.right;
        }
    }

    /** A line's default and its name in the list. */
    public record Def(String id, String label, boolean on, int color, boolean right) {
        private Line line() {
            return new Line(this.id, this.on, this.color, this.right);
        }
    }

    private final List<Def> defs;

    public DebugLinesSetting(String name, String description, Def... defs) {
        super(name, description, SettingType.DEBUG_LINES, encode(List.of(defs).stream().map(Def::line).toList()));
        this.defs = List.of(defs);
        this.currentValue = new ArrayList<>(this.defaultValue);
    }

    public String label(String id) {
        for (Def def : this.defs) {
            if (def.id().equals(id)) {
                return def.label();
            }
        }
        return id;
    }

    /** The lines in the user's order. */
    public List<Line> lines() {
        List<Line> lines = new ArrayList<>(this.defs.size());
        List<String> seen = new ArrayList<>(this.defs.size());
        for (String saved : this.currentValue) {
            Line line = decode(saved);
            if (line != null && !seen.contains(line.id()) && this.defs.stream().anyMatch(d -> d.id().equals(line.id()))) {
                lines.add(line);
                seen.add(line.id());
            }
        }
        for (Def def : this.defs) {
            if (!seen.contains(def.id())) {
                lines.add(def.line());
            }
        }
        return lines;
    }

    public void setLines(List<Line> lines) {
        this.setCurrentValue(encode(lines));
    }

    private static List<String> encode(List<Line> lines) {
        List<String> out = new ArrayList<>(lines.size());
        for (Line line : lines) {
            out.add(line.save());
        }
        return out;
    }

    private static Line decode(String saved) {
        String[] parts = saved.split(";");
        if (parts.length != 4) {
            return null;
        }
        try {
            return new Line(parts[0], Boolean.parseBoolean(parts[1]), Integer.parseUnsignedInt(parts[2], 16),
                    Boolean.parseBoolean(parts[3]));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    @Override
    public JsonObject buildUpSettingData(JsonObject jsonObject) {
        jsonObject.addProperty("name", this.getName());
        jsonObject.add("value", toJsonArray(this.currentValue));
        return jsonObject;
    }

    @Override
    public JsonObject loadCurrentValueFromJSONObject(JsonObject jsonObject) {
        List<String> values = getStringList(jsonObject, "value");
        if (values != null) {
            this.currentValue = values;
        }
        return jsonObject;
    }

    @Override
    public void resetToDefault() {
        this.currentValue = new ArrayList<>(this.defaultValue);
    }
}
