package com.mentalfrostbyte.jello.module.impl.render;

import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.compat.gl.SigmaFrame;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender3D;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.EspTargets;
import com.mentalfrostbyte.jello.module.settings.impl.ColorSetting;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.player.combat.CombatUtil;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.jello.util.game.world.PositionUtil;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Tracers: a 2 px line from a point 10 blocks ahead of the view to each player's mid-height, fading from α .45 to 0.
 * Ported verbatim on lane B's GL11 world mode (R1: GL_LINES with smooth per-vertex colour).
 */
@InDevelopment
public class Tracers extends Module {
    public Tracers() {
        super(ModuleCategory.RENDER, "Tracers", "Shows players");
        this.registerSetting(new ColorSetting("Color", "The tracers color", ClientColors.LIGHT_GREYISH_BLUE.getColor()));
    }

    @EventTarget
    public void onRender3D(EventRender3D event) {
        if (mc.player == null || mc.level == null) {
            return;
        }
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glAlphaFunc(519, 0.0F);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glEnable(GL11.GL_LINE_SMOOTH);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glLineWidth(2.0F * SigmaFrame.scaleFactor);
        GL11.glDepthMask(false);
        GL11.glShadeModel(GL11.GL_SMOOTH);

        for (Player player : CombatUtil.getAllPlayersInWorld()) {
            if (player != mc.player && player.isAlive() && player.getBoundingBox().getSize() > 0.8
                    && player.tickCount > 30 && !EspTargets.isBot(player)) {
                this.drawTracer(player);
            }
        }

        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_DEPTH_TEST);
        GL11.glDisable(GL11.GL_LINE_SMOOTH);
        GL11.glDisable(GL11.GL_BLEND);
        GL11.glDepthMask(true);
    }

    /** Old method16522. The start point follows the player's own rotation, as 1.16 did (not the camera's). */
    public void drawTracer(Entity entity) {
        PositionUtil.Vector3d rel = PositionUtil.getRelativePosition(entity);
        double x = rel.x;
        double y = rel.y + entity.getBbHeight() / 2.0F;
        double z = rel.z;
        Vec3 start = new Vec3(0.0, 0.0, 10.0)
                .xRot(-((float) Math.toRadians(mc.player.getXRot())))
                .yRot(-((float) Math.toRadians(mc.player.getYRot())));
        int color = this.parseSettingValueToIntBySettingName("Color");
        GL11.glBegin(GL11.GL_LINES);
        GL11.glColor4fv(RenderUtil.method17709(RenderUtil.applyAlpha(color, 0.45F)));
        GL11.glVertex3d(start.x, start.y, start.z);
        GL11.glColor4fv(RenderUtil.method17709(RenderUtil.applyAlpha(color, 0.0F)));
        GL11.glVertex3d(x, y, z);
        GL11.glEnd();
    }
}
