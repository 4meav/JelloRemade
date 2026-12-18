package com.mentalfrostbyte.jello.module.impl.misc.b5chat;

import com.mentalfrostbyte.jello.gui.ui6.vanilla.VanillaUi;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.ui6.ShadowStyle;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.multiplayer.chat.GuiMessage;

import java.util.ArrayList;
import java.util.List;

/**
 * Chat Tabs' tab editor (board 05b): the card the + tab opens over the chat, and Edit… in a tab's right-click menu. A name,
 * what the tab shows (Party, Private, Server or Words) and its words; it counts the chat's matching lines as you type.
 * While it is open it takes every key, character and click on the chat screen. Board pixels are 1.75 per GUI unit.
 */
final class ChatTabEditor {
    private static final float K = 1.0F / 1.75F;
    private static final float W = 372.0F * K;
    private static final float PAD = 16.0F * K;
    private static final float TITLE_GAP = 12.0F * K;
    private static final float LABEL = 13.0F * K;
    private static final float LABEL_TOP = 12.0F * K;
    private static final float LABEL_GAP = 6.0F * K;
    private static final float FIELD_H = 32.0F * K;
    private static final float FIELD_PAD = 10.0F * K;
    private static final float FIELD_TEXT = 15.0F * K;
    private static final float SEG_PAD = 3.0F * K;
    private static final float SEG_TEXT = 14.0F * K;
    private static final float SEG_PAD_Y = 6.0F * K;
    private static final float SMALL = 13.0F * K;
    private static final float HINT_GAP = 6.0F * K;
    private static final float PREVIEW_TOP = 12.0F * K;
    private static final float PREVIEW_PAD_X = 10.0F * K;
    private static final float PREVIEW_PAD_Y = 8.0F * K;
    private static final float BUTTONS_TOP = 16.0F * K;
    private static final float BTN_TEXT = 15.0F * K;
    private static final float BTN_PAD_X = 16.0F * K;
    private static final float BTN_PAD_Y = 8.0F * K;
    private static final float BTN_GAP = 8.0F * K;
    private static final int MAX_NAME = 24;
    private static final int MAX_WORDS = 120;
    private static final ChatTabs.Rule[] RULES = {ChatTabs.Rule.PARTY, ChatTabs.Rule.PRIVATE, ChatTabs.Rule.SERVER, ChatTabs.Rule.WORDS};

    /** The tab being edited, or -1 for a new one. */
    private final int index;
    private String name;
    private ChatTabs.Rule rule;
    private String words;
    /** The focused field: 0 name, 1 words. */
    private int focus;
    private final List<Box> boxes = new ArrayList<>();
    private float x;
    private float y;
    private float h;

    private record Box(float x, float y, float w, float h, Runnable run) {
        boolean contains(double px, double py) {
            return px >= this.x && px < this.x + this.w && py >= this.y && py < this.y + this.h;
        }
    }

    private record Look(Ui6Font face, Ui6Font strong, Ui6Font title, float titleSize, int card, float radius, int label,
                        int field, float fieldRadius, float focusWidth, int segOn, int segOnInk, int segInk, float segRadius,
                        boolean segShadow, int preview, int previewInk, int previewStrong, int button, int go) {
        static Look now() {
            return VanillaUi.six()
                    ? new Look(Ui6Context.regular(), Ui6Context.medium(), Ui6Context.medium(), 18.0F * K, 0xFFFFFFFF, 14.0F * K,
                    0xFF9AA1AC, 0xFFF1F2F4, 8.0F * K, 2.0F * K, 0xFFFFFFFF, 0xFF1B1E23, 0xFF5B6270, 7.0F * K, true,
                    0xFFF6F7F9, 0xFF5B6270, 0xFF1B1E23, 0xFFF1F2F4, 0xFF3D99F6)
                    : new Look(Ui6Context.light(), Ui6Context.light(), Ui6Context.light(), 20.0F * K, 0xFFFEFEFE, 3.0F * K,
                    0xFF888888, 0xFFEEEEEE, 0.0F, 1.0F * K, 0xFF3B99FD, 0xFFFFFFFF, 0xFF555555, 0.0F, false,
                    0xFFF3F3F3, 0xFF5B6270, 0xFF010101, 0xFFEEEEEE, 0xFF3B99FD);
        }
    }

