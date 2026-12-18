package com.mentalfrostbyte.jello.module.impl.combat.crystal;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender2DCustom;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender3D;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.module.impl.combat.util.BlockPlaceModule;
import com.mentalfrostbyte.jello.module.impl.combat.util.CombatHelper;
import com.mentalfrostbyte.jello.module.impl.combat.util.CombatRender;
import com.mentalfrostbyte.jello.module.impl.combat.util.CombatTargets;
import com.mentalfrostbyte.jello.module.impl.render.HoleESP;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6World;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayList;
import java.util.List;

/**
 * Fills safe holes (one-block holes walled with obsidian or bedrock, as HoleESP finds them) so an enemy cannot hide in
 * one; with "Only near target", only holes close to an enemy. Never the hole you stand in. Settings as the crystal
 * settings board.
 */
public class HoleFiller extends BlockPlaceModule {
    public HoleFiller() {
        super("HoleFiller", "Fills safe holes near your target");
        this.registerSetting(blockSetting());
        this.registerSetting(new NumberSetting<Float>("Range", "How far away holes are filled", 4.5F, 1.0F, 6.0F, 0.1F));
        this.registerSetting(new BooleanSetting("Only near target", "Fills only holes close to an enemy", true));
        this.registerSetting(new NumberSetting<Float>("Near distance", "How close to an enemy a hole must be", 3.0F, 1.0F, 8.0F, 0.5F)
                .setHidden(() -> !this.getBooleanValueFromSettingName("Only near target")));
        this.registerSetting(new BooleanSetting("Bedrock holes", "Fills holes walled with bedrock", true));
        this.registerSetting(new BooleanSetting("Obsidian holes", "Fills holes with obsidian in their walls", true));
        this.registerSetting(new BooleanSetting("Rotate", "Looks at each block before placing it", true));
        this.registerSetting(new BooleanSetting("Placement preview", "Shows the holes still to fill", true));
    }

    @Override
    protected List<BlockPos> wanted(LocalPlayer player, ClientLevel level) {
        List<BlockPos> holes = new ArrayList<>();
        double range = this.range();
        boolean nearOnly = this.getBooleanValueFromSettingName("Only near target");
        double near = this.getNumberValueBySettingName("Near distance");
        List<LivingEntity> enemies = nearOnly ? CombatTargets.enemies(range + near + 1.0, false) : List.of();
        if (nearOnly && enemies.isEmpty()) {
            return holes;
        }
        boolean bedrock = this.getBooleanValueFromSettingName("Bedrock holes");
        boolean obsidian = this.getBooleanValueFromSettingName("Obsidian holes");
        List<BlockPos> mine = CombatHelper.cells(player);
        Vec3 eye = player.getEyePosition();
        int r = Mth.ceil(range);
        BlockPos origin = player.blockPosition();
        for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-r, -r, -r), origin.offset(r, r, r))) {
            if (eye.distanceToSqr(Vec3.atCenterOf(pos)) > range * range || mine.contains(pos)) {
                continue;
            }
            Boolean kind = HoleESP.holeKind(level, pos);
            if (kind == null || (kind && !bedrock) || (!kind && !obsidian)) {
                continue;
            }
            if (nearOnly && !isNear(enemies, pos, near)) {
                continue;
            }
            holes.add(pos.immutable());
        }
        return holes;
    }

    private static boolean isNear(List<LivingEntity> enemies, BlockPos hole, double near) {
        Vec3 centre = Vec3.atBottomCenterOf(hole);
        for (LivingEntity enemy : enemies) {
            if (enemy.position().distanceToSqr(centre) <= near * near) {
                return true;
            }
        }
        return false;
    }

    @Override
    protected void drawPending(Ui6World world, BlockPos pos) {
        CombatRender.topFace(world, pos.below(), CombatRender.BLUE, true);
    }

    @Override
    protected @Nullable String label(int wanted, int pending) {
        return pending == 0 ? null : pending == 1 ? JelloText.t("modtext.holefiller.label.one", "HoleFiller") : JelloText.t("modtext.holefiller.label.many", "HoleFiller · {0} holes", pending);
    }

    /** "n holes" for the crystal HUD. */
    public String status() {
        int holes = this.lastPending.size();
        return holes == 1 ? JelloText.t("modtext.holefiller.status.one", "1 hole") : JelloText.t("modtext.holefiller.status.many", "{0} holes", holes);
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

    /** Over the first hole, so the label does not sit on AutoTrap's over the same target. */
    @Override
    protected Vec3 labelAt(List<BlockPos> wanted) {
        return Vec3.atCenterOf(wanted.getFirst()).add(0.0, 0.6, 0.0);
    }
}
