package com.mentalfrostbyte.jello.module.impl.render.jello.esp;

import com.mentalfrostbyte.jello.event.impl.game.render.EventRender3D;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.EntityGlow;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.EspHalo;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.EspTargets;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.ModelWireframe;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.WorldRender;
import com.mentalfrostbyte.jello.module.settings.impl.ColorSetting;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6World;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Jello "Shadow" ESP: a soft {@code shadow.png} halo around each player, cut out by the player's silhouette, plus a
 * thin outline in the "Color" setting, through walls. Drawn on the UI 6 world canvas ({@link Ui6World}).
 * <p>
 * 1.16 did it with a stencil silhouette pass (players re-rendered with depth ALWAYS), the halo drawn where stencil != 1,
 * and a {@code glPolygonMode(LINE)} re-render (2 px lines) drawn where stencil != 1 too, so only the half of each edge
 * line outside the silhouette shows: a thin outline. Here:
 * <ul>
 *     <li>silhouette mask: the entity outline target (NEEDS.md R4). The players glow client-side for it
 *     ({@link EntityGlow#setMaskOnly}), without vanilla's thick outline overlay;</li>
 *     <li>halo: a billboard above each player, outside the silhouettes;</li>
 *     <li>outline: the model's face edges ({@link ModelWireframe}) as 2 px lines in the "Color" setting, outside the
 *     silhouettes. 1.16 lit them with the colour as ambient light; the default colour (near white) saturates either way,
 *     so the lines take the colour unlit.</li>
 * </ul>
 */
public class ShadowESP extends Module {
    public ShadowESP() {
        super(ModuleCategory.RENDER, "Shadow", "Draws a line arround entities");
        this.registerSetting(new ColorSetting("Color", "The tracers color", ClientColors.LIGHT_GREYISH_BLUE.getColor()));
    }

    @Override
    public void onEnable() {
        EntityGlow.setMaskOnly(this, this::isValid, entity -> this.parseSettingValueToIntBySettingName("Color") & 0xFFFFFF);
    }

    @Override
    public void onDisable() {
        EntityGlow.clear(this);
    }

    @EventTarget
    public void onRender(EventRender3D event) {
        if (mc.player != null && mc.level != null) {
            try (Ui6World world = Ui6World.begin()) {
                world.clip(Ui6World.Clip.OUTSIDE_ENTITIES);
                this.drawHalos(world);
                this.drawOutlines(world);
            }
        }
    }

    /** Old method16606: the halo billboard above each player. */
    private void drawHalos(Ui6World world) {
        int color = RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), 0.8F);
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (this.isValid(entity)) {
                EspHalo.draw(world, entity, color);
            }
        }
    }

    /** Old applyRenderMode(OUTLINE): the players' model edges, 2 px, in the "Color" setting. */
    private void drawOutlines(Ui6World world) {
        int color = this.parseSettingValueToIntBySettingName("Color");
        Vec3 cam = WorldRender.cameraPos();
        float partialTicks = WorldRender.partialTicks();
        world.lineWidth(2.0F).start(Ui6World.Mode.LINES);
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (this.isValid(entity)) {
                ModelWireframe.edges((LivingEntity) entity, partialTicks, cam, (x0, y0, z0, x1, y1, z1) -> {
                    world.vertex(x0, y0, z0, color);
                    world.vertex(x1, y1, z1, color);
                });
            }
        }
        world.end();
    }

    /** Players other than the local one, not invisible, not bots (the old check ignored the parent's Show settings). */
    public boolean isValid(Entity entity) {
        return entity instanceof Player && !(entity instanceof LocalPlayer) && !entity.isInvisible() && !EspTargets.isBot(entity);
    }
}
