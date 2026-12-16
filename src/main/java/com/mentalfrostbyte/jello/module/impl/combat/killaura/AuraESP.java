package com.mentalfrostbyte.jello.module.impl.combat.killaura;

import com.mentalfrostbyte.jello.gui.base.animations.Animation;
import com.mentalfrostbyte.jello.module.impl.combat.KillAura;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.WorldShapes;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6World;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * KillAura's target ring: a ring of radius 0.6 that bobs from the feet to 0.4 above the head every 1.8 s, with a
 * vertical alpha gradient strip and a 2.2-px outline. Drawn inside {@code EventRender3D}, on the UI 6 world canvas.
 * <p>
 * Differences from upstream:
 * <ul>
 *     <li>Partial ticks come from the {@code DeltaTracker}; the camera position from {@code mainCamera()}.</li>
 *     <li>The alpha factor: upstream passed {@code Animation.getDuration()} (250), so {@code glColor4f} clamped the
 *     gradient top to 1 and the fade-out never showed. The clamp is now explicit, which keeps the old look on a
 *     backend that does not clamp.</li>
 * </ul>
 */
public class AuraESP {
    public static Minecraft mc = Minecraft.getInstance();
    public final KillAura killauraMod;

    public AuraESP(KillAura killaura) {
        this.killauraMod = killaura;
    }

    public void renderEsp(Entity entity) {
        Animation animation = this.killauraMod.entityAnimation.get(entity);
        if (animation == null) {
            return;
        }

        float partialTicks = entity.isAlive() ? mc.getDeltaTracker().getGameTimeDeltaPartialTick(false) : 0.0F;
        Vec3 position = entity.getPosition(partialTicks).subtract(mc.gameRenderer.mainCamera().position());

        short period = 1800;
        float progress = (float) (System.currentTimeMillis() % (long) period) / (float) period;
        boolean descending = progress > 0.5F;
        progress = !descending ? progress * 2.0F : 1.0F - progress * 2.0F % 1.0F;
        Vec3 base = position.add(0.0, (entity.getBbHeight() + 0.4F) * progress, 0.0);
        float sine = (float) Math.sin((double) progress * Math.PI);
        try (Ui6World world = Ui6World.begin()) {
            this.drawRing(world, base, descending, 0.45F * sine, 0.6F, 0.35F * sine, animation.getDuration());
        }
    }

    /**
     * @param base       the ring's middle, camera-relative
     * @param descending which edge of the strip is opaque
     * @param height     strip height
     * @param radius     ring radius
     * @param alpha      base alpha
     * @param alphaScale alpha multiplier (see the class note)
     */
    public void drawRing(Ui6World world, Vec3 base, boolean descending, float height, float radius, float alpha, float alphaScale) {
        int step = (int) (360.0F / (40.0F * radius));
        int rgb = this.killauraMod.parseSettingValueToIntBySettingName("ESP Color") & 0xFFFFFF;
        float stripAlpha = Math.min(1.0F, alpha * alphaScale);

        // the gradient wall: a triangle strip, seen from its front only
        List<Vector3f> wall = new ArrayList<>();
        List<Integer> colors = new ArrayList<>();
        for (int angle = 0; angle <= 360 + step; angle += step) {
            int a = angle > 360 ? 0 : angle;
            float x = (float) (base.x + Math.sin((double) a * Math.PI / 180.0) * (double) radius);
            float z = (float) (base.z + Math.cos((double) a * Math.PI / 180.0) * (double) radius);
            wall.add(new Vector3f(x, (float) base.y, z));
            colors.add(RenderUtil.applyAlpha(rgb, !descending ? 0.0F : stripAlpha));
            wall.add(new Vector3f(x, (float) (base.y + height), z));
            colors.add(RenderUtil.applyAlpha(rgb, descending ? 0.0F : stripAlpha));
        }

        world.start(Ui6World.Mode.TRIANGLES);
        for (int i = 0; i + 2 < wall.size(); i++) {
            int first = (i & 1) == 0 ? i : i + 1;
            int second = (i & 1) == 0 ? i + 1 : i;
            WorldShapes.triangle(world, wall.get(first), wall.get(second), wall.get(i + 2),
                    colors.get(first), colors.get(second), colors.get(i + 2));
        }
        world.end();

        float lineAlpha = Math.min(1.0F, (0.5F + 0.5F * alpha) * alphaScale);
        world.lineWidth(2.2F).start(Ui6World.Mode.LINE_STRIP);
        for (int i = !descending ? 1 : 0; i < wall.size(); i += 2) {
            WorldShapes.vertex(world, wall.get(i), RenderUtil.applyAlpha(rgb, lineAlpha));
        }
        world.end();
    }
}
