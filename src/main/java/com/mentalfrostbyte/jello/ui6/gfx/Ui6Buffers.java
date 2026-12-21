package com.mentalfrostbyte.jello.ui6.gfx;

import net.minecraft.client.renderer.state.gui.GuiRenderState;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Reused vertex arrays for {@link Ui6Canvas}, so drawing UI 6 makes no garbage once it has warmed up.
 *
 * <ul>
 *   <li><b>Build buffers</b>: the arrays a canvas fills while it batches quads. A canvas takes one when it first draws
 *   and gives it back when it ends.</li>
 *   <li><b>Element arrays</b>: the arrays a batch hands to its {@link Ui6Element}. The GUI renderer reads them after the
 *   frame has been extracted, so they are lent to the element's {@link GuiRenderState} and come back only when a GUI
 *   renderer has drawn and reset that state ({@code mixin.gui.GuiRendererUi6Mixin}). Only states a renderer has drawn
 *   before are lent to, so a state nobody draws never holds pooled arrays. An element array can be longer than its
 *   batch: {@link Ui6Element#buildVertices} reads {@code vertexCount} vertices.</li>
 * </ul>
 * Everything is on the render thread; any other thread gets new arrays, as before.
 */
public final class Ui6Buffers {
    /** Smallest element array, in vertices (a power of two); a batch of one quad has 6. */
    private static final int MIN_SHIFT = 3;
    private static final int BUCKETS = 24;
    /** Free arrays kept per size; more than that are left to the GC. */
    private static final int KEEP = 4096;
    private static final int KEEP_BUILD = 16;

    private static @Nullable Thread renderThread;
    private static final ArrayDeque<Build> BUILD = new ArrayDeque<>();
    @SuppressWarnings("unchecked")
    private static final ArrayDeque<float[]>[] FREE_FLOATS = new ArrayDeque[BUCKETS];
    @SuppressWarnings("unchecked")
    private static final ArrayDeque<int[]>[] FREE_INTS = new ArrayDeque[BUCKETS];
    /** Per state a renderer draws: the arrays lent to its elements since it was last drawn. */
    private static final Map<GuiRenderState, Lent> LENT = new IdentityHashMap<>();

    static {
        for (int i = 0; i < BUCKETS; i++) {
            FREE_FLOATS[i] = new ArrayDeque<>();
            FREE_INTS[i] = new ArrayDeque<>();
        }
    }

    private static final class Lent {
        final List<float[]> floats = new ArrayList<>();
        final List<int[]> ints = new ArrayList<>();
    }

    private Ui6Buffers() {
    }

    private static boolean onRenderThread() {
        return renderThread == Thread.currentThread();
    }

    // ---- build buffers ----

    /** A canvas's build buffer: {@code data} holds {@code colors.length} vertices. */
    record Build(float[] data, int[] colors) {
    }

    /** A build buffer for at least {@code vertices} vertices. */
    static Build build(int vertices) {
        if (onRenderThread()) {
            Build spare = BUILD.pollFirst();
            if (spare != null) {
                return spare;
            }
        }
        return new Build(new float[vertices * Ui6Element.STRIDE], new int[vertices]);
    }

    /** Gives a canvas's build buffer back. */
    static void returnBuild(Build build) {
        if (onRenderThread() && BUILD.size() < KEEP_BUILD) {
            BUILD.addFirst(build);
        }
    }

    // ---- element arrays ----

    private static int bucket(int vertices) {
        int shift = 32 - Integer.numberOfLeadingZeros(Math.max(1, vertices) - 1);
        return Math.max(0, shift - MIN_SHIFT);
    }

    /** {@code vertices} vertices of {@code src} (stride floats each) in an array that lives until {@code state} is drawn. */
    static float[] elementFloats(GuiRenderState state, float[] src, int vertices, int stride) {
        Lent lent = onRenderThread() ? LENT.get(state) : null;
        int bucket = bucket(vertices);
        if (lent == null || bucket >= BUCKETS) {
            return java.util.Arrays.copyOf(src, vertices * stride);
        }
        float[] out = FREE_FLOATS[bucket].pollFirst();
        if (out == null) {
            out = new float[(1 << (bucket + MIN_SHIFT)) * stride];
        }
        System.arraycopy(src, 0, out, 0, vertices * stride);
        lent.floats.add(out);
        return out;
    }

    static int[] elementInts(GuiRenderState state, int[] src, int vertices) {
        Lent lent = onRenderThread() ? LENT.get(state) : null;
        int bucket = bucket(vertices);
        if (lent == null || bucket >= BUCKETS) {
            return java.util.Arrays.copyOf(src, vertices);
        }
        int[] out = FREE_INTS[bucket].pollFirst();
        if (out == null) {
            out = new int[1 << (bucket + MIN_SHIFT)];
        }
        System.arraycopy(src, 0, out, 0, vertices);
        lent.ints.add(out);
        return out;
    }

    /** A GUI renderer is about to draw {@code state}: from now on its elements may borrow arrays. */
    public static void drawing(GuiRenderState state) {
        renderThread = Thread.currentThread();
        LENT.computeIfAbsent(state, s -> new Lent());
    }

    /** A GUI renderer has drawn and reset {@code state}: what its elements borrowed is free again. */
    public static void drawn(GuiRenderState state) {
        Lent lent = LENT.get(state);
        if (lent == null || !onRenderThread()) {
            return;
        }
        for (float[] a : lent.floats) {
            ArrayDeque<float[]> free = FREE_FLOATS[bucket(a.length / Ui6Element.STRIDE)];
            if (free.size() < KEEP) {
                free.addFirst(a);
            }
        }
        for (int[] a : lent.ints) {
            ArrayDeque<int[]> free = FREE_INTS[bucket(a.length)];
            if (free.size() < KEEP) {
                free.addFirst(a);
            }
        }
        lent.floats.clear();
        lent.ints.clear();
    }
}
