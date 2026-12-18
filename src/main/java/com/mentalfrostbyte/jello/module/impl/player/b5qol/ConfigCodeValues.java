package com.mentalfrostbyte.jello.module.impl.player.b5qol;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleWithModuleSettings;
import com.mentalfrostbyte.jello.module.settings.Setting;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanListSetting;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ColorSetting;
import com.mentalfrostbyte.jello.module.settings.impl.DebugLinesSetting;
import com.mentalfrostbyte.jello.module.settings.impl.KeybindSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.module.settings.impl.RegistryListSetting;
import com.mentalfrostbyte.jello.module.settings.impl.SpeedRampSetting;
import com.mentalfrostbyte.jello.module.settings.impl.SubOptionSetting2;
import com.mentalfrostbyte.jello.module.settings.impl.TextBoxSetting;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Module entries and setting values between a profile's saved config and a {@link ConfigCode}.
 * <p>Only these settings ever go in a code (an allow-list, so a new setting type stays out until it is added here):
 * on/off, numbers, modes, choices, colours, toggle lists, block, item and entity lists, speed ramps, the F3 lines and
 * groups of those, plus key settings when keybinds are included. Free text (names, messages, API keys, server lists,
 * friends) and buttons never do, in either direction.
 * <p>Going out, only values that differ from the setting's default are written. Coming in, every value is checked
 * against the live setting: its type, a number's range, a mode's options, an id's form. A value that fails is left out
 * and counted, and the setting keeps its default.
 */
public final class ConfigCodeValues {
    /** An F3 Customizer line as {@link DebugLinesSetting} saves it. */
    private static final Pattern LINE = Pattern.compile("[a-z0-9_]{1,32};(true|false);[0-9a-fA-F]{8};(true|false)");
    private static final Pattern ID = Pattern.compile("([a-z0-9_.-]{1,64}:)?[a-z0-9_./-]{1,128}");
    private static final float RAMP_LIMIT = 10_000.0F;

    private ConfigCodeValues() {
    }

    /** True for a setting a code may hold. Key settings only with {@code keybinds}. */
    public static boolean shareable(Setting<?> setting, boolean keybinds) {
        if (setting instanceof KeybindSetting) {
            return keybinds;
        }
        return setting instanceof SubOptionSetting2 || setting instanceof BooleanSetting || setting instanceof NumberSetting
                || setting instanceof ModeSetting || setting instanceof TextBoxSetting || setting instanceof ColorSetting
                || setting instanceof BooleanListSetting || setting instanceof DebugLinesSetting
                || setting instanceof RegistryListSetting || setting instanceof SpeedRampSetting;
    }

    // ---------------------------------------------------------------- out

    /**
     * The code entry for {@code module} from its saved profile entry, or null when it has none or is off with every
     * shared setting at its default.
     */
    public static ConfigCode.@Nullable ModuleState exportModule(Module module, @Nullable JsonObject entry, boolean keybinds) {
        if (entry == null) {
            return null;
        }
        boolean on = bool(entry.get("enabled"), false);
        Map<String, JsonElement> settings = exportSettings(module, array(entry.get("options")), keybinds);
        Map<String, Map<String, JsonElement>> modes = new LinkedHashMap<>();
        if (module instanceof ModuleWithModuleSettings withModes && withModes.moduleArray != null) {
            JsonElement subOptions = entry.get("sub-options");
            for (Module mode : withModes.moduleArray) {
                JsonArray saved = subOptions != null && subOptions.isJsonObject() ? array(subOptions.getAsJsonObject().get(mode.getName())) : null;
                Map<String, JsonElement> modeSettings = exportSettings(mode, saved, keybinds);
                if (!modeSettings.isEmpty()) {
                    modes.put(mode.getName(), modeSettings);
                }
            }
        }
        if (!on && settings.isEmpty() && modes.isEmpty()) {
            return null;
        }
        return new ConfigCode.ModuleState(on, settings, modes);
    }

