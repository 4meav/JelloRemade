package com.mentalfrostbyte.jello.gui.impl.jello.ingame.clickgui.musicplayer.buttons;

import com.mentalfrostbyte.jello.gui.base.elements.impl.button.Button;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.buttons.ScrollableContentPanel;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.clickgui.musicplayer.MusicPlayer;
import com.mentalfrostbyte.jello.gui.unmapped.YoutubeVideoThumbnail;
import com.mentalfrostbyte.jello.managers.MusicVideoManager;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.theme.ColorHelper;
import com.mentalfrostbyte.jello.util.client.youtube.YoutubeVideoData;

import java.util.List;

/**
 * Adds one list to the music player: its tab and its grid of songs. Ported verbatim (upstream {@code Songs}, earlier
 * {@code MusicInitializer}); runs on the render thread. PORT: run again for a list that is already shown (the list
 * saved by the last run, then refreshed), it fills the grid again if the songs changed.
 */
public class Songs implements Runnable {
    public final MusicVideoManager thumbnail;
    public final ColorHelper colorHelper;
    public final MusicPlayer musicPlayer;
    public final MusicPlayer musicPlayer2;

    public Songs(MusicPlayer var1, MusicVideoManager var2, ColorHelper var3, MusicPlayer var4) {
        this.musicPlayer2 = var1;
        this.thumbnail = var2;
        this.colorHelper = var3;
        this.musicPlayer = var4;
    }

    @Override
    public void run() {
        ScrollableContentPanel queue;
        if (!MusicPlayer.getTabs(this.musicPlayer2).isntQueue(this.thumbnail.videoId)) {
            Button var3;
            MusicPlayer.getTabs(this.musicPlayer2)
                    .addToList(
                            var3 = new Button(
                                    MusicPlayer.getTabs(this.musicPlayer2),
                                    this.thumbnail.videoId,
                                    0,
                                    MusicPlayer.getTabs(this.musicPlayer2).getButton().getChildren().size() * MusicPlayer.getHeight(this.musicPlayer2),
                                    MusicPlayer.getWidth(this.musicPlayer2),
                                    MusicPlayer.getHeight(this.musicPlayer2),
                                    this.colorHelper,
                                    this.thumbnail.name,
                                    ResourceRegistry.JelloLightFont14
                            )
                    );
            this.musicPlayer
                    .addToList(
                            queue = new ScrollableContentPanel(
                                    this.musicPlayer,
                                    this.thumbnail.videoId,
                                    MusicPlayer.getWidth(this.musicPlayer2),
                                    0,
                                    this.musicPlayer.getWidthA() - MusicPlayer.getWidth(this.musicPlayer2),
                                    this.musicPlayer.getHeightA() - MusicPlayer.method13209(this.musicPlayer2),
                                    ColorHelper.field27961,
                                    this.thumbnail.name
                            )
                    );
            queue.method13514(true);
            queue.setSelfVisible(false);
            queue.setListening(false);
            ScrollableContentPanel grid = queue;
            var3.onClick((var2, var3x) -> MusicPlayer.method13210(this.musicPlayer2, grid));
        } else {
            queue = this.findGrid();
            if (queue == null) {
                return;
            }
        }

        List<YoutubeVideoData> videoList = this.thumbnail.videoList;
        if (videoList == null) {
            return;
        }

        if (!this.shows(queue, videoList)) {
            queue.getButton().clearChildren();
        }

        for (int i = 0; i < videoList.size(); i++) {
            YoutubeVideoData song = videoList.get(i);
            YoutubeVideoThumbnail thumbnail;
            int x = 65;
            int y = 10;
            if (!queue.isntQueue(song.videoId)) {
                queue.addToList(
                        thumbnail = new YoutubeVideoThumbnail(
                                queue,
                                y + i % 3 * 183 - (i % 3 <= 0 ? 0 : y) - (i % 3 <= 1 ? 0 : y),
                                x + y + (i - i % 3) / 3 * 210,
                                183,
                                220,
                                song
                        )
                );
                thumbnail.onClick((parent, idk) -> {
                    if (this.musicPlayer.parent.hasJelloMusicRequirements()) {
                        MusicPlayer.playSong(this.musicPlayer2, this.thumbnail, song);
                    }
                });
            }
        }
    }

    private ScrollableContentPanel findGrid() {
        for (CustomGuiScreen child : this.musicPlayer.getChildren()) {
            if (child instanceof ScrollableContentPanel panel && this.thumbnail.videoId.equals(child.getName())) {
                return panel;
            }
        }

        return null;
    }

    /** Whether the grid shows exactly these songs, in this order (or nothing yet). */
    private boolean shows(ScrollableContentPanel queue, List<YoutubeVideoData> videoList) {
        List<CustomGuiScreen> shown = queue.getButton().getChildren();
        if (shown.isEmpty()) {
            return true;
        }

        if (shown.size() != videoList.size()) {
            return false;
        }

        for (int i = 0; i < shown.size(); i++) {
            if (!shown.get(i).getName().equals(videoList.get(i).videoId)) {
                return false;
            }
        }

        return true;
    }
}
