package com.mentalfrostbyte.jello.module.impl.render.pvp;

import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender3D;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.WorldRender;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ColorSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import net.minecraft.world.phys.Vec3;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Chunk Borders (PvP visuals, a friendlier F3+G): draws the edges of the chunk you stand in (and optionally its
 * neighbours) as vertical lines at the corners and, with "Y Levels", a square at every 16 blocks of height, with the
 * world's bottom and top highlighted. Depth tested, so it shows nothing through walls. Give it a keybind to toggle it.
 */
public class ChunkBorders extends Module {
    private final ColorSetting borderColor;
    private final ColorSetting levelColor;
    private final BooleanSetting yLevels;
    private final BooleanSetting grid;
    private final NumberSetting<Float> radius;
    private final NumberSetting<Float> range;
    private final NumberSetting<Float> width;

    public ChunkBorders() {
        super(ModuleCategory.RENDER, "Chunk Borders", "Shows chunk edges and height levels");
        this.registerSetting(this.borderColor = new ColorSetting("Border Color", "Color of the chunk edges", 0xFFFFD34D));
        this.registerSetting(this.levelColor = new ColorSetting("Level Color", "Color of the 16-block height levels", 0xFF4DB8FF));
        this.registerSetting(this.yLevels = new BooleanSetting("Y Levels", "Draws a square at every 16 blocks of height", true));
        this.registerSetting(this.grid = new BooleanSetting("Grid", "Draws a line every 2 blocks along the edges", false));
        this.registerSetting(this.radius = new NumberSetting<Float>("Radius", "Neighbouring chunks to draw around yours", 0.0F, 0.0F, 3.0F, 1.0F));
        this.registerSetting(this.range = new NumberSetting<Float>("Height Range", "Blocks above and below you to draw", 64.0F, 16.0F, 256.0F, 16.0F));
        this.registerSetting(this.width = new NumberSetting<Float>("Line Width", "Line width in pixels", 2.0F, 1.0F, 5.0F, 0.5F));
    }

    @EventTarget
    public void onRender3D(EventRender3D event) {
        if (mc.player == null || mc.level == null) {
            return;
        }

        Vec3 cam = WorldRender.cameraPos();
        int chunkX = mc.player.chunkPosition().x();
        int chunkZ = mc.player.chunkPosition().z();
        int reach = Math.round(this.radius.getCurrentValue());
        double minWorld = mc.level.getMinY();
        double maxWorld = mc.level.getMaxY();
        double yLow = Math.max(minWorld, Math.floor((cam.y - this.range.getCurrentValue()) / 16.0) * 16.0);
        double yHigh = Math.min(maxWorld, Math.ceil((cam.y + this.range.getCurrentValue()) / 16.0) * 16.0);

        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glEnable(GL11.GL_LINE_SMOOTH);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_DEPTH_TEST);
        GL11.glDepthMask(false);
        GL11.glLineWidth(this.width.getCurrentValue());

        for (int dx = -reach; dx <= reach; dx++) {
            for (int dz = -reach; dz <= reach; dz++) {
                double x0 = (chunkX + dx) * 16.0 - cam.x;
                double z0 = (chunkZ + dz) * 16.0 - cam.z;
                this.drawChunk(x0, z0, yLow - cam.y, yHigh - cam.y, minWorld - cam.y, maxWorld - cam.y, dx == 0 && dz == 0);
            }
        }

        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glDisable(GL11.GL_LINE_SMOOTH);
        GL11.glDisable(GL11.GL_BLEND);
        GL11.glDepthMask(true);
    }

    /** One chunk's lines; all coordinates are relative to the camera. */
    private void drawChunk(double x0, double z0, double yLow, double yHigh, double minWorld, double maxWorld, boolean own) {
        double x1 = x0 + 16.0;
        double z1 = z0 + 16.0;
        int border = RenderUtil.applyAlpha(this.borderColor.getCurrentValue(), own ? 0.95F : 0.5F);
        int level = RenderUtil.applyAlpha(this.levelColor.getCurrentValue(), own ? 0.8F : 0.4F);

        if (this.yLevels.getCurrentValue()) {
            for (double y = yLow; y <= yHigh + 1.0E-6; y += 16.0) {
                boolean edge = y == minWorld || y == maxWorld;
                this.square(x0, z0, x1, z1, y, edge ? border : level);
            }
        }

        this.color(border);
        GL11.glBegin(GL11.GL_LINES);
        double[][] corners = {{x0, z0}, {x1, z0}, {x1, z1}, {x0, z1}};
        for (double[] corner : corners) {
            GL11.glVertex3d(corner[0], yLow, corner[1]);
            GL11.glVertex3d(corner[0], yHigh, corner[1]);
        }

        if (this.grid.getCurrentValue()) {
            for (double d = 2.0; d < 16.0; d += 2.0) {
                GL11.glVertex3d(x0 + d, yLow, z0);
                GL11.glVertex3d(x0 + d, yHigh, z0);
                GL11.glVertex3d(x0 + d, yLow, z1);
                GL11.glVertex3d(x0 + d, yHigh, z1);
                GL11.glVertex3d(x0, yLow, z0 + d);
                GL11.glVertex3d(x0, yHigh, z0 + d);
                GL11.glVertex3d(x1, yLow, z0 + d);
                GL11.glVertex3d(x1, yHigh, z0 + d);
            }
        }

        GL11.glEnd();
    }

    private void square(double x0, double z0, double x1, double z1, double y, int color) {
        this.color(color);
        GL11.glBegin(GL11.GL_LINES);
        GL11.glVertex3d(x0, y, z0);
        GL11.glVertex3d(x1, y, z0);
        GL11.glVertex3d(x1, y, z0);
        GL11.glVertex3d(x1, y, z1);
        GL11.glVertex3d(x1, y, z1);
        GL11.glVertex3d(x0, y, z1);
        GL11.glVertex3d(x0, y, z1);
        GL11.glVertex3d(x0, y, z0);
        GL11.glEnd();
    }

    private void color(int argb) {
        GL11.glColor4f((argb >> 16 & 0xFF) / 255.0F, (argb >> 8 & 0xFF) / 255.0F, (argb & 0xFF) / 255.0F, (argb >>> 24) / 255.0F);
    }
}