    private ChatTabEditor(int index, String name, ChatTabs.Rule rule, String words) {
        this.index = index;
        this.name = name;
        this.rule = rule;
        this.words = words;
    }

    /** The card for a new tab: Words, nothing typed yet. */
    static ChatTabEditor create() {
        return new ChatTabEditor(-1, "", ChatTabs.Rule.WORDS, "");
    }

    /** The card for tab {@code index} as it is now. */
    static ChatTabEditor edit(int index) {
        ChatTabs.Tab tab = ChatTabs.tabs().get(index);
        return new ChatTabEditor(index, ChatTabs.label(tab), tab.rule(), String.join(", ", tab.words()));
    }

    private ChatTabs.Tab tab() {
        return new ChatTabs.Tab(this.name.trim(), this.rule,
                this.rule == ChatTabs.Rule.WORDS ? ChatTabs.words(this.words) : List.of());
    }

    private boolean valid() {
        ChatTabs.Tab tab = this.tab();
        return !tab.name().isEmpty() && (tab.rule() != ChatTabs.Rule.WORDS || !tab.words().isEmpty());
    }

    /** Adds or saves the tab; false when it is not ready (no name, or Words without a word). */
    private boolean commit() {
        if (!this.valid()) {
            return false;
        }
        if (this.index < 0) {
            ChatTabs.add(this.tab());
        } else {
            ChatTabs.replace(this.index, this.tab());
        }
        return true;
    }

    // ------------------------------------------------------------------------------------------------ drawing

