package com.mentalfrostbyte.jello.module.impl.gui.jello.hud;

import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.jello.hud.SigmaHudElement;
import com.mentalfrostbyte.jello.module.Module;
import net.minecraft.client.Minecraft;

/**
 * A Jello HUD element owned by a module: shown while the module is on, drawn in design units times
 * {@link JelloHud#scale()}, faded in and out by {@link JelloHud.Presence}. In the HUD editor it always draws, with
 * sample data when it has nothing live to show.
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
        float scale = JelloHud.scale();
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
        float scale = JelloHud.scale();
        GL11.glPushMatrix();
        try {
            if (scale != 1.0F) {
                GL11.glScalef(scale, scale, 1.0F);
            }
            this.draw(alpha, preview, partialTicks);
        } finally {
            GL11.glPopMatrix();
        }
    }
}
