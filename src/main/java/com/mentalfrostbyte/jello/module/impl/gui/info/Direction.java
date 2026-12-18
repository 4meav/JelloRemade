package com.mentalfrostbyte.jello.module.impl.gui.info;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.hud.HudColumn;
import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.gui.legit.BoxElement;
import com.mentalfrostbyte.jello.module.impl.gui.legit.LegitHud;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import org.jspecify.annotations.Nullable;

import java.util.Locale;

/**
 * Which way you face. With yaw or pitch shown, a small box: "North  Yaw 180.0  Pitch 6.0"; with both off, the plain
 * line "North · towards -Z", which also says which coordinate grows as you walk (the axes the F3 screen names). Eight
 * directions or four. Off by default; legit-safe.
 */
public class Direction extends Module {
    static final String DIRECTIONS = "Directions";
    static final String YAW = "Show yaw";
    static final String PITCH = "Show pitch";
    static final String DECIMALS = "Decimals";
    static final String PITCH_BAR = "Bar for pitch";
    static final String BACKGROUND = "Background";

    /** Clockwise from south (yaw 0), every 45 degrees: name, then the axes you move along. */
    private static final String[][] EIGHT = {
            {"South", "+Z"}, {"South-west", "-X +Z"}, {"West", "-X"}, {"North-west", "-X -Z"},
            {"North", "-Z"}, {"North-east", "+X -Z"}, {"East", "+X"}, {"South-east", "+X +Z"}
    };

    private static String directionName(int index) {
        return switch (index) {
            case 0 -> JelloText.t("modtext.direction.south", "South");
            case 1 -> JelloText.t("modtext.direction.southwest", "South-west");
            case 2 -> JelloText.t("modtext.direction.west", "West");
            case 3 -> JelloText.t("modtext.direction.northwest", "North-west");
            case 4 -> JelloText.t("modtext.direction.north", "North");
            case 5 -> JelloText.t("modtext.direction.northeast", "North-east");
            case 6 -> JelloText.t("modtext.direction.east", "East");
            default -> JelloText.t("modtext.direction.southeast", "South-east");
        };
    }

    public Direction() {
        super(ModuleCategory.GUI, "Direction", "Shows which way you are facing");
        this.registerSetting(new ModeSetting(DIRECTIONS, "Eight directions, or only the four main ones", 0, "8", "4"));
        this.registerSetting(new BooleanSetting(YAW, "Show the yaw angle, -180 to 180", true));
        this.registerSetting(new BooleanSetting(PITCH, "Show the pitch angle, -90 to 90", true));
        this.registerSetting(new ModeSetting(DECIMALS, "Decimals of the angles", 1, "0", "1", "2"));
        this.registerSetting(new BooleanSetting(PITCH_BAR, "A bar showing how far up or down you look", false));
        this.registerSetting(new BooleanSetting(BACKGROUND, "Draw the translucent box behind the angles", true));
        HudRegistry.register(new Element());
    }

    private int index(float yaw) {
        return "4".equals(this.getStringSettingValueByName(DIRECTIONS))
                ? Math.floorMod(Math.round(yaw / 90.0F), 4) * 2
                : Math.floorMod(Math.round(yaw / 45.0F), 8);
    }

