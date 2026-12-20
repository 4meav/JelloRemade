package com.mentalfrostbyte.jello.module.impl.render.visx;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender3D;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.WorldRender;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.WorldShapes;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ColorSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6World;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * TotemPopGhosts (lane VISX): when a player pops a totem, a translucent copy of their pose stays at the pop spot and
 * fades out while drifting up (Jello white by default). The copy is a box mannequin with the vanilla humanoid
 * proportions and the player's body/head rotation, walk swing and sneak at the moment of the pop, drawn in the
 * world pass ({@link EventRender3D}) on the UI 6 world canvas.
 */
public class TotemPopGhosts extends Module implements TotemPops.Listener {
    private static final int MAX_GHOSTS = 32;
    /** Model pixels to blocks (the player renderer scales the 16 px-per-block model by 0.9375). */
    private static final float PIXEL = 0.9375F / 16.0F;
    private static final float RISE = 0.35F;

    private final NumberSetting<Float> duration;
    private final ColorSetting color;
    private final BooleanSetting self;
    private final BooleanSetting throughWalls;
    private final List<Ghost> ghosts = new ArrayList<>();
    private ClientLevel level;

    /** One frozen pose. Angles in degrees, limb swing as {@code WalkAnimationState}. */
    public record Ghost(Vec3 pos, float bodyYaw, float headYaw, float pitch, float limbPos, float limbSpeed,
                        boolean crouching, long bornNanos) {
    }

    static {
        // One listener for every instance (a mode switch or a new module builds new ones); it finds the live one.
        TotemPops.addListener(pop -> {
            TotemPopGhosts module = Client.getInstance().getModule(TotemPopGhosts.class);
            if (module != null) {
                module.onPop(pop);
            }
        });
    }

    public TotemPopGhosts() {
        super(ModuleCategory.RENDER, "TotemPopGhosts", "Shows a fading ghost where a player popped a totem");
        this.registerSetting(this.duration = new NumberSetting<>("Duration", "Seconds the ghost stays", 1.5F, 0.5F, 5.0F, 0.1F));
        this.registerSetting(this.color = new ColorSetting("Color", "Ghost color", 0xFFFFFFFF));
        this.registerSetting(this.self = new BooleanSetting("Self", "Also show your own pops", false));
        this.registerSetting(this.throughWalls = new BooleanSetting("Through walls", "Draw ghosts through blocks", false));
    }

    @Override
    public void onDisable() {
        this.ghosts.clear();
    }

    /** The live ghosts (dev check). */
    public List<Ghost> ghosts() {
        return this.ghosts;
    }

    @Override
    public void onPop(TotemPops.Pop pop) {
        if (!this.isEnabled() || (pop.self() && !this.self.getCurrentValue())) {
            return;
        }
        Avatar entity = pop.entity();
        if (this.ghosts.size() >= MAX_GHOSTS) {
            this.ghosts.removeFirst();
        }
        this.ghosts.add(new Ghost(pop.pos(), entity.yBodyRot, entity.yHeadRot, entity.getXRot(),
                entity.walkAnimation.position(), Math.min(1.0F, entity.walkAnimation.speed()),
                entity.isCrouching(), System.nanoTime()));
    }

    @EventTarget
    public void onRender3D(EventRender3D event) {
        if (mc.level != this.level) {
            this.level = mc.level;
            this.ghosts.clear();
        }
        if (this.ghosts.isEmpty()) {
            return;
        }
        long now = System.nanoTime();
        double life = this.duration.getCurrentValue() * 1.0E9;
        Vec3 cam = WorldRender.cameraPos();
        int rgb = this.color.getCurrentValue();

        try (Ui6World world = Ui6World.begin()) {
            world.depth(!this.throughWalls.getCurrentValue()).lineWidth(1.6F);
            for (Iterator<Ghost> it = this.ghosts.iterator(); it.hasNext(); ) {
                Ghost ghost = it.next();
                float t = (float) ((now - ghost.bornNanos()) / life);
                if (t >= 1.0F) {
                    it.remove();
                    continue;
                }
                float fade = (1.0F - t) * (1.0F - t);
                this.drawGhost(world, ghost, cam, t, RenderUtil.applyAlpha(rgb, 0.28F * fade), RenderUtil.applyAlpha(rgb, 0.75F * fade));
            }
        }
    }

