package com.mentalfrostbyte.jello.module.impl.combat.crystal;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.Spring;
import com.mentalfrostbyte.jello.hud.HudColumn;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.impl.combat.util.CombatHelper;
import com.mentalfrostbyte.jello.module.impl.combat.util.CombatTargets;
import com.mentalfrostbyte.jello.module.impl.gui.jello.hud.JelloHudElement;
import com.mentalfrostbyte.jello.ui6.JelloUi;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import org.jspecify.annotations.Nullable;

import java.util.Locale;

/**
 * The small crystal HUD of the crystal mockup boards (10 Jello 6, 11 Jello 5): your end crystals, obsidian and totems,
 * the target's name, health and distance with a health bar, and each crystal module with its status. Owned by
 * AutoCrystal ("Crystal HUD"); shown while any of AutoCrystal, Surround, AutoTrap and HoleFiller is on. Movable in the
 * HUD editor (id {@code jello.crystal-hud}). Unmoved, it takes the next free place of the left module column, so the info
 * lines and boxes there (CPS, FPS, System Resources...) stack around it instead of lying under it.
 */
final class CrystalHud extends JelloHudElement implements HudColumn.Member {
    private static final float W = 260.0F;
    private static final float H = 220.0F;
    private static final float PAD = 14.0F;
    private static final int SOFT = 0xFFB4BAC2;
    private static final int TRACK = 0x40FFFFFF;
    private static final int LINE = 0x26FFFFFF;
    private static final int ON = 0xFF3DCB7E;
    private static final int OFF = 0xFF6B7178;
    /** The three icons, made on first draw: an ItemStack cannot be made before the item registry is bound. */
    private ItemStack[] icons;

    private final AutoCrystal owner;
    private final Spring health = new Spring(1.0F, Spring.SOFT_OMEGA);

    CrystalHud(AutoCrystal owner) {
        super(owner, "jello.crystal-hud", "Crystal HUD", 1500L);
        this.owner = owner;
    }

    @Override
    public Anchor defaultAnchor() {
        return HudColumn.Member.super.defaultAnchor();
    }

    @Override
    public int defaultOffsetX() {
        return HudColumn.Member.super.defaultOffsetX();
    }

    @Override
    public int defaultOffsetY() {
        return HudColumn.Member.super.defaultOffsetY();
    }

    @Override
    public boolean isVisible() {
        return this.owner.getBooleanValueFromSettingName("Crystal HUD") && anyOn();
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
        return anyOn();
    }

    private static boolean anyOn() {
        Client client = Client.getInstance();
        return client.isModuleEnabled(AutoCrystal.class) || client.isModuleEnabled(Surround.class)
                || client.isModuleEnabled(AutoTrap.class) || client.isModuleEnabled(HoleFiller.class);
    }

