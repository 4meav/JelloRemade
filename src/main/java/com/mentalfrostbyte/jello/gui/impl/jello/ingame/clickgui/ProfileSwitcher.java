package com.mentalfrostbyte.jello.gui.impl.jello.ingame.clickgui;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.gui.base.animations.Spring;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxIcons;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.pill.StatusPill;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight.PaletteIndex;
import com.mentalfrostbyte.jello.hud.HudLayout;
import com.mentalfrostbyte.jello.hud.HudLayoutStore;
import com.mentalfrostbyte.jello.hud.HudState;
import com.mentalfrostbyte.jello.hud.SigmaHudElement;
import com.mentalfrostbyte.jello.managers.ProfileManager;
import com.mentalfrostbyte.jello.managers.util.profile.Profile;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

import static com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender.alpha;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;

/**
 * The profile switcher at the top right of the ClickGUI: a white pill, "Profile  Mining", with a chevron, that opens
 * a Jello popover listing the profiles (a check on the current one, each profile's key in grey on the right). Picking
 * one switches to it with a "Profile: name" toast ({@link ProfileManager#switchTo}). It shows only while there are two
 * or more profiles, so a user with just the default profile sees the 1.16 ClickGUI.
 * <p>
 * It reads the profiles every frame, so a switch by key, palette or server rule shows at once. It sits 10 units from
 * the top right and keeps clear of the watermark and the UX status pill: when the window is too narrow for both at
 * the top, it moves below them ({@link #place}). Sigma units are window pixels, so the GUI scale does not move it.
 * Open: a click on the pill. Close: a click on the pill or outside, a pick, or the mouse moving well away.
 */
public class ProfileSwitcher extends CustomGuiScreen {
    private static String label() {
        return JelloText.t("clickgui.profiles.pill", "Profile");
    }
    private static final int PILL_H = 30;
    private static final int TOP = 8;
    /** Distance from the window's right edge. */
    private static final int MARGIN = 10;
    /** Clearance kept from the watermark and the status pill. */
    private static final int GAP = 8;
    private static final int LIST_GAP = 6;
    private static final int HEADER_H = 34;
    private static final int ROW_H = 32;
    private static final int PAD = 6;
    private static final int CLOSE_DISTANCE = 60;
    /** The Jello watermark's box (1.16 blit size) and the status pill's reserved width ({@link StatusPill#size()}). */
    private static final int WATERMARK_W = 170;
    private static final int WATERMARK_H = 104;
    /**
     * The status pill's slot is reserved at least this tall (a popup with a detail line), so a narrow window's switcher
     * does not bob as the pill grows and shrinks; the slot is the pill's whole 460-wide box, so it stays put when the
     * pill pops in.
     */
    private static final int STATUS_PILL_MIN_H = 46;

    private final Spring presence = new Spring(Spring.BOUNCY);
    private final Spring pillHover = new Spring(Spring.QUICK);
    private final Spring pillWidth = new Spring(Spring.GENTLE).precision(0.25F);
    private final Spring top = new Spring(Spring.GENTLE).precision(0.25F);
    private final Spring rowHover = new Spring(Spring.QUICK);
    /** The hovered row as a float index, so the highlight glides from row to row. */
    private final Spring hoverIndex = new Spring(Spring.QUICK);
    private boolean open;
    private int mouseX = -1;
    private int mouseY = -1;
    private float scroll;
    private List<Row> rows = List.of();
    private int hoveredRow = -1;

    // Layout in parent units, recomputed every update.
    private float pillX;
    private float pillY;
    private float pillW;
    private float listX;
    private float listY;
    private float listW;
    private float listH;
    private int visibleRows;

    private record Row(String name, @Nullable String key, boolean current) {
    }

    private ProfileSwitcher(CustomGuiScreen parent) {
        super(parent, "profileSwitcher", 0, TOP, 0, PILL_H);
        this.pillWidth.snapTo(this.contentWidth());
        this.top.snapTo(TOP);
        this.layout();
        this.onClick((screen, mouseButton) -> {
            if (mouseButton == 0) {
                this.clicked(this.mouseX - parent.method13271(), this.mouseY - parent.method13272());
            }
        });
    }

    /** A switcher for {@code parent} (the ClickGUI), or null while there are fewer than two profiles. */
    public static @Nullable ProfileSwitcher create(CustomGuiScreen parent) {
        return wanted() ? new ProfileSwitcher(parent) : null;
    }

