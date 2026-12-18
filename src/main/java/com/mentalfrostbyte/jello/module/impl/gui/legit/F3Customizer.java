package com.mentalfrostbyte.jello.module.impl.gui.legit;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.ButtonSetting;
import com.mentalfrostbyte.jello.module.settings.impl.DebugLinesSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.gui.components.debug.DebugGroupContents;
import net.minecraft.client.gui.components.debug.DebugScreenEntries;
import net.minecraft.client.gui.components.debug.DebugScreenEntry;
import net.minecraft.client.gui.screens.debug.DebugOptionsScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The F3 screen, trimmed and recoloured: a short set of lines in your order, colour and side. "Compact" shows only
 * these; "Full" keeps the rest of Minecraft's own lines under them. It changes only what is drawn: Minecraft's debug
 * settings are never written.
 */
public class F3Customizer extends Module {
    static final String PRESET = "Preset";
    static final String LINES = "Lines";
    static final String MINECRAFT_LIST = "Minecraft list";

    private static final int WHITE = 0xFFFFFFFF;
    private static final int DETAIL = 0xFFB4B4B4;

    /** Minecraft's lines for this frame, per side, while the module draws the columns. Render thread only. */
    private static final List<String> GATHERED_LEFT = new ArrayList<>();
    private static final List<String> GATHERED_RIGHT = new ArrayList<>();
    private static int gatheredWidth = -1;

    public F3Customizer() {
        super(ModuleCategory.GUI, "F3 Customizer", "Reorder and recolour the debug screen");
        this.registerSetting(new ModeSetting(PRESET, "Only these lines, or Minecraft's others too", 0, "Compact", "Full"));
        this.registerSetting(new DebugLinesSetting(LINES, "The lines, their order, colour and side",
                new DebugLinesSetting.Def("fps", "FPS", true, 0xFFFFFFFF, false),
                new DebugLinesSetting.Def("position", "Position (XYZ)", true, 0xFF7FE3FF, false),
                new DebugLinesSetting.Def("facing", "Facing", true, 0xFFFFFFFF, false),
                new DebugLinesSetting.Def("biome", "Biome", true, 0xFF9BE88A, false),
                new DebugLinesSetting.Def("light", "Light", true, 0xFFFFD866, false),
                new DebugLinesSetting.Def("target", "Target block", true, 0xFFFFFFFF, true),
                new DebugLinesSetting.Def("memory", "Memory", true, 0xFFC9B6FF, true),
                new DebugLinesSetting.Def("gpu", "GPU", false, 0xFFFFFFFF, true),
                new DebugLinesSetting.Def("version", "Version", false, 0xFFFFFFFF, false)));
        this.registerSetting(new ButtonSetting(MINECRAFT_LIST, "Every line Minecraft has, also opened by F3+F6", "Open (F3+F6)",
                () -> Minecraft.getInstance().gui.setScreen(new DebugOptionsScreen())));
    }

    /** The module when it is on and F3 is open, else null. Read by the debug-screen mixin. */
    public static @Nullable F3Customizer active() {
        Client client = Client.getInstance();
        F3Customizer module = client == null ? null : client.getModule(F3Customizer.class);
        return module != null && module.isEnabled() && Minecraft.getInstance().debugEntries.isOverlayVisible() ? module : null;
    }

    /** True while a shown GPU line needs Minecraft's timer query. */
    public static boolean wantsGpuTimer() {
        F3Customizer module = active();
        return module != null && module.lines().stream().anyMatch(line -> line.on() && line.id().equals("gpu"));
    }

    private List<DebugLinesSetting.Line> lines() {
        return ((DebugLinesSetting) this.getSettingMap().get(LINES)).lines();
    }

    public boolean compact() {
        return !"Full".equals(this.getStringSettingValueByName(PRESET));
    }

    /** In "Full": whether Minecraft's own entry is replaced by one of these lines, and so is not run. */
    public static boolean replaces(@Nullable DebugScreenEntry entry) {
        return entry != null && (entry == BuiltInClientRegistries.DEBUG_SCREEN_ENTRY.getValue(DebugScreenEntries.FPS)
                || entry == BuiltInClientRegistries.DEBUG_SCREEN_ENTRY.getValue(DebugScreenEntries.BIOME)
                || entry == BuiltInClientRegistries.DEBUG_SCREEN_ENTRY.getValue(DebugScreenEntries.LIGHT_LEVELS)
                || entry == BuiltInClientRegistries.DEBUG_SCREEN_ENTRY.getValue(DebugScreenEntries.MEMORY)
                || entry == BuiltInClientRegistries.DEBUG_SCREEN_ENTRY.getValue(DebugScreenEntries.LOOKING_AT_BLOCK_STATE)
                || entry == BuiltInClientRegistries.DEBUG_SCREEN_ENTRY.getValue(DebugScreenEntries.GPU_UTILIZATION)
                || entry == BuiltInClientRegistries.DEBUG_SCREEN_ENTRY.getValue(DebugScreenEntries.GAME_VERSION));
    }

