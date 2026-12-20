package com.mentalfrostbyte.jello.atlas.ui;

import com.mentalfrostbyte.jello.atlas.seed.SeedFit;
import com.mentalfrostbyte.jello.atlas.seed.SeedMap;
import com.mentalfrostbyte.jello.atlas.seed.SeedStructures;
import com.mentalfrostbyte.jello.atlas.seed.SeedVersion;
import net.minecraft.client.InactivityFpsLimit;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.apache.logging.log4j.LogManager;

import java.util.Arrays;
import java.util.Locale;
import java.util.OptionalLong;

/** The {@code atlas seed …} commands of the screenshot scenarios: predicted land, its panel and its measurements. Development only. */
final class SeedDev {
    private static long since;
    private static long last;
    private static long[] frames = new long[0];
    private static int count;

    private SeedDev() {
    }

    /** Runs one command; false to be asked again next frame. */
    static boolean run(Minecraft mc, String[] a) {
        SeedMap seed = SeedMap.get();
        AtlasScreen screen = mc.gui.screen() instanceof AtlasScreen open ? open : null;
        switch (a[1]) {
            // atlas seed server <version|silent|off> [seed]: as if this world were a server that says it runs a version
            case "server" -> seed.pretend(a[2].equals("off") ? null : new SeedMap.Pretend(a[2].equals("silent") ? null : a[2],
                    a.length > 3 ? OptionalLong.of(Long.parseLong(a[3])) : OptionalLong.empty()));
            case "use" -> seed.use(Long.parseLong(a[2]));
            case "land" -> seed.choices().land = a[2].equals("on");
            case "structures" -> seed.choices().structures = a[2].equals("on");
            case "version" -> seed.pick(a[2].equals("auto") ? seed.suggested() : SeedVersion.valueOf(a[2]));
            case "page" -> {
                SeedView view = SeedView.of(screen);
                switch (a[2]) {
                    case "edit" -> view.showEdit();
                    case "versions" -> view.showVersions();
                    default -> view.showPanel();
                }
            }
            case "type" -> SeedView.of(screen).type(a[2]);
            // atlas seed dimension overworld|nether|end|<any other id>
            case "dimension" -> screen.showDimension(switch (a[2]) {
                case "nether" -> Level.NETHER;
                case "end" -> Level.END;
                case "overworld" -> Level.OVERWORLD;
                default -> ResourceKey.create(Registries.DIMENSION, Identifier.parse(a[2]));
            });
            // atlas seed sites <radius> <label>: logs the structures worked out around the middle of the map
            case "sites" -> {
                SeedStructures structures = seed.structures(screen.dim);
                double r = Double.parseDouble(a[2]);
                log("sites {}: {}", a[3], structures == null ? null : structures.between(screen.camera.x - r, screen.camera.z - r, screen.camera.x + r, screen.camera.z + r));
            }
            case "wait" -> {
                // until everything in view is worked out (at most 90 s); logs how long it took
                long now = System.nanoTime();
                if (since == 0) {
                    since = now;
                }
                boolean checking = seed.fit(screen.dim).verdict() == SeedFit.Verdict.CHECKING && seed.state(screen.dim) == SeedMap.State.SHOWN;
                if (now - since < 500_000_000L || now - since < 90_000_000_000L && (screen.busy() || checking)) {
                    return false;
                }
                log("wait {}: {} ms", a.length > 2 ? a[2] : "", (now - since) / 1_000_000);
                since = 0;
            }
            case "stats" -> {
                SeedFit.Result fit = seed.fit(screen.dim);
                long[] bytes = seed.bytes();
                log("stats {}: {} version {} fit {} {}/{} land {} KB pictures {} KB heap {} MB", a[2], seed.state(screen.dim),
                        seed.version(), fit.verdict(), fit.matched(), fit.checked(), bytes[0] >> 10, bytes[1] >> 10, heap());
            }
            case "gc" -> System.gc();
            case "uncap" -> {
                // as fast as it goes, also after a minute without input: the frame times then say what a frame costs
                mc.options.framerateLimit().set(260);
                mc.options.enableVsync().set(false);
                mc.options.inactivityFpsLimit().set(InactivityFpsLimit.MINIMIZED);
            }
            case "pan" -> {
                // atlas seed pan <x0> <z0> <x1> <z1> <ms> <label>: glides over the map and logs the frame times
                return pan(screen, a);
            }
            default -> throw new UnsupportedOperationException("atlas seed " + a[1]);
        }
        return true;
    }

    private static boolean pan(AtlasScreen screen, String[] a) {
        long now = System.nanoTime();
        if (since == 0) {
            since = last = now;
            count = 0;
            frames = new long[100_000];
            screen.camera.jump(Double.parseDouble(a[2]), Double.parseDouble(a[3]));
            return false;
        }
        if (count < frames.length) {
            frames[count++] = now - last;
        }
        last = now;
        double ms = (now - since) / 1.0E6;
        double t = Math.min(1, ms / Long.parseLong(a[6]));
        double x0 = Double.parseDouble(a[2]);
        double z0 = Double.parseDouble(a[3]);
        screen.camera.jump(x0 + (Double.parseDouble(a[4]) - x0) * t, z0 + (Double.parseDouble(a[5]) - z0) * t);
        if (t < 1) {
            return false;
        }
        long[] sorted = Arrays.copyOf(frames, count);
        Arrays.sort(sorted);
        long[] bytes = SeedMap.get().bytes();
        log("pan {}: {} frames in {} ms ({} fps), p50 {} ms, p95 {} ms, p99 {} ms, max {} ms, over 50 ms: {}, land {} KB, pictures {} KB, heap {} MB",
                a[7], count, Math.round(ms), Math.round(count * 1000 / ms), at(sorted, 0.5), at(sorted, 0.95), at(sorted, 0.99), at(sorted, 1),
                Arrays.stream(sorted).filter(f -> f > 50_000_000L).count(), bytes[0] >> 10, bytes[1] >> 10, heap());
        since = 0;
        return true;
    }

    private static String at(long[] sorted, double q) {
        return String.format(Locale.ROOT, "%.1f", sorted[(int) (q * (sorted.length - 1))] / 1.0E6);
    }

    private static long heap() {
        return Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory() >> 20;
    }

    private static void log(String text, Object... args) {
        LogManager.getLogger("Jello").info("[atlas-seed] " + text, args);
    }
}