    private static Map<String, JsonElement> exportSettings(Module module, @Nullable JsonArray saved, boolean keybinds) {
        Map<String, JsonObject> byName = new LinkedHashMap<>();
        if (saved != null) {
            for (JsonElement option : saved) {
                String name = option != null && option.isJsonObject() ? string(option.getAsJsonObject().get("name")) : null;
                Setting<?> setting = name != null ? module.getSettingForSavedName(name, saved) : null;
                if (setting != null && (name.equals(setting.getName()) || !byName.containsKey(setting.getName()))) {
                    byName.put(setting.getName(), option.getAsJsonObject());
                }
            }
        }
        Map<String, JsonElement> settings = new LinkedHashMap<>();
        for (Object value : module.settingMap.values()) {
            Setting<?> setting = (Setting<?>) value;
            JsonElement exported = exportValue(setting, byName.get(setting.getName()), keybinds);
            if (exported != null) {
                settings.put(setting.getName(), exported);
            }
        }
        return settings;
    }

    /** The code value for {@code setting} from its saved option ({@code {"name", "value", ...}}), or null at default. */
    public static @Nullable JsonElement exportValue(Setting<?> setting, @Nullable JsonObject option, boolean keybinds) {
        if (!shareable(setting, keybinds)) {
            return null;
        }
        JsonElement saved = option != null ? option.get("value") : null;
        if (setting instanceof SubOptionSetting2 group) {
            boolean on = bool(saved, group.defaultValue);
            JsonArray children = option != null ? array(option.get("children")) : null;
            if (children == null && option != null) {
                children = array(option.get(group.getName()));
            }
            JsonObject kids = new JsonObject();
            for (Setting<?> child : group.getSubSettings()) {
                JsonElement value = exportValue(child, named(children, child.getName()), keybinds);
                if (value != null) {
                    kids.add(child.getName(), value);
                }
            }
            if (on == group.defaultValue && kids.isEmpty()) {
                return null;
            }
            JsonObject out = new JsonObject();
            out.addProperty("on", on);
            if (!kids.isEmpty()) {
                out.add("children", kids);
            }
            return out;
        }
        if (setting instanceof BooleanSetting bool) {
            boolean value = bool(saved, bool.defaultValue);
            return value == bool.defaultValue ? null : new JsonPrimitive(value);
        }
        if (setting instanceof NumberSetting<?> number) {
            Float value = number(saved);
            if (value == null || !Float.isFinite(value)) {
                return null;
            }
            float clamped = Math.max(number.getMin(), Math.min(number.getMax(), value));
            return Float.compare(clamped, number.defaultValue) == 0 ? null : new JsonPrimitive(new BigDecimal(Float.toString(clamped)));
        }
        if (setting instanceof ModeSetting mode) {
            String value = string(saved);
            return value == null || !mode.getAvailableModes().contains(value) || value.equals(mode.defaultValue) ? null : new JsonPrimitive(value);
        }
        if (setting instanceof TextBoxSetting box) {
            Integer value = integer(saved);
            return value == null || value < 0 || value >= box.getOptions().length || value.equals(box.defaultValue) ? null : new JsonPrimitive(value);
        }
        if (setting instanceof ColorSetting color) {
            Integer rgb = integer(saved);
            int value = rgb != null ? rgb : color.defaultValue;
            boolean rainbow = option != null && bool(option.get("rainbow"), false);
            if (value == color.defaultValue && !rainbow) {
                return null;
            }
            if (!rainbow) {
                return new JsonPrimitive(value);
            }
            JsonObject out = new JsonObject();
            out.addProperty("rgb", value);
            out.addProperty("rainbow", true);
            return out;
        }
        if (setting instanceof BooleanListSetting list) {
            List<String> values = strings(saved);
            if (values == null) {
                return null;
            }
            List<String> picked = list.defaultValue.stream().filter(values::contains).toList();
            return new HashSet<>(picked).equals(new HashSet<>(list.defaultValue)) ? null : stringArray(picked);
        }
        if (setting instanceof DebugLinesSetting lines) {
            List<String> values = strings(saved);
            if (values == null || values.size() > 64 || !values.stream().allMatch(line -> LINE.matcher(line).matches())) {
                return null;
            }
            return values.equals(lines.defaultValue) ? null : stringArray(values);
        }
        if (setting instanceof RegistryListSetting<?> list) {
            List<String> values = strings(saved);
            if (values == null) {
                return null;
            }
            Set<String> ids = new LinkedHashSet<>();
            values.stream().filter(id -> ID.matcher(id).matches()).limit(ConfigCode.MAX_LIST).forEach(ids::add);
            return ids.equals(defaultIds(list)) ? null : stringArray(new ArrayList<>(ids));
        }
        if (setting instanceof SpeedRampSetting ramp) {
            float[] values = ramp(saved);
            SpeedRampSetting.SpeedRamp d = ramp.defaultValue;
            if (values == null || values[0] == d.startValue && values[1] == d.middleValue && values[2] == d.endValue && values[3] == d.maxValue) {
                return null;
            }
            JsonArray out = new JsonArray();
            for (float v : values) {
                out.add(new BigDecimal(Float.toString(v)));
            }
            return out;
        }
        if (setting instanceof KeybindSetting key) {
            String value = string(saved);
            return value == null || !ConfigCode.KEY.matcher(value).matches() || value.equals(key.defaultValue) ? null : new JsonPrimitive(value);
        }
        return null;
    }

