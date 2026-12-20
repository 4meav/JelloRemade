package com.mentalfrostbyte.jello.gui.ui6.world;

import net.minecraft.world.item.ItemStack;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.compat.gl.SigmaFrame;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRenderWorldLabels;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;
import com.mojang.blaze3d.platform.Window;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import team.sdhq.eventBus.EventBus;

/**
 * Labels pinned to points in the world, drawn on UI 6 in screen space. A camera-facing billboard projects to one scale
 * and one shift, so a label painted in its own units lands where the billboard in the world pass drew it.
 * <p>
 * The HUD is extracted before the world is drawn, with the frame's camera already in place, so the projection is made
 * here and not taken from the world pass (which would trail the camera by a frame).
 * <p>
 * Each label has its own {@link Look}, whatever the style setting: labels Jello 5 already had keep its look, labels for
 * features new since Jello 6 draw in the Jello 6 look (user, 2026-12-18).
 */
public final class WorldLabels {
    /**
     * The look a label draws in. {@code JELLO5}: a label Jello 5 had, or another Jello 5 design element; the look of
     * the HUD pass these labels are drawn in ({@code HudStyleMixin}). {@code JELLO6}: a label for a feature new since
     * Jello 6, with no Jello 5 design behind it.
     */
    public enum Look { JELLO5, JELLO6 }

    private static final float NEAR = 0.05F;
    /** The look of the label being painted (render thread only). */
    private static Look painting = Look.JELLO5;

    private final Matrix4f matrix;
    private final Vec3 eye;
    private final int width;
    private final int height;
    /** Framebuffer px one block covers at one block's depth. */
    private final float focal;
    private final Vector4f clip = new Vector4f();

    private WorldLabels(float partialTicks) {
        Minecraft mc = Minecraft.getInstance();
        Camera camera = mc.gameRenderer.mainCamera();
        Matrix4f view = camera.getViewRotationMatrix(new Matrix4f());
        Matrix4f projection = camera.getViewRotationProjectionMatrix(new Matrix4f()).mul(new Matrix4f(view).invert());
        float focalY = Math.abs(projection.m11());

        LocalPlayer player = mc.player;
        if (mc.options.bobView().get() && mc.getCameraEntity() == player && player != null) {
            float walk = player.avatarState().getBackwardsInterpolatedWalkDistance(partialTicks);
            float bob = player.avatarState().getInterpolatedBob(partialTicks);
            projection.translate(Mth.sin(walk * Mth.PI) * bob * 0.5F, -Math.abs(Mth.cos(walk * Mth.PI) * bob), 0.0F);
            projection.rotateZ(Mth.sin(walk * Mth.PI) * bob * 3.0F * Mth.DEG_TO_RAD);
            projection.rotateX(Math.abs(Mth.cos(walk * Mth.PI - 0.2F) * bob) * 5.0F * Mth.DEG_TO_RAD);
        }

        Window window = mc.getWindow();
        this.matrix = projection.mul(view);
        this.eye = camera.position();
        this.width = window.getWidth();
        this.height = window.getHeight();
        this.focal = focalY * window.getHeight() / 2.0F;
    }

    /** From the HUD mixin, under vanilla's first layer: also with the HUD hidden (F1), as the world pass was. */
    public static void render(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker) {
        Minecraft mc = Minecraft.getInstance();
        if (Client.dontRenderHand || mc.player == null || mc.level == null || mc.gui.screen() instanceof LevelLoadingScreen
                || !EventBus.hasListeners(EventRenderWorldLabels.class)) {
            return;
        }

        SigmaFrame.begin(graphics, true);
        try {
            EventBus.call(new EventRenderWorldLabels(new WorldLabels(deltaTracker.getGameTimeDeltaPartialTick(false))));
        } finally {
            SigmaFrame.end();
        }
    }

    /** A Jello 5 {@link #billboard(double, double, double, float, Look, Runnable) billboard}. */
    public void billboard(double x, double y, double z, float blocksPerUnit, Runnable painter) {
        this.billboard(x, y, z, blocksPerUnit, Look.JELLO5, painter);
    }

    /**
     * Runs {@code painter} as a label of {@code look}, with the origin on the world point (x, y, z) and one unit worth
     * {@code blocksPerUnit} blocks there. Does nothing for a point behind the camera.
     */
    public void billboard(double x, double y, double z, float blocksPerUnit, Look look, Runnable painter) {
        this.place(x, y, z, blocksPerUnit, look, painter);
    }

