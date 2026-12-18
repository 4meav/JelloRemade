package com.mentalfrostbyte.jello.module.impl.misc.b5chat;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.gui.ui6.vanilla.VanillaUi;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.ui6.ShadowStyle;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.ActiveTextCollector;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import com.mentalfrostbyte.compat.MthCompat;
import com.mentalfrostbyte.compat.ScreenCompat;

/**
 * What Chat Tabs and Coord Guard draw on the chat screen (board 05): the tabs with unread counts and the search above
 * the chat, the menu of a clicked coordinate link, and Coord Guard's warning over the input. Board 05b: the + tab opens
 * the tab editor ({@link ChatTabEditor}), and a right-clicked tab its menu (Edit…, Move left, Move right, Remove tab). Drawn from Fabric's screen
 * events; input comes from {@code ChatScreenTabsMixin}. Board pixels are 1.75 per GUI unit ({@link #K}), as boards 06 and 10.
 */
public final class ChatScreenUi {
    private static final float K = 1.0F / 1.75F;
    private static final float TAB_TEXT = 15.0F * K;
    private static final float TAB_PAD_X = 12.0F * K;
    private static final float TAB_PAD_Y = 6.0F * K;
    private static final float TAB_GAP = 6.0F * K;
    private static final float ROW_GAP = 12.0F * K;
    private static final float BADGE_TEXT = 12.0F * K;
    private static final float BADGE_PAD = 6.0F * K;
    private static final float BADGE_GAP = 6.0F * K;
    private static final float SEARCH_W = 250.0F * K;
    private static final float SEARCH_H = 34.0F * K;
    private static final float SEARCH_PAD = 12.0F * K;
    private static final float SEARCH_ICON = 17.0F * K;
    private static final float POP_W = 220.0F * K;
    private static final float MENU_W = 170.0F * K;
    private static final float MENU_TEXT = 15.0F * K;
    private static final float MENU_GAP = 6.0F * K;
    /** Where the editor card sits: its left edge, and how far its bottom is above the tabs (board 05b). */
    private static final float EDITOR_X = 2.0F + 220.0F * K;
    private static final float EDITOR_GAP = 26.0F * K;
    private static final int RED = 0xFFE5484D;
    private static final float POP_PAD = 6.0F * K;
    private static final float ITEM_TEXT = 16.0F * K;
    private static final float ITEM_PAD_X = 10.0F * K;
    private static final float ITEM_PAD_Y = 7.0F * K;
    private static final float BANNER_TEXT = 15.0F * K;
    private static final float BANNER_PAD_X = 12.0F * K;
    private static final float BANNER_PAD_Y = 7.0F * K;
    private static final int MAX_QUERY = 40;

    private static boolean installed;
    private static boolean typing;
    private static @Nullable Popup popup;
    private static @Nullable ChatTabEditor editor;
    /** The message Coord Guard is holding back, while the input still holds it. */
    private static @Nullable String warning;
    /** The message the player chose to send anyway. */
    private static @Nullable String confirmed;
    private static final List<Hit> hits = new ArrayList<>();
    /** The tabs drawn last frame, for a right-click: tab index and box. */
    private static final List<TabHit> tabHits = new ArrayList<>();

    private ChatScreenUi() {
    }

    private record Hit(float x, float y, float w, float h, Runnable run) {
        boolean contains(double px, double py) {
            return px >= this.x && px < this.x + this.w && py >= this.y && py < this.y + this.h;
        }
    }

    private record TabHit(int index, float x, float y, float w, float h) {
        boolean contains(double px, double py) {
            return px >= this.x && px < this.x + this.w && py >= this.y && py < this.y + this.h;
        }
    }

    private record Item(String label, @Nullable String hint, boolean enabled, boolean danger, Runnable run) {
        Item(String label, @Nullable String hint, boolean enabled, Runnable run) {
            this(label, hint, enabled, false, run);
        }
    }

    private static final class Popup {
        final float clickX;
        final float clickY;
        final List<Item> items;
        final float width;
        final float textSize;
        /** Opens upward from the click (a tab's menu, over the chat) rather than below it. */
        final boolean above;
        int picked;
        float x;
        float y;
        float itemH;

