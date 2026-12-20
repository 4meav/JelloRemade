package com.mentalfrostbyte.jello.module.impl.gui.info;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.gui.host.SigmaClock;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.Spring;
import com.mentalfrostbyte.jello.hud.HudState;
import com.mentalfrostbyte.jello.hud.SigmaHudElement;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.mixin.misc.MultiPlayerGameModeAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * Look info's Break ring: a thin ring round the crosshair that fills with vanilla's own mining progress
 * ({@code MultiPlayerGameMode.destroyProgress}), with the percentage and "Iron Ore · 0.3 s left" beneath. When the
 * block breaks the ring turns green with a check, holds a moment, then fades. Instant breaks never start a ring.
 * <p>Centred on the screen by default, so the ring sits round the crosshair; the HUD editor can move it.
 */
final class BreakRing implements SigmaHudElement {
    private static final float RADIUS = 15.0F;
    private static final float THICKNESS = 2.0F;
    private static final float WIDTH = 170.0F;
    /** Ring, gap, two lines of text, mirrored above so the ring is the element's centre. */
    /** How far the ring and its two lines reach below (and above) the crosshair, before {@link InfoStyle#scale()}. */
    static final float HALF_HEIGHT = RADIUS + 10 + 20 + 2 + 14;
    private static final long DONE_HOLD_MS = 450;

    private final LookInfo module;
    private final Spring shown = new Spring(0.0F, Spring.SOFT_OMEGA);
    private final Spring progress = new Spring(0.0F, Spring.FAST_OMEGA);
    /** 0 = mining (white), 1 = broken (green). */
    private final Spring done = new Spring(0.0F, Spring.DEFAULT_OMEGA);

    private @Nullable BlockPos pos;
    private @Nullable BlockState state;
    private String name = "";
    private float lastProgress;
    private float secondsLeft;
    private long doneAt = -1;

    BreakRing(LookInfo module) {
        this.module = module;
    }

    @Override
    public String id() {
        return "sigma.look.breakring";
    }

    @Override
    public String displayName() {
        return JelloText.t("module.lookinfo.setting.break_ring", "Break ring");
    }

    @Override
    public Anchor defaultAnchor() {
        return Anchor.CENTER;
    }

    @Override
    public int defaultOffsetX() {
        return 0;
    }

    @Override
    public int defaultOffsetY() {
        return 0;
    }

    @Override
    public boolean isVisible() {
        return this.module.showsBreakRing();
    }

    @Override
    public Size size() {
        float s = InfoStyle.scale();
        return new Size((int) Math.ceil(WIDTH * s), (int) Math.ceil(2 * HALF_HEIGHT * s));
    }

    @Override
    public void render(float partialTicks) {
        Minecraft mc = Minecraft.getInstance();
        this.update(mc);

        boolean preview = InfoStyle.editorOpen() && this.shown.target() == 0.0F && this.shown.get() < 0.01F;
        float a = preview ? 1.0F : this.shown.get();
        if (a < 0.01F || HudState.isPlayerListShown()) {
            return;
        }

        float s = InfoStyle.scale();
        InfoStyle.push(s);
        try {
            HudUx.frame(() -> this.draw(preview, a));
        } finally {
            InfoStyle.pop();
        }
    }

    private void update(Minecraft mc) {
        MultiPlayerGameMode gameMode = mc.gameMode;
        if (mc.player == null || mc.level == null || gameMode == null) {
            this.shown.target(0.0F);
            return;
        }

        long now = SigmaClock.millis();
        if (gameMode.isDestroying()) {
            MultiPlayerGameModeAccessor accessor = (MultiPlayerGameModeAccessor) gameMode;
            BlockPos at = accessor.sigmaMisc$getDestroyBlockPos();
            BlockState state = mc.level.getBlockState(at);
            float value = Math.max(0.0F, Math.min(1.0F, accessor.sigmaMisc$getDestroyProgress()));
            if (!at.equals(this.pos) || this.doneAt >= 0) {
                // A new block (or mining again after a break): start from empty.
                this.progress.snap(value);
                this.done.snap(0.0F);
                this.doneAt = -1;
            }
            this.pos = at.immutable();
            this.state = state;
            this.name = state.getBlock().getName().getString();
            this.lastProgress = value;
            float perTick = state.getDestroyProgress(mc.player, mc.level, at);
            this.secondsLeft = perTick > 0.0F ? (float) Math.ceil((1.0F - value) / perTick) / 20.0F : 0.0F;
            this.progress.target(value);
            this.shown.target(1.0F);
            return;
        }

        if (this.pos != null && this.doneAt < 0) {
            // Mining stopped: broken if the block changed, otherwise given up.
            BlockState now0 = mc.level.getBlockState(this.pos);
            boolean broken = this.state != null && now0 != this.state && this.lastProgress > 0.0F;
            if (broken) {
                this.doneAt = now;
                this.progress.target(1.0F);
                this.done.target(1.0F);
            } else {
                this.shown.target(0.0F);
                this.pos = null;
            }
        }
        if (this.doneAt >= 0 && now - this.doneAt > DONE_HOLD_MS) {
            this.shown.target(0.0F);
            if (this.shown.get() < 0.01F) {
                this.pos = null;
                this.doneAt = -1;
            }
        }
    }

    private void draw(boolean preview, float a) {
        float cx = WIDTH / 2.0F;
        float cy = HALF_HEIGHT;
        float p = preview ? 0.68F : this.progress.get();
        float d = preview ? 0.0F : this.done.get();
        int ringColor = HudUx.mix(0xFFFFFFFF, HudUx.GREEN, d);

        HudUx.arc(cx, cy, RADIUS, THICKNESS, 0.0F, 360.0F, HudUx.alpha(0xFFFFFFFF, 0.22F * a * (1.0F - d)));
        float sweep = Math.max(0.0F, Math.min(1.0F, p)) * 360.0F;
        if (sweep > 0.5F) {
            HudUx.arc(cx, cy, RADIUS, THICKNESS, 0.0F, sweep, HudUx.alpha(ringColor, 0.95F * a));
        }

        float y = cy + RADIUS + 10;
        String name = preview ? JelloText.t("modtext.lookinfo.sampleOre", "Iron Ore") : this.name;
        if (d > 0.5F) {
            int green = HudUx.alpha(HudUx.GREEN, a);
            InfoStyle.check(cx - 7, y + 2, 14, 1.8F, green);
            y += 20;
            HudUx.textCentered(HudUx.LIGHT14, cx, y, name, HudUx.alpha(0xFFFFFFFF, 0.7F * a));
            return;
        }

        String percent = Math.round(p * 100.0F) + "%";
        HudUx.tabular(HudUx.LIGHT18, cx - HudUx.tabularWidth(HudUx.LIGHT18, percent) / 2.0F, y, percent, HudUx.alpha(0xFFFFFFFF, a));
        y += HudUx.height(HudUx.LIGHT18) + 2;
        String detail = name + "  ·  " + JelloText.t("modtext.lookinfo.left", "{0} left", InfoStyle.seconds(preview ? 0.3F : this.secondsLeft));
        HudUx.textCentered(HudUx.LIGHT14, cx, y, detail, HudUx.alpha(0xFFFFFFFF, 0.7F * a));
    }
}
