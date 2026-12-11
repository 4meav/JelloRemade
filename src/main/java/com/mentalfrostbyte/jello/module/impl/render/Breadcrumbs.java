package com.mentalfrostbyte.jello.module.impl.render;

import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender3D;
import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMove;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.WorldRender;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ColorSetting;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import net.minecraft.world.phys.Vec3;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Breadcrumbs: a 2 px line strip along the path the player walked, fading out over 14 blocks and cut at 24.
 * Ported verbatim on lane B's world mode (R1: LINE_STRIP with per-vertex colour).
 */
@InDevelopment
public class Breadcrumbs extends Module {
    private final List<Vec3> breadcrumbsPath = new CopyOnWriteArrayList<>();

    public Breadcrumbs() {
        super(ModuleCategory.RENDER, "Breadcrumbs", "Shows your taken path");
        this.registerSetting(new BooleanSetting("Fade Out", "Makes distant breadcrumbs fade out", true));
        this.registerSetting(new ColorSetting("Color", "The crumbs color", ClientColors.LIGHT_GREYISH_BLUE.getColor()));
    }

    @EventTarget
    public void onMove(EventMove event) {
        if (event.getX() != 0.0 || event.getY() != 0.0 || event.getZ() != 0.0) {
            this.breadcrumbsPath.add(mc.player.position());
        }
    }

    @EventTarget
    public void onWorldLoad(EventLoadWorld event) {
        this.breadcrumbsPath.clear();
    }

    @Override
    public void onDisable() {
        this.breadcrumbsPath.clear();
    }

    private static Vec3 relative(Vec3 position) {
        return position.subtract(WorldRender.cameraPos());
    }

    @EventTarget
    public void onRender3D(EventRender3D event) {
        if (mc.player == null) {
            return;
        }
        Vec3 player = new Vec3(WorldRender.lerpX(mc.player), WorldRender.lerpY(mc.player), WorldRender.lerpZ(mc.player));
        int color = this.parseSettingValueToIntBySettingName("Color");
        boolean fadeOut = this.getBooleanValueFromSettingName("Fade Out");

        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glEnable(GL11.GL_LINE_SMOOTH);
        GL11.glLineWidth(2.0F);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glDepthMask(false);
        GL11.glColor4fv(RenderUtil.method17709(RenderUtil.applyAlpha(color, 0.5F)));
        GL11.glBegin(GL11.GL_LINE_STRIP);

        for (Vec3 crumb : this.breadcrumbsPath) {
            double distance = crumb.distanceTo(player);
            double fade = !fadeOut ? 0.6F : 1.0 - Math.min(1.0, distance / 14.0);
            if (!(distance > 24.0)) {
                Vec3 rel = relative(crumb);
                GL11.glColor4fv(RenderUtil.method17709(RenderUtil.applyAlpha(color, (float) fade)));
                GL11.glVertex3d(rel.x, rel.y, rel.z);
            }
        }

        Vec3 rel = relative(player);
        GL11.glVertex3d(rel.x, rel.y, rel.z);
        GL11.glEnd();
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_DEPTH_TEST);
        GL11.glDisable(GL11.GL_LINE_SMOOTH);
        GL11.glDepthMask(true);
        GL11.glDisable(GL11.GL_BLEND);
        GL11.glColor4d(1.0, 1.0, 1.0, 1.0);
    }
}