    private static <T> Set<String> defaultIds(RegistryListSetting<T> list) {
        Set<String> ids = new LinkedHashSet<>();
        for (T entry : list.defaultValue) {
            Identifier id = list.getRegistry().getKey(entry);
            if (id != null) {
                ids.add(id.toString());
            }
        }
        return ids;
    }

    // ---------------------------------------------------------------- in

    /** A module's profile entry built from a code, and how many of its values were left out. */
    public record Imported(JsonObject entry, int applied, int leftOut) {
    }

    /**
     * The profile entry ({@code {"name", "enabled", "options", "sub-options"}}) for {@code state}. Settings the module
     * does not have, settings a code may not hold and values that fail their setting's checks are left out and
     * counted; key settings are skipped without counting when {@code keybinds} is false.
     */
    public static Imported importModule(Module module, ConfigCode.ModuleState state, boolean keybinds) {
        int[] counts = {0, 0}; // applied, left out
        JsonObject entry = new JsonObject();
        entry.addProperty("name", module.getName());
        entry.addProperty("enabled", state.on());
        entry.add("options", importSettings(module, state.settings(), keybinds, counts));
        if (!state.modes().isEmpty()) {
            JsonObject subOptions = new JsonObject();
            for (Map.Entry<String, Map<String, JsonElement>> mode : state.modes().entrySet()) {
                Module modeModule = mode(module, mode.getKey());
                if (modeModule == null) {
                    counts[1] += mode.getValue().size();
                    continue;
                }
                subOptions.add(modeModule.getName(), importSettings(modeModule, mode.getValue(), keybinds, counts));
            }
            if (!subOptions.isEmpty()) {
                entry.add("sub-options", subOptions);
            }
        }
        return new Imported(entry, counts[0], counts[1]);
    }

    private static @Nullable Module mode(Module module, String name) {
        if (module instanceof ModuleWithModuleSettings withModes && withModes.moduleArray != null) {
            for (Module mode : withModes.moduleArray) {
                if (mode.getName().equals(name)) {
                    return mode;
                }
            }
        }
        return null;
    }

    private static JsonArray importSettings(Module module, Map<String, JsonElement> values, boolean keybinds, int[] counts) {
        JsonArray options = new JsonArray();
        for (Map.Entry<String, JsonElement> value : values.entrySet()) {
            Setting<?> setting = (Setting<?>) module.settingMap.get(value.getKey());
            if (setting instanceof KeybindSetting && !keybinds) {
                continue;
            }
            JsonObject option = setting != null ? importValue(setting, value.getValue(), keybinds, counts) : null;
            if (option != null) {
                options.add(option);
                counts[0]++;
            } else {
                counts[1]++;
            }
        }
        return options;
    }

