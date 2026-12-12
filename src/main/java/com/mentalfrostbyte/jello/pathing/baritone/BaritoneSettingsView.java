package com.mentalfrostbyte.jello.pathing.baritone;

import baritone.api.Settings;
import baritone.api.utils.SettingsUtil;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.pathing.PathingSettings;
import com.mentalfrostbyte.jello.pathing.impl.PathingConfig;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import org.jspecify.annotations.Nullable;

import java.awt.Color;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * C5 {@link PathingSettings} over {@code BaritoneAPI.getSettings()} (W1), for W2's Baritone Settings screen.
 * Values cross the boundary as plain Java types (colour as ARGB int, block/item lists as id strings), so the screen
 * never loads a {@code baritone.*} class.
 */
final class BaritoneSettingsView implements PathingSettings {
    private final Settings settings;
    private final PathingConfig config;
    private final List<Entry> entries = new ArrayList<>();
    /** Render settings Sigma turns off at runtime while its own path renderer is on, with the user's values. */
    private final Map<String, Boolean> renderOverride = new java.util.LinkedHashMap<>();
    private boolean renderOverrideActive;

    BaritoneSettingsView(Settings settings, PathingConfig config) {
        this.settings = settings;
        this.config = config;
        for (Settings.Setting<?> setting : settings.allSettings) {
            if (!setting.isJavaOnly()) {
                this.entries.add(new SettingEntry(setting));
            }
        }
    }

    @Override
    public List<Entry> all() {
        return List.copyOf(this.entries);
    }

    @Override
    public void save() {
        boolean wasActive = this.renderOverrideActive;
        this.setRenderOverride(false);
        try {
            SettingsUtil.save(this.settings);
        } finally {
            this.setRenderOverride(wasActive);
        }
    }

    @Override
    public void resetToSigmaDefaults() {
        boolean wasActive = this.renderOverrideActive;
        this.setRenderOverride(false);
        BaritoneDefaults.resetAll(this.settings);
        this.setRenderOverride(wasActive);
    }

    /** renderPath/renderGoal off while Sigma draws paths itself (07 §D.2 (6)); never saved that way. */
    void setRenderOverride(boolean active) {
        if (active == this.renderOverrideActive) {
            return;
        }
        if (active) {
            this.renderOverride.put("renderPath", this.settings.renderPath.value);
            this.renderOverride.put("renderGoal", this.settings.renderGoal.value);
            this.settings.renderPath.value = false;
            this.settings.renderGoal.value = false;
        } else {
            this.settings.renderPath.value = this.renderOverride.getOrDefault("renderPath", this.settings.renderPath.value);
            this.settings.renderGoal.value = this.renderOverride.getOrDefault("renderGoal", this.settings.renderGoal.value);
            this.renderOverride.clear();
        }
        this.renderOverrideActive = active;
    }

    /** True while {@code name} is hidden by the render override: the user's own value is in {@link #renderOverride}. */
    private boolean overridden(String name) {
        return this.renderOverrideActive && this.renderOverride.containsKey(name);
    }

    /**
     * After a typed Baritone command ran with the override on. Baritone's {@code set} saves at once, with the
     * override's {@code false} in place; adopt what the command changed as the user's value and save their values.
     */
    void afterCommand(String message) {
        if (!this.renderOverrideActive) {
            return;
        }
        String lower = message.toLowerCase();
        for (Map.Entry<String, Boolean> entry : this.renderOverride.entrySet()) {
            Settings.Setting<Boolean> setting = this.renderSetting(entry.getKey());
            if (setting.value) {
                entry.setValue(true); // set or reset to true: the user's value now
                setting.value = false;
            } else if (lower.contains(entry.getKey().toLowerCase())) {
                entry.setValue(false); // explicitly set to false
            }
        }
        this.save();
    }

    private Settings.Setting<Boolean> renderSetting(String name) {
        return name.equals("renderGoal") ? this.settings.renderGoal : this.settings.renderPath;
    }

    static Kind kindOf(Settings.Setting<?> setting) {
        Class<?> type = setting.getValueClass();
        if (type == Boolean.class) {
            return Kind.BOOLEAN;
        }
        if (type == Integer.class) {
            return Kind.INT;
        }
        if (type == Long.class) {
            return Kind.LONG;
        }
        if (type == Float.class) {
            return Kind.FLOAT;
        }
        if (type == Double.class) {
            return Kind.DOUBLE;
        }
        if (type == Color.class) {
            return Kind.COLOR;
        }
        if (List.class.isAssignableFrom(type)) {
            Type generic = setting.getType();
            if (generic instanceof ParameterizedType parameterized) {
                Type element = parameterized.getActualTypeArguments()[0];
                if (element == Block.class) {
                    return Kind.BLOCK_LIST;
                }
                if (element == Item.class) {
                    return Kind.ITEM_LIST;
                }
            }
        }
        return Kind.TEXT;
    }

