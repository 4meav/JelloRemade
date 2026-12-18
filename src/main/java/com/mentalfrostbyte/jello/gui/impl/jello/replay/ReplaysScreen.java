package com.mentalfrostbyte.jello.gui.impl.jello.replay;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.gui.base.elements.Element;
import com.mentalfrostbyte.jello.gui.base.elements.impl.button.types.TextButton;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.common.ActionButton;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.common.JelloCardScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.common.JelloDraw;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.common.PickList;
import com.mentalfrostbyte.jello.module.impl.misc.replay.ReplayFile;
import com.mentalfrostbyte.jello.module.impl.misc.replay.ReplayPlayback;
import com.mentalfrostbyte.jello.module.impl.misc.replay.ReplayRecorder;
import com.mentalfrostbyte.jello.module.impl.misc.replay.ReplayStore;
import com.mentalfrostbyte.jello.module.impl.misc.replay.ReplayTime;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.theme.ColorHelper;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import com.mojang.blaze3d.Blaze3D;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * Replays (experimental viewer): the recordings in {@code sigma5/replays/}, newest first, on the left; the selected
 * one's details on the right with Play and Delete. Playing one leaves the current world and opens the recording
 * with a free camera (R in the replay opens the controls).
 */
public class ReplaysScreen extends JelloCardScreen {
    public static final int WIDTH = 900;
    public static final int HEIGHT = 540;
    public static final int SIDEBAR = 320;
    private static final long REFRESH_MS = 3000L;

    private final PickList files;
    private final Element column;
    private final ActionButton play;
    private final ActionButton delete;
    private final int columnX;
    private final int columnW;
    private List<ReplayStore.Info> infos = List.of();
    private long refreshedAt;
    private ReplayStore.@Nullable Info selected;
    private int selectedDuration = -1;
    private @Nullable String error;
    private long deleteArmedAt;

    public ReplaysScreen() {
        super("Replays", JelloText.t("screens.replay.title", "Replays"), WIDTH, HEIGHT, SIDEBAR);
        this.card.sidebarLabel = JelloText.t("screens.replay.recordings", "Recordings");
        this.card.subtitle = JelloText.t("screens.replay.experimental", "experimental viewer");
        int w = this.card.getWidthA();
        int h = this.card.getHeightA();
        this.columnX = SIDEBAR + 30;
        this.columnW = w - this.columnX - 30;

        this.card.addToList(this.files = new PickList(this.card, "files", 14, 62, SIDEBAR - 20, h - 62 - 50));
        this.files.emptyText = JelloText.t("screens.replay.empty", "No recordings yet");
        this.files.onPick = entry -> {
            this.error = null;
            this.deleteArmedAt = 0L;
            this.select(entry.key());
        };
        String folder = JelloText.t("screens.replay.openFolder", "Open folder");
        add(this.card, new TextButton(this.card, "folder", 30, h - 40, ResourceRegistry.JelloLightFont14.getWidth(folder), 20,
                ColorHelper.field27961, folder, ResourceRegistry.JelloLightFont14))
                .onClick((screen, button) -> {
                    try {
                        Files.createDirectories(ReplayRecorder.directory());
                    } catch (IOException ignored) {
                        // Opening a missing folder just does nothing.
                    }
                    Blaze3D.openPath(ReplayRecorder.directory());
                });
        String refresh = JelloText.t("screens.replay.refresh", "Refresh");
        add(this.card, new TextButton(this.card, "refresh", 30 + ResourceRegistry.JelloLightFont14.getWidth(folder) + 20, h - 40,
                ResourceRegistry.JelloLightFont14.getWidth(refresh), 20, ColorHelper.field27961, refresh, ResourceRegistry.JelloLightFont14))
                .onClick((screen, button) -> this.refresh());

        this.card.addToList(this.column = new Element(this.card, "column", this.columnX, 0, this.columnW, h, false));
        this.column.addToList(new Labels(this.column));
        int buttonsY = h - 70;
        int deleteW = 130;
        int playW = Math.max(150, Math.min(260, this.columnW - deleteW - 12));
        this.column.addToList(this.delete = new ActionButton(this.column, "delete", this.columnW - deleteW, buttonsY, deleteW, 44, ActionButton.RED, JelloText.t("screens.replay.delete", "Delete")));
        this.column.addToList(this.play = new ActionButton(this.column, "play", this.columnW - deleteW - 12 - playW, buttonsY, playW, 44, ActionButton.BLUE, JelloText.t("screens.replay.play", "Play")));
        this.play.onClick((screen, button) -> this.play());
        this.delete.onClick((screen, button) -> this.delete());
        this.refresh();
    }

    private void refresh() {
        this.refreshedAt = System.currentTimeMillis();
        this.infos = ReplayStore.list();
        String key = this.selected != null ? this.selected.file().getFileName().toString() : null;
        this.selected = null;
        if (key != null) {
            this.select(key);
        }
    }

    private void select(String key) {
        this.selected = null;
        this.selectedDuration = -1;
        for (ReplayStore.Info info : this.infos) {
            if (info.file().getFileName().toString().equals(key)) {
                this.selected = info;
                break;
            }
        }
        this.files.select(this.selected == null ? null : key);
        if (this.selected != null && this.selected.header() != null && !this.selected.recording()) {
            this.selectedDuration = this.selected.header().durationMs();
        }
    }