    /**
     * The saved option ({@code {"name", "value", ...}}) for a code value, or null when the setting may not be in a code
     * or the value fails its checks. A group's children that fail are left out and counted in {@code counts[1]}.
     */
    public static @Nullable JsonObject importValue(Setting<?> setting, JsonElement value, boolean keybinds, int[] counts) {
        if (!shareable(setting, keybinds)) {
            return null;
        }
        JsonObject option = new JsonObject();
        option.addProperty("name", setting.getName());
        if (setting instanceof SubOptionSetting2 group) {
            if (!value.isJsonObject()) {
                return null;
            }
            JsonObject object = value.getAsJsonObject();
            JsonElement on = object.get("on");
            if (on != null && !isBoolean(on)) {
                return null;
            }
            JsonArray children = new JsonArray();
            JsonElement kids = object.get("children");
            if (kids != null) {
                if (!kids.isJsonObject()) {
                    return null;
                }
                for (Map.Entry<String, JsonElement> kid : kids.getAsJsonObject().entrySet()) {
                    Setting<?> child = group.getSubSettings().stream().filter(s -> s.getName().equals(kid.getKey())).findFirst().orElse(null);
                    if (child instanceof KeybindSetting && !keybinds) {
                        continue;
                    }
                    JsonObject childOption = child != null ? importValue(child, kid.getValue(), keybinds, counts) : null;
                    if (childOption != null) {
                        children.add(childOption);
                    } else {
                        counts[1]++;
                    }
                }
            }
            option.addProperty("value", on != null ? on.getAsBoolean() : group.defaultValue);
            option.add("children", children);
            return option;
        }
        if (setting instanceof BooleanSetting) {
            if (!isBoolean(value)) {
                return null;
            }
            option.addProperty("value", value.getAsBoolean());
            return option;
        }
        if (setting instanceof NumberSetting<?> number) {
            Float f = number(value);
            float slack = Math.max(1.0E-4F, Math.abs(number.getMax() - number.getMin()) * 1.0E-5F);
            if (f == null || !Float.isFinite(f) || f < number.getMin() - slack || f > number.getMax() + slack) {
                return null;
            }
            option.addProperty("value", Math.max(number.getMin(), Math.min(number.getMax(), f)));
            return option;
        }
        if (setting instanceof ModeSetting mode) {
            String s = string(value);
            if (s == null || !mode.getAvailableModes().contains(s)) {
                return null;
            }
            option.addProperty("value", s);
            return option;
        }
        if (setting instanceof TextBoxSetting box) {
            Integer i = integer(value);
            if (i == null || i < 0 || i >= box.getOptions().length) {
                return null;
            }
            option.addProperty("value", i);
            return option;
        }
        if (setting instanceof ColorSetting) {
            JsonElement rgb = value;
            boolean rainbow = false;
            if (value.isJsonObject()) {
                JsonObject object = value.getAsJsonObject();
                rgb = object.get("rgb");
                JsonElement r = object.get("rainbow");
                if (r != null && !isBoolean(r)) {
                    return null;
                }
                rainbow = r != null && r.getAsBoolean();
            }
            Long argb = rgb != null ? longValue(rgb) : null;
            if (argb == null || argb < Integer.MIN_VALUE || argb > 0xFFFFFFFFL) {
                return null;
            }
            option.addProperty("value", (int) (long) argb);
            option.addProperty("rainbow", rainbow);
            return option;
        }
        if (setting instanceof BooleanListSetting list) {
            List<String> values = strings(value);
            if (values == null || values.size() > list.defaultValue.size() || !list.defaultValue.containsAll(values)
                    || new HashSet<>(values).size() != values.size()) {
                return null;
            }
            option.add("value", stringArray(values));
            return option;
        }
        if (setting instanceof DebugLinesSetting) {
            List<String> values = strings(value);
            if (values == null || values.size() > 64 || !values.stream().allMatch(line -> LINE.matcher(line).matches())) {
                return null;
            }
            option.add("value", stringArray(values));
            return option;
        }
        if (setting instanceof RegistryListSetting) {
            List<String> values = strings(value);
            if (values == null || values.size() > ConfigCode.MAX_LIST || !values.stream().allMatch(id -> ID.matcher(id).matches())) {
                return null;
            }
            option.add("value", stringArray(new ArrayList<>(new LinkedHashSet<>(values))));
            return option;
        }
        if (setting instanceof SpeedRampSetting) {
            float[] values = ramp(value);
            if (values == null || !value.isJsonArray() || value.getAsJsonArray().size() != 4) {
                return null;
            }
            JsonArray out = new JsonArray();
            for (float v : values) {
                out.add(v);
            }
            option.add("value", out);
            return option;
        }
        if (setting instanceof KeybindSetting) {
            String key = string(value);
            if (key == null || !ConfigCode.KEY.matcher(key).matches()) {
                return null;
            }
            option.addProperty("value", key);
            return option;
        }
        return null;
    }

