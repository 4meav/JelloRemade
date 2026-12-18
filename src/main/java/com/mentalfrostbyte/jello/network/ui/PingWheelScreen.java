package com.mentalfrostbyte.jello.network.ui;

import com.mentalfrostbyte.jello.atlas.hud.gfx.AtlasIcons;
import com.mentalfrostbyte.jello.atlas.hud.gfx.PingBadge;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.module.impl.movement.util.MovementKeys;
import com.mentalfrostbyte.jello.network.NetModels.PartyPing;
import com.mentalfrostbyte.jello.network.NetworkClient;
import com.mentalfrostbyte.jello.network.ping.PingAim;
import com.mentalfrostbyte.jello.network.ping.PingColors;
import com.mentalfrostbyte.jello.network.ping.PingKind;
import com.mentalfrostbyte.jello.network.ping.PingRules;
import com.mentalfrostbyte.jello.network.ping.PingText;
import com.mentalfrostbyte.jello.network.ping.Pings;
import com.mentalfrostbyte.jello.ui6.ShadowStyle;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Screen;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.util.UUID;

/**
 * The ping wheel (board 05), over the game while the ping key is held: six kinds clockwise from the top (Go here, Danger,
 * Loot, On my way, Help, Look) round a clear middle, so the target stays in sight, outlined. It looks like the emote
 * wheel, the same in both styles. Letting go over a slice sends it (a click does too); letting go in the middle, Esc or a
 * right-click cancels. The target was fixed when the key went down. Sized from the window height (board 05 is 1080 px).
 */
public final class PingWheelScreen extends Ui6Screen {
    private static final int OVERLAY = 0x470A1428;
    private static final int BLUE = 0xEB3D99F6;
    private static final int SLICE = 0xDBFFFFFF;
    private static final int INK = 0xFF1F2330;
    private static final int GREY = 0xFF6B6B72;
    private static final int ICON_BG = 0xFFEAF3FE;
    private static final int RING = 0xFF1C3B45;
    private static final PingKind[] SLICES = PingKind.values();

    private final PingAim.Aim aim;
    private final @Nullable PartyPing on;
    private final long openedAt = System.nanoTime();
    private int hovered = -1;
    private boolean keySeenDown;
    private boolean done;
    /** Dev harness: a slice shown as pointed at (-1: follow the mouse). */
    private int demoHover = -1;

    public PingWheelScreen(PingAim.Aim aim, @Nullable PartyPing on) {
        super(Component.literal("Ping wheel"));
        this.aim = aim;
        this.on = on;
    }

    /** Dev harness: points at {@code slice} without the mouse. */
    public void demo(int slice) {
        this.demoHover = slice;
    }

    @Override
    protected float density() {
        return 1.0F;
    }

    private float s(Ui6Context ui) {
        return ui.height() / 1080.0F;
    }

    private float centreX(Ui6Context ui) {
        return ui.width() / 2.0F;
    }

    private float centreY(Ui6Context ui) {
        return ui.height() / 2.0F;
    }

