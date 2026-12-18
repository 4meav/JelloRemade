package com.mentalfrostbyte.jello.module.impl.gui.legit;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.sun.jna.Platform;
import com.sun.jna.platform.win32.Kernel32;
import com.sun.jna.platform.win32.WinBase;
import net.minecraft.client.Minecraft;
import org.jspecify.annotations.Nullable;
import org.lwjgl.sdl.SDLPower;
import org.lwjgl.system.MemoryStack;

import java.lang.management.ManagementFactory;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The computer's CPU and RAM use, the GPU load Minecraft measures for itself, and the battery on a laptop. Everything is
 * sampled once per "Update every", only while the box is drawn.
 */
public class SystemResources extends Module {
    static final String CPU = "CPU";
    static final String GPU = "GPU";
    static final String RAM = "RAM";
    static final String BATTERY = "Battery";
    static final String LAYOUT = "Layout";
    static final String GRAPHS = "Graphs";
    static final String UPDATE = "Update every";
    static final String WARN = "Warn above";
    static final String BACKGROUND = "Background";

    private static final int LABEL_WIDTH = 58;
    private static final int LABEL_GAP = 6;
    private static final int VALUE_WIDTH = 52;
    private static final int ROW = 24;
    private static final int CELL_GAP = 14;
    private static final int GRAPH_WIDTH = 60;
    private static final int GRAPH_HEIGHT = 14;
    private static final int SAMPLES = 16;
    private static final int WARN_COLOR = 0xFFFFB454;
    private static final double GIB = 1024.0 * 1024.0 * 1024.0;

    /** One reading: its label, the text shown, 0..1 of full, and whether it is past its warning. */
    record Stat(String name, String value, float fraction, boolean warn, float[] history) {
    }

    private final float[][] history = new float[4][SAMPLES];
    private List<Stat> stats = List.of();
    private long sampledAt;

    public SystemResources() {
        super(ModuleCategory.GUI, "System Resources", "CPU, GPU and RAM use, and battery on laptops");
        this.registerSetting(new BooleanSetting(CPU, "The whole computer's processor load", true));
        this.registerSetting(new BooleanSetting(GPU, "The graphics load Minecraft measures, as on the F3 screen", true));
        this.registerSetting(new BooleanSetting(RAM, "The computer's memory in use", true));
        this.registerSetting(new BooleanSetting(BATTERY, "Battery charge, when there is one", true));
        this.registerSetting(new ModeSetting(LAYOUT, "Rows or one line", 0, "Vertical", "Horizontal"));
        this.registerSetting(new BooleanSetting(GRAPHS, "A small graph beside each reading", false));
        this.registerSetting(new ModeSetting(UPDATE, "How often the numbers change", 1, "0.5 s", "1 s", "2 s"));
        this.registerSetting(new NumberSetting<Integer>(WARN, "Colour a load above this, in percent", 90.0F, 50.0F, 100.0F, 1.0F));
        this.registerSetting(new BooleanSetting(BACKGROUND, "Draw the translucent box behind the text", true));
        HudRegistry.register(new Element(this));
    }

    /** True while the GPU row needs Minecraft's timer query, which vanilla only runs for its own F3 line. */
    public static boolean wantsGpuTimer() {
        Client client = Client.getInstance();
        SystemResources module = client == null ? null : client.getModule(SystemResources.class);
        return module != null && module.isEnabled() && module.getBooleanValueFromSettingName(GPU);
    }

    private List<Stat> stats() {
        long now = System.currentTimeMillis();
        long every = switch (this.getStringSettingValueByName(UPDATE)) {
            case "0.5 s" -> 500L;
            case "2 s" -> 2000L;
            default -> 1000L;
        };
        if (now - this.sampledAt >= every) {
            this.sampledAt = now;
            this.stats = this.sample();
        }
        return this.stats;
    }