    /** Draws the card with its bottom {@code bottom} over the chat's tabs, its left edge at {@code left}. */
    void draw(Ui6Canvas c, float left, float bottom, int screenWidth) {
        Look look = Look.now();
        this.boxes.clear();
        float inner = W - PAD * 2.0F;
        boolean wordsRule = this.rule == ChatTabs.Rule.WORDS;
        List<String> hint = c.wrap(look.face(), JelloText.t("b5chat.editor.hint", "Lines with any of these words, as whole words, any case"),
                SMALL, inner, 3);
        Preview preview = this.preview(look, inner - PREVIEW_PAD_X * 2.0F);
        float labelH = c.lineHeight(look.strong(), LABEL);
        float smallH = c.lineHeight(look.face(), SMALL);
        float segH = SEG_PAD * 2.0F + SEG_PAD_Y * 2.0F + c.lineHeight(look.strong(), SEG_TEXT);
        float btnH = BTN_PAD_Y * 2.0F + c.lineHeight(look.strong(), BTN_TEXT);
        float labelBlock = LABEL_TOP + labelH + LABEL_GAP;

        this.h = PAD + c.lineHeight(look.title(), look.titleSize()) + TITLE_GAP - LABEL_TOP
                + labelBlock + FIELD_H + labelBlock + segH
                + (wordsRule ? labelBlock + FIELD_H + HINT_GAP + hint.size() * smallH : 0.0F)
                + PREVIEW_TOP + PREVIEW_PAD_Y * 2.0F + preview.lines().size() * smallH
                + BUTTONS_TOP + btnH + PAD;
        this.x = Math.min(left, screenWidth - W - 2.0F);
        this.y = Math.max(4.0F, bottom - this.h);

        c.shadow(this.x, this.y, W, this.h, look.radius(), new ShadowStyle(0.0F, 4.0F * K, 24.0F * K, 0.0F, 0x59000000));
        c.roundRect(this.x, this.y, W, this.h, look.radius(), look.card());
        float ix = this.x + PAD;
        float cy = this.y + PAD;
        String title = this.index < 0 ? JelloText.t("b5chat.editor.new", "New tab") : JelloText.t("b5chat.editor.edit", "Edit tab");
        c.text(look.title(), title, ix, cy, look.titleSize(), 0xFF1B1E23, Ui6Canvas.Align.LEFT);
        cy += c.lineHeight(look.title(), look.titleSize()) + TITLE_GAP - LABEL_TOP;

        cy = this.label(c, look, JelloText.t("b5chat.editor.name", "Name"), ix, cy);
        this.field(c, look, this.name, this.focus == 0, ix, cy, inner, () -> this.focus = 0);
        cy += FIELD_H;

        cy = this.label(c, look, JelloText.t("b5chat.editor.shows", "Shows"), ix, cy);
        this.segments(c, look, ix, cy, inner, segH);
        cy += segH;

        if (wordsRule) {
            cy = this.label(c, look, JelloText.t("b5chat.editor.words", "Words"), ix, cy);
            this.field(c, look, this.words, this.focus == 1, ix, cy, inner, () -> this.focus = 1);
            cy += FIELD_H + HINT_GAP;
            for (String line : hint) {
                c.text(look.face(), line, ix, cy, SMALL, look.label(), Ui6Canvas.Align.LEFT);
                cy += smallH;
            }
        }

        cy += PREVIEW_TOP;
        float previewH = PREVIEW_PAD_Y * 2.0F + preview.lines().size() * smallH;
        c.roundRect(ix, cy, inner, previewH, look.fieldRadius(), look.preview());
        float py = cy + PREVIEW_PAD_Y;
        for (int i = 0; i < preview.lines().size(); i++) {
            float px = ix + PREVIEW_PAD_X;
            if (i == 0) {
                c.text(look.strong(), preview.strong(), px, py, SMALL, look.previewStrong(), Ui6Canvas.Align.LEFT);
                px += ChatScreenUi.width(look.strong(), preview.strong(), SMALL) + space(look.face());
            }
            c.text(look.face(), preview.lines().get(i), px, py, SMALL, look.previewInk(), Ui6Canvas.Align.LEFT);
            py += smallH;
        }
        cy += previewH + BUTTONS_TOP;

        String go = this.index < 0 ? JelloText.t("b5chat.editor.add", "Add tab") : JelloText.t("b5chat.editor.save", "Save");
        String cancel = JelloText.t("b5chat.editor.cancel", "Cancel");
        float goW = BTN_PAD_X * 2.0F + c.textWidth(look.strong(), go, BTN_TEXT);
        float cancelW = BTN_PAD_X * 2.0F + c.textWidth(look.strong(), cancel, BTN_TEXT);
        float goX = ix + inner - goW;
        float cancelX = goX - BTN_GAP - cancelW;
        float radius = VanillaUi.six() ? btnH / 2.0F : 0.0F;
        boolean ready = this.valid();
        c.roundRect(cancelX, cy, cancelW, btnH, radius, look.button());
        c.text(look.strong(), cancel, cancelX + cancelW / 2.0F, cy + BTN_PAD_Y, BTN_TEXT, 0xFF1B1E23, Ui6Canvas.Align.CENTER);
        c.roundRect(goX, cy, goW, btnH, radius, ready ? look.go() : (look.go() & 0x00FFFFFF) | 0x80000000);
        c.text(look.strong(), go, goX + goW / 2.0F, cy + BTN_PAD_Y, BTN_TEXT, 0xFFFFFFFF, Ui6Canvas.Align.CENTER);
        this.boxes.add(new Box(cancelX, cy, cancelW, btnH, () -> ChatScreenUi.closeEditor()));
        this.boxes.add(new Box(goX, cy, goW, btnH, () -> {
            if (this.commit()) {
                ChatScreenUi.closeEditor();
            }
        }));
    }

