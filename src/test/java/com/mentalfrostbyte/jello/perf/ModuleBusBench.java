package com.mentalfrostbyte.jello.perf;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.SettingType;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ColorSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.module.settings.impl.RegistryListSetting;
import net.minecraft.world.level.block.Blocks;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import team.sdhq.eventBus.Event;
import team.sdhq.eventBus.EventBus;
import team.sdhq.eventBus.annotations.EventTarget;

import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.List;

/**
 * Dev-only microbenchmark for the per-tick/per-frame paths of modules and the event bus (b5 perf lane). Skipped unless
 * {@code JELLO_BENCH} is set: {@code JELLO_BENCH=1 ./gradlew test --tests '*ModuleBusBench*' -i}. Prints ns/op and
 * bytes/op (best of several rounds) to stdout. TODO(release-remove)
 */
class ModuleBusBench {
    private static final int OPS = 2_000_000;
    private static final int ROUNDS = 7;
    static volatile Object sink;
    static long acc;

    static final class BenchModule extends Module {
        BenchModule() {
            super(ModuleCategory.COMBAT, "BenchModule", "bench");
            this.registerSetting(new NumberSetting<Float>("Range", "Range", 4.2F, 3.0F, 6.0F, 0.01F));
            this.registerSetting(new ColorSetting("Color", "Color", 0xFF336699));
            this.registerSetting(new BooleanSetting("Toggle", "Toggle", true));
            this.registerSetting(new ModeSetting("Mode", "Mode", 0, "Single", "Switch", "Multi"));
        }
    }

    static final class ObjListSetting extends RegistryListSetting<Object> {
        ObjListSetting(List<Object> defaults) {
            super("List", "List", SettingType.BLOCK_LIST, null, defaults);
        }
    }

    static final class BenchEvent extends Event {
        int hits;
    }

    static final class AbsentEvent extends Event {
    }

    public static final class Listener {
        @EventTarget
        public void on(BenchEvent e) {
            e.hits++;
        }
    }

    interface Op {
        void run(int i);
    }

    private static void bench(String name, Op op) {
        com.sun.management.ThreadMXBean mx = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long tid = Thread.currentThread().threadId();
        for (int i = 0; i < OPS; i++) {
            op.run(i); // warm-up
        }
        double bestNs = Double.MAX_VALUE;
        double bytes = 0;
        for (int r = 0; r < ROUNDS; r++) {
            long a0 = mx.getThreadAllocatedBytes(tid);
            long t0 = System.nanoTime();
            for (int i = 0; i < OPS; i++) {
                op.run(i);
            }
            long t1 = System.nanoTime();
            long a1 = mx.getThreadAllocatedBytes(tid);
            bestNs = Math.min(bestNs, (t1 - t0) / (double) OPS);
            bytes = (a1 - a0) / (double) OPS;
        }
        System.out.printf("BENCH %-48s %8.2f ns/op %8.1f B/op%n", name, bestNs, bytes);
    }

    @Test
    void run() {
        Assumptions.assumeTrue(System.getenv("JELLO_BENCH") != null, "set JELLO_BENCH to run");
        BenchModule module = new BenchModule();

        bench("Module.getNumberValueBySettingName", i -> acc += (long) module.getNumberValueBySettingName("Range"));
        bench("Module.parseSettingValueToIntBySettingName", i -> acc += module.parseSettingValueToIntBySettingName("Color"));
        bench("Module.getBooleanValueFromSettingName", i -> acc += module.getBooleanValueFromSettingName("Toggle") ? 1 : 0);
        bench("Module.getStringSettingValueByName", i -> sink = module.getStringSettingValueByName("Mode"));

        List<Object> entries = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            entries.add(new Object());
        }
        Object[] probes = new Object[64];
        for (int i = 0; i < probes.length; i++) {
            probes[i] = i % 8 == 0 ? entries.get(i % entries.size()) : new Object(); // mostly misses, like stone in XRay
        }
        ObjListSetting list = new ObjListSetting(entries);
        bench("RegistryListSetting.contains (20 entries)", i -> acc += list.contains(probes[i & 63]) ? 1 : 0);

