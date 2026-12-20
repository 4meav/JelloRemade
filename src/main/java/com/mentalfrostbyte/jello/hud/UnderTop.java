package com.mentalfrostbyte.jello.hud;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.Spring;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.pill.StatusPill;
import com.mentalfrostbyte.jello.module.impl.gui.jello.Compass;
import org.jspecify.annotations.Nullable;

/**
 * The default top offset of a card at the top centre (Look Info, BlockInfo): its own place, or below the compass and the
 * status pill while they show there (user, 2026-12-20). It slides as they come and go, and only until the player puts
 * the card somewhere else.
 */
public final class UnderTop {
    private static final int GAP = 6;
    /** Not asked for this long (ms): the card was away, so it comes back in its place without sliding there. */
    private static final long AWAY = 250L;

    private final int top;
    private final Spring at;
    private long askedAt;

    public UnderTop(int top) {
        this.top = top;
        this.at = new Spring(top, Spring.SOFT_OMEGA);
    }

    /** Where the card's top is now; {@code hidden}: nothing of the card shows, so it needn't slide. */
    public int offset(SigmaHudElement card, boolean hidden) {
        long now = System.currentTimeMillis();
        boolean away = hidden || now - this.askedAt > AWAY;
        this.askedAt = now;
        // the compass, the pill and the card all hide while the player list shows: the card keeps its place until they are back
        if (!HudState.isPlayerListShown()) {
            float scale = HudLayoutStore.scaleOf(card.id());
            SigmaHudElement.Size size = card.size();
            int w = Math.round(size.width() * scale);
            int h = Math.round(size.height() * scale);
            Client client = Client.getInstance();
            Compass compass = client.moduleManager == null ? null : client.moduleManager.getModuleByClass(Compass.class);
            int y = clear(this.top, (HudState.width() - w) / 2 + card.defaultOffsetX(), w, h, HudState.height(),
                    compass == null ? null : compass.shownBox(), StatusPill.INSTANCE.shownBox());
            this.at.target(y);
            if (away) {
                this.at.snap(y);
            }
        }
        return Math.round(this.at.get());
    }

    /**
     * The top for a {@code w} by {@code h} card at {@code x} that would sit at {@code top}: below every box {left, top,
     * right, bottom} it would lie on, or {@code top} when that would push it onto the crosshair.
     */
    static int clear(int top, int x, int w, int h, int windowH, float @Nullable []... boxes) {
        int y = top;
        for (int i = 0; i < boxes.length; i++) { // the place below one box can lie on another
            for (float[] box : boxes) {
                if (box != null && x < box[2] && x + w > box[0] && y < box[3] && y + h > box[1]) {
                    y = (int) Math.ceil(box[3]) + GAP;
                }
            }
        }
        return y + h + GAP <= windowH / 2 ? y : top;
    }
}
