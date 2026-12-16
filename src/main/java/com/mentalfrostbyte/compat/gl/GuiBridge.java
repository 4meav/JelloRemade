package com.mentalfrostbyte.compat.gl;

import com.mentalfrostbyte.compat.pipeline.SigmaPipelines;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.item.TrackingItemStackRenderState;
import net.minecraft.client.renderer.state.gui.pip.GuiEntityRenderState;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.LivingEntity;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Quaternionfc;
import org.joml.Vector3f;

/**
 * Vanilla GUI content drawn from inside a Sigma 2D frame, placed with the current Sigma matrices and scissor.
 * Submitted after the Sigma geometry drawn so far, so Sigma drawing before it stays below and drawing after it on top.
 */
public final class GuiBridge {
    /** Full-bright, as 1.16's {@code renderEntityStatic(..., 15728880)}. */
    private static final int FULL_BRIGHT = 15728880;

    private GuiBridge() {
    }

    /**
     * The 1.16 GUI entity draw ({@code InfoHUD.drawEntityOnScreen}): feet at ({@code x}, {@code y}), {@code scale}
     * units per block, the entity as it is in the world (its own body and head rotation), seen with no camera rotation.
     *
     * @param x     feet x in the current modelview (Sigma units)
     * @param y     feet y in the current modelview
     * @param scale units per block in the current modelview
     */
    public static void drawEntity(float x, float y, float scale, LivingEntity entity) {
        if (GlState.target == null) {
            GlState.warnOnce("entity-outside-frame", "drawEntityOnScreen outside a Sigma 2D frame dropped");
            return;
        }

        EntityRenderDispatcher dispatcher = Minecraft.getInstance().getEntityRenderDispatcher();
        EntityRenderState state = dispatcher.getRenderer(entity).createRenderState(entity, 1.0F);
        drawEntityState(x, y, scale, state, entity.getBbHeight(), new Quaternionf());
    }

    /**
     * Jello's floating panel (Alerts, alt manager): the rectangle with corners of {@code radius} in {@code color} and the
     * drop shadow of 1.16's {@code floating_corner} / {@code floating_border} textures, drawn per framebuffer pixel
     * instead of from the 36 px textures (blocky at GUI scale 2 and up). False outside a Sigma 2D frame (world mode),
     * where the caller draws the textures. Leaves the GL state alone.
     */
    public static boolean drawFloatingPanel(float x, float y, float width, float height, float radius, int color) {
        if (GlWorld.active || GlState.target == null) {
            return false;
        }

        GlState.emitRoundedPanel(x, y, x + width, y + height, radius, color);
        return true;
    }

    /**
     * As {@link #drawEntity}, for a render state built without an entity (no level, e.g. a player model from the main
     * menu). {@code boxHeight} is the entity height in blocks (the picture box is sized from it); {@code extraRotation}
     * is applied after the upright flip (1.16 code that tilted the model towards the mouse).
     */
    public static void drawEntityState(float x, float y, float scale, EntityRenderState state, float boxHeight,
                                       Quaternionfc extraRotation) {
        drawEntityState(x, y, scale, state, boxHeight, extraRotation, 1.0F);
    }

    /**
     * As {@link #drawEntityState(float, float, float, EntityRenderState, float, Quaternionfc)}, at an opacity: below 1 the
     * model is blitted by {@link GuiEntityAlphaPip}, at 1 by vanilla's renderer. Added by lane M7 (Info HUD player model).
     */
    public static void drawEntityState(float x, float y, float scale, EntityRenderState state, float boxHeight,
                                       Quaternionfc extraRotation, float alpha) {
        if (!(alpha > 0.004F)) {
            return;
        }
        if (GlState.target == null) {
            GlState.warnOnce("entity-outside-frame", "drawEntityOnScreen outside a Sigma 2D frame dropped");
            return;
        }

        GlState.flushBatch();
        Vector3f feet = GlState.modelview.transformPosition(x, y, 0.0F, new Vector3f());
        Vector3f unit = GlState.modelview.transformDirection(1.0F, 0.0F, 0.0F, new Vector3f());
        float size = scale * unit.length();
        if (!(size > 0.0F)) {
            return;
        }

        state.shadowPieces.clear();
        state.outlineColor = 0;
        state.lightCoords = FULL_BRIGHT;

        // A box around the model with room for held items and poses; the model is placed inside it by translation.
        float height = Math.max(boxHeight, 1.0F) * size;
        int x0 = (int) Math.floor(feet.x - height);
        int x1 = (int) Math.ceil(feet.x + height);
        int y0 = (int) Math.floor(feet.y - height * 1.5F);
        int y1 = (int) Math.ceil(feet.y + height * 0.5F);
        float centerX = (x0 + x1) / 2.0F;
        float centerY = (y0 + y1) / 2.0F;
        // The picture-in-picture renderer scales by size and puts the origin at the box centre (y down), then rotates
        // the model upright, as 1.16's scale(1, 1, -1) + ZP 180.
        Vector3f translation = new Vector3f((feet.x - centerX) / size, (feet.y - centerY) / size, 0.0F);
        Quaternionf rotation = new Quaternionf().rotateZ((float) Math.PI).mul(extraRotation);
        if (alpha >= 0.999F) {
            GlState.target.addPicturesInPictureState(
                    new GuiEntityRenderState(state, translation, rotation, null, x0, y0, x1, y1, size, scissor()));
        } else {
            ScreenRectangle scissor = scissor();
            GlState.target.addPicturesInPictureState(new GuiEntityAlphaPip.State(state, translation, rotation, x0, y0, x1, y1,
                    size, alpha, scissor, PictureInPictureRenderState.getBounds(x0, y0, x1, y1, scissor)));
        }
    }

