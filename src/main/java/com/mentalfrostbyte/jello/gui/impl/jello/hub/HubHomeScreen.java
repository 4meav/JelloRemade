package com.mentalfrostbyte.jello.gui.impl.jello.hub;

import com.mentalfrostbyte.jello.ai.api.AiStatus;
import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.api.JobRecord;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.Permission;
import com.mentalfrostbyte.jello.ai.api.QueuedJob;
import com.mentalfrostbyte.jello.ai.render.AiHudWords;
import com.mentalfrostbyte.jello.ai.report.AiReports;
import com.mentalfrostbyte.jello.ai.report.AwaySummary;
import com.mentalfrostbyte.jello.ai.report.JobReport;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiIcon;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit.Btn;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiLook;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiScreens;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs.AiReportWords;
import com.mentalfrostbyte.jello.gui.impl.jello.screenshots.ScreenshotsScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxScreens;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.music.NowPlayingSource;
import com.mentalfrostbyte.jello.hud.ui6.HudLook;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.network.NetModels.Friend;
import com.mentalfrostbyte.jello.network.NetModels.Message;
import com.mentalfrostbyte.jello.network.NetModels.State;
import com.mentalfrostbyte.jello.network.NetworkClient;
import com.mentalfrostbyte.jello.network.NetworkEntry;
import com.mentalfrostbyte.jello.network.ui.Avatars;
import com.mentalfrostbyte.jello.network.ui.Describe;
import com.mentalfrostbyte.jello.network.ui.FriendsScreen;
import com.mentalfrostbyte.jello.network.ui.NetIcons;
import com.mentalfrostbyte.jello.network.ui.NetStyle;
import com.mentalfrostbyte.jello.schematic.SchematicManager;
import com.mentalfrostbyte.jello.screenshots.ShotLibrary;
import com.mentalfrostbyte.jello.screenshots.Thumbnails;
import com.mentalfrostbyte.jello.studio.StudioEntry;
import com.mentalfrostbyte.jello.studio.media.Library;
import com.mentalfrostbyte.jello.studio.screen.Pictures;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Texture;
import com.mentalfrostbyte.jello.ui6.input.Ui6Input;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import org.jspecify.annotations.Nullable;
import org.newdawn.slick.opengl.Texture;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * The Jello Hub's Home (board S1): what is going on right now. A box with nothing to say isn't there, and the others take
 * its place; "Jump to" fills itself with what is used most.
 */
public final class HubHomeScreen extends AiScreen {
    private static final float W = JelloHub.PANE_W;
    private static final float HALF = (W - 16.0F) * 0.5F;
    private static final float ROW_1 = 250.0F;
    private static final float ROW_3 = 416.0F;
    private static final float ROW_3_H = 330.0F;
    private static final float SMALL_H = 157.0F;

    /** One thing in "Latest in your library". */
    private record Shown(long at, String title, String badge, Library.@Nullable Item item, ShotLibrary.@Nullable Shot shot) {
    }

    private final Pictures pictures = new Pictures();
    private List<Shown> latest = List.of();
    private @Nullable AwaySummary away;
    private @Nullable JobReport report;
    private long reportsAt;

    public HubHomeScreen() {
        super("Jello Hub", null);
    }

    @Override
    public HubPage hubPage() {
        return HubPage.HOME;
    }

    @Override
    protected Board board() {
        return new Board(0.0F, 0.0F, JelloHub.PANE_W, JelloHub.PANE_H);
    }

    @Override
    protected boolean alwaysSix() {
        return true;
    }

    @Override
    public void added() {
        super.added();
        boolean studio = StudioEntry.active();
        CompletableFuture.supplyAsync(() -> look(studio)).thenAcceptAsync(found -> this.latest = found, this.minecraft);
    }

    @Override
    public void removed() {
        super.removed();
        this.pictures.release();
    }

