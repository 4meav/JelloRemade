package com.mentalfrostbyte.jello.gui.impl.jello.settings;

import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.jello.gui.base.elements.impl.critical.Screen;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.gui.host.GLFW;
import com.mentalfrostbyte.jello.gui.host.InputMappings;
import com.mentalfrostbyte.jello.gui.host.SigmaScreenHost;
import com.mentalfrostbyte.jello.gui.impl.jello.proxy.ProxyUi;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxIcons;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.network.proxy.ProxyEntry;
import com.mentalfrostbyte.jello.network.proxy.ProxyStore;
import com.mentalfrostbyte.jello.network.proxy.ProxyTester;
import com.mentalfrostbyte.jello.network.proxy.ProxyType;
import com.mentalfrostbyte.jello.util.client.render.Resources;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntPredicate;

import static com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender.alpha;

/**
 * "Add proxy" / "Edit proxy" (board 02), the sheet over Jello Settings › Proxies: name, type, host and port, the login
 * (its password goes to the vault on Save, never to Jello's files), Proxy DNS, and Test on what is typed, before saving.
 * Esc, × and Cancel leave without saving; a click outside does nothing, so a stray click keeps what was typed.
 *
 * <p>Laid out at 1080p and scaled down to fit smaller windows; the settings screen stays drawn behind it.
 */
public class ProxyEditScreen extends Screen {
    private static final float W = 800;
    private static final int FIELD = ProxyUi.FIELD;
    private static final int NAME = 0;
    private static final int HOST = 1;
    private static final int PORT = 2;
    private static final int USER = 3;
    private static final int PASSWORD = 4;

    private final @Nullable CustomGuiScreen parent;
    /** The vanilla screen the sheet was opened over ({@link #openOver}), shown again when it closes. */
    private net.minecraft.client.gui.screens.@Nullable Screen back;
    private final @Nullable ProxyEntry original;
    private final StringBuilder[] text = {new StringBuilder(), new StringBuilder(), new StringBuilder(), new StringBuilder(), new StringBuilder()};
    private ProxyType type = ProxyType.SOCKS5;
    private boolean login;
    private boolean remoteDns = true;
    private boolean showPassword;
    private boolean passwordMissing;
    private int focus = NAME;
    private boolean selectAll;
    private volatile boolean testing;
    private volatile ProxyEntry.@Nullable TestResult result;
    private @Nullable String problem;
    private int problemField = -1;
    private long deleteArmedAt;
    private int mouseX = -1;
    private int mouseY = -1;
    private float height = 880;
    private final List<Hit> hits = new ArrayList<>();
    private final float[][] fields = new float[5][];

    private record Hit(float x, float y, float w, float h, Runnable action) {
        boolean in(float mx, float my) {
            return mx >= this.x && mx < this.x + this.w && my >= this.y && my < this.y + this.h;
        }
    }

    public ProxyEditScreen(@Nullable CustomGuiScreen parent, @Nullable ProxyEntry entry) {
        super(entry == null ? "Add proxy" : "Edit proxy");
        this.setListening(false);
        this.parent = parent;
        this.original = entry;
        if (entry != null) {
            this.text[NAME].append(entry.name());
            this.text[HOST].append(entry.host());
            this.text[PORT].append(entry.port());
            this.text[USER].append(entry.username());
            this.type = entry.type();
            this.login = entry.hasLogin();
            this.remoteDns = entry.remoteDns();
            this.result = entry.lastTest();
            if (this.login && this.type.hasPassword()) {
                String password = ProxyStore.get().password(entry.id());
                this.passwordMissing = password == null;
                if (password != null) {
                    this.text[PASSWORD].append(password);
                }
            }
        } else {
            this.text[PORT].append(this.type.defaultPort());
        }
        this.focus = entry == null ? NAME : -1;
    }

    /** Opens the sheet over the screen showing now (Jello Settings), which comes back when it closes. */
    public static void open(@Nullable ProxyEntry entry) {
        SigmaScreenHost host = SigmaScreenHost.current();
        CustomGuiScreen parent = host == null ? null : host.getRoot();
        if (parent instanceof ProxyEditScreen sheet) {
            parent = sheet.parent;
        }
        SigmaScreenHost.open(new ProxyEditScreen(parent, entry));
    }

