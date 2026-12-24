package com.mentalfrostbyte.jello.gui.impl.jello.screenshots;

import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiLook;
import com.mentalfrostbyte.jello.gui.impl.jello.hub.HubContent;
import com.mentalfrostbyte.jello.gui.impl.jello.hub.HubPage;
import com.mentalfrostbyte.jello.gui.impl.jello.hub.JelloHub;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.jello.i18n.JelloNumbers;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.jello.gui.base.elements.impl.critical.Screen;
import com.mentalfrostbyte.jello.gui.host.GLFW;
import com.mentalfrostbyte.jello.gui.host.InputMappings;
import com.mentalfrostbyte.jello.gui.host.SigmaClock;
import com.mentalfrostbyte.jello.gui.host.SigmaScreenHost;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.Spring;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxIcons;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxScreens;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.tour.EmptyState;
import com.mentalfrostbyte.jello.screenshots.ShotActions;
import com.mentalfrostbyte.jello.screenshots.ShotLibrary;
import com.mentalfrostbyte.jello.screenshots.Screenshots;
import com.mentalfrostbyte.jello.screenshots.Thumbnails;
import com.mentalfrostbyte.jello.screenshots.Uploader;
import net.minecraft.client.Minecraft;
import org.jspecify.annotations.Nullable;
import org.newdawn.slick.opengl.Texture;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;

import static com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender.alpha;

/**
 * The Screenshots manager: every shot in the screenshots folder in a 4-column grid grouped by day (Today, Yesterday,
 * then dates), filtered by All / Uploaded / Favourites, with a side panel for the picked shot (preview, details,
 * Copy image, Upload, Show in folder, Delete, favourite) or for several (Ctrl-click, Shift-click, Ctrl+A).
 * Thumbnails load lazily, only for rows on screen. Delete moves to the Recycle Bin / Trash, never deletes outright.
 * Keys: Esc closes, arrows move, Ctrl+A picks all, Ctrl+C copies the image, Delete deletes (press twice).
 */
