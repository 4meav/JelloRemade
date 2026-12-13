package com.mentalfrostbyte.jello.module.impl.gui.info;

import com.mentalfrostbyte.Client;

/**
 * What {@code mixin.combat.HudRestyleMixin} asks before drawing vanilla's sidebar and title: whether a restyle module
 * is on and draws them instead. A mixin holds no module; it asks here. Off (or another client mode): false, so vanilla
 * draws as usual. Render thread only.
 */
public final class InfoHooks {
    private InfoHooks() {
    }

    public static boolean restylesScoreboard() {
        Client client = Client.getInstance();
        ScoreboardRestyle module = client == null ? null : client.getModule(ScoreboardRestyle.class);
        return module != null && module.replacesVanilla();
    }

    public static boolean restylesTitles() {
        Client client = Client.getInstance();
        TitlesRestyle module = client == null ? null : client.getModule(TitlesRestyle.class);
        return module != null && module.replacesVanilla();
    }
}