    /**
     * Runs {@code painter} as a label of {@code look} that is the same size at any distance, with the origin on the world
     * point (x, y, z). Does nothing for a point behind the camera.
     */
    public void pinned(double x, double y, double z, Look look, Runnable painter) {
        this.place(x, y, z, 0.0F, look, painter);
    }

    /** @param blocksPerUnit 0: the label keeps its size */
    private void place(double x, double y, double z, float blocksPerUnit, Look look, Runnable painter) {
        this.clip.set((float) (x - this.eye.x), (float) (y - this.eye.y), (float) (z - this.eye.z), 1.0F);
        this.matrix.transform(this.clip);
        if (this.clip.w < NEAR) {
            return;
        }

        float unit = SigmaFrame.scaleFactor;
        float screenX = (this.clip.x / this.clip.w * 0.5F + 0.5F) * this.width / unit;
        float screenY = (0.5F - this.clip.y / this.clip.w * 0.5F) * this.height / unit;
        GL11.glPushMatrix();
        if (blocksPerUnit > 0.0F) {
            float scale = blocksPerUnit * this.focal / this.clip.w / unit;
            GL11.glTranslatef(screenX, screenY, 0.0F);
            GL11.glScalef(scale, scale, 1.0F);
        } else {
            GL11.glTranslatef(Math.round(screenX * unit) / unit, Math.round(screenY * unit) / unit, 0.0F);
        }
        paint(look, painter);
        GL11.glPopMatrix();
    }

    /** Runs {@code painter} as a label of {@code look}, where it is: for one drawn in screen space. */
    public static void paint(Look look, Runnable painter) {
        Look outer = painting;
        painting = look;
        try {
            painter.run();
        } finally {
            painting = outer;
        }
    }

    /**
     * True while a Jello 6 label paints. Labels and the pieces below ask this, not {@link GuiUx#six()}, which inside
     * the HUD pass always reads Jello 5. Tokens still read Jello 5 there: a Jello 6 label using {@link #panel} or
     * {@link #bar} gets Jello 5's control radius (8, not 10) and card shadow.
     */
    public static boolean six() {
        return painting == Look.JELLO6;
    }

    // ---- the pieces labels are made of -----------------------------------------------------------------------------

    /**
     * A label's panel: the old square fill in its soft shadow {@code spread} wide in Jello 5, a rounded card in Jello 6.
     */
    public static void panel(float x, float y, float w, float h, int color, float spread) {
        if (six()) {
            float radius = GuiUx.radius("control");
            GuiUx.shadow(x, y, w, h, radius, "card", 1.0F);
            GuiUx.round(x, y, w, h, radius, color);
        } else {
            GuiUx.shadow(x, y, w, h, spread, 0.5F);
            GuiUx.box(x, y, w, h, color);
        }
    }

    /** The dark blue the tags sit on. */
    public static int background() {
        return RenderUtil.applyAlpha(RenderUtil.method17690(ClientColors.LIGHT_GREYISH_BLUE.getColor(),
                ClientColors.DEEP_TEAL.getColor(), 75.0F), 0.5F);
    }

    /** An item's icon alone, as the labels always showed it: no count, no durability bar. */
    public static void icon(ItemStack stack, float x, float y, float size) {
        ItemStack shown = stack.getCount() == 0 ? new ItemStack(stack.getItem()) : stack.copy();
        if (shown.isDamaged()) {
            shown.setDamageValue(0);
        }
        boolean flat = !six();
        GuiUx.draw(c -> c.item(shown, x, y, size, false, flat));
    }

    /**
     * A bar along a panel's lower edge, {@code fraction} of its width: flush in Jello 5, a rounded bar inside the
     * corners in Jello 6.
     */
    public static void bar(float x, float y, float w, float h, float fraction, int color) {
        float filled = Math.max(0.0F, Math.min(1.0F, fraction));
        if (six()) {
            float inset = GuiUx.radius("control") / 2.0F;
            GuiUx.round(x + inset, y - 1.0F, (w - inset * 2.0F) * filled, h, h / 2.0F, color);
        } else {
            GuiUx.box(x, y, w * filled, h, color);
        }
    }
}
