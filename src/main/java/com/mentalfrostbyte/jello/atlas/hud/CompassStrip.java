package com.mentalfrostbyte.jello.atlas.hud;

import com.mentalfrostbyte.compat.gl.SigmaFrame;
import com.mentalfrostbyte.jello.atlas.hud.gfx.AtlasIcons;
import com.mentalfrostbyte.jello.atlas.hud.gfx.HudPainter;
import com.mentalfrostbyte.jello.atlas.hud.party.Heads;
import com.mentalfrostbyte.jello.atlas.hud.party.PartySource;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.W2Services;
import com.mentalfrostbyte.jello.hud.HudState;
import com.mentalfrostbyte.jello.hud.ModuleHudElement;
import com.mentalfrostbyte.jello.module.impl.gui.jello.Compass;
import com.mentalfrostbyte.jello.ui6.ShadowStyle;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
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

/**
 * The compass strip and heading pill at the top of the Hud board: 160 degrees of bearings on dark glass with faded
 * ends, waypoints and party members at their bearing with their distance, and the heading under it.
 */
final class CompassStrip {
    private static final float WIDTH = 520.0F;
    private static final float HEIGHT = 64.0F;
    private static final float TOP = 14.0F;
    private static final float PER_DEGREE = 3.25F;
    private static final float FADE = WIDTH * 0.13F;
    private static final String[] NAMES = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};

    private CompassStrip() {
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
        float unit = painter.unit();
        float ratio = (float) mc.getWindow().getWidth() / Math.max(1, SigmaFrame.getWindowWidth());
        float toSigma = unit / ratio;
        float x = mc.getWindow().getWidth() / unit / 2.0F - WIDTH / 2.0F;
        float y = TOP + (HudState.isDebugOpen() ? 60.0F : 0.0F);
        element.track(Math.round(x * toSigma), Math.round(y * toSigma), Math.round(WIDTH * toSigma), Math.round(108 * toSigma));
        if (element.isMoved()) {
            x = element.currentX() / toSigma;
            y = element.currentY() / toSigma;
        }
        float scale = element.scale();

        painter.push();
        painter.translate(x, y);
        if (scale != 1.0F) {
            painter.scale(scale, 0.0F, 0.0F);
        }
        render(painter, partial);
        painter.pop();
    }

    private static void render(HudPainter p, float partial) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        float bearing = Mth.positiveModulo(player.getViewYRot(partial) + 180.0F, 360.0F);
        Vec3 at = player.getPosition(partial);
        Ui6Canvas c = p.canvas();
        c.glass(0, 0, WIDTH, HEIGHT, 16, HudStyle.DARK);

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
            c.rect(x - wide / 2.0F, HEIGHT - 4 - tall, wide, tall, HudStyle.white(alpha * fade));
            if (eighth) {
                int index = wrapped / 45;
                boolean cardinal = index % 2 == 0;
                Ui6Font font = cardinal ? HudStyle.medium() : HudStyle.light();
                float size = cardinal ? 15 : 12;
                c.text(font, NAMES[index], x, 39 + (17 - font.lineHeight(size)) / 2.0F, size,
                        HudStyle.white((cardinal ? 1.0F : 0.82F) * fade), Ui6Canvas.Align.CENTER);
            }
        }
        marks(p, level, at, bearing);
        // the caret under the middle
        p.polygon(new float[]{WIDTH / 2.0F, HEIGHT - 7, WIDTH / 2.0F + 6, HEIGHT, WIDTH / 2.0F - 6, HEIGHT}, 3, HudStyle.WHITE);

        heading(p, bearing);
    }

    private static float fade(float x) {
        float edge = Math.min(x, WIDTH - x);
        return Mth.clamp(edge / FADE, 0.0F, 1.0F);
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
        for (PartySource.Member member : PartySource.current().members()) {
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
            c.shadow(x - 11, 4, 22, 22, 11, new ShadowStyle(0, 2, 6, 0, 0x66000000));
            c.circle(x, 15, 11, HudStyle.WHITE);
            c.circle(x, 15, 9, mark.waypoint().color() | 0xFF000000);
            AtlasIcons.draw(c, p.pixels(), AtlasIcons.of(mark.waypoint()), x, 15, 11, HudStyle.WHITE);
        } else {
            c.shadow(x - 11, 4, 22, 22, 7, new ShadowStyle(0, 2, 6, 0, 0x66000000));
            c.roundRect(x - 11, 4, 22, 22, 7, HudStyle.PARTY);
            Heads.draw(p, mark.member().uuid(), x - 9, 6, 18, 5);
            c = p.canvas();
        }
        HudStyle.shadowText(c, HudStyle.light(), W2Services.formatDistance((int) Math.round(mark.distance())), x, 27, 10.5F,
                Ui6Color.withAlpha(HudStyle.WHITE, 1.0F));
        p.pop();
    }

    private static void heading(HudPainter p, float bearing) {
        Ui6Canvas c = p.canvas();
        float x = WIDTH / 2.0F - 40;
        c.glass(x, 70, 80, 24, 12, HudStyle.DARK);
        String degrees = Math.round(bearing) % 360 + "°";
        String name = " " + NAMES[Math.floorMod(Math.round(bearing / 45.0F), 8)];
        float first = HudStyle.medium().width(degrees, 13);
        float second = HudStyle.light().width(name, 13);
        float left = WIDTH / 2.0F - (first + second) / 2.0F;
        float y = 82 - HudStyle.light().lineHeight(13) / 2.0F;
        c.text(HudStyle.medium(), degrees, left, y, 13, HudStyle.WHITE);
        c.text(HudStyle.light(), name, left + first, y, 13, HudStyle.WHITE);
    }
}
