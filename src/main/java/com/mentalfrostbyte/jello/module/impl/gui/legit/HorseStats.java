package com.mentalfrostbyte.jello.module.impl.gui.legit;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.camel.Camel;
import net.minecraft.world.entity.animal.equine.AbstractChestedHorse;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.animal.equine.Llama;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Speed, jump height and health of the mount you look at (a card) or ride (one line above the jump bar). All three come
 * from the attributes and health the server already sends for any mob in sight; the look check stops at blocks.
 */
public class HorseStats extends Module {
    static final String LOOKING = "When looking at it";
    static final String RIDING = "While riding";
    static final String UNIT = "Speed unit";
    static final String COMPARE = "Compare bars";
    static final String SPEED = "Speed";
    static final String JUMP = "Jump height";
    static final String HEALTH = "Health";
    static final String OTHERS = "Donkeys, mules, llamas";
    static final String BACKGROUND = "Background";

    private static final double LOOK_RANGE = 8.0;
    /** Blocks per second for one point of the movement speed attribute, ridden. */
    private static final double BLOCKS_PER_SECOND = 42.157787584;
    /** The best a bred horse can have; the compare bars are full there. */
    private static final double BEST_SPEED = 0.3375 * BLOCKS_PER_SECOND;
    private static final double BEST_JUMP = 5.29;
    private static final float BEST_HEALTH = 30.0F;

    private static final int CARD_WIDTH = 236;
    private static final int LINE_WIDTH = 270;

    /** One mount's readings; a negative jump means the mount cannot jump for you. */
    record Stats(String title, double speed, double jump, float health) {
    }

    public HorseStats() {
        super(ModuleCategory.GUI, "Horse Stats", "Speed, jump height and health of a horse");
        this.registerSetting(new BooleanSetting(LOOKING, "A card for the mount under your crosshair", true));
        this.registerSetting(new BooleanSetting(RIDING, "One line above the jump bar while you ride", true));
        this.registerSetting(new ModeSetting(UNIT, "How speed is written", 0, "blocks/s", "km/h"));
        this.registerSetting(new BooleanSetting(COMPARE, "Bars against the best horse there can be", true));
        this.registerSetting(new BooleanSetting(SPEED, "Show speed", true));
        this.registerSetting(new BooleanSetting(JUMP, "Show jump height", true));
        this.registerSetting(new BooleanSetting(HEALTH, "Show health, in hearts", true));
        this.registerSetting(new BooleanSetting(OTHERS, "Also for donkeys, mules, llamas and camels", true));
        this.registerSetting(new BooleanSetting(BACKGROUND, "Draw the translucent box behind the text", true));
        HudRegistry.register(new Card(this));
        this.rideLine = new RideLine(this);
        HudRegistry.register(this.rideLine);
    }

    private final RideLine rideLine;

    /** How far above the bottom edge the riding line reaches, in window pixels; 0 while it is not up. */
    public int rideLineTop() {
        if (!LegitHud.live(this) || this.ridden() == null && !LegitHud.editing()) {
            return 0;
        }
        return this.rideLine.defaultOffsetY() + this.rideLine.size().height();
    }

    /** Blocks a horse jumps with this jump strength (the usual fitted curve). */
    public static double jumpHeight(double strength) {
        return -0.1817584952 * strength * strength * strength + 3.689713992 * strength * strength
                + 2.128599134 * strength - 0.343930367;
    }

    private boolean counts(Entity entity) {
        if (!(entity instanceof AbstractHorse)) {
            return false;
        }
        return this.getBooleanValueFromSettingName(OTHERS)
                || !(entity instanceof AbstractChestedHorse || entity instanceof Camel);
    }

    private Stats read(AbstractHorse horse) {
        boolean jumps = !(horse instanceof Llama || horse instanceof Camel);
        return new Stats(horse.getName().getString(),
                horse.getAttributeValue(Attributes.MOVEMENT_SPEED) * BLOCKS_PER_SECOND,
                jumps ? jumpHeight(horse.getAttributeValue(Attributes.JUMP_STRENGTH)) : -1.0,
                horse.getHealth());
    }