    /** The newest replays, clips, videos and screenshots, off the game's thread. */
    private static List<Shown> look(boolean studio) {
        List<Shown> out = new ArrayList<>();
        if (studio) {
            for (Library.Item item : Library.scan()) {
                if (!item.broken && !item.recording && item.poster() != null) {
                    String kind = switch (item.kind) {
                        case REPLAY -> JelloText.t("jellohub.replay", "Replay");
                        case CLIP -> JelloText.t("jellohub.clip", "Clip");
                        case PROJECT -> JelloText.t("jellohub.project", "Project");
                        case EXPORT -> JelloText.t("jellohub.video", "Video");
                    };
                    out.add(new Shown(item.createdAt, item.title, item.durationMs > 0 ? kind + " · " + AiWords.clock(item.durationMs) : kind, item, null));
                }
            }
        }

        for (ShotLibrary.Shot shot : ShotLibrary.refresh()) {
            out.add(new Shown(shot.time(), shot.name().replaceFirst("\\.[A-Za-z]+$", ""), JelloText.t("jellohub.screenshot", "Screenshot"), null, shot));
        }

        out.sort(Comparator.comparingLong(Shown::at).reversed());
        return List.copyOf(out.subList(0, Math.min(4, out.size())));
    }

    @Override
    protected void drawBoard(Ui6Context ui) {
        float x = this.ox;
        float y = this.oy;
        this.readReports();
        boolean friends = NetworkEntry.active();
        this.ai(ui, x, y, friends ? HALF : W);
        if (friends) {
            this.friends(ui, x + HALF + 16.0F, y, HALF);
        }

        this.jump(ui, x, y + ROW_1 + 24.0F);
        NowPlayingSource music = NowPlayingSource.get();
        boolean playing = music.hasTrack();
        boolean reports = this.away != null || this.report != null;
        float top = y + ROW_3;
        boolean library = !this.latest.isEmpty();
        float rx = library ? x + HALF + 16.0F : x;
        if (library) {
            this.library(ui, x, top, playing || reports ? HALF : W, playing || reports ? 2 : 4);
        }

        if (playing) {
            this.playing(ui, music, rx, top, library || reports ? HALF : W);
        }

        if (reports) {
            boolean under = library && playing;
            this.report(ui, under || library || !playing ? rx : x + HALF + 16.0F, under ? top + SMALL_H + 16.0F : top, library || playing ? HALF : W);
        }
    }

    private void readReports() {
        AiReports all = AiReports.get();
        long now = System.currentTimeMillis();
        if (all != null && now - this.reportsAt > 1000L) {
            this.reportsAt = now;
            this.away = all.awayCard();
            this.report = all.last();
        }
    }

    // ------------------------------------------------------------------------------------------------ Jello AI

