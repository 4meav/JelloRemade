package com.mentalfrostbyte.jello.module.impl.gui.jello.panel;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.hud.SigmaHudElement;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import net.minecraft.client.multiplayer.PlayerInfo;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Small line graphs of the last few seconds: frames, ping, speed, TPS and memory. */
public class GraphsHud extends PanelModule {
    private static final float WIDTH = 230.0F;
    private static final float ROW = 56.0F;
    private static final float PLOT = 28.0F;
    /** Samples kept per graph, and so points drawn. */
    private static final int SAMPLES = 60;

    private enum Graph {
        FPS("FPS"), PING("Ping"), SPEED("Speed"), TPS("TPS"), MEMORY("Memory");

        private final String label;

        Graph(String label) {
            this.label = label;
        }

        private String displayLabel() {
            return switch (this) {
                case FPS -> JelloText.t("modtext.graphs.fps", "FPS");
                case PING -> JelloText.t("modtext.graphs.ping", "Ping");
                case SPEED -> JelloText.t("modtext.graphs.speed", "Speed");
                case TPS -> JelloText.t("modtext.graphs.tps", "TPS");
                case MEMORY -> JelloText.t("modtext.graphs.memory", "Memory");
            };
        }

        private String format(float value) {
            if (Float.isNaN(value)) {
                return "-";
            }
            return switch (this) {
                case FPS -> Integer.toString(Math.round(value));
                case PING -> Math.round(value) + " ms";
                case SPEED -> String.format(Locale.ROOT, "%.1f b/s", value);
                case TPS -> String.format(Locale.ROOT, "%.1f", value);
                case MEMORY -> Math.round(value) + " MB";
            };
        }

        /** The smallest top of the scale, so a flat line near zero does not fill the plot with noise. */
        private float floor() {
            return switch (this) {
                case FPS -> 60.0F;
                case PING -> 100.0F;
                case SPEED -> 8.0F;
                case TPS -> 20.0F;
                case MEMORY -> 512.0F;
            };
        }
    }

    private final float[][] values = new float[Graph.values().length][SAMPLES];
    private int next;
    private int filled;
    private int ticks;
    private double travelled;
    private int travelledTicks;

    public GraphsHud() {
        super(ModuleCategory.GUI, "Graphs", "Small line graphs of the last few seconds", "jello.graphs");
        this.registerSetting(new BooleanSetting("FPS", "Frames per second", true));
        this.registerSetting(new BooleanSetting("Ping", "Your ping", true));
        this.registerSetting(new BooleanSetting("Speed", "Blocks per second along the ground", true));
        this.registerSetting(new BooleanSetting("TPS", "The server's ticks per second", false));
        this.registerSetting(new BooleanSetting("Memory", "Memory the game uses", false));
        this.registerSetting(new ModeSetting("Span", "How far back the graphs go", 1, "15 s", "30 s", "60 s", "120 s"));
        this.registerSetting(new BooleanSetting("Background", "Draws the card behind the graphs", true));
        ServerClock.start();
    }

    @Override
    public void onEnable() {
        this.clear();
    }

    @EventTarget
    public void onWorld(EventLoadWorld event) {
        this.clear();
    }

    private void clear() {
        this.next = 0;
        this.filled = 0;
        this.ticks = 0;
        this.travelled = 0.0;
        this.travelledTicks = 0;
    }

    /** Ticks between samples: the span shared out over the points. */
    private int every() {
        int seconds = switch (this.getStringSettingValueByName("Span")) {
            case "15 s" -> 15;
            case "60 s" -> 60;
            case "120 s" -> 120;
            default -> 30;
        };
        return Math.max(1, seconds * 20 / SAMPLES);
    }

    @EventTarget
    public void onUpdate(EventUpdate event) {
        if (!this.isEnabled() || mc.player == null) {
            return;
        }
        this.travelled += Math.hypot(mc.player.getX() - mc.player.xo, mc.player.getZ() - mc.player.zo);
        this.travelledTicks++;
        if (++this.ticks < this.every()) {
            return;
        }
        this.ticks = 0;
        PlayerInfo info = mc.getConnection() == null ? null : mc.getConnection().getPlayerInfo(mc.player.getUUID());
        Runtime runtime = Runtime.getRuntime();
        this.values[Graph.FPS.ordinal()][this.next] = mc.getFps();
        this.values[Graph.PING.ordinal()][this.next] = info == null ? Float.NaN : info.getLatency();
        this.values[Graph.SPEED.ordinal()][this.next] = (float) (this.travelled * 20.0 / Math.max(1, this.travelledTicks));
        this.values[Graph.TPS.ordinal()][this.next] = ServerClock.tps();
        this.values[Graph.MEMORY.ordinal()][this.next] = (runtime.totalMemory() - runtime.freeMemory()) / 1048576.0F;
        this.travelled = 0.0;
        this.travelledTicks = 0;
        this.next = (this.next + 1) % SAMPLES;
        this.filled = Math.min(SAMPLES, this.filled + 1);
    }