    /**
     * 1.16 {@code ItemRenderer.renderItemIntoGUI(stack, x, y)}: the item's GUI model in the 16 x 16 box at (x, y) of the
     * current modelview (no count or durability bar), with its GL state changes (blend on with 770/771, color white,
     * alpha test off, depth test on). Drawn at its on-screen size by {@link GuiItemPip}; in world mode (a billboard) as
     * the item's image on the box, which is what 1.16's flattened item was.
     */
    public static void renderItemIntoGui(ItemStack stack, int x, int y) {
        if (GlWorld.active) {
            TrackingItemStackRenderState item = guiModel(stack);
            if (item != null) {
                GlWorld.item(item, x, y, 16.0F, 16.0F);
            }
        } else if (GlState.target == null) {
            GlState.warnOnce("item-outside-frame", "renderItemIntoGUI outside a Sigma 2D frame dropped");
        } else if (!stack.isEmpty()) {
            submitItem(stack, x, y);
        }

        RenderSystem116.enableBlend();
        RenderSystem116.blendFunc(770, 771);
        RenderSystem116.color4f(1.0F, 1.0F, 1.0F, 1.0F);
        RenderSystem116.disableAlphaTest();
        RenderSystem116.enableDepthTest();
    }

    private static void submitItem(ItemStack stack, int x, int y) {
        Vector3f a = GlState.modelview.transformPosition(x, y, 0.0F, new Vector3f());
        Vector3f b = GlState.modelview.transformPosition(x + 16.0F, y + 16.0F, 0.0F, new Vector3f());
        float minX = Math.min(a.x, b.x), maxX = Math.max(a.x, b.x);
        float minY = Math.min(a.y, b.y), maxY = Math.max(a.y, b.y);
        int x0 = (int) Math.floor(minX), x1 = (int) Math.ceil(maxX);
        int y0 = (int) Math.floor(minY), y1 = (int) Math.ceil(maxY);
        if (x1 <= x0 || y1 <= y0) {
            return;
        }

        TrackingItemStackRenderState item = guiModel(stack);
        if (item == null) {
            return;
        }

        GlState.flushBatch();
        ScreenRectangle scissor = scissor();
        ScreenRectangle bounds = PictureInPictureRenderState.getBounds(x0, y0, x1, y1, scissor);
        GlState.target.addPicturesInPictureState(new GuiItemPip.State(item, x0, y0, x1, y1,
                (minX + maxX) / 2.0F - (x0 + x1) / 2.0F, (minY + maxY) / 2.0F - (y0 + y1) / 2.0F,
                maxX - minX, maxY - minY, scissor, bounds));
    }

    /** The item's GUI model, resolved as 1.16 did (no world, no entity), or null when there is nothing to draw. */
    private static @Nullable TrackingItemStackRenderState guiModel(ItemStack stack) {
        TrackingItemStackRenderState item = new TrackingItemStackRenderState();
        Minecraft.getInstance().getItemModelResolver().updateForTopItem(item, stack, ItemDisplayContext.GUI, null, null, 0);
        return item.isEmpty() ? null : item;
    }

    /** The GPU view of a compat (Slick) texture, for UI 6 to draw; null when it has none. Render thread only. */
    public static @Nullable GpuTextureView view(int textureId) {
        CompatTexture texture = GlState.textures.get(textureId);
        return texture == null ? null : texture.ensureUploaded();
    }

    /**
     * 1.16 {@code Framebuffer.framebufferRender(width, height)}: the render target drawn over the whole window, opaque,
     * clipped by the current scissor, with the GL state changes it made (blend, alpha test, lighting and depth test
     * off, texture on, color white, nothing bound, framebuffer-sized ortho projection and a fresh modelview).
     */
    public static void drawRenderTarget(GpuTextureView view) {
        if (GlState.target == null) {
            GlState.warnOnce("render-target-outside-frame", "framebufferRender outside a Sigma 2D frame dropped");
            return;
        }

        GlState.flushBatch();
        GpuSampler sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
        float w = (float) GlState.framebufferWidth / GlState.guiScale;
        float h = (float) GlState.framebufferHeight / GlState.guiScale;
        // Render target rows start at the bottom: v = 1 at the top of the window.
        GlState.emitExternalQuad(SigmaPipelines.gui(true, false), view, sampler, 0.0F, 0.0F, w, h, 0.0F, 1.0F, 1.0F, 0.0F,
                GlState.ALPHA_TEST_OFF);
        GlState.flushBatch();

        GL11.glMatrixMode(GL11.GL_PROJECTION);
        GL11.glLoadIdentity();
        GL11.glOrtho(0.0, GlState.framebufferWidth, GlState.framebufferHeight, 0.0, 1000.0, 3000.0);
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        GL11.glLoadIdentity();
        GL11.glTranslatef(0.0F, 0.0F, -2000.0F);
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glDisable(GL11.GL_ALPHA_TEST);
        GL11.glDisable(GL11.GL_BLEND);
        GL11.glEnable(GL11.GL_COLOR_MATERIAL);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
        GL11.glDepthMask(true);
        GL11.glColorMask(true, true, true, true);
        RenderSystem116.syncCacheWithState();
    }

    /** The GL scissor in GUI units, or null when the scissor test is off. */
    private static @Nullable ScreenRectangle scissor() {
        if (!GlState.scissorTest) {
            return null;
        }

        int[] r = GlState.scissorRect();
        float gs = GlState.guiScale;
        int x0 = (int) Math.floor(r[0] / gs);
        int y0 = (int) Math.floor(r[1] / gs);
        int x1 = (int) Math.ceil(r[2] / gs);
        int y1 = (int) Math.ceil(r[3] / gs);
        return new ScreenRectangle(x0, y0, Math.max(0, x1 - x0), Math.max(0, y1 - y0));
    }
}