    private void ai(Ui6Context ui, float x, float y, float w) {
        JelloAi ai = JelloAi.get();
        AiStatus st = ai.status();
        AiKit.tile(ui, x, y, w, ROW_1);
        AiKit.sect(ui, "Jello AI", x + 22.0F, y + 20.0F);
        if (this.link(ui, "jobs", JelloText.t("jellohub.all_jobs", "All jobs"), x + w - 22.0F, y + 20.0F)) {
            JelloHub.go(HubPage.JOBS);
        }

        JobSpec job = st.job();
        AiHudWords.Card card = st.active() ? AiHudWords.card(st, ai.route(), ai.legit(), ai.permission(Permission.Activity.WALK), System.currentTimeMillis()) : null;
        if (card == null || job == null) {
            Ui6Canvas c = ui.canvas();
            c.circle(x + 50.0F, y + 82.0F, 28.0F, AiLook.accentSoft());
            AiIcon.NAV.drawCentered(c, x + 50.0F, y + 82.0F, 26.0F, AiLook.accent());
            AiKit.textFit(ui, AiLook.medium(), AiWords.t("ai.hub.nothing", "Nothing running"), x + 94.0F, y + 58.0F, 24.0F, AiLook.ink(), w - 116.0F);
            List<JobRecord> history = ai.history();
            String last = history.isEmpty() ? JelloText.t("jellohub.ai_idle", "It walks, mines, farms, builds and trades for you")
                    : JelloText.t("jellohub.ai_last", "Last: {0}, {1}", AiWords.recordTitle(history.getFirst()), AiWords.ago(history.getFirst().endedAtMs()));
            AiKit.textFit(ui, AiLook.ui(), last, x + 94.0F, y + 90.0F, 15.0F, AiLook.muted(), w - 116.0F);
            AiKit.Flow flow = new AiKit.Flow(x + 22.0F, y + 192.0F, 10.0F);
            if (flow.button(ui, "startJob", Btn.PRI, AiWords.t("ai.hub.start_job", "Start a job"), null, true, true)) {
                JelloHub.go(HubPage.JOBS);
            }

            if (!history.isEmpty() && flow.button(ui, "again", Btn.SEC, AiWords.t("ai.btn.run_again", "Run again"), null, true, true)) {
                JobRecord record = history.getFirst();
                com.mentalfrostbyte.jello.gui.impl.jello.ai.AiActions.handle(() -> ai.runAgain(record.id()), record.spec());
            }

            return;
        }

        AiKit.item(ui, AiWords.jobIcon(job), x + 24.0F, y + 52.0F, 48.0F);
        AiKit.textFit(ui, AiLook.medium(), card.title(), x + 90.0F, y + 52.0F, 24.0F, AiLook.ink(), w - 112.0F);
        String sub = st.mining() != null && st.mining().wanted() > 0
                ? AiWords.num(st.mining().gained()) + " " + AiWords.t("ai.hub.of", "of {0}", AiWords.num(st.mining().wanted())) + " · " + card.status()
                : card.sub().isEmpty() ? card.status() : card.sub();
        AiKit.textFit(ui, AiLook.ui(), sub, x + 90.0F, y + 83.0F, 15.0F, card.tone() == AiHudWords.Tone.ACCENT ? AiLook.muted() : AiLook.warnInk(), w - 112.0F);
        if (card.fraction() >= 0.0F) {
            AiKit.bar(ui, x + 22.0F, y + 128.0F, w - 44.0F, card.fraction());
        }

        List<QueuedJob> queue = ai.queue();
        String then = !queue.isEmpty() ? JelloText.t("jellohub.then", "Then: {0}", queue.stream().limit(3).map(q -> AiWords.lowerFirst(AiWords.jobName(q.spec())))
                .reduce((a, b) -> a + ", " + b).orElse("")) : card.facts();
        AiKit.textFit(ui, AiLook.ui(), then, x + 22.0F, y + 147.0F, 14.5F, AiLook.muted(), w - 44.0F);
        AiKit.Flow flow = new AiKit.Flow(x + 22.0F, y + 192.0F, 10.0F);
        if (st.phase() == AiStatus.Phase.SAFETY_STOP || st.phase() == AiStatus.Phase.STUCK) {
            if (flow.button(ui, "answer", Btn.PRI, JelloText.t("jellohub.answer", "See what it asks"), null, true, true)) {
                JelloHub.go(HubPage.JOBS);
            }
        } else if (st.phase() != AiStatus.Phase.GUIDING) {
            boolean paused = st.phase() == AiStatus.Phase.PAUSED;
            if (flow.button(ui, "pause", Btn.PRI, paused ? AiWords.t("ai.btn.resume", "Resume") : AiWords.t("ai.btn.pause", "Pause"), paused ? AiIcon.PLAY : AiIcon.PAUSE,
                    true, true)) {
                ai.togglePause();
            }
        }

        if (flow.button(ui, "stop", Btn.SEC, AiWords.t("ai.btn.stop", "Stop"), null, true, true)) {
            ai.stop();
        }
    }

    // ------------------------------------------------------------------------------------------------ friends