    private void play() {
        ReplayStore.Info info = this.selected;
        if (info == null || info.header() == null || info.recording()) {
            return;
        }
        Path file = info.file();
        this.close();
        String result = ReplayPlayback.start(file);
        if (result != null) {
            // Back to the list, with the reason.
            ReplaysScreen again = new ReplaysScreen();
            again.error = result;
            again.select(file.getFileName().toString());
            com.mentalfrostbyte.jello.gui.host.SigmaScreenHost.open(again);
        }
    }

    private void delete() {
        ReplayStore.Info info = this.selected;
        if (info == null || info.recording()) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now - this.deleteArmedAt > 4000L) {
            this.deleteArmedAt = now;
            return;
        }
        this.deleteArmedAt = 0L;
        if (!ReplayStore.delete(info.file())) {
            this.error = JelloText.t("screens.replay.deleteFailed", "Could not delete {0}", info.name());
        }
        this.selected = null;
        this.files.select(null);
        this.refresh();
    }

    @Override
    public void updatePanelDimensions(int newHeight, int newWidth) {
        super.updatePanelDimensions(newHeight, newWidth);
        if (System.currentTimeMillis() - this.refreshedAt > REFRESH_MS) {
            this.refresh();
        }
        List<PickList.Entry> entries = new ArrayList<>();
        for (ReplayStore.Info info : this.infos) {
            ReplayFile.Header header = info.header();
            String detail = header == null ? JelloText.t("screens.replay.unreadable", "unreadable") : JelloDraw.join(
                    info.recording() ? JelloText.t("screens.replay.recording", "recording") : ReplayTime.format(header.durationMs()),
                    ReplayTime.size(info.size()),
                    DateFormat.getDateInstance(DateFormat.MEDIUM).format(new Date(info.modified())));
            String title = header == null ? info.name() : header.server() + " - " + header.playerName();
            entries.add(new PickList.Entry(info.file().getFileName().toString(), new ItemStack(Items.CLOCK), title, detail, true));
        }
        this.files.setEntries(entries);

        ReplayStore.Info info = this.selected;
        boolean playable = info != null && info.header() != null && !info.recording();
        this.play.setEnabled(playable);
        this.delete.setEnabled(info != null && !info.recording());
        boolean armed = System.currentTimeMillis() - this.deleteArmedAt <= 4000L;
        this.delete.restyle(armed ? JelloText.t("screens.replay.sure", "Sure?") : JelloText.t("screens.replay.delete", "Delete"), ActionButton.RED);
        this.column.setSelfVisible(info != null);
    }

    private class Labels extends Element {
        Labels(CustomGuiScreen parent) {
            super(parent, "labels", 0, 0, parent.getWidthA(), parent.getHeightA(), false);
            this.setListening(false);
        }

        @Override
        public void draw(float partialTicks) {
            ReplaysScreen screen = ReplaysScreen.this;
            ReplayStore.Info info = screen.selected;
            if (info == null) {
                return;
            }
            int x = this.xA;
            int y = this.yA;
            int width = this.widthA;
            ReplayFile.Header header = info.header();
            RenderUtil.drawString(ResourceRegistry.JelloLightFont25, x, y + 25,
                    JelloDraw.fit(ResourceRegistry.JelloLightFont25, info.name(), width - 20),
                    RenderUtil2.applyAlpha(JelloDraw.TEXT, 0.8F * partialTicks));
            if (header == null) {
                JelloDraw.note(x, y + 62, JelloText.t("screens.replay.unreadableFile", "This file is not a readable Jello replay."), partialTicks);
            } else {
                JelloDraw.stat(x, y + 80, JelloText.t("screens.replay.stat.server", "Server"), header.server(), partialTicks);
                JelloDraw.stat(x + width / 2, y + 80, JelloText.t("screens.replay.stat.by", "Recorded by"), header.playerName(), partialTicks);
                JelloDraw.stat(x, y + 140, JelloText.t("screens.replay.stat.length", "Length"), info.recording() ? JelloText.t("screens.replay.recordingDots", "recording...") : ReplayTime.format(screen.selectedDuration), partialTicks);
                JelloDraw.stat(x + width / 2, y + 140, JelloText.t("screens.replay.stat.size", "Size"), ReplayTime.size(info.size()), partialTicks);
                JelloDraw.stat(x, y + 200, JelloText.t("screens.replay.stat.version", "Game version"), header.gameVersion(), partialTicks);
                JelloDraw.stat(x + width / 2, y + 200, JelloText.t("screens.replay.stat.recorded", "Recorded"), DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
                        .format(new Date(header.startMillis())), partialTicks);
            }
            JelloDraw.rule(x, y + 270, width, partialTicks);
            int noteY = y + 290;
            String recording = ReplayRecorder.status();
            if (recording != null) {
                JelloDraw.note(x, noteY, JelloText.t("screens.replay.recordingNow", "Recording now: {0}", recording), partialTicks);
                noteY += 22;
            } else if (!ReplayRecorder.isArmed()) {
                JelloDraw.note(x, noteY, JelloText.t("screens.replay.turnOn", "Turn the Replay module on before you join a server to record it."), partialTicks);
                noteY += 22;
            }
            JelloDraw.note(x, noteY, JelloText.t("screens.replay.keys", "In a replay: WASD flies, R opens the controls, P pauses, arrows seek and change speed."), partialTicks);
            String error = screen.error;
            if (error != null) {
                RenderUtil.drawString(ResourceRegistry.JelloLightFont14, x, y + screen.card.getHeightA() - 100,
                        JelloDraw.fit(ResourceRegistry.JelloLightFont14, error, width),
                        RenderUtil2.applyAlpha(JelloDraw.RED, 0.9F * partialTicks));
            }
            super.draw(partialTicks);
        }
    }
}
