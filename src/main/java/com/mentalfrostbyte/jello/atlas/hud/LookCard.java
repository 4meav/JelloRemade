package com.mentalfrostbyte.jello.atlas.hud;

import com.mentalfrostbyte.jello.atlas.hud.gfx.AtlasIcons;
import com.mentalfrostbyte.jello.atlas.hud.gfx.HudPainter;
import com.mentalfrostbyte.jello.gui.host.GLFW;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.W2Services;
import com.mentalfrostbyte.jello.module.impl.render.beacons.Beacons;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import net.minecraft.client.Minecraft;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.UUID;

/**
 * Beacons' look card in the new style: look at a marker for 300 ms for its coordinates and walking time, then Enter to
 * go there (or stop), Backspace or Delete to hide its beacon.
 */
final class LookCard {
    static final LookCard INSTANCE = new LookCard();
    private static final long LOOK_MS = 300L;
    private static final long GRACE_MS = 250L;
    private static final long MESSAGE_MS = 2500L;
    private static final double WALK_PER_SECOND = 4.317;

    private @Nullable UUID lookedId;
    private long lookSince;
    private long lostSince;
    private long lastFrame;
    private float alpha;
    private @Nullable Waypoint card;
    private @Nullable Waypoint candidate;
    private @Nullable String message;
    private boolean messageError;
    private long messageUntil;

    private LookCard() {
    }

    /** Once a frame with the marker under the crosshair, or null. */
    void update(@Nullable Waypoint looked) {
        long now = System.currentTimeMillis();
        if (looked != null) {
            if (!looked.id().equals(this.lookedId)) {
                this.lookedId = looked.id();
                this.lookSince = now;
            }
            this.candidate = looked;
            this.lostSince = 0L;
        } else if (this.lookedId != null) {
            if (this.lostSince == 0L) {
                this.lostSince = now;
            } else if (now - this.lostSince > GRACE_MS) {
                this.lookedId = null;
                this.candidate = null;
            }
        }
        boolean open = this.candidate != null && now - this.lookSince >= LOOK_MS;
        if (open) {
            this.card = this.candidate;
        }
        float step = this.lastFrame == 0L ? 0.0F : Math.min(100L, now - this.lastFrame) / 140.0F;
        this.lastFrame = now;
        this.alpha = Math.max(0.0F, Math.min(1.0F, this.alpha + (open ? step : -step)));
        if (this.alpha <= 0.0F) {
            this.card = null;
        }
    }

    private static String goLabel(Waypoint waypoint) {
        if (W2Services.isActiveGoal(waypoint)) {
            return "Stop";
        }
        if (waypoint.type() == Waypoint.Type.DEATH) {
            return "Go back";
        }
        return W2Services.hasBaritone() ? "Go here" : "Guide me here";
    }