        Popup(List<Item> items, float clickX, float clickY, float width, float textSize, boolean above) {
            this.items = items;
            this.clickX = clickX;
            this.clickY = clickY;
            this.width = width;
            this.textSize = textSize;
            this.above = above;
        }

        /** A coordinate link's menu (board 05). */
        static Popup link(BlockPos pos, float clickX, float clickY) {
            boolean jello = Client.getInstance().clientMode == ClientMode.JELLO;
            return new Popup(List.of(
                    new Item(JelloText.t("b5chat.link.waypoint", "Add waypoint"), "↵", true, () -> ChatLinks.addWaypoint(pos)),
                    new Item(JelloText.t("b5chat.link.atlas", "Show on Atlas"), null, true, () -> ChatLinks.showOnAtlas(pos)),
                    new Item(JelloText.t("b5chat.link.copy", "Copy"), null, true, () -> ChatLinks.copy(pos)),
                    jello ? new Item(JelloText.t("b5chat.link.go", "Go there"), null, true, () -> ChatLinks.goThere(pos))
                            : new Item(JelloText.t("b5chat.link.goJello", "Go there · Jello only"), null, false, () -> { })),
                    clickX, clickY, POP_W, ITEM_TEXT, false);
        }

        /** A tab's right-click menu (board 05b), opening upward from the tab. */
        static Popup tab(int index, float tabX, float tabY) {
            return new Popup(List.of(
                    new Item(JelloText.t("b5chat.menu.edit", "Edit…"), null, true, () -> editor = ChatTabEditor.edit(index)),
                    new Item(JelloText.t("b5chat.menu.left", "Move left"), null, ChatTabs.canMove(index, -1), () -> ChatTabs.move(index, -1)),
                    new Item(JelloText.t("b5chat.menu.right", "Move right"), null, ChatTabs.canMove(index, 1), () -> ChatTabs.move(index, 1)),
                    new Item(JelloText.t("b5chat.menu.remove", "Remove tab"), null, true, true, () -> ChatTabs.remove(index))),
                    tabX, tabY - MENU_GAP, MENU_W, MENU_TEXT, true);
        }

        int itemAt(double px, double py) {
            if (px < this.x + POP_PAD || px >= this.x + this.width - POP_PAD) {
                return -1;
            }
            int i = (int) Math.floor((py - this.y - POP_PAD) / this.itemH);
            return py >= this.y + POP_PAD && i >= 0 && i < this.items.size() ? i : -1;
        }
    }

    private record Style(Ui6Font face, int tab, int tabOn, int tabOnInk, float tabRadius, int badge, float badgeRadius,
                         float searchRadius, int pop, float popRadius, int popInk, int itemHi, int itemHiInk, float itemRadius,
                         int off, int banner, float bannerRadius, int add) {
        static Style now() {
            return VanillaUi.six()
                    ? new Style(Ui6Context.medium(), 0x9E14161C, 0xFFFFFFFF, 0xFF1B1E23, 14.0F * K, 0xFF3D99F6, 8.0F * K,
                    17.0F * K, 0xFFFFFFFF, 10.0F * K, 0xFF1B1E23, 0xFFE4F0FD, 0xFF1B1E23, 6.0F * K, 0xFF9AA1AC, 0xFFF5A524, 8.0F * K, 0xFF3D99F6)
                    : new Style(Ui6Context.light(), 0x80000000, 0xFF3B99FD, 0xFFFFFFFF, 0.0F, 0x4DFFFFFF, 2.0F * K,
                    0.0F, 0xFFFEFEFE, 3.0F * K, 0xFF1B1E23, 0xFF3B99FD, 0xFFFFFFFF, 0.0F, 0xFF9AA1AC, 0xFFFFAA55, 0.0F, 0xFF3B99FD);
        }
    }

    static void install() {
        if (installed) {
            return;
        }
        installed = true;
        ScreenEvents.AFTER_INIT.register((mc, screen, width, height) -> {
            if (screen instanceof ChatScreen chat) {
                ScreenCompat.afterExtract(chat).register((s, graphics, mouseX, mouseY, delta) -> draw(chat, graphics, mouseX, mouseY));
                ScreenEvents.remove(chat).register(s -> closed());
            }
        });
    }