    /** Topic groups (research 07 §C.3), by name; exact lists are tuned when W2's screen shows them. */
    static Group groupOf(String name) {
        String n = name.toLowerCase();
        if (n.startsWith("elytra")) {
            return Group.ELYTRA;
        }
        if (n.startsWith("build") || n.startsWith("schematic") || n.startsWith("mapart") || n.contains("layer")
                || n.startsWith("litematica") || n.startsWith("okignore") || n.startsWith("skipfailed")) {
            return Group.BUILDER;
        }
        if (n.startsWith("render") || n.startsWith("color") || n.startsWith("fadepath") || n.contains("linewidth")) {
            return Group.RENDER;
        }
        if (n.contains("chat") || n.contains("prefix") || n.startsWith("echo") || n.contains("notification")
                || n.contains("toast") || n.startsWith("verbose") || n.contains("censor") || n.contains("messagetag")
                || n.startsWith("shortbaritoneprefix")) {
            return Group.CHAT;
        }
        if (n.contains("mine") || n.contains("mining") || n.contains("ore") && !n.contains("ignore") || n.contains("silk")
                || n.contains("itemsaver") || n.startsWith("legit")) {
            return Group.MINING;
        }
        if (n.startsWith("explore") || n.startsWith("farm") || n.startsWith("follow") || n.startsWith("replant")) {
            return Group.AUTOMATION;
        }
        if (n.contains("cache") || n.contains("waypoint") || n.startsWith("prune") || n.contains("pack")) {
            return Group.CACHE;
        }
        if (n.contains("cost") || n.contains("timeout") || n.contains("heuristic") || n.contains("penalty")
                || n.contains("cutoff") || n.contains("avoidance") || n.contains("planahead") || n.contains("simplify")
                || n.startsWith("cancelon") || n.contains("backtrack") || n.contains("splice") || n.contains("slowpath")) {
            return Group.PATHFINDING;
        }
        return Group.MOVEMENT;
    }

    /** Curated slider ranges {min, max, step}; anything missing gets a text field (W2 decides). */
    private static final Map<String, double[]> RANGES = Map.ofEntries(
            Map.entry("maxFallHeightNoWater", new double[]{0, 32, 1}),
            Map.entry("maxFallHeightBucket", new double[]{0, 256, 1}),
            Map.entry("followRadius", new double[]{1, 32, 1}),
            Map.entry("pathCutoffFactor", new double[]{0, 1, 0.05}),
            Map.entry("costHeuristic", new double[]{1, 10, 0.1}),
            Map.entry("blockPlacementPenalty", new double[]{0, 100, 1}),
            Map.entry("blockBreakAdditionalPenalty", new double[]{0, 100, 1}),
            Map.entry("walkOnWaterOnePenalty", new double[]{0, 20, 0.5}),
            Map.entry("jumpPenalty", new double[]{0, 20, 0.5}),
            Map.entry("movementTimeoutTicks", new double[]{20, 400, 10}),
            Map.entry("primaryTimeoutMS", new double[]{100, 10000, 100}),
            Map.entry("failureTimeoutMS", new double[]{500, 30000, 500}),
            Map.entry("minYLevelWhileMining", new double[]{-64, 320, 1}),
            Map.entry("maxYLevelWhileMining", new double[]{-64, 320, 1}),
            Map.entry("pathRenderLineWidthPixels", new double[]{1, 10, 0.5})
    );

    private final class SettingEntry implements Entry {
        private final Settings.Setting<?> setting;
        private final Kind kind;
        private final Group group;

        SettingEntry(Settings.Setting<?> setting) {
            this.setting = setting;
            this.kind = kindOf(setting);
            this.group = groupOf(setting.getName());
        }

        @Override
        public String name() {
            return this.setting.getName();
        }

        @Override
        public Group group() {
            return this.group;
        }

        @Override
        public Kind kind() {
            return this.kind;
        }

        @Override
        public @Nullable String description() {
            return null; // P1: generated from Baritone's javadoc at build time (LGPL text, attributed)
        }

        /** Changed from Sigma's default (Baritone's, with Sigma's first-run table on top), not from Baritone's. */
        @Override
        public boolean isModified() {
            Object current = BaritoneSettingsView.this.renderOverride.containsKey(this.setting.getName())
                    ? BaritoneSettingsView.this.renderOverride.get(this.setting.getName()) : this.setting.value;
            return !Objects.equals(current, this.sigmaDefault());
        }

