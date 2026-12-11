package com.mentalfrostbyte.jello.module.impl.render.worldrender;

import com.mentalfrostbyte.jello.module.impl.render.jello.esp.util.Class2329;
import com.mentalfrostbyte.jello.util.game.world.BoundingBox;

/**
 * TEMPORARY. The {@code RenderUtil} members lane B is adding for M4 (R2 boxes, R3/R4 stencil), with the same
 * signatures, so M4 compiles before they merge. They draw nothing; every module using them is
 * {@code @InDevelopment}. When B's members are on main: replace {@code PendingRender.} with {@code RenderUtil.} at
 * the call sites and delete this class.
 */
public final class PendingRender {
    private PendingRender() {
    }

    /** R2: {@code RenderUtil.renderWireframeBox(BoundingBox, int)}, width 2.8. */
    public static void renderWireframeBox(BoundingBox box, int color) {
    }

    /** R2: {@code RenderUtil.renderWireframeBox(BoundingBox, float, int)}. */
    public static void renderWireframeBox(BoundingBox box, float width, int color) {
    }

    /** R2: {@code RenderUtil.render3DColoredBox(BoundingBox, int)}. */
    public static void render3DColoredBox(BoundingBox box, int color) {
    }

    /** R3: {@code RenderUtil.method11477(Class2329)}, switch the world stencil from write to test. */
    public static void method11477(Class2329 mode) {
    }

    /** R4: {@code RenderUtil.useEntityOutlineMask(Class2329)}, test against the vanilla entity outline target. */
    public static void useEntityOutlineMask(Class2329 mode) {
    }
}
