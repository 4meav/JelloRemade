package com.mentalfrostbyte.jello.module.impl.combat.crystal;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender2DCustom;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender3D;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.module.impl.combat.util.BlockPlaceModule;
import com.mentalfrostbyte.jello.module.impl.combat.util.CombatHelper;
import com.mentalfrostbyte.jello.module.impl.combat.util.CombatRender;
import com.mentalfrostbyte.jello.module.impl.combat.util.CombatTargets;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6World;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayList;
import java.util.List;

/**
 * Boxes your target in obsidian: the four blocks around its head and the one above ("Head"), or its feet too ("Full"),
 * so it cannot walk or jump out. Settings as the crystal settings board.
 */
public class AutoTrap extends BlockPlaceModule {
    private @Nullable LivingEntity target;

    public AutoTrap() {
        super("AutoTrap", "Boxes your target's head in obsidian");
        this.registerSetting(new ModeSetting("Target", "Which enemy to trap", 0, "Closest", "Lowest health"));
        this.registerSetting(new NumberSetting<Float>("Range", "How far away blocks are placed", 4.5F, 1.0F, 6.0F, 0.1F));
        this.registerSetting(new ModeSetting("Shape", "Which blocks to place", 0, "Head", "Full"));
        this.registerSetting(new NumberSetting<Float>("Blocks per tick", "How many blocks are placed each tick", 2.0F, 1.0F, 8.0F, 1.0F));
        this.registerSetting(new BooleanSetting("Rotate", "Looks at each block before placing it", true));
        this.registerSetting(new BooleanSetting("Placement preview", "Shows the blocks still to place and your target", true));
        this.registerSetting(new BooleanSetting("Off when done", "Turns off once the trap is closed", true));
    }

    @Override
    public void onDisable() {
        this.target = null;
        super.onDisable();
    }

    @Override
    protected List<BlockPos> wanted(LocalPlayer player, ClientLevel level) {
        this.target = pick(this.range() + 2.0, this.getStringSettingValueByName("Target"));
        List<BlockPos> wanted = new ArrayList<>();
        if (this.target == null) {
            return wanted;
        }
        if (this.getStringSettingValueByName("Shape").equals("Full")) {
            wanted.addAll(CombatHelper.ring(this.target, 0));
        }
        wanted.addAll(CombatHelper.ring(this.target, 1));
        for (BlockPos cell : CombatHelper.cells(this.target)) {
            wanted.add(cell.above(2));
        }
        return wanted;
    }

    /** The enemy within {@code range} by {@code mode}: "Closest" or "Lowest health". */
    static @Nullable LivingEntity pick(double range, String mode) {
        List<LivingEntity> enemies = CombatTargets.enemies(range, false);
        if (enemies.isEmpty()) {
            return null;
        }
        if (mode.equals("Lowest health")) {
            LivingEntity lowest = enemies.get(0);
            for (LivingEntity enemy : enemies) {
                if (enemy.getHealth() + enemy.getAbsorptionAmount() < lowest.getHealth() + lowest.getAbsorptionAmount()) {
                    lowest = enemy;
                }
            }
            return lowest;
        }
        return enemies.get(0);
    }

    @Override
    protected void afterPlan(int wanted, int pending) {
        if (this.getBooleanValueFromSettingName("Off when done") && wanted > 0 && pending == 0) {
            this.setEnabled(false);
        }
    }

    @Override
    protected @Nullable String label(int wanted, int pending) {
        return pending == 0 ? JelloText.t("modtext.autotrap.closed", "AutoTrap · closed") : JelloText.t("modtext.autotrap.toPlace", "AutoTrap · {0} to place", pending);
    }

    @Override
    protected void renderExtra(Ui6World world) {
        if (this.target != null && this.target.isAlive()) {
            CombatRender.solid(world, CombatRender.entity(this.target), CombatRender.BLUE, 1.0F);
        }
    }

    public @Nullable LivingEntity target() {
        return this.target;
    }

    /** "n left" for the crystal HUD. */
    public String status() {
        return this.target == null ? JelloText.t("modtext.autotrap.noTarget", "no target") : JelloText.t("modtext.autotrap.left", "{0} left", this.lastPending.size());
    }

    @EventTarget
    @Override
    public void onMotion(EventMotion event) {
        super.onMotion(event);
    }

    @EventTarget
    @Override
    public void onRender3D(EventRender3D event) {
        super.onRender3D(event);
    }

    @EventTarget
    @Override
    public void onRender2D(EventRender2DCustom event) {
        super.onRender2D(event);
    }
}
