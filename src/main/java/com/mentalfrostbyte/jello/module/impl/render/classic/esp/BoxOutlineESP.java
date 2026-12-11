package com.mentalfrostbyte.jello.module.impl.render.classic.esp;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.compat.gl.RenderSystem116;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender3D;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.render.jello.esp.util.Class2329;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.EspTargets;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.WorldRender;
import com.mentalfrostbyte.jello.module.settings.impl.ColorSetting;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import com.mentalfrostbyte.jello.util.client.render.Resources;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.player.PlayerUtil;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import com.mentalfrostbyte.jello.util.game.world.BoundingBox;
import com.mentalfrostbyte.jello.util.game.world.PositionUtil;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * "Box Outline" ESP (Jello and Classic): the outer outline of each target's box, 3 px, α .35 (Jello) / .8 (Classic),
 * plus (Jello) the {@code shadow.png} halo over players. Ported verbatim; the stencil trick runs on lane B's
 * world-mode mask emulation (NEEDS.md R3): filled boxes write the mask, wires and halo draw where mask != 1.
 */
public class BoxOutlineESP extends Module {
    public int color = RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), 0.8F);

    public BoxOutlineESP() {
        super(ModuleCategory.RENDER, "Box Outline", "Draws a line arround players");
        this.registerSetting(new ColorSetting("Color", "The tracers color", ClientColors.LIGHT_GREYISH_BLUE.getColor()));
    }

    @EventTarget
    public void onRender(EventRender3D event) {
        if (mc.player != null && mc.level != null) {
            this.setupState();
            RenderUtil.method11476();
            GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
            this.drawBoxes(false);
            RenderUtil.method11477(Class2329.field15941);
            GL11.glLineWidth(3.0F);
            RenderSystem116.alphaFunc(518, 0.0F);
            RenderSystem116.enableAlphaTest();
            this.drawHalos();
            GL11.glColor4f(1.0F, 1.0F, 1.0F, 0.1F);
            GL11.glEnable(GL11.GL_BLEND);
            this.drawBoxes(true);
            GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
            RenderUtil.method11478();
            this.restoreState();
        }
    }

    /** Old method16507: Jello only, players only. */
    private void drawHalos() {
        if (Client.getInstance().clientMode != ClientMode.JELLO) {
            return;
        }
        for (Entity entity : mc.level.entitiesForRendering()) {
            boolean player = PlayerUtil.getEntityCategory(entity) == PlayerUtil.EntityTypeCategory.PLAYER
                    && this.access().getBooleanValueFromSettingName("Show Players");
            boolean visible = !entity.isInvisible() || this.access().getBooleanValueFromSettingName("Show Invisibles");
            if (!EspTargets.isBot(entity) && player && visible && entity != mc.player) {
                double x = PositionUtil.getRelativePosition(entity).x;
                double y = PositionUtil.getRelativePosition(entity).y;
                double z = PositionUtil.getRelativePosition(entity).z;
                GL11.glPushMatrix();
                GL11.glAlphaFunc(519, 0.0F);
                GL11.glTranslated(x, y, z);
                GL11.glTranslatef(0.0F, entity.getBbHeight(), 0.0F);
                GL11.glTranslatef(0.0F, 0.1F, 0.0F);
                GL11.glRotatef(WorldRender.cameraYaw(), 0.0F, -1.0F, 0.0F);
                GL11.glScalef(-0.11F, -0.11F, -0.11F);
                RenderUtil.drawImage2(
                        -entity.getBbWidth() * 22.0F,
                        -entity.getBbHeight() * 5.5F,
                        entity.getBbWidth() * 44.0F,
                        entity.getBbHeight() * 21.0F,
                        Resources.shadowPNG,
                        // Measured against the old client (Lane V's jello-esp capture): this halo darkens 1.25x as much as
                        // Shadow ESP's, which passes the same 0.8-alpha colour, i.e. 1.16 drew it at full alpha here.
                        this.color | 0xFF000000,
                        false);
                GL11.glPopMatrix();
            }
        }
    }

    /** Old method16508: {@code wire} false = mask pass (filled boxes), true = the outline pass. */
    private void drawBoxes(boolean wire) {
        double camX = WorldRender.cameraPos().x;
        double camY = WorldRender.cameraPos().y;
        double camZ = WorldRender.cameraPos().z;
        float partialTicks = WorldRender.partialTicks();
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (EspTargets.isTarget(this, entity)) {
                GL11.glPushMatrix();
                GL11.glTranslated(-camX, -camY, -camZ);
                GL11.glDisable(GL11.GL_DEPTH_TEST);
                GL11.glEnable(GL11.GL_BLEND);
                int color = this.parseSettingValueToIntBySettingName("Color");
                // Old: the box at the current tick position, moved back by (1 - pt) of the last tick's motion.
                double dx = (entity.getX() - entity.xOld) * partialTicks - (entity.getX() - entity.xOld);
                double dy = (entity.getY() - entity.yOld) * partialTicks - (entity.getY() - entity.yOld);
                double dz = (entity.getZ() - entity.zOld) * partialTicks - (entity.getZ() - entity.zOld);
                // 1.16 BoundingBox.expand(0.1F) grew the min corner by 0.1 and the max corner by 0.2; the box sits that way
                // in the old client (checked against Lane V's jello-esp capture), so it is built here as it was drawn.
                AABB moved = entity.getBoundingBox().move(dx, dy, dz);
                BoundingBox box = new BoundingBox(moved.minX - 0.1F, moved.minY - 0.1F, moved.minZ - 0.1F,
                        moved.maxX + 0.2F, moved.maxY + 0.2F, moved.maxZ + 0.2F);
                if (wire) {
                    RenderUtil.renderWireframeBox(box, 3.0F, RenderUtil2.applyAlpha(color,
                            Client.getInstance().clientMode != ClientMode.JELLO ? 0.8F : 0.35F));
                } else {
                    RenderUtil.render3DColoredBox(box, ClientColors.LIGHT_GREYISH_BLUE.getColor());
                }

                GL11.glDisable(GL11.GL_BLEND);
                GL11.glPopMatrix();
            }
        }
    }

    /** Old method16509 (lighting / point / lightmap calls are no-ops in world mode). */
    private void setupState() {
        GL11.glLineWidth(3.0F);
        GL11.glEnable(GL11.GL_LINE_SMOOTH);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glEnable(GL11.GL_ALPHA_TEST);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
    }

    /** Old method16510. */
    private void restoreState() {
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
    }
}
