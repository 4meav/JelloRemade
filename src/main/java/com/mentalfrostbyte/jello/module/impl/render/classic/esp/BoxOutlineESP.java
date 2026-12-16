package com.mentalfrostbyte.jello.module.impl.render.classic.esp;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender3D;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.EspHalo;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.EspTargets;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.WorldRender;
import com.mentalfrostbyte.jello.module.settings.impl.ColorSetting;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6World;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.player.PlayerUtil;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * "Box Outline" ESP (Jello and Classic): the outer outline of each target's box, 3 px, α .35 (Jello) / .8 (Classic),
 * plus (Jello) the {@code shadow.png} halo over players. Drawn on the UI 6 world canvas ({@link Ui6World}): the filled
 * boxes make its mask, and wires and halo draw outside it (1.16 used the stencil for that).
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
            try (Ui6World world = Ui6World.begin()) {
                world.mask(() -> this.drawBoxes(world, false));
                world.clip(Ui6World.Clip.OUTSIDE_MASK);
                this.drawHalos(world);
                this.drawBoxes(world, true);
            }
        }
    }

    /** Old method16507: Jello only, players only. */
    private void drawHalos(Ui6World world) {
        if (Client.getInstance().clientMode != ClientMode.JELLO) {
            return;
        }
        for (Entity entity : mc.level.entitiesForRendering()) {
            boolean player = PlayerUtil.getEntityCategory(entity) == PlayerUtil.EntityTypeCategory.PLAYER
                    && this.access().getBooleanValueFromSettingName("Show Players");
            boolean visible = !entity.isInvisible() || this.access().getBooleanValueFromSettingName("Show Invisibles");
            if (!EspTargets.isBot(entity) && player && visible && entity != mc.player) {
                // Measured against the old client (Lane V's jello-esp capture): this halo darkens 1.25x as much as
                // Shadow ESP's, which passes the same 0.8-alpha colour, i.e. 1.16 drew it at full alpha here.
                EspHalo.draw(world, entity, this.color | 0xFF000000);
            }
        }
    }

    /** Old method16508: {@code wire} false = mask pass (filled boxes), true = the outline pass. */
    private void drawBoxes(Ui6World world, boolean wire) {
        Vec3 cam = WorldRender.cameraPos();
        float partialTicks = WorldRender.partialTicks();
        int color = RenderUtil2.applyAlpha(this.parseSettingValueToIntBySettingName("Color"),
                Client.getInstance().clientMode != ClientMode.JELLO ? 0.8F : 0.35F);
        world.lineWidth(3.0F);
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (EspTargets.isTarget(this, entity)) {
                // Old: the box at the current tick position, moved back by (1 - pt) of the last tick's motion.
                double dx = (entity.getX() - entity.xOld) * partialTicks - (entity.getX() - entity.xOld);
                double dy = (entity.getY() - entity.yOld) * partialTicks - (entity.getY() - entity.yOld);
                double dz = (entity.getZ() - entity.zOld) * partialTicks - (entity.getZ() - entity.zOld);
                // 1.16 BoundingBox.expand(0.1F) grew the min corner by 0.1 and the max corner by 0.2; the box sits that way
                // in the old client (checked against Lane V's jello-esp capture), so it is built here as it was drawn.
                AABB moved = entity.getBoundingBox().move(dx - cam.x, dy - cam.y, dz - cam.z);
                AABB box = new AABB(moved.minX - 0.1F, moved.minY - 0.1F, moved.minZ - 0.1F,
                        moved.maxX + 0.2F, moved.maxY + 0.2F, moved.maxZ + 0.2F);
                if (wire) {
                    world.wireBox(box, color);
                } else {
                    world.box(box, -1);
                }
            }
        }
    }
}
