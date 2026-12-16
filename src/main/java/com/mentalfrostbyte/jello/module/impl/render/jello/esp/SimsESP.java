package com.mentalfrostbyte.jello.module.impl.render.jello.esp;

import com.mentalfrostbyte.jello.event.impl.game.render.EventRender3D;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.EspTargets;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.WorldRender;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.WorldShapes;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6World;
import com.mentalfrostbyte.jello.util.game.player.combat.CombatUtil;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.jello.util.game.world.blocks.BlockUtil;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import team.sdhq.eventBus.annotations.EventTarget;

import java.awt.Color;

/**
 * Jello "Sims" ESP: a spinning, bobbing green plumbob over each player. Sixteen triangles on the UI 6 world
 * canvas, back faces left out as before.
 */
public class SimsESP extends Module {
    private static final Color[] COLORS = new Color[]{
            new Color(136, 217, 72),
            new Color(124, 189, 72),
            new Color(103, 181, 75),
            new Color(136, 217, 72),
            new Color(124, 189, 72),
            new Color(103, 181, 75),
            new Color(136, 217, 72),
            new Color(103, 181, 75)
    };

    public SimsESP() {
        super(ModuleCategory.RENDER, "Sims", "You know what it is");
    }

    /** Old method16214: upper half (8 faces), then the lower half darkened by 0.2. */
    private static void drawPlumbob(Ui6World world, Matrix4f at) {
        for (int angle = 0; angle <= 315; angle += 45) {
            Matrix4f face = new Matrix4f(at).rotateY((float) Math.toRadians(angle));
            drawFace(world, face, COLORS[angle / 45].getRGB());
        }

        Matrix4f under = new Matrix4f(at).rotateY((float) Math.PI);
        for (int angle = 0; angle <= 315; angle += 45) {
            Matrix4f face = new Matrix4f(under).rotateY((float) Math.toRadians(angle)).rotateX((float) Math.PI);
            drawFace(world, face, 0xFF000000 | RenderUtil.method17691(COLORS[angle / 45].getRGB(), 0.2F));
        }
    }

    /** Old method16215 (the glNormal3f call is a lighting-only no-op and was dropped). */
    private static void drawFace(Ui6World world, Matrix4f face, int color) {
        face.translate(0.0F, 0.0F, 0.25F).rotateX((float) Math.toRadians(-30.0));
        WorldShapes.triangle(world,
                face.transformPosition(new Vector3f(0.0F, 0.5F, 0.0F)),
                face.transformPosition(new Vector3f(-0.105F, 0.0F, 0.0F)),
                face.transformPosition(new Vector3f(0.105F, 0.0F, 0.0F)), color, color, color);
    }

    /** Old method16216. */
    private static void drawAt(Ui6World world, double x, double y, double z, Entity entity) {
        float bob = (float) (entity.tickCount % 100 - 50);
        if (bob < 0.0F) {
            bob *= -1.0F;
        }

        Matrix4f at = new Matrix4f()
                .translate((float) (x - WorldRender.cameraPos().x), (float) (y - WorldRender.cameraPos().y),
                        (float) (z - WorldRender.cameraPos().z))
                .rotateY((float) Math.toRadians(-(entity.tickCount % 180 * 2)))
                .translate(0.0F, 0.7F + bob / 500.0F, 0.0F);
        drawPlumbob(world, at);
    }

    @EventTarget
    public void onRender3D(EventRender3D event) {
        if (mc.player == null || mc.level == null) {
            return;
        }
        try (Ui6World world = Ui6World.begin()) {
            world.start(Ui6World.Mode.TRIANGLES);
            for (Player player : BlockUtil.sortPlayersFarthestFirst(CombatUtil.getAllPlayersInWorld())) {
                if (player != mc.player && !EspTargets.isBot(player)) {
                    drawAt(world, WorldRender.lerpX(player), WorldRender.lerpY(player) + player.getBbHeight(), WorldRender.lerpZ(player), player);
                }
            }
            world.end();
        }
    }
}