    /** True while there are two or more profiles (the switcher is shown). */
    public static boolean wanted() {
        ProfileManager profiles = ProfileManager.current();
        return profiles != null && profiles.getAllConfigs().size() >= 2;
    }

    // =====================================================================================================
    // State
    // =====================================================================================================

    /** The current profile's name as the pill shows it. */
    public @Nullable String shownProfile() {
        ProfileManager profiles = ProfileManager.current();
        Profile current = profiles != null ? profiles.getCurrentConfig() : null;
        return current != null ? current.profileName : null;
    }

    public boolean isOpen() {
        return this.open;
    }

    public void setOpen(boolean open) {
        if (open && !this.open) {
            this.scroll = 0;
            this.rowHover.snapTo(0.0F);
        }
        this.open = open;
        this.presence.setTarget(open ? 1.0F : 0.0F, open ? Spring.BOUNCY : Spring.SNAPPY);
    }

    /** True once the pill has moved and grown to its place (for the dev harness). */
    public boolean isSettled() {
        return this.top.isSettled() && this.pillWidth.isSettled();
    }

    /** The pill's x, y, width, height in window units (for the dev harness). */
    public int[] pillBounds() {
        CustomGuiScreen parent = this.getParent();
        return new int[]{parent.method13271() + Math.round(this.pillX), parent.method13272() + Math.round(this.pillY), Math.round(this.pillW), PILL_H};
    }

    /** The middle of the pill, in window units (for the dev harness). */
    public int[] pillCenter() {
        CustomGuiScreen parent = this.getParent();
        return new int[]{parent.method13271() + Math.round(this.pillX + this.pillW / 2), parent.method13272() + Math.round(this.pillY + PILL_H / 2.0F)};
    }

    /** The middle of the list row of {@code name}, in window units, or null when it is not in the list. */
    public int @Nullable [] rowCenter(String name) {
        for (int i = 0; i < this.rows.size(); i++) {
            if (this.rows.get(i).name().equals(name)) {
                CustomGuiScreen parent = this.getParent();
                return new int[]{parent.method13271() + Math.round(this.listX + this.listW / 2),
                        parent.method13272() + Math.round(this.rowTop(i) + ROW_H / 2.0F)};
            }
        }
        return null;
    }

    private void readRows() {
        ProfileManager profiles = ProfileManager.current();
        if (profiles == null) {
            this.rows = List.of();
            return;
        }
        var keys = Client.getInstance().moduleManager != null ? Client.getInstance().moduleManager.getKeyManager() : null;
        List<Row> rows = new ArrayList<>();
        for (Profile profile : profiles.getAllConfigs()) {
            String key = keys != null ? PaletteIndex.keyLabel(keys.getKeybindForProfile(profile.profileName)) : null;
            rows.add(new Row(profile.profileName, key, profile == profiles.getCurrentConfig()));
        }
        this.rows = rows;
    }

    // =====================================================================================================
    // Layout
    // =====================================================================================================

    private float contentWidth() {
        String name = this.shownProfile();
        float width = 16 + width(UxRender.LIGHT14, label()) + 6 + width(UxRender.LIGHT18, name == null ? "" : name) + 12 + 12 + 14;
        return Math.max(130, Math.min(300, width));
    }

    private float listContentWidth() {
        float names = 0;
        float keys = 0;
        for (Row row : this.rows) {
            names = Math.max(names, width(UxRender.LIGHT18, row.name()));
            if (row.key() != null) {
                keys = Math.max(keys, width(UxRender.LIGHT14, row.key()) + 20);
            }
        }
        return Math.max(190, Math.min(340, 40 + names + keys + 18));
    }

    private float rowTop(int index) {
        return this.listY + HEADER_H + index * ROW_H - this.scroll;
    }

