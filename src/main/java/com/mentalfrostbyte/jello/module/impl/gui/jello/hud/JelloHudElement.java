package com.mentalfrostbyte.jello.module.impl.gui.jello.hud;

import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.jello.hud.HudLayout;
import com.mentalfrostbyte.jello.hud.HudLayoutStore;
import com.mentalfrostbyte.jello.hud.HudState;
import com.mentalfrostbyte.jello.hud.SigmaHudElement;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.jello.module.Module;
import net.minecraft.client.Minecraft;

/**
 * A Jello HUD element owned by a module: shown while the module is on, drawn in design units times
 * {@link JelloHud#scale()} and its own {@link #fit()}, faded in and out by {@link JelloHud.Presence}. In the HUD editor
 * it always draws, with sample data when it has nothing live to show. It always draws wholly on screen: a placement made
 * in a larger window that would hang off the edge of a smaller one is moved back inside.
 */
public abstract class JelloHudElement implements SigmaHudElement {
    protected final Module module;
    private final String id;
    private final String name;
    private final JelloHud.Presence presence;

    protected JelloHudElement(Module module, String id, String name, long lingerMs) {
        this.module = module;
        this.id = id;
        this.name = name;
        this.presence = new JelloHud.Presence(lingerMs);
    }

    /** Width and height in design units (before {@link JelloHud#scale()}). */
    protected abstract float designWidth();

    protected abstract float designHeight();

    /** True while the live element has something to say. Called once per frame. */
    protected abstract boolean relevant(float partialTicks);

    /**
     * Draws at the origin, in design units.
     *
     * @param alpha   the element's fade, 0..1
     * @param preview draw sample data (the HUD editor, with nothing live)
     */
    protected abstract void draw(float alpha, boolean preview, float partialTicks);

    /** Under 1 shrinks the element where its full size would not fit (small windows). 1 by default. */
    protected float fit() {
        return 1.0F;
    }

    private float scale() {
        return JelloHud.scale() * this.fit();
    }

    @Override
    public String id() {
        return this.id;
    }

    @Override
    public String displayName() {
        return this.name;
    }

    @Override
    public boolean isVisible() {
        return this.module.isEnabled();
    }

    @Override
    public boolean hideInDebug() {
        return true;
    }

    @Override
    public Size size() {
        float scale = this.scale();
        return new Size((int) Math.ceil(this.designWidth() * scale), (int) Math.ceil(this.designHeight() * scale));
    }

    @Override
    public void render(float partialTicks) {
        if (Minecraft.getInstance().player == null) {
            return;
        }
        boolean editor = JelloHud.editorOpen();
        boolean relevant = this.relevant(partialTicks);
        float alpha = this.presence.update(relevant);
        if (editor) {
            this.scaled(1.0F, !relevant, partialTicks);
        } else if (alpha > 0.004F) {
            this.scaled(alpha, false, partialTicks);
        }
    }

    @Override
    public void renderPreview(float partialTicks) {
        this.scaled(1.0F, true, partialTicks);
    }

    private void scaled(float alpha, boolean preview, float partialTicks) {
        float scale = this.scale();
        // the HUD pass places elements where their layout says, without a bounds check (the editor's drag clamps, but
        // a window made smaller afterwards does not), so keep the drawing inside the window here
        Size size = this.size();
        HudLayout layout = HudLayoutStore.get(this);
        int screenWidth = HudState.width();
        int screenHeight = HudState.height();
        int x = layout.resolveX(screenWidth, size.width());
        int y = layout.resolveY(screenHeight, size.height());
        int dx = Math.max(0, Math.min(screenWidth - size.width(), x)) - x;
        int dy = Math.max(0, Math.min(screenHeight - size.height(), y)) - y;
        GL11.glPushMatrix();
        try {
            if (dx != 0 || dy != 0) {
                GL11.glTranslatef((float) dx, (float) dy, 0.0F);
            }
            if (scale != 1.0F) {
                GL11.glScalef(scale, scale, 1.0F);
            }
            HudUx.frame(() -> this.draw(alpha, preview, partialTicks));
        } finally {
            GL11.glPopMatrix();
        }
    }
}