    // ---------------------------------------------------------------- JSON helpers

    private static @Nullable JsonObject named(@Nullable JsonArray options, String name) {
        if (options == null) {
            return null;
        }
        for (JsonElement option : options) {
            if (option != null && option.isJsonObject() && name.equals(string(option.getAsJsonObject().get("name")))) {
                return option.getAsJsonObject();
            }
        }
        return null;
    }

    private static @Nullable JsonArray array(@Nullable JsonElement element) {
        return element != null && element.isJsonArray() ? element.getAsJsonArray() : null;
    }

    private static boolean isBoolean(JsonElement element) {
        return element.isJsonPrimitive() && element.getAsJsonPrimitive().isBoolean();
    }

    /** A boolean, or the strings "true"/"false" older configs wrote. */
    private static boolean bool(@Nullable JsonElement element, boolean fallback) {
        if (element == null || !element.isJsonPrimitive()) {
            return fallback;
        }
        JsonPrimitive primitive = element.getAsJsonPrimitive();
        if (primitive.isBoolean()) {
            return primitive.getAsBoolean();
        }
        if (primitive.isString() && (primitive.getAsString().equals("true") || primitive.getAsString().equals("false"))) {
            return Boolean.parseBoolean(primitive.getAsString());
        }
        return fallback;
    }

    private static @Nullable String string(@Nullable JsonElement element) {
        return element != null && element.isJsonPrimitive() && element.getAsJsonPrimitive().isString() ? element.getAsString() : null;
    }

    private static @Nullable Float number(@Nullable JsonElement element) {
        return element != null && element.isJsonPrimitive() && element.getAsJsonPrimitive().isNumber() ? element.getAsFloat() : null;
    }

    private static @Nullable Long longValue(JsonElement element) {
        if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isNumber()) {
            return null;
        }
        try {
            return element.getAsBigDecimal().longValueExact();
        } catch (ArithmeticException | NumberFormatException exception) {
            return null;
        }
    }

    private static @Nullable Integer integer(@Nullable JsonElement element) {
        Long value = element != null ? longValue(element) : null;
        return value != null && value >= Integer.MIN_VALUE && value <= Integer.MAX_VALUE ? (int) (long) value : null;
    }

    private static @Nullable List<String> strings(@Nullable JsonElement element) {
        if (element == null || !element.isJsonArray() || element.getAsJsonArray().size() > ConfigCode.MAX_LIST) {
            return null;
        }
        List<String> values = new ArrayList<>();
        for (JsonElement item : element.getAsJsonArray()) {
            String s = string(item);
            if (s == null) {
                return null;
            }
            values.add(s);
        }
        return values;
    }

    private static @Nullable float[] ramp(@Nullable JsonElement element) {
        if (element == null || !element.isJsonArray() || element.getAsJsonArray().size() < 4) {
            return null;
        }
        float[] values = new float[4];
        for (int i = 0; i < 4; i++) {
            Float f = number(element.getAsJsonArray().get(i));
            if (f == null || !Float.isFinite(f) || Math.abs(f) > RAMP_LIMIT) {
                return null;
            }
            values[i] = f;
        }
        return values;
    }

    private static JsonArray stringArray(List<String> values) {
        JsonArray array = new JsonArray();
        values.forEach(array::add);
        return array;
    }
}
