package com.mentalfrostbyte.jello.module.impl.render;

import com.mentalfrostbyte.jello.event.impl.game.EventReplaceText;
import com.mentalfrostbyte.jello.event.impl.game.network.EventGetLocationSkin;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.InputSetting;
import team.sdhq.eventBus.annotations.EventTarget;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.regex.Pattern;

/**
 * Port of upstream render.Streaming, unchanged apart from quoting the server name (upstream used it as a regex).
 * Needs lane A: EventReplaceText from the font renderer, EventGetLocationSkin from the skin lookup (cancel = default skin).
 */
// @InDevelopment until lane A fires EventReplaceText and EventGetLocationSkin.
@InDevelopment
public class Streaming extends Module {
    public Streaming() {
        super(ModuleCategory.RENDER, "Streaming", "Useful module when recording or streaming");
        this.registerSetting(new BooleanSetting("Hide skins", "Spoof all players skin", true));
        this.registerSetting(new BooleanSetting("Hide server name", "Spoof server name", false));
        this.registerSetting(new InputSetting("Server name", "The server name that you need to hide", "servernamehere"));
        this.registerSetting(new BooleanSetting("Hide date", "Hide date on scoreboard", false));
    }

    @EventTarget
    public void onTextReplace(EventReplaceText event) {
        if (event.getText() == null) {
            return;
        }

        if (this.getBooleanValueFromSettingName("Hide date")) {
            String todayFull = LocalDate.now().format(DateTimeFormatter.ofPattern("MM/dd/yyyy"));
            String todayShort = LocalDate.now().format(DateTimeFormatter.ofPattern("MM/dd/yy"));
            event.setText(event.getText().replaceAll(Pattern.quote(todayFull) + "|" + Pattern.quote(todayShort), "HIDDEN"));
        }

        String serverName = this.getStringSettingValueByName("Server name");
        if (this.getBooleanValueFromSettingName("Hide server name") && serverName.length() > 1) {
            event.setText(event.getText().replaceAll("(?i)" + Pattern.quote(serverName), "sigmaclient"));
        }
    }

    @EventTarget
    public void onGetLocationSkin(EventGetLocationSkin event) {
        if (this.getBooleanValueFromSettingName("Hide skins")) {
            event.cancelled = true;
        }
    }
}
