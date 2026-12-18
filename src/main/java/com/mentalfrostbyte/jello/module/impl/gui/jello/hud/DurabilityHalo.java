package com.mentalfrostbyte.jello.module.impl.gui.jello.hud;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.compat.gl.SigmaFrame;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.Spring;
import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.hud.HudState;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * Durability halo (new, {@code docs/HUD_ELEMENTS.md}, mockup 6): your armour and held item as a row of thin rings,
 * the percentage left inside each and its name below. It shows only while one is under the warning level (orange) or
 * the critical level (red), unless "Always Show" is on. It sits left of the hotbar, and shrinks where the window
 * leaves less room there than the row needs. Information only (Legit-safe).
 */
public class DurabilityHalo extends Module {
    private static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET,
            EquipmentSlot.MAINHAND};
    private static final String[] LABELS = {"Helmet", "Chest", "Legs", "Boots", null};
    /** The HUD editor's sample, as the mockup. */
    private static final float[] SAMPLE = {0.09F, 0.64F, 0.71F, 0.55F, 0.18F};

    private final NumberSetting<Float> warn;
    private final NumberSetting<Float> critical;
    private final BooleanSetting alwaysShow;

    public DurabilityHalo() {
        super(ModuleCategory.GUI, "DurabilityHalo", "Your armour and held item as rings when one wears out");
        this.setAvailableOnClassic(false);
        this.registerSetting(this.warn = new NumberSetting<>("Warn Below", "Percent left that turns a ring orange and shows the halo", 30.0F, 5.0F, 60.0F, 5.0F));
        this.registerSetting(this.critical = new NumberSetting<>("Critical Below", "Percent left that turns a ring red", 15.0F, 5.0F, 40.0F, 5.0F));
        this.registerSetting(this.alwaysShow = new BooleanSetting("Always Show", "Keep the rings on screen", false));
        HudRegistry.register(new Element(this));
    }

    private float warnLevel() {
        return this.warn.getCurrentValue() / 100.0F;
    }

    private float criticalLevel() {
        return Math.min(this.warn.getCurrentValue(), this.critical.getCurrentValue()) / 100.0F;
    }

    /** Durability left per slot, 0..1, or -1 for an empty slot or an item that does not wear. */
    private static float[] left() {
        float[] left = new float[SLOTS.length];
        Player player = Minecraft.getInstance().player;
        for (int i = 0; i < SLOTS.length; i++) {
            ItemStack stack = player == null ? ItemStack.EMPTY : player.getItemBySlot(SLOTS[i]);
            left[i] = stack.isDamageableItem() && stack.getMaxDamage() > 0
                    ? 1.0F - (float) stack.getDamageValue() / stack.getMaxDamage()
                    : -1.0F;
        }
        return left;
    }

    /** "Pickaxe" for a Diamond Pickaxe: the last word of the held item's name. */
    private static String heldLabel(boolean preview) {
        if (preview) {
            return JelloText.t("modtext.durabilityhalo.samplePickaxe", "Pickaxe");
        }
        Player player = Minecraft.getInstance().player;
        String name = player == null ? "" : player.getMainHandItem().getHoverName().getString().trim();
        int space = name.lastIndexOf(' ');
        return space >= 0 ? name.substring(space + 1) : name;
    }

    private final class Element extends JelloHudElement {
        private static final float R = 18.0F;
        private static final float STEP = 54.0F;
        private static final float W = STEP * 5.0F;
        private static final float H = 2.0F * R + 24.0F;
        /** Between the row and the hotbar, and between the row and the window's left edge. */
        private static final float GAP = 8.0F;
        private static final float EDGE = 6.0F;
        /** The smallest the row shrinks to; under it the labels stop being readable. */
        private static final float MIN_FIT = 0.6F;
        private final Spring[] fills = new Spring[SLOTS.length];

        Element(Module module) {
            super(module, "jello.durability-halo", "Durability Halo", 1500L);
            for (int i = 0; i < this.fills.length; i++) {
                this.fills[i] = new Spring(0.0F, Spring.SOFT_OMEGA);
            }
        }

        private static float guiPixel() {
            return (float) HudState.guiScale() / Math.max(0.5F, SigmaFrame.scaleFactor);
        }

        @Override
        public Anchor defaultAnchor() {
            return Anchor.BOTTOM_CENTER;
        }

        /** Left of the hotbar (182 GUI pixels wide). */
        @Override
        public int defaultOffsetX() {
            return -Math.round(91.0F * guiPixel() + GAP + W * JelloHud.scale() * this.fit() / 2.0F);
        }

        /**
         * The share of the full row that fits between the window's left edge and the hotbar: under 1 in small windows
         * (at 854x480 and GUI scale 2 that space is 231 of the row's 270 units).
         */
        @Override
        protected float fit() {
            float space = HudState.width() / 2.0F - 91.0F * guiPixel() - GAP - EDGE;
            return Math.max(MIN_FIT, Math.min(1.0F, space / (W * JelloHud.scale())));
        }

        @Override
        public int defaultOffsetY() {
            return 2;
        }

        @Override
        protected float designWidth() {
            return W;
        }

        @Override
        protected float designHeight() {
            return H;
        }

        @Override
        protected boolean relevant(float partialTicks) {
            boolean any = false;
            for (float value : left()) {
                if (value >= 0.0F) {
                    any = true;
                    if (value < DurabilityHalo.this.warnLevel()) {
                        return true;
                    }
                }
            }
            return any && DurabilityHalo.this.alwaysShow.getCurrentValue();
        }

        @Override
        protected void draw(float alpha, boolean preview, float partialTicks) {
            float[] left = preview ? SAMPLE : left();
            int count = 0;
            for (float value : left) {
                if (value >= 0.0F) {
                    count++;
                }
            }
            if (count == 0) {
                return;
            }
            // the rings present, centred in the box
            float x = (W - count * STEP) / 2.0F + STEP / 2.0F;
            float cy = R + 3.0F;
            JelloHud.glow(x - STEP / 2.0F, 0.0F, count * STEP, H, 0.7F * alpha);
            for (int i = 0; i < SLOTS.length; i++) {
                if (left[i] < 0.0F) {
                    continue;
                }
                float shown = preview ? left[i] : this.fills[i].target(left[i]).get();
                this.drawRing(x, cy, Math.max(0.0F, Math.min(1.0F, shown)), left[i], i == 4 ? heldLabel(preview) : LABELS[i], alpha);
                x += STEP;
            }
        }

        private void drawRing(float cx, float cy, float shown, float left, String label, float alpha) {
            boolean critical = left < DurabilityHalo.this.criticalLevel();
            boolean warn = left < DurabilityHalo.this.warnLevel();
            int color = critical ? JelloHud.RED : warn ? JelloHud.ORANGE : JelloHud.WHITE;

            HudUx.circle(cx, cy, R - 1.5F, HudUx.alpha(0xFF000000, 0.16F * alpha));
            HudUx.arc(cx, cy, R, 2.8F, 0.0F, 360.0F, HudUx.alpha(JelloHud.WHITE, 0.2F * alpha));
            if (shown > 0.0F) {
                HudUx.arc(cx, cy, R, 2.8F, 0.0F, 360.0F * shown, HudUx.alpha(color, (warn ? 1.0F : 0.9F) * alpha));
            }
            String percent = String.valueOf(Math.round(left * 100.0F));
            int textHeight = HudUx.height(HudUx.LIGHT14);
            HudUx.tabular(HudUx.LIGHT14, cx - HudUx.tabularWidth(HudUx.LIGHT14, percent) / 2.0F, cy - textHeight / 2.0F,
                    percent, HudUx.alpha(warn ? color : JelloHud.WHITE, 0.95F * alpha));
            String name = label.length() > 9 ? label.substring(0, 8) + "." : label;
            float width = HudUx.width(HudUx.LIGHT14, name);
            HudUx.text(HudUx.LIGHT14, cx - width / 2.0F, cy + R + 5.0F, name, HudUx.alpha(JelloHud.WHITE, 0.72F * alpha));
        }
    }
}
