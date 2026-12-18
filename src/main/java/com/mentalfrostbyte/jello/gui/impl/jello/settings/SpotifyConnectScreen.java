package com.mentalfrostbyte.jello.gui.impl.jello.settings;

import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.jello.gui.base.elements.impl.critical.Screen;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.gui.host.GLFW;
import com.mentalfrostbyte.jello.gui.host.InputMappings;
import com.mentalfrostbyte.jello.gui.host.SigmaScreenHost;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxIcons;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.music.MusicSources;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.music.SpotifySource;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.tour.EmptyState;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;
import com.mentalfrostbyte.jello.hud.ui6.HudLook;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.music.spotify.ClientIds;
import com.mentalfrostbyte.jello.music.spotify.SpotifyEndpoints;
import com.mentalfrostbyte.jello.music.spotify.SpotifyModels.Device;
import com.mentalfrostbyte.jello.music.spotify.SpotifyRemote;
import com.mentalfrostbyte.jello.music.spotify.SpotifyRemote.SignIn;
import com.mentalfrostbyte.jello.music.spotify.client.SpotifyHub;
import com.mentalfrostbyte.jello.music.spotify.client.SpotifyMarks;
import net.minecraft.client.Minecraft;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

import static com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender.alpha;

/**
 * "Connect Spotify", the sheet over Jello Settings › Music. Setup (board 01): the player makes their own free Spotify
 * app, fills in its settings (the redirect URI has a Copy button) and pastes its Client ID, checked as they type; then
 * "Continue in browser" opens Spotify's sign-in page. The sheet then follows the sign-in (board 03): waiting for the
 * browser, connected, couldn't connect (with the fix for each cause), and Premium needed. Its "Privacy" view says what
 * Jello asks Spotify for and where it keeps it, before the player signs in (Spotify Developer Terms V.12).
 *
 * <p>The sheet is laid out at 1080p and scaled down to fit smaller windows. The settings screen stays drawn behind it.
 */
public class SpotifyConnectScreen extends Screen {
    public enum View {SETUP, PROGRESS, PRIVACY}

    private static final float W = 800;
    private static final float SETUP_H = 860;
    private static final float STATE_H = 430;
    private static final float PRIVACY_H = 600;
    private static final int GREEN = 0xFF2FB065;
    private static final int RED = 0xFFE5484D;
    private static final int ORANGE = 0xFFF2A33A;
    private static final int FIELD = 0xFFF3F4F6;

    private final @Nullable CustomGuiScreen parent;
    private final SpotifyRemote remote;
    private View view;
    private View back = View.SETUP;
    private final StringBuilder id = new StringBuilder();
    private boolean selectAll;
    private long copiedAt;
    private int mouseX = -1;
    private int mouseY = -1;
    private final List<Hit> hits = new ArrayList<>();

    private record Hit(float x, float y, float w, float h, Runnable action) {
        boolean in(float mx, float my) {
            return mx >= this.x && mx < this.x + this.w && my >= this.y && my < this.y + this.h;
        }
    }

    public SpotifyConnectScreen(@Nullable CustomGuiScreen parent, View view) {
        super("Connect Spotify");
        this.setListening(false);
        this.parent = parent;
        this.remote = SpotifyHub.get();
        this.view = view;
        this.id.append(this.remote.clientId());
        if (view == View.PROGRESS && this.remote.signIn() == null) {
            this.view = View.SETUP;
        }
    }

    /** Opens the sheet over the screen showing now (Jello Settings), which comes back when the sheet closes. */
    public static void open(View view) {
        SigmaScreenHost host = SigmaScreenHost.current();
        CustomGuiScreen parent = host == null ? null : host.getRoot();
        if (parent instanceof SpotifyConnectScreen sheet) {
            parent = sheet.parent;
        }
        SigmaScreenHost.open(new SpotifyConnectScreen(parent, view));
    }

    private void close() {
        if (this.parent != null) {
            SigmaScreenHost.open(this.parent);
        } else {
            Minecraft.getInstance().gui.setScreen(null);
        }
    }

    // ---- geometry: the sheet at 1080p, scaled to fit ----

    private float sheetH() {
        return switch (this.view) {
            case SETUP -> SETUP_H;
            case PRIVACY -> PRIVACY_H;
            case PROGRESS -> STATE_H;
        };
    }