    /** Closes the tab editor (its Cancel, Esc, or after Add tab / Save). */
    static void closeEditor() {
        editor = null;
    }

    private static void closed() {
        typing = false;
        popup = null;
        editor = null;
        tabHits.clear();
        warning = null;
        confirmed = null;
        hits.clear();
        ChatTabs.search("");
    }

    /**
     * A line's width as it shows on the chat screen. The canvas measures at the GUI size rounded to whole pixels, but
     * VanillaUi scales it up and draws at the window's size: at 13 to 15 board px that is a few percent off, enough to put
     * a caret a space past the text. This measures at the size drawn.
     */
    static float width(Ui6Font font, String text, float size) {
        com.mojang.blaze3d.platform.Window window = Minecraft.getInstance().getWindow();
        float scale = (float) window.getWidth() / Math.max(1, window.getGuiScaledWidth());
        return font.width(text, size, Math.max(1.0F, scale));
    }

    private static @Nullable String input(ChatScreen screen) {
        return screen instanceof ChatView.Input input ? input.sigma$input().getValue() : null;
    }

    // ------------------------------------------------------------------------------------------------ drawing

    private static void draw(ChatScreen screen, GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        hits.clear();
        tabHits.clear();
        boolean tabs = ChatTabs.on() != null;
        if (!tabs) {
            editor = null;
        }
        String text = input(screen);
        if (warning != null && (CoordGuard.on() == null || !warning.equals(text))) {
            warning = null;
        }
        if (!tabs && popup == null && warning == null) {
            return;
        }
        Style st = Style.now();
        VanillaUi.draw(graphics, c -> {
            if (tabs) {
                float rowY = row(c, st, screen);
                if (editor != null) {
                    editor.draw(c, EDITOR_X, rowY - EDITOR_GAP, screen.width);
                }
            }
            if (warning != null) {
                banner(c, st, screen);
            }
            if (popup != null) {
                popup(c, st, screen, popup, mouseX, mouseY);
            }
        });
    }