    private @Nullable Stats ridden() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !this.getBooleanValueFromSettingName(RIDING)) {
            return null;
        }
        Entity vehicle = mc.player.getVehicle();
        return vehicle != null && this.counts(vehicle) ? this.read((AbstractHorse) vehicle) : null;
    }

    /** The nearest mount on the look line within {@link #LOOK_RANGE}, with nothing solid in front of it. */
    private @Nullable Stats looked() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || !this.getBooleanValueFromSettingName(LOOKING)) {
            return null;
        }
        Vec3 eye = mc.player.getEyePosition();
        Vec3 end = eye.add(mc.player.getViewVector(1.0F).scale(LOOK_RANGE));
        HitResult block = mc.level.clip(new ClipContext(eye, end, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, mc.player));
        double reach = block.getType() == HitResult.Type.MISS ? LOOK_RANGE * LOOK_RANGE : block.getLocation().distanceToSqr(eye);

        AbstractHorse found = null;
        for (Entity entity : mc.level.getEntities(mc.player, mc.player.getBoundingBox().inflate(LOOK_RANGE))) {
            if (entity == mc.player.getVehicle() || !this.counts(entity) || entity.isInvisible()) {
                continue;
            }
            Vec3 hit = entity.getBoundingBox().inflate(0.1).clip(eye, end).orElse(null);
            if (hit != null && hit.distanceToSqr(eye) < reach) {
                reach = hit.distanceToSqr(eye);
                found = (AbstractHorse) entity;
            }
        }
        return found == null ? null : this.read(found);
    }

    /** {label, value, fraction} of each shown stat. */
    private record Cell(String label, String value, String unit, float fraction, boolean heart) {
    }

    private List<Cell> cells(Stats stats) {
        List<Cell> cells = new ArrayList<>(3);
        if (this.getBooleanValueFromSettingName(SPEED)) {
            boolean kmh = "km/h".equals(this.getStringSettingValueByName(UNIT));
            double speed = kmh ? stats.speed() * 3.6 : stats.speed();
            cells.add(new Cell(JelloText.t("modtext.horsestats.speed", "Speed"), one(speed), kmh ? "km/h" : JelloText.t("modtext.horsestats.blocksPerSecond", "blocks/s"), (float) (stats.speed() / BEST_SPEED), false));
        }
        if (this.getBooleanValueFromSettingName(JUMP) && stats.jump() >= 0.0) {
            cells.add(new Cell(JelloText.t("modtext.horsestats.jump", "Jump"), one(stats.jump()), JelloText.t("modtext.horsestats.blocks", "blocks"), (float) (stats.jump() / BEST_JUMP), false));
        }
        if (this.getBooleanValueFromSettingName(HEALTH)) {
            cells.add(new Cell(JelloText.t("modtext.horsestats.health", "Health"), one(stats.health() / 2.0F), "", stats.health() / BEST_HEALTH, true));
        }
        return cells;
    }

    private static String one(double value) {
        String text = String.format(Locale.ROOT, "%.1f", value);
        return text.endsWith(".0") ? text.substring(0, text.length() - 2) : text;
    }

    private static Stats sample() {
        return new Stats(JelloText.t("modtext.horsestats.sampleHorse", "Horse"), 11.2, 4.1, 27.0F);
    }

    private static final class Card extends BoxElement<Stats> {
        private final HorseStats owner;

        Card(HorseStats owner) {
            super(owner, "legit.horse", Anchor.CENTER);
            this.owner = owner;
        }

        /** Right of the crosshair. */
        @Override
        public int defaultOffsetX() {
            return 130 + CARD_WIDTH / 2;
        }

        @Override
        public int defaultOffsetY() {
            return -30;
        }

        @Override
        protected @Nullable Stats live() {
            return this.owner.looked();
        }

        @Override
        protected Stats sample() {
            return sample();
        }

        private int rowHeight() {
            return this.owner.getBooleanValueFromSettingName(COMPARE) ? 28 : 22;
        }

        @Override
        protected Size measure(Stats stats) {
            return new Size(CARD_WIDTH, 6 + 25 + this.owner.cells(stats).size() * this.rowHeight() + 7);
        }

        @Override
        protected void paint(Stats stats, Size size) {
            if (this.owner.getBooleanValueFromSettingName(BACKGROUND)) {
                LegitHud.box(0, 0, size.width(), size.height(), 1.0F);
            }
            float height = HudUx.height(HudUx.LIGHT18);
            float y = 6;
            HudUx.textFit(HudUx.LIGHT18, 10, y + (22 - height) / 2.0F, stats.title(), CARD_WIDTH - 20, LegitHud.TEXT);
            y += 25;
            boolean compare = this.owner.getBooleanValueFromSettingName(COMPARE);
            for (Cell cell : this.owner.cells(stats)) {
                float textY = y + (22 - height) / 2.0F;
                HudUx.text(HudUx.LIGHT18, 10, textY, cell.label(), LegitHud.LABEL);
                float x = 10 + 58 + 6;
                HudUx.tabular(HudUx.LIGHT18, x, textY, cell.value(), LegitHud.TEXT);
                x += HudUx.tabularWidth(HudUx.LIGHT18, cell.value()) + 4;
                if (!cell.unit().isEmpty()) {
                    HudUx.text(HudUx.LIGHT18, x, textY, cell.unit(), LegitHud.LABEL);
                } else if (cell.heart()) {
                    heart(x + 2, y + 4, 14);
                }
                if (compare) {
                    LegitHud.bar(10, y + 22, CARD_WIDTH - 20, cell.fraction(), 0.33F, 1.0F);
                }
                y += this.rowHeight();
            }
        }
    }

    /** A small heart drawn in shapes: the Jello fonts have no heart glyph. */
    private static void heart(float x, float y, float size) {
        int color = 0xFFFF5555;
        float r = size * 0.27F;
        HudUx.circle(x + size * 0.28F, y + size * 0.34F, r, color);
        HudUx.circle(x + size * 0.72F, y + size * 0.34F, r, color);
        HudUx.convex(new float[]{x + size * 0.03F, y + size * 0.42F, x + size * 0.97F, y + size * 0.42F, x + size * 0.5F, y + size * 0.95F}, color);
    }

    private static final class RideLine extends BoxElement<Stats> {
        private final HorseStats owner;

        RideLine(HorseStats owner) {
            super(owner, "legit.horse_ride", Anchor.BOTTOM_CENTER);
            this.owner = owner;
        }

        @Override
        public String displayName() {
            return JelloText.t("modtext.horsestats.ridingName", "{0} (riding)", "Horse Stats");
        }

        @Override
        public int defaultOffsetX() {
            return 0;
        }

        /** Above the mount's hearts, the jump bar and the Saturation box. */
        @Override
        public int defaultOffsetY() {
            return (int) Math.round(87 * Minecraft.getInstance().getWindow().getGuiScale());
        }

        @Override
        protected @Nullable Stats live() {
            return this.owner.ridden();
        }

        @Override
        protected Stats sample() {
            return sample();
        }

        private int contentWidth(List<Cell> cells) {
            int width = 0;
            for (Cell cell : cells) {
                width += (width > 0 ? 13 : 0) + HudUx.width(HudUx.LIGHT18, cell.label()) + 5
                        + HudUx.tabularWidth(HudUx.LIGHT18, cell.value());
            }
            return width;
        }

        @Override
        protected Size measure(Stats stats) {
            return new Size(Math.max(LINE_WIDTH, this.contentWidth(this.owner.cells(stats)) + 24), 30);
        }

        @Override
        protected void paint(Stats stats, Size size) {
            if (this.owner.getBooleanValueFromSettingName(BACKGROUND)) {
                LegitHud.box(0, 0, size.width(), size.height(), 1.0F);
            }
            List<Cell> cells = this.owner.cells(stats);
            float x = (size.width() - this.contentWidth(cells)) / 2.0F;
            float textY = (size.height() - HudUx.height(HudUx.LIGHT18)) / 2.0F;
            for (Cell cell : cells) {
                HudUx.text(HudUx.LIGHT18, x, textY, cell.label(), LegitHud.LABEL);
                x += HudUx.width(HudUx.LIGHT18, cell.label()) + 5;
                HudUx.tabular(HudUx.LIGHT18, x, textY, cell.value(), LegitHud.TEXT);
                x += HudUx.tabularWidth(HudUx.LIGHT18, cell.value()) + 13;
            }
        }
    }
}