    private List<Stat> sample() {
        float warn = this.getNumberValueBySettingName(WARN) / 100.0F;
        List<Stat> out = new ArrayList<>(4);
        com.sun.management.OperatingSystemMXBean system = system();
        if (this.getBooleanValueFromSettingName(CPU)) {
            double load = system == null ? -1.0 : system.getCpuLoad();
            if (!(load >= 0.0)) {
                load = this.windowsCpuLoad();
            }
            out.add(this.percent(0, CPU, load, warn));
        }
        if (this.getBooleanValueFromSettingName(GPU)) {
            double load = Minecraft.getInstance().getGpuUtilization();
            out.add(this.percent(1, GPU, load > 0.0 ? Math.min(1.0, load / 100.0) : -1.0, warn));
        }
        if (this.getBooleanValueFromSettingName(RAM) && system != null) {
            long total = system.getTotalMemorySize();
            long used = total - system.getFreeMemorySize();
            if (total > 0) {
                float fraction = (float) (used / (double) total);
                out.add(new Stat(RAM, String.format(Locale.ROOT, "%.1f / %.0f GB", used / GIB, total / GIB), fraction,
                        fraction >= warn, this.push(2, fraction)));
            }
        }
        if (this.getBooleanValueFromSettingName(BATTERY)) {
            int percent = batteryPercent();
            if (percent >= 0) {
                float fraction = percent / 100.0F;
                out.add(new Stat(BATTERY, percent + "%", fraction, percent <= 20, this.push(3, fraction)));
            }
        }
        return out;
    }

    /** Idle and total processor time at the last reading of {@link #windowsCpuLoad}. */
    private long @Nullable [] cpuTimes;

    /**
     * The processor load from Windows' own idle and busy times. Java's reading is -1 on a PC whose performance counters
     * need rebuilding; these times are kept either way. -1 elsewhere, and on the first call.
     */
    private double windowsCpuLoad() {
        if (!Platform.isWindows()) {
            return -1.0;
        }
        try {
            WinBase.FILETIME idle = new WinBase.FILETIME();
            WinBase.FILETIME kernel = new WinBase.FILETIME();
            WinBase.FILETIME user = new WinBase.FILETIME();
            if (!Kernel32.INSTANCE.GetSystemTimes(idle, kernel, user)) {
                return -1.0;
            }
            // kernel time includes the idle time
            long[] now = {ticks(idle), ticks(kernel) + ticks(user)};
            long[] last = this.cpuTimes;
            this.cpuTimes = now;
            if (last == null || now[1] <= last[1]) {
                return -1.0;
            }
            return Math.max(0.0, Math.min(1.0, 1.0 - (now[0] - last[0]) / (double) (now[1] - last[1])));
        } catch (LinkageError | RuntimeException e) {
            return -1.0;
        }
    }

    private static long ticks(WinBase.FILETIME time) {
        return (long) time.dwHighDateTime << 32 | time.dwLowDateTime & 0xFFFFFFFFL;
    }

    private Stat percent(int slot, String name, double load, float warn) {
        if (load < 0.0 || Double.isNaN(load)) {
            return new Stat(name, "-", 0.0F, false, this.push(slot, 0.0F));
        }
        float fraction = (float) load;
        return new Stat(name, Math.round(fraction * 100.0F) + "%", fraction, fraction >= warn, this.push(slot, fraction));
    }

    private float[] push(int slot, float value) {
        float[] values = this.history[slot];
        System.arraycopy(values, 1, values, 0, values.length - 1);
        values[values.length - 1] = value;
        return values.clone();
    }

    private static com.sun.management.@Nullable OperatingSystemMXBean system() {
        try {
            return ManagementFactory.getPlatformMXBean(com.sun.management.OperatingSystemMXBean.class);
        } catch (RuntimeException | LinkageError e) {
            return null; // a Java runtime without the management module
        }
    }