    private void layout() {
        CustomGuiScreen parent = this.getParent();
        int screenW = parent.getWidthA();
        int screenH = parent.getHeightA();
        this.readRows();
        this.pillWidth.setTarget(this.contentWidth());
        this.pillW = this.pillWidth.get();
        int[] at = place(screenW, Math.round(this.pillW), PILL_H, reserved(screenW, screenH));
        this.top.setTarget(at[1]);
        this.pillX = at[0];
        this.pillY = this.top.get();

        this.listW = Math.max(this.pillW, this.listContentWidth());
        this.listX = Math.max(MARGIN, this.pillX + this.pillW - this.listW);
        this.listY = this.pillY + PILL_H + LIST_GAP;
        int room = (int) ((screenH - MARGIN - this.listY - HEADER_H - PAD) / ROW_H);
        this.visibleRows = Math.max(1, Math.min(this.rows.size(), room));
        this.listH = HEADER_H + this.visibleRows * ROW_H + PAD;
        this.scroll = Math.max(0, Math.min(this.scroll, (this.rows.size() - this.visibleRows) * ROW_H));

        float left = Math.min(this.pillX, this.listX);
        this.setXA(Math.round(left));
        this.setYA(Math.round(this.pillY));
        this.setWidthA(Math.round(Math.max(this.pillX + this.pillW, this.listX + this.listW) - left));
        this.setHeightA(Math.round(this.open ? PILL_H + LIST_GAP + this.listH : PILL_H));
    }

    /**
     * Where a pill of {@code width} x {@code height} goes: {@link #MARGIN} from the top right of a window
     * {@code screenW} wide, moved down below every reserved box (x, y, width, height) it would come within
     * {@link #GAP} of.
     */
    static int[] place(int screenW, int width, int height, List<int[]> reserved) {
        int x = Math.max(MARGIN, screenW - MARGIN - width);
        int y = TOP;
        for (int pass = 0; pass <= reserved.size(); pass++) {
            boolean moved = false;
            for (int[] box : reserved) {
                if (x < box[0] + box[2] + GAP && x + width + GAP > box[0] && y < box[1] + box[3] + GAP && y + height + GAP > box[1]) {
                    y = box[1] + box[3] + GAP;
                    moved = true;
                }
            }
            if (!moved) {
                break;
            }
        }
        return new int[]{x, y};
    }

    /** The watermark's box (centred while the debug screen is open, as the watermark does) and the status pill's slot. */
    private static List<int[]> reserved(int screenW, int screenH) {
        List<int[]> boxes = new ArrayList<>();
        boxes.add(new int[]{HudState.isDebugOpen() ? screenW / 2 - WATERMARK_W / 2 : 0, 0, WATERMARK_W, WATERMARK_H});
        StatusPill pill = StatusPill.INSTANCE;
        HudLayout layout = HudLayoutStore.get(pill);
        if (pill.isVisible() && layout.shown()) {
            SigmaHudElement.Size size = pill.size();
            int height = Math.max(STATUS_PILL_MIN_H, size.height());
            boxes.add(new int[]{layout.resolveX(screenW, size.width()), layout.resolveY(screenH, height), size.width(), height});
        }
        return boxes;
    }

    // =====================================================================================================
    // Input
    // =====================================================================================================

    private boolean inPill(float x, float y) {
        return x >= this.pillX && x <= this.pillX + this.pillW && y >= this.pillY && y <= this.pillY + PILL_H;
    }

    private boolean inList(float x, float y) {
        return this.open && x >= this.listX && x <= this.listX + this.listW && y >= this.listY && y <= this.listY + this.listH;
    }

    private int rowAt(float x, float y) {
        if (!this.inList(x, y) || y < this.listY + HEADER_H || y >= this.listY + HEADER_H + this.visibleRows * ROW_H) {
            return -1;
        }
        int index = (int) Math.floor((y - this.listY - HEADER_H + this.scroll) / ROW_H);
        return index >= 0 && index < this.rows.size() ? index : -1;
    }

    private void clicked(float x, float y) {
        if (this.inPill(x, y)) {
            this.setOpen(!this.open);
            return;
        }
        int index = this.rowAt(x, y);
        if (index < 0) {
            return;
        }
        Row row = this.rows.get(index);
        this.setOpen(false);
        ProfileManager profiles = ProfileManager.current();
        if (profiles != null && !row.current()) {
            profiles.switchTo(row.name(), "ClickGUI");
        }
    }

    @Override
    public boolean method13114(int mouseX, int mouseY) {
        float x = mouseX - this.getParent().method13271();
        float y = mouseY - this.getParent().method13272();
        return this.inPill(x, y) || this.inList(x, y);
    }

    @Override
    public void setFocused(boolean focused) {
        super.setFocused(focused);
        if (!focused && this.open) {
            // The parent unfocuses every child a click missed: a click outside closes the list.
            this.setOpen(false);
        }
    }

