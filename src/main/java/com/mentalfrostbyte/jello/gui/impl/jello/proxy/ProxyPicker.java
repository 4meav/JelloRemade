package com.mentalfrostbyte.jello.gui.impl.jello.proxy;

import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxIcons;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.network.proxy.ProxyEntry;
import com.mentalfrostbyte.jello.network.proxy.ProxyStore;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import org.jetbrains.annotations.Nullable;
import org.newdawn.slick.TrueTypeFont;

import java.util.ArrayList;
import java.util.List;

/**
 * The proxy picker of boards 03 and 04: a field showing the choice, and under it a menu of "No proxy" (and, for a
 * server, "Account's proxy"), every proxy with its type, and "Manage proxies…". Drawn last by its screen so it covers
 * what is under it; while it is open it takes every click.
 */
public final class ProxyPicker {
    /** One line of the menu; a null item is a divider. */
    public record Item(String label, String hint, boolean checked, boolean link, Runnable action) {
        public static Item of(String label, String hint, boolean checked, Runnable action) {
            return new Item(label, hint, checked, false, action);
        }
    }

    private static final TrueTypeFont FONT = ResourceRegistry.JelloLightFont18;
    private static final TrueTypeFont SMALL = ResourceRegistry.JelloLightFont14;

    private boolean open;
    private float x;
    private float y;
    private float w;
    private @Nullable String title;
    private final List<Item> items = new ArrayList<>();
    private final List<float[]> rows = new ArrayList<>();

    public boolean isOpen() {
        return this.open;
    }

    public void close() {
        this.open = false;
    }

    /** Opens the menu with its top-left at (x, y). */
    public void open(float x, float y, float w, @Nullable String title, List<Item> items) {
        this.x = x;
        this.y = y;
        this.w = w;
        this.title = title;
        this.items.clear();
        this.items.addAll(items);
        this.open = true;
    }

    /** The items every proxy picker ends with: each proxy, then "Manage proxies…". */
    public static void addProxies(List<Item> items, @Nullable String chosenId, java.util.function.Consumer<String> pick) {
        List<ProxyEntry> proxies = ProxyStore.get().proxies();
        if (!proxies.isEmpty()) {
            items.add(null);
        }
        for (ProxyEntry proxy : proxies) {
            items.add(Item.of(proxy.label(), proxy.type().label(), proxy.id().equals(chosenId), () -> pick.accept(proxy.id())));
        }
        items.add(null);
        items.add(new Item(JelloText.t("proxy.ui.manage", "Manage proxies…"), "", false, true, com.mentalfrostbyte.jello.gui.impl.jello.settings.ProxiesPage::openSettings));
    }

    /** The closed picker: the relay mark, the choice and a hint, a chevron at the right. */
    public static void field(float x, float y, float w, float h, String label, String hint, boolean focused, boolean proxy, float alpha) {
        float r = ProxyUi.corner(1);
        UxRender.round(x, y, w, h, r, UxRender.alpha(ProxyUi.FIELD, alpha));
        if (focused) {
            UxRender.roundStroke(x, y, w, h, r, 2.0F, UxRender.alpha(GuiUx.accent(), alpha));
        }
        float pad = h * 0.32F;
        float icon = h * 0.42F;
        ProxyUi.relay(x + pad + icon / 2.0F, y + h / 2.0F, icon, UxRender.alpha(proxy ? GuiUx.accent() : ProxyUi.GREY, alpha));
        float tx = x + pad + icon + h * 0.22F;
        float ty = y + (h - FONT.getHeight()) / 2.0F;
        float chevron = h * 0.3F;
        float room = w - (tx - x) - pad - chevron - pad;
        String shown = ProxyUi.fit(FONT, label, room);
        GuiUx.text(FONT, tx, ty, shown, UxRender.alpha(UxRender.TEXT, alpha * 0.9F));
        float hx = tx + GuiUx.width(FONT, shown + " ");
        if (!hint.isEmpty() && hx < x + w - pad - chevron - pad) {
            GuiUx.text(SMALL, hx, y + (h - SMALL.getHeight()) / 2.0F + 1, ProxyUi.fit(SMALL, hint, x + w - pad - chevron - pad - hx),
                    UxRender.alpha(UxRender.TEXT, alpha * 0.45F));
        }
        ProxyUi.chevronDown(x + w - pad - chevron / 2.0F, y + h / 2.0F, chevron, UxRender.alpha(UxRender.TEXT, alpha * 0.55F));
    }