    /** The battery charge in percent, or -1 when there is none (or SDL cannot tell). */
    private static int batteryPercent() {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer seconds = stack.mallocInt(1);
            IntBuffer percent = stack.mallocInt(1);
            int state = SDLPower.SDL_GetPowerInfo(seconds, percent);
            boolean battery = state == SDLPower.SDL_POWERSTATE_ON_BATTERY || state == SDLPower.SDL_POWERSTATE_CHARGING
                    || state == SDLPower.SDL_POWERSTATE_CHARGED;
            return battery ? percent.get(0) : -1;
        }
    }

    private boolean horizontal() {
        return "Horizontal".equals(this.getStringSettingValueByName(LAYOUT));
    }

    private static final class Element extends BoxElement<List<Stat>> {
        private final SystemResources owner;

        Element(SystemResources owner) {
            super(owner, "legit.system", null);
            this.owner = owner;
        }

        @Override
        protected @Nullable List<Stat> live() {
            List<Stat> stats = this.owner.stats();
            return stats.isEmpty() ? null : stats;
        }

        @Override
        protected List<Stat> sample() {
            float[] flat = new float[SAMPLES];
            return List.of(new Stat(CPU, "23%", 0.23F, false, flat), new Stat(GPU, "61%", 0.61F, false, flat),
                    new Stat(RAM, "9.4 / 16 GB", 0.59F, false, flat), new Stat(BATTERY, "82%", 0.82F, false, flat));
        }

        private static String label(String name) {
            return BATTERY.equals(name) ? JelloText.t("modtext.systemresources.battery", "Battery") : name;
        }

        private int cellWidth(Stat stat) {
            boolean graphs = this.owner.getBooleanValueFromSettingName(GRAPHS);
            int value = HudUx.tabularWidth(HudUx.LIGHT18, stat.value());
            int label = this.owner.horizontal() ? HudUx.width(HudUx.LIGHT18, label(stat.name())) : LABEL_WIDTH;
            int width = label + LABEL_GAP + (graphs ? Math.max(VALUE_WIDTH, value) + LABEL_GAP + GRAPH_WIDTH : value);
            return width;
        }

        @Override
        protected Size measure(List<Stat> stats) {
            if (this.owner.horizontal()) {
                int width = 0;
                for (Stat stat : stats) {
                    width += this.cellWidth(stat) + CELL_GAP;
                }
                return new Size(Math.max(1, width - CELL_GAP) + LegitHud.PAD * 2, ROW + LegitHud.PAD * 2);
            }
            int width = 1;
            for (Stat stat : stats) {
                width = Math.max(width, this.cellWidth(stat));
            }
            return new Size(width + LegitHud.PAD * 2, stats.size() * ROW + LegitHud.PAD * 2);
        }

        @Override
        protected void paint(List<Stat> stats, Size size) {
            if (this.owner.getBooleanValueFromSettingName(BACKGROUND)) {
                LegitHud.box(0, 0, size.width(), size.height(), 1.0F);
            }
            boolean horizontal = this.owner.horizontal();
            boolean graphs = this.owner.getBooleanValueFromSettingName(GRAPHS);
            float x = LegitHud.PAD;
            float y = LegitHud.PAD;
            for (Stat stat : stats) {
                float textY = y + (ROW - HudUx.height(HudUx.LIGHT18)) / 2.0F;
                int label = horizontal ? HudUx.width(HudUx.LIGHT18, label(stat.name())) : LABEL_WIDTH;
                HudUx.text(HudUx.LIGHT18, x, textY, label(stat.name()), LegitHud.LABEL);
                HudUx.tabular(HudUx.LIGHT18, x + label + LABEL_GAP, textY, stat.value(), stat.warn() ? WARN_COLOR : LegitHud.TEXT);
                if (graphs) {
                    float left = x + this.cellWidth(stat) - GRAPH_WIDTH;
                    float top = y + (ROW - GRAPH_HEIGHT) / 2.0F;
                    float[] points = new float[stat.history().length * 2];
                    for (int i = 0; i < stat.history().length; i++) {
                        points[i * 2] = left + i * GRAPH_WIDTH / (float) (stat.history().length - 1);
                        points[i * 2 + 1] = top + GRAPH_HEIGHT - 1 - (GRAPH_HEIGHT - 2) * Math.min(1.0F, stat.history()[i]);
                    }
                    HudUx.polyline(points, 1.4F, ClientColors.DARK_SLATE_GREY.getColor() | 0xFF000000);
                }
                if (horizontal) {
                    x += this.cellWidth(stat) + CELL_GAP;
                } else {
                    y += ROW;
                }
            }
        }
    }
}