    private float label(Ui6Canvas c, Look look, String text, float x, float y) {
        y += LABEL_TOP;
        c.text(look.strong(), text, x, y, LABEL, look.label(), Ui6Canvas.Align.LEFT);
        return y + c.lineHeight(look.strong(), LABEL) + LABEL_GAP;
    }

    private void field(Ui6Canvas c, Look look, String value, boolean focused, float x, float y, float w, Runnable focus) {
        if (focused) {
            c.roundRect(x, y, w, FIELD_H, look.fieldRadius(), look.field(), look.focusWidth(), look.go());
        } else {
            c.roundRect(x, y, w, FIELD_H, look.fieldRadius(), look.field());
        }
        float room = w - FIELD_PAD * 2.0F - 2.0F;
        String shown = value;
        while (!shown.isEmpty() && ChatScreenUi.width(look.face(), shown, FIELD_TEXT) > room) {
            shown = shown.substring(shown.offsetByCodePoints(0, 1));
        }
        float lineH = c.lineHeight(look.face(), FIELD_TEXT);
        float ty = y + (FIELD_H - lineH) / 2.0F;
        c.text(look.face(), shown, x + FIELD_PAD, ty, FIELD_TEXT, 0xFF1B1E23, Ui6Canvas.Align.LEFT);
        if (focused) {
            float end = shown.isEmpty() ? 0.0F : ChatScreenUi.width(look.face(), shown, FIELD_TEXT);
            c.rect(x + FIELD_PAD + end + 0.5F, ty, 0.75F, lineH, 0xFF1B1E23);
        }
        this.boxes.add(new Box(x, y, w, FIELD_H, focus));
    }

    private void segments(Ui6Canvas c, Look look, float x, float y, float w, float h) {
        c.roundRect(x, y, w, h, look.segRadius() == 0.0F ? 0.0F : 9.0F * K, look.field());
        float itemW = (w - SEG_PAD * 2.0F - SEG_PAD * (RULES.length - 1)) / RULES.length;
        float itemH = h - SEG_PAD * 2.0F;
        for (int i = 0; i < RULES.length; i++) {
            ChatTabs.Rule kind = RULES[i];
            float ix = x + SEG_PAD + i * (itemW + SEG_PAD);
            float iy = y + SEG_PAD;
            boolean on = kind == this.rule;
            if (on) {
                if (look.segShadow()) {
                    c.shadow(ix, iy, itemW, itemH, look.segRadius(), new ShadowStyle(0.0F, 1.0F * K, 3.0F * K, 0.0F, 0x26000000));
                }
                c.roundRect(ix, iy, itemW, itemH, look.segRadius(), look.segOn());
            }
            c.text(look.strong(), ChatTabs.ruleLabel(kind), ix + itemW / 2.0F, iy + SEG_PAD_Y, SEG_TEXT,
                    on ? look.segOnInk() : look.segInk(), Ui6Canvas.Align.CENTER);
            this.boxes.add(new Box(ix, iy, itemW, itemH, () -> {
                this.rule = kind;
                this.focus = kind == ChatTabs.Rule.WORDS && !this.name.isBlank() ? 1 : 0;
            }));
        }
    }

    /** "3 lines" in bold, then the rest of the sentence wrapped after it. */
    private record Preview(String strong, List<String> lines) {
    }

    private Preview preview(Look look, float width) {
        List<GuiMessage> history = Minecraft.getInstance().gui.hud.getChat() instanceof ChatView view ? view.sigma$history() : List.of();
        ChatTabs.Preview found = this.rule == ChatTabs.Rule.WORDS && ChatTabs.words(this.words).isEmpty()
                ? new ChatTabs.Preview(0, null) : ChatTabs.preview(this.tab(), history);
        String strong = found.count() == 0 ? JelloText.t("b5chat.editor.none", "No lines")
                : found.count() == 1 ? JelloText.t("b5chat.editor.one", "1 line")
                : JelloText.t("b5chat.editor.many", "{0} lines", found.count());
        String rest = JelloText.t("b5chat.editor.match", "in your chat match now");
        if (found.latest() != null) {
            String latest = found.latest().length() > 60 ? found.latest().substring(0, 59).stripTrailing() + "…" : found.latest();
            rest += " · " + JelloText.t("b5chat.editor.latest", "the latest: “{0}”", latest);
        }
        float first = width - ChatScreenUi.width(look.strong(), strong, SMALL) - space(look.face());
        return new Preview(strong, wrapAfter(look.face(), rest, first, width, 3));
    }

