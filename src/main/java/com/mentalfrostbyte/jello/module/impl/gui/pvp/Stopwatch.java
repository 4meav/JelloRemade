package com.mentalfrostbyte.jello.module.impl.gui.pvp;

import com.mentalfrostbyte.jello.event.impl.game.action.EventKeyPress;
import com.mentalfrostbyte.jello.hud.SigmaHudElement.Anchor;
import com.mentalfrostbyte.jello.module.settings.impl.KeybindSetting;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.List;

/** A stopwatch driven by two keys: start/stop and reset. */
public class Stopwatch extends PvpHudModule {
    public static final String TOGGLE_KEY = "Start/Stop key";
    public static final String RESET_KEY = "Reset key";

    private long accumulated;
    private long startedAt;
    private boolean running;

    public Stopwatch() {
        super("Stopwatch", "A stopwatch you start, stop and reset with keys", "pvp.stopwatch", Anchor.TOP_CENTER, 0, 10);
        this.registerSetting(new KeybindSetting(TOGGLE_KEY, "Starts and stops the stopwatch", "key.keyboard.right.bracket"));
        this.registerSetting(new KeybindSetting(RESET_KEY, "Stops and resets the stopwatch", "key.keyboard.backslash"));
    }

    @EventTarget
    public void onKey(EventKeyPress event) {
        if (!this.isEnabled() || event.isPressed()) {
            return;
        }

        KeybindSetting toggle = (KeybindSetting) this.getSettingMap().get(TOGGLE_KEY);
        KeybindSetting reset = (KeybindSetting) this.getSettingMap().get(RESET_KEY);
        if (toggle.isBound() && toggle.getKey().getValue() == event.getKey()) {
            if (this.running) {
                this.accumulated += System.nanoTime() - this.startedAt;
            } else {
                this.startedAt = System.nanoTime();
            }
            this.running = !this.running;
        } else if (reset.isBound() && reset.getKey().getValue() == event.getKey()) {
            this.running = false;
            this.accumulated = 0L;
        }
    }

    @Override
    public void onDisable() {
        this.running = false;
        this.accumulated = 0L;
    }

    private long elapsedMillis() {
        long nanos = this.accumulated + (this.running ? System.nanoTime() - this.startedAt : 0L);
        return nanos / 1_000_000L;
    }

    static String format(long millis) {
        long tenths = millis / 100L % 10L;
        return Playtime.format(millis) + "." + tenths;
    }

    @Override
    protected List<Row> rows() {
        return List.of(Row.text(format(this.elapsedMillis())));
    }

    @Override
    protected List<Row> sampleRows() {
        return List.of(Row.text("0:12.3"));
    }
}