    private InfoText.Line line() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return null;
        }
        int index = this.index(Mth.wrapDegrees(mc.player.getYRot()));
        return InfoText.Line.of(directionName(index), JelloText.t("modtext.direction.towards", "· towards {0}", EIGHT[index][1]));
    }

    private String degrees(float value) {
        int decimals = Integer.parseInt(this.getStringSettingValueByName(DECIMALS));
        return String.format(Locale.ROOT, "%." + decimals + "f", value);
    }

    private record Angles(String name, @Nullable String yaw, @Nullable String pitch, float pitchDegrees) {
    }

    private Angles angles(String name, float yaw, float pitch) {
        return new Angles(name,
                this.getBooleanValueFromSettingName(YAW) ? this.degrees(yaw) : null,
                this.getBooleanValueFromSettingName(PITCH) ? this.degrees(pitch) : null,
                pitch);
    }

    private final class AnglesBox extends BoxElement<Angles> {
        private static final int NAME_GAP = 12;
        private static final int LABEL_GAP = 5;
        private static final int PAIR_GAP = 10;

        AnglesBox() {
            super(Direction.this, "sigma.direction", null);
        }

        @Override
        protected @Nullable Angles live() {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null) {
                return null;
            }
            float yaw = Mth.wrapDegrees(mc.player.getYRot());
            return angles(directionName(index(yaw)), yaw, Mth.wrapDegrees(mc.player.getXRot()));
        }

        @Override
        protected Angles sample() {
            return angles(JelloText.t("modtext.direction.north", "North"), 180.0F, 6.0F);
        }

        private int pair(String label, @Nullable String value) {
            return value == null ? 0
                    : PAIR_GAP + HudUx.width(HudUx.LIGHT18, label) + LABEL_GAP + HudUx.tabularWidth(HudUx.LIGHT18, value);
        }

        @Override
        protected Size measure(Angles angles) {
            int width = HudUx.width(HudUx.LIGHT18, angles.name()) + this.pair(JelloText.t("modtext.direction.yaw", "Yaw"), angles.yaw()) + this.pair(JelloText.t("modtext.direction.pitch", "Pitch"), angles.pitch());
            int height = 22 + (getBooleanValueFromSettingName(PITCH_BAR) ? 7 : 0);
            return new Size(width + NAME_GAP - PAIR_GAP + LegitHud.PAD * 2, height + LegitHud.PAD * 2);
        }

        @Override
        protected void paint(Angles angles, Size size) {
            if (getBooleanValueFromSettingName(BACKGROUND)) {
                LegitHud.box(0, 0, size.width(), size.height(), 1.0F);
            }
            float y = LegitHud.PAD + (22 - HudUx.height(HudUx.LIGHT18)) / 2.0F;
            float x = LegitHud.PAD;
            HudUx.text(HudUx.LIGHT18, x, y, angles.name(), LegitHud.TEXT);
            x += HudUx.width(HudUx.LIGHT18, angles.name()) + NAME_GAP - PAIR_GAP;
            x = this.draw(x, y, JelloText.t("modtext.direction.yaw", "Yaw"), angles.yaw());
            this.draw(x, y, JelloText.t("modtext.direction.pitch", "Pitch"), angles.pitch());
            if (getBooleanValueFromSettingName(PITCH_BAR)) {
                LegitHud.bar(LegitHud.PAD, LegitHud.PAD + 25, size.width() - LegitHud.PAD * 2, (angles.pitchDegrees() + 90.0F) / 180.0F, 0.0F, 1.0F);
            }
        }

        private float draw(float x, float y, String label, @Nullable String value) {
            if (value == null) {
                return x;
            }
            x += PAIR_GAP;
            HudUx.text(HudUx.LIGHT18, x, y, label, LegitHud.LABEL);
            x += HudUx.width(HudUx.LIGHT18, label) + LABEL_GAP;
            HudUx.tabular(HudUx.LIGHT18, x, y, value, LegitHud.TEXT);
            return x + HudUx.tabularWidth(HudUx.LIGHT18, value);
        }
    }

    /** The column member: the angles box while yaw or pitch shows, else the plain line. */
    private final class Element implements HudColumn.Member {
        private final InfoText plain = new InfoText(Direction.this, "sigma.direction", null, () -> 0, () -> 0, 20, 20, false,
                Direction.this::line, () -> InfoText.Line.of(JelloText.t("modtext.direction.north", "North"), JelloText.t("modtext.direction.towards", "· towards {0}", "-Z")));
        private final AnglesBox box = new AnglesBox();

        private HudColumn.Member current() {
            return getBooleanValueFromSettingName(YAW) || getBooleanValueFromSettingName(PITCH) ? this.box : this.plain;
        }

        @Override
        public String id() {
            return "sigma.direction";
        }

        @Override
        public String displayName() {
            return Direction.this.getName();
        }

        @Override
        public boolean isVisible() {
            return this.current().isVisible();
        }

        @Override
        public boolean hideInDebug() {
            return true;
        }

        @Override
        public Size size() {
            return this.current().size();
        }

        @Override
        public void render(float partialTicks) {
            this.current().render(partialTicks);
        }

        @Override
        public void renderPreview(float partialTicks) {
            this.current().renderPreview(partialTicks);
        }
    }
}
