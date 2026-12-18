package com.mentalfrostbyte.jello.atlas.hud;

import com.mentalfrostbyte.jello.atlas.hud.gfx.AtlasIcons;
import com.mentalfrostbyte.jello.atlas.hud.gfx.PingBadge;
import com.mentalfrostbyte.jello.network.ping.PingKind;
import com.mentalfrostbyte.jello.atlas.hud.party.Heads;
import com.mentalfrostbyte.jello.atlas.hud.party.PartySource;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.W2Services;
import com.mentalfrostbyte.jello.hud.ui6.HudLook;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import com.mentalfrostbyte.compat.MthCompat;

/**
 * Waypoints, party members and Orbit pings on the 1.16 compass (the Compass module), each at its bearing in a row under the strip's
 * labels with its distance under it, the way the Atlas strip marked them. Sigma units, like the strip: 4 per degree.
 */
public final class CompassMarks {
    private static final float PER_DEGREE = 4.0F;
    /** Half the strip's width. */
    private static final float HALF = 300.0F;
    private static final float SIZE = 20.0F;
    /** The row's middle, below the top of the strip. */
    private static final float ROW = 74.0F;
    /** Marks closer together than this keep only the nearer one. */
    private static final float GAP = 26.0F;
    private static final int MOST = 8;

    private CompassMarks() {
    }

    /** Jello 5's blue: the fill of a trip goal that isn't a waypoint. */
    private static final int J5 = 0xFF3B99FD;
    /** How far the next turn steps aside from the goal when they would overlap. */
    private static final float TURN_ASIDE = 48.0F;

    /** A glyph drawn centred: the next turn's arrow (Jello AI's path card glyph). */
    public interface Glyph {
        void draw(Ui6Canvas c, float cx, float cy, float size, int color);
    }

    /**
     * B5-AI (r2-t1): the Trip strip's marks, placed first in the row: the goal (a waypoint goal draws as that waypoint,
     * once), then the next turn, which steps aside from the goal when it would sit on it. {@code turn} null: no turn.
     */
    public record TripMarks(double goalX, double goalZ, String goalDistance, @Nullable Glyph turn, double turnX, double turnZ,
                            String turnDistance) {
    }

    /** One thing marked: {@code off} is its distance from the strip's middle. */
    private record Mark(float off, double distance, Waypoint waypoint, PartySource.Member member, PartySource.Mark ping) {
    }

    /** Draws the marks for the strip centred on {@code centre} whose labels start at {@code top}; {@code yaw} as the strip's. */
    public static void draw(Ui6Canvas c, float centre, float top, float yaw) {
        draw(c, centre, top, yaw, null);
    }