    private float scale() {
        return Math.min(1.0F, Math.min((this.widthA - 40) / W, (this.heightA - 40) / this.sheetH()));
    }

    private float sx() {
        return (this.widthA - W) / 2.0F;
    }

    private float sy() {
        return (this.heightA - this.sheetH()) / 2.0F;
    }

    /** Mouse in sheet coordinates (the sheet is drawn scaled about the window's centre). */
    private float mx() {
        return this.widthA / 2.0F + (this.mouseX - this.widthA / 2.0F) / this.scale();
    }

    private float my() {
        return this.heightA / 2.0F + (this.mouseY - this.heightA / 2.0F) / this.scale();
    }

    private boolean over(float x, float y, float w, float h) {
        float mx = this.mx(), my = this.my();
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    // ---- input ----

    @Override
    public void updatePanelDimensions(int mouseX, int mouseY) {
        super.updatePanelDimensions(mouseX, mouseY);
        this.mouseX = mouseX;
        this.mouseY = mouseY;
    }

    @Override
    public boolean onClick(int mouseX, int mouseY, int button) {
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        if (button != 0) {
            return true;
        }
        float mx = this.mx(), my = this.my();
        for (Hit hit : List.copyOf(this.hits)) {
            if (hit.in(mx, my)) {
                UxRender.sound("click");
                hit.action().run();
                return true;
            }
        }
        if (mx < this.sx() || mx > this.sx() + W || my < this.sy() || my > this.sy() + this.sheetH()) {
            this.dismiss();
        }
        return true;
    }

    /** Esc or a click outside: leaves the sign-in running if it is waiting (the Music page shows it). */
    private void dismiss() {
        if (this.view == View.PRIVACY && this.back != View.PRIVACY && this.parentWasSheet) {
            this.view = this.back;
            return;
        }
        this.close();
    }

    private boolean parentWasSheet;

    @Override
    public void keyPressed(int key) {
        if (key == 256) {
            this.dismiss();
            return;
        }
        if (this.view != View.SETUP) {
            return;
        }
        boolean ctrl = ctrlDown();
        if (ctrl && key == 86) {
            String clip = Minecraft.getInstance().keyboardHandler.getClipboard();
            this.replaceIfSelected();
            this.id.append(clip == null ? "" : clip.strip());
            this.trim();
        } else if (ctrl && key == 65) {
            this.selectAll = this.id.length() > 0;
        } else if (key == 259) {
            if (this.selectAll || ctrl) {
                this.id.setLength(0);
                this.selectAll = false;
            } else if (this.id.length() > 0) {
                this.id.setLength(this.id.length() - 1);
            }
        } else if (key == 257 || key == 335) {
            this.continueInBrowser();
        }
    }

    @Override
    public void charTyped(char typed) {
        if (this.view != View.SETUP || typed < 32 || typed == 127) {
            return;
        }
        this.replaceIfSelected();
        this.id.append(typed);
        this.trim();
    }

    private void replaceIfSelected() {
        if (this.selectAll) {
            this.id.setLength(0);
            this.selectAll = false;
        }
    }

    private void trim() {
        if (this.id.length() > 120) {
            this.id.setLength(120);
        }
    }

    private static boolean ctrlDown() {
        long handle = Minecraft.getInstance().getWindow().handle();
        return InputMappings.isKeyDown(handle, GLFW.GLFW_KEY_LEFT_CONTROL) || InputMappings.isKeyDown(handle, GLFW.GLFW_KEY_RIGHT_CONTROL)
                || InputMappings.isKeyDown(handle, GLFW.GLFW_KEY_LEFT_SUPER);
    }

    private void continueInBrowser() {
        if (ClientIds.check(this.id.toString()) != ClientIds.Check.OK) {
            return;
        }
        this.remote.beginSignIn(this.id.toString());
        this.view = View.PROGRESS;
    }

    private void showPrivacy() {
        this.back = this.view;
        this.parentWasSheet = true;
        this.view = View.PRIVACY;
    }

    // ---- drawing ----

    @Override
    public void draw(float partialTicks) {
        if (this.parent != null) {
            this.parent.draw(partialTicks);
        }
        UxRender.rect(0, 0, this.widthA, this.heightA, alpha(0xFF0B0F1A, 0.45F));
        this.hits.clear();
        float s = this.scale();
        GL11.glPushMatrix();
        GL11.glTranslatef(this.widthA / 2.0F, this.heightA / 2.0F, 0);
        GL11.glScalef(s, s, 1);
        GL11.glTranslatef(-this.widthA / 2.0F, -this.heightA / 2.0F, 0);
        float x = this.sx(), y = this.sy(), h = this.sheetH();
        UxRender.shadow(x, y, W, h, 18, 40, 12, 0.3F);
        UxRender.round(x, y, W, h, 18, 0xFFFFFFFF);
        switch (this.view) {
            case SETUP -> this.drawSetup(x, y);
            case PRIVACY -> this.drawPrivacy(x, y);
            case PROGRESS -> this.drawProgress(x, y);
        }
        GL11.glPopMatrix();
        super.draw(partialTicks);
    }

    private void drawSetup(float x, float y) {
        this.logo(x + 40, y + 36);
        this.closeButton(x + W - 45, y + 47);
        UxRender.text(UxRender.MEDIUM40, x + 40, y + 86, JelloText.t("spotify.connect.title", "Connect Spotify"), alpha(UxRender.TEXT, 0.92F));
        float ty = this.paragraph(x + 40, y + 146, W - 80, JelloText.t("spotify.connect.intro",
                "Jello becomes a remote for the Spotify app you already use, on this PC, your phone or a speaker. The music keeps playing in Spotify; Jello shows it and controls it."),
                UxRender.LIGHT18, 0.6F);

        // 1 · the app
        float s1 = Math.max(ty + 40, y + 240);
        this.step(x + 56, s1, "1", JelloText.t("spotify.connect.step1", "Make your own Spotify app"));
        float b1 = this.paragraph(x + 88, s1 + 30, W - 128, JelloText.t("spotify.connect.step1.detail",
                "Spotify lets a personal app reach only its owner and five other people, so every player makes their own. It is free and takes about two minutes. Spotify asks for Premium."),
                UxRender.LIGHT18, 0.6F);
        this.linkOut(x + 88, b1 + 16, JelloText.t("spotify.connect.dashboard", "Open the Spotify developer dashboard"),
                () -> SpotifyHub.open(SpotifyEndpoints.DASHBOARD));

        // 2 · its settings
        float s2 = b1 + 72;
        this.step(x + 56, s2, "2", JelloText.t("spotify.connect.step2", "Fill in these settings"));
        float rx = x + 88, vx = x + 230;
        float r1 = s2 + 38;
        UxRender.text(UxRender.LIGHT18, rx, r1, JelloText.t("spotify.connect.appName", "App name"), alpha(UxRender.TEXT, 0.55F));
        String example = JelloText.t("spotify.connect.appName.value", "anything, e.g. “My Jello player”");
        UxRender.text(UxRender.LIGHT18, vx, r1, example, alpha(UxRender.TEXT, 0.85F));
        UxRender.text(UxRender.LIGHT18, vx + UxRender.width(UxRender.LIGHT18, example + " "), r1,
                JelloText.t("spotify.connect.appName.rule", "(not starting with “Spot”)"), alpha(UxRender.TEXT, 0.4F));
        float r2 = r1 + 44;
        UxRender.text(UxRender.LIGHT18, rx, r2, JelloText.t("spotify.connect.redirect", "Redirect URI"), alpha(UxRender.TEXT, 0.55F));
        this.uriChip(vx, r2 - 7, SpotifyEndpoints.REDIRECT_URI);
        float r3 = r2 + 44;
        UxRender.text(UxRender.LIGHT18, rx, r3, "API", alpha(UxRender.TEXT, 0.55F));
        UxRender.text(UxRender.LIGHT18, vx, r3, "Web API", alpha(UxRender.TEXT, 0.85F));

        // 3 · the Client ID
        float s3 = r3 + 70;
        this.step(x + 56, s3, "3", JelloText.t("spotify.connect.step3", "Paste the Client ID"));
        float fx = x + 88, fy = s3 + 24, fw = W - 140, fh = 48;
        ClientIds.Check check = ClientIds.check(this.id.toString());
        int border = check == ClientIds.Check.WRONG ? RED : UxRender.ACCENT;
        UxRender.round(fx, fy, fw, fh, 8, FIELD);
        UxRender.roundStroke(fx, fy, fw, fh, 8, 1.5F, alpha(border, 0.9F));
        String verdict = switch (check) {
            case OK -> JelloText.t("spotify.connect.looksRight", "Looks right");
            case WRONG -> JelloText.t("spotify.connect.looksWrong", "Should be 32 letters and digits");
            case EMPTY -> "";
        };
        int vColor = check == ClientIds.Check.OK ? GREEN : RED;
        float vw = verdict.isEmpty() ? 0 : UxRender.width(UxRender.LIGHT14, verdict);
        if (!verdict.isEmpty()) {
            float vx2 = fx + fw - 16 - vw;
            UxRender.text(UxRender.LIGHT14, vx2, fy + (fh - UxRender.height(UxRender.LIGHT14)) / 2, verdict, vColor);
            if (check == ClientIds.Check.OK) {
                UxIcons.CHECK.draw(vx2 - 12, fy + fh / 2, 11, vColor);
            }
        }
        String text = this.id.toString();
        float textY = fy + (fh - UxRender.height(UxRender.LIGHT18)) / 2;
        int maxText = (int) (fw - 40 - vw - 30);
        if (text.isEmpty()) {
            UxRender.text(UxRender.LIGHT18, fx + 16, textY, JelloText.t("spotify.connect.placeholder", "Client ID"), alpha(UxRender.TEXT, 0.3F));
        } else {
            String shown = text;
            while (shown.length() > 1 && UxRender.width(UxRender.LIGHT18, shown) > maxText) {
                shown = shown.substring(1);
            }
            if (this.selectAll) {
                UxRender.round(fx + 14, textY - 2, UxRender.width(UxRender.LIGHT18, shown) + 4, UxRender.height(UxRender.LIGHT18) + 4, 3,
                        alpha(UxRender.ACCENT, 0.2F));
            }
            UxRender.text(UxRender.LIGHT18, fx + 16, textY, shown, alpha(UxRender.TEXT, 0.9F));
            text = shown;
        }
        if (System.currentTimeMillis() / 530 % 2 == 0) {
            float cx = fx + 16 + (this.id.isEmpty() ? 0 : UxRender.width(UxRender.LIGHT18, text)) + 1;
            UxRender.rect(cx, textY, 1.5F, UxRender.height(UxRender.LIGHT18), alpha(UxRender.TEXT, 0.8F));
        }
        UxRender.text(UxRender.LIGHT14, fx, fy + fh + 14, JelloText.t("spotify.connect.clientId.hint",
                "From your app's page in the dashboard. Not a password; never paste the Client secret here."), alpha(UxRender.TEXT, 0.45F));

        // footer: what Jello asks for, Cancel, Continue
        float footY = y + SETUP_H - 96;
        UxRender.hairline(x, footY, W, alpha(UxRender.TEXT, 0.08F));
        boolean ok = check == ClientIds.Check.OK;
        float bh = 40, by = footY + 28;
        String go = JelloText.t("spotify.connect.continue", "Continue in browser");
        float gw = UxRender.width(UxRender.MEDIUM20, go) + 60;
        float gx = x + W - 40 - gw;
        this.button(gx, by, gw, bh, go, true, ok, true, this::continueInBrowser);
        String cancel = JelloText.t("spotify.connect.cancel", "Cancel");
        float cw = UxRender.width(UxRender.LIGHT18, cancel) + 40;
        this.button(gx - 12 - cw, by, cw, bh, cancel, false, true, false, this::close);
        String asks = JelloText.t("spotify.connect.asks",
                "Jello asks to see what is playing, your devices, playlists and Liked Songs, and to control playback.");
        float noteW = gx - 12 - cw - 20 - (x + 40);
        List<String> lines = EmptyState.wrap(asks, (int) noteW);
        float ly = footY + 26;
        for (int i = 0; i < lines.size(); i++) {
            UxRender.text(UxRender.LIGHT14, x + 40, ly, lines.get(i), alpha(UxRender.TEXT, 0.55F));
            if (i == lines.size() - 1) {
                float px = x + 40 + UxRender.width(UxRender.LIGHT14, lines.get(i) + " ");
                this.textLink(px, ly, JelloText.t("settings.music.privacy", "Privacy"), UxRender.LIGHT14, this::showPrivacy);
            }
            ly += UxRender.height(UxRender.LIGHT14) + 4;
        }
    }

    private void drawProgress(float x, float y) {
        SignIn s = this.remote.signIn();
        if (s == null) {
            this.view = View.SETUP;
            return;
        }
        SignIn.Step step = s.step();
        float ix = x + 36, iy = y + 36;
        if (step != SignIn.Step.WAITING) {
            this.logo(x + W - 136, y + 30);
        }
        String title;
        String body;
        switch (step) {
            case WAITING -> {
                GuiUx.spinner(ix, iy, 52, (int) (System.currentTimeMillis() / 80 % 12), UxRender.ACCENT);
                title = JelloText.t("spotify.waiting", "Finish in your browser");
                body = JelloText.t("spotify.waiting.detail",
                        "Jello opened Spotify's sign-in page. Agree there, then come back to the game: this window moves on by itself.");
            }
            case CONNECTED -> {
                UxRender.circle(ix + 26, iy + 26, 26, GREEN);
                UxIcons.CHECK.draw(ix + 26, iy + 26, 26, 0xFFFFFFFF);
                title = JelloText.t("spotify.connected", "Spotify is connected");
                String who = this.remote.account().isEmpty() ? "" : JelloText.t("spotify.connected.as", "Connected as {0}. ", this.remote.account());
                body = who + JelloText.t("spotify.connected.detail", "Play something in Spotify and it shows up in the HUD and in Now Playing.");
            }
            case PREMIUM -> {
                UxRender.polyline(new float[]{ix + 26, iy + 4, ix + 50, iy + 48, ix + 2, iy + 48, ix + 26, iy + 4}, 3.5F, ORANGE);
                UxRender.rect(ix + 24.5F, iy + 20, 3, 15, ORANGE);
                UxRender.circle(ix + 26, iy + 41, 2, ORANGE);
                title = JelloText.t("spotify.premium", "Playback control needs Premium");
                body = JelloText.t("spotify.premium.detail",
                        "Spotify answered “Premium required”: it lets apps play, pause and skip only for Premium accounts.");
            }
            default -> {
                UxRender.roundStroke(ix, iy, 52, 52, 26, 3.5F, RED);
                UxRender.rect(ix + 24.5F, iy + 13, 3, 19, RED);
                UxRender.circle(ix + 26, iy + 39, 2.2F, RED);
                title = JelloText.t("spotify.failed", "Couldn't connect");
                body = failureText(s.failure());
            }
        }
        UxRender.text(UxRender.MEDIUM25, x + 36, y + 112, title, alpha(UxRender.TEXT, 0.92F));
        float by = this.paragraph(x + 36, y + 158, W - 72, body, UxRender.LIGHT18, 0.6F);
        float bottom = y + STATE_H - 70;
        switch (step) {
            case WAITING -> {
                long left = s.secondsLeft();
                String wait = JelloText.t("spotify.waiting.answer", "Waiting for Spotify's answer on 127.0.0.1 · gives up in {0}",
                        left / 60 + ":" + (left % 60 < 10 ? "0" : "") + left % 60);
                UxIcons.CLOCK.draw(x + 43, by + 34 + UxRender.height(UxRender.LIGHT14) / 2.0F, 12, alpha(UxRender.TEXT, 0.4F));
                UxRender.text(UxRender.LIGHT14, x + 56, by + 34, wait, alpha(UxRender.TEXT, 0.45F));
                String again = JelloText.t("spotify.waiting.again", "Open the page again");
                float aw = UxRender.width(UxRender.LIGHT18, again) + 40;
                float ax = x + W - 36 - aw;
                this.button(ax, bottom, aw, 40, again, false, true, false, s::reopen);
                String cancel = JelloText.t("spotify.connect.cancel", "Cancel");
                float cw = UxRender.width(UxRender.LIGHT18, cancel);
                this.textLink(ax - 32 - cw, bottom + (40 - UxRender.height(UxRender.LIGHT18)) / 2, cancel, UxRender.LIGHT18, () -> {
                    s.cancel();
                    this.view = View.SETUP;
                });
            }
            case CONNECTED -> {
                this.devicesLine(x + 36, by + 46);
                boolean already = MusicSources.spotifyActive();
                String done = JelloText.t("spotify.done", "Done");
                if (already) {
                    float dw = UxRender.width(UxRender.MEDIUM20, done) + 48;
                    this.button(x + W - 36 - dw, bottom, dw, 40, done, true, true, false, this::close);
                } else {
                    String sw = JelloText.t("spotify.switch", "Switch the player to Spotify");
                    float swW = UxRender.width(UxRender.MEDIUM20, sw) + 44;
                    float swX = x + W - 36 - swW;
                    this.button(swX, bottom, swW, 40, sw, true, true, false, () -> {
                        MusicSources.use(MusicSources.SPOTIFY);
                        this.close();
                    });
                    float dw = UxRender.width(UxRender.LIGHT18, done) + 40;
                    this.button(swX - 12 - dw, bottom, dw, 40, done, false, true, false, this::close);
                }
            }
            case PREMIUM -> {
                UxIcons.CHECK.draw(x + 42, by + 50 + UxRender.height(UxRender.LIGHT14) / 2.0F, 11, GREEN);
                UxRender.text(UxRender.LIGHT14, x + 56, by + 50, JelloText.t("spotify.premium.still",
                        "Still works: the song, artist and album art in the HUD and Now Playing, your playlists and Liked Songs."), alpha(UxRender.TEXT, 0.55F));
                String view = JelloText.t("spotify.premium.viewOnly", "Show what's playing only");
                float vw = UxRender.width(UxRender.MEDIUM20, view) + 44;
                float vx = x + W - 36 - vw;
                this.button(vx, bottom, vw, 40, view, true, true, false, () -> {
                    this.remote.acceptViewOnly();
                    this.close();
                });
                String disconnect = JelloText.t("settings.music.disconnect", "Disconnect");
                float dw = UxRender.width(UxRender.LIGHT18, disconnect) + 40;
                this.button(vx - 12 - dw, bottom, dw, 40, disconnect, false, true, false, () -> {
                    this.remote.disconnect();
                    this.close();
                });
            }
            default -> {
                float fy = by + 22;
                if (s.failure() == SignIn.Failure.REDIRECT || s.failure() == SignIn.Failure.TIMEOUT) {
                    this.uriChip(x + 36, fy, s.redirectUri());
                    fy += 50;
                }
                if (!s.said().isEmpty()) {
                    UxRender.text(UxRender.LIGHT14, x + 36, fy, JelloText.t("spotify.failed.said", "Spotify said: {0}", s.said()), alpha(UxRender.TEXT, 0.4F));
                }
                String retry = JelloText.t("spotify.failed.retry", "Try again");
                float rw = UxRender.width(UxRender.MEDIUM20, retry) + 44;
                float rx = x + W - 36 - rw;
                this.button(rx, bottom, rw, 40, retry, true, true, false, () -> this.remote.beginSignIn(this.remote.clientId()));
                String change = JelloText.t("spotify.failed.change", "Change Client ID");
                float cw = UxRender.width(UxRender.LIGHT18, change) + 40;
                this.button(rx - 12 - cw, bottom, cw, 40, change, false, true, false, () -> this.view = View.SETUP);
            }
        }
    }

    /** What went wrong, and what to do about it. */
    private static String failureText(SignIn.@Nullable Failure failure) {
        if (failure == null) {
            failure = SignIn.Failure.OTHER;
        }
        return switch (failure) {
            case REDIRECT -> JelloText.t("spotify.failed.redirect",
                    "The redirect URI in your Spotify app doesn't match. In the dashboard, open your app's settings and add this address exactly:");
            case TIMEOUT -> JelloText.t("spotify.failed.timeout",
                    "Spotify didn't answer in five minutes. If Spotify's page said the redirect URI isn't valid, add this address to your app's settings exactly:");
            case DENIED -> JelloText.t("spotify.failed.denied", "You pressed Cancel on Spotify's page. Try again when you're ready.");
            case CLIENT -> JelloText.t("spotify.failed.client", "Spotify doesn't know this Client ID. Copy it again from your app's page in the dashboard.");
            case NOT_ON_LIST -> JelloText.t("spotify.failed.notOnList",
                    "Spotify says this account can't use the app yet. In the dashboard, open your app's User Management and add your Spotify account's email.");
            case OFFLINE -> JelloText.t("spotify.failed.offline", "Jello couldn't reach Spotify. Check your connection, then try again.");
            case OTHER -> JelloText.t("spotify.failed.other", "Something went wrong while signing in. Try again.");
        };
    }

    /** The devices Spotify listed right after sign-in: "This PC  Phone  2 devices found". */
    private void devicesLine(float x, float y) {
        List<Device> devices = this.remote.devices();
        float dx = x;
        int ink = alpha(UxRender.TEXT, 0.75F);
        for (int i = 0; i < Math.min(3, devices.size()); i++) {
            Device d = devices.get(i);
            String label = SpotifySource.deviceLabel(d);
            UxRender.roundStroke(dx, y + 3, d.computer() ? 16 : 9, d.computer() ? 11 : 15, 2, 1.3F, ink);
            dx += 26;
            UxRender.text(UxRender.LIGHT18, dx, y, label, ink);
            dx += UxRender.width(UxRender.LIGHT18, label) + 20;
        }
        String found = devices.isEmpty() ? JelloText.t("spotify.connected.noDevices", "No devices yet: open Spotify on one")
                : devices.size() == 1 ? JelloText.t("spotify.connected.oneDevice", "1 device found")
                : JelloText.t("spotify.connected.devices", "{0} devices found", devices.size());
        UxRender.text(UxRender.LIGHT18, dx, y, found, alpha(UxRender.TEXT, 0.4F));
    }

    private void drawPrivacy(float x, float y) {
        this.logo(x + 40, y + 36);
        this.closeButton(x + W - 45, y + 47);
        UxRender.text(UxRender.MEDIUM40, x + 40, y + 86, JelloText.t("settings.music.privacy", "Privacy"), alpha(UxRender.TEXT, 0.92F));
        String vault = this.remote.vault().persistent() ? this.remote.vault().displayName() : JelloText.t("spotify.privacy.memory", "memory only");
        String[] paragraphs = {
                JelloText.t("spotify.privacy.1",
                        "Jello's Spotify connection runs on your PC. Jello has no server for it: it talks to Spotify directly, through your own Spotify app."),
                JelloText.t("spotify.privacy.2",
                        "Jello asks Spotify for what is playing, your devices and queue, your playlists, Liked Songs and recently played songs, and the searches you type. It uses them only to show them in Jello and to control playback when you ask."),
                JelloText.t("spotify.privacy.3",
                        "Your sign-in is kept in {0}; your Client ID and these settings are kept in Jello's folder. Song names and album art stay in memory and are gone when Jello closes. Nothing goes to Jello's makers or anyone else.",
                        vault),
                JelloText.t("spotify.privacy.4",
                        "Disconnect deletes the sign-in and everything Jello read from Spotify at once. You can also take Jello's access away on Spotify's site.")};
        float py = y + 150;
        for (String p : paragraphs) {
            py = this.paragraph(x + 40, py, W - 80, p, UxRender.LIGHT18, 0.65F) + 16;
        }
        this.linkOut(x + 40, py + 4, JelloText.t("spotify.privacy.manage", "Manage apps on Spotify"), () -> SpotifyHub.open(SpotifyEndpoints.MANAGE_APPS));
        String label = this.parentWasSheet ? JelloText.t("spotify.privacy.back", "Back") : JelloText.t("spotify.privacy.close", "Close");
        float bw = UxRender.width(UxRender.MEDIUM20, label) + 48;
        this.button(x + W - 40 - bw, y + PRIVACY_H - 70, bw, 40, label, true, true, false, this::dismiss);
    }

    // ---- pieces ----

    /** Spotify's logo (a placeholder box until the official files are in place). */
    private void logo(float x, float y) {
        HudUx.frame(() -> SpotifyMarks.logo(HudUx.canvas(), HudLook.text(), x, y, 28, 1.0F, false));
    }

    private void closeButton(float cx, float cy) {
        boolean over = this.over(cx - 16, cy - 16, 32, 32);
        UxIcons.CROSS.draw(cx, cy, 14, alpha(UxRender.TEXT, over ? 0.8F : 0.5F));
        this.hits.add(new Hit(cx - 16, cy - 16, 32, 32, this::close));
    }

    private void step(float cx, float y, String n, String title) {
        UxRender.circle(cx, y + 12, 16, alpha(UxRender.ACCENT, 0.12F));
        UxRender.textCentered(UxRender.LIGHT18, cx, y + 12 - UxRender.height(UxRender.LIGHT18) / 2.0F, n, UxRender.ACCENT);
        UxRender.text(UxRender.MEDIUM20, cx + 32, y, title, alpha(UxRender.TEXT, 0.9F));
    }

    /** Wrapped text from (x, y); returns the y under it. */
    private float paragraph(float x, float y, float width, String text, UxRender.Font font, float a) {
        float lineH = UxRender.height(font) + 6;
        for (String line : wrap(font, text, width)) {
            UxRender.text(font, x, y, line, alpha(UxRender.TEXT, a));
            y += lineH;
        }
        return y;
    }

    private static List<String> wrap(UxRender.Font font, String text, float width) {
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : com.mentalfrostbyte.jello.i18n.LineBreaks.words(text)) {
            String next = com.mentalfrostbyte.jello.i18n.LineBreaks.join(line, word);
            if (UxRender.width(font, next) > width && !line.isEmpty()) {
                lines.add(line.toString());
                line = new StringBuilder(word);
            } else {
                line = new StringBuilder(next);
            }
        }
        if (!line.isEmpty()) {
            lines.add(line.toString());
        }
        return lines;
    }

