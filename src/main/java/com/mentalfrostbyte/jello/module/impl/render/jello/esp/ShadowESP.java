package com.mentalfrostbyte.jello.module.impl.render.jello.esp;

import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.compat.gl.RenderSystem116;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender3D;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.render.jello.esp.util.Class2329;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.PendingRender;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.EntityGlow;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.EspTargets;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.WorldRender;
import com.mentalfrostbyte.jello.module.settings.impl.ColorSetting;
import com.mentalfrostbyte.jello.util.client.render.Resources;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.jello.util.game.world.PositionUtil;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Jello "Shadow" ESP: a soft {@code shadow.png} halo around each player, cut out by the player's silhouette, plus a
 * thin outline in the "Color" setting, through walls.
 * <p>
 * 1.16 did it with a stencil silhouette pass (players re-rendered with depth ALWAYS), the halo drawn where stencil != 1,
 * and a {@code glPolygonMode(LINE)} re-render lit with the colour as ambient. 26.x has no polygon mode or stencil in the
 * standard pipelines, so:
 * <ul>
 *     <li>outline: the players glow client-side with the "Color" setting ({@link EntityGlow} + the worldrender mixin),
 *     so vanilla's entity-outline pass draws the coloured edge;</li>
 *     <li>silhouette mask: lane B's world-mode mask, sourced from the entity outline target (NEEDS.md R4);</li>
 *     <li>halo: unchanged, the old billboard {@code drawImage2} on lane B's world mode, outside the mask.</li>
 * </ul>
 * The 1.16 vanilla-nametag and render-layer suppression during the re-render passes is no longer needed: nothing is
 * re-rendered.
 */
@InDevelopment
public class ShadowESP extends Module {
    public ShadowESP() {
        super(ModuleCategory.RENDER, "Shadow", "Draws a line arround entities");
        this.registerSetting(new ColorSetting("Color", "The tracers color", ClientColors.LIGHT_GREYISH_BLUE.getColor()));
    }

    @Override
    public void onEnable() {
        EntityGlow.set(this::isValid, entity -> this.parseSettingValueToIntBySettingName("Color") & 0xFFFFFF);
    }

    @Override
    public void onDisable() {
        EntityGlow.clear();
    }

    @EventTarget
    public void onRender(EventRender3D event) {
        if (mc.player != null && mc.level != null) {
            this.setupState();
            // Mask = the silhouettes vanilla just drew into the entity outline target (our players glow).
            PendingRender.useEntityOutlineMask(Class2329.field15941);
            GL11.glLineWidth(1.0F);
            this.drawHalos();
            RenderSystem116.alphaFunc(518, 0.0F);
            RenderSystem116.enableAlphaTest();
            GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
            RenderUtil.method11478();
            this.restoreState();
        }
    }

    /** Old method16606: the halo billboard above each player, facing the camera's yaw only. */
    public void drawHalos() {
        int color = RenderUtil.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), 0.8F);
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (this.isValid(entity)) {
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
                        color,
                        false);
                GL11.glPopMatrix();
            }
        }
    }

    /** Players other than the local one, not invisible, not bots (the old check ignored the parent's Show settings). */
    public boolean isValid(Entity entity) {
        return entity instanceof Player && !(entity instanceof LocalPlayer) && !entity.isInvisible() && !EspTargets.isBot(entity);
    }

    /** Old method16612. Lighting, point and lightmap calls are no-ops in world mode and were dropped. */
    private void setupState() {
        GL11.glLineWidth(3.0F);
        GL11.glEnable(GL11.GL_LINE_SMOOTH);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glEnable(GL11.GL_ALPHA_TEST);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
    }

    /** Old method16613. */
    private void restoreState() {
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
    }
}
