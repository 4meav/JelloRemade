package com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxIcons;
import com.mentalfrostbyte.jello.network.ui.Describe;
import com.mentalfrostbyte.jello.studio.StudioEntry;
import com.mentalfrostbyte.jello.studio.StudioPrefs;
import com.mentalfrostbyte.jello.studio.buffer.InstantReplay;
import com.mentalfrostbyte.jello.studio.media.Library;
import com.mentalfrostbyte.jello.studio.screen.EditorScreen;
import com.mentalfrostbyte.jello.studio.model.StudioProject;
import com.mojang.blaze3d.Blaze3D;
import net.minecraft.client.Minecraft;

import javax.imageio.ImageIO;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;

/**
 * Jello Studio: saving the instant replay, the saved replays, clips, projects and exports, and the two replay buffer
 * settings. The library is read off the client thread once per opening ({@link #refresh}) and kept.
 */
public final class StudioItems {
    private static final int RECORD_RED = 0xFFE5534B;
    private static final int MAX_ITEMS = 200;
    private static volatile List<Library.Item> library = List.of();
    private static boolean reading;

    private StudioItems() {
    }

    /** Reads the library in the background; {@code changed} runs on the client thread when it differs from the last one. */
    public static void refresh(Runnable changed) {
        if (!StudioEntry.active() || reading) {
            return;
        }

        reading = true;
        CompletableFuture.supplyAsync(Library::scan).whenComplete((found, problem) -> Minecraft.getInstance().execute(() -> {
            reading = false;
            if (found == null) {
                Client.logger.warn("Spotlight: cannot read the Studio library", problem);
                return;
            }

            boolean same = signature(found).equals(signature(library));
            library = found;
            if (!same) {
                changed.run();
            }
        }));
    }

    private static String signature(List<Library.Item> items) {
        StringBuilder out = new StringBuilder();
        for (Library.Item item : items) {
            out.append(item.id).append('|').append(item.title).append('|').append(item.createdAt).append('\n');
        }

        return out.toString();
    }

    static void add(List<PaletteItem> items) {
        if (!StudioEntry.active()) {
            return;
        }

        items.add(save());
        int added = 0;
        for (Library.Item item : library) {
            if (!item.broken && !item.recording && added < MAX_ITEMS) {
                items.add(entry(item, added++));
            }
        }

        items.add(bufferSetting());
        items.add(lengthSetting());
    }

    private static PaletteItem save() {
        StudioPrefs prefs = StudioPrefs.get();
        boolean buffering = prefs.buffer;
        String subtitle = !buffering ? JelloText.t("spotlight.studio.bufferOff", "Instant replay  ·  the buffer is off")
                : JelloText.t("spotlight.studio.bufferHolds", "Instant replay  ·  the buffer holds {0} s now", Math.round(InstantReplay.bufferedSeconds()));
        PaletteItem item = new PaletteItem(PaletteItem.Kind.STUDIO, "studio:save", JelloText.t("spotlight.studio.saveLast", "Save last {0} s", prefs.bufferSeconds), subtitle,
                UxIcons.PLAY);
        item.art = new PaletteItem.Art.Tile(RECORD_RED, UxIcons.STOP);
        item.alt = "instant replay save clip record studio buffer";
        item.english("Save last " + prefs.bufferSeconds + " s");
        item.boost = 600;
        item.keywordBoost = 900;
        item.suggested = buffering;
        item.right = StudioEntry::saveKeyName;
        item.rightKeycap = true;
        item.state = () -> StudioPrefs.get().buffer;
        item.tab = StudioItems::toggleBuffer;
        item.run = host -> {
            host.closeQuietly();
            StudioEntry.saveReplay();
        };
        item.more.add(new PaletteItem.Action(JelloText.t("spotlight.studio.saveNow", "Save now"), UxIcons.CHECK, StudioEntry.saveKeyName(), item.run));
        item.more.add(new PaletteItem.Action(buffering ? JelloText.t("spotlight.studio.bufferTurnOff", "Turn the buffer off") : JelloText.t("spotlight.studio.bufferTurnOn", "Turn the buffer on"), UxIcons.POWER, JelloText.t("spotlight.key.tab", "Tab"), host -> {
            toggleBuffer();
            host.rebuild();
        }));
        item.more.add(new PaletteItem.Action(JelloText.t("spotlight.studio.settings", "Studio settings"), UxIcons.SETTING, host -> {
            host.closeQuietly();
            StudioEntry.openSettings();
        }));
        item.more.add(PaletteIndex.pin(item));
        return item;
    }

