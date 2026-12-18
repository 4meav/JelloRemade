package com.mentalfrostbyte.jello.network.ui;

import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.mainmenu.MainMenuButton;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.network.NetModels.Friend;
import com.mentalfrostbyte.jello.network.NetModels.State;
import com.mentalfrostbyte.jello.network.NetworkClient;
import com.mentalfrostbyte.jello.ui6.Ui6Tokens;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;
import com.mentalfrostbyte.jello.util.client.render.Resources;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.client.render.theme.ColorHelper;
import org.newdawn.slick.opengl.Texture;

/**
 * The main menu's seventh round button (board "Button states"): the same texture size, lift, glow and label as the six,
 * with what Orbit has to say drawn on top: a count of unread messages, friend requests and party invites, the presence
 * dot, the accent dot before joining and an arc while signing in.
 */
public class OrbitMenuButton extends MainMenuButton {
    private static final Texture ICON = Resources.loadTexture("com/mentalfrostbyte/gui/resources/jello/icons/orbit.png");
    /** The circle in the 128 px texture is 96 px across. */
    private static final float CIRCLE = 48.0F / 128.0F;

    /** What the button shows. */
    public enum Look {
        /** Not joined: an accent dot; opens the hub on its Join step. */
        NOT_JOINED,
        SIGNING_IN,
        /** Joined, but the service cannot be reached: a grey dot and the icon faded. */
        OFFLINE,
        ONLINE,
        /** Started without a Microsoft account: faded, no dot. */
        NO_ACCOUNT
    }

    public OrbitMenuButton(CustomGuiScreen parent, int x, int y) {
        super(parent, "Orbit", x, y, 128, 128, ICON,
                new ColorHelper(ClientColors.LIGHT_GREYISH_BLUE.getColor(), ClientColors.DEEP_TEAL.getColor()));
    }

    public static Look look(NetworkClient client) {
        if (!client.signInPossible() && !client.joined()) {
            return Look.NO_ACCOUNT;
        }

        if (!client.joined()) {
            return Look.NOT_JOINED;
        }

        return switch (client.status()) {
            case ONLINE -> Look.ONLINE;
            case OFFLINE -> Look.OFFLINE;
            case OFF -> client.signInPossible() ? Look.SIGNING_IN : Look.NO_ACCOUNT;
            case CONNECTING -> Look.SIGNING_IN;
        };
    }

    /** Unread messages and friend requests, then party invites: one count for all of them. */
    public static int news(NetworkClient client) {
        int unread = 0;
        for (Friend friend : client.friends()) {
            unread += friend.unread();
        }

        return unread + client.incoming().size() + client.invites().size();
    }

    /** Friends who are online or in a game. */
    public static int inOrbit(NetworkClient client) {
        int count = 0;
        for (Friend friend : client.friends()) {
            if (friend.presence().state() != State.OFFLINE) {
                count++;
            }
        }

        return count;
    }

    @Override
    protected String label() {
        NetworkClient client = NetworkClient.get();
        return switch (look(client)) {
            case NO_ACCOUNT -> JelloText.t("orbit.menu.noAccount", "Needs a Microsoft account");
            case NOT_JOINED -> JelloText.t("orbit.menu.join", "Join Orbit");
            case SIGNING_IN -> JelloText.t("orbit.menu.signingIn", "Signing in...");
            case OFFLINE -> JelloText.t("orbit.menu.offline", "Offline · retrying");
            case ONLINE -> {
                int news = news(client);
                int friends = inOrbit(client);
                yield !client.invites().isEmpty() ? JelloText.t("orbit.menu.partyInvite", "Orbit · party invite")
                        : news > 0 ? JelloText.t("orbit.menu.news", "Orbit · {0} new", news)
                        : friends > 0 ? JelloText.t("orbit.menu.inOrbit", "{0} in orbit", friends) : "Orbit";
            }
        };
    }

    @Override
    protected float iconAlpha() {
        return switch (look(NetworkClient.get())) {
            case SIGNING_IN, OFFLINE, NO_ACCOUNT -> 0.55F;
            default -> 1.0F;
        };
    }

    @Override
    protected void drawOver(float x, float y, float w, float h, float partialTicks) {
        float cx = x + w / 2.0F;
        float cy = y + h / 2.0F;
        float r = w * CIRCLE;
        float s = w / 128.0F;
        NetworkClient client = NetworkClient.get();
        Look look = look(client);
        int news = look == Look.ONLINE ? news(client) : 0;
        float alpha = Math.max(0.0F, Math.min(1.0F, partialTicks));
        GuiUx.draw(c -> {
            c.push();
            c.opacity(alpha);
            float edge = r * 0.7071F;
            switch (look) {
                case NOT_JOINED -> dot(c, cx + edge, cy - edge, 4.5F * s, GuiUx.accent());
                case SIGNING_IN -> {
                    float start = (System.currentTimeMillis() % 1200L) / 1200.0F * 360.0F;
                    c.arc(cx, cy, r + 4.0F * s, 3.0F * s, start, 80.0F, GuiUx.accent());
                }
                case OFFLINE -> dot(c, cx + edge, cy + edge, 4.5F * s, 0xFF9AA0A6);
                case ONLINE -> dot(c, cx + edge, cy + edge, 4.5F * s, Ui6Tokens.color("success"));
                case NO_ACCOUNT -> {
                }
            }

            if (news > 0) {
                badge(c, cx + edge, cy - edge, s, news > 99 ? "99+" : String.valueOf(news));
            }

            c.pop();
        });
    }

    /** A status dot with a white rim. */
    private static void dot(Ui6Canvas c, float cx, float cy, float radius, int color) {
        c.circle(cx, cy, radius + radius / 3.0F, 0xFFFFFFFF);
        c.circle(cx, cy, radius, color);
    }

    /** The count: an accent circle in Jello 6, a small square in Jello 5, with a white rim. */
    private static void badge(Ui6Canvas c, float cx, float cy, float s, String count) {
        Ui6Font font = Ui6Font.get("bodyMedium");
        float size = 10.5F * s;
        float side = 17.0F * s;
        float w = Math.max(side, c.textWidth(font, count, size) + 9.0F * s);
        float rim = 1.5F * s;
        float radius = GuiUx.six() ? side / 2.0F : 3.0F * s;
        c.roundRect(cx - w / 2.0F - rim, cy - side / 2.0F - rim, w + rim * 2.0F, side + rim * 2.0F, radius + rim, 0xFFFFFFFF);
        c.roundRect(cx - w / 2.0F, cy - side / 2.0F, w, side, radius, GuiUx.accent());
        c.text(font, count, cx, cy - c.lineHeight(font, size) / 2.0F, size, 0xFFFFFFFF, Ui6Canvas.Align.CENTER);
    }
}