    /** The tabs, left over the chat, then the + tab, and the search right-aligned to the chat's right edge; the row's top. */
    private static float row(Ui6Canvas c, Style st, ChatScreen screen) {
        Minecraft mc = Minecraft.getInstance();
        Options options = mc.options;
        double scale = options.chatScale().get();
        int maxWidth = Mth.ceil(ChatComponent.getWidth(options.chatWidth().get()) / scale);
        float right = (float) ((maxWidth + 12) * scale);
        int entry = (int) (9.0 * (options.chatLineSpacing().get() + 1.0));
        int bottom = Mth.floor((screen.height - 40) / scale);
        int lines = mc.gui.hud.getChat() instanceof ChatView view ? view.sigma$shownLines() : 0;
        float chatTop = (float) ((bottom - lines * entry) * scale);
        float lineH = c.lineHeight(st.face(), TAB_TEXT);
        float rowH = TAB_PAD_Y * 2.0F + lineH;
        float rowY = chatTop - ROW_GAP - Math.max(rowH, SEARCH_H) / 2.0F - rowH / 2.0F;

        float x = 2.0F;
        List<ChatTabs.Tab> tabs = ChatTabs.tabs();
        int active = ChatTabs.active();
        for (int i = 0; i < tabs.size(); i++) {
            String label = ChatTabs.label(tabs.get(i));
            int unread = ChatTabs.unread(i);
            boolean on = i == active;
            float textW = c.textWidth(st.face(), label, TAB_TEXT);
            String count = unread > 99 ? "99+" : Integer.toString(unread);
            float badgeW = unread > 0 ? BADGE_PAD * 2.0F + c.textWidth(st.face(), count, BADGE_TEXT) : 0.0F;
            float w = TAB_PAD_X * 2.0F + textW + (unread > 0 ? BADGE_GAP + badgeW : 0.0F);
            c.roundRect(x, rowY, w, rowH, Math.min(st.tabRadius(), rowH / 2.0F), on ? st.tabOn() : st.tab());
            c.text(st.face(), label, x + TAB_PAD_X, rowY + TAB_PAD_Y, TAB_TEXT, on ? st.tabOnInk() : 0xFFFFFFFF, Ui6Canvas.Align.LEFT);
            if (unread > 0) {
                float badgeH = c.lineHeight(st.face(), BADGE_TEXT);
                float bx = x + TAB_PAD_X + textW + BADGE_GAP;
                float by = rowY + (rowH - badgeH) / 2.0F;
                c.roundRect(bx, by, badgeW, badgeH, st.badgeRadius(), st.badge());
                c.text(st.face(), count, bx + badgeW / 2.0F, by, BADGE_TEXT, 0xFFFFFFFF, Ui6Canvas.Align.CENTER);
            }
            int tab = i;
            hits.add(new Hit(x, rowY, w, rowH, () -> {
                typing = false;
                ChatTabs.select(tab);
            }));
            tabHits.add(new TabHit(i, x, rowY, w, rowH));
            x += w + TAB_GAP;
        }

        float addW = TAB_PAD_X * 2.0F + c.textWidth(st.face(), "+", TAB_TEXT);
        c.roundRect(x, rowY, addW, rowH, Math.min(st.tabRadius(), rowH / 2.0F), st.add());
        c.text(st.face(), "+", x + addW / 2.0F, rowY + TAB_PAD_Y, TAB_TEXT, 0xFFFFFFFF, Ui6Canvas.Align.CENTER);
        hits.add(new Hit(x, rowY, addW, rowH, () -> {
            typing = false;
            editor = ChatTabEditor.create();
        }));
        x += addW + TAB_GAP;

        float sx = Math.max(x, right - SEARCH_W);
        float sy = rowY + rowH / 2.0F - SEARCH_H / 2.0F;
        float mid = sy + SEARCH_H / 2.0F;
        c.roundRect(sx, sy, SEARCH_W, SEARCH_H, st.searchRadius(), st.tab());
        float iconR = SEARCH_ICON / 2.0F;
        c.ring(sx + SEARCH_PAD + iconR, mid, iconR, 2.0F * K, 0xB3FFFFFF);
        float textX = sx + SEARCH_PAD + SEARCH_ICON + 8.0F * K;
        float textTop = mid - c.lineHeight(st.face(), TAB_TEXT) / 2.0F;
        String query = ChatTabs.query();
        if (query.isEmpty()) {
            c.text(st.face(), JelloText.t("b5chat.search", "Search chat"), textX, textTop, TAB_TEXT, 0x99FFFFFF, Ui6Canvas.Align.LEFT);
        } else {
            c.text(st.face(), query, textX, textTop, TAB_TEXT, 0xFFFFFFFF, Ui6Canvas.Align.LEFT);
        }
        if (typing) {
            float caretX = textX + (query.isEmpty() ? 0.0F : width(st.face(), query, TAB_TEXT));
            c.rect(caretX + 0.5F, textTop, 0.75F, c.lineHeight(st.face(), TAB_TEXT), 0xFFFFFFFF);
        }
        hits.add(new Hit(sx, sy, SEARCH_W, SEARCH_H, () -> typing = true));
        return rowY;
    }

    /** Coord Guard's bar, on top of the input box and as wide as it. */
    private static void banner(Ui6Canvas c, Style st, ChatScreen screen) {
        CoordGuard guard = CoordGuard.on();
        if (guard == null) {
            return;
        }
        float h = BANNER_PAD_Y * 2.0F + c.lineHeight(st.face(), BANNER_TEXT);
        float x = 2.0F;
        float w = screen.width - 4.0F;
        float y = screen.height - 14.0F - h;
        c.roundRect(x, y, w, h, st.bannerRadius(), st.banner());
        c.rect(x, y + h / 2.0F, w, h / 2.0F, st.banner());
        String title = JelloText.t("b5chat.guard.title", "This has your coordinates.");
        String ask = JelloText.t("b5chat.guard.ask", "Send to Server chat?");
        String keys = guard.partyCommand() != null
                ? JelloText.t("b5chat.guard.keys", "Enter send · Tab send to Party · Esc edit")
                : JelloText.t("b5chat.guard.keysNoParty", "Enter send · Esc edit");
        float tx = x + BANNER_PAD_X;
        float ty = y + BANNER_PAD_Y;
        int ink = 0xFF1A1A1A;
        tx += c.text(Ui6Context.medium(), title, tx, ty, BANNER_TEXT, ink, Ui6Canvas.Align.LEFT) + 4.0F * K;
        tx += c.text(st.face(), ask, tx, ty, BANNER_TEXT, ink, Ui6Canvas.Align.LEFT) + 12.0F * K;
        c.text(st.face(), keys, tx, ty, BANNER_TEXT, ink, Ui6Canvas.Align.LEFT);
    }

