package com.mentalfrostbyte.jello.gui.impl.jello.via;

import com.mentalfrostbyte.jello.compat.via.TargetVersion;

import java.util.ArrayList;
import java.util.List;

/**
 * Where the Jello Portal goes in the multiplayer screen's header, and which versions its slider offers. Pure
 * functions (no game state), unit-tested.
 * <p>Upstream {@code JelloPortalScreen} (1.16.4, multiplayer screen width {@code w}): title at {@code w/2 - 146},
 * "Jello Portal:" at {@code w/2 - 30} (y 13, shadowed), a 114 px slider at {@code w/2 + 40}, y 7. Those offsets are
 * kept. New on 26.3: other mods put buttons in the same header (ViaFabricPlus' own 98 px "ViaFabricPlus" button sits
 * top right by default), so the group slides left to stay clear of them, dropping the title, then the label, when
 * the header is too narrow.
 */
public final class PortalLayout {
    public static final int SLIDER_Y = 7;
    public static final int TEXT_Y = 13;
    public static final int SLIDER_WIDTH = 114;
    public static final int SLIDER_HEIGHT = 20;
    /** Upstream offsets relative to the slider's x. */
    static final int LABEL_OFFSET = 70;
    static final int TITLE_OFFSET = 186;
    static final int GAP = 4;
    static final int EDGE = 4;
    static final int MIN_SLIDER_WIDTH = 60;

    private PortalLayout() {
    }

    /** A header widget the portal has to keep clear of. */
    public record Box(int x, int y, int width, int height) {
    }

    public record Placement(int sliderX, int sliderWidth, int labelX, int titleX, boolean showSlider, boolean showLabel,
                            boolean showTitle) {
    }

    /**
     * @param width       screen width (GUI px)
     * @param titleWidth  width of the screen title text
     * @param labelWidth  width of "Jello Portal:"
     * @param obstacles   other widgets in the header band (anything left of centre bounds the group from the left,
     *                    anything right of it from the right)
     */
    public static Placement compute(int width, int titleWidth, int labelWidth, List<Box> obstacles) {
        int left = EDGE;
        int right = width - EDGE;
        int centre = width / 2;
        for (Box box : obstacles) {
            if (box.x() + box.width() / 2 >= centre) {
                right = Math.min(right, box.x() - GAP);
            } else {
                left = Math.max(left, box.x() + box.width() + GAP);
            }
        }

        int sliderX = Math.min(centre + 40, right - SLIDER_WIDTH);
        int sliderWidth = SLIDER_WIDTH;
        if (sliderX < left) {
            sliderX = left;
            sliderWidth = Math.min(SLIDER_WIDTH, right - left);
        }
        boolean showSlider = sliderWidth >= MIN_SLIDER_WIDTH;

        int labelX = sliderX - LABEL_OFFSET;
        boolean showLabel = showSlider && labelX >= left && labelX + labelWidth <= sliderX - GAP / 2;
        int titleX = sliderX - TITLE_OFFSET;
        boolean showTitle = !showSlider || (titleX >= left && titleX + titleWidth <= (showLabel ? labelX : sliderX) - GAP);
        if (!showSlider) {
            titleX = centre - titleWidth / 2;
        }
        return new Placement(sliderX, sliderWidth, labelX, titleX, showSlider, showLabel, showTitle);
    }

    /**
     * The slider's stops, oldest first: every netty-era release (1.7.2 to native, like upstream's 1.8 to 1.16.4
     * slider) plus auto-detect when ViaFabricPlus offers it. Classic, alpha, beta, pre-netty and April Fools versions
     * stay in ViaFabricPlus' own screen; if one of them is the current choice it gets a stop too, so opening the
     * screen never changes the user's selection.
     */
    public static List<TargetVersion> sliderVersions(List<TargetVersion> available, TargetVersion current) {
        List<TargetVersion> stops = new ArrayList<>();
        for (TargetVersion version : available) {
            if (version.era() == TargetVersion.Era.RELEASE || version.isAutoDetect()) {
                stops.add(version);
            }
        }
        if (!stops.contains(current)) {
            stops.add(current);
        }
        if (!stops.contains(TargetVersion.NATIVE)) {
            stops.add(TargetVersion.NATIVE);
        }
        stops.sort(null);
        return List.copyOf(stops);
    }
}
