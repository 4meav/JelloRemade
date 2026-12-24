package com.mentalfrostbyte.jello.plugin.store;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.data.JelloData;
import com.mentalfrostbyte.jello.plugin.LoadedPlugin;
import com.mentalfrostbyte.jello.plugin.PluginManager;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import java.io.IOException;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.metadata.ModOrigin;
import org.jspecify.annotations.Nullable;

/** What the store asks about the game it runs in and its list; the tests bring their own. */
interface StoreHost {
    /** The folder Fabric loads mods from. */
    Path modsFolder();

    String minecraft();

    /** This Jello's release ({@code 6.0.0-beta.6}). */
    String jello();

    boolean legit();

    /** The version of the mod {@code id} the game started with, or null. */
    @Nullable String loadedVersion(String id);

    /** The game has this jar open: it can't be replaced or deleted until the game has closed. */
    boolean isLoaded(Path jar);

    /** The list's bytes from the cache, checked against the Jello data's index; null when there is none. */
    byte @Nullable [] catalogue();

    /** Looks for a newer list in the background, then runs {@code done}. */
    void refresh(Runnable done);

    /** The last look for a newer list got no answer. */
    boolean offline();

    /** When the list was last checked online, in epoch milliseconds; 0 when it never was. */
    default long checkedAt() {
        return 0L;
    }

    /** The switch of the plugin {@code id} the game runs, or null when it runs no such plugin. */
    default @Nullable StorePower power(String id) {
        return null;
    }

    /** Turns the plugin {@code id} on or off. */
    default void turn(String id, boolean on) {
    }

    /** The running game and the Jello data. */
    final class Game implements StoreHost {
        /** The jars Fabric loaded. They don't change while the game runs. */
        private @Nullable Set<Path> loaded;

        @Override
        public Path modsFolder() {
            return PluginManager.pluginsFolder();
        }

        @Override
        public String minecraft() {
            String version = JelloData.minecraft();
            return version == null ? "" : version;
        }

        @Override
        public String jello() {
            return JelloData.clientVersion();
        }

        @Override
        public boolean legit() {
            return Client.getInstance().clientMode == ClientMode.LEGIT;
        }

        @Override
        public @Nullable String loadedVersion(String id) {
            return FabricLoader.getInstance().getModContainer(id).map(mod -> mod.getMetadata().getVersion().getFriendlyString()).orElse(null);
        }

        @Override
        public synchronized boolean isLoaded(Path jar) {
            if (this.loaded == null) {
                Set<Path> paths = new HashSet<>();
                for (ModContainer mod : FabricLoader.getInstance().getAllMods()) {
                    if (mod.getOrigin().getKind() == ModOrigin.Kind.PATH) {
                        mod.getOrigin().getPaths().forEach(path -> paths.add(real(path)));
                    }
                }
                this.loaded = paths;
            }
            return this.loaded.contains(real(jar));
        }

        private static Path real(Path path) {
            try {
                return path.toRealPath();
            } catch (IOException e) {
                return path.toAbsolutePath().normalize();
            }
        }

        @Override
        public byte @Nullable [] catalogue() {
            return cached();
        }

        /** The store's part of the Jello data, from the cache shared with the launcher. */
        static byte @Nullable [] cached() {
            JelloData.Part part = JelloData.part(JelloData.PLUGINS, p -> true);
            return part == null ? null : JelloData.cached(part);
        }

        @Override
        public void refresh(Runnable done) {
            JelloData.refresh(done);
        }

        @Override
        public boolean offline() {
            return JelloData.offline();
        }

        @Override
        public long checkedAt() {
            return JelloData.checkedAt();
        }

        @Override
        public @Nullable StorePower power(String id) {
            LoadedPlugin plugin = PluginManager.byId(id);
            return plugin == null ? null : StorePower.of(plugin.state(), plugin.info().legitSafe(), plugin.isWanted(), plugin.isAllowedInLegit(),
                    this.legit(), plugin.incompatibility());
        }

        @Override
        public void turn(String id, boolean on) {
            LoadedPlugin plugin = PluginManager.byId(id);
            if (plugin != null) {
                PluginManager.turn(plugin, on);
            }
        }
    }
}