    private static void popup(Ui6Canvas c, Style st, ChatScreen screen, Popup p, int mouseX, int mouseY) {
        float lineH = c.lineHeight(st.face(), p.textSize);
        p.itemH = ITEM_PAD_Y * 2.0F + lineH;
        float h = POP_PAD * 2.0F + p.itemH * p.items.size();
        if (p.above) {
            p.x = MthCompat.clamp(p.clickX, 2.0F, screen.width - p.width - 2.0F);
            p.y = Math.max(2.0F, p.clickY - h);
        } else {
            p.x = MthCompat.clamp(p.clickX - 12.0F * K, 2.0F, screen.width - p.width - 2.0F);
            p.y = p.clickY + h > screen.height - 16.0F ? p.clickY - h - 12.0F : p.clickY;
        }
        int hover = p.itemAt(mouseX, mouseY);
        if (hover >= 0 && p.items.get(hover).enabled()) {
            p.picked = hover;
        }
        c.shadow(p.x, p.y, p.width, h, st.popRadius(), new ShadowStyle(0.0F, 4.0F * K, 24.0F * K, 0.0F, 0x59000000));
        c.roundRect(p.x, p.y, p.width, h, st.popRadius(), st.pop());
        for (int i = 0; i < p.items.size(); i++) {
            Item item = p.items.get(i);
            float iy = p.y + POP_PAD + i * p.itemH;
            boolean hi = i == p.picked && item.enabled();
            if (hi) {
                c.roundRect(p.x + POP_PAD, iy, p.width - POP_PAD * 2.0F, p.itemH, st.itemRadius(), st.itemHi());
            }
            // red on a filled highlight (Jello 5) would not read: white there, as the other items
            int ink = !item.enabled() ? st.off() : hi && st.itemHiInk() == 0xFFFFFFFF ? st.itemHiInk()
                    : item.danger() ? RED : hi ? st.itemHiInk() : st.popInk();
            c.text(st.face(), item.label(), p.x + POP_PAD + ITEM_PAD_X, iy + ITEM_PAD_Y, p.textSize, ink, Ui6Canvas.Align.LEFT);
            if (item.hint() != null) {
                c.text(st.face(), item.hint(), p.x + p.width - POP_PAD - ITEM_PAD_X, iy + ITEM_PAD_Y, p.textSize, ink, Ui6Canvas.Align.RIGHT);
            }
        }
    }

    // ------------------------------------------------------------------------------------------------ input

