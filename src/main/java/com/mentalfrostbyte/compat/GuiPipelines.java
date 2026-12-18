package com.mentalfrostbyte.compat;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import net.minecraft.client.gui.GuiPipeline;

import java.util.IdentityHashMap;
import java.util.Map;

/**
 * Minecraft 26.4.1 GUI elements name a {@link GuiPipeline} (the GUI's sort key now lives there, not on the
 * {@link RenderPipeline}). Each {@code GuiPipeline.of} takes a new sort key, so every render pipeline gets one wrapper,
 * made the first time it is asked for and reused after.
 */
public final class GuiPipelines {
    private static final Map<RenderPipeline, GuiPipeline> WRAPPERS = new IdentityHashMap<>();

    private GuiPipelines() {
    }

    public static synchronized GuiPipeline of(RenderPipeline pipeline) {
        return WRAPPERS.computeIfAbsent(pipeline, p -> GuiPipeline.of(() -> p));
    }
}
