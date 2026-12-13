package com.mentalfrostbyte.jello.gui.impl.jello.ingame.clickgui.panels;

import com.mentalfrostbyte.jello.gui.base.elements.impl.Slider;
import com.mentalfrostbyte.jello.gui.base.elements.impl.button.types.SliderButton;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A number setting's ClickGUI slider writes only while the user drags it: opening and laying out the panel never
 * changes the value. (The widgets need fonts, so a GL context; this drives the same code they run every frame.)
 */
class SettingSliderTest {
    /** As SettingPanel builds a number slider: 126 wide, 24 high, and the knob is as wide as the slider is high. */
    private static final int SLIDER_W = 126;
    private static final int KNOB_W = 24;

    /** KillAura's Range. */
    private static NumberSetting<Float> range() {
        return new NumberSetting<>("Range", "Range value", 4.0F, 2.8F, 8.0F, 0.01F);
    }

    /** The slider's percent when the panel opens on the setting's value (Slider.method13140 from SettingPanel). */
    private static float opened(NumberSetting<Float> setting) {
        return Slider.method13134(setting.getMin(), setting.getMax(), setting.getCurrentValue());
    }

    /**
     * One frame of the slider as SettingPanel wires it: SliderButton's value after the frame, and when it changed, the
     * slider's handler (SettingPanel's onPress), which writes the setting.
     */
    private static float frame(NumberSetting<Float> setting, float percent, int knobX, boolean dragging) {
        float next = SliderButton.valueAfterFrame(percent, knobX, SLIDER_W, KNOB_W, dragging);
        if (next != percent) {
            float value = SettingPanel.sliderValue(setting, next);
            if (value != setting.getCurrentValue()) {
                setting.setCurrentValue(value);
            }
        }
        return next;
    }

    @Test
    void openingThePanelKeepsRangeAtFour() {
        NumberSetting<Float> range = range();
        List<Object> written = new ArrayList<>();
        range.addObserver(changed -> written.add(changed.getCurrentValue()));
        float percent = opened(range);
        int knobX = Slider.knobX(percent, SLIDER_W, KNOB_W);
        for (int i = 0; i < 120; i++) {
            percent = frame(range, percent, knobX, false);
        }
        assertEquals(4.0F, range.getCurrentValue());
        assertTrue(written.isEmpty(), "layout wrote " + written);
        // The whole-pixel knob stands for 4.02: what reading it back every frame used to write.
        assertEquals(4.02F, SettingPanel.sliderValue(range, Slider.knobPercent(knobX, SLIDER_W, KNOB_W)));
    }

    @Test
    void everyStepSurvivesLayout() {
        NumberSetting<Float> range = range();
        for (int hundredths = 280; hundredths <= 800; hundredths++) {
            float value = hundredths / 100.0F;
            range.setCurrentValue(value);
            float percent = opened(range);
            int knobX = Slider.knobX(percent, SLIDER_W, KNOB_W);
            for (int i = 0; i < 3; i++) {
                percent = frame(range, percent, knobX, false);
            }
            assertEquals(value, range.getCurrentValue(), "Range " + value);
        }
    }

    @Test
    void draggingStillWritesWhereTheKnobIs() {
        NumberSetting<Float> range = range();
        float percent = opened(range);
        percent = frame(range, percent, 0, true);
        assertEquals(2.8F, range.getCurrentValue());
        percent = frame(range, percent, SLIDER_W - KNOB_W, true);
        assertEquals(8.0F, range.getCurrentValue());
        percent = frame(range, percent, (SLIDER_W - KNOB_W) / 2, true);
        assertEquals(5.4F, range.getCurrentValue());
        // Released: the next frames leave the dragged value alone.
        int knobX = Slider.knobX(percent, SLIDER_W, KNOB_W);
        for (int i = 0; i < 10; i++) {
            percent = frame(range, percent, knobX, false);
        }
        assertEquals(5.4F, range.getCurrentValue());
    }
}
