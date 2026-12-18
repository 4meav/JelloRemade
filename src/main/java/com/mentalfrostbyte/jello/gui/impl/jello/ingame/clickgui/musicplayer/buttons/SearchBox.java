package com.mentalfrostbyte.jello.gui.impl.jello.ingame.clickgui.musicplayer.buttons;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.gui.base.elements.Element;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.buttons.ScrollableContentPanel;
import com.mentalfrostbyte.jello.gui.impl.jello.buttons.TextField;
import com.mentalfrostbyte.jello.gui.unmapped.YoutubeVideoThumbnail;
import com.mentalfrostbyte.jello.managers.MusicManager;
import com.mentalfrostbyte.jello.util.client.render.theme.ColorHelper;
import com.mentalfrostbyte.jello.util.client.youtube.ThumbnailUtil;
import com.mentalfrostbyte.jello.util.client.youtube.YoutubeJPGThumbnail;
import com.mentalfrostbyte.jello.util.client.youtube.YoutubeVideoData;

import java.util.ArrayList;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * The music player's search page: a text field, and the results as a song grid after Enter. Ported verbatim; the
 * search runs yt-dlp ({@code ytsearch18:}) on a daemon thread.
 */
public class SearchBox extends Element {
    public ScrollableContentPanel field20840;
    public TextField searchBox;
    private volatile ArrayList<YoutubeVideoData> field20842;
    private final MusicManager field20843 = Client.getInstance().musicManager;
    /** PORT: results from the search thread, shown on the render thread (see {@code MusicPlayer.loaded}). */
    private final Queue<Runnable> found = new ConcurrentLinkedQueue<>();

    public SearchBox(CustomGuiScreen var1, String var2, int var3, int var4, int var5, int var6, String var7) {
        super(var1, var2, var3, var4, var5, var6, ColorHelper.field27961, var7, false);
        this.addToList(this.field20840 = new ScrollableContentPanel(this, "albumView", 0, 0, var5, var6, ColorHelper.field27961, "View"));
        this.addToList(this.searchBox = new TextField(this, "searchInput", 30, 14, var5 - 60, 70, TextField.field20742, "", JelloText.t("clickgui.music.search", "Search...")));
        this.searchBox.setReAddChildren(true);
    }

    @Override
    public void updatePanelDimensions(int newHeight, int newWidth) {
        Runnable task;
        while ((task = this.found.poll()) != null) {
            task.run();
        }

        super.updatePanelDimensions(newHeight, newWidth);
    }

    @Override
    public void draw(float partialTicks) {
        super.draw(partialTicks);
    }

    @Override
    public void keyPressed(int keyCode) {
        if (keyCode == 257 && this.searchBox.isFocused()) {
            this.searchBox.setFocused(false);
            String query = this.searchBox.getText();
            Thread thread = new Thread(
                    () -> {
                        ArrayList<YoutubeVideoData> results = new ArrayList<>();
                        YoutubeJPGThumbnail[] var3 = ThumbnailUtil.search(query);

                        for (YoutubeJPGThumbnail var7 : var3) {
                            results.add(new YoutubeVideoData(var7.videoID, var7.title, var7.fullUrl));
                        }

                        this.field20842 = results;
                        this.found.add(
                                () -> {
                                    this.removeChildren(this.field20840);
                                    this.addToList(
                                            this.field20840 = new ScrollableContentPanel(this, "albumView", 0, 0, this.widthA, this.heightA, ColorHelper.field27961, "View")
                                    );
                                    ArrayList<YoutubeVideoData> found = this.field20842;
                                    if (found != null) {
                                        for (int var3x = 0; var3x < found.size(); var3x++) {
                                            YoutubeVideoData var4 = found.get(var3x);
                                            YoutubeVideoThumbnail var7x;
                                            this.field20840
                                                    .addToList(
                                                            var7x = new YoutubeVideoThumbnail(
                                                                    this.field20840,
                                                                    10 + var3x % 3 * 183 - (var3x % 3 <= 0 ? 0 : 10) - (var3x % 3 <= 1 ? 0 : 10),
                                                                    80 + 10 + (var3x - var3x % 3) / 3 * 210,
                                                                    183,
                                                                    220,
                                                                    var4
                                                            )
                                                    );
                                            var7x.onClick((var2, var3xx) -> this.field20843.playSong(null, var4));
                                        }
                                    }
                                }
                        );
                    },
                    "Sigma Music search"
            );
            thread.setDaemon(true);
            thread.start();
        }

        super.keyPressed(keyCode);
    }
}
