package com.mentalfrostbyte.jello.plugin.store;

import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Path;

/** A program that keeps a jar open the way Fabric's class loader does, until its input ends: the game, for the tests. */
final class JarHolder {
    private JarHolder() {
    }

    public static void main(String[] args) throws Exception {
        try (URLClassLoader loader = new URLClassLoader(new URL[] {Path.of(args[0]).toUri().toURL()}, null)) {
            System.out.println(loader.getResource("fabric.mod.json") != null ? "open" : "nothing");
            System.out.flush();
            while (System.in.read() >= 0) {
                // Until the test closes our input.
            }
        }
    }
}
