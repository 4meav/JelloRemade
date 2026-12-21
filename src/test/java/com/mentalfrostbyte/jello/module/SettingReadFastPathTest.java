package com.mentalfrostbyte.jello.module;

import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ColorSetting;
import com.mentalfrostbyte.jello.module.settings.impl.InputSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The typed fast paths of the by-name setting getters give what the old parse-the-text path gave. */
class SettingReadFastPathTest {
    static final class Probe extends Module {
        Probe() {
            super(ModuleCategory.MISC, "Probe", "Probe");
        }
    }

    private static float oldFloat(Object value) {
        try {
            return Float.parseFloat(String.valueOf(value));
        } catch (NumberFormatException exception) {
            return -1.0F;
        }
    }

    private static int oldInt(Object value) {
        try {
            return Integer.parseInt(String.valueOf(value));
        } catch (NumberFormatException exception) {
            return -1;
        }
    }

    @Test
    void numberSettingsReadAsBefore() {
        Probe module = new Probe();
        NumberSetting<Float> number = new NumberSetting<>("N", "N", 4.2F, -100F, 100F, 0.01F);
        module.registerSetting(number);
        Random random = new Random(42);
        float[] fixed = {0F, -0F, 1F, -1F, 0.1F, 4.2F, 3.4028235E38F, 1.4E-45F, Float.MIN_NORMAL, Float.POSITIVE_INFINITY,
                Float.NEGATIVE_INFINITY, Float.NaN, 16777217F, 123456.79F};
        for (int i = 0; i < fixed.length + 20000; i++) {
            float value = i < fixed.length ? fixed[i] : Float.intBitsToFloat(random.nextInt());
            number.currentValue = value;
            assertEquals(Float.floatToIntBits(oldFloat(value)), Float.floatToIntBits(module.getNumberValueBySettingName("N")), "value " + value);
            assertEquals(oldInt(value), module.parseSettingValueToIntBySettingName("N"), "int of " + value);
        }
    }

    @Test
    void colorAndIntegerSettingsReadAsBefore() {
        Probe module = new Probe();
        ColorSetting color = new ColorSetting("C", "C", 0xFF336699);
        module.registerSetting(color);
        Random random = new Random(7);
        int[] fixed = {0, 1, -1, Integer.MIN_VALUE, Integer.MAX_VALUE, 0xFF336699, 16777217, 16777219};
        for (int i = 0; i < fixed.length + 20000; i++) {
            int value = i < fixed.length ? fixed[i] : random.nextInt();
            color.currentValue = value;
            Object current = color.getCurrentValue();
            assertEquals(oldInt(current), module.parseSettingValueToIntBySettingName("C"));
            assertEquals(Float.floatToIntBits(oldFloat(current)), Float.floatToIntBits(module.getNumberValueBySettingName("C")));
        }
    }

    @Test
    void otherSettingsReadAsBefore() {
        Probe module = new Probe();
        BooleanSetting toggle = new BooleanSetting("B", "B", true);
        ModeSetting mode = new ModeSetting("M", "M", 0, "Single", "Switch");
        InputSetting text = new InputSetting("T", "T", "12");
        module.registerSetting(toggle);
        module.registerSetting(mode);
        module.registerSetting(text);

        assertTrue(module.getBooleanValueFromSettingName("B"));
        toggle.currentValue = false;
        assertFalse(module.getBooleanValueFromSettingName("B"));
        assertFalse(module.getBooleanValueFromSettingName("M"));
        assertFalse(module.getBooleanValueFromSettingName("missing"));

        assertEquals(-1, module.parseSettingValueToIntBySettingName("M"));
        assertEquals(-1.0F, module.getNumberValueBySettingName("M"));
        assertEquals(-1, module.parseSettingValueToIntBySettingName("B"));
        assertEquals(12, module.parseSettingValueToIntBySettingName("T"));
        assertEquals(12.0F, module.getNumberValueBySettingName("T"));
        assertEquals(-1, module.parseSettingValueToIntBySettingName("missing"));
        assertEquals(-1.0F, module.getNumberValueBySettingName("missing"));
    }
}