    /** The redirect URI in a grey chip, and "Copy" (then "Copied"). */
    private void uriChip(float x, float y, String uri) {
        float w = UxRender.width(UxRender.LIGHT14, uri) + 24;
        UxRender.round(x, y, w, 32, 6, FIELD);
        UxRender.text(UxRender.LIGHT14, x + 12, y + (32 - UxRender.height(UxRender.LIGHT14)) / 2, uri, alpha(UxRender.TEXT, 0.85F));
        boolean copied = System.currentTimeMillis() - this.copiedAt < 1500;
        String label = copied ? JelloText.t("spotify.copied", "Copied") : JelloText.t("spotify.copy", "Copy");
        float lx = x + w + 30;
        UxIcons.COPY.draw(lx - 12, y + 16, 12, UxRender.ACCENT);
        this.textLink(lx, y + (32 - UxRender.height(UxRender.LIGHT18)) / 2, label, UxRender.LIGHT18, () -> {
            SpotifyHub.copy(uri);
            this.copiedAt = System.currentTimeMillis();
        });
    }

    private void textLink(float x, float y, String text, UxRender.Font font, Runnable action) {
        float w = UxRender.width(font, text), h = UxRender.height(font);
        boolean over = this.over(x, y - 4, w, h + 8);
        UxRender.text(font, x, y, text, over ? UxRender.mix(UxRender.ACCENT, 0xFF000000, 0.15F) : UxRender.ACCENT);
        this.hits.add(new Hit(x, y - 4, w, h + 8, action));
    }

