package com.mentalfrostbyte.jello.module.impl.gui.b5hud;

import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.gui.host.SigmaClock;
import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.hud.SigmaHudElement;
import com.mentalfrostbyte.jello.hud.ui6.HudLook;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.gui.legit.LegitHud;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.Locale;
import com.mentalfrostbyte.compat.MthCompat;

/**
 * Flight HUD (beta 5, board 02): only while you glide with an elytra. Speed and height on either side of the crosshair,
 * a pitch ladder with a marker for where you are really heading, and a gear strip above the hotbar with rockets, elytra
 * wear and time to the ground. Fades out a moment after you land.
 *
 * <p>Speed and climb come from how far you moved last tick, the ground from a ray straight down every few ticks; nothing
 * scans the world every frame.
 */
public class FlightHud extends Module {
    static final String LADDER = "Pitch ladder";
    static final String MARKER = "Heading marker";
    static final String GEAR = "Gear strip";
    static final String UNIT = "Speed unit";

    /** Pixels per degree of the pitch ladder (the board's spacing: 80 px between the 10° lines). */
    static final float PX_PER_DEGREE = 8.0F;
    private static final long FADE_MS = 600L;
    private static final int MAIN_WIDTH = 820;
    private static final int MAIN_HEIGHT = 330;
    private static final double GROUND_REACH = 384.0;

    /** Smoothed readings, updated each tick while gliding. */
    private double speed;
    private double climb;
    private double horizontal;
    private int aboveGround = -1;
    private int ticks;
    private boolean gliding;
    private long landedAt;

    public FlightHud() {
        super(ModuleCategory.GUI, "Flight HUD", "Speed, height, a pitch ladder and elytra wear while you glide");
        this.registerSetting(new BooleanSetting(LADDER, "Lines every 10 degrees of pitch around the crosshair", true));
        this.registerSetting(new BooleanSetting(MARKER, "A ring where you are really heading", true));
        this.registerSetting(new BooleanSetting(GEAR, "Rockets, elytra wear and time to the ground above the hotbar", true));
        this.registerSetting(new ModeSetting(UNIT, "How speed is written", 0, "blocks/s and km/h", "blocks/s", "km/h"));
        HudRegistry.register(new Main(this));
        HudRegistry.register(new Gear(this));
    }