    /** As above, the Trip strip's goal and next turn first when {@code trip} isn't null. */
    public static void draw(Ui6Canvas c, float centre, float top, float yaw, @Nullable TripMarks trip) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (player == null || level == null) {
            return;
        }
        Vec3 at = player.position();
        List<Mark> marks = new ArrayList<>();
        // the trip's own marks: the goal (as its waypoint when it is one), then the turn, kept apart from the goal
        Waypoint goalWaypoint = null;
        float goalOff = Float.NaN;
        float turnOff = Float.NaN;
        if (trip != null) {
            for (Waypoint waypoint : HudWaypoints.visible(level)) {
                if (Math.abs(waypoint.pos().getX() + 0.5 - trip.goalX()) <= 1.5 && Math.abs(waypoint.pos().getZ() + 0.5 - trip.goalZ()) <= 1.5) {
                    goalWaypoint = waypoint;
                    break;
                }
            }
            goalOff = offset(at, trip.goalX(), trip.goalZ(), yaw);
            if (trip.turn() != null) {
                turnOff = offset(at, trip.turnX(), trip.turnZ(), yaw);
                if (!Float.isNaN(turnOff) && !Float.isNaN(goalOff) && Math.abs(turnOff - goalOff) < TURN_ASIDE) {
                    turnOff = goalOff + (turnOff >= goalOff ? TURN_ASIDE : -TURN_ASIDE);
                    if (Math.abs(turnOff) >= HALF - SIZE / 2.0F) {
                        turnOff = Float.NaN;
                    }
                }
            }
        }
        for (Waypoint waypoint : HudWaypoints.visible(level)) {
            if (waypoint != goalWaypoint) {
                add(marks, at, waypoint.pos().getX() + 0.5, waypoint.pos().getZ() + 0.5, yaw, waypoint, null);
            }
        }
        PartySource party = PartySource.current();
        if (party.compassHeads()) {
            for (PartySource.Member member : party.members()) {
                if (member.dimension().equals(level.dimension())) {
                    add(marks, at, member.pos().x, member.pos().z, yaw, null, member);
                }
            }
        }
        for (PartySource.Mark ping : party.marks()) {
            if (ping.dimension().equals(level.dimension()) && ping.kind() != PingKind.OMW) {
                add(marks, at, ping.pos().x, ping.pos().z, yaw, null, null, ping);
            }
        }
        if (marks.isEmpty() && Float.isNaN(goalOff) && Float.isNaN(turnOff)) {
            return;
        }
        float tripGoal = goalOff;
        float tripTurn = turnOff;
        // nearest first claims its place; anything too close to one already there is left out; then draw far to near
        marks.sort(Comparator.comparingDouble(Mark::distance));
        List<Mark> placed = new ArrayList<>();
        for (Mark mark : marks) {
            if (placed.size() < MOST && placed.stream().noneMatch(other -> Math.abs(other.off() - mark.off()) < GAP)
                    && !(Math.abs(mark.off() - tripGoal) < GAP) && !(Math.abs(mark.off() - tripTurn) < GAP)) {
                placed.add(mark);
            }
        }
        // a distance that would run into a nearer one's is left out; the trip's own come first
        boolean[] says = new boolean[placed.size()];
        List<float[]> spans = new ArrayList<>();
        boolean turnSays = false;
        if (trip != null) {
            if (!Float.isNaN(goalOff)) {
                spans.add(span(goalOff, trip.goalDistance()));
            }
            if (!Float.isNaN(turnOff)) {
                float[] turnSpan = span(turnOff, trip.turnDistance());
                turnSays = spans.stream().noneMatch(other -> turnSpan[0] < other[1] && turnSpan[1] > other[0]);
                if (turnSays) {
                    spans.add(turnSpan);
                }
            }
        }
        for (int i = 0; i < placed.size(); i++) {
            Mark mark = placed.get(i);
            float half = HudLook.text().width(W2Services.formatDistance(Math.round(mark.distance())), 14) / 2.0F + 3.0F;
            float from = mark.off() - half;
            float to = mark.off() + half;
            says[i] = spans.stream().noneMatch(span -> from < span[1] && to > span[0]);
            if (says[i]) {
                spans.add(new float[]{from, to});
            }
        }
        for (int i = placed.size() - 1; i >= 0; i--) {
            mark(c, placed.get(i), centre + placed.get(i).off(), top + ROW, says[i]);
        }
        if (trip != null) {
            if (!Float.isNaN(turnOff) && trip.turn() != null) {
                turn(c, trip.turn(), turnOff, centre + turnOff, top + ROW, trip.turnDistance(), turnSays);
            }
            if (!Float.isNaN(goalOff)) {
                goal(c, goalWaypoint, goalOff, centre + goalOff, top + ROW, trip.goalDistance());
            }
        }
    }

    /** The strip offset of (x, z) seen from {@code at}, or NaN when it is underfoot or off the strip. */
    private static float offset(Vec3 at, double x, double z, float yaw) {
        double dx = x - at.x;
        double dz = z - at.z;
        if (Math.hypot(dx, dz) < 2.0) {
            return Float.NaN;
        }
        float off = Mth.wrapDegrees((float) Math.toDegrees(Math.atan2(-dx, dz)) - yaw) * PER_DEGREE;
        return Math.abs(off) < HALF - SIZE / 2.0F ? off : Float.NaN;
    }

    private static float[] span(float off, String distance) {
        float half = HudLook.text().width(distance, 14) / 2.0F + 3.0F;
        return new float[]{off - half, off + half};
    }

    /** The trip's goal: its waypoint's own mark, else the 20-unit white ring with Jello 5's blue and a flag. */
    private static void goal(Ui6Canvas c, @Nullable Waypoint waypoint, float off, float x, float y, String distance) {
        float fade = fade(off);
        if (fade <= 0.05F) {
            return;
        }
        float r = SIZE / 2.0F;
        c.push();
        c.opacity(fade);
        c.shadow(x - r, y - r, SIZE, SIZE, r, HudStyle.markerShadow());
        c.circle(x, y, r, 0xFFFFFFFF);
        c.circle(x, y, r - 1.5F, waypoint != null ? waypoint.color() | 0xFF000000 : J5);
        AtlasIcons.draw(c, c.unit(), waypoint != null ? AtlasIcons.of(waypoint) : "flag", x, y, SIZE * 0.55F, 0xFFFFFFFF);
        distance(c, x, y + r, distance);
        c.pop();
    }

    /** The next turn: its arrow, 19 units, white with the distances' shadow, its distance under it. */
    private static void turn(Ui6Canvas c, Glyph glyph, float off, float x, float y, String distance, boolean says) {
        float fade = fade(off);
        if (fade <= 0.05F) {
            return;
        }
        c.push();
        c.opacity(fade);
        glyph.draw(c, x, y + 1.0F, 19.0F, 0x66000000);
        glyph.draw(c, x, y, 19.0F, 0xFFFFFFFF);
        if (says) {
            distance(c, x, y + SIZE / 2.0F, distance);
        }
        c.pop();
    }

    private static void distance(Ui6Canvas c, float x, float bottom, String text) {
        c.text(HudLook.text(), text, x, bottom + 4.0F, 14, 0x66000000, Ui6Canvas.Align.CENTER);
        c.text(HudLook.text(), text, x, bottom + 3.0F, 14, 0xFFFFFFFF, Ui6Canvas.Align.CENTER);
    }

    private static void add(List<Mark> marks, Vec3 at, double x, double z, float yaw, Waypoint waypoint,
                            PartySource.Member member) {
        add(marks, at, x, z, yaw, waypoint, member, null);
    }

    private static void add(List<Mark> marks, Vec3 at, double x, double z, float yaw, Waypoint waypoint,
                            PartySource.Member member, PartySource.Mark ping) {
        double dx = x - at.x;
        double dz = z - at.z;
        double distance = Math.hypot(dx, dz);
        // right on top of it the bearing means nothing
        if (distance < 2.0) {
            return;
        }
        // Minecraft's yaw: 0 is south, 90 west, as the strip's labels
        float toward = (float) Math.toDegrees(Math.atan2(-dx, dz));
        float off = Mth.wrapDegrees(toward - yaw) * PER_DEGREE;
        if (Math.abs(off) < HALF - SIZE / 2.0F) {
            marks.add(new Mark(off, distance, waypoint, member, ping));
        }
    }

    /** The labels' own fade (Compass.draw): full in the middle, gone at the strip's ends. */
    private static float fade(float off) {
        float in = MthCompat.clamp((off + 332.0F) / 300.0F, 0.0F, 1.0F);
        float out = MthCompat.clamp((343.0F - off) / 300.0F, 0.0F, 1.0F);
        return Math.min(in, out);
    }

    private static void mark(Ui6Canvas c, Mark mark, float x, float y, boolean distance) {
        float fade = fade(mark.off());
        if (fade <= 0.05F) {
            return;
        }
        float r = SIZE / 2.0F;
        c.push();
        c.opacity(fade);
        if (mark.ping() != null) {
            c.opacity(mark.ping().alpha(System.currentTimeMillis()));
            PingBadge.draw(c, x, y, SIZE, mark.ping().kind(), mark.ping().color(), 1.0F);
        } else if (mark.waypoint() != null) {
            c.shadow(x - r, y - r, SIZE, SIZE, r, HudStyle.markerShadow());
            c.circle(x, y, r, 0xFFFFFFFF);
            c.circle(x, y, r - 1.5F, mark.waypoint().color() | 0xFF000000);
            AtlasIcons.draw(c, c.unit(), AtlasIcons.of(mark.waypoint()), x, y, SIZE * 0.55F, 0xFFFFFFFF);
        } else {
            c.shadow(x - r, y - r, SIZE, SIZE, 4.0F, HudStyle.markerShadow());
            c.roundRect(x - r, y - r, SIZE, SIZE, 4.0F, 0xFFFFFFFF);
            Heads.draw(c, mark.member().uuid(), x - r + 1.5F, y - r + 1.5F, SIZE - 3.0F, 3.0F, 0xFFFFFFFF);
        }
        if (distance) {
            String text = W2Services.formatDistance(Math.round(mark.distance()));
            c.text(HudLook.text(), text, x, y + r + 4.0F, 14, 0x66000000, Ui6Canvas.Align.CENTER);
            c.text(HudLook.text(), text, x, y + r + 3.0F, 14, 0xFFFFFFFF, Ui6Canvas.Align.CENTER);
        }
        c.pop();
    }
}