    @Override
    public void voidEvent3(float scroll) {
        super.voidEvent3(scroll);
        float x = this.mouseX - this.getParent().method13271();
        float y = this.mouseY - this.getParent().method13272();
        if (this.inList(x, y) && this.rows.size() > this.visibleRows) {
            this.scroll = Math.max(0, Math.min(this.scroll - Math.signum(scroll) * ROW_H, (this.rows.size() - this.visibleRows) * ROW_H));
        }
    }

    @Override
    public void updatePanelDimensions(int mouseX, int mouseY) {
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        this.layout();
        float x = mouseX - this.getParent().method13271();
        float y = mouseY - this.getParent().method13272();
        if (this.open) {
            float dx = Math.max(0, Math.max(this.listX - x, x - (this.listX + this.listW)));
            float dy = Math.max(0, Math.max(this.pillY - y, y - (this.listY + this.listH)));
            if (dx > CLOSE_DISTANCE || dy > CLOSE_DISTANCE) {
                this.setOpen(false);
            }
        }
        this.pillHover.setTarget(this.inPill(x, y) ? 1.0F : 0.0F);
        int row = this.rowAt(x, y);
        if (row >= 0) {
            if (this.rowHover.get() < 0.05F) {
                this.hoverIndex.snapTo(row);
            } else {
                this.hoverIndex.setTarget(row);
            }
        }
        this.hoveredRow = row;
        this.rowHover.setTarget(row >= 0 ? 1.0F : 0.0F);
        super.updatePanelDimensions(mouseX, mouseY);
    }

    @Override
    public void onClick2(int mouseX, int mouseY, int mouseButton) {
        // The release decides the click: use its position, not the last frame's.
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        super.onClick2(mouseX, mouseY, mouseButton);
    }

    // =====================================================================================================
    // Drawing
    // =====================================================================================================

    @Override
    public void draw(float partialTicks) {
        float a = Math.max(0.0F, Math.min(1.0F, partialTicks));
        this.drawPill(a);
        float p = this.presence.get();
        if (p > 0.01F) {
            this.drawList(p, a);
        }
        super.draw(partialTicks);
    }

    private void drawPill(float a) {
        float x = this.pillX;
        float y = this.pillY;
        float w = this.pillW;
        float r = PILL_H / 2.0F;
        float hover = Math.max(0, Math.min(1, Math.max(this.pillHover.get(), this.presence.get01())));
        GuiUx.dropShadow(x, y, w, PILL_H, r, 16, 4, (0.12F + 0.06F * hover) * a);
        GuiUx.round(x, y, w, PILL_H, r, alpha(UxRender.mix(UxRender.WHITE, accent(), 0.035F * hover), a));

        float chevronX = x + w - 18;
        UxRender.clip(x, y, w - 30, PILL_H);
        float tx = x + 16;
        int h18 = UxRender.height(UxRender.LIGHT18);
        int h14 = UxRender.height(UxRender.LIGHT14);
        float y18 = y + (PILL_H - h18) / 2.0F + 1;
        // Same baseline for both sizes (the Jello fonts' descent is about a fifth of their height).
        float y14 = y18 + (h18 - h14) * 0.8F;
        text(UxRender.LIGHT14, tx, y14, label(), alpha(UxRender.TEXT, 0.45F * a));
        tx += width(UxRender.LIGHT14, label()) + 6;
        String name = this.shownProfile();
        fitted(UxRender.LIGHT18, tx, y18, name == null ? "" : name, chevronX - 12 - tx, alpha(UxRender.TEXT, 0.85F * a));
        UxRender.unclip();

        this.drawChevron(chevronX, y + PILL_H / 2.0F, 180.0F * this.presence.get(), alpha(UxRender.TEXT, (0.45F + 0.2F * hover) * a));
    }

    /** A drawn chevron pointing down, turned by {@code degrees} (180 points it up). */
    private void drawChevron(float cx, float cy, float degrees, int color) {
        double angle = Math.toRadians(degrees);
        float cos = (float) Math.cos(angle);
        float sin = (float) Math.sin(angle);
        float[] shape = {-4.5F, -2.0F, 0.0F, 2.5F, 4.5F, -2.0F};
        float[] points = new float[shape.length];
        for (int i = 0; i < shape.length; i += 2) {
            points[i] = cx + shape[i] * cos - shape[i + 1] * sin;
            points[i + 1] = cy + shape[i] * sin + shape[i + 1] * cos;
        }
        GuiUx.polyline(points, 1.6F, color);
    }

