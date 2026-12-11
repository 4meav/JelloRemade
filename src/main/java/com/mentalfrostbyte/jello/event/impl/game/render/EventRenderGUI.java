package com.mentalfrostbyte.jello.event.impl.game.render;

import com.mentalfrostbyte.jello.event.CancellableEvent;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * Around the scoreboard sidebar; fires only while a sidebar objective is shown, as before. Cancelling the pre event
 * skips the sidebar (the old pre cancel also skipped the HUD drawn after it).
 * <p>
 * {@link #getGraphics()} is the HUD's extractor, so a pose change pushed in pre and popped in post moves the sidebar
 * (1.16 used {@code glTranslatef} around {@code renderScoreboard}).
 */
public class EventRenderGUI extends CancellableEvent {
    public boolean pre;
    private final GuiGraphicsExtractor graphics;

    public EventRenderGUI(boolean pre, GuiGraphicsExtractor graphics) {
        this.pre = pre;
        this.graphics = graphics;
    }

    public GuiGraphicsExtractor getGraphics() {
        return this.graphics;
    }
}
