package com.mentalfrostbyte.jello.module.impl.movement.clicktp;

import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.jello.event.impl.game.action.EventClick;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender3D;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.movement.ClickTP;
import com.mentalfrostbyte.jello.util.system.math.counter.TimerUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ServerboundClientTickEndPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayList;
import java.util.List;

/**
 * Port of upstream {@code clicktp/BasicClickTP}: right-click walks the server to the aimed block in steps of about 8
 * blocks (one position packet per free step), then moves the player there. The path stays drawn for 4 seconds.
 * TODO(B/M4 R2): the per-step boxes come back with {@code RenderUtil.render3DColoredBox}; the path line is drawn.
 */
@InDevelopment
public class BasicClickTP extends Module {
    private final List<Vec3> positions = new ArrayList<>();
    private final TimerUtil timer = new TimerUtil();

    public BasicClickTP() {
        super(ModuleCategory.MOVEMENT, "Basic", "Basic click tp");
    }

    @Override
    public void onEnable() {
        this.positions.clear();
    }

    @Override
    public void onDisable() {
        this.positions.clear();
    }

    @EventTarget
    public void onClick(EventClick event) {
        ClickTP parent = (ClickTP) this.access();
        if (event.getButton() != EventClick.Button.RIGHT || !parent.isArmed()) {
            return;
        }

        BlockPos hit = parent.getRotationHit();
        if (hit == null) {
            return;
        }

        Vec3 target = new Vec3(hit.getX() + 0.5, hit.getY() + 1, hit.getZ() + 0.5);
        Vec3 delta = mc.player.position().subtract(target);
        double steps = (Math.sqrt(delta.x * delta.x + delta.z * delta.z) + Math.abs(delta.y)) / 8.0;
        Vec3 step = delta.scale(1.0 / steps);
        Vec3 current = mc.player.position();
        this.positions.clear();
        this.positions.add(current);
        for (int i = 0; i < steps - 1.0; i++) {
            current = current.subtract(step);
            AABB box = new AABB(current.x - 0.3, current.y, current.z - 0.3, current.x + 0.3, current.y + 1.9, current.z + 0.3);
            if (!mc.level.getBlockCollisions(mc.player, box).iterator().hasNext()) {
                // 26.x servers take one position per tick and kick on a second: each extra position ends its own tick.
                mc.getConnection().send(new ServerboundMovePlayerPacket.Pos(current.x, current.y, current.z, true, false));
                mc.getConnection().send(ServerboundClientTickEndPacket.INSTANCE);
            }

            this.positions.add(current);
        }

        this.positions.add(target);
        mc.player.setPos(target.x, target.y, target.z);
        this.timer.reset();
        this.timer.start();
        if (parent.getBooleanValueFromSettingName("Auto Disable")) {
            parent.toggle();
        }
    }

    @EventTarget
    public void onRender3D(EventRender3D event) {
        if (this.positions.isEmpty()) {
            return;
        }

        if (this.timer.getElapsedTime() > 4000L) {
            this.timer.stop();
            this.timer.reset();
            this.positions.clear();
            return;
        }

        Vec3 camera = mc.gameRenderer.mainCamera().position();
        GL11.glPushMatrix();
        GL11.glEnable(2848);
        GL11.glBlendFunc(770, 771);
        GL11.glEnable(3042);
        GL11.glDisable(3553);
        GL11.glDisable(2929);
        GL11.glEnable(32925);
        GL11.glLineWidth(1.4F);
        GL11.glColor4d(1.0, 1.0, 1.0, 1.0);
        GL11.glBegin(3);
        for (Vec3 pos : this.positions) {
            GL11.glVertex3d(pos.x - camera.x, pos.y - camera.y, pos.z - camera.z);
        }

        GL11.glEnd();
        GL11.glDisable(3042);
        GL11.glEnable(3553);
        GL11.glEnable(2929);
        GL11.glDisable(32925);
        GL11.glDisable(2848);
        GL11.glPopMatrix();
    }
}
