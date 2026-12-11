package com.mentalfrostbyte.jello.gui.impl.jello.baritone.common;

import com.mentalfrostbyte.jello.pathing.PathStatus;
import com.mentalfrostbyte.jello.util.client.render.FontSizeAdjust;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.client.render.theme.ColorHelper;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import net.minecraft.world.item.ItemStack;
import org.newdawn.slick.TrueTypeFont;

/**
 * Drawing helpers for the new screens, built only from primitives the old Jello screens already use
 * (drawCircle stacks, drawFilledArc, drawRoundedButton, Light/Medium fonts), so they inherit the look.
 */
public final class JelloDraw {
    public static final int TEXT = ClientColors.DEEP_TEAL.getColor();
    public static final int BLUE = ColorHelper.field27961.getPrimaryColor();
    public static final int RED = ClientColors.PALE_YELLOW.getColor();
    public static final int ORANGE = ClientColors.PALE_ORANGE.getColor();
    public static final int GREEN = -9240708; // WaypointColors.GREEN
    public static final int GREY = ClientColors.MID_GREY.getColor();

    private JelloDraw() {
    }

    /** Colour of a pathing state, shared by the pill, the ring and the Maps status strip. */
    public static int stateColor(PathStatus.State state) {
        return switch (state) {
            case PLANNING, PATHING, PORTAL_TRANSIT, GUIDING -> BLUE;
            case PAUSED -> ORANGE;
            case ARRIVED -> GREEN;
            case FAILED -> RED;
            case IDLE, CANCELLED -> GREY;
        };
    }

    public static String stateLabel(PathStatus.State state) {
        return switch (state) {
            case IDLE -> "Idle";
            case PLANNING -> "Calculating";
            case PATHING -> "Pathing";
            case PAUSED -> "Paused";
            case PORTAL_TRANSIT -> "Through portal";
            case ARRIVED -> "Arrived";
            case FAILED -> "Failed";
            case CANCELLED -> "Stopped";
            case GUIDING -> "Guide mode";
        };
    }

