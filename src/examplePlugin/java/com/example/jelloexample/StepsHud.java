package com.example.jelloexample;

import com.mentalfrostbyte.jello.hud.SigmaHudElement;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;

/** One HUD line, "1,234 blocks walked", while Step Counter is on. Move or hide it in the HUD editor. */
final class StepsHud implements SigmaHudElement {
    private static final int COLOR = 0xF2FFFFFF;

    @Override
    public String id() {
        return "steps";
    }

    @Override
    public String displayName() {
        return "Step Counter";
    }

    @Override
    public Anchor defaultAnchor() {
        return Anchor.MIDDLE_LEFT;
    }

    @Override
    public boolean isVisible() {
        return StepCounter.active();
    }

    @Override
    public Size size() {
        return new Size(HudUx.width(HudUx.LIGHT20, text(StepCounter.blocks())), HudUx.height(HudUx.LIGHT20));
    }

    @Override
    public void render(float partialTicks) {
        draw(StepCounter.blocks());
    }

    @Override
    public void renderPreview(float partialTicks) {
        draw(1234);
    }

    private static void draw(long blocks) {
        HudUx.frame(() -> HudUx.text(HudUx.LIGHT20, 0, 0, text(blocks), COLOR));
    }

    private static String text(long blocks) {
        if (ExamplePlugin.units != null && ExamplePlugin.units.getCurrentValue().equals("Kilometres")) {
            return String.format(java.util.Locale.ROOT, "%.2f km walked", blocks / 1000.0);
        }
        return String.format(blocks == 1 ? "%,d block walked" : "%,d blocks walked", blocks);
    }
}