    void draw(HudPainter p, HudProjection projection, List<HudWaypoints.Marked> marked) {
        long now = System.currentTimeMillis();
        boolean notice = this.message != null && now < this.messageUntil;
        Ui6Font light = HudStyle.light();
        Ui6Font medium = HudStyle.medium();
        float cx = projection.width() / 2.0F;
        float cy = projection.height() / 2.0F;
        if (notice) {
            float width = light.width(this.message, 14) + 32;
            Ui6Canvas c = p.canvas();
            float y = projection.height() - 190;
            c.glass(cx - width / 2.0F, y, width, 30, 15, HudStyle.PILL);
            c.text(light, this.message, cx, y + 15 - light.lineHeight(14) / 2.0F, 14,
                    this.messageError ? 0xFFFF8A80 : HudStyle.WHITE, Ui6Canvas.Align.CENTER);
        }
        Waypoint waypoint = this.card;
        if (waypoint == null) {
            return;
        }
        double distance = -1.0;
        for (HudWaypoints.Marked m : marked) {
            if (m.waypoint().id().equals(waypoint.id())) {
                distance = m.distance();
            }
        }
        if (distance < 0.0) {
            // hidden or gone
            this.card = null;
            this.lookedId = null;
            this.candidate = null;
            this.alpha = 0.0F;
            return;
        }
        String go = goLabel(waypoint);
        String coordinates = "X " + waypoint.pos().getX() + "  "
                + (waypoint.yKnown() ? "Y " + waypoint.pos().getY() + "  " : "") + "Z " + waypoint.pos().getZ();
        int seconds = (int) Math.ceil(distance / WALK_PER_SECOND);
        String time = W2Services.formatDistance((int) Math.round(distance)) + "  ·  about "
                + (seconds < 90 ? seconds + " s" : Math.round(seconds / 60.0) + " min") + " on foot";
        float goWidth = 14 + light.width("Enter", 11) + 8 + medium.width(go, 13) + 14;
        float hideWidth = 14 + light.width("Backspace", 11) + 8 + medium.width("Hide", 13) + 14;
        float width = Math.max(Math.max(50 + medium.width(waypoint.name(), 18), light.width(time, 13) + 32),
                Math.max(goWidth + hideWidth + 40, light.width(coordinates, 13) + 32));
        float x = cx + 36;
        float y = cy - 62;

        p.push();
        p.opacity(this.alpha);
        p.translate((1.0F - this.alpha) * -8.0F, 0.0F);
        Ui6Canvas c = p.canvas();
        c.glass(x, y, width, 124, 16, HudStyle.PILL);
        c.circle(x + 16 + 10, y + 23, 10, waypoint.color() | 0xFF000000);
        AtlasIcons.draw(c, p.pixels(), AtlasIcons.of(waypoint), x + 26, y + 23, 11, HudStyle.WHITE);
        c.text(medium, waypoint.name(), x + 42, y + 23 - medium.lineHeight(18) / 2.0F, 18, HudStyle.WHITE);
        c.text(light, coordinates, x + 16, y + 40, 13, HudStyle.white(0.85F));
        c.text(light, time, x + 16, y + 58, 13, HudStyle.white(0.85F));
        button(c, x + 16, y + 84, goWidth, "Enter", go, HudStyle.BLUE);
        button(c, x + 24 + goWidth, y + 84, hideWidth, "Backspace", "Hide", HudStyle.white(0.16F));
        p.pop();
    }

    private static void button(Ui6Canvas c, float x, float y, float width, String key, String label, int fill) {
        Ui6Font light = HudStyle.light();
        Ui6Font medium = HudStyle.medium();
        c.roundRect(x, y, width, 28, 14, fill);
        c.text(light, key, x + 14, y + 14 - light.lineHeight(11) / 2.0F, 11, HudStyle.white(0.75F));
        c.text(medium, label, x + 14 + light.width(key, 11) + 8, y + 14 - medium.lineHeight(13) / 2.0F, 13, HudStyle.WHITE);
    }

    /** True when the key was the card's: the caller then keeps it from the game. */
    boolean key(int key) {
        Waypoint waypoint = this.card;
        Beacons beacons = HudWaypoints.beacons();
        if (waypoint == null || beacons == null || this.alpha < 0.6F || Minecraft.getInstance().gui.screen() != null) {
            return false;
        }
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
            boolean wasGoal = W2Services.isActiveGoal(waypoint);
            String failure = W2Services.gotoOrStop(waypoint);
            this.messageError = failure != null;
            this.message = failure != null ? failure
                    : wasGoal ? "Stopped"
                    : W2Services.hasBaritone() ? "Going to " + waypoint.name() : "Follow the arrow to " + waypoint.name();
            this.messageUntil = System.currentTimeMillis() + MESSAGE_MS;
            return true;
        }
        if (key == GLFW.GLFW_KEY_BACKSPACE || key == GLFW.GLFW_KEY_DELETE) {
            beacons.hideBeam(waypoint);
            this.card = null;
            this.lookedId = null;
            this.candidate = null;
            this.alpha = 0.0F;
            return true;
        }
        return false;
    }
}
