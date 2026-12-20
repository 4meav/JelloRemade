package com.mentalfrostbyte.jello.plugin;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.atlas.seed.SeedCheck;
import com.mentalfrostbyte.jello.atlas.seed.SeedFit;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.module.impl.world.seed.SeedStore;
import com.mentalfrostbyte.jello.module.impl.world.seed.SeedWorld;
import com.mentalfrostbyte.jello.plugin.api.PluginSeeds;
import com.mentalfrostbyte.jello.plugin.api.SeedMatch;
import com.mentalfrostbyte.jello.plugin.api.SeedOffer;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.Ui6Theme;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Controls;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Palette;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Widgets;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import org.slf4j.Logger;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.OptionalLong;

/** {@link PluginSeeds} over Jello's saved seeds and the seed map's check. */
final class PluginSeedsImpl implements PluginSeeds {
    private static final float ROW = 68.0F;
    private static final float ROW_STEP = 76.0F;
    private static final SeedMatch BEGINNING = new SeedMatch(SeedMatch.Verdict.CHECKING, 0, 0, false);
    /** Seeds compared at most at one time. */
    private static final int CHECKS = 4;

    private final Logger logger;
    private final Map<Long, SeedCheck> checks = new HashMap<>();
    private boolean keepOwn;
    private SeedOffer last;

    PluginSeedsImpl(Logger logger) {
        this.logger = logger;
    }

    @Override
    public SeedOffer offer(long seed) {
        boolean onServer = !SeedStore.isSingleplayer() && SeedStore.serverKey() != null;
        SeedOffer outcome = offer(onServer, Client.getInstance().clientMode == ClientMode.LEGIT,
                onServer ? SeedStore.current() : OptionalLong.empty(), seed);
        if (outcome == SeedOffer.SAVED) {
            SeedStore.set(seed);
            SeedWorld.preload();
        }
        if (outcome != this.last) {
            this.last = outcome;
            this.logger.info("Offered a world seed: {}", outcome);
        }
        return outcome;
    }

    static SeedOffer offer(boolean onServer, boolean legit, OptionalLong known, long seed) {
        if (!onServer) {
            return SeedOffer.NO_SERVER;
        }
        if (legit) {
            return SeedOffer.LEGIT;
        }
        if (known.isEmpty()) {
            return SeedOffer.SAVED;
        }
        return known.getAsLong() == seed ? SeedOffer.SAME : SeedOffer.KEPT;
    }

    @Override
    public SeedMatch match(long seed) {
        SeedCheck check = this.checks.get(seed);
        if (check == null || !check.current()) {
            if (check != null) {
                check.stop();
                this.checks.remove(seed);
            }
            for (Iterator<SeedCheck> all = this.checks.values().iterator(); all.hasNext() && this.checks.size() >= CHECKS; ) {
                all.next().stop();
                all.remove();
            }
            check = SeedCheck.start(seed);
            if (check == null) {
                return BEGINNING;
            }
            this.checks.put(seed, check);
        }
        SeedFit.Result result = check.result();
        return new SeedMatch(SeedMatch.Verdict.valueOf(result.verdict().name()), result.matched(), result.checked(), result.done());
    }

    @Override
    public float choice(Ui6Context ui, float x, float y, float w, long seed, Runnable chosen) {
        OptionalLong own = SeedStore.current();
        if (own.isEmpty() || own.getAsLong() == seed || this.noChoice()) {
            return 0;
        }
        if (this.row(ui, "seed found", !this.keepOwn, x, y, w, seed, JelloText.t("plugin.seed.found", "Found now"))) {
            this.keepOwn = false;
        }
        if (this.row(ui, "seed typed", this.keepOwn, x, y + ROW_STEP, w, own.getAsLong(), JelloText.t("plugin.seed.typed", "You typed this"))) {
            this.keepOwn = true;
        }
        float buttonY = y + ROW_STEP * 2 + 26.0F;
        String label = JelloText.t("plugin.seed.use", "Use this seed");
        if (Ui6Widgets.button(ui, "use seed", label, x, buttonY, Ui6Widgets.buttonWidth(ui, null, label, 45.0F), 45.0F, Ui6Widgets.ButtonKind.PRIMARY)) {
            if (!this.keepOwn) {
                SeedStore.set(seed);
                SeedWorld.preload();
            }
            this.logger.info("The player chose {} seed", this.keepOwn ? "their own" : "the plugin's");
            this.keepOwn = false;
            chosen.run();
        }
        return buttonY + 45.0F - y;
    }

    /** No choice in singleplayer, whose seed the game knows, or in Jello Legit. */
    private boolean noChoice() {
        return SeedStore.isSingleplayer() || Client.getInstance().clientMode == ClientMode.LEGIT;
    }

    private boolean row(Ui6Context ui, String id, boolean selected, float x, float y, float w, long seed, String source) {
        Ui6Palette colors = ui.palette();
        boolean clicked = ui.input.widget(id, x - 12.0F, y, w + 24.0F, ROW, false).clicked();
        float on = ui.anim.value01(id, 7, selected ? 1.0F : 0.0F, Ui6Widgets.appearSpring());
        ui.canvas().roundRect(x - 12.0F, y, w + 24.0F, ROW, 12.0F, Ui6Color.withAlpha(Ui6Theme.accent(), 0.12F * on));
        clicked |= Ui6Controls.radio(ui, id + " radio", selected, x + 3.0F, y + ROW / 2 - 9.0F);
        ui.textMiddle(Ui6Context.medium(), Long.toString(seed), x + 38.0F, y + 25.0F, 19.0F, colors.ink());
        SeedMatch match = this.match(seed);
        String line = match.verdict() == SeedMatch.Verdict.CHECKING ? JelloText.t("plugin.seed.checking", "{0} · comparing with your map", source)
                : match.checked() == 0 ? source
                : JelloText.t("plugin.seed.match", "{0} · {1} of {2} chunks match", source, match.matched(), match.checked());
        ui.textMiddle(Ui6Context.regular(), line, x + 38.0F, y + 48.0F, 15.0F, colors.muted());
        return clicked;
    }

    void close() {
        this.checks.values().forEach(SeedCheck::stop);
        this.checks.clear();
        this.last = null;
    }
}