    private void friends(Ui6Context ui, float x, float y, float w) {
        NetworkClient orbit = NetworkClient.get();
        AiKit.tile(ui, x, y, w, ROW_1);
        AiKit.sect(ui, JelloText.t("jellohub.friends", "Friends"), x + 22.0F, y + 20.0F);
        if (!orbit.joined()) {
            AiKit.textFit(ui, AiLook.medium(), JelloText.t("jellohub.orbit_join", "Play with friends"), x + 22.0F, y + 58.0F, 24.0F, AiLook.ink(), w - 44.0F);
            AiKit.para(ui, JelloText.t("jellohub.orbit_join_sub", "Orbit shows who is online, sends messages and makes parties. Nothing is sent before you join."), x + 22.0F, y + 94.0F,
                    w - 44.0F, 15.0F, 21.0F, AiLook.muted(), Ui6Canvas.Align.LEFT, 3);
            if (AiKit.button(ui, "orbit", x + 22.0F, y + 197.0F, Btn.PRI, JelloText.t("jellohub.orbit_look", "Look at Orbit"), null, true, true)) {
                JelloHub.go(HubPage.FRIENDS);
            }

            return;
        }

        int online = HubNews.friends();
        if (this.link(ui, "friends", online == 0 ? JelloText.t("jellohub.all_friends", "All friends") : JelloText.t("jellohub.n_online", "{0} online", online), x + w - 22.0F, y + 20.0F)) {
            JelloHub.go(HubPage.FRIENDS);
        }

        List<Friend> friends = new ArrayList<>(orbit.friends());
        friends.sort(Comparator.comparingInt((Friend f) -> -f.presence().state().ordinal()).thenComparing(f -> -f.unread()).thenComparing(Friend::name));
        Message last = null;
        Friend from = null;
        for (Friend f : friends) {
            List<Message> thread = orbit.thread(f.uuid());
            Message newest = thread.isEmpty() ? null : thread.getLast();
            if (newest != null && newest.from().equals(f.uuid()) && (last == null || newest.createdAt() > last.createdAt())) {
                last = newest;
                from = f;
            }
        }

        if (friends.isEmpty()) {
            ui.textMiddle(AiLook.ui(), JelloText.t("jellohub.no_friends", "No friends on Orbit yet"), x + w * 0.5F, y + 128.0F, 16.0F, AiLook.muted(), Ui6Canvas.Align.CENTER);
            return;
        }

        int rows = Math.min(last != null ? 2 : 3, friends.size());
        for (int i = 0; i < rows; i++) {
            Friend f = friends.get(i);
            float ry = y + 54.0F + i * 58.0F;
            Ui6Canvas c = ui.canvas();
            Avatars.draw(c, f.uuid(), x + 22.0F, ry, 38.0F);
            if (f.presence().state() != State.OFFLINE) {
                c.circle(x + 57.0F, ry + 35.0F, 7.0F, AiLook.tile() | 0xFF000000);
                c.circle(x + 57.0F, ry + 35.0F, 4.5F, NetStyle.online());
            }

            boolean canJoin = f.presence().server() != null && !f.presence().server().address().isEmpty() && !orbit.sameWorld(f.presence().server().address());
            String label = canJoin ? JelloText.t("jellohub.join", "Join") : JelloText.t("jellohub.message", "Message");
            float bw = AiKit.buttonWidth(ui, Btn.SEC, label, null, true);
            boolean hit = AiKit.button(ui, AiKit.part("friend", f.uuid()), x + w - 22.0F - bw, ry + 3.0F, Btn.SEC, label, null, true, true);
            float tw = w - 118.0F - bw;
            AiKit.textFit(ui, AiLook.ui(), f.name(), x + 74.0F, ry + 1.0F, 16.0F, AiLook.ink(), tw);
            String place = Describe.place(f.presence());
            AiKit.textFit(ui, AiLook.ui(), place, x + 74.0F, ry + 21.0F, 13.5F, AiLook.muted(), tw);
            if (hit && canJoin) {
                orbit.connect(f.presence().server());
                return;
            } else if (hit) {
                this.open(FriendsScreen.openThread(f.uuid(), this));
                return;
            }
        }

        if (last != null && from != null) {
            float my = y + 206.0F;
            Ui6Input.State st = AiKit.row(ui, "message", x + 12.0F, my - 21.0F, w - 24.0F, 42.0F, false, true);
            NetIcons.CHAT.draw(ui.canvas(), x + 24.0F, my - 9.0F, 18.0F, AiLook.accent());
            float ago = ui.textMiddle(AiLook.ui(), AiWords.ago(last.createdAt()), x + w - 22.0F, my, 13.0F, AiLook.faint(), Ui6Canvas.Align.RIGHT);
            AiKit.textFit(ui, AiLook.ui(), from.name() + ": " + last.text(), x + 52.0F, my - 9.0F, 15.0F, AiLook.ink(), w - 90.0F - ago);
            if (st.clicked()) {
                this.open(FriendsScreen.openThread(from.uuid(), this));
            }
        }
    }

