package com.mentalfrostbyte.jello.managers;

import com.mentalfrostbyte.SigmaMod;
import com.mentalfrostbyte.jello.managers.dev.StartupProbe;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * Loads the module classes on a background thread while Minecraft starts, so picking a mode
 * ({@code Client.setupClient}: {@link ModuleRegistry} creates every module) doesn't load them one by one on the render
 * thread. Classes are only loaded ({@code Class.forName(name, false, ...)}): no static initializer runs here, so nothing
 * a module does happens any earlier. A class that fails to load is skipped; it fails the same way where it is used.
 */
public final class ModuleClassPreload {
    private static final String PACKAGE = "com/mentalfrostbyte/jello/module/impl";
    private static boolean started;

    private ModuleClassPreload() {
    }

    /** Starts the background thread (once). */
    public static synchronized void start() {
        if (started) {
            return;
        }
        started = true;
        Thread thread = new Thread(ModuleClassPreload::run, "Jello module classes");
        thread.setDaemon(true);
        thread.start();
    }

    private static void run() {
        ClassLoader loader = SigmaMod.class.getClassLoader();
        List<String> names = names();
        for (String name : names) {
            try {
                Class.forName(name, false, loader);
            } catch (Throwable ignored) {
                // optional mods missing, and the like: left to the code that uses the class
            }
        }
        StartupProbe.note("module classes preloaded: " + names.size());
    }

    private static List<String> names() {
        List<String> names = new ArrayList<>();
        ModContainer mod = FabricLoader.getInstance().getModContainer(SigmaMod.MOD_ID).orElse(null);
        if (mod == null) {
            return names;
        }
        for (Path root : mod.getRootPaths()) {
            Path dir = root.resolve(PACKAGE);
            if (!Files.isDirectory(dir)) {
                continue;
            }
            try (Stream<Path> files = Files.walk(dir)) {
                files.forEach(file -> {
                    String path = root.relativize(file).toString().replace('\\', '/');
                    if (path.endsWith(".class")) {
                        names.add(path.substring(0, path.length() - ".class".length()).replace('/', '.'));
                    }
                });
            } catch (IOException | RuntimeException ignored) {
                // no preloading from this root
            }
        }
        names.sort(null); // outer classes before their inner ones
        return names;
    }
}