    /**
     * Opens the sheet for {@code entry} over a vanilla screen, such as b5-splash's L6 on the Disconnected screen
     * ({@code ProxyRoutes.lastFailedEntry()}); that screen comes back when the sheet closes (Save, Delete, Esc or ×).
     */
    public static void openOver(net.minecraft.client.gui.screens.Screen back, ProxyEntry entry) {
        ProxyEditScreen sheet = new ProxyEditScreen(null, entry);
        sheet.back = back;
        SigmaScreenHost.open(sheet);
    }

    private void close() {
        if (this.parent != null) {
            // a fresh settings screen re-measures the Proxies page, so a new or deleted proxy shows at once
            if (this.parent instanceof JelloSettingsScreen) {
                ProxiesPage.openSettings();
            } else {
                SigmaScreenHost.open(this.parent);
            }
        } else if (this.back != null) {
            Minecraft.getInstance().gui.setScreen(this.back);
        } else {
            Minecraft.getInstance().gui.setScreen(null);
        }
    }

    // ---- geometry: the sheet at 1080p, scaled to fit ----

    private float scale() {
        return Math.min(1.0F, Math.min((this.widthA - 40) / W, (this.heightA - 40) / this.height));
    }

    private float sx() {
        return (this.widthA - W) / 2.0F;
    }

    private float sy() {
        return (this.heightA - this.height) / 2.0F;
    }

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