    /** The menu, when open; call it after everything it covers. */
    public void draw(int mouseX, int mouseY, float alpha) {
        if (!this.open) {
            return;
        }
        this.rows.clear();
        float rowH = FONT.getHeight() + 20;
        float pad = 16;
        float h = 8;
        if (this.title != null) {
            h += SMALL.getHeight() + 14;
        }
        for (Item item : this.items) {
            h += item == null ? 9 : rowH;
        }
        h += 8;
        float r = ProxyUi.corner(1);
        UxRender.shadow(this.x, this.y, this.w, h, r, 22, 8, 0.22F * alpha);
        UxRender.round(this.x, this.y, this.w, h, r, UxRender.alpha(0xFFFFFFFF, alpha));
        float cy = this.y + 8;
        if (this.title != null) {
            GuiUx.text(SMALL, this.x + pad, cy + 4, this.title, UxRender.alpha(UxRender.TEXT, alpha * 0.5F));
            cy += SMALL.getHeight() + 14;
        }
        for (Item item : this.items) {
            if (item == null) {
                UxRender.hairline(this.x, cy + 4, this.w, UxRender.alpha(ProxyUi.HAIRLINE, alpha));
                this.rows.add(null);
                cy += 9;
                continue;
            }
            boolean over = mouseX >= this.x && mouseX < this.x + this.w && mouseY >= cy && mouseY < cy + rowH;
            if (over || item.checked()) {
                UxRender.rect(this.x, cy, this.w, rowH, UxRender.alpha(over ? 0x0C000000 : 0x07000000, alpha));
            }
            float ty = cy + (rowH - FONT.getHeight()) / 2.0F;
            if (item.link()) {
                GuiUx.text(FONT, this.x + pad, ty, item.label(), UxRender.alpha(GuiUx.accent(), alpha));
            } else {
                if (item.checked()) {
                    UxIcons.CHECK.draw(this.x + pad + 6, cy + rowH / 2.0F, 11, UxRender.alpha(GuiUx.accent(), alpha));
                }
                GuiUx.text(FONT, this.x + pad + 26, ty, ProxyUi.fit(FONT, item.label(), this.w * 0.6F),
                        UxRender.alpha(item.checked() ? GuiUx.accent() : UxRender.TEXT, alpha * (item.checked() ? 1.0F : 0.9F)));
                if (!item.hint().isEmpty()) {
                    int hw = GuiUx.width(SMALL, item.hint());
                    GuiUx.text(SMALL, this.x + this.w - pad - hw, cy + (rowH - SMALL.getHeight()) / 2.0F, item.hint(),
                            UxRender.alpha(UxRender.TEXT, alpha * 0.5F));
                }
            }
            this.rows.add(new float[]{cy, cy + rowH});
            cy += rowH;
        }
    }

    /** True when the click was the picker's: an item runs and the menu closes; a click outside only closes it. */
    public boolean click(int mouseX, int mouseY) {
        if (!this.open) {
            return false;
        }
        this.open = false;
        if (mouseX < this.x || mouseX >= this.x + this.w) {
            return true;
        }
        for (int i = 0; i < this.rows.size() && i < this.items.size(); i++) {
            float[] row = this.rows.get(i);
            Item item = this.items.get(i);
            if (row != null && item != null && mouseY >= row[0] && mouseY < row[1]) {
                UxRender.sound("clicksound");
                item.action().run();
                return true;
            }
        }
        return true;
    }

    /** The menu's height for {@code items}, to open it above a field near the bottom. */
    public static float height(@Nullable String title, List<Item> items) {
        float rowH = FONT.getHeight() + 20;
        float h = 16 + (title != null ? SMALL.getHeight() + 14 : 0);
        for (Item item : items) {
            h += item == null ? 9 : rowH;
        }
        return h;
    }
}