    private static PaletteItem entry(Library.Item found, int position) {
        String kind = found.kind.name().charAt(0) + found.kind.name().substring(1).toLowerCase(Locale.ROOT);
        String subtitle = (found.server.isEmpty() ? kind : kind + "  ·  " + found.server) + "  ·  "
                + Describe.day(found.createdAt).toLowerCase(Locale.ROOT);
        PaletteItem item = new PaletteItem(PaletteItem.Kind.STUDIO, "studio:" + found.id, found.title, subtitle, UxIcons.PLAY);
        item.art = new PaletteItem.Art.Poster(poster(found));
        item.alt = "studio " + kind + " " + found.server + " " + String.join(" ", found.tags);
        // Newest first among equal matches.
        item.boost = Math.max(0, 20 - position);
        if (found.durationMs > 0) {
            int seconds = (found.durationMs + 500) / 1000;
            String length = seconds / 60 + ":" + (seconds % 60 < 10 ? "0" : "") + seconds % 60;
            item.right = () -> length;
            item.rightTabular = true;
        }

        item.run = host -> {
            host.closeQuietly();
            StudioEntry.openItem(found);
        };
        item.more.add(new PaletteItem.Action(found.kind == Library.Kind.EXPORT ? JelloText.t("spotlight.studio.open", "Open") : JelloText.t("spotlight.studio.openIn", "Open in Studio"), UxIcons.PLAY, JelloText.t("spotlight.key.return", "Return"),
                item.run));
        if (found.kind != Library.Kind.EXPORT) {
            item.more.add(new PaletteItem.Action(JelloText.t("spotlight.studio.export", "Export"), UxIcons.GO, host -> {
                host.closeQuietly();
                export(found);
            }));
        }

        item.more.add(new PaletteItem.Action(JelloText.t("spotlight.studio.showInFolder", "Show in folder"), UxIcons.LIST, host -> {
            host.closeQuietly();
            Path folder = found.file.toAbsolutePath().getParent();
            if (folder != null) {
                Blaze3D.openPath(folder);
            }
        }));
        item.more.add(PaletteIndex.pin(item));
        return item;
    }

    /** The result's picture; a project without one of its own shows its first clip's, as the library does. */
    private static Path poster(Library.Item found) {
        Path own = found.poster();
        if (found.project == null || found.project.clips.isEmpty() || Files.isRegularFile(own)) {
            return own;
        }

        return Library.posterFor(found.project.clips.get(0).replay);
    }

    /** Opens the editor on a replay, clip or project, with the export dialog up. */
    private static void export(Library.Item found) {
        if (found.kind == Library.Kind.PROJECT && found.project != null) {
            StudioEntry.editProject(found.project);
        } else {
            StudioProject project = StudioProject.fromReplay(found.file);
            if (project == null) {
                StudioEntry.editReplay(found.file); // reports why it cannot be read
                return;
            }

            StudioEntry.editProject(project);
        }

        if (Minecraft.getInstance().gui.screen() instanceof EditorScreen editor) {
            editor.exportWhenReady();
        }
    }

    private static PaletteItem bufferSetting() {
        PaletteItem item = new PaletteItem(PaletteItem.Kind.SETTING, "setting:studio/replay-buffer", JelloText.t("spotlight.studio.buffer.title", "Replay buffer"),
                JelloText.t("spotlight.studio.buffer.detail", "Keeps the last seconds, ready to save"), UxIcons.SETTING);
        item.path = new String[]{JelloText.t("spotlight.screen.studio", "Studio")};
        item.alt = "studio replay buffer instant replay";
        item.english("Replay buffer");
        item.state = () -> StudioPrefs.get().buffer;
        item.tab = StudioItems::toggleBuffer;
        item.run = host -> {
            host.closeQuietly();
            StudioEntry.openSettings();
        };
        item.more.add(PaletteIndex.pin(item));
        return item;
    }

    private static PaletteItem lengthSetting() {
        PaletteItem item = new PaletteItem(PaletteItem.Kind.SETTING, "setting:studio/replay-length", JelloText.t("spotlight.studio.length.title", "Replay length"),
                JelloText.t("spotlight.studio.length.detail", "How far back a save goes"), UxIcons.SETTING);
        item.path = new String[]{JelloText.t("spotlight.screen.studio", "Studio")};
        item.alt = "studio replay length seconds buffer";
        item.english("Replay length");
        item.right = () -> StudioPrefs.get().bufferSeconds + " s";
        item.run = host -> {
            host.closeQuietly();
            StudioEntry.openSettings();
        };
        item.more.add(PaletteIndex.pin(item));
        return item;
    }

    /** As Studio's settings screen switches it. */
    private static void toggleBuffer() {
        StudioPrefs prefs = StudioPrefs.get();
        prefs.buffer = !prefs.buffer;
        prefs.save();
        if (!prefs.buffer) {
            InstantReplay.clear();
        }
    }

    /** A poster file's picture, or null; runs on the loader thread. */
    public static java.awt.image.BufferedImage readPoster(Path file) {
        try {
            return Files.isRegularFile(file) ? ImageIO.read(file.toFile()) : null;
        } catch (IOException e) {
            return null;
        }
    }
}