    /**
     * Takes one of Minecraft's debug groups instead of drawing it (26.4.1 draws groups, not plain lines): its facts as
     * "Name: value" lines, then its lines, with an empty line between groups.
     */
    public static void gather(boolean right, DebugGroupContents contents, int screenWidth) {
        List<String> lines = right ? GATHERED_RIGHT : GATHERED_LEFT;
        if (!lines.isEmpty()) {
            lines.add("");
        }
        for (var fact : contents.facts()) {
            lines.add(fact.getFirst() + ": " + fact.getSecond().getString());
        }
        lines.addAll(contents.lines());
        gatheredWidth = screenWidth;
    }

    public static List<String> gathered(boolean right) {
        return right ? GATHERED_RIGHT : GATHERED_LEFT;
    }

    /** The debug screen's width this frame (it has its own GUI scale), or the fallback when nothing was gathered. */
    public static int gatheredWidth(int fallback) {
        return gatheredWidth > 0 ? gatheredWidth : fallback;
    }

    public static void clearGathered() {
        GATHERED_LEFT.clear();
        GATHERED_RIGHT.clear();
        gatheredWidth = -1;
    }

    /** One column's lines: the card's for that side, then (in "Full") Minecraft's remaining ones. */
    public List<Component> column(boolean right, List<String> vanilla) {
        List<Component> out = new ArrayList<>();
        for (DebugLinesSetting.Line line : this.lines()) {
            if (line.on() && line.right() == right) {
                Component text = text(line.id(), line.color());
                if (text != null) {
                    out.add(text);
                }
            }
        }
        if (!this.compact()) {
            if (!out.isEmpty() && !vanilla.isEmpty()) {
                out.add(Component.empty());
            }
            for (String line : vanilla) {
                if (!line.startsWith("XYZ:") && !line.startsWith("Facing:")) {
                    out.add(Component.literal(line));
                }
            }
        }
        return out;
    }

    private static @Nullable Component text(String id, int color) {
        Minecraft mc = Minecraft.getInstance();
        Entity camera = mc.getCameraEntity();
        switch (id) {
            case "fps": {
                int fps = mc.getFps();
                return line("", fps + " fps", color)
                        .append(part(String.format(Locale.ROOT, " / %.1f ms", 1000.0F / Math.max(1, fps)), DETAIL));
            }
            case "memory": {
                Runtime runtime = Runtime.getRuntime();
                long used = runtime.totalMemory() - runtime.freeMemory();
                long max = runtime.maxMemory();
                return line("Mem: ", String.format(Locale.ROOT, "%2d%% %d/%dMiB", used * 100L / max, used >> 20, max >> 20), color);
            }
            case "gpu": {
                double load = mc.getGpuUtilization();
                return line("GPU: ", load > 0.0 ? Math.round(Math.min(100.0, load)) + "%" : "-", color);
            }
            case "version":
                return line("Version: ", SharedConstants.getCurrentVersion().name(), color);
            default:
                break;
        }
        if (camera == null || mc.level == null) {
            return null;
        }
        BlockPos pos = camera.blockPosition();
        return switch (id) {
            case "position" -> line("XYZ: ", String.format(Locale.ROOT, "%.3f / %.5f / %.3f", camera.getX(), camera.getY(), camera.getZ()), color);
            case "facing" -> line("Facing: ", camera.getDirection().getName(), color)
                    .append(part(String.format(Locale.ROOT, " (%.1f / %.1f)", Mth.wrapDegrees(camera.getYRot()),
                            Mth.wrapDegrees(camera.getXRot())), DETAIL));
            case "biome" -> line("Biome: ", mc.level.getBiome(pos).unwrapKey().map(key -> key.identifier().getPath()).orElse("-"), color);
            case "light" -> line("Light: ", mc.level.getRawBrightness(pos, 0) + " (" + mc.level.getBrightness(LightLayer.SKY, pos)
                    + " sky, " + mc.level.getBrightness(LightLayer.BLOCK, pos) + " block)", color);
            case "target" -> line("Looking at: ", target(camera), color);
            default -> null;
        };
    }

    private static String target(Entity camera) {
        HitResult hit = camera.pick(20.0, 0.0F, false);
        if (hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK) {
            return BuiltInRegistries.BLOCK.getKey(camera.level().getBlockState(block.getBlockPos()).getBlock()).getPath();
        }
        return "-";
    }

    private static MutableComponent line(String label, String value, int color) {
        return Component.empty().append(part(label, WHITE)).append(part(value, color));
    }

    private static MutableComponent part(String text, int color) {
        return Component.literal(text).withColor(color & 0xFFFFFF);
    }
}