    /** An accent link with the "opens outside" arrow after it. */
    private void linkOut(float x, float y, String text, Runnable action) {
        this.textLink(x, y, text, UxRender.LIGHT18, action);
        float ex = x + UxRender.width(UxRender.LIGHT18, text) + 14, ey = y + UxRender.height(UxRender.LIGHT18) / 2.0F;
        externalArrow(ex, ey, UxRender.ACCENT);
    }

    private static void externalArrow(float ex, float ey, int ink) {
        UxRender.roundStroke(ex - 5, ey - 4, 9, 9, 1.5F, 1.3F, ink);
        UxRender.line(ex, ey, ex + 6, ey - 6, 1.4F, ink, true);
        UxRender.polyline(new float[]{ex + 2, ey - 6, ex + 6, ey - 6, ex + 6, ey - 2}, 1.4F, ink);
    }

    /** A pill button: accent (primary) or grey; dimmed and inert when not {@code enabled}. */
    private void button(float x, float y, float w, float h, String label, boolean primary, boolean enabled, boolean external, Runnable action) {
        boolean over = enabled && this.over(x, y, w, h);
        int fill = primary ? UxRender.ACCENT : 0xFFEFF0F3;
        if (over) {
            fill = UxRender.mix(fill, 0xFF000000, 0.07F);
        }
        UxRender.round(x, y, w, h, h / 2, alpha(fill, enabled ? 1 : 0.45F));
        UxRender.Font font = primary ? UxRender.MEDIUM20 : UxRender.LIGHT18;
        int ink = primary ? 0xFFFFFFFF : alpha(UxRender.TEXT, 0.9F);
        float tw = UxRender.width(font, label);
        float tx = x + (w - tw - (external ? 18 : 0)) / 2;
        UxRender.text(font, tx, y + (h - UxRender.height(font)) / 2, label, ink);
        if (external) {
            externalArrow(tx + tw + 14, y + h / 2 + 1, ink);
        }
        if (enabled) {
            this.hits.add(new Hit(x, y, w, h, action));
        }
    }

    @Override
    public int getFPS() {
        return 60;
    }
}