    /** The slice under the pointer: any direction outside the middle counts. */
    private int sliceAt(Ui6Context ui, float x, float y) {
        float dx = x - this.centreX(ui);
        float dy = y - this.centreY(ui);
        float r = 122.0F * this.s(ui);
        if (dx * dx + dy * dy < r * r * 0.7F) {
            return -1;
        }
        double degrees = Math.toDegrees(Math.atan2(dx, -dy));
        return (int) Math.floor(((degrees + 360.0 + 30.0) % 360.0) / 60.0) % SLICES.length;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            this.choose(this.hovered);
            return true;
        }
        if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT) {
            this.choose(-1);
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.key() == InputConstants.KEY_ESCAPE) {
            this.choose(-1);
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public void onClose() {
        this.choose(-1);
    }

    /** Sends the kind in {@code slice} (none: just closes). */
    private void choose(int slice) {
        if (this.done) {
            return;
        }
        this.done = true;
        Minecraft mc = Minecraft.getInstance();
        mc.gui.setScreen(null);
        if (slice >= 0) {
            Pings.send(mc, SLICES[slice], this.aim, this.on);
        }
    }

    @Override
    protected void draw(Ui6Context ui) {
        // Letting go of the key sends what it points at (a keyboard bind; a mouse bind picks with a click).
        if (KeyMappingHelper.getBoundKeyOf(Pings.KEY).getType() == InputConstants.Type.KEYBOARD && this.demoHover < 0) {
            if (MovementKeys.isPhysicallyDown(Pings.KEY)) {
                this.keySeenDown = true;
            } else if (this.keySeenDown) {
                this.choose(this.hovered);
                return;
            } else {
                // let go before the first frame: what the pointer is on
                this.keySeenDown = true;
            }
        }

        Ui6Canvas c = ui.canvas();
        float s = this.s(ui);
        this.hovered = this.demoHover >= 0 ? this.demoHover : this.sliceAt(ui, ui.input.pointerX(), ui.input.pointerY());
        float appear = smooth((System.nanoTime() - this.openedAt) / 1.6E8F);
        float cx = this.centreX(ui);
        float cy = this.centreY(ui);
        float outer = 305.0F * s * (0.92F + 0.08F * appear);
        float inner = 122.0F * s;
        c.push();
        c.opacity(appear);
        c.rect(0.0F, 0.0F, ui.width(), ui.height(), OVERLAY);

        int mine = PingColors.of(this.me());
        for (int i = 0; i < SLICES.length; i++) {
            float start = i * 60.0F - 30.0F;
            boolean over = i == this.hovered;
            c.sector(cx, cy, inner + 5.0F * s, outer, start + 0.6F, 58.8F, over ? BLUE : SLICE);
        }
        for (int i = 0; i < SLICES.length; i++) {
            this.slice(ui, c, SLICES[i], i, i == this.hovered, cx, cy, s, mine);
        }

        // the middle stays clear: the target shows through, outlined
        c.ring(cx, cy, inner, 6.0F * s, RING);
        this.middleLabel(c, cx, cy + inner - 30.0F * s, s);
        this.pill(c, cx, cy - outer - 85.0F * s, s);
        this.footer(c, cx, cy + outer + 28.0F * s, s, mine);
        if (ui.width() - (cx + outer) > 420.0F * s && s >= 0.55F) {
            this.howTo(c, cx + outer + 65.0F * s, cy - 45.0F * s, s);
        }
        c.pop();
    }

    private UUID me() {
        Minecraft mc = Minecraft.getInstance();
        var me = NetworkClient.get().me();
        return me != null ? me.uuid() : mc.player != null ? mc.player.getUUID() : new UUID(0, 0);
    }

    private void slice(Ui6Context ui, Ui6Canvas c, PingKind kind, int index, boolean over, float cx, float cy, float s,
                       int color) {
        double a = Math.toRadians(index * 60.0);
        float lx = cx + (float) Math.sin(a) * 206.0F * s;
        float ly = cy - (float) Math.cos(a) * 206.0F * s;
        PingBadge.draw(c, lx, ly - 44.0F * s, 40.0F * s, kind, over ? 0xFFFFFFFF : color, 1.0F);
        if (over) {
            // the badge on the blue slice: the kind's glyph in blue on white
            AtlasIcons.draw(c, c.unit(), kind.glyph(), lx, ly - 44.0F * s + (kind == PingKind.DANGER ? 2.0F * s : 0.0F),
                    20.0F * s, BLUE);
        }
        Ui6Font title = Ui6Context.medium();
        Ui6Font small = Ui6Context.light();
        c.text(title, kind.label(), lx, ly - 2.0F * s, 20.0F * s, over ? 0xFFFFFFFF : INK, Ui6Canvas.Align.CENTER);
        c.text(small, c.fit(small, this.what(kind), 14.0F * s, 150.0F * s), lx, ly + 22.0F * s, 14.0F * s,
                over ? 0xE6FFFFFF : GREY, Ui6Canvas.Align.CENTER);
    }

    /** The slice's second line: what the ping lands on. */
    private String what(PingKind kind) {
        return switch (kind) {
            case HELP -> JelloText.t("orbit.ping.wheel.help", "where you stand");
            case OMW -> this.on != null && !this.on.local() && !NetworkClient.get().isMe(this.on.from())
                    ? JelloText.t("orbit.ping.wheel.omw_on", "to {0}'s ping", Pings.nameOf(this.on.from()))
                    : JelloText.t("orbit.ping.wheel.omw", "to the newest ping");
            default -> {
                if (this.aim.aimed() == PingRules.Aimed.NOTHING) {
                    yield JelloText.t("orbit.ping.wheel.nothing", "nothing there");
                }
                String what = this.targetName();
                yield what == null ? JelloText.t("orbit.ping.wheel.there", "there") : what;
            }
        };
    }

    private @Nullable String targetName() {
        if (this.aim.target() == null) {
            return null;
        }
        PartyPing probe = new PartyPing(new UUID(0, 0), this.me(), PingKind.GO, this.aim.dimension(), this.aim.at().x,
                this.aim.at().y, this.aim.at().z, "", this.aim.target(), this.aim.far(), 0, 0, true);
        return PingText.what(probe);
    }

    private void middleLabel(Ui6Canvas c, float cx, float cy, float s) {
        Ui6Font font = Ui6Context.regular();
        String text = JelloText.t("orbit.ping.wheel.cancel", "middle: cancel");
        float w = c.textWidth(font, text, 12.0F * s) + 16.0F * s;
        float h = 20.0F * s;
        c.roundRect(cx - w / 2.0F, cy - h / 2.0F, w, h, h / 2.0F, 0xB31C2A30);
        c.text(font, text, cx, cy - c.lineHeight(font, 12.0F * s) / 2.0F, 12.0F * s, 0xFFFFFFFF, Ui6Canvas.Align.CENTER);
    }

    /** "Ping · Hold Z · release on one to send", centred at the top. */
    private void pill(Ui6Canvas c, float cx, float y, float s) {
        String key = Pings.keyLabel();
        Ui6Font bold = Ui6Context.medium();
        Ui6Font light = Ui6Context.light();
        String title = JelloText.t("orbit.ping.wheel.title", "Ping");
        String hint = JelloText.t("orbit.ping.wheel.hint", "Hold {0} · release on one to send", key);
        float h = 48.0F * s;
        float icon = 32.0F * s;
        float pad = 8.0F * s;
        float gap = 12.0F * s;
        float w = pad + icon + gap + c.textWidth(bold, title, 18.0F * s) + gap + c.textWidth(light, hint, 16.0F * s) + 20.0F * s;
        float x = cx - w / 2.0F;
        c.shadow(x, y, w, h, h / 2.0F, new ShadowStyle(0.0F, 3.0F * s, 14.0F * s, 0.0F, 0x24000000));
        c.roundRect(x, y, w, h, h / 2.0F, 0xEBFFFFFF);
        float iconCx = x + pad + icon / 2.0F;
        float iconCy = y + h / 2.0F;
        c.circle(iconCx, iconCy, icon / 2.0F, 0xFF3D99F6);
        c.ring(iconCx, iconCy, icon * 0.3F, 2.0F * s, 0xFFFFFFFF);
        c.circle(iconCx, iconCy, icon * 0.1F, 0xFFFFFFFF);
        float tx = x + pad + icon + gap;
        float tw = c.text(bold, title, tx, iconCy - c.lineHeight(bold, 18.0F * s) / 2.0F, 18.0F * s, INK);
        c.text(light, hint, tx + tw + gap, iconCy - c.lineHeight(light, 16.0F * s) / 2.0F, 16.0F * s, GREY);
    }

    /** What the pointed-at slice sends: "Danger · Zombie  18 m · your party sees it for 8 s". */
    private void footer(Ui6Canvas c, float cx, float y, float s, int color) {
        Ui6Font bold = Ui6Context.medium();
        Ui6Font light = Ui6Context.light();
        String title;
        String detail;
        PingKind kind = this.hovered >= 0 ? SLICES[this.hovered] : null;
        if (kind == null) {
            title = JelloText.t("orbit.ping.wheel.pick", "Pick one");
            detail = JelloText.t("orbit.ping.wheel.pick_detail", "release in the middle to cancel");
        } else {
            String what = kind == PingKind.HELP || kind == PingKind.OMW ? null : this.targetName();
            title = what == null ? kind.label() : kind.label() + " · " + what;
            boolean shared = Pings.route().shared();
            String who = shared
                    ? JelloText.t("orbit.ping.wheel.party_sees", "your party sees it for {0} s", kind.lifetimeMillis() / 1000)
                    : JelloText.t("orbit.ping.wheel.only_you", "only you see it");
            if (kind == PingKind.OMW) {
                who = shared ? JelloText.t("orbit.ping.wheel.omw_detail", "your face joins their ping") : who;
            }
            detail = kind == PingKind.HELP || this.aim.aimed() == PingRules.Aimed.NOTHING ? who
                    : PingText.distance(this.aim.distance(), this.aim.far()) + " · " + who;
        }
        float h = 48.0F * s;
        float icon = 30.0F * s;
        float pad = 12.0F * s;
        float gap = 12.0F * s;
        float w = pad + icon + gap + c.textWidth(bold, title, 18.0F * s) + gap + c.textWidth(light, detail, 15.0F * s) + 22.0F * s;
        float x = cx - w / 2.0F;
        c.shadow(x, y, w, h, h / 2.0F, new ShadowStyle(0.0F, 3.0F * s, 14.0F * s, 0.0F, 0x24000000));
        c.roundRect(x, y, w, h, h / 2.0F, 0xEBFFFFFF);
        float iconCx = x + pad + icon / 2.0F;
        float iconCy = y + h / 2.0F;
        if (kind != null) {
            PingBadge.draw(c, iconCx, iconCy, icon, kind, color, 1.0F);
        } else {
            c.circle(iconCx, iconCy, icon / 2.0F, ICON_BG);
        }
        float tx = x + pad + icon + gap;
        float tw = c.text(bold, title, tx, iconCy - c.lineHeight(bold, 18.0F * s) / 2.0F, 18.0F * s, INK);
        c.text(light, detail, tx + tw + gap, iconCy - c.lineHeight(light, 15.0F * s) / 2.0F, 15.0F * s, GREY);
    }

    /** "How pings work": five short steps beside the wheel. */
    private void howTo(Ui6Canvas c, float x, float cy, float s) {
        Ui6Font bold = Ui6Context.medium();
        Ui6Font light = Ui6Context.light();
        String key = Pings.keyLabel();
        String[] steps = {
                JelloText.t("orbit.ping.how.tap", "Tap {0} to ping what you look at", key),
                JelloText.t("orbit.ping.how.hold", "Hold it for this wheel"),
                JelloText.t("orbit.ping.how.twice", "Tap twice for Danger"),
                JelloText.t("orbit.ping.how.omw", "Look at a party ping and tap: On my way"),
                JelloText.t("orbit.ping.how.cancel", "Release in the middle or press Esc to cancel")};
        float w = 360.0F * s;
        float row = 29.0F * s;
        float h = 56.0F * s + steps.length * row + 12.0F * s;
        float y = cy - h / 2.0F;
        c.shadow(x, y, w, h, 12.0F * s, new ShadowStyle(0.0F, 4.0F * s, 16.0F * s, 0.0F, 0x24000000));
        c.roundRect(x, y, w, h, 12.0F * s, 0xF2FFFFFF);
        c.text(bold, JelloText.t("orbit.ping.how.title", "How pings work"), x + 22.0F * s, y + 16.0F * s, 18.0F * s, INK);
        for (int i = 0; i < steps.length; i++) {
            float ry = y + 54.0F * s + i * row;
            String n = String.valueOf(i + 1);
            c.text(bold, n, x + 26.0F * s, ry, 15.0F * s, 0xFF3D99F6, Ui6Canvas.Align.CENTER);
            c.text(light, c.fit(light, steps[i], 15.0F * s, w - 66.0F * s), x + 46.0F * s, ry, 15.0F * s, GREY);
        }
    }

    private static float smooth(float t) {
        float x = Math.max(0.0F, Math.min(1.0F, t));
        return x * x * (3.0F - 2.0F * x);
    }
}