    /** A click on the chat screen: false when Chat Tabs took it. */
    public static boolean click(MouseButtonEvent event) {
        double x = event.x();
        double y = event.y();
        if (editor != null) {
            editor.click(x, y, event.button());
            return false;
        }
        if (popup != null) {
            Popup p = popup;
            popup = null;
            int i = p.itemAt(x, y);
            if (i >= 0 && p.items.get(i).enabled()) {
                p.items.get(i).run().run();
            }
            return false;
        }
        if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT && ChatTabs.on() != null) {
            for (TabHit tab : tabHits) {
                if (tab.contains(x, y)) {
                    // All stays first and can't be edited, moved or removed
                    if (tab.index() > 0) {
                        typing = false;
                        popup = Popup.tab(tab.index(), tab.x(), tab.y());
                    }
                    return false;
                }
            }
        }
        if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) {
            return true;
        }
        for (Hit hit : List.copyOf(hits)) {
            if (hit.contains(x, y)) {
                hit.run().run();
                return false;
            }
        }
        typing = false;
        if (ChatTabs.linksOn()) {
            BlockPos pos = linkAt(x, y);
            if (pos != null) {
                popup = Popup.link(pos, (float) x, (float) y + 6.0F);
                return false;
            }
        }
        return true;
    }

    private static @Nullable BlockPos linkAt(double x, double y) {
        Minecraft mc = Minecraft.getInstance();
        ActiveTextCollector.ClickableStyleFinder finder = new ActiveTextCollector.ClickableStyleFinder(mc.font, (int) x, (int) y);
        mc.gui.hud.getChat().captureClickableText(finder, mc.getWindow().getGuiScaledHeight(), mc.gui.hud.getGuiTicks(),
                ChatComponent.DisplayMode.FOREGROUND);
        return ChatLinks.target(finder.result());
    }

    /** A key on the chat screen: false when Chat Tabs or Coord Guard took it. */
    public static boolean key(ChatScreen screen, KeyEvent event) {
        if (editor != null) {
            editor.key(event);
            return false;
        }
        if (popup != null) {
            Popup p = popup;
            if (event.isEscape()) {
                popup = null;
                return false;
            }
            if (event.isConfirmation()) {
                popup = null;
                p.items.get(p.picked).run().run();
                return false;
            }
            if (event.key() == InputConstants.KEY_UP || event.key() == InputConstants.KEY_DOWN) {
                int step = event.key() == InputConstants.KEY_UP ? -1 : 1;
                int next = p.picked;
                do {
                    next = Math.floorMod(next + step, p.items.size());
                } while (!p.items.get(next).enabled() && next != p.picked);
                p.picked = next;
                return false;
            }
            popup = null;
        }
        if (typing) {
            return searchKey(event);
        }
        CoordGuard guard = CoordGuard.on();
        String text = input(screen);
        if (guard == null || text == null) {
            return true;
        }
        if (warning != null && warning.equals(text)) {
            if (event.isEscape()) {
                warning = null;
                return false;
            }
            if (event.key() == InputConstants.KEY_TAB) {
                String command = guard.partyCommand();
                if (command != null) {
                    toParty(command, text);
                }
                return false;
            }
            if (event.isConfirmation()) {
                warning = null;
                confirmed = text;
                return true;
            }
        } else if (event.isConfirmation() && !text.equals(confirmed) && CoordGuard.holds(text.trim())) {
            warning = text;
            return false;
        }
        return true;
    }

    private static void toParty(String command, String text) {
        Minecraft mc = Minecraft.getInstance();
        warning = null;
        if (mc.player != null) {
            mc.gui.hud.getChat().addRecentChat(text);
            mc.player.connection.sendCommand(command + " " + text.trim());
        }
        mc.gui.setScreen(null);
    }

    private static boolean searchKey(KeyEvent event) {
        String query = ChatTabs.query();
        if (event.isEscape() || event.isConfirmation()) {
            typing = false;
        } else if (event.key() == InputConstants.KEY_BACKSPACE && !query.isEmpty()) {
            if (event.hasControlDownWithQuirk()) {
                String trimmed = query.stripTrailing();
                int space = trimmed.lastIndexOf(' ');
                ChatTabs.search(space < 0 ? "" : trimmed.substring(0, space + 1));
            } else {
                ChatTabs.search(query.substring(0, query.offsetByCodePoints(query.length(), -1)));
            }
        } else if (event.isPaste()) {
            String pasted = Minecraft.getInstance().keyboardHandler.getClipboard().replaceAll("[\\r\\n\\t]+", " ");
            ChatTabs.search(limit(query + pasted));
        } else if (event.isSelectAll() || event.isCut()) {
            ChatTabs.search("");
        }
        // every other key belongs to the search while typing (not the chat input behind it)
        return false;
    }

    /** A typed character on the chat screen: false when the search took it. */
    public static boolean type(CharacterEvent event) {
        if (editor != null) {
            editor.type(event);
            return false;
        }
        if (!typing) {
            return true;
        }
        if (event.isAllowedChatCharacter()) {
            ChatTabs.search(limit(ChatTabs.query() + event.codepointAsString()));
        }
        return false;
    }

    private static String limit(String query) {
        return query.length() > MAX_QUERY ? query.substring(0, MAX_QUERY) : query;
    }
}