    /** A space's width (the font drops a leading one). */
    private static float space(Ui6Font font) {
        return ChatScreenUi.width(font, "a a", SMALL) - ChatScreenUi.width(font, "aa", SMALL);
    }

    /** Word-wraps {@code text}: the first line has {@code first} of room, the others {@code width}. */
    private static List<String> wrapAfter(Ui6Font font, String text, float first, float width, int maxLines) {
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split("(?<= )")) {
            float room = lines.isEmpty() ? first : width;
            if (!line.isEmpty() && ChatScreenUi.width(font, (line + word).stripTrailing(), SMALL) > room) {
                lines.add(line.toString().stripTrailing());
                line.setLength(0);
                if (lines.size() == maxLines) {
                    break;
                }
                word = word.stripLeading();
            }
            line.append(word);
        }
        if (lines.size() < maxLines && !line.isEmpty()) {
            lines.add(line.toString().stripTrailing());
        }
        if (lines.isEmpty()) {
            lines.add("");
        }
        return lines;
    }

    // ------------------------------------------------------------------------------------------------ input

    /** A click while the card is open; clicks beside it do nothing (Cancel or Esc closes it). */
    void click(double px, double py, int button) {
        if (button != InputConstants.MOUSE_BUTTON_LEFT) {
            return;
        }
        for (Box box : List.copyOf(this.boxes)) {
            if (box.contains(px, py)) {
                box.run().run();
                return;
            }
        }
    }

    /** A key while the card is open: Esc cancels, Enter adds or saves, Tab moves between the name and the words. */
    void key(KeyEvent event) {
        if (event.isEscape()) {
            ChatScreenUi.closeEditor();
        } else if (event.isConfirmation()) {
            if (this.commit()) {
                ChatScreenUi.closeEditor();
            }
        } else if (event.key() == InputConstants.KEY_TAB) {
            this.focus = this.rule == ChatTabs.Rule.WORDS ? 1 - this.focus : 0;
        } else if (event.key() == InputConstants.KEY_BACKSPACE) {
            String value = this.value();
            if (!value.isEmpty()) {
                if (event.hasControlDownWithQuirk()) {
                    String trimmed = value.stripTrailing();
                    int cut = Math.max(trimmed.lastIndexOf(' '), trimmed.lastIndexOf(','));
                    this.set(cut < 0 ? "" : trimmed.substring(0, cut + 1));
                } else {
                    this.set(value.substring(0, value.offsetByCodePoints(value.length(), -1)));
                }
            }
        } else if (event.isPaste()) {
            this.set(this.value() + Minecraft.getInstance().keyboardHandler.getClipboard().replaceAll("[\\r\\n\\t]+", " "));
        } else if (event.isSelectAll() || event.isCut()) {
            this.set("");
        }
    }

    /** A typed character while the card is open: it goes to the focused field. */
    void type(CharacterEvent event) {
        if (event.isAllowedChatCharacter()) {
            this.set(this.value() + event.codepointAsString());
        }
    }

    private String value() {
        return this.focus == 1 ? this.words : this.name;
    }

    private void set(String value) {
        if (this.focus == 1) {
            this.words = value.length() > MAX_WORDS ? value.substring(0, MAX_WORDS) : value;
        } else {
            this.name = value.length() > MAX_NAME ? value.substring(0, MAX_NAME) : value;
        }
    }
}
