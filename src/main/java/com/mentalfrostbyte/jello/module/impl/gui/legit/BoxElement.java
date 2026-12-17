package com.mentalfrostbyte.jello.module.impl.gui.legit;

import com.mentalfrostbyte.jello.hud.HudColumn;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.jello.module.Module;

/**
 * A movable HUD element that draws one value object: {@link #live} is what to show now (null for nothing), and
 * {@link #sample} is what the HUD editor shows and sizes by while there is nothing. An element without an anchor stacks
 * in the left module column.
 */
public abstract class BoxElement<T> implements HudColumn.Member {
    protected final Module module;
    private final String id;
    private final Anchor anchor;

    protected BoxElement(Module module, String id, Anchor anchor) {
        this.module = module;
        this.id = id;
        this.anchor = anchor;
    }

    /** The content now, or null for nothing. Called every frame, twice. */
    protected abstract T live();

    protected abstract T sample();

    protected abstract Size measure(T content);

    /** Draws {@code content} at the origin, inside an open UI 6 frame. */
    protected abstract void paint(T content, Size size);

    @Override
    public String id() {
        return this.id;
    }

    @Override
    public String displayName() {
        return this.module.getName();
    }

    @Override
    public boolean inColumn() {
        return this.anchor == null;
    }

    @Override
    public Anchor defaultAnchor() {
        return this.inColumn() ? HudColumn.Member.super.defaultAnchor() : this.anchor;
    }

    @Override
    public boolean isVisible() {
        return LegitHud.live(this.module);
    }

    @Override
    public boolean hideInDebug() {
        return true;
    }

    @Override
    public Size size() {
        T content = this.live();
        return this.measure(content != null ? content : this.sample());
    }

    @Override
    public void render(float partialTicks) {
        T content = this.live();
        if (content == null && LegitHud.editing()) {
            content = this.sample();
        }
        if (content != null) {
            this.draw(content);
        }
    }

    @Override
    public void renderPreview(float partialTicks) {
        this.draw(this.sample());
    }

    private void draw(T content) {
        Size size = this.measure(content);
        HudUx.frame(() -> this.paint(content, size));
    }
}