    private boolean visible(int field) {
        return switch (field) {
            case USER -> this.login;
            case PASSWORD -> this.login && this.type.hasPassword();
            default -> true;
        };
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
                UxRender.sound("clicksound");
                hit.action().run();
                return true;
            }
        }
        for (int i = 0; i < this.fields.length; i++) {
            float[] f = this.fields[i];
            if (f != null && this.visible(i) && mx >= f[0] && mx < f[0] + f[2] && my >= f[1] && my < f[1] + f[3]) {
                this.focus = i;
                this.selectAll = false;
                return true;
            }
        }
        this.focus = -1;
        return true;
    }

    @Override
    public void keyPressed(int key) {
        if (key == 256) {
            this.close();
            return;
        }
        if (key == 258) {
            this.nextField(shiftDown() ? -1 : 1);
            return;
        }
        if (key == 257 || key == 335) {
            this.save();
            return;
        }
        if (this.focus < 0) {
            return;
        }
        StringBuilder field = this.text[this.focus];
        boolean ctrl = ctrlDown();
        if (ctrl && key == 86) {
            String clip = Minecraft.getInstance().keyboardHandler.getClipboard();
            this.replaceIfSelected();
            if (clip != null) {
                clip.strip().chars().forEach(c -> this.type((char) c));
            }
        } else if (ctrl && key == 65) {
            this.selectAll = field.length() > 0;
        } else if (key == 259) {
            if (this.selectAll || ctrl) {
                field.setLength(0);
                this.selectAll = false;
            } else if (field.length() > 0) {
                field.setLength(field.length() - 1);
            }
            this.edited();
        }
    }

    @Override
    public void charTyped(char typed) {
        if (this.focus < 0 || typed < 32 || typed == 127) {
            return;
        }
        this.replaceIfSelected();
        this.type(typed);
    }

    private void type(char c) {
        StringBuilder field = this.text[this.focus];
        IntPredicate ok = switch (this.focus) {
            case PORT -> Character::isDigit;
            case HOST -> ch -> ch > 32 && ch != '/' && ch != '@';
            default -> ch -> ch >= 32;
        };
        int max = switch (this.focus) {
            case PORT -> 5;
            case NAME -> 40;
            default -> 255;
        };
        if (ok.test(c) && field.length() < max) {
            field.append(c);
            this.edited();
        }
    }

    private void replaceIfSelected() {
        if (this.selectAll && this.focus >= 0) {
            this.text[this.focus].setLength(0);
            this.selectAll = false;
        }
    }

    private void nextField(int step) {
        int f = this.focus;
        for (int i = 0; i < 5; i++) {
            f = Math.floorMod(f + step, 5);
            if (this.visible(f)) {
                this.focus = f;
                this.selectAll = this.text[f].length() > 0;
                return;
            }
        }
    }

    /** Something changed: the last Test no longer describes it. */
    private void edited() {
        if (!this.testing) {
            this.result = null;
        }
        this.problem = null;
        this.problemField = -1;
        if (this.focus == PASSWORD) {
            this.passwordMissing = false;
        }
    }

    private static boolean ctrlDown() {
        long handle = Minecraft.getInstance().getWindow().handle();
        return InputMappings.isKeyDown(handle, GLFW.GLFW_KEY_LEFT_CONTROL) || InputMappings.isKeyDown(handle, GLFW.GLFW_KEY_RIGHT_CONTROL)
                || InputMappings.isKeyDown(handle, GLFW.GLFW_KEY_LEFT_SUPER);
    }

    private static boolean shiftDown() {
        long handle = Minecraft.getInstance().getWindow().handle();
        return InputMappings.isKeyDown(handle, GLFW.GLFW_KEY_LEFT_SHIFT) || InputMappings.isKeyDown(handle, GLFW.GLFW_KEY_RIGHT_SHIFT);
    }

    // ---- the proxy being edited ----

    /** What is typed, as a proxy; null with {@link #problem} set when something is missing. */
    private @Nullable ProxyEntry typed() {
        String host = this.text[HOST].toString().strip();
        int port = -1;
        try {
            port = Integer.parseInt(this.text[PORT].toString());
        } catch (NumberFormatException ignored) {
            // checked below
        }
        String user = this.login ? this.text[USER].toString().strip() : "";
        if (host.isEmpty()) {
            return this.problem(HOST, JelloText.t("proxy.edit.needHost", "Type the proxy's host"));
        }
        if (port < 1 || port > 65535) {
            return this.problem(PORT, JelloText.t("proxy.edit.needPort", "The port is a number from 1 to 65535"));
        }
        if (this.login && user.isEmpty()) {
            return this.problem(USER, this.type.hasPassword() ? JelloText.t("proxy.edit.needUser", "Type the username")
                    : JelloText.t("proxy.edit.needUserId", "Type the user ID"));
        }
        if (this.login && this.type.hasPassword() && this.text[PASSWORD].isEmpty()) {
            return this.problem(PASSWORD, JelloText.t("proxy.edit.needPassword", "Type the password"));
        }
        String name = this.text[NAME].toString().strip();
        if (name.isEmpty()) {
            name = host;
        }
        String id = this.original == null ? "" : this.original.id();
        return new ProxyEntry(id, name, this.type, host, port, user, this.remoteDns || this.type == ProxyType.HTTP, null);
    }

    private @Nullable ProxyEntry problem(int field, String message) {
        this.problem = message;
        this.problemField = field;
        this.focus = field;
        return null;
    }

    private @Nullable String password() {
        return this.login && this.type.hasPassword() ? this.text[PASSWORD].toString() : null;
    }

    private void test() {
        ProxyEntry entry = this.typed();
        if (entry == null || this.testing) {
            return;
        }
        this.testing = true;
        this.result = null;
        String password = this.password();
        Thread thread = new Thread(() -> {
            try {
                this.result = ProxyTester.test(entry, password);
            } finally {
                this.testing = false;
            }
        }, "Jello proxy test");
        thread.setDaemon(true);
        thread.start();
    }

    private void save() {
        ProxyEntry entry = this.typed();
        if (entry == null) {
            return;
        }
        ProxyEntry.TestResult kept = this.testing ? null : this.result;
        ProxyStore.get().save(entry.withLastTest(kept), this.password());
        this.close();
    }

    private void delete() {
        if (this.original == null) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now - this.deleteArmedAt > 4000) {
            this.deleteArmedAt = now;
            return;
        }
        ProxyStore.get().remove(this.original.id());
        this.close();
    }

    // ---- drawing ----

    @Override
    public void draw(float partialTicks) {
        if (this.parent != null) {
            this.parent.draw(partialTicks);
        } else if (this.back != null && Minecraft.getInstance().level == null) {
            // over a vanilla screen out of a world: the blurred panorama Jello Settings draws
            GuiUx.image(-this.widthA / 2, -57, this.widthA * 2, this.heightA + 114, Resources.panoramaPNG);
        }
        UxRender.rect(0, 0, this.widthA, this.heightA, alpha(0xFF0B0F1A, 0.45F));
        this.hits.clear();
        float s = this.scale();
        GL11.glPushMatrix();
        GL11.glTranslatef(this.widthA / 2.0F, this.heightA / 2.0F, 0);
        GL11.glScalef(s, s, 1);
        GL11.glTranslatef(-this.widthA / 2.0F, -this.heightA / 2.0F, 0);
        float x = this.sx(), y = this.sy();
        float r = GuiUx.six() ? 18 : 6;
        UxRender.shadow(x, y, W, this.height, r, 40, 12, 0.3F);
        UxRender.round(x, y, W, this.height, r, 0xFFFFFFFF);
        this.height = this.drawSheet(x, y) - y;
        GL11.glPopMatrix();
        super.draw(partialTicks);
    }

    /** Draws the sheet's content; returns its bottom. */
    private float drawSheet(float x, float y) {
        float l = x + 40;
        float fw = W - 80;
        boolean six = GuiUx.six();
        String title = this.original == null ? JelloText.t("proxy.edit.addTitle", "Add proxy") : JelloText.t("proxy.edit.title", "Edit proxy");
        UxRender.text(six ? UxRender.MEDIUM40 : UxRender.LIGHT36, l, y + 36, title, alpha(UxRender.TEXT, 0.92F));
        this.closeButton(x + W - 44, y + 56);

        float cy = y + 104;
        cy = this.field(NAME, l, cy, fw, JelloText.t("proxy.edit.name", "Name"), JelloText.t("proxy.edit.name.hint", "Shown in pickers and on the connect screen"));

        this.label(l, cy, JelloText.t("proxy.edit.type", "Type"));
        this.segmented(l, cy + 24);
        cy += 24 + 42 + 22;

        float portW = 160;
        float hostW = fw - portW - 20;
        this.field(HOST, l, cy, hostW, JelloText.t("proxy.edit.host", "Host"), "proxy.example.net");
        cy = this.field(PORT, l + hostW + 20, cy, portW, JelloText.t("proxy.edit.port", "Port"), String.valueOf(this.type.defaultPort()));

        String loginLabel = this.type.hasPassword() ? JelloText.t("proxy.edit.login", "Needs a username and password")
                : JelloText.t("proxy.edit.userId", "Sends a user ID");
        UxRender.text(UxRender.LIGHT20, l, cy + 4, loginLabel, alpha(UxRender.TEXT, 0.88F));
        this.toggle(l + fw - 52, cy, this.login, () -> {
            this.login = !this.login;
            this.edited();
        });
        cy += 44;
        if (this.login) {
            if (this.type.hasPassword()) {
                float half = (fw - 20) / 2.0F;
                this.field(USER, l, cy, half, JelloText.t("proxy.edit.username", "Username"), "");
                cy = this.field(PASSWORD, l + half + 20, cy, half, JelloText.t("proxy.edit.password", "Password"), "");
                UxIcons.LOCK.draw(l + 6, cy - 4 + UxRender.height(UxRender.LIGHT14) / 2.0F, 12, alpha(UxRender.TEXT, 0.45F));
                String note = this.passwordMissing
                        ? JelloText.t("proxy.edit.passwordMissing", "The password isn't on this PC: type it again")
                        : ProxyStore.get().secrets().persistent()
                        ? JelloText.t("proxy.edit.passwordKept", "The password is kept in {0}, never in Jello's files", ProxyStore.get().secrets().displayName())
                        : JelloText.t("proxy.edit.passwordMemory", "The password is kept in memory only on this system, never in Jello's files");
                UxRender.text(UxRender.LIGHT14, l + 20, cy - 4, note, alpha(this.passwordMissing ? ProxyUi.RED : UxRender.TEXT, this.passwordMissing ? 1.0F : 0.5F));
                cy += 26;
            } else {
                cy = this.field(USER, l, cy, fw, JelloText.t("proxy.edit.userIdField", "User ID"), "");
            }
        }

        UxRender.hairline(l, cy, fw, alpha(UxRender.TEXT, 0.08F));
        cy += 20;
        boolean http = this.type == ProxyType.HTTP;
        UxRender.text(UxRender.LIGHT20, l, cy, JelloText.t("proxy.edit.dns", "Proxy DNS"), alpha(UxRender.TEXT, 0.88F));
        String dns = http
                ? JelloText.t("proxy.edit.dns.http", "An HTTP proxy always looks up server names itself.")
                : JelloText.t("proxy.edit.dns.sub", "The proxy looks up server names, so this PC sends no DNS request for them.");
        UxRender.text(UxRender.LIGHT14, l, cy + 32, dns, alpha(UxRender.TEXT, 0.5F));
        if (http || this.remoteDns) {
            UxRender.text(UxRender.LIGHT14, l, cy + 52, JelloText.t("proxy.edit.dns.srv",
                    "A server that hides its port behind an SRV record needs its port typed in the address."), alpha(UxRender.TEXT, 0.5F));
        }
        if (!http) {
            this.toggle(l + fw - 52, cy + 2, this.remoteDns, () -> {
                this.remoteDns = !this.remoteDns;
                this.edited();
            });
        }
        cy += http || this.remoteDns ? 80 : 60;
        UxRender.hairline(l, cy, fw, alpha(UxRender.TEXT, 0.08F));
        cy += 22;

        // Test
        String testLabel = JelloText.t("proxy.edit.test", "Test");
        float tw = UxRender.width(UxRender.LIGHT18, testLabel) + 40;
        this.button(l, cy, tw, 40, testLabel, false, !this.testing, this::test);
        float rx = l + tw + 20;
        float ry = cy + (40 - UxRender.height(UxRender.LIGHT18)) / 2.0F;
        ProxyEntry.TestResult r = this.result;
        if (this.testing) {
            GuiUx.spinner(rx, cy + 10, 20, (int) (System.currentTimeMillis() / 80 % 12), GuiUx.accent());
            UxRender.text(UxRender.LIGHT18, rx + 30, ry, JelloText.t("proxy.ui.testing", "Testing…"), alpha(UxRender.TEXT, 0.5F));
        } else if (r != null) {
            float room = x + W - 40 - rx;
            if (r.ok()) {
                UxIcons.CHECK.draw(rx + 7, cy + 20, 13, ProxyUi.GREEN);
                String works = JelloText.t("proxy.edit.works", "Works");
                UxRender.text(UxRender.LIGHT20, rx + 22, ry - 1, works, ProxyUi.GREEN);
                float dx = rx + 22 + UxRender.width(UxRender.LIGHT20, works + "  ");
                UxRender.textFit(UxRender.LIGHT18, dx, ry, ProxyUi.detail(r, this.type), (int) (x + W - 40 - dx), alpha(UxRender.TEXT, 0.6F));
            } else {
                UxIcons.CROSS.draw(rx + 7, cy + 20, 11, ProxyUi.RED);
                UxRender.textFit(UxRender.LIGHT18, rx + 22, ry, ProxyUi.detail(r, this.type), (int) (room - 22), ProxyUi.RED);
            }
        }
        cy += 56;
        cy = this.paragraph(l, cy, fw, JelloText.t("proxy.edit.test.note",
                "Test talks only to the proxy and, through it, to api.ipify.org to read the exit IP. It never contacts a game server."));
        cy += 24;

        // footer
        UxRender.hairline(x, cy, W, alpha(UxRender.TEXT, 0.08F));
        float by = cy + 24;
        String save = JelloText.t("proxy.edit.save", "Save");
        float sw = UxRender.width(UxRender.LIGHT18, save) + 44;
        float sx = x + W - 40 - sw;
        this.button(sx, by, sw, 40, save, true, true, this::save);
        String cancel = JelloText.t("proxy.edit.cancel", "Cancel");
        float cw = UxRender.width(UxRender.LIGHT18, cancel) + 40;
        this.button(sx - 12 - cw, by, cw, 40, cancel, false, true, this::close);
        float left = l;
        if (this.original != null) {
            boolean armed = System.currentTimeMillis() - this.deleteArmedAt <= 4000;
            String delete = armed ? JelloText.t("proxy.edit.deleteSure", "Click again to delete") : JelloText.t("proxy.edit.delete", "Delete");
            float dw = UxRender.width(UxRender.LIGHT18, delete);
            float dy = by + (40 - UxRender.height(UxRender.LIGHT18)) / 2.0F;
            boolean over = this.over(l - 8, by, dw + 16, 40);
            UxRender.text(UxRender.LIGHT18, l, dy, delete, alpha(ProxyUi.RED, over || armed ? 1.0F : 0.85F));
            this.hits.add(new Hit(l - 8, by, dw + 16, 40, this::delete));
            left = l + dw + 24;
        }
        if (this.problem != null) {
            UxRender.textFit(UxRender.LIGHT14, left, by + (40 - UxRender.height(UxRender.LIGHT14)) / 2.0F, this.problem,
                    (int) (sx - 12 - cw - 16 - left), ProxyUi.RED);
        }
        return by + 40 + 24;
    }

    private void label(float x, float y, String text) {
        UxRender.text(UxRender.LIGHT14, x, y, text, alpha(UxRender.TEXT, 0.55F));
    }

    /** A labelled text field; returns the y under it. */
    private float field(int index, float x, float y, float w, String label, String placeholder) {
        this.label(x, y, label);
        float fy = y + 24, fh = 46;
        this.fields[index] = new float[]{x, fy, w, fh};
        float r = ProxyUi.corner(1);
        UxRender.round(x, fy, w, fh, r, FIELD);
        boolean focused = this.focus == index;
        if (this.problemField == index) {
            UxRender.roundStroke(x, fy, w, fh, r, 1.5F, alpha(ProxyUi.RED, 0.9F));
        } else if (focused) {
            UxRender.roundStroke(x, fy, w, fh, r, 1.5F, alpha(GuiUx.accent(), 0.9F));
        }
        String value = this.text[index].toString();
        boolean masked = index == PASSWORD && !this.showPassword;
        String shown = masked ? "·".repeat(value.length()) : value;
        float right = w - 32;
        if (index == PASSWORD) {
            String toggle = this.showPassword ? JelloText.t("proxy.edit.hide", "Hide") : JelloText.t("proxy.edit.show", "Show");
            float tw = UxRender.width(UxRender.LIGHT14, toggle);
            float tx = x + w - 14 - tw;
            float ty = fy + (fh - UxRender.height(UxRender.LIGHT14)) / 2.0F;
            UxRender.text(UxRender.LIGHT14, tx, ty, toggle, GuiUx.accent());
            this.hits.add(new Hit(tx - 8, fy, tw + 16, fh, () -> this.showPassword = !this.showPassword));
            right = w - 32 - tw - 10;
        }
        UxRender.Font font = masked ? UxRender.LIGHT25 : UxRender.LIGHT18;
        float ty = fy + (fh - UxRender.height(font)) / 2.0F;
        while (shown.length() > 1 && UxRender.width(font, shown) > right) {
            shown = shown.substring(1);
        }
        if (value.isEmpty() && !focused) {
            UxRender.text(UxRender.LIGHT18, x + 14, fy + (fh - UxRender.height(UxRender.LIGHT18)) / 2.0F, placeholder, alpha(UxRender.TEXT, 0.3F));
        } else {
            if (focused && this.selectAll && !shown.isEmpty()) {
                UxRender.round(x + 12, ty - 2, UxRender.width(font, shown) + 4, UxRender.height(font) + 4, 3, alpha(GuiUx.accent(), 0.2F));
            }
            UxRender.text(font, x + 14, ty, shown, alpha(UxRender.TEXT, 0.9F));
            if (focused && System.currentTimeMillis() / 530 % 2 == 0) {
                float cx = x + 14 + UxRender.width(font, shown) + 1;
                float ch = UxRender.height(UxRender.LIGHT18);
                UxRender.rect(cx, fy + (fh - ch) / 2.0F, 1.5F, ch, alpha(UxRender.TEXT, 0.8F));
            }
        }
        return fy + fh + 20;
    }

    /** SOCKS5 · SOCKS4 · HTTP. */
    private void segmented(float x, float y) {
        ProxyType[] types = ProxyType.values();
        float h = 42, inset = 3, pad = 22;
        float total = 2 * inset;
        for (ProxyType t : types) {
            total += UxRender.width(UxRender.LIGHT18, t.label()) + 2 * pad;
        }
        UxRender.round(x, y, total, h, ProxyUi.pill(h), 0xFFF0F1F4);
        float ox = x + inset;
        float inner = h - 2 * inset;
        for (ProxyType t : types) {
            float ow = UxRender.width(UxRender.LIGHT18, t.label()) + 2 * pad;
            boolean on = t == this.type;
            if (on) {
                UxRender.shadow(ox, y + inset, ow, inner, ProxyUi.pill(inner), 4, 1, 0.12F);
                UxRender.round(ox, y + inset, ow, inner, ProxyUi.pill(inner), 0xFFFFFFFF);
            } else if (this.over(ox, y, ow, h)) {
                UxRender.round(ox, y + inset, ow, inner, ProxyUi.pill(inner), 0x0F000000);
            }
            UxRender.text(on ? UxRender.MEDIUM20 : UxRender.LIGHT18, ox + pad, y + (h - UxRender.height(UxRender.LIGHT18)) / 2.0F, t.label(),
                    alpha(UxRender.TEXT, on ? 0.9F : 0.55F));
            this.hits.add(new Hit(ox, y, ow, h, () -> this.pickType(t)));
            ox += ow;
        }
    }

    private void pickType(ProxyType t) {
        if (t == this.type) {
            return;
        }
        String port = this.text[PORT].toString();
        if (port.isEmpty() || port.equals(String.valueOf(this.type.defaultPort()))) {
            this.text[PORT].setLength(0);
            this.text[PORT].append(t.defaultPort());
        }
        this.type = t;
        if (!this.visible(this.focus)) {
            this.focus = -1;
        }
        this.edited();
    }

    /** The on/off switch. */
    private void toggle(float x, float y, boolean on, Runnable flip) {
        float w = 52, h = 30;
        int track = on ? GuiUx.accent() : 0xFFD5D8DE;
        UxRender.round(x, y, w, h, GuiUx.six() ? h / 2.0F : 6, track);
        float knob = h - 6;
        float kx = on ? x + w - 3 - knob : x + 3;
        UxRender.round(kx, y + 3, knob, knob, GuiUx.six() ? knob / 2.0F : 4, 0xFFFFFFFF);
        this.hits.add(new Hit(x - 6, y - 6, w + 12, h + 12, flip));
    }

    private void button(float x, float y, float w, float h, String label, boolean primary, boolean enabled, Runnable action) {
        boolean over = enabled && this.over(x, y, w, h);
        int bg = primary ? GuiUx.accent() : 0xFFF0F1F4;
        if (over) {
            bg = UxRender.mix(bg, 0xFF000000, primary ? 0.08F : 0.05F);
        }
        UxRender.round(x, y, w, h, ProxyUi.pill(h), alpha(bg, enabled ? 1.0F : 0.5F));
        UxRender.Font font = UxRender.LIGHT18;
        UxRender.textCentered(font, x + w / 2.0F, y + (h - UxRender.height(font)) / 2.0F, label,
                primary ? 0xFFFFFFFF : alpha(UxRender.TEXT, enabled ? 0.85F : 0.4F));
        if (enabled) {
            this.hits.add(new Hit(x, y, w, h, action));
        }
    }

    private void closeButton(float cx, float cy) {
        boolean over = this.over(cx - 16, cy - 16, 32, 32);
        UxIcons.CROSS.draw(cx, cy, 14, alpha(UxRender.TEXT, over ? 0.8F : 0.5F));
        this.hits.add(new Hit(cx - 16, cy - 16, 32, 32, this::close));
    }

    /** Wrapped text from (x, y); returns the y under it. */
    private float paragraph(float x, float y, float width, String text) {
        UxRender.Font font = UxRender.LIGHT14;
        float lineH = UxRender.height(font) + 6;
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
        for (String l : lines) {
            UxRender.text(font, x, y, l, alpha(UxRender.TEXT, 0.5F));
            y += lineH;
        }
        return y;
    }
}
