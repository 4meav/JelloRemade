package com.mentalfrostbyte.jello.gui.impl.jello.baritone.common;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.gui.base.elements.impl.critical.Screen;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import com.mentalfrostbyte.jello.util.system.math.smoothing.EasingFunctions;
import net.minecraft.client.Minecraft;

import java.util.Date;

/**
 * Base of the new Baritone screens. It is MapsScreen's frame, unchanged: 200 ms easeOutBack scale from 0.8,
 * a DEEP_TEAL 25 % veil over the blurred game, Esc closes. The card (shadow, white panel, title above it)
 * is a {@link JelloCard} child, laid out like MapPanel. Sizes are window pixels ("Sigma units").
 */
public abstract class JelloCardScreen extends Screen {
    protected static final Minecraft mc = Minecraft.getInstance();
    private final Date openedAt = new Date();
    protected final JelloCard card;

    /**
     * @param name      screen id (UI config key)
     * @param title     "Baritone", "Goto", ... drawn above the card in Medium 40
     * @param maxWidth  card width cap; the card is min(max, window - 40), at least 300
     * @param maxHeight card height cap; min(max, window - 80), at least 200
     * @param sidebar   width of the left column with its divider, 0 for none (MapPanel uses 260)
     */
    protected JelloCardScreen(String name, String title, int maxWidth, int maxHeight, int sidebar) {
        super(name);
        int width = Math.max(300, Math.min(maxWidth, mc.getWindow().getScreenWidth() - 40));
        int height = Math.max(200, Math.min(maxHeight, mc.getWindow().getScreenHeight() - 80));
        this.addToList(this.card = new JelloCard(this, "card", (this.widthA - width) / 2, (this.heightA - height) / 2, width, height, title, sidebar));
        RenderUtil2.blur();
    }

    @Override
    public int getFPS() {
        return 60;
    }

    @Override
    public void updatePanelDimensions(int newHeight, int newWidth) {
        super.updatePanelDimensions(newHeight, newWidth);
        this.setListening(false);
    }

    @Override
    public void keyPressed(int keyCode) {
        super.keyPressed(keyCode);
        if (keyCode == 256 && !this.method13227()) {
            this.close();
        }
    }

    /** Closes to the game, like MapsScreen's Esc. Subclasses save state in {@link #onClose()}. */
    public void close() {
        this.onClose();
        RenderUtil2.resetShaders();
        mc.gui.setScreen(null);
    }

    /** Navigates to another Sigma screen inside the same host (old guiManager.handleScreen(new X())). */
    public void navigate(Screen next) {
        this.onClose();
        Client.getInstance().guiManager.handleScreen(next);
    }

    protected void onClose() {
    }

    /** addToList that hands the child back, for one-line "add, then wire onClick". */
    protected static <T extends CustomGuiScreen> T add(CustomGuiScreen parent, T child) {
        parent.addToList(child);
        return child;
    }

    @Override
    public void draw(float partialTicks) {
        partialTicks = (float) Math.min(200L, new Date().getTime() - this.openedAt.getTime()) / 200.0F;
        float scale = EasingFunctions.easeOutBack(partialTicks, 0.0F, 1.0F, 1.0F);
        this.method13279(0.8F + scale * 0.2F, 0.8F + scale * 0.2F);
        RenderUtil.drawRoundedRect(
                (float) this.xA,
                (float) this.yA,
                (float) (this.xA + this.widthA),
                (float) (this.yA + this.heightA),
                RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.25F * partialTicks)
        );
        super.method13224();
        super.draw(partialTicks);
    }
}
