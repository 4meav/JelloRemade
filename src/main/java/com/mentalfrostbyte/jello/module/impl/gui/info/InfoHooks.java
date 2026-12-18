package com.mentalfrostbyte.jello.module.impl.gui.info;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.module.impl.render.tweaks.ScoreboardTweaks;
import com.mentalfrostbyte.jello.module.impl.render.tweaks.TitlesTweaks;

/**
 * What {@code mixin.combat.HudRestyleMixin} asks before drawing vanilla's sidebar and title: whether the Scoreboard or
 * Titles module is on in its Jello style and draws them instead. A mixin holds no module; it asks here. Off (or another
 * client mode): false, so vanilla draws as usual. Render thread only.
 */
public final class InfoHooks {
    private InfoHooks() {
    }

    public static boolean restylesScoreboard() {
        Client client = Client.getInstance();
        ScoreboardTweaks module = client == null ? null : client.getModule(ScoreboardTweaks.class);
        return module != null && module.restyle().replacesVanilla();
    }

    public static boolean restylesTitles() {
        Client client = Client.getInstance();
        TitlesTweaks module = client == null ? null : client.getModule(TitlesTweaks.class);
        return module != null && module.restyle().replacesVanilla();
    }
}
