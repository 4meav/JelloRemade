package com.mentalfrostbyte.jello.plugin;

import com.mentalfrostbyte.jello.hud.SigmaHudElement;

/**
 * A plugin's HUD element as the HUD pass and editor see it: the id carries the plugin id, and an exception from any
 * call turns the plugin off (once) instead of being logged every frame.
 */
final class GuardedHudElement implements SigmaHudElement {
    private static final Size NONE = new Size(1, 1);

    private final LoadedPlugin plugin;
    private final SigmaHudElement element;
    private final String id;

    GuardedHudElement(LoadedPlugin plugin, SigmaHudElement element) {
        this.plugin = plugin;
        this.element = element;
        String own = element.id();
        String prefix = plugin.info.id() + ".";
        this.id = own != null && own.startsWith(prefix) ? own : prefix + own;
    }

    private boolean live() {
        return this.plugin.running && this.plugin.error == null;
    }

    private void fail(String what, Throwable exception) {
        PluginManager.fail(this.plugin, "HUD element " + this.id + " (" + what + ")", exception);
    }

    @Override
    public String id() {
        return this.id;
    }

    @Override
    public Anchor defaultAnchor() {
        try {
            Anchor anchor = this.element.defaultAnchor();
            return anchor != null ? anchor : Anchor.TOP_LEFT;
        } catch (RuntimeException | LinkageError exception) {
            this.fail("defaultAnchor", exception);
            return Anchor.TOP_LEFT;
        }
    }

    @Override
    public Size size() {
        if (!this.live()) {
            return NONE;
        }
        try {
            Size size = this.element.size();
            return size != null ? size : NONE;
        } catch (RuntimeException | LinkageError exception) {
            this.fail("size", exception);
            return NONE;
        }
    }

    @Override
    public void render(float partialTicks) {
        if (!this.live()) {
            return;
        }
        try {
            this.element.render(partialTicks);
        } catch (RuntimeException | LinkageError exception) {
            this.fail("render", exception);
        }
    }

    @Override
    public boolean isVisible() {
        if (!this.live()) {
            return false;
        }
        try {
            return this.element.isVisible();
        } catch (RuntimeException | LinkageError exception) {
            this.fail("isVisible", exception);
            return false;
        }
    }

    @Override
    public String displayName() {
        try {
            return this.element.displayName();
        } catch (RuntimeException | LinkageError exception) {
            return this.id;
        }
    }

    @Override
    public int defaultOffsetX() {
        try {
            return this.element.defaultOffsetX();
        } catch (RuntimeException | LinkageError exception) {
            return 10;
        }
    }

    @Override
    public int defaultOffsetY() {
        try {
            return this.element.defaultOffsetY();
        } catch (RuntimeException | LinkageError exception) {
            return 10;
        }
    }

    @Override
    public boolean defaultShown() {
        try {
            return this.element.defaultShown();
        } catch (RuntimeException | LinkageError exception) {
            return false;
        }
    }

    @Override
    public int defaultLayer() {
        try {
            return this.element.defaultLayer();
        } catch (RuntimeException | LinkageError exception) {
            return 0;
        }
    }

    @Override
    public void renderPreview(float partialTicks) {
        if (!this.live()) {
            return;
        }
        try {
            this.element.renderPreview(partialTicks);
        } catch (RuntimeException | LinkageError exception) {
            this.fail("renderPreview", exception);
        }
    }

    @Override
    public boolean hideInDebug() {
        try {
            return this.element.hideInDebug();
        } catch (RuntimeException | LinkageError exception) {
            return false;
        }
    }
}