    @Override
    public void onDisable() {
        this.gliding = false;
        this.landedAt = 0L;
        super.onDisable();
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            return;
        }
        boolean now = player.isFallFlying();
        if (this.gliding && !now) {
            this.landedAt = SigmaClock.millis();
        }
        this.gliding = now;
        if (!now) {
            return;
        }
        double dx = (player.getX() - player.xo) * 20.0;
        double dy = (player.getY() - player.yo) * 20.0;
        double dz = (player.getZ() - player.zo) * 20.0;
        double horizontalNow = Math.sqrt(dx * dx + dz * dz);
        this.horizontal = smooth(this.horizontal, horizontalNow);
        this.speed = smooth(this.speed, Math.sqrt(horizontalNow * horizontalNow + dy * dy));
        this.climb = smooth(this.climb, dy);
        if (this.ticks++ % 5 == 0) {
            Vec3 from = player.position();
            HitResult hit = mc.level.clip(new ClipContext(from, from.subtract(0.0, GROUND_REACH, 0.0), ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.ANY, player));
            this.aboveGround = hit.getType() == HitResult.Type.MISS ? -1 : (int) Math.floor(from.y - hit.getLocation().y);
        }
    }

    private static double smooth(double old, double now) {
        return old + (now - old) * 0.35;
    }

    /** 1 while gliding, fading to 0 over a moment after landing; 0 otherwise. */
    float visibility() {
        if (this.gliding) {
            return 1.0F;
        }
        if (this.landedAt == 0L) {
            return 0.0F;
        }
        return 1.0F - Math.min(1.0F, (SigmaClock.millis() - this.landedAt) / (float) FADE_MS);
    }

    /** Horizontal distance per block of height lost, or NaN while not sinking. */
    static double glideRatio(double horizontal, double climb) {
        return climb < -0.1 ? horizontal / -climb : Double.NaN;
    }

    /** Seconds until the ground at this sink rate, or -1 while not sinking or with no ground below. */
    static int secondsToGround(int aboveGround, double climb) {
        return aboveGround < 0 || climb > -0.1 ? -1 : (int) Math.ceil(aboveGround / -climb);
    }

    /** The y of the pitch line {@code angle} (degrees up), with the view pitched {@code viewUp} degrees up, around {@code cy}. */
    static float ladderY(float cy, float viewUp, float angle) {
        return cy - (angle - viewUp) * PX_PER_DEGREE;
    }

    static String one(double value) {
        return String.format(Locale.ROOT, "%.1f", value);
    }

    private String speedLine() {
        String unit = this.getStringSettingValueByName(UNIT);
        String kmh = JelloText.t("b5hud.flight.kmh", "{0} km/h", Math.round(this.speed * 3.6));
        String bps = JelloText.t("b5hud.flight.bps", "blocks/s");
        return switch (unit) {
            case "km/h" -> kmh;
            case "blocks/s" -> bps;
            default -> bps + " · " + kmh;
        };
    }

    private String speedValue() {
        return "km/h".equals(this.getStringSettingValueByName(UNIT)) ? Long.toString(Math.round(this.speed * 3.6)) : one(this.speed);
    }

    /** Text with its top at y, in a face and size the HUD fonts have no ready-made size for. */
    private static void text(Ui6Font face, float size, float x, float y, String text, int color, Ui6Canvas.Align align) {
        HudUx.canvas().text(face, text, x, y, size, color, align);
    }

    private static float lineHeight(Ui6Font face, float size) {
        return HudUx.canvas().lineHeight(face, size);
    }

    /** Speed and height either side, the pitch ladder and the heading marker, centred on the crosshair. */
    private static final class Main implements SigmaHudElement {
        private final FlightHud owner;

        Main(FlightHud owner) {
            this.owner = owner;
        }

        @Override
        public String id() {
            return "b5.flight_hud";
        }

        @Override
        public String displayName() {
            return "Flight HUD";
        }

        @Override
        public Anchor defaultAnchor() {
            return Anchor.CENTER;
        }

        @Override
        public int defaultOffsetX() {
            return 0;
        }

        @Override
        public int defaultOffsetY() {
            return 0;
        }

        @Override
        public boolean isVisible() {
            return LegitHud.live(this.owner) && (this.owner.visibility() > 0.0F || LegitHud.editing());
        }

        @Override
        public boolean hideInDebug() {
            return true;
        }

        @Override
        public Size size() {
            return new Size(MAIN_WIDTH, MAIN_HEIGHT);
        }

        @Override
        public void render(float partialTicks) {
            float alpha = this.owner.visibility();
            if (alpha <= 0.0F && LegitHud.editing()) {
                this.renderPreview(partialTicks);
                return;
            }
            LocalPlayer player = Minecraft.getInstance().player;
            if (alpha <= 0.0F || player == null) {
                return;
            }
            float viewUp = -player.getViewXRot(partialTicks);
            float viewYaw = player.getViewYRot(partialTicks);
            Vec3 motion = player.getDeltaMovement();
            double flat = Math.sqrt(motion.x * motion.x + motion.z * motion.z);
            boolean moving = motion.lengthSqr() > 1.0E-4;
            float headingUp = moving ? (float) Math.toDegrees(Math.atan2(motion.y, flat)) : viewUp;
            float headingYaw = moving ? (float) Math.toDegrees(Math.atan2(-motion.x, motion.z)) : viewYaw;
            this.draw(alpha, viewUp, Mth.wrapDegrees(headingYaw - viewYaw), headingUp, this.owner.speedValue(), this.owner.speedLine(),
                    this.owner.climb, (int) Math.floor(player.getY()), this.owner.aboveGround,
                    glideRatio(this.owner.horizontal, this.owner.climb));
        }

        @Override
        public void renderPreview(float partialTicks) {
            this.draw(1.0F, -8.0F, 0.0F, -3.5F, "38.4", JelloText.t("b5hud.flight.bps", "blocks/s") + " · 138 km/h", 2.0, 142, 63, 9.6);
        }

        private void draw(float alpha, float viewUp, float headingYaw, float headingUp, String speed, String speedLine,
                          double climb, int y, int above, double glide) {
            HudUx.frame(() -> {
                float cx = MAIN_WIDTH / 2.0F;
                float cy = MAIN_HEIGHT / 2.0F;
                int white = HudUx.alpha(0xFFFFFFFF, alpha);
                int soft = HudUx.alpha(0xCCFFFFFF, alpha);
                int lines = HudUx.alpha(0xBFFFFFFF, alpha);
                Ui6Font light = HudLook.text();
                Ui6Font strong = HudLook.strong();
                if (this.owner.getBooleanValueFromSettingName(LADDER)) {
                    HudUx.clip(cx - 200, 0, 400, MAIN_HEIGHT);
                    int first = (int) Math.floor((viewUp - 20.0F) / 10.0F) * 10;
                    for (int angle = Math.max(-90, first); angle <= Math.min(90, first + 50); angle += 10) {
                        float ly = ladderY(cy, viewUp, angle);
                        // as board 02: the rungs near the crosshair, from about two above it to one below
                        if (ly < cy - 160 || ly > cy + 85) {
                            continue;
                        }
                        if (angle == 0) {
                            HudUx.line(cx - 160, ly, cx - 50, ly, 2.5F, white, false);
                            HudUx.line(cx + 50, ly, cx + 160, ly, 2.5F, white, false);
                            continue;
                        }
                        if (angle > 0) {
                            HudUx.line(cx - 140, ly, cx - 60, ly, 2.0F, lines, false);
                            HudUx.line(cx + 60, ly, cx + 140, ly, 2.0F, lines, false);
                        } else {
                            for (float x = 0; x < 80; x += 14) {
                                float end = Math.min(80, x + 8);
                                HudUx.line(cx - 140 + x, ly, cx - 140 + end, ly, 2.0F, lines, false);
                                HudUx.line(cx + 60 + x, ly, cx + 60 + end, ly, 2.0F, lines, false);
                            }
                        }
                        String label = (angle > 0 ? "+" : "−") + Math.abs(angle);
                        float th = lineHeight(light, 14.0F);
                        text(light, 14.0F, cx - 146, ly - th / 2.0F, label, soft, Ui6Canvas.Align.RIGHT);
                        text(light, 14.0F, cx + 150, ly - th / 2.0F, label, soft, Ui6Canvas.Align.LEFT);
                    }
                    HudUx.unclip();
                }
                if (this.owner.getBooleanValueFromSettingName(MARKER)) {
                    float mx = MthCompat.clamp(cx + headingYaw * PX_PER_DEGREE, cx - 180, cx + 180);
                    float my = MthCompat.clamp(ladderY(cy, viewUp, headingUp), 20, MAIN_HEIGHT - 20);
                    HudUx.canvas().ring(mx, my, 10.25F, 2.5F, white);
                    HudUx.line(mx - 18, my, mx - 9, my, 2.5F, white, false);
                    HudUx.line(mx + 9, my, mx + 18, my, 2.5F, white, false);
                    HudUx.line(mx, my - 18, mx, my - 9, 2.5F, white, false);
                }
                String pitch = (viewUp < -0.5F ? "−" : "") + Math.round(Math.abs(viewUp)) + "°";
                text(light, 17.0F, cx, cy + 20, pitch, white, Ui6Canvas.Align.CENTER);

                // speed on the left, height on the right (the board's tapes)
                float top = cy - 70;
                float leftX = cx - 320;
                float rightX = cx + 280;
                float small = lineHeight(light, 15.0F);
                float big = lineHeight(strong, 34.0F);
                text(light, 15.0F, leftX, top, JelloText.t("b5hud.flight.speed", "Speed"), soft, Ui6Canvas.Align.CENTER);
                text(strong, 34.0F, leftX, top + small, speed, white, Ui6Canvas.Align.CENTER);
                text(light, 15.0F, leftX, top + small + big, speedLine, soft, Ui6Canvas.Align.CENTER);
                String trend = climb > 0.3 ? JelloText.t("b5hud.flight.climbing", "climbing")
                        : climb < -8.0 ? JelloText.t("b5hud.flight.diving", "diving") : null;
                if (trend != null) {
                    int color = HudUx.alpha(climb > 0 ? 0xFF72C95C : 0xFFFFAA55, alpha);
                    float ty = top + small * 2 + big + 6;
                    float tw = HudUx.canvas().textWidth(light, trend, 15.0F);
                    float ax = leftX - (tw + 14) / 2.0F;
                    float mid = ty + small / 2.0F;
                    if (climb > 0) {
                        HudUx.convex(new float[]{ax, mid + 4, ax + 10, mid + 4, ax + 5, mid - 5}, color);
                    } else {
                        HudUx.convex(new float[]{ax, mid - 4, ax + 5, mid + 5, ax + 10, mid - 4}, color);
                    }
                    text(light, 15.0F, ax + 14, ty, trend, color, Ui6Canvas.Align.LEFT);
                }
                text(light, 15.0F, rightX, top, JelloText.t("b5hud.flight.height", "Height"), soft, Ui6Canvas.Align.CENTER);
                text(strong, 34.0F, rightX, top + small, "Y " + y, white, Ui6Canvas.Align.CENTER);
                String ground = above < 0 ? JelloText.t("b5hud.flight.noGround", "no ground below")
                        : JelloText.t("b5hud.flight.aboveGround", "{0} above ground", above);
                text(light, 15.0F, rightX, top + small + big, ground, soft, Ui6Canvas.Align.CENTER);
                if (!Double.isNaN(glide)) {
                    text(light, 15.0F, rightX, top + small * 2 + big + 6, JelloText.t("b5hud.flight.glide", "Glide {0} : 1", one(glide)),
                            soft, Ui6Canvas.Align.CENTER);
                }
            });
        }
    }

    /** Rockets, elytra wear and time to the ground, above the hotbar. */
    private static final class Gear implements SigmaHudElement {
        private static final int HEIGHT = 44;
        private final FlightHud owner;

        Gear(FlightHud owner) {
            this.owner = owner;
        }

        @Override
        public String id() {
            return "b5.flight_gear";
        }

        @Override
        public String displayName() {
            return JelloText.t("modtext.flighthud.gearName", "{0} (gear)", "Flight HUD");
        }

        @Override
        public Anchor defaultAnchor() {
            return Anchor.BOTTOM_CENTER;
        }

        @Override
        public int defaultOffsetX() {
            return 0;
        }

        @Override
        public int defaultOffsetY() {
            return 168;
        }

        @Override
        public boolean isVisible() {
            return LegitHud.live(this.owner) && this.owner.getBooleanValueFromSettingName(GEAR)
                    && (this.owner.visibility() > 0.0F || LegitHud.editing());
        }

        @Override
        public boolean hideInDebug() {
            return true;
        }

        private record Reading(int rockets, int durability, int max, int seconds) {
        }

        /** What the HUD editor shows while you are not gliding: board 02. */
        private static final Reading SAMPLE = new Reading(23, 312, 432, 14);

        private Reading shown() {
            return this.owner.visibility() <= 0.0F && LegitHud.editing() ? SAMPLE : this.read();
        }

        private Reading read() {
            LocalPlayer player = Minecraft.getInstance().player;
            if (player == null) {
                return SAMPLE;
            }
            Inventory inventory = player.getInventory();
            int rockets = 0;
            for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
                ItemStack stack = inventory.getItem(slot);
                if (stack.is(Items.FIREWORK_ROCKET)) {
                    rockets += stack.getCount();
                }
            }
            ItemStack chest = player.getItemBySlot(EquipmentSlot.CHEST);
            int max = chest.isDamageableItem() && chest.has(DataComponents.GLIDER) ? chest.getMaxDamage() : 0;
            int durability = max > 0 ? max - chest.getDamageValue() : 0;
            return new Reading(rockets, durability, max, secondsToGround(this.owner.aboveGround, this.owner.climb));
        }

        private String groundText(Reading reading) {
            return reading.seconds() < 0 ? JelloText.t("b5hud.flight.groundNone", "Ground —")
                    : JelloText.t("b5hud.flight.groundIn", "Ground in {0} s", reading.seconds());
        }

        private float width(Reading reading) {
            float w = 18 + 24 + 10 + HudUx.width(HudUx.LIGHT18, this.rocketsText(reading)) + 26;
            if (reading.max() > 0) {
                w += 24 + 10 + HudUx.width(HudUx.LIGHT18, this.elytraText(reading)) + 10 + 120 + 26;
            }
            return w + HudUx.width(HudUx.LIGHT18, this.groundText(reading)) + 18;
        }

        private String rocketsText(Reading reading) {
            return JelloText.t("b5hud.flight.rockets", "{0} rockets", reading.rockets());
        }

        private String elytraText(Reading reading) {
            return JelloText.t("b5hud.flight.elytra", "Elytra {0} / {1}", reading.durability(), reading.max());
        }

        @Override
        public Size size() {
            return new Size((int) Math.ceil(this.width(this.shown())), HEIGHT);
        }

        @Override
        public void render(float partialTicks) {
            float alpha = this.owner.visibility();
            if (alpha <= 0.0F && LegitHud.editing()) {
                this.renderPreview(partialTicks);
            } else if (alpha > 0.0F) {
                this.draw(this.read(), alpha);
            }
        }

        @Override
        public void renderPreview(float partialTicks) {
            this.draw(SAMPLE, 1.0F);
        }

        private void draw(Reading reading, float alpha) {
            float w = this.width(reading);
            HudUx.frame(() -> {
                LegitHud.box(0, 0, w, HEIGHT, alpha);
                int white = HudUx.alpha(0xFFFFFFFF, alpha);
                float textY = (HEIGHT - HudUx.height(HudUx.LIGHT18)) / 2.0F;
                float x = 18;
                HudUx.item(new ItemStack(Items.FIREWORK_ROCKET), x, 10, 24);
                x += 24 + 10;
                String rockets = this.rocketsText(reading);
                HudUx.text(HudUx.LIGHT18, x, textY, rockets, white);
                x += HudUx.width(HudUx.LIGHT18, rockets) + 26;
                if (reading.max() > 0) {
                    HudUx.item(new ItemStack(Items.ELYTRA), x, 10, 24);
                    x += 24 + 10;
                    String elytra = this.elytraText(reading);
                    HudUx.text(HudUx.LIGHT18, x, textY, elytra, white);
                    x += HudUx.width(HudUx.LIGHT18, elytra) + 10;
                    float fraction = (float) reading.durability() / reading.max();
                    HudUx.rect(x, HEIGHT / 2.0F - 2, 120, 4, HudUx.alpha(0x40FFFFFF, alpha));
                    HudUx.rect(x, HEIGHT / 2.0F - 2, 120 * fraction, 4,
                            HudUx.alpha(fraction < 0.15F ? 0xFFFFAA55 : 0xFFFFFFFF, alpha));
                    x += 120 + 26;
                }
                HudUx.text(HudUx.LIGHT18, x, textY, this.groundText(reading), white);
            });
        }
    }
}