    // ------------------------------------------------------------------------------------------------ jump to

    private void jump(Ui6Context ui, float x, float y) {
        AiKit.sect(ui, JelloText.t("jellohub.jump", "Jump to"), x, y);
        List<String> ids = new ArrayList<>(List.of("mine", "goto", "storage", "map", "builds", "farm", "area", "trade", "reports", "screenshots", "cosmetics", "music", "stats"));
        if (StudioEntry.active()) {
            ids.add("videos");
        }

        ids = HubUse.sorted(ids);
        float w = (W - 4 * 14.0F) / 5.0F;
        for (int i = 0; i < 5; i++) {
            String id = ids.get(i);
            float tx = x + i * (w + 14.0F);
            Ui6Input.State st = AiKit.tileButton(ui, AiKit.part("jump", id), tx, y + 26.0F, w, 88.0F, true);
            String title = title(id);
            String sub = where(id);
            String item = item(id);
            if (id.equals("builds")) {
                SchematicManager schematics = SchematicManager.get();
                if (schematics.activeView() != null) {
                    title = schematics.activeView().schematic().name();
                    sub = JelloText.t("jellohub.last_build", "Your last build");
                }
            }

            AiKit.item(ui, item, tx + 20.0F, y + 53.0F, 34.0F);
            AiKit.textFit(ui, AiLook.ui(), title, tx + 70.0F, y + 51.0F, 17.0F, AiLook.ink(), w - 84.0F);
            AiKit.textFit(ui, AiLook.ui(), sub, tx + 70.0F, y + 73.0F, 13.5F, AiLook.muted(), w - 84.0F);
            if (st.clicked()) {
                this.go(id);
            }
        }
    }

    private static String title(String id) {
        return switch (id) {
            case "mine" -> AiWords.t("ai.tile.mine", "Mine");
            case "goto" -> AiWords.t("ai.tile.goto", "Go to");
            case "farm" -> AiWords.t("ai.farming.title", "Farm");
            case "area" -> AiWords.t("ai.tile.area", "Area");
            case "map" -> HubPage.Section.MAP.label();
            default -> page(id).label();
        };
    }

    private static HubPage page(String id) {
        return HubPage.valueOf(id.toUpperCase(java.util.Locale.ROOT));
    }

    private static String where(String id) {
        return switch (id) {
            case "map" -> JelloText.t("jellohub.full_screen", "Full screen");
            case "mine", "goto", "farm", "area" -> "Jello AI";
            default -> page(id).section().label();
        };
    }

    private static String item(String id) {
        return switch (id) {
            case "mine" -> "minecraft:diamond_pickaxe";
            case "goto" -> "minecraft:compass";
            case "storage" -> "minecraft:chest";
            case "map" -> "minecraft:filled_map";
            case "builds" -> "minecraft:oak_planks";
            case "farm" -> "minecraft:wheat";
            case "area" -> "minecraft:diamond_shovel";
            case "trade" -> "minecraft:emerald";
            case "reports" -> "minecraft:writable_book";
            case "screenshots" -> "minecraft:painting";
            case "cosmetics" -> "minecraft:leather_chestplate";
            case "music" -> "minecraft:jukebox";
            case "stats" -> "minecraft:clock";
            default -> "minecraft:spyglass";
        };
    }

    private void go(String id) {
        switch (id) {
            case "mine" -> AiScreens.mine(this, shift());
            case "goto" -> AiScreens.goTo(this, shift());
            case "farm" -> AiScreens.farm(this, shift());
            case "area" -> AiScreens.area(this, shift());
            case "map" -> JelloHub.map();
            default -> JelloHub.go(page(id));
        }
    }

    // ------------------------------------------------------------------------------------------------ library, music, report

