package com.mentalfrostbyte.jello.atlas.hud;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.compat.gl.SigmaFrame;
import com.mentalfrostbyte.jello.atlas.hud.gfx.AtlasIcons;
import com.mentalfrostbyte.jello.atlas.hud.gfx.HudPainter;
import com.mentalfrostbyte.jello.gui.host.GLFW;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.W2Services;
import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.hud.ModuleHudElement;
import com.mentalfrostbyte.jello.module.impl.render.beacons.Beacons;
import com.mentalfrostbyte.jello.ui6.Ui6Scale;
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
    private static final float HEIGHT = 124.0F;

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
    /** The card's HUD editor element, made once the Beacons module is there. */
    private @Nullable ModuleHudElement element;
    /** The last card's width, board pixels: the size of the editor's box. */
    private float width = 330.0F;
    /** Where the card goes this frame: left and top in board pixels, and the editor's size. */
    private final float[] spot = new float[3];

    private LookCard() {
    }

    /**
     * Works out where the card goes: right of the crosshair, clear of the 1.16 HUD around the edges, or where the HUD
     * editor put it. Keeps the editor's box up to date, so call it every frame Beacons is on.
     */
    void place(Beacons module) {
        if (this.element == null) {
            this.element = new ModuleHudElement(module, "atlas.look-card");
            HudRegistry.register(this.element);
        }
        Minecraft mc = Minecraft.getInstance();
        float unit = Ui6Scale.get() * HudPainter.boardScale();
        // the HUD editor works in Sigma units (window pixels)
        float toSigma = unit * Math.max(1, SigmaFrame.getWindowWidth()) / mc.getWindow().getWidth();
        float x = mc.getWindow().getWidth() / unit / 2.0F + 36.0F;
        float y = mc.getWindow().getHeight() / unit / 2.0F - 62.0F;
        this.element.track(Math.round(x * toSigma), Math.round(y * toSigma), Math.round(this.width * toSigma),
                Math.round(HEIGHT * toSigma));
        boolean moved = this.element.isMoved() || this.element.scale() != 1.0F;
        this.spot[0] = moved ? this.element.currentX() / toSigma : x;
        this.spot[1] = moved ? this.element.currentY() / toSigma : y;
        this.spot[2] = this.element.scale();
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
            return JelloText.t("atlas.look.stop", "Stop");
        }
        if (waypoint.type() == Waypoint.Type.DEATH) {
            return JelloText.t("atlas.look.goBack", "Go back");
        }
        return W2Services.hasBaritone() ? JelloText.t("atlas.look.goHere", "Go here") : JelloText.t("atlas.look.guideHere", "Guide me here");
    }

    void draw(HudPainter p, HudProjection projection, List<HudWaypoints.Marked> marked) {
        long now = System.currentTimeMillis();
        boolean notice = this.message != null && now < this.messageUntil;
        Ui6Font light = HudStyle.light();
        Ui6Font medium = HudStyle.medium();
        float cx = projection.width() / 2.0F;
        float cy = projection.height() / 2.0F;
        if (notice) {
            float size = HudStyle.body();
            float width = light.width(this.message, size) + 32;
            Ui6Canvas c = p.canvas();
            // above the vanilla hotbar, hearts and armour, which follow the GUI scale (this HUD does not)
            float vanilla = 72.0F * Ui6Scale.guiScale() / (Ui6Scale.get() * HudPainter.boardScale());
            float y = projection.height() - Math.max(190.0F, vanilla + 30.0F);
            c.glass(cx - width / 2.0F, y, width, 30, HudStyle.pillRadius(30), HudStyle.dark());
            p.text(light, this.message, cx, y + 15 - light.lineHeight(size) / 2.0F, size,
                    this.messageError ? HudStyle.danger() : HudStyle.onDark(), Ui6Canvas.Align.CENTER);
        }
        Waypoint waypoint = this.card;
        if (waypoint == null || this.element == null) {
            return;
        }
        if (!this.element.isShown()) {
            // hidden in the HUD editor: its keys go back to the game too
            this.card = null;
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
        String time = JelloText.t("atlas.look.onFoot", "{0}  ·  about {1} on foot",
                W2Services.formatDistance((int) Math.round(distance)),
                seconds < 90 ? seconds + " s" : Math.round(seconds / 60.0) + " min");
        String hide = JelloText.t("atlas.look.hide", "Hide");
        float key = HudStyle.small(), size = HudStyle.text(), large = HudStyle.large();
        float goWidth = 14 + light.width("Enter", key) + 8 + medium.width(go, size) + 14;
        float hideWidth = 14 + light.width("Backspace", key) + 8 + medium.width(hide, size) + 14;
        float width = Math.max(Math.max(50 + medium.width(waypoint.name(), large), light.width(time, size) + 32),
                Math.max(goWidth + hideWidth + 40, light.width(coordinates, size) + 32));
        this.width = width;
        float x = this.spot[0];
        float y = this.spot[1];

        p.push();
        p.opacity(this.alpha);
        p.translate((1.0F - this.alpha) * -8.0F, 0.0F);
        if (this.spot[2] != 1.0F) {
            p.scale(this.spot[2], x, y);
        }
        Ui6Canvas c = p.canvas();
        c.glass(x, y, width, HEIGHT, HudStyle.cardRadius(), HudStyle.dark());
        c.circle(x + 16 + 10, y + 23, 10, waypoint.color() | 0xFF000000);
        AtlasIcons.draw(c, p.pixels(), AtlasIcons.of(waypoint), x + 26, y + 23, 11, HudStyle.onDark());
        p.text(medium, waypoint.name(), x + 42, y + 23 - medium.lineHeight(large) / 2.0F, large, HudStyle.onDark());
        p.text(light, coordinates, x + 16, y + 40, size, HudStyle.onDark(0.85F));
        p.text(light, time, x + 16, y + 58, size, HudStyle.onDark(0.85F));
        button(p, x + 16, y + 84, goWidth, "Enter", go, HudStyle.accent());
        button(p, x + 24 + goWidth, y + 84, hideWidth, "Backspace", hide, HudStyle.onDark(0.16F));
        p.pop();
    }

    private static void button(HudPainter p, float x, float y, float width, String key, String label, int fill) {
        Ui6Canvas c = p.canvas();
        Ui6Font light = HudStyle.light();
        Ui6Font medium = HudStyle.medium();
        float small = HudStyle.small(), size = HudStyle.text();
        c.roundRect(x, y, width, 28, HudStyle.pillRadius(28), fill);
        p.text(light, key, x + 14, y + 14 - light.lineHeight(small) / 2.0F, small, HudStyle.onDark(0.75F));
        p.text(medium, label, x + 14 + light.width(key, small) + 8, y + 14 - medium.lineHeight(size) / 2.0F, size,
                HudStyle.onDark());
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
                    : wasGoal ? JelloText.t("atlas.look.stopped", "Stopped")
                    : W2Services.hasBaritone() ? JelloText.t("atlas.look.goingTo", "Going to {0}", waypoint.name())
                    : JelloText.t("atlas.look.followArrow", "Follow the arrow to {0}", waypoint.name());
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