    private void drawList(float p, float a) {
        float fade = Math.max(0, Math.min(1, p)) * a;
        float x = this.listX;
        float y = this.listY;
        float w = this.listW;
        float h = this.listH;
        // Grows out of the pill's corner like the other Jello popovers: scale from the top right with the spring.
        float scale = 0.9F + 0.1F * p;
        float radius = GuiUx.six() ? GuiUx.radius("menu") : 12.0F;
        float originX = this.pillX + this.pillW;
        GL11.glPushMatrix();
        GL11.glTranslatef(originX, y, 0);
        GL11.glScalef(scale, scale, 1);
        GL11.glTranslatef(-originX, -y, 0);

        GuiUx.dropShadow(x, y, w, h, radius, 22, 6, 0.14F * fade);
        GuiUx.round(x, y, w, h, radius, alpha(GuiUx.six() ? GuiUx.palette().surface() : UxRender.WHITE, fade));
        text(UxRender.LIGHT14, x + 16, y + (HEADER_H - UxRender.height(UxRender.LIGHT14)) / 2.0F + 1, JelloText.t("clickgui.profiles.title", "Profiles"), alpha(UxRender.TEXT, 0.45F * fade));
        if (this.rows.size() > this.visibleRows) {
            String more = JelloText.t("clickgui.profiles.scrollMore", "Scroll for {0} more", this.rows.size() - this.visibleRows);
            text(UxRender.LIGHT14, x + w - 16 - width(UxRender.LIGHT14, more), y + (HEADER_H - UxRender.height(UxRender.LIGHT14)) / 2.0F + 1,
                    more, alpha(UxRender.TEXT, 0.3F * fade));
        }
        GuiUx.hairline(x + 12, y + HEADER_H - 1, w - 24, alpha(UxRender.TEXT, 0.08F * fade));

        float rowsTop = y + HEADER_H;
        UxRender.clip(x, rowsTop, w, this.visibleRows * ROW_H);
        float hover = this.rowHover.get01();
        if (hover > 0.01F) {
            float hy = rowsTop + this.hoverIndex.get() * ROW_H - this.scroll;
            GuiUx.round(x + PAD, hy + 2, w - 2 * PAD, ROW_H - 4, 8, alpha(accent(), 0.09F * hover * fade));
        }
        int h18 = UxRender.height(UxRender.LIGHT18);
        int h14 = UxRender.height(UxRender.LIGHT14);
        for (int i = 0; i < this.rows.size(); i++) {
            Row row = this.rows.get(i);
            float ry = this.rowTop(i);
            if (ry + ROW_H < rowsTop || ry > rowsTop + this.visibleRows * ROW_H) {
                continue;
            }
            if (i > 0) {
                GuiUx.hairline(x + 40, ry, w - 56, alpha(UxRender.TEXT, 0.05F * fade));
            }
            float cy = ry + ROW_H / 2.0F;
            if (row.current()) {
                GuiUx.draw(c -> UxIcons.CHECK.draw(c, x + 22, cy, 14, alpha(accent(), fade)));
            }
            float y18 = ry + (ROW_H - h18) / 2.0F + 1;
            float keyWidth = row.key() != null ? width(UxRender.LIGHT14, row.key()) : 0;
            int nameColor = row.current() ? UxRender.mix(UxRender.TEXT, accent(), 0.75F) : UxRender.TEXT;
            fitted(UxRender.LIGHT18, x + 40, y18, row.name(), w - 40 - 16 - (keyWidth > 0 ? keyWidth + 14 : 0),
                    alpha(nameColor, (row.current() ? 0.95F : 0.8F) * fade));
            if (row.key() != null) {
                text(UxRender.LIGHT14, x + w - 16 - keyWidth, y18 + (h18 - h14) * 0.8F, row.key(), alpha(UxRender.TEXT, 0.38F * fade));
            }
        }
        UxRender.unclip();
        GL11.glPopMatrix();
    }

    private static int accent() {
        return GuiUx.six() ? GuiUx.accent() : UxRender.ACCENT;
    }

    private static void text(UxRender.Font font, float x, float y, String text, int color) {
        GuiUx.text(font.tt(), x, y, text, color);
    }

    private static float width(UxRender.Font font, String text) {
        return GuiUx.width(font.tt(), text);
    }

    private static void fitted(UxRender.Font font, float x, float y, String text, float maxWidth, int color) {
        text(font, x, y, GuiUx.fit(font.tt(), text, maxWidth), color);
    }
}
