package com.mentalfrostbyte.jello.module.impl.render;

import com.mentalfrostbyte.jello.event.impl.game.EventReplaceText;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.InputSetting;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Port of upstream render.NameProtect. Upstream also rewrote score, player-list, boss bar and title packets; on
 * 26.3 all of that text reaches the screen through the font renderer, where lane A fires EventReplaceText, so the
 * packet rewrites are dropped. Upstream used the raw username as a regex; it is quoted here.
 */
// @InDevelopment until lane A fires EventReplaceText.
@InDevelopment
public class NameProtect extends Module {
    public NameProtect() {
        super(ModuleCategory.RENDER, "NameProtect", "Useful for recording/streaming");
        this.registerSetting(new InputSetting("Username", "The name which your username is replaced with", "Me"));
    }

    @EventTarget
    public void onReplaceText(EventReplaceText event) {
        String username = mc.getUser().getName();
        String text = event.getText();
        if (text != null && !username.isEmpty() && text.contains(username)) {
            event.setText(text.replaceAll(Pattern.quote(username),
                    Matcher.quoteReplacement(this.getStringSettingValueByName("Username"))));
        }
    }
}
