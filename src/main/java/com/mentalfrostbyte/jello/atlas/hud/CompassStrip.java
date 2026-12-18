package com.mentalfrostbyte.jello.atlas.hud;

import com.mentalfrostbyte.compat.gl.SigmaFrame;
import com.mentalfrostbyte.jello.atlas.hud.gfx.AtlasIcons;
import com.mentalfrostbyte.jello.atlas.hud.gfx.HudPainter;
import com.mentalfrostbyte.jello.atlas.hud.party.Heads;
import com.mentalfrostbyte.jello.atlas.hud.party.PartySource;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.W2Services;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.pill.StatusPill;
import com.mentalfrostbyte.jello.hud.HudState;
import com.mentalfrostbyte.jello.hud.ModuleHudElement;
import com.mentalfrostbyte.jello.hud.editor.Ui6HudEditorScreen;
import com.mentalfrostbyte.jello.module.impl.gui.jello.Compass;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import com.mentalfrostbyte.compat.MthCompat;

/**
 * The compass strip and heading pill at the top of the Hud board: 160 degrees of bearings on dark glass with faded
 * ends, waypoints and party members at their bearing with their distance, and the heading under it.
 */
final class CompassStrip {
    private static final float WIDTH = 520.0F;
    private static final float HEIGHT = 64.0F;
    /** The strip with the heading pill under it. */
    private static final float WHOLE = 94.0F;
    /** The 1.16 compass's place, Sigma units: 600 wide at the top centre, 30 down (90 with the debug screen). */
    private static final int OLD_WIDTH = 600;
    private static final int OLD_TOP = 30;
    private static final float PER_DEGREE = 3.25F;
    private static final float FADE = WIDTH * 0.13F;
    private static final String[] NAMES = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};

    /** Where the strip and its heading pill were last drawn, in board pixels: left, right, bottom. */
    private static final float[] PLACE = new float[3];
    private static long drawnAt;
    /** How far the strip has slid down to make room for the status pill, in board pixels. */
    private static final HudStyle.Smooth DROP = new HudStyle.Smooth(12.0F);

    private CompassStrip() {
    }

    /** The highest y a world label spanning x0..x1 may start at: below the strip when it is over those columns. */
    static float clearBelow(float x0, float x1) {
        boolean under = System.currentTimeMillis() - drawnAt < 250L && x1 > PLACE[0] && x0 < PLACE[1];
        return under ? PLACE[2] + 4.0F : 4.0F;
    }

    /** One thing marked on the strip. */
    private record Mark(float x, double distance, Waypoint waypoint, PartySource.Member member) {
    }

    static void draw(HudPainter painter, Compass module, float partial) {
        ModuleHudElement element = module.hudElement();
        if (!element.isShown()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        float ratio = (float) mc.getWindow().getWidth() / Math.max(1, SigmaFrame.getWindowWidth());
        float toSigma = painter.unit() / ratio;
        // as wide as the old strip, where it was
        float fit = OLD_WIDTH / (WIDTH * toSigma);
        int left = HudState.width() / 2 - OLD_WIDTH / 2;
        int top = OLD_TOP + (HudState.isDebugOpen() ? 60 : 0);
        element.track(left, top, OLD_WIDTH, Math.round(WHOLE * fit * toSigma));
        float x = left / toSigma;
        float y = top / toSigma;
        if (element.isMoved() || element.scale() != 1.0F) {
            x = element.currentX() / toSigma;
            y = element.currentY() / toSigma;
        }
        float scale = fit * element.scale();
        // the HUD editor shows the pill's preview: the strip stays where its box is
        boolean editing = Ui6HudEditorScreen.isOpen();
        y += DROP.to(editing ? 0.0F : underPill(x, y, scale, toSigma));

        painter.push();
        painter.translate(x, y);
        if (scale != 1.0F) {
            painter.scale(scale, 0.0F, 0.0F);
        }
        render(painter, partial);
        painter.pop();

        PLACE[0] = x;
        PLACE[1] = x + WIDTH * scale;
        PLACE[2] = y + WHOLE * scale;
        drawnAt = System.currentTimeMillis();
    }

    /** How far down the strip at x, y has to go so that the client's status pill, while it shows, stays readable. */
    private static float underPill(float x, float y, float scale, float toSigma) {
        float[] pill = StatusPill.INSTANCE.shownBox();
        if (pill == null || pill[2] <= x * toSigma || pill[0] >= (x + WIDTH * scale) * toSigma
                || pill[3] <= y * toSigma || pill[1] >= (y + WHOLE * scale) * toSigma) {
            return 0.0F;
        }
        return pill[3] / toSigma + 6.0F - y;
    }

    private static void render(HudPainter p, float partial) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        float bearing = Mth.positiveModulo(player.getViewYRot(partial) + 180.0F, 360.0F);
        Vec3 at = player.getPosition(partial);
        Ui6Canvas c = p.canvas();
        c.glass(0, 0, WIDTH, HEIGHT, HudStyle.cardRadius(), HudStyle.dark());

        // ticks and letters, faded toward both ends
        float half = WIDTH / 2.0F / PER_DEGREE;
        for (int degrees = Mth.floor((bearing - half) / 5.0F) * 5; degrees <= bearing + half; degrees += 5) {
            float x = WIDTH / 2.0F + (degrees - bearing) * PER_DEGREE;
            float fade = fade(x);
            if (fade <= 0.0F) {
                continue;
            }
            int wrapped = Math.floorMod(degrees, 360);
            boolean eighth = wrapped % 45 == 0;
            float tall = eighth ? 9 : wrapped % 15 == 0 ? 7 : 4;
            float wide = eighth ? 1.5F : 1.0F;
            float alpha = eighth ? 1.0F : wrapped % 15 == 0 ? 0.75F : 0.45F;
            c.rect(x - wide / 2.0F, HEIGHT - 4 - tall, wide, tall, HudStyle.onDark(alpha * fade));
            if (eighth) {
                int index = wrapped / 45;
                boolean cardinal = index % 2 == 0;
                Ui6Font font = cardinal ? HudStyle.medium() : HudStyle.light();
                float size = cardinal ? HudStyle.body() + 1.0F : HudStyle.caption();
                p.text(font, NAMES[index], x, 39 + (17 - font.lineHeight(size)) / 2.0F, size,
                        HudStyle.onDark((cardinal ? 1.0F : 0.82F) * fade), Ui6Canvas.Align.CENTER);
            }
        }
        marks(p, level, at, bearing);
        // the caret under the middle
        p.polygon(new float[]{WIDTH / 2.0F, HEIGHT - 7, WIDTH / 2.0F + 6, HEIGHT, WIDTH / 2.0F - 6, HEIGHT}, 3, HudStyle.onDark());

        heading(p, bearing);
    }

    private static float fade(float x) {
        float edge = Math.min(x, WIDTH - x);
        return MthCompat.clamp(edge / FADE, 0.0F, 1.0F);
    }

    private static float offset(Vec3 from, double x, double z, float bearing) {
        float to = (float) Math.toDegrees(Math.atan2(x - from.x, -(z - from.z)));
        return WIDTH / 2.0F + Mth.wrapDegrees(to - bearing) * PER_DEGREE;
    }

    private static void marks(HudPainter p, ClientLevel level, Vec3 at, float bearing) {
        List<Mark> marks = new ArrayList<>();
        for (Waypoint waypoint : HudWaypoints.visible(level)) {
            double wx = waypoint.pos().getX() + 0.5, wz = waypoint.pos().getZ() + 0.5;
            float x = offset(at, wx, wz, bearing);
            if (x > 12 && x < WIDTH - 12) {
                marks.add(new Mark(x, Math.hypot(wx - at.x, wz - at.z), waypoint, null));
            }
        }
        List<PartySource.Member> heads = PartySource.current().compassHeads() ? PartySource.current().members() : List.of();
        for (PartySource.Member member : heads) {
            float x = offset(at, member.pos().x, member.pos().z, bearing);
            if (x > 12 && x < WIDTH - 12 && member.dimension().equals(level.dimension())) {
                marks.add(new Mark(x, Math.hypot(member.pos().x - at.x, member.pos().z - at.z), null, member));
            }
        }
        // nearest first claims its place; anything too close to one already there is left out; then draw far to near
        marks.sort(Comparator.comparingDouble(Mark::distance));
        List<Mark> placed = new ArrayList<>();
        for (Mark mark : marks) {
            if (placed.size() < 8 && placed.stream().noneMatch(other -> Math.abs(other.x() - mark.x()) < 30.0F)) {
                placed.add(mark);
            }
        }
        for (int i = placed.size() - 1; i >= 0; i--) {
            mark(p, placed.get(i));
        }
    }

    private static void mark(HudPainter p, Mark mark) {
        float x = mark.x();
        float fade = fade(x);
        if (fade <= 0.05F) {
            return;
        }
        p.push();
        p.opacity(fade);
        Ui6Canvas c = p.canvas();
        if (mark.waypoint() != null) {
            c.shadow(x - 11, 4, 22, 22, 11, HudStyle.markerShadow());
            c.circle(x, 15, 11, HudStyle.surface());
            c.circle(x, 15, 9, mark.waypoint().color() | 0xFF000000);
            AtlasIcons.draw(c, p.pixels(), AtlasIcons.of(mark.waypoint()), x, 15, 11, HudStyle.onDark());
        } else {
            c.shadow(x - 11, 4, 22, 22, HudStyle.headRadius(22), HudStyle.markerShadow());
            c.roundRect(x - 11, 4, 22, 22, HudStyle.headRadius(22), HudStyle.party());
            Heads.draw(p, mark.member().uuid(), x - 9, 6, 18, HudStyle.headRadius(16));
            c = p.canvas();
        }
        HudStyle.shadowText(p, HudStyle.light(), W2Services.formatDistance((int) Math.round(mark.distance())), x, 27,
                HudStyle.caption() - 1.5F, HudStyle.onDark());
        p.pop();
    }

    private static void heading(HudPainter p, float bearing) {
        Ui6Canvas c = p.canvas();
        float x = WIDTH / 2.0F - 40;
        c.glass(x, 70, 80, 24, HudStyle.pillRadius(24), HudStyle.dark());
        String degrees = Math.round(bearing) % 360 + "°";
        String name = " " + NAMES[Math.floorMod(Math.round(bearing / 45.0F), 8)];
        float size = HudStyle.text();
        float first = HudStyle.medium().width(degrees, size);
        float second = HudStyle.light().width(name, size);
        float left = WIDTH / 2.0F - (first + second) / 2.0F;
        float y = 82 - HudStyle.light().lineHeight(size) / 2.0F;
        p.text(HudStyle.medium(), degrees, left, y, size, HudStyle.onDark());
        p.text(HudStyle.light(), name, left + first, y, size, HudStyle.onDark());
    }
}