    private void library(Ui6Context ui, float x, float y, float w, int most) {
        AiKit.tile(ui, x, y, w, ROW_3_H);
        AiKit.sect(ui, JelloText.t("jellohub.latest", "Latest in your library"), x + 22.0F, y + 20.0F);
        if (this.link(ui, "library", JelloText.t("jellohub.library", "Library"), x + w - 22.0F, y + 20.0F)) {
            JelloHub.go(HubPage.VIDEOS);
            return;
        }

        float sw = (w - 44.0F - (most - 1) * 16.0F) / most;
        float sh = 200.0F;
        for (int i = 0; i < Math.min(most, this.latest.size()); i++) {
            Shown s = this.latest.get(i);
            float sx = x + 22.0F + i * (sw + 16.0F);
            float sy = y + 52.0F;
            Ui6Canvas c = ui.canvas();
            Ui6Input.State st = ui.input.widget(AiKit.part("latest", i), sx, sy, sw, sh + 58.0F, true);
            c.roundRect(sx, sy, sw, sh, 14.0F, 0xFFDCE3EA);
            if (s.shot() != null) {
                Texture texture = Thumbnails.get(s.shot(), Thumbnails.Kind.GRID);
                if (texture != null) {
                    HudLook.image(c, texture, sx, sy, sw, sh, 14.0F, -1);
                }
            } else if (s.item() != null) {
                Path poster = s.item().poster();
                Ui6Texture picture = this.pictures.get(poster);
                if (picture != null) {
                    c.image(picture, sx, sy, sw, sh, 14.0F, Ui6Canvas.Fit.COVER, -1);
                }
            }

            float bw = ui.textWidth(AiLook.ui(), s.badge(), 12.5F) + 20.0F;
            c.roundRect(sx + 10.0F, sy + 10.0F, bw, 24.0F, 12.0F, 0x8C000000);
            ui.textMiddle(AiLook.ui(), s.badge(), sx + 20.0F, sy + 22.0F, 12.5F, 0xFFFFFFFF);
            if (st.hovered() || st.focusVisible()) {
                ui.cursor(CursorTypes.POINTING_HAND);
                c.roundRect(sx - 1.0F, sy - 1.0F, sw + 2.0F, sh + 2.0F, 15.0F, 0, 2.0F, AiLook.accent(0.6F));
            }

            AiKit.textFit(ui, AiLook.ui(), s.title(), sx, sy + sh + 14.0F, 16.0F, AiLook.ink(), sw);
            AiKit.textFit(ui, AiLook.ui(), AiWords.ago(s.at()), sx, sy + sh + 36.0F, 13.5F, AiLook.muted(), sw);
            if (st.clicked()) {
                if (s.item() != null) {
                    StudioEntry.openItem(s.item());
                } else if (s.shot() != null) {
                    ScreenshotsScreen.openOn(s.shot().name());
                }

                return;
            }
        }
    }

    private void playing(Ui6Context ui, NowPlayingSource music, float x, float y, float w) {
        AiKit.tile(ui, x, y, w, SMALL_H);
        AiKit.sect(ui, JelloText.t("jellohub.playing", "Playing"), x + 22.0F, y + 20.0F);
        if (this.link(ui, "music", JelloText.t("jellohub.music", "Music"), x + w - 22.0F, y + 20.0F)) {
            JelloHub.go(HubPage.MUSIC);
            return;
        }

        Ui6Canvas c = ui.canvas();
        Texture art = music.artwork();
        if (art != null) {
            HudLook.image(c, art, x + 22.0F, y + 56.0F, 70.0F, 70.0F, music.strictArt() ? 4.0F : 14.0F, -1);
        } else {
            c.gradientV(x + 22.0F, y + 56.0F, 70.0F, 70.0F, 14.0F, 0xFF3D99F6, 0xFF6F66E8);
            NetIcons.MUSIC.draw(c, x + 42.0F, y + 76.0F, 30.0F, 0xFFFFFFFF);
        }

        float tw = w - 230.0F;
        AiKit.textFit(ui, AiLook.ui(), music.title(), x + 110.0F, y + 68.0F, 17.0F, AiLook.ink(), tw);
        AiKit.textFit(ui, AiLook.ui(), music.artist(), x + 110.0F, y + 92.0F, 14.0F, AiLook.muted(), tw);
        if (music.canControl()) {
            boolean on = music.isPlaying();
            if (this.round(ui, "play", on ? AiIcon.PAUSE : AiIcon.PLAY, null, x + w - 88.0F, y + 91.0F)) {
                music.setPlaying(!on);
            }

            if (this.round(ui, "next", null, NetIcons.NEXT, x + w - 42.0F, y + 91.0F)) {
                music.next();
            }
        }
    }

