package com.mentalfrostbyte.jello.module.impl.render.worldrender;

import com.mentalfrostbyte.jello.ui6.gfx.Ui6Texture;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6World;
import com.mentalfrostbyte.jello.util.game.world.PositionUtil;
import net.minecraft.world.entity.Entity;
import com.mentalfrostbyte.jello.util.game.world.PositionUtil.Vector3d;

/** The {@code shadow.png} halo Shadow and Box Outline ESP draw behind a player, turned to the camera's yaw. */
public final class EspHalo {
    private static final String IMAGE = "assets/sigma/gui/alt/shadow.png";
    /** Blocks per unit of 1.16's billboard. */
    private static final double UNIT = 0.11;

    private EspHalo() {
    }

    public static void draw(Ui6World world, Entity entity, int color) {
        Ui6Texture image = Ui6Texture.resource(IMAGE);
        if (image == null) {
            return;
        }

        Vector3d at = PositionUtil.getRelativePosition(entity);
        // 1.16 drew it in whole units, y down from 0.1 above the head; the sizes are kept as it rounded them.
        float top = Math.round(-entity.getBbHeight() * 5.5F);
        float width = Math.round(entity.getBbWidth() * 44.0F);
        float height = Math.round(entity.getBbHeight() * 21.0F);
        double y = at.y + entity.getBbHeight() + 0.1F - (top + height / 2.0F) * UNIT;
        world.billboard(image, at.x, y, at.z, width * UNIT, height * UNIT, true, color);
    }
}