    private void drawGhost(Ui6World world, Ghost g, Vec3 cam, float t, int fill, int line) {
        // Ease-out rise and a slight swell, so the ghost lifts off the player.
        float ease = 1.0F - (1.0F - t) * (1.0F - t);
        float scale = PIXEL * (1.0F + 0.06F * ease);
        float crouchDrop = g.crouching() ? -0.125F : 0.0F;

        // Front of the model is +Z; yaw 0 faces south (+Z).
        Matrix4f model = new Matrix4f()
                .translate((float) (g.pos().x - cam.x), (float) (g.pos().y - cam.y + RISE * ease + crouchDrop), (float) (g.pos().z - cam.z));
        WorldShapes.rotate(model, -g.bodyYaw(), 0.0F, 1.0F, 0.0F).scale(scale);

        float swing = g.limbPos() * 0.6662F;
        float speed = g.limbSpeed();
        float legR = deg((float) Math.cos(swing) * 1.4F * speed);
        float legL = deg((float) Math.cos(swing + Math.PI) * 1.4F * speed);
        float armR = deg((float) Math.cos(swing + Math.PI) * speed);
        float armL = deg((float) Math.cos(swing) * speed);
        float headYaw = -wrap(g.headYaw() - g.bodyYaw());

        boolean sneak = g.crouching();
        float bodyTilt = sneak ? deg(0.5F) : 0.0F;
        float neck = sneak ? 24.0F - 3.2F : 24.0F;
        float headY = sneak ? 24.0F - 4.2F : 24.0F;
        float armTilt = sneak ? deg(0.4F) : 0.0F;
        float legZ = sneak ? -4.0F : 0.0F;

        // Body: 8x12x4 hanging from the neck.
        this.part(world, model, 0, neck, 0, bodyTilt, 0, -4, -12, -2, 4, 0, 2, fill, line);
        // Head: 8x8x8 on the neck.
        this.part(world, model, 0, headY, 0, g.pitch(), headYaw, -4, 0, -4, 4, 8, 4, fill, line);
        // Arms: 4x12x4 from the shoulders.
        this.part(world, model, -5, neck - 2, 0, armR + armTilt, 0, -3, -10, -2, 1, 2, 2, fill, line);
        this.part(world, model, 5, neck - 2, 0, armL + armTilt, 0, -1, -10, -2, 3, 2, 2, fill, line);
        // Legs: 4x12x4 from the hips.
        this.part(world, model, -1.9F, 12, legZ, legR, 0, -2, -12, -2, 2, 0, 2, fill, line);
        this.part(world, model, 1.9F, 12, legZ, legL, 0, -2, -12, -2, 2, 0, 2, fill, line);
    }

    /** A box in model pixels, relative to its pivot, rotated (degrees) about the pivot: yaw first, then pitch. */
    private void part(Ui6World world, Matrix4f model, float px, float py, float pz, float pitch, float yaw,
                      float x1, float y1, float z1, float x2, float y2, float z2, int fill, int line) {
        Matrix4f at = new Matrix4f(model).translate(px, py, pz);
        WorldShapes.rotate(at, yaw, 0.0F, 1.0F, 0.0F);
        WorldShapes.rotate(at, pitch, 1.0F, 0.0F, 0.0F);
        AABB box = new AABB(x1, y1, z1, x2, y2, z2);
        WorldShapes.box(world, at, box, fill);
        WorldShapes.wireBox(world, at, box, line);
    }

    private static float deg(float radians) {
        return radians * (180.0F / (float) Math.PI);
    }

    private static float wrap(float degrees) {
        float d = degrees % 360.0F;
        if (d >= 180.0F) {
            d -= 360.0F;
        } else if (d < -180.0F) {
            d += 360.0F;
        }
        return d;
    }
}
