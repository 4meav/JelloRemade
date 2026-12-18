package com.mentalfrostbyte.jello.module.impl.combat.crystal;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender2DCustom;
import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender3D;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMoveInput;
import com.mentalfrostbyte.jello.module.impl.combat.util.BlockPlaceModule;
import com.mentalfrostbyte.jello.module.impl.combat.util.CombatHelper;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import org.jspecify.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.List;
import com.mentalfrostbyte.compat.MthCompat;

/**
 * Places obsidian around your feet, so crystals beside you cannot reach you. The one defensive crystal module, and the
 * only one Jello Legit may allow on a server ({@link LegitAllowance}). Settings as the crystal settings board.
 */
public class Surround extends BlockPlaceModule {
    private double startY;

    public Surround() {
        super("Surround", "Places obsidian around your feet");
        this.registerSetting(blockSetting());
        this.registerSetting(new NumberSetting<Float>("Blocks per tick", "How many blocks are placed each tick", 2.0F, 1.0F, 8.0F, 1.0F));
        this.registerSetting(new BooleanSetting("Center on block", "Walks to the middle of your block first, so four blocks are enough", true));
        this.registerSetting(new BooleanSetting("Only on ground", "Places only while you stand on something", true));
        this.registerSetting(new BooleanSetting("Off when you jump", "Turns off when you jump or fall out", true));
        this.registerSetting(new BooleanSetting("Rotate", "Looks at each block before placing it", true));
        this.registerSetting(new BooleanSetting("Placement preview", "Shows the blocks still to place", true));
        this.registerSetting(new BooleanSetting("Keep placing", "Puts blocks back when they break; off turns it off once done", true));
        HudRegistry.register(new LegitTag(this));
    }

    // In Jello Legit, Surround turns on only on a server you allowed it on (LegitAllowance).

    @Override
    public void setEnabled(boolean enabled) {
        if (!enabled || !LegitAllowance.locked(this)) {
            super.setEnabled(enabled);
        }
    }

    @Override
    public void setState(boolean enabled) {
        if (!enabled || !LegitAllowance.locked(this)) {
            super.setState(enabled);
        }
    }

    @Override
    public void setEnabledBasic(boolean enabled) {
        if (!enabled || !LegitAllowance.locked(this)) {
            super.setEnabledBasic(enabled);
        }
    }

    @Override
    public void onEnable() {
        super.onEnable();
        if (mc.player != null) {
            this.startY = mc.player.getY();
        }
    }

    @Override
    protected List<BlockPos> wanted(LocalPlayer player, ClientLevel level) {
        if (this.getBooleanValueFromSettingName("Only on ground") && !player.onGround()) {
            return List.of();
        }
        return CombatHelper.ring(player, 0);
    }

    @Override
    protected void afterPlan(int wanted, int pending) {
        LocalPlayer player = mc.player;
        if (player != null && this.getBooleanValueFromSettingName("Off when you jump")
                && Math.abs(player.getY() - this.startY) > 0.6) {
            this.setEnabled(false);
            return;
        }
        if (!this.getBooleanValueFromSettingName("Keep placing") && wanted > 0 && pending == 0) {
            this.setEnabled(false);
        }
    }

    @Override
    protected @Nullable String label(int wanted, int pending) {
        return JelloText.t("modtext.surround.progress", "Surround · {0} of {1}", (wanted - pending), wanted);
    }

    /** "x of y" for the crystal HUD. */
    public String status() {
        return (this.lastWanted.size() - this.lastPending.size()) + " / " + this.lastWanted.size();
    }

    /** Center on block: steers your walking toward the middle of the block you stand on while blocks are missing. */
    @EventTarget
    public void onMoveInput(EventMoveInput event) {
        LocalPlayer player = mc.player;
        if (player == null || !this.getBooleanValueFromSettingName("Center on block") || !player.onGround()
                || this.lastPending.isEmpty() || event.forward != 0.0F || event.strafe != 0.0F) {
            return;
        }
        BlockPos feet = CombatHelper.feet(player);
        double dx = feet.getX() + 0.5 - player.getX();
        double dz = feet.getZ() + 0.5 - player.getZ();
        if (dx * dx + dz * dz < 0.12 * 0.12) {
            return;
        }
        double yaw = Math.toRadians(player.getYRot());
        double sin = Math.sin(yaw);
        double cos = Math.cos(yaw);
        double scale = MthCompat.clamp(Math.sqrt(dx * dx + dz * dz) * 3.0, 0.2, 1.0) / Math.sqrt(dx * dx + dz * dz);
        event.forward = (float) ((-dx * sin + dz * cos) * scale);
        event.strafe = (float) ((dx * cos + dz * sin) * scale);
    }

    @EventTarget
    @Override
    public void onMotion(EventMotion event) {
        if (LegitAllowance.locked(this)) {
            // joined a server it is not allowed on
            this.setEnabled(false);
            return;
        }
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
