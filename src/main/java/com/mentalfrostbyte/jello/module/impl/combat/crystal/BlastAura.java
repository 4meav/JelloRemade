package com.mentalfrostbyte.jello.module.impl.combat.crystal;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender2DCustom;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender3D;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.combat.util.CombatHelper;
import com.mentalfrostbyte.jello.module.impl.combat.util.CombatRender;
import com.mentalfrostbyte.jello.module.impl.combat.util.ExplosionDamage;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6World;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.Locale;
import java.util.function.Predicate;

/**
 * Shared engine of AnchorAura and BedAura: each tick plans one click (place, charge or set off) near the target, aims
 * with the movement packet on motion pre and clicks on motion post, then waits "Delay" ticks. Draws the target, the
 * spot and the damage tag like AutoCrystal. Modules re-declare the three listeners with {@code @EventTarget} (the
 * event bus only scans a class's own methods).
 */
abstract class BlastAura extends Module {
    /** One planned click: {@code act} runs on motion post, after aiming at {@code aim} (or {@code yaw} when set). */
    protected record Plan(String status, BlockPos spot, Vec3 aim, @Nullable Float yaw, float damage, float self, Runnable act) {
    }

    private final CombatRender.Labels labels = new CombatRender.Labels();
    private @Nullable Plan plan;
    private @Nullable LivingEntity target;
    private int cooldown;
    protected String status = "off";

    protected BlastAura(String name, String description) {
        super(ModuleCategory.COMBAT, name, description);
        this.registerSetting(new ModeSetting("Target", "Which enemy to attack", 0, "Closest", "Lowest health"));
        this.registerSetting(new NumberSetting<Float>("Range", "How far away blocks are placed and clicked", 4.5F, 1.0F, 6.0F, 0.1F));
        this.registerSetting(new NumberSetting<Float>("Min damage", "Least damage to the target worth a blast", 6.0F, 0.0F, 20.0F, 0.5F));
        this.registerSetting(new NumberSetting<Float>("Max self damage", "Most damage to you a blast may do", 4.0F, 0.0F, 20.0F, 0.5F));
        this.registerSetting(new BooleanSetting("Anti suicide", "Never sets off a blast that could kill you", true));
        this.registerSetting(new NumberSetting<Float>("Delay", "Ticks between clicks", 2.0F, 0.0F, 10.0F, 1.0F));
        this.registerSetting(new BooleanSetting("Rotate", "Looks at each block before clicking it", true));
        this.registerSetting(new BooleanSetting("Placement preview", "Shows the next spot, your target and the damage", true));
    }

    /** This tick's click near {@code target}, or null (set {@link #status} to say why). */
    protected abstract @Nullable Plan plan(LocalPlayer player, ClientLevel level, LivingEntity target);

    protected double range() {
        return this.getNumberValueBySettingName("Range");
    }

    /** Damage of a blast of {@code power} at {@code center} to the target, or 0 when the settings rule it out. */
    protected float worth(LocalPlayer player, LivingEntity target, Vec3 center, float power, @Nullable Predicate<BlockPos> ignore) {
        return ExplosionDamage.worth(player, target, center, power, ignore, this.getNumberValueBySettingName("Min damage"),
                this.getNumberValueBySettingName("Max self damage"), this.getBooleanValueFromSettingName("Anti suicide"));
    }

    @Override
    public void onDisable() {
        this.plan = null;
        this.target = null;
        this.labels.clear();
        this.status = JelloText.t("modtext.blastaura.off", "off");
        super.onDisable();
    }

    public String status() {
        return this.status;
    }

    public void onMotion(EventMotion event) {
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (player == null || level == null || mc.gameMode == null) {
            return;
        }
        if (!event.isPre()) {
            Plan now = this.plan;
            if (now != null && this.cooldown == 0) {
                now.act().run();
                this.cooldown = (int) this.getNumberValueBySettingName("Delay") + 1;
            }
            return;
        }
        this.target = AutoTrap.pick(this.range() + 6.0, this.getStringSettingValueByName("Target"));
        this.plan = null;
        if (this.target == null) {
            this.status = JelloText.t("modtext.blastaura.noTarget", "no target");
            return;
        }
        if (this.cooldown > 0) {
            this.cooldown--;
            if (this.cooldown > 0) {
                return;
            }
        }
        this.status = JelloText.t("modtext.blastaura.waiting", "waiting");
        this.plan = this.plan(player, level, this.target);
        if (this.plan == null) {
            return;
        }
        this.status = this.plan.status();
        // A bed's direction comes from your yaw, so a plan with its own yaw always turns you.
        if (this.getBooleanValueFromSettingName("Rotate") || this.plan.yaw() != null) {
            float[] rotation = CombatHelper.aim(this.plan.aim());
            if (this.plan.yaw() != null) {
                rotation[0] = this.plan.yaw();
            }
            CombatHelper.rotate(event, rotation);
        }
    }

    public void onRender3D(EventRender3D event) {
        this.labels.clear();
        LivingEntity t = this.target;
        Plan p = this.plan;
        if (t == null || mc.level == null || !this.getBooleanValueFromSettingName("Placement preview")) {
            return;
        }
        try (Ui6World world = Ui6World.begin()) {
            world.depth(false).lineWidth(1.6F);
            CombatRender.solid(world, CombatRender.entity(t), CombatRender.BLUE, 1.0F);
            if (p != null) {
                CombatRender.solid(world, CombatRender.block(p.spot()), CombatRender.PINK, 0.6F);
            }
        }
        if (p != null) {
            this.labels.add(Vec3.atCenterOf(p.spot()).add(0.0, 1.1, 0.0),
                    new CombatRender.Part(String.format(Locale.ROOT, "-%.1f ", p.damage()), CombatRender.BLUE),
                    new CombatRender.Part(t.getName().getString(), CombatRender.WHITE),
                    new CombatRender.Part("  |  ", 0xFF8E949C),
                    new CombatRender.Part(String.format(Locale.ROOT, "-%.1f ", p.self()), CombatRender.ORANGE),
                    new CombatRender.Part(JelloText.t("modtext.blastaura.you", "you"), CombatRender.WHITE));
        }
    }

    public void onRender2D(EventRender2DCustom event) {
        this.labels.draw();
    }
}
