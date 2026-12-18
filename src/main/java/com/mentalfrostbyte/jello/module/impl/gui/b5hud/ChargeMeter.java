package com.mentalfrostbyte.jello.module.impl.gui.b5hud;

import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.hud.SigmaHudElement;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.gui.legit.LegitHud;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.gui.host.SigmaClock;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.item.component.KineticWeapon;
import org.jspecify.annotations.Nullable;

import java.util.Locale;

/**
 * Charge Meter (beta 5, board 01): a thin arc right of the crosshair that fills from the bottom as a bow, crossbow,
 * trident or spear charges, with the percent beside it, and "ready" with a soft flash at full power. Drawn only while
 * one of them is being charged. Everything is read from the item in use and how long it has been used: nothing the game
 * does not already show in the draw animation.
 */
public class ChargeMeter extends Module {
    static final String BOW = "Bow";
    static final String CROSSBOW = "Crossbow";
    static final String TRIDENT = "Trident";
    static final String SPEAR = "Spear";
    static final String PERCENT = "Percent";
    static final String FLASH = "Flash at full";

    /** The arc's radius and stroke, and the element's half size (window pixels, the board's real size at 1080p). */
    private static final float RADIUS = 34.0F;
    private static final float STROKE = 3.5F;
    private static final int HALF_WIDTH = 100;
    private static final int HALF_HEIGHT = 60;
    private static final long FLASH_MS = 420L;

    /** What is charging: how full (0 to 1) and whether a release now gives full power. */
    record Charge(float fraction, boolean ready) {
    }

    private final Arc arc = new Arc(this);
    private long fullSince;

    public ChargeMeter() {
        super(ModuleCategory.GUI, "Charge Meter", "An arc by the crosshair while a bow, crossbow, trident or spear charges");
        this.registerSetting(new BooleanSetting(BOW, "Show for bows", true));
        this.registerSetting(new BooleanSetting(CROSSBOW, "Show for crossbows", true));
        this.registerSetting(new BooleanSetting(TRIDENT, "Show for tridents", true));
        this.registerSetting(new BooleanSetting(SPEAR, "Show for spears", true));
        this.registerSetting(new BooleanSetting(PERCENT, "The percent beside the arc", true));
        this.registerSetting(new BooleanSetting(FLASH, "A soft flash when it reaches full power", true));
        HudRegistry.register(this.arc);
    }

    /** The charge of the item the player is using now, or null when nothing it knows is charging. */
    @Nullable Charge current() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || !player.isUsingItem()) {
            return null;
        }
        ItemStack stack = player.getUseItem();
        int ticks = player.getTicksUsingItem();
        if (stack.getItem() instanceof BowItem) {
            return this.getBooleanValueFromSettingName(BOW) ? bow(ticks) : null;
        }
        if (stack.getItem() instanceof CrossbowItem) {
            if (!this.getBooleanValueFromSettingName(CROSSBOW) || CrossbowItem.isCharged(stack)) {
                return null;
            }
            return crossbow(ticks, CrossbowItem.getChargeDuration(stack, player));
        }
        if (stack.getItem() instanceof TridentItem) {
            return this.getBooleanValueFromSettingName(TRIDENT) ? trident(ticks) : null;
        }
        KineticWeapon spear = stack.get(DataComponents.KINETIC_WEAPON);
        if (spear != null) {
            return this.getBooleanValueFromSettingName(SPEAR) ? spear(ticks, spear.delayTicks(), spear.computeDamageUseDuration()) : null;
        }
        return null;
    }

    static Charge bow(int ticks) {
        float power = BowItem.getPowerForTime(ticks);
        return new Charge(power, power >= 1.0F);
    }

    static Charge crossbow(int ticks, int chargeDuration) {
        float fraction = chargeDuration <= 0 ? 1.0F : Math.min(1.0F, (float) ticks / chargeDuration);
        return new Charge(fraction, fraction >= 1.0F);
    }

    static Charge trident(int ticks) {
        float fraction = Math.min(1.0F, (float) ticks / TridentItem.THROW_THRESHOLD_TIME);
        return new Charge(fraction, fraction >= 1.0F);
    }

    /** A spear charges for {@code delay} ticks, then hits hard until {@code until}; after that it is spent. */
    static @Nullable Charge spear(int ticks, int delay, int until) {
        if (until > delay && ticks >= until) {
            return null;
        }
        float fraction = delay <= 0 ? 1.0F : Math.min(1.0F, (float) ticks / delay);
        return new Charge(fraction, fraction >= 1.0F);
    }

    /** "87%", or "ready" at full power. */
    static String label(Charge charge) {
        if (charge.ready()) {
            return JelloText.t("b5hud.charge.ready", "ready");
        }
        return String.format(Locale.ROOT, "%d%%", Math.round(charge.fraction() * 100.0F));
    }

    private static final class Arc implements SigmaHudElement {
        private final ChargeMeter owner;

        Arc(ChargeMeter owner) {
            this.owner = owner;
        }

        @Override
        public String id() {
            return "b5.charge_meter";
        }

        @Override
        public String displayName() {
            return "Charge Meter";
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
            return LegitHud.live(this.owner);
        }

        @Override
        public boolean hideInDebug() {
            return true;
        }

        @Override
        public Size size() {
            return new Size(HALF_WIDTH * 2, HALF_HEIGHT * 2);
        }

        @Override
        public void render(float partialTicks) {
            Charge charge = this.owner.current();
            if (charge == null) {
                this.owner.fullSince = 0L;
                if (LegitHud.editing()) {
                    this.draw(new Charge(0.87F, false), 0.0F);
                }
                return;
            }
            long now = SigmaClock.millis();
            float flash = 0.0F;
            if (charge.ready()) {
                if (this.owner.fullSince == 0L) {
                    this.owner.fullSince = now;
                }
                if (this.owner.getBooleanValueFromSettingName(FLASH)) {
                    flash = 1.0F - Math.min(1.0F, (now - this.owner.fullSince) / (float) FLASH_MS);
                }
            } else {
                this.owner.fullSince = 0L;
            }
            this.draw(charge, flash);
        }

        @Override
        public void renderPreview(float partialTicks) {
            this.draw(new Charge(0.87F, false), 0.0F);
        }

        private void draw(Charge charge, float flash) {
            HudUx.frame(() -> {
                float cx = HALF_WIDTH;
                float cy = HALF_HEIGHT;
                if (flash > 0.0F) {
                    HudUx.glow(cx + RADIUS * 0.6F, cy, RADIUS * 2.6F, HudUx.alpha(0xFFFFFFFF, 0.35F * flash));
                }
                // the track is the right half, 12 to 6 o'clock; the fill grows up from the bottom
                HudUx.arc(cx, cy, RADIUS, STROKE, 0.0F, 180.0F, 0x47FFFFFF);
                float filled = 180.0F * Math.max(0.0F, Math.min(1.0F, charge.fraction()));
                if (filled > 0.5F) {
                    HudUx.arc(cx, cy, RADIUS, STROKE, 180.0F - filled, 180.0F, 0xFFFFFFFF);
                }
                if (this.owner.getBooleanValueFromSettingName(PERCENT) || charge.ready()) {
                    String text = label(charge);
                    HudUx.text(HudUx.LIGHT18, cx + 40.0F, cy - 12.0F, text, charge.ready() ? 0xFFFFFFFF : 0xF2FFFFFF);
                }
            });
        }
    }
}
