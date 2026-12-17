package com.mentalfrostbyte.jello.module.impl.gui.jello.panel;

import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.hud.HudState;
import com.mentalfrostbyte.jello.hud.SigmaHudElement;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * A module that owns one movable HUD panel. The module's switch shows it (so it starts hidden), the HUD editor moves,
 * resizes and hides it, and while the module has nothing to show the editor still has its sample to grab.
 */
public abstract class PanelModule extends Module {
    private final Panel panel;

    protected PanelModule(ModuleCategory category, String name, String description, String hudId) {
        super(category, name, description);
        this.setAvailableOnClassic(false);
        this.panel = new Panel(this, hudId);
        HudRegistry.register(this.panel);
    }

    /** Where the panel sits until the user moves it. */
    protected abstract SigmaHudElement.Anchor anchor();

    protected abstract int offsetX();

    protected abstract int offsetY();

    /** False hides the live panel (nothing to show right now). */
    protected boolean hasContent() {
        return true;
    }

    /** The panel's size; {@code preview} asks for the sample the HUD editor shows when there is nothing live. */
    protected abstract SigmaHudElement.Size measure(boolean preview);

    /** Draws at the origin, inside a {@link HudUx#frame}. */
    protected abstract void draw(boolean preview);

    /** The HUD element id, saved in hud.json. */
    public String hudId() {
        return this.panel.id();
    }

    private boolean live() {
        return this.isEnabled() && mc.player != null && mc.level != null && this.hasContent();
    }

    private static final class Panel implements SigmaHudElement {
        private final PanelModule module;
        private final String id;

        private Panel(PanelModule module, String id) {
            this.module = module;
            this.id = id;
        }

        @Override
        public String id() {
            return this.id;
        }

        @Override
        public String displayName() {
            return this.module.getName();
        }

        @Override
        public Anchor defaultAnchor() {
            return this.module.anchor();
        }

        @Override
        public int defaultOffsetX() {
            return this.module.offsetX();
        }

        @Override
        public int defaultOffsetY() {
            return this.module.offsetY();
        }

        @Override
        public boolean isVisible() {
            return this.module.live();
        }

        @Override
        public boolean hideInDebug() {
            return true;
        }

        @Override
        public Size size() {
            return this.module.measure(!this.module.live());
        }

        @Override
        public void render(float partialTicks) {
            if (!HudState.isHudHidden()) {
                HudUx.frame(() -> this.module.draw(false));
            }
        }

        @Override
        public void renderPreview(float partialTicks) {
            boolean preview = !this.module.live();
            HudUx.frame(() -> this.module.draw(preview));
        }
    }
}