    private List<Graph> shown() {
        List<Graph> graphs = new ArrayList<>();
        for (Graph graph : Graph.values()) {
            if (this.getBooleanValueFromSettingName(graph.label)) {
                graphs.add(graph);
            }
        }
        return graphs;
    }

    @Override
    protected boolean hasContent() {
        return !this.shown().isEmpty();
    }

    @Override
    protected SigmaHudElement.Anchor anchor() {
        return SigmaHudElement.Anchor.BOTTOM_RIGHT;
    }

    @Override
    protected int offsetX() {
        return 10;
    }

    @Override
    protected int offsetY() {
        return 10;
    }

    @Override
    protected SigmaHudElement.Size measure(boolean preview) {
        return new SigmaHudElement.Size(Math.round(WIDTH), Math.round(ROW * Math.max(1, this.shown().size()) + 8.0F));
    }

    /** A graph's samples, oldest first; in the editor a made-up wave. */
    private float[] series(Graph graph, boolean preview) {
        if (preview) {
            float[] wave = new float[SAMPLES];
            for (int i = 0; i < SAMPLES; i++) {
                wave[i] = graph.floor() * (0.55F + 0.12F * (float) Math.sin(i * 0.53 + graph.ordinal()));
            }
            return wave;
        }
        float[] series = new float[this.filled];
        int start = (this.next - this.filled + SAMPLES) % SAMPLES;
        for (int i = 0; i < this.filled; i++) {
            series[i] = this.values[graph.ordinal()][(start + i) % SAMPLES];
        }
        return series;
    }

    @Override
    protected void draw(boolean preview) {
        List<Graph> graphs = this.shown();
        if (this.getBooleanValueFromSettingName("Background")) {
            Panels.card(0.0F, 0.0F, WIDTH, ROW * graphs.size() + 8.0F);
        }
        int colour = 0xFFFEFEFE;
        float y = 6.0F;
        for (Graph graph : graphs) {
            float[] series = this.series(graph, preview);
            float last = series.length == 0 ? Float.NaN : series[series.length - 1];
            Panels.text(12.0F, y, graph.displayLabel(), 14.0F, Panels.white(0.65F));
            Panels.strongRight(WIDTH - 12.0F, y, graph.format(last), 14.0F, Panels.white(0.95F));
            plot(graph, series, 12.0F, y + 20.0F, WIDTH - 24.0F, PLOT, colour);
            y += ROW;
        }
    }

    private static void plot(Graph graph, float[] series, float x, float y, float width, float height, int colour) {
        if (series.length < 2) {
            return;
        }
        float top = graph.floor();
        for (float value : series) {
            if (!Float.isNaN(value)) {
                top = Math.max(top, value * 1.1F);
            }
        }
        // the newest sample is at the right edge; an unfilled graph grows in from the right
        float step = width / (SAMPLES - 1);
        float left = x + width - step * (series.length - 1);
        float[] line = new float[series.length * 2];
        for (int i = 0; i < series.length; i++) {
            float value = Float.isNaN(series[i]) ? 0.0F : Math.max(0.0F, series[i]);
            line[i * 2] = left + step * i;
            line[i * 2 + 1] = y + height - Math.min(1.0F, value / top) * height;
        }
        int fill = (colour & 0xFFFFFF) | (0x1F000000);
        for (float px = left; px < x + width; px += 2.0F) {
            float at = (px + 1.0F - left) / step;
            int i = Math.min(series.length - 2, Math.max(0, (int) at));
            float t = Math.min(1.0F, Math.max(0.0F, at - i));
            float py = line[i * 2 + 1] + (line[i * 2 + 3] - line[i * 2 + 1]) * t;
            HudUx.rect(px, py, Math.min(2.0F, x + width - px), y + height - py, fill);
        }
        HudUx.polyline(line, 1.5F, colour);
    }
}