        EventBus.register(new Listener());
        bench("EventBus.hasListeners (absent)", i -> acc += EventBus.hasListeners(AbsentEvent.class) ? 1 : 0);
        bench("EventBus.hasListeners (present)", i -> acc += EventBus.hasListeners(BenchEvent.class) ? 1 : 0);
        AbsentEvent absent = new AbsentEvent();
        bench("EventBus.call (no listeners)", i -> EventBus.call(absent));
        BenchEvent event = new BenchEvent();
        bench("EventBus.call (1 listener)", i -> EventBus.call(event));
        List<Listener> more = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            Listener l = new Listener();
            more.add(l);
            EventBus.register(l);
        }
        bench("EventBus.call (8 listeners)", i -> EventBus.call(event));
        bench("new event + EventBus.call (8 listeners)", i -> EventBus.call(new BenchEvent()));
        for (Listener l : more) {
            EventBus.unregister(l);
        }
        System.out.println("BENCH sink " + acc + " " + event.hits);
    }

    /**
     * XRay's real default list against a chunk-like mix of real blocks: the plain list scan vs {@code contains}. A hash
     * set was tried in contains and dropped: 5.3 vs 4.1 ns here, and no change measurable in game.
     */
    @Test
    void xrayLookup() {
        Assumptions.assumeTrue(System.getenv("JELLO_BENCH") != null, "set JELLO_BENCH to run");
        com.mentalfrostbyte.jello.testutil.MinecraftBootstrap.init();
        var blocks = new com.mentalfrostbyte.jello.module.settings.impl.BlockListSetting("Blocks", "Blocks",
                Blocks.COAL_ORE, Blocks.DEEPSLATE_COAL_ORE, Blocks.COPPER_ORE, Blocks.DEEPSLATE_COPPER_ORE,
                Blocks.IRON_ORE, Blocks.DEEPSLATE_IRON_ORE, Blocks.GOLD_ORE, Blocks.DEEPSLATE_GOLD_ORE, Blocks.NETHER_GOLD_ORE,
                Blocks.REDSTONE_ORE, Blocks.DEEPSLATE_REDSTONE_ORE, Blocks.LAPIS_ORE, Blocks.DEEPSLATE_LAPIS_ORE,
                Blocks.DIAMOND_ORE, Blocks.DEEPSLATE_DIAMOND_ORE, Blocks.EMERALD_ORE, Blocks.DEEPSLATE_EMERALD_ORE,
                Blocks.NETHER_QUARTZ_ORE, Blocks.ANCIENT_DEBRIS, Blocks.NETHERITE_BLOCK);
        net.minecraft.world.level.block.Block[] mix = {Blocks.STONE, Blocks.STONE, Blocks.STONE, Blocks.DEEPSLATE, Blocks.DEEPSLATE,
                Blocks.AIR, Blocks.AIR, Blocks.AIR, Blocks.DIRT, Blocks.GRAVEL, Blocks.GRANITE, Blocks.ANDESITE, Blocks.WATER,
                Blocks.GRASS_BLOCK, Blocks.TUFF, Blocks.CAVE_AIR, Blocks.COAL_ORE, Blocks.IRON_ORE, Blocks.DEEPSLATE_DIAMOND_ORE};
        java.util.Random random = new java.util.Random(1);
        net.minecraft.world.level.block.Block[] probes = new net.minecraft.world.level.block.Block[4096];
        for (int i = 0; i < probes.length; i++) {
            probes[i] = mix[random.nextInt(mix.length)];
        }
        List<net.minecraft.world.level.block.Block> list = blocks.getCurrentValue();
        bench("XRay list: ArrayList.contains (old)", i -> acc += list.contains(probes[i & 4095]) ? 1 : 0);
        bench("XRay list: BlockListSetting.contains (new)", i -> acc += blocks.contains(probes[i & 4095]) ? 1 : 0);
        System.out.println("BENCH sink " + acc);
    }

    /** KeyStrokes' labels: W A S D, space and both mouse buttons, every frame. */
    @Test
    void keyNames() {
        Assumptions.assumeTrue(System.getenv("JELLO_BENCH") != null, "set JELLO_BENCH to run");
        int[] codes = {87, 65, 83, 68, 32, 0, 1, 340};
        bench("RenderUtil.getKeyName (KeyStrokes keys)", i -> sink = com.mentalfrostbyte.jello.util.game.render.RenderUtil.getKeyName(codes[i & 7]));
    }

    /** A module that reads a setting it does not have, every frame (classic ActiveMods did). */
    @Test
    void missingSetting() {
        Assumptions.assumeTrue(System.getenv("JELLO_BENCH") != null, "set JELLO_BENCH to run");
        BenchModule module = new BenchModule();
        bench("Module.getBooleanValueFromSettingName (missing)", i -> acc += module.getBooleanValueFromSettingName("Not here") ? 1 : 0);
    }

    /** worldToScreen per entity; the modelview's w row is zero, so it returns null without the window. */
    @Test
    void worldToScreen() {
        Assumptions.assumeTrue(System.getenv("JELLO_BENCH") != null, "set JELLO_BENCH to run");
        float[] zeroW = {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 0};
        com.mentalfrostbyte.compat.gl.GL11.glMatrixMode(com.mentalfrostbyte.compat.gl.GL11.GL_MODELVIEW);
        com.mentalfrostbyte.compat.gl.GL11.glLoadMatrixf(zeroW);
        bench("RenderUtil.worldToScreen", i -> sink = com.mentalfrostbyte.jello.util.game.render.RenderUtil.worldToScreen(i, 64, -i));
        com.mentalfrostbyte.compat.gl.GL11.glLoadIdentity();
    }
}