    /** A rounded pill with white Light 14 text, 22 px tall; returns its width. */
    public static int pill(float x, float y, String text, int color, float alpha) {
        int width = ResourceRegistry.JelloLightFont14.getWidth(text) + 20;
        RenderUtil.drawRoundedButton(x, y, (float) width, 22.0F, 11.0F, RenderUtil2.applyAlpha(color, alpha));
        RenderUtil.drawString(
                ResourceRegistry.JelloLightFont14,
                x + 10.0F,
                y + 11.0F,
                text,
                RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), alpha),
                FontSizeAdjust.field14488,
                FontSizeAdjust.NEGATE_AND_DIVIDE_BY_2
        );
        return width;
    }

    /**
     * Progress ring: grey track, coloured wedge from 12 o'clock, white hole (the same stacked-circle trick the
     * old waypoint badge uses). progress < 0 draws a slowly turning 90° arc (unknown progress).
     */
    public static void ring(float centerX, float centerY, float radius, float thickness, float progress, int color, float alpha) {
        int track = RenderUtil2.applyAlpha(TEXT, 0.06F * alpha);
        RenderUtil.drawCircle(centerX, centerY, radius * 2.0F, track);
        float start;
        float end;
        if (progress < 0.0F) {
            start = (float) (System.currentTimeMillis() % 1600L) / 1600.0F * 360.0F;
            end = start + 90.0F;
        } else {
            start = 0.0F;
            end = 360.0F * Math.min(1.0F, progress);
        }

        if (end > start) {
            RenderUtil.drawFilledArc(centerX, centerY, start - 90.0F, end - 90.0F, radius, radius, RenderUtil2.applyAlpha(color, alpha));
        }

        RenderUtil.drawCircle(centerX, centerY, (radius - thickness) * 2.0F, RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), alpha));
    }

    /** Thin progress bar (3 px), track at 8 %. */
    public static void bar(float x, float y, float width, float progress, int color, float alpha) {
        RenderUtil.drawRoundedRect2(x, y, width, 3.0F, RenderUtil2.applyAlpha(TEXT, 0.08F * alpha));
        if (progress > 0.0F) {
            RenderUtil.drawRoundedRect2(x, y, width * Math.min(1.0F, progress), 3.0F, RenderUtil2.applyAlpha(color, alpha));
        }
    }

    /** A label/value pair: Light 14 caption at 50 %, Light 25 value at 80 %. */
    public static void stat(float x, float y, String caption, String value, float alpha) {
        RenderUtil.drawString(ResourceRegistry.JelloLightFont14, x, y, caption, RenderUtil2.applyAlpha(TEXT, 0.5F * alpha));
        RenderUtil.drawString(ResourceRegistry.JelloLightFont25, x, y + 16.0F, value, RenderUtil2.applyAlpha(TEXT, 0.8F * alpha));
    }

    /** Section heading inside a content column (Light 25 at 60 %, same as MapPanel's "Waypoints"). */
    public static void heading(float x, float y, String text, float alpha) {
        RenderUtil.drawString(ResourceRegistry.JelloLightFont25, x, y, text, RenderUtil2.applyAlpha(TEXT, 0.6F * alpha));
    }

    /** Light 14 note at 50 % (the one-line "why" under disabled things). */
    public static void note(float x, float y, String text, float alpha) {
        RenderUtil.drawString(ResourceRegistry.JelloLightFont14, x, y, text, RenderUtil2.applyAlpha(TEXT, 0.5F * alpha));
    }

    /** Horizontal 1 px rule at 5 %, like WaypointPanel's separator. */
    public static void rule(float x, float y, float width, float alpha) {
        RenderUtil.drawRoundedRect(x, y, x + width, y + 1.0F, RenderUtil2.applyAlpha(TEXT, 0.05F * alpha));
    }

    /** Joins the known parts with " · ", skipping empty ones and "-" (unknown). */
    public static String join(String... parts) {
        StringBuilder out = new StringBuilder();
        for (String part : parts) {
            if (part != null && !part.isEmpty() && !part.equals("-")) {
                if (!out.isEmpty()) {
                    out.append(" · ");
                }
                out.append(part);
            }
        }
        return out.toString();
    }

    /** The backend's process name in words: "Custom Goal GoalXZ{x=1,z=2}" is "of the way", "Mine" is "mining". */
    public static String processLabel(String process) {
        String p = process.toLowerCase(java.util.Locale.ROOT);
        if (p.isEmpty() || p.contains("goal") || p.contains("get to block") || p.contains("gettoblock")) {
            return "of the way";
        } else if (p.contains("mine")) {
            return "mining";
        } else if (p.contains("follow")) {
            return "following";
        } else if (p.contains("explore")) {
            return "exploring";
        } else if (p.contains("elytra")) {
            return "flying";
        }
        int brace = p.indexOf('{');
        return brace > 0 ? p.substring(0, brace).trim() : p;
    }

    /** Cuts text to fit maxWidth, ending in "...". */
    public static String fit(TrueTypeFont font, String text, int maxWidth) {
        if (font.getWidth(text) <= maxWidth) {
            return text;
        }
        String cut = text;
        while (!cut.isEmpty() && font.getWidth(cut + "...") > maxWidth) {
            cut = cut.substring(0, cut.length() - 1);
        }
        return cut + "...";
    }

    /** "now", "4m ago", "2h ago", "3d ago". */
    public static String ago(long atMs) {
        long seconds = Math.max(0L, (System.currentTimeMillis() - atMs) / 1000L);
        if (seconds < 60L) {
            return "now";
        } else if (seconds < 3600L) {
            return seconds / 60L + "m ago";
        } else if (seconds < 86400L) {
            return seconds / 3600L + "h ago";
        }
        return seconds / 86400L + "d ago";
    }

    /** Vanilla item icon (accepted 26.x look, plan section 9) at the given size. */
    public static void item(ItemStack stack, int x, int y, int size) {
        if (!stack.isEmpty()) {
            RenderUtil.drawItem(stack, x, y, size, size);
        }
    }
}