        /** Sigma's default for this setting: the first-run table's value if it has one, else Baritone's default. */
        private Object sigmaDefault() {
            String text = BaritoneDefaults.SIGMA_DEFAULTS.get(this.setting.getName());
            if (text == null) {
                return this.setting.defaultValue;
            }
            Class<?> type = this.setting.getValueClass();
            try {
                if (type == Boolean.class) {
                    return Boolean.parseBoolean(text);
                } else if (type == Integer.class) {
                    return Integer.parseInt(text);
                } else if (type == Long.class) {
                    return Long.parseLong(text);
                } else if (type == Float.class) {
                    return Float.parseFloat(text);
                } else if (type == Double.class) {
                    return Double.parseDouble(text);
                }
            } catch (NumberFormatException e) {
                Client.logger.warn("Bad Sigma default {}={}", this.setting.getName(), text);
            }
            return this.setting.defaultValue;
        }

        @Override
        public Object value() {
            // The settings screen shows the user's value, not the "Sigma draws the path" override.
            if (BaritoneSettingsView.this.overridden(this.setting.getName())) {
                return BaritoneSettingsView.this.renderOverride.get(this.setting.getName());
            }
            return this.export(this.setting.value);
        }

        @Override
        public Object defaultValue() {
            return this.export(this.sigmaDefault());
        }

        private Object export(Object raw) {
            return switch (this.kind) {
                case COLOR -> ((Color) raw).getRGB();
                case BLOCK_LIST -> ((List<?>) raw).stream().map(b -> BuiltInRegistries.BLOCK.getKey((Block) b).toString()).toList();
                case ITEM_LIST -> ((List<?>) raw).stream().map(i -> BuiltInRegistries.ITEM.getKey((Item) i).toString()).toList();
                case TEXT -> SettingsUtil.settingValueToString(this.setting);
                default -> raw;
            };
        }

        @Override
        @SuppressWarnings({"unchecked", "rawtypes"})
        public boolean set(Object value) {
            try {
                Object converted = switch (this.kind) {
                    case BOOLEAN -> (Boolean) value;
                    case INT -> ((Number) value).intValue();
                    case LONG -> ((Number) value).longValue();
                    case FLOAT -> ((Number) value).floatValue();
                    case DOUBLE -> ((Number) value).doubleValue();
                    case COLOR -> new Color(((Number) value).intValue(), true);
                    case BLOCK_LIST -> ((List<?>) value).stream().map(id -> BuiltInRegistries.BLOCK.getValue(Identifier.parse((String) id))).toList();
                    case ITEM_LIST -> ((List<?>) value).stream().map(id -> BuiltInRegistries.ITEM.getValue(Identifier.parse((String) id))).toList();
                    case TEXT -> null;
                };
                if (this.kind == Kind.TEXT) {
                    return this.setFromString((String) value);
                }
                if (BaritoneSettingsView.this.overridden(this.setting.getName())) {
                    // Stays hidden while Sigma draws the path; becomes live (and saved) when the override lifts.
                    BaritoneSettingsView.this.renderOverride.put(this.setting.getName(), (Boolean) converted);
                    return true;
                }
                double[] range = this.range();
                if (range != null && converted instanceof Number number
                        && (number.doubleValue() < range[0] || number.doubleValue() > range[1])) {
                    return false;
                }
                ((Settings.Setting) this.setting).value = converted;
                return true;
            } catch (ClassCastException | IllegalArgumentException e) {
                return false;
            }
        }

        @Override
        public boolean setFromString(String text) {
            try {
                SettingsUtil.parseAndApply(BaritoneSettingsView.this.settings, this.setting.getName().toLowerCase(), text);
                if (BaritoneSettingsView.this.overridden(this.setting.getName())) {
                    Settings.Setting<Boolean> live = BaritoneSettingsView.this.renderSetting(this.setting.getName());
                    BaritoneSettingsView.this.renderOverride.put(this.setting.getName(), live.value);
                    live.value = false;
                }
                return true;
            } catch (RuntimeException e) {
                Client.logger.debug("Baritone setting {} rejected '{}'", this.setting.getName(), text, e);
                return false;
            }
        }

        @Override
        public String valueAsString() {
            if (BaritoneSettingsView.this.overridden(this.setting.getName())) {
                return String.valueOf(BaritoneSettingsView.this.renderOverride.get(this.setting.getName()));
            }
            return SettingsUtil.settingValueToString(this.setting);
        }

        @Override
        @SuppressWarnings({"unchecked", "rawtypes"})
        public void reset() {
            if (BaritoneSettingsView.this.overridden(this.setting.getName())) {
                BaritoneSettingsView.this.renderOverride.put(this.setting.getName(), (Boolean) this.sigmaDefault());
            } else if (BaritoneDefaults.SIGMA_DEFAULTS.containsKey(this.setting.getName())) {
                ((Settings.Setting) this.setting).value = this.sigmaDefault();
            } else {
                this.setting.reset();
            }
        }

        @Override
        public double @Nullable [] range() {
            double[] range = RANGES.get(this.setting.getName());
            return range == null ? null : range.clone();
        }
    }
}