public class ScreenshotsScreen extends Screen implements HubContent {
    private static final int INK = 0xFF1D1D1F;
    private static final int GREY = 0xFF6B6B72;
    private static final int BLUE = 0xFF3D99F6;
    private static final int SIDE = 0xFFF4F5F7;
    private static final int RED = 0xFFC0392B;
    private static final int PAPER = 0xFFFFFFFF;
    private static final int PLACEHOLDER = 0xFFE8EAED;
    private static final int GOLD = 0xFFF5B301;
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT);

    public enum Filter {
        ALL, UPLOADED, FAVOURITES;

        String label() {
            return switch (this) {
                case ALL -> JelloText.t("screenshots.filter.all", "All");
                case UPLOADED -> JelloText.t("screenshots.filter.uploaded", "Uploaded");
                case FAVOURITES -> JelloText.t("screenshots.filter.favourites", "Favourites");
            };
        }
    }

    // State survives a window resize (the host rebuilds the screen) and reopening.
    private static Filter filter = Filter.ALL;
    private static final Set<String> selected = new LinkedHashSet<>();
    private static @Nullable String anchor;
    private static float scroll;
    private static net.minecraft.client.gui.screens.@Nullable Screen returnTo;
    /** "Uploaded · link copied" shows for this shot until {@link #justUploadedUntil}. */
    private static @Nullable String justUploaded;
    private static long justUploadedUntil;
    /** The first upload ever: these shots wait for the one-time confirmation dialog. */
    private static @Nullable List<String> confirming;
    private static final String HOST_LINK = "https://0x0.st";

    private final Spring open = new Spring(0, Spring.DEFAULT_OMEGA);
    private final Spring scrollSpring = new Spring(0, Spring.FAST_OMEGA);
    private final Map<String, float[]> buttons = new LinkedHashMap<>();
    private final List<Placed> placed = new ArrayList<>();
    private List<ShotLibrary.Shot> visible = List.of();
    private long listedAt;
    private int mouseX = -1;
    private int mouseY = -1;
    private boolean closed;
    private String flash = "";
    private int flashColor = INK;
    private long flashUntil;
    /** Delete was pressed once; a second press within 3 s confirms. */
    private long confirmDeleteUntil;
    private float contentHeight;

    private record Placed(ShotLibrary.Shot shot, float x, float y, float w, float h) {
    }

    private record Group(String label, List<ShotLibrary.Shot> shots) {
    }

    public ScreenshotsScreen() {
        super(Screenshots.SCREEN);
        this.setListening(false);
        if (this.inHub()) {
            this.open.snap(1);
        } else {
            UxRender.blur();
            this.open.target(1);
        }
        this.scrollSpring.snap(scroll);
        this.relist();
    }

    /** Opens the manager, with {@code name} picked when given; Esc goes back to the screen it was opened from. */
    public static void openOn(@Nullable String name) {
        Minecraft mc = Minecraft.getInstance();
        net.minecraft.client.gui.screens.Screen current = mc.gui.screen();
        returnTo = current instanceof SigmaScreenHost || current instanceof ScreenshotsHolder ? null : current;
        if (name != null) {
            selected.clear();
            selected.add(name);
            anchor = name;
            filter = Filter.ALL;
            scroll = 0;
        }
        if (!UxScreens.openByName(Screenshots.SCREEN)) {
            UxScreens.open(ScreenshotsScreen::new);
        }
    }

    /** Shows the one-time "uploads go to …" confirmation for {@code names} (the first upload ever). */
    public static void askToUpload(List<String> names) {
        confirming = new ArrayList<>(names);
    }

    private static String hostLine() {
        return JelloText.t("screenshots.hostLine", "Uploads go to {0} only when you press Upload. Remove takes the image down again.", Uploader.host().displayName());
    }

    // ---- data ----

    private void relist() {
        ShotLibrary.refresh();
        List<ShotLibrary.Shot> out = new ArrayList<>();
        for (ShotLibrary.Shot shot : ShotLibrary.shots()) {
            boolean keep = switch (filter) {
                case ALL -> true;
                case UPLOADED -> ShotLibrary.upload(shot.name()) != null;
                case FAVOURITES -> ShotLibrary.favourite(shot.name());
            };
            if (keep) {
                out.add(shot);
            }
        }
        this.visible = out;
        Set<String> names = new LinkedHashSet<>();
        for (ShotLibrary.Shot shot : ShotLibrary.shots()) {
            names.add(shot.name());
        }
        selected.retainAll(names);
        this.listedAt = SigmaClock.millis();
    }

    private List<Group> groups() {
        List<Group> groups = new ArrayList<>();
        LocalDate today = LocalDate.now();
        Group current = null;
        LocalDate currentDay = null;
        for (ShotLibrary.Shot shot : this.visible) {
            LocalDate day = shot.day();
            if (!day.equals(currentDay)) {
                currentDay = day;
                current = new Group(dayLabel(day, today), new ArrayList<>());
                groups.add(current);
            }
            current.shots().add(shot);
        }
        return groups;
    }

    static String dayLabel(LocalDate day, LocalDate today) {
        if (day.equals(today)) {
            return JelloText.t("screenshots.day.today", "Today");
        }
        if (day.equals(today.minusDays(1))) {
            return JelloText.t("screenshots.day.yesterday", "Yesterday");
        }
        return day.getYear() == today.getYear() ? JelloNumbers.weekdayDate(day) : JelloNumbers.longDate(day);
    }

    private List<ShotLibrary.Shot> selectedShots() {
        List<ShotLibrary.Shot> out = new ArrayList<>();
        for (ShotLibrary.Shot shot : ShotLibrary.shots()) {
            if (selected.contains(shot.name())) {
                out.add(shot);
            }
        }
        return out;
    }

    // ---- the Jello Hub ----

    @Override
    public boolean hubZooms() {
        return true;
    }

    @Override
    public HubPage hubPage() {
        return HubPage.SCREENSHOTS;
    }

    @Override
    public boolean hubModal() {
        return confirming != null;
    }

    private boolean inHub() {
        return JelloHub.shown(this);
    }

    // ---- geometry ----

    private boolean small() {
        return this.widthA < 1100 || this.heightA < 620;
    }

    private float margin() {
        return clamp(Math.round(this.widthA * 0.0625F), 24, 160);
    }

    private UxRender.Font titleFont() {
        return this.heightA >= 640 ? UxRender.MEDIUM40 : UxRender.MEDIUM25;
    }

    private UxRender.Font subFont() {
        return this.heightA >= 640 ? UxRender.LIGHT18 : UxRender.LIGHT14;
    }

    private float titleY() {
        return clamp(this.heightA * 0.05F, 14, 54);
    }

    private float subY() {
        return this.titleY() + UxRender.height(this.titleFont()) + 4;
    }

    private float panelY() {
        if (this.inHub()) {
            return JelloHub.zoomPane().y();
        }
        return this.subY() + UxRender.height(this.subFont()) + clamp(this.heightA * 0.04F, 12, 40);
    }

    private float panelX() {
        if (this.inHub()) {
            return JelloHub.zoomPane().x();
        }
        return this.margin();
    }

    private float panelW() {
        if (this.inHub()) {
            return JelloHub.zoomPane().w();
        }
        return this.widthA - 2 * this.margin();
    }

    private float panelH() {
        if (this.inHub()) {
            return JelloHub.zoomPane().h();
        }
        return this.heightA - this.panelY() - clamp(this.heightA * 0.11F, 20, 100);
    }

    private float sideW() {
        return clamp(this.panelW() * 0.3F, 220, 400);
    }

    private float pad() {
        if (this.inHub()) {
            return 6;
        }
        return this.small() ? 14 : 24;
    }

    private float pillH() {
        return this.small() ? 24 : 30;
    }

    /** The grid's visible box: x, y, w, h. */
    private float[] gridBox() {
        float x = this.panelX() + this.pad();
        float y = this.panelY() + this.pad() + this.pillH() + 10;
        float w = this.panelW() - this.sideW() - 2 * this.pad();
        float h = this.panelY() + this.panelH() - y - 6;
        return new float[]{x, y, w, h};
    }

    private float gap() {
        return this.small() ? 8 : 10;
    }

    private float maxScroll(float viewH) {
        return Math.max(0, this.contentHeight - viewH);
    }

    // ---- input ----

    @Override
    public void updatePanelDimensions(int mouseX, int mouseY) {
        super.updatePanelDimensions(mouseX, mouseY);
        this.mouseX = mouseX;
        this.mouseY = mouseY;
    }

    @Override
    public void keyPressed(int key) {
        if (this.closed) {
            return;
        }
        boolean ctrl = com.mentalfrostbyte.jello.util.client.Shortcuts.down();
        switch (key) {
            case GLFW.GLFW_KEY_ESCAPE -> {
                if (confirming != null) {
                    confirming = null;
                } else {
                    this.close();
                }
            }
            case GLFW.GLFW_KEY_DELETE -> this.press("delete");
            case GLFW.GLFW_KEY_RIGHT -> this.move(1);
            case GLFW.GLFW_KEY_LEFT -> this.move(-1);
            case GLFW.GLFW_KEY_DOWN -> this.move(4);
            case GLFW.GLFW_KEY_UP -> this.move(-4);
            default -> {
                if (ctrl && key == GLFW.GLFW_KEY_A) {
                    selected.clear();
                    this.visible.forEach(s -> selected.add(s.name()));
                } else if (ctrl && key == GLFW.GLFW_KEY_C && selected.size() == 1) {
                    this.press("copy");
                }
            }
        }
    }

    private static boolean down(int a, int b) {
        long handle = Minecraft.getInstance().getWindow().handle();
        return InputMappings.isKeyDown(handle, a) || InputMappings.isKeyDown(handle, b);
    }

    private void move(int by) {
        if (this.visible.isEmpty()) {
            return;
        }
        int at = -1;
        for (int i = 0; i < this.visible.size(); i++) {
            if (this.visible.get(i).name().equals(anchor)) {
                at = i;
            }
        }
        int next = at < 0 ? 0 : Math.max(0, Math.min(this.visible.size() - 1, at + by));
        String name = this.visible.get(next).name();
        selected.clear();
        selected.add(name);
        anchor = name;
        this.confirmDeleteUntil = 0;
        // keep it on screen
        for (Placed p : this.placed) {
            if (p.shot().name().equals(name)) {
                float[] g = this.gridBox();
                float top = p.y() - g[1] + scroll;
                if (top < scroll) {
                    scroll = top - 30;
                } else if (top + p.h() > scroll + g[3]) {
                    scroll = top + p.h() - g[3] + 10;
                }
                scroll = clamp(scroll, 0, this.maxScroll(g[3]));
            }
        }
    }

    @Override
    public void voidEvent3(float amount) {
        float[] g = this.gridBox();
        scroll = clamp(scroll - amount * 60, 0, this.maxScroll(g[3]));
    }

    @Override
    public boolean onClick(int mouseX, int mouseY, int button) {
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        if (this.closed || button != 0) {
            return true;
        }
        for (Map.Entry<String, float[]> e : this.buttons.entrySet()) {
            if (confirming != null && !e.getKey().startsWith("confirm:")) {
                continue;
            }
            if (in(e.getValue(), mouseX, mouseY)) {
                this.press(e.getKey());
                return true;
            }
        }
        float[] g = this.gridBox();
        if (confirming == null && in(g, mouseX, mouseY)) {
            for (Placed p : this.placed) {
                if (mouseX >= p.x() && mouseX <= p.x() + p.w() && mouseY >= p.y() && mouseY <= p.y() + p.h()) {
                    this.pick(p.shot().name());
                    return true;
                }
            }
        }
        return true;
    }

    private void pick(String name) {
        boolean ctrl = com.mentalfrostbyte.jello.util.client.Shortcuts.down();
        boolean shift = down(GLFW.GLFW_KEY_LEFT_SHIFT, GLFW.GLFW_KEY_RIGHT_SHIFT);
        this.confirmDeleteUntil = 0;
        if (shift && anchor != null) {
            int a = -1, b = -1;
            for (int i = 0; i < this.visible.size(); i++) {
                String n = this.visible.get(i).name();
                if (n.equals(anchor)) {
                    a = i;
                }
                if (n.equals(name)) {
                    b = i;
                }
            }
            if (a >= 0 && b >= 0) {
                if (!ctrl) {
                    selected.clear();
                }
                for (int i = Math.min(a, b); i <= Math.max(a, b); i++) {
                    selected.add(this.visible.get(i).name());
                }
                return;
            }
        }
        if (ctrl) {
            if (!selected.remove(name)) {
                selected.add(name);
            }
        } else {
            selected.clear();
            selected.add(name);
        }
        anchor = name;
        UxRender.sound("click");
    }

    /** Runs a side-panel or pill button by name; public for the dev self-test. */
    public void press(String name) {
        List<ShotLibrary.Shot> shots = this.selectedShots();
        ShotLibrary.Shot one = shots.size() == 1 ? shots.get(0) : null;
        if (name.startsWith("filter:")) {
            filter = Filter.valueOf(name.substring(7));
            scroll = 0;
            this.relist();
            return;
        }
        if (!"delete".equals(name)) {
            this.confirmDeleteUntil = 0;
        }
        switch (name) {
            case "confirm:upload" -> {
                List<String> names = confirming;
                confirming = null;
                ShotLibrary.setUploadsConfirmed(true);
                if (names != null) {
                    for (ShotLibrary.Shot shot : ShotLibrary.shots()) {
                        if (names.contains(shot.name()) && ShotLibrary.upload(shot.name()) == null) {
                            Uploader.clearFailure(shot.name());
                            Uploader.upload(shot, upload -> this.uploaded(shot, upload, names.size() > 1));
                        }
                    }
                }
            }
            case "confirm:cancel" -> confirming = null;
            case "confirm:link" -> ShotActions.openLink(HOST_LINK, ok -> {
                if (!ok) {
                    ShotActions.copyText(HOST_LINK);
                    this.say(JelloText.t("screenshots.linkCopiedNoBrowser", "Link copied (no browser found)"), INK, 3000);
                }
            });
            case "copy" -> {
                if (one != null) {
                    this.say(JelloText.t("screenshots.copying", "Copying…"), GREY, 4000);
                    ShotActions.copyImage(one.file(), ok -> this.say(ok ? JelloText.t("screenshots.imageCopied", "Image copied to the clipboard") : ShotActions.copyImageFailure(),
                            ok ? INK : RED, 3000));
                }
            }
            case "upload" -> {
                if (!ShotLibrary.uploadsConfirmed() && shots.stream().anyMatch(s -> ShotLibrary.upload(s.name()) == null)) {
                    askToUpload(shots.stream().map(ShotLibrary.Shot::name).toList());
                    return;
                }
                for (ShotLibrary.Shot shot : shots) {
                    ShotLibrary.Upload existing = ShotLibrary.upload(shot.name());
                    if (existing != null) {
                        if (one != null) {
                            ShotActions.copyText(existing.url());
                            this.say(JelloText.t("screenshots.linkCopied", "Link copied"), INK, 2500);
                        }
                        continue;
                    }
                    Uploader.clearFailure(shot.name());
                    Uploader.upload(shot, upload -> this.uploaded(shot, upload, shots.size() > 1));
                }
            }
            case "folder" -> {
                if (one != null) {
                    ShotActions.showInFolder(one.file(), ok -> {
                        if (!ok) {
                            this.say(JelloText.t("screenshots.folderFailed", "Couldn't open the folder"), RED, 3000);
                        }
                    });
                }
            }
            case "delete" -> this.delete(shots);
            case "favourite" -> {
                boolean all = !shots.isEmpty() && shots.stream().allMatch(s -> ShotLibrary.favourite(s.name()));
                shots.forEach(s -> ShotLibrary.setFavourite(s.name(), !all));
                if (filter == Filter.FAVOURITES) {
                    this.relist();
                }
            }
            case "link:copy" -> {
                ShotLibrary.Upload upload = one == null ? null : ShotLibrary.upload(one.name());
                if (upload != null) {
                    ShotActions.copyText(upload.url());
                    this.say(JelloText.t("screenshots.linkCopied", "Link copied"), INK, 2500);
                }
            }
            case "link:remove" -> {
                if (one != null) {
                    Uploader.remove(one.name(), ok -> {
                        this.say(ok ? JelloText.t("screenshots.uploadRemoved", "Upload removed") : JelloText.t("screenshots.removeFailed", "Couldn't remove the upload"), ok ? INK : RED, 3000);
                        if (filter == Filter.UPLOADED) {
                            this.relist();
                        }
                    });
                }
            }
            case "links" -> {
                StringBuilder links = new StringBuilder();
                for (ShotLibrary.Shot shot : shots) {
                    ShotLibrary.Upload upload = ShotLibrary.upload(shot.name());
                    if (upload != null) {
                        links.append(links.isEmpty() ? "" : "\n").append(upload.url());
                    }
                }
                if (!links.isEmpty()) {
                    ShotActions.copyText(links.toString());
                    this.say(JelloText.t("screenshots.linksCopied", "Links copied"), INK, 2500);
                }
            }
            default -> {
            }
        }
    }

    private void uploaded(ShotLibrary.Shot shot, ShotLibrary.@Nullable Upload upload, boolean bulk) {
        if (upload == null) {
            if (!bulk) {
                return; // the upload box shows the error line
            }
            Uploader.Status status = Uploader.status(shot.name());
            this.say(JelloText.t("screenshots.failedKept", "Upload failed, kept on this computer") + (status == null ? "" : ": " + status.message()), RED, 5000);
            return;
        }
        if (!bulk) {
            ShotActions.copyText(upload.url());
            justUploaded = shot.name();
            justUploadedUntil = SigmaClock.millis() + 8000;
        } else {
            this.say(JelloText.t("screenshots.uploadedName", "Uploaded {0}", shot.name()), INK, 2000);
        }
    }

    private void delete(List<ShotLibrary.Shot> shots) {
        if (shots.isEmpty()) {
            return;
        }
        long now = SigmaClock.millis();
        if (now > this.confirmDeleteUntil) {
            this.confirmDeleteUntil = now + 3000;
            return;
        }
        this.confirmDeleteUntil = 0;
        int[] left = {shots.size()};
        int[] failed = {0};
        for (ShotLibrary.Shot shot : shots) {
            ShotActions.moveToTrash(shot.file(), ok -> {
                if (ok) {
                    Thumbnails.forget(shot);
                    selected.remove(shot.name());
                } else {
                    failed[0]++;
                }
                if (--left[0] == 0) {
                    this.relist();
                    String where = ShotActions.trashName();
                    if (failed[0] == 0) {
                        this.say(shots.size() == 1 ? JelloText.t("screenshots.movedOne", "Moved to the {0}", where) : JelloText.t("screenshots.movedMany", "Moved {0} to the {1}", shots.size(), where), INK, 3000);
                    } else {
                        this.say(JelloText.t("screenshots.moveFailed", "Couldn't move {0} to the {1}. Nothing was deleted.", failed[0], where), RED, 5000);
                    }
                }
            });
        }
    }

    private void say(String message, int color, long ms) {
        this.flash = message;
        this.flashColor = color;
        this.flashUntil = SigmaClock.millis() + ms;
    }

    private void close() {
        if (this.inHub()) {
            net.minecraft.client.gui.screens.Screen back = returnTo;
            returnTo = null;
            Minecraft.getInstance().gui.setScreen(back);
        } else if (!this.closed) {
            this.closed = true;
            UxScreens.beginClose(this.open);
        }
    }

    // ---- drawing ----

    @Override
    public void draw(float partialTicks) {
        if (this.closed && this.open.peek() <= 0.02F) {
            SigmaScreenHost host = SigmaScreenHost.current();
            if (host != null && host.getRoot() == this) {
                net.minecraft.client.gui.screens.Screen back = returnTo;
                returnTo = null;
                Minecraft.getInstance().gui.setScreen(back);
            }
            return;
        }
        if (SigmaClock.millis() - this.listedAt > 2000) {
            this.relist();
        }
        float o = this.open.get();
        float a = clamp(o, 0, 1);
        this.buttons.clear();
        if (this.inHub()) {
            float x = this.panelX(), y = this.panelY(), w = this.panelW(), h = this.panelH(), side = this.sideW();
            UxRender.round(x + w - side, y, side, h, 16, AiLook.tile());
            this.drawPills(1);
            this.drawGrid(1);
            this.drawSide(x + w - side, y, side, h, 1);
            if (confirming != null) {
                this.drawConfirm(x, y, w, h, 1);
            }
            return;
        }

        UxRender.rect(0, 0, this.widthA, this.heightA, alpha(0xFF05090C, 0.6F * a));
        float m = this.margin();
        UxRender.text(this.titleFont(), m, this.titleY(), JelloText.t("screenshots.title", "Screenshots"), alpha(PAPER, a));
        UxRender.text(this.subFont(), m, this.subY(), JelloText.t("screenshots.subtitle", "Press F2 in game. Every shot stays in your screenshots folder."), alpha(PAPER, 0.82F * a));
        String esc = JelloText.t("screenshots.escClose", "Esc to close");
        UxRender.text(this.subFont(), this.widthA - m - UxRender.width(this.subFont(), esc), this.subY(), esc, alpha(PAPER, 0.75F * a));

        float px = this.panelX(), py = this.panelY(), pw = this.panelW(), ph = this.panelH();
        GL11.glPushMatrix();
        float s = 0.96F + 0.04F * o;
        GL11.glTranslatef(px + pw / 2, py + ph / 2, 0);
        GL11.glScalef(s, s, 1);
        GL11.glTranslatef(-px - pw / 2, -py - ph / 2, 0);
        UxRender.shadow(px, py, pw, ph, 14, 30, 8, 0.25F * a);
        UxRender.round(px, py, pw, ph, 14, alpha(PAPER, a));
        // grey side panel: rounded on the right, square where it meets the grid
        float sw = this.sideW(), sx = px + pw - sw;
        UxRender.round(sx, py, sw, ph, 14, alpha(SIDE, a));
        UxRender.rect(sx, py, 16, ph, alpha(SIDE, a));

        this.drawPills(a);
        this.drawGrid(a);
        this.drawSide(sx, py, sw, ph, a);
        if (confirming != null) {
            this.drawConfirm(px, py, pw, ph, a);
        }
        GL11.glPopMatrix();
    }

    private void drawPills(float a) {
        float x = this.panelX() + this.pad(), y = this.panelY() + this.pad(), h = this.pillH();
        UxRender.Font font = this.small() ? UxRender.LIGHT14 : UxRender.LIGHT14;
        for (Filter f : Filter.values()) {
            float w = UxRender.width(font, f.label()) + (this.small() ? 20 : 28);
            boolean on = f == filter;
            float[] r = {x, y, w, h};
            boolean hover = in(r, this.mouseX, this.mouseY);
            UxRender.round(x, y, w, h, h / 2, alpha(on ? BLUE : hover ? 0xFFE9EBEF : SIDE, a));
            UxRender.text(font, x + (w - UxRender.width(font, f.label())) / 2, y + (h - UxRender.height(font)) / 2, f.label(), alpha(on ? PAPER : 0xFF2A2A2E, a));
            this.buttons.put("filter:" + f.name(), r);
            x += w + 6;
        }
        String hint = JelloText.t("screenshots.ctrlHint", "Ctrl-click to pick several");
        float[] g = this.gridBox();
        float hw = UxRender.width(UxRender.LIGHT14, hint);
        if (x + hw + 12 < g[0] + g[2]) {
            UxRender.text(UxRender.LIGHT14, g[0] + g[2] - hw, y + (h - UxRender.height(UxRender.LIGHT14)) / 2, hint, alpha(GREY, a));
        }
    }

    private void drawGrid(float a) {
        float[] g = this.gridBox();
        float gap = this.gap();
        float cw = (g[2] - 3 * gap) / 4, ch = Math.round(cw * 0.6F);
        float headH = UxRender.height(UxRender.LIGHT14) + 8;
        List<Group> groups = this.groups();
        this.placed.clear();

        // layout (content coordinates), then scroll
        float cy = 0;
        List<float[]> headers = new ArrayList<>();
        List<String> headerText = new ArrayList<>();
        for (Group group : groups) {
            headers.add(new float[]{cy});
            headerText.add(group.label());
            cy += headH;
            for (int i = 0; i < group.shots().size(); i++) {
                int col = i % 4, row = i / 4;
                this.placed.add(new Placed(group.shots().get(i), g[0] + col * (cw + gap), cy + row * (ch + gap), cw, ch));
            }
            int rows = (group.shots().size() + 3) / 4;
            cy += rows * (ch + gap) + 6;
        }
        this.contentHeight = cy;
        scroll = clamp(scroll, 0, this.maxScroll(g[3]));
        float sc = this.scrollSpring.target(scroll).get();
        List<Placed> shifted = new ArrayList<>(this.placed.size());
        for (Placed p : this.placed) {
            shifted.add(new Placed(p.shot(), p.x(), g[1] + p.y() - sc, p.w(), p.h()));
        }
        this.placed.clear();
        this.placed.addAll(shifted);

        if (this.visible.isEmpty()) {
            String title = switch (filter) {
                case ALL -> JelloText.t("screenshots.empty.all.title", "No screenshots yet");
                case UPLOADED -> JelloText.t("screenshots.empty.uploaded.title", "Nothing uploaded");
                case FAVOURITES -> JelloText.t("screenshots.empty.fav.title", "No favourites");
            };
            String message = switch (filter) {
                case ALL -> JelloText.t("screenshots.empty.all.message", "Press F2 in game and your shots show up here.");
                case UPLOADED -> JelloText.t("screenshots.empty.uploaded.message", "Pick a shot and press Upload to get a link.");
                case FAVOURITES -> JelloText.t("screenshots.empty.fav.message", "Pick a shot and press the star to keep it here.");
            };
            EmptyState.draw(g[0], g[1], g[2], g[3], UxIcons.INFO, title, message, null, 0, a);
            return;
        }

        UxRender.clip(g[0] - 4, g[1] - 2, g[2] + 8, g[3] + 4);
        for (int i = 0; i < headers.size(); i++) {
            float hy = g[1] + headers.get(i)[0] - sc;
            if (hy + headH >= g[1] && hy <= g[1] + g[3]) {
                UxRender.text(UxRender.LIGHT14, g[0], hy, headerText.get(i), alpha(GREY, a));
            }
        }
        for (Placed p : this.placed) {
            if (p.y() + p.h() < g[1] || p.y() > g[1] + g[3]) {
                continue;
            }
            this.drawCell(p, a);
        }
        UxRender.unclip();
        // scroll bar
        float max = this.maxScroll(g[3]);
        if (max > 0) {
            float barH = Math.max(30, g[3] * g[3] / this.contentHeight);
            float barY = g[1] + (g[3] - barH) * (sc / max);
            UxRender.round(g[0] + g[2] + (this.small() ? 4 : 8), barY, 3, barH, 1.5F, alpha(INK, 0.15F * a));
        }
    }

    private void drawCell(Placed p, float a) {
        ShotLibrary.Shot shot = p.shot();
        float r = 6;
        boolean hover = this.mouseX >= p.x() && this.mouseX <= p.x() + p.w() && this.mouseY >= p.y() && this.mouseY <= p.y() + p.h()
                && in(this.gridBox(), this.mouseX, this.mouseY);
        Texture texture = Thumbnails.get(shot, Thumbnails.Kind.GRID);
        if (texture != null && this.inHub()) {
            HudUx.frame(() -> HudUx.image(texture, p.x(), p.y(), p.w(), p.h(), r, 0xFFFFFFFF));
        } else if (texture != null) {
            GuiUx.image(p.x(), p.y(), p.w(), p.h(), texture, alpha(0xFFFFFFFF, a));
            // round the corners: a paper band whose inner edge is the rounded rectangle
            UxRender.roundStroke(p.x() - r / 2, p.y() - r / 2, p.w() + r, p.h() + r, r * 1.5F, r, alpha(PAPER, a));
        } else {
            UxRender.round(p.x(), p.y(), p.w(), p.h(), r, alpha(PLACEHOLDER, a));
            if (Thumbnails.failed(shot, Thumbnails.Kind.GRID)) {
                UxIcons.ALERT.draw(p.x() + p.w() / 2, p.y() + p.h() / 2, 16, alpha(GREY, a));
            }
        }
        if (hover) {
            UxRender.round(p.x(), p.y(), p.w(), p.h(), r, alpha(0xFF000000, 0.08F * a));
        }
        boolean picked = selected.contains(shot.name());
        if (picked) {
            UxRender.roundStroke(p.x() - 1.5F, p.y() - 1.5F, p.w() + 3, p.h() + 3, r + 1.5F, 3, alpha(BLUE, a));
            if (selected.size() > 1) {
                UxRender.circle(p.x() + p.w() - 12, p.y() + 12, 8, alpha(BLUE, a));
                UxIcons.CHECK.draw(p.x() + p.w() - 12, p.y() + 12, 11, alpha(PAPER, a));
            }
        }
        float bx = p.x() + 8;
        if (ShotLibrary.favourite(shot.name())) {
            UxRender.circle(bx + 3, p.y() + p.h() - 11, 8, alpha(0xFF000000, 0.35F * a));
            star(bx + 3, p.y() + p.h() - 11, 5.5F, alpha(GOLD, a), true);
            bx += 20;
        }
        if (ShotLibrary.upload(shot.name()) != null || Uploader.busy(shot.name())) {
            UxRender.circle(bx + 3, p.y() + p.h() - 11, 8, alpha(0xFF000000, 0.35F * a));
            UxIcons.GO.draw(bx + 3, p.y() + p.h() - 11, 10, alpha(PAPER, a));
        }
    }

    private void drawSide(float x, float y, float w, float h, float a) {
        float sp = this.small() ? 14 : 24;
        float ix = x + sp, iw = w - 2 * sp, cy = y + sp;
        List<ShotLibrary.Shot> shots = this.selectedShots();
        float bottom = y + h - sp;

        // footer note, wrapped, from the bottom up
        String note = hostLine();
        List<String> lines = EmptyState.wrap(note, (int) iw);
        float lineH = UxRender.height(UxRender.LIGHT12) + 3;
        if (!this.small() || shots.size() != 1) {
            float ny = bottom - lines.size() * lineH;
            for (String line : lines) {
                UxRender.text(UxRender.LIGHT12, ix, ny, line, alpha(GREY, a));
                ny += lineH;
            }
            bottom -= lines.size() * lineH + 8;
        }
        long now = SigmaClock.millis();
        if (now < this.flashUntil && !this.flash.isEmpty()) {
            float fa = clamp((this.flashUntil - now) / 300.0F, 0, 1);
            UxRender.textFit(UxRender.LIGHT14, ix, bottom - UxRender.height(UxRender.LIGHT14), this.flash, (int) iw, alpha(this.flashColor, fa * a));
            bottom -= UxRender.height(UxRender.LIGHT14) + 6;
        }

        if (shots.isEmpty()) {
            String hint = this.visible.isEmpty() ? "" : JelloText.t("screenshots.pick", "Pick a screenshot to see it here.");
            UxRender.textCentered(UxRender.LIGHT14, x + w / 2, y + h / 2 - 20, hint, alpha(GREY, a));
            return;
        }
        float previewH = Math.round(iw * (this.small() ? 0.5F : 0.5625F));
        if (shots.size() == 1) {
            this.drawOne(shots.get(0), ix, cy, iw, previewH, bottom, a);
        } else {
            this.drawMany(shots, ix, cy, iw, previewH, bottom, a);
        }
    }

    private void drawOne(ShotLibrary.Shot shot, float ix, float cy, float iw, float previewH, float bottom, float a) {
        // preview, whole image fit in the box
        UxRender.round(ix, cy, iw, previewH, 10, alpha(0xFFE4E6EA, a));
        Texture texture = Thumbnails.get(shot, Thumbnails.Kind.PREVIEW);
        if (texture != null) {
            float tw = texture.getImageWidth(), th = texture.getImageHeight();
            float k = Math.min(iw / tw, previewH / th);
            float dw = tw * k, dh = th * k;
            float dx = ix + (iw - dw) / 2, dy = cy + (previewH - dh) / 2;
            if (this.inHub()) {
                HudUx.frame(() -> HudUx.image(texture, dx, dy, dw, dh, 10, 0xFFFFFFFF));
            } else {
                GuiUx.image(dx, dy, dw, dh, texture, alpha(0xFFFFFFFF, a));
            }
            if (!this.inHub()) UxRender.roundStroke(ix - 5, cy - 5, iw + 10, previewH + 10, 15, 10, alpha(SIDE, a));
        }
        // favourite toggle over the preview's corner
        boolean fav = ShotLibrary.favourite(shot.name());
        float fx = ix + iw - 18, fy = cy + 18;
        float[] fr = {fx - 14, fy - 14, 28, 28};
        boolean fh = in(fr, this.mouseX, this.mouseY);
        UxRender.circle(fx, fy, 14, alpha(PAPER, (fh ? 1 : 0.88F) * a));
        star(fx, fy, 8, alpha(fav ? GOLD : GREY, a), fav);
        this.buttons.put("favourite", fr);
        cy += previewH + 12;

        UxRender.Font nameFont = this.small() ? UxRender.LIGHT14 : UxRender.LIGHT18;
        UxRender.textFit(nameFont, ix, cy, shot.name(), (int) iw, alpha(INK, a));
        cy += UxRender.height(nameFont) + 2;
        UxRender.textFit(UxRender.LIGHT14, ix, cy, this.details(shot), (int) iw, alpha(GREY, a));
        cy += UxRender.height(UxRender.LIGHT14) + 12;

        Uploader.Status status = Uploader.status(shot.name());
        ShotLibrary.Upload upload = ShotLibrary.upload(shot.name());
        boolean uploading = status != null && status.state() == Uploader.State.UPLOADING;
        String uploadLabel = uploading ? JelloText.t("screenshots.uploading", "Uploading…") : upload != null ? JelloText.t("screenshots.copyLink", "Copy link") : JelloText.t("screenshots.upload", "Upload");
        cy = this.buttonGrid(ix, cy, iw, a, new String[][]{
                {"copy", JelloText.t("screenshots.copyImage", "Copy image")}, {"upload", uploadLabel, uploading ? "busy" : upload != null ? "" : "primary"}, {"folder", JelloText.t("screenshots.showFolder", "Show in folder")},
                {"delete", SigmaClock.millis() < this.confirmDeleteUntil ? JelloText.t("screenshots.pressAgain", "Press again") : JelloText.t("screenshots.delete", "Delete")}});

        // upload box
        if (upload != null || status != null) {
            float boxPad = this.small() ? 8 : 12;
            float lh = UxRender.height(UxRender.LIGHT14);
            float bh = boxPad * 2 + lh * 2 + 6;
            if (cy + 12 + bh > bottom) {
                return;
            }
            cy += 12;
            UxRender.round(ix, cy, iw, bh, 10, alpha(PAPER, a));
            float tx = ix + boxPad, tw = iw - 2 * boxPad;
            if (status != null && status.state() == Uploader.State.FAILED) {
                UxRender.textFit(UxRender.LIGHT14, tx, cy + boxPad, JelloText.t("screenshots.failedKept2", "Upload failed \u00b7 kept on this computer"), (int) tw, alpha(RED, a));
                UxRender.textFit(UxRender.LIGHT14, tx, cy + boxPad + lh + 6, status.message(), (int) tw, alpha(GREY, a));
                return;
            }
            if (status != null && upload == null) {
                UxRender.textFit(UxRender.LIGHT14, tx, cy + boxPad, JelloText.t("screenshots.uploadingTo", "Uploading to {0}…", Uploader.host().displayName()), (int) tw, alpha(GREY, a));
                return;
            }
            String head = shot.name().equals(justUploaded) && SigmaClock.millis() < justUploadedUntil
                    ? JelloText.t("screenshots.uploadedCopied", "Uploaded · link copied") : JelloText.t("screenshots.uploadedAgo", "Uploaded {0}", ago(upload.at()));
            UxRender.textFit(UxRender.LIGHT14, tx, cy + boxPad, head, (int) tw, alpha(GREY, a));
            float ly = cy + boxPad + lh + 6;
            boolean removing = status != null && status.state() == Uploader.State.REMOVING;
            if (removing) {
                UxRender.text(UxRender.LIGHT14, tx + tw - UxRender.width(UxRender.LIGHT14, JelloText.t("screenshots.removing", "Removing…")), ly, JelloText.t("screenshots.removing", "Removing…"), alpha(GREY, a));
            } else {
                float rw = UxRender.width(UxRender.LIGHT14, JelloText.t("screenshots.remove", "Remove"));
                float dw = UxRender.width(UxRender.LIGHT14, " · ");
                float cw = UxRender.width(UxRender.LIGHT14, JelloText.t("screenshots.copy", "Copy"));
                float rx = tx + tw - rw, dx = rx - dw, cx = dx - cw;
                float[] copyR = {cx - 2, ly - 3, cw + 4, lh + 6}, removeR = {rx - 2, ly - 3, rw + 4, lh + 6};
                UxRender.text(UxRender.LIGHT14, cx, ly, JelloText.t("screenshots.copy", "Copy"), alpha(in(copyR, this.mouseX, this.mouseY) ? INK : GREY, a));
                UxRender.text(UxRender.LIGHT14, dx, ly, " · ", alpha(GREY, a));
                UxRender.text(UxRender.LIGHT14, rx, ly, JelloText.t("screenshots.remove", "Remove"), alpha(in(removeR, this.mouseX, this.mouseY) ? RED : GREY, a));
                this.buttons.put("link:copy", copyR);
                this.buttons.put("link:remove", removeR);
            }
            float linkW = tw - (removing ? UxRender.width(UxRender.LIGHT14, JelloText.t("screenshots.removing", "Removing…")) : UxRender.width(UxRender.LIGHT14, JelloText.t("screenshots.copy", "Copy") + " · " + JelloText.t("screenshots.remove", "Remove"))) - 10;
            UxRender.textFit(UxRender.LIGHT14, tx, ly, upload.url().replaceFirst("^https?://", ""), (int) linkW, alpha(BLUE, a));
        }
    }

    private void drawMany(List<ShotLibrary.Shot> shots, float ix, float cy, float iw, float previewH, float bottom, float a) {
        // up to three thumbnails fanned out
        int n = Math.min(3, shots.size());
        float tw = iw * 0.78F, th = Math.round(tw * 0.5625F);
        th = Math.min(th, previewH - 12);
        tw = th / 0.5625F;
        for (int i = n - 1; i >= 0; i--) {
            float ox = ix + (iw - tw) / 2 + (i - (n - 1) / 2.0F) * 14, oy = cy + 6 + i * 4;
            UxRender.shadow(ox, oy, tw, th, 8, 10, 3, 0.15F * a);
            Texture texture = Thumbnails.get(shots.get(i), Thumbnails.Kind.GRID);
            if (texture != null) {
                GuiUx.image(ox, oy, tw, th, texture, alpha(0xFFFFFFFF, a));
                UxRender.roundStroke(ox - 3, oy - 3, tw + 6, th + 6, 9, 6, alpha(SIDE, a));
            } else {
                UxRender.round(ox, oy, tw, th, 6, alpha(PLACEHOLDER, a));
            }
        }
        cy += previewH + 12;
        UxRender.Font nameFont = this.small() ? UxRender.LIGHT14 : UxRender.LIGHT18;
        UxRender.text(nameFont, ix, cy, JelloText.t("screenshots.selected", "{0} screenshots selected", shots.size()), alpha(INK, a));
        cy += UxRender.height(nameFont) + 2;
        int uploaded = 0, favs = 0;
        for (ShotLibrary.Shot shot : shots) {
            uploaded += ShotLibrary.upload(shot.name()) != null ? 1 : 0;
            favs += ShotLibrary.favourite(shot.name()) ? 1 : 0;
        }
        int busy = (int) shots.stream().filter(s -> Uploader.busy(s.name())).count();
        String detail = (busy > 0 ? JelloText.t("screenshots.busy", "Uploading {0} · ", busy) : "") + JelloText.t("screenshots.detail", "{0} uploaded · {1}", uploaded, (favs == 1 ? JelloText.t("screenshots.favOne", "{0} favourite", favs) : JelloText.t("screenshots.favMany", "{0} favourites", favs)));
        UxRender.textFit(UxRender.LIGHT14, ix, cy, detail, (int) iw, alpha(GREY, a));
        cy += UxRender.height(UxRender.LIGHT14) + 12;
        boolean allFav = favs == shots.size();
        int toUpload = shots.size() - uploaded;
        this.buttonGrid(ix, cy, iw, a, new String[][]{
                {"upload", toUpload > 0 ? JelloText.t("screenshots.uploadN", "Upload {0}", toUpload) : JelloText.t("screenshots.allUploaded", "All uploaded"), toUpload > 0 ? "primary" : ""}, {"links", JelloText.t("screenshots.copyLinks", "Copy links")},
                {"favourite", allFav ? JelloText.t("screenshots.unfavourite", "Unfavourite") : JelloText.t("screenshots.favourite", "Favourite")},
                {"delete", SigmaClock.millis() < this.confirmDeleteUntil ? JelloText.t("screenshots.pressAgain", "Press again") : JelloText.t("screenshots.deleteN", "Delete {0}", shots.size())}});
    }

    /** The one-time question before the first upload: the host line, a link to the host, Upload and Cancel. */
    private void drawConfirm(float px, float py, float pw, float ph, float a) {
        UxRender.round(px, py, pw, ph, 14, alpha(0xFF000000, 0.35F * a));
        float w = Math.min(440, pw - 40);
        List<String> lines = EmptyState.wrap(hostLine(), (int) (w - 48));
        float lh = UxRender.height(UxRender.LIGHT14) + 3;
        float bh = this.small() ? 28 : 34;
        float h = 24 + UxRender.height(UxRender.LIGHT20) + 12 + lines.size() * lh + 8 + lh + 18 + bh + 22;
        float x = px + (pw - w) / 2, y = py + (ph - h) / 2;
        UxRender.shadow(x, y, w, h, 14, 24, 6, 0.25F * a);
        UxRender.round(x, y, w, h, 14, alpha(PAPER, a));
        float cy = y + 24;
        UxRender.text(UxRender.LIGHT20, x + 24, cy, JelloText.t("screenshots.confirm.title", "Upload to {0}?", Uploader.host().displayName()), alpha(INK, a));
        cy += UxRender.height(UxRender.LIGHT20) + 12;
        for (String line : lines) {
            UxRender.text(UxRender.LIGHT14, x + 24, cy, line, alpha(GREY, a));
            cy += lh;
        }
        cy += 8;
        float lw = UxRender.width(UxRender.LIGHT14, HOST_LINK);
        float[] link = {x + 22, cy - 3, lw + 4, lh + 4};
        UxRender.text(UxRender.LIGHT14, x + 24, cy, HOST_LINK, alpha(in(link, this.mouseX, this.mouseY) ? UxRender.mix(BLUE, 0xFF000000, 0.2F) : BLUE, a));
        UxRender.rect(x + 24, cy + UxRender.height(UxRender.LIGHT14), lw, 1, alpha(BLUE, 0.6F * a));
        this.buttons.put("confirm:link", link);
        cy += lh + 18;
        float bw = 110;
        float[] cancel = {x + w - 24 - 2 * bw - 8, cy, bw, bh}, ok = {x + w - 24 - bw, cy, bw, bh};
        UxRender.round(cancel[0], cy, bw, bh, bh / 2, alpha(in(cancel, this.mouseX, this.mouseY) ? 0xFFE9EBEF : SIDE, a));
        UxRender.textCentered(UxRender.LIGHT14, cancel[0] + bw / 2, cy + (bh - UxRender.height(UxRender.LIGHT14)) / 2, JelloText.t("screenshots.cancel", "Cancel"), alpha(INK, a));
        UxRender.round(ok[0], cy, bw, bh, bh / 2, alpha(in(ok, this.mouseX, this.mouseY) ? UxRender.mix(BLUE, 0xFF000000, 0.08F) : BLUE, a));
        UxRender.textCentered(UxRender.LIGHT14, ok[0] + bw / 2, cy + (bh - UxRender.height(UxRender.LIGHT14)) / 2, JelloText.t("screenshots.upload", "Upload"), alpha(PAPER, a));
        this.buttons.put("confirm:cancel", cancel);
        this.buttons.put("confirm:upload", ok);
    }

    /** Two columns of pill buttons; returns the y below them. Upload is blue, Delete red. */
    private float buttonGrid(float x, float y, float w, float a, String[][] items) {
        float gap = 8, bh = this.small() ? 28 : 36, bw = (w - gap) / 2;
        for (int i = 0; i < items.length; i++) {
            String key = items[i][0], label = items[i][1];
            float bx = x + (i % 2) * (bw + gap), by = y + (i / 2) * (bh + gap);
            float[] r = {bx, by, bw, bh};
            boolean hover = in(r, this.mouseX, this.mouseY);
            String style = items[i].length > 2 ? items[i][2] : "";
            boolean primary = "upload".equals(key) && "primary".equals(style);
            boolean danger = "delete".equals(key);
            boolean confirming = danger && SigmaClock.millis() < this.confirmDeleteUntil;
            int bg = primary ? BLUE : confirming ? RED : PAPER;
            if (hover) {
                bg = UxRender.mix(bg, 0xFF000000, primary || confirming ? 0.08F : 0.04F);
            }
            int fg = primary || confirming ? PAPER : danger ? RED : "busy".equals(style) ? GREY : INK;
            UxRender.round(bx, by, bw, bh, bh / 2, alpha(bg, a));
            UxRender.Font font = UxRender.LIGHT14;
            float lw = Math.min(UxRender.width(font, label), bw - 12);
            UxRender.textFit(font, bx + (bw - lw) / 2, by + (bh - UxRender.height(font)) / 2, label, (int) (bw - 12), alpha(fg, a));
            this.buttons.put(key, r);
        }
        return y + ((items.length + 1) / 2) * (bh + gap) - gap;
    }

    private String details(ShotLibrary.Shot shot) {
        LocalDate day = shot.day();
        LocalDate today = LocalDate.now();
        String when = dayLabel(day, today);
        String time = TIME.format(Instant.ofEpochMilli(shot.time()).atZone(ZoneId.systemDefault()));
        StringBuilder out = new StringBuilder(day.equals(today) || day.equals(today.minusDays(1)) ? when + " " + time : when + ", " + time);
        int[] size = Thumbnails.size(shot);
        if (size != null) {
            out.append(" · ").append(size[0]).append('×').append(size[1]);
        }
        String world = ShotLibrary.world(shot.name());
        if (world != null) {
            out.append(" · ").append(world);
        }
        return out.toString();
    }

    static String ago(long at) {
        long minutes = Math.max(0, (System.currentTimeMillis() - at) / 60000);
        if (minutes < 1) {
            return JelloText.t("screenshots.ago.now", "just now");
        }
        if (minutes < 60) {
            return JelloText.t("screenshots.ago.min", "{0} min ago", minutes);
        }
        long hours = minutes / 60;
        if (hours < 24) {
            return JelloText.t("screenshots.ago.hours", "{0} h ago", hours);
        }
        long days = hours / 24;
        return days == 1 ? JelloText.t("screenshots.ago.yesterday", "yesterday") : JelloText.t("screenshots.ago.days", "{0} days ago", days);
    }

    /** A five-point star centred on (cx, cy), outer radius r: filled, or an outline. */
    private static void star(float cx, float cy, float r, int color, boolean filled) {
        float inner = r * 0.45F;
        float[] pts = new float[20];
        for (int i = 0; i < 10; i++) {
            double ang = Math.toRadians(-90 + i * 36);
            float rad = i % 2 == 0 ? r : inner;
            pts[2 * i] = cx + (float) Math.cos(ang) * rad;
            pts[2 * i + 1] = cy + (float) Math.sin(ang) * rad;
        }
        if (filled) {
            float[] pentagon = new float[10];
            for (int i = 0; i < 5; i++) {
                pentagon[2 * i] = pts[4 * i + 2];
                pentagon[2 * i + 1] = pts[4 * i + 3];
            }
            UxRender.convex(pentagon, color);
            for (int i = 0; i < 5; i++) {
                int prev = (2 * i + 9) % 10, tip = 2 * i, next = 2 * i + 1;
                UxRender.convex(new float[]{pts[2 * prev], pts[2 * prev + 1], pts[2 * tip], pts[2 * tip + 1], pts[2 * next], pts[2 * next + 1]}, color);
            }
        } else {
            float[] loop = new float[22];
            System.arraycopy(pts, 0, loop, 0, 20);
            loop[20] = pts[0];
            loop[21] = pts[1];
            UxRender.polyline(loop, 1.5F, color);
        }
    }

    private static boolean in(float[] r, float x, float y) {
        return x >= r[0] && x <= r[0] + r[2] && y >= r[1] && y <= r[1] + r[3];
    }

    private static float clamp(float v, float lo, float hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    // ---- dev self-test ----

    /** Picks exactly these shots (self-test). */
    public static void pickForTest(List<String> names) {
        selected.clear();
        selected.addAll(names);
        anchor = names.isEmpty() ? null : names.get(names.size() - 1);
    }

    public static boolean asking() {
        return confirming != null;
    }

    public static Set<String> picked() {
        return selected;
    }

    @Override
    public int getFPS() {
        return 60;
    }
}