    private boolean round(Ui6Context ui, Object id, @Nullable AiIcon icon, @Nullable NetIcons other, float cx, float cy) {
        Ui6Input.State st = ui.input.widget(id, cx - 20.0F, cy - 20.0F, 40.0F, 40.0F, true);
        if (st.hovered() || st.focusVisible()) {
            ui.cursor(CursorTypes.POINTING_HAND);
            ui.canvas().circle(cx, cy, 20.0F, Ui6Color.withAlpha(AiLook.ink(), 0.07F));
        }

        if (icon != null) {
            icon.draw(ui.canvas(), cx - 10.0F, cy - 10.0F, 20.0F, AiLook.muted());
        } else if (other != null) {
            other.draw(ui.canvas(), cx - 10.0F, cy - 10.0F, 20.0F, AiLook.muted());
        }

        return st.clicked();
    }

    private void report(Ui6Context ui, float x, float y, float w) {
        AwaySummary a = this.away;
        JobReport last = this.report;
        AiKit.tile(ui, x, y, w, SMALL_H);
        AiKit.sect(ui, a != null ? AiWords.t("ai.away.title", "While you were away") : JelloText.t("jellohub.report", "Report"), x + 22.0F, y + 20.0F);
        if (this.link(ui, "report", JelloText.t("jellohub.see", "See it"), x + w - 22.0F, y + 20.0F)) {
            if (a != null) {
                AiReports.get().awaySeen(a);
                AiScreens.reports(null, a.jobs().getFirst().id());
            } else {
                AiScreens.reports(null, last != null ? last.id() : null);
            }

            return;
        }

        String icon = a != null ? AiReportWords.awayIcon(a) : last != null ? AiWords.jobIcon(last.record().spec()) : null;
        String title = a != null ? AiReportWords.awayTitle(a) : last != null ? AiWords.recordTitle(last.record()) : "";
        String sub = a != null ? AiReportWords.awaySub(a) : last != null ? AiWords.clock(last.record().durationMs()) + " · " + AiWords.ago(last.record().endedAtMs()) : "";
        AiKit.item(ui, icon, x + 24.0F, y + 66.0F, 46.0F);
        AiKit.textFit(ui, AiLook.ui(), title, x + 90.0F, y + 68.0F, 17.0F, AiLook.ink(), w - 112.0F);
        AiKit.textFit(ui, AiLook.ui(), sub, x + 90.0F, y + 92.0F, 14.0F, AiLook.muted(), w - 112.0F);
    }

    /** "All jobs ›", ending at {@code right}. */
    private boolean link(Ui6Context ui, Object id, String text, float right, float y) {
        float w = ui.textWidth(AiLook.ui(), text, 15.0F) + 20.0F;
        Ui6Input.State st = ui.input.widget(id, right - w - 6.0F, y - 9.0F, w + 12.0F, 28.0F, true);
        int ink = st.hovered() ? Ui6Color.darken(AiLook.accent(), 0.12F) : AiLook.accent();
        if (st.hovered()) {
            ui.cursor(CursorTypes.POINTING_HAND);
        }

        if (st.focusVisible()) {
            ui.canvas().roundRect(right - w - 6.0F, y - 9.0F, w + 12.0F, 28.0F, 8.0F, 0, 2.0F, AiLook.accent(0.5F));
        }

        ui.textMiddle(AiLook.ui(), text, right - w, y + 5.0F, 15.0F, ink);
        AiIcon.CHEVRON.draw(ui.canvas(), right - 15.0F, y - 2.5F, 15.0F, ink);
        return st.clicked();
    }
}