    @Override
    protected void draw(float alpha, boolean preview, float partialTicks) {
        boolean six = JelloUi.isUi6();
        HudUx.glass(0.0F, 0.0F, W, H, six ? 10.0F : 0.0F, alpha);

        // counts
        int crystals = preview ? 42 : CombatHelper.count(stack -> stack.is(Items.END_CRYSTAL));
        int obsidian = preview ? 64 : CombatHelper.count(stack -> CombatHelper.places(stack, Blocks.OBSIDIAN));
        int totems = preview ? 3 : CombatHelper.count(stack -> stack.is(Items.TOTEM_OF_UNDYING));
        if (this.icons == null) {
            this.icons = new ItemStack[]{new ItemStack(Items.END_CRYSTAL), new ItemStack(Items.OBSIDIAN), new ItemStack(Items.TOTEM_OF_UNDYING)};
        }
        this.count(this.icons[0], crystals, PAD, alpha);
        this.count(this.icons[1], obsidian, PAD + 95.0F, alpha);
        this.count(this.icons[2], totems, PAD + 190.0F, alpha);

        // target
        LivingEntity target = preview ? null : target();
        LocalPlayer player = Minecraft.getInstance().player;
        String name = preview ? "BrickRoad7" : target == null ? JelloText.t("modtext.crystalhud.noTarget", "No target") : target.getName().getString();
        String detail = "";
        float fraction = 0.0F;
        if (preview) {
            detail = JelloText.t("modtext.crystalhud.detail", "{0} / {1} ♥ · {2} m", 13, 20, "5.0");
            fraction = 0.65F;
        } else if (target != null && player != null) {
            float hp = target.getHealth() + target.getAbsorptionAmount();
            detail = JelloText.t("modtext.crystalhud.detail", "{0} / {1} ♥ · {2} m", Math.round(hp), Math.round(target.getMaxHealth()), String.format(Locale.ROOT, "%.1f", player.distanceTo(target)));
            fraction = Math.min(1.0F, hp / Math.max(1.0F, target.getMaxHealth()));
        }
        this.health.target(fraction);
        float shown = preview ? fraction : this.health.get();
        HudUx.text(HudUx.MEDIUM20, PAD, 62.0F, name, HudUx.alpha(HudUx.WHITE, alpha));
        HudUx.text(HudUx.LIGHT14, W - PAD - HudUx.width(HudUx.LIGHT14, detail), 66.0F, detail, HudUx.alpha(SOFT, alpha));
        HudUx.rect(PAD, 92.0F, W - PAD * 2.0F, 3.0F, HudUx.alpha(TRACK, alpha));
        if (target != null || preview) {
            int bar = shown > 0.66F ? ON : shown > 0.33F ? HudUx.ORANGE : HudUx.RED;
            HudUx.rect(PAD, 92.0F, (W - PAD * 2.0F) * shown, 3.0F, HudUx.alpha(bar, alpha));
        }
        HudUx.rect(PAD, 105.0F, W - PAD * 2.0F, 1.0F, HudUx.alpha(LINE, alpha));

        // modules
        Client client = Client.getInstance();
        float y = 118.0F;
        y = this.row(client.getModule(AutoCrystal.class), preview ? JelloText.t("modtext.autocrystal.placing", "placing") : null, y, alpha, preview, six);
        y = this.row(client.getModule(Surround.class), preview ? "3 / 4" : null, y, alpha, preview, six);
        y = this.row(client.getModule(AutoTrap.class), preview ? JelloText.t("modtext.autotrap.left", "{0} left", 4) : null, y, alpha, preview, six);
        this.row(client.getModule(HoleFiller.class), preview ? JelloText.t("modtext.holefiller.status.one", "1 hole") : null, y, alpha, preview, six);
    }

    private void count(ItemStack icon, int count, float x, float alpha) {
        HudUx.item(icon, x, 16.0F, 20.0F);
        HudUx.text(HudUx.MEDIUM20, x + 27.0F, 15.0F, String.valueOf(count), HudUx.alpha(HudUx.WHITE, alpha));
    }

    private float row(@Nullable Module module, @Nullable String sample, float y, float alpha, boolean preview, boolean six) {
        if (module == null) {
            return y;
        }
        boolean on = preview || module.isEnabled();
        String status = sample != null ? sample : !on ? JelloText.t("modtext.crystalhud.off", "off") : statusOf(module);
        int dot = HudUx.alpha(on ? ON : OFF, alpha);
        if (six) {
            HudUx.circle(PAD + 3.0F, y + 9.0F, 3.0F, dot);
        } else {
            HudUx.rect(PAD, y + 6.0F, 6.0F, 6.0F, dot);
        }
        HudUx.text(HudUx.LIGHT14, PAD + 14.0F, y, module.getName(), HudUx.alpha(HudUx.WHITE, alpha));
        HudUx.text(HudUx.LIGHT14, W - PAD - HudUx.width(HudUx.LIGHT14, status), y, status, HudUx.alpha(SOFT, alpha));
        return y + 23.0F;
    }

    private static String statusOf(Module module) {
        if (module instanceof AutoCrystal crystal) {
            return crystal.status();
        }
        if (module instanceof Surround surround) {
            return surround.status();
        }
        if (module instanceof AutoTrap trap) {
            return trap.status();
        }
        if (module instanceof HoleFiller filler) {
            return filler.status();
        }
        return JelloText.t("modtext.crystalhud.on", "on");
    }

    /** AutoCrystal's target, else AutoTrap's, else the nearest enemy a crystal could reach. */
    private static @Nullable LivingEntity target() {
        Client client = Client.getInstance();
        AutoCrystal crystal = client.getModule(AutoCrystal.class);
        if (crystal != null && crystal.isEnabled() && crystal.target() != null) {
            return crystal.target();
        }
        AutoTrap trap = client.getModule(AutoTrap.class);
        if (trap != null && trap.isEnabled() && trap.target() != null) {
            return trap.target();
        }
        return CombatTargets.nearest(12.0, false);
    }
}
