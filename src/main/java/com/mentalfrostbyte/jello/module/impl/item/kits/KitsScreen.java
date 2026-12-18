package com.mentalfrostbyte.jello.module.impl.item.kits;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.KeybindSetting;
import com.mentalfrostbyte.jello.ui6.Ui6Scale;
import com.mentalfrostbyte.jello.ui6.Ui6Theme;
import com.mentalfrostbyte.jello.ui6.Ui6Tokens;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Controls;
import com.mentalfrostbyte.jello.ui6.input.Ui6Input;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6MenuItem;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Palette;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Screen;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6TextField;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6TextModel;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Widgets;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight.PaletteIndex;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Map;

/**
 * The Kits screen (board 11, both styles through the UI 6 tokens): your kits on the left, the selected kit's layout in
 * the middle (blue dot: keeps this exact slot, click a slot to lock or free it; red: missing now), and where to refill
 * from, the regear key and the click delay on the right. Coordinates are the board's 1920 x 1080 units.
 */
public final class KitsScreen extends Ui6Screen {
    private static final float W = 940.0F;
    private static final float H = 488.0F;
    private static final float SLOT = 43.0F;
    private static final float STEP = 49.0F;
    private static final int BLUE = 0xFF2F80ED;
    private static final int RED = 0xFFE5484D;
    private static final int SLOT_BG = 0xFFEEF0F3;

    private final Kits module;
    private @Nullable Kit renaming;
    private final Ui6TextModel renameText = new Ui6TextModel().maxLength(24);
    private boolean listening;

    private KitsScreen(Kits module) {
        super(Component.literal("Kits"));
        this.module = module;
    }

    public static void open(Kits module) {
        Minecraft.getInstance().gui.setScreen(new KitsScreen(module));
    }

    @Override
    protected float density() {
        float fit = Math.min(Ui6Scale.framebufferWidth() / Ui6Scale.get() / 1920.0F,
                Ui6Scale.framebufferHeight() / Ui6Scale.get() / 1080.0F);
        return Math.max(0.2F, Math.min(fit, (Ui6Scale.logicalHeight() - 8.0F) / H));
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (this.listening) {
            this.listening = false;
            if (event.key() != InputConstants.KEY_ESCAPE) {
                this.module.regearKey.setKey(InputConstants.getKey(event));
            }
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    protected void draw(Ui6Context ui) {
        float x = Math.round((ui.width() - W) / 2.0F);
        float y = Math.round((ui.height() - H) / 2.0F);
        if (ui.input.widget("outside", 0.0F, 0.0F, ui.width(), ui.height(), false).clicked() && !ui.menu().isOpen()) {
            this.onClose();
            return;
        }
        ui.input.block("card", x, y, W, H);
        ui.setPalette(Ui6Palette.light());
        Ui6Widgets.card(ui.canvas(), x, y, W, H);

        KitStore store = this.module.store();
        Kit kit = store.selected();
        KitPlanner.Stack[] inventory = Minecraft.getInstance().player == null ? new KitPlanner.Stack[KitPlanner.SLOTS]
                : KitItems.snapshot(Minecraft.getInstance().player.getInventory());
        KitPlanner.Plan plan = kit == null ? null : KitPlanner.plan(kit.slots(), inventory);

        float title = Ui6Tokens.type("title").size() + 10.0F;
        ui.textMiddle(Ui6Context.light(), JelloText.t("kits.title", "Kits"), x + 24.0F, y + 45.0F, title, Ui6Theme.ink());
        String only = JelloText.t("kits.jelloOnly", "Jello only");
        float badgeW = ui.textWidth(Ui6Context.medium(), only, Ui6Tokens.type("micro").size()) + 14.0F;
        Ui6Widgets.badge(ui, only, x + W - 24.0F - badgeW, y + 44.0F, BLUE);

        this.kitList(ui, store, x + 24.0F, y + 82.0F);
        this.layout(ui, kit, plan, inventory, x + 226.0F, y + 82.0F);
        this.side(ui, kit, plan, inventory, x + 684.0F, y + 82.0F, 232.0F);
    }

    // ------------------------------------------------------------------------------------------------ kit list

    private void kitList(Ui6Context ui, KitStore store, float x, float y) {
        Ui6Canvas c = ui.canvas();
        float w = 180.0F;
        float rowH = 40.0F;
        float body = Ui6Tokens.type("body").size() + 2.0F;
        List<Kit> kits = store.kits();
        int selected = store.selectedIndex();
        float rowY = y;
        for (int i = 0; i < kits.size(); i++) {
            Kit kit = kits.get(i);
            Ui6Input.State state = ui.input.widget("kit " + i, x, rowY, w, rowH, true);
            boolean isSelected = i == selected;
            if (isSelected) {
                c.roundRect(x, rowY, w, rowH, Ui6Tokens.radius("control"), Ui6Theme.accentSoft());
            } else if (state.hovered()) {
                c.roundRect(x, rowY, w, rowH, Ui6Tokens.radius("control"), ui.palette().hover());
            }
            if (kit == this.renaming) {
                Ui6TextField.draw(ui, "rename", this.renameText, x + 4.0F, rowY + 4.0F, w - 8.0F, rowH - 8.0F, kit.name(), null);
                ui.input.focus("rename");
                if (this.renameText.submitted() || ui.input.escaped("rename")) {
                    String name = this.renameText.text().strip();
                    if (!name.isEmpty() && this.renameText.submitted()) {
                        kit.rename(name);
                        store.save();
                    }
                    this.renaming = null;
                }
            } else {
                ui.textMiddle(Ui6Context.regular(), kit.name(), x + 12.0F, rowY + rowH / 2.0F, body,
                        isSelected ? Ui6Theme.accent() : Ui6Theme.ink());
                if (isSelected) {
                    String key = this.keyLabel();
                    if (key != null) {
                        ui.textMiddle(Ui6Context.regular(), key, x + w - 12.0F, rowY + 14.0F, Ui6Tokens.type("micro").size(),
                                Ui6Theme.inkMuted(), Ui6Canvas.Align.RIGHT);
                    }
                }
            }
            if (state.clicked() && kit != this.renaming) {
                store.select(i);
            }
            if (state.doubleClicked()) {
                this.startRename(kit);
            }
            if (state.rightClicked()) {
                int index = i;
                ui.menu().open(ui.input.pointerX(), ui.input.pointerY(), List.of(
                        Ui6MenuItem.of(JelloText.t("kits.rename", "Rename"), () -> this.startRename(store.kits().get(index))),
                        Ui6MenuItem.of(JelloText.t("kits.delete", "Delete"), () -> store.remove(store.kits().get(index))).asDanger()));
            }
            rowY += rowH + 4.0F;
        }
        String add = JelloText.t("kits.new", "+ New kit");
        Ui6Input.State state = ui.input.widget("new kit", x, rowY, w, rowH, true);
        ui.textMiddle(Ui6Context.regular(), add, x + 12.0F, rowY + rowH / 2.0F, body,
                state.hovered() ? Ui6Theme.accentHover() : Ui6Theme.accent());
        if (state.clicked()) {
            Kit kit = store.add(null);
            if (Minecraft.getInstance().player != null) {
                kit.saveFrom(KitItems.snapshot(Minecraft.getInstance().player.getInventory()));
                store.save();
            }
            this.startRename(kit);
        }
    }

    private void startRename(Kit kit) {
        this.renaming = kit;
        this.renameText.setText(kit.name());
        this.renameText.selectAll();
    }

    // ------------------------------------------------------------------------------------------------ layout

    private void layout(Ui6Context ui, @Nullable Kit kit, KitPlanner.@Nullable Plan plan, KitPlanner.Stack[] inventory,
                        float x, float y) {
        float caption = Ui6Tokens.type("caption").size();
        if (kit == null) {
            ui.paragraph(Ui6Context.regular(), JelloText.t("kits.empty",
                            "No kit yet. Lay out your inventory the way you like it, then press Save my inventory."),
                    x, y + 10.0F, 420.0F, Ui6Tokens.type("body").size() + 1.0F, Ui6Theme.inkMuted(), 3);
            return;
        }
        this.caption(ui, JelloText.t("kits.armour", "Armour and off hand"), x, y + 7.0F, caption);
        // head, chest, legs, feet, then the off hand after a gap
        for (int i = 0; i < 4; i++) {
            this.slot(ui, kit, plan, 39 - i, x + i * STEP, y + 21.0F);
        }
        this.slot(ui, kit, plan, KitPlanner.OFFHAND, x + 5 * STEP, y + 21.0F);

        this.caption(ui, JelloText.t("kits.inventory", "Inventory"), x, y + 84.0F, caption);
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                this.slot(ui, kit, plan, 9 + row * 9 + col, x + col * STEP, y + 98.0F + row * STEP);
            }
        }
        this.caption(ui, JelloText.t("kits.hotbar", "Hotbar"), x, y + 260.0F, caption);
        for (int col = 0; col < 9; col++) {
            this.slot(ui, kit, plan, col, x + col * STEP, y + 274.0F);
        }

        float legendY = y + 342.0F;
        float small = Ui6Tokens.type("small").size();
        ui.canvas().circle(x + 3.0F, legendY, 3.0F, BLUE);
        float lx = x + 10.0F + ui.textMiddle(Ui6Context.regular(), JelloText.t("kits.legend.locked", "keeps this exact slot"),
                x + 10.0F, legendY, small, Ui6Theme.inkMuted());
        lx += ui.textMiddle(Ui6Context.regular(), "  ·  ", lx, legendY, small, Ui6Theme.inkFaint());
        ui.canvas().roundRect(lx, legendY - 3.5F, 7.0F, 7.0F, 1.5F, 0, 1.2F, RED);
        ui.textMiddle(Ui6Context.regular(), JelloText.t("kits.legend.missing", "missing now"), lx + 11.0F, legendY, small,
                Ui6Theme.inkMuted());
    }

    private void caption(Ui6Context ui, String text, float x, float y, float size) {
        ui.textMiddle(Ui6Context.medium(), text.toUpperCase(java.util.Locale.ROOT), x, y, size - 1.0F, Ui6Theme.inkMuted());
    }

    private void slot(Ui6Context ui, Kit kit, KitPlanner.@Nullable Plan plan, int index, float x, float y) {
        Ui6Canvas c = ui.canvas();
        KitSlot slot = kit.slot(index);
        Ui6Input.State state = ui.input.widget("slot " + index, x, y, SLOT, SLOT, false);
        int bg = state.hovered() && slot != null ? Ui6Theme.accentSoft() : Ui6Tokens.color("color.kits.slot", SLOT_BG);
        int shortBy = slot != null && plan != null ? plan.shortBy()[index] : 0;
        if (shortBy > 0) {
            c.roundRect(x, y, SLOT, SLOT, Ui6Tokens.radius("control"), bg, 1.5F, RED);
        } else {
            c.roundRect(x, y, SLOT, SLOT, Ui6Tokens.radius("control"), bg);
        }
        if (slot != null) {
            ItemStack stack = KitItems.display(slot.key(), slot.count());
            // the count in the screen's own font: vanilla's number breaks up at these sizes
            c.item(stack, x + 5.5F, y + 5.5F, 32.0F, false);
            if (shortBy > 0) {
                // what is missing shows faded, the board's ghost icon
                c.roundRect(x + 4.0F, y + 4.0F, SLOT - 8.0F, SLOT - 8.0F, 2.0F, (bg & 0x00FFFFFF) | 0xA6000000);
            }
            int shown = shortBy > 0 ? shortBy : slot.count();
            if (shown > 1) {
                float size = Ui6Tokens.type("micro").size();
                ui.textMiddle(Ui6Context.medium(), Integer.toString(shown), x + SLOT - 3.5F, y + SLOT - 8.0F, size,
                        shortBy > 0 ? RED : Ui6Theme.ink(), Ui6Canvas.Align.RIGHT);
            }
            if (slot.locked()) {
                c.circle(x + 6.0F, y + 6.0F, 3.0F, BLUE);
            }
            if (state.hovered()) {
                ui.tooltip("slot tip " + index, true, slot.locked()
                        ? JelloText.t("kits.slot.locked", "{0}: keeps this slot (click to free it)", stack.getHoverName().getString())
                        : JelloText.t("kits.slot.free", "{0}: anywhere (click to lock it here)", stack.getHoverName().getString()));
            }
            if (state.clicked()) {
                kit.toggleLock(index);
                this.module.store().save();
            }
        }
    }

    // ------------------------------------------------------------------------------------------------ right column

    private void side(Ui6Context ui, @Nullable Kit kit, KitPlanner.@Nullable Plan plan, KitPlanner.Stack[] inventory,
                      float x, float y, float w) {
        float caption = Ui6Tokens.type("caption").size();
        float body = Ui6Tokens.type("body").size() + 2.0F;
        this.caption(ui, JelloText.t("kits.refill", "Refill from"), x, y + 6.0F, caption);
        this.check(ui, this.module.shulkers, JelloText.t("kits.refill.shulkers", "Shulkers you carry"), x, y + 36.0F, w, body);
        this.check(ui, this.module.enderChest, JelloText.t("kits.refill.ender", "Your ender chest"), x, y + 68.0F, w, body);
        this.check(ui, this.module.chests, JelloText.t("kits.refill.chests", "Chests in reach"), x, y + 100.0F, w, body);

        this.caption(ui, JelloText.t("kits.regear", "Regear"), x, y + 136.0F, caption);
        float keyY = y + 166.0F;
        Ui6Input.State keyRow = ui.input.widget("key row", x, keyY - 15.0F, w, 30.0F, true);
        ui.textMiddle(Ui6Context.regular(), JelloText.t("kits.key", "Key"), x, keyY, body, Ui6Theme.ink());
        String key = this.listening ? JelloText.t("kits.key.press", "Press a key") : this.keyLabel();
        if (key == null) {
            key = JelloText.t("kits.key.none", "None");
        }
        float capW = ui.textWidth(Ui6Context.medium(), key + " ›", Ui6Tokens.type("small").size()) + 14.0F;
        c(ui).roundRect(x + w - capW, keyY - 12.0F, capW, 24.0F, Ui6Tokens.radius("keycap"),
                keyRow.hovered() || this.listening ? Ui6Theme.accentSoft() : ui.palette().field());
        ui.textMiddle(Ui6Context.medium(), key + " ›", x + w - capW / 2.0F, keyY, Ui6Tokens.type("small").size(),
                Ui6Theme.inkMuted(), Ui6Canvas.Align.CENTER);
        if (keyRow.clicked()) {
            this.listening = !this.listening;
        }

        this.check(ui, this.module.onlySafe, JelloText.t("kits.safe", "Only when safe"), x, y + 198.0F, w, body);

        float delayY = y + 230.0F;
        ui.textMiddle(Ui6Context.regular(), JelloText.t("kits.delay", "Click delay"), x, delayY, body, Ui6Theme.ink());
        int ticks = Math.round(this.module.clickDelay.getCurrentValue());
        ui.textMiddle(Ui6Context.regular(), JelloText.t("kits.delay.ticks", "{0} t", ticks), x + w - 82.0F, delayY,
                Ui6Tokens.type("small").size(), Ui6Theme.inkMuted(), Ui6Canvas.Align.RIGHT);
        float value = Ui6Controls.slider(ui, "delay", ticks, 0.0F, 10.0F, x + w - 66.0F, delayY - 8.0F, 66.0F);
        if (Math.round(value) != ticks) {
            this.module.clickDelay.setCurrentValue((float) Math.round(value));
        }

        float pillY = y + 270.0F;
        if (plan != null && !plan.missing().isEmpty()) {
            String text = JelloText.t("kits.missingPill", "Missing: {0}", Kits.missingText(plan.missing()));
            float size = Ui6Tokens.type("small").size();
            float textW = Math.min(w - 16.0F, ui.textWidth(Ui6Context.regular(), text, size));
            c(ui).roundRect(x, pillY - 10.0F, textW + 16.0F, 20.0F, 4.0F, 0x1FE5484D);
            ui.canvas().push();
            ui.canvas().clip(x, pillY - 10.0F, textW + 12.0F, 20.0F);
            ui.textMiddle(Ui6Context.regular(), text, x + 8.0F, pillY, size, RED);
            ui.canvas().pop();
        } else if (plan != null) {
            ui.textMiddle(Ui6Context.regular(), JelloText.t("kits.complete", "Nothing missing"), x, pillY,
                    Ui6Tokens.type("small").size(), Ui6Theme.inkMuted());
        }

        boolean regearing = this.module.isRegearing();
        String regear = regearing ? JelloText.t("kits.regearing", "Regearing…") : JelloText.t("kits.regearNow", "Regear now");
        boolean canRegear = kit != null && !regearing;
        ui.canvas().push();
        if (!canRegear) {
            ui.canvas().opacity(0.45F);
        }
        boolean pressed = Ui6Widgets.button(ui, "regear", regear, x, y + 296.0F, w, 36.0F, Ui6Widgets.ButtonKind.PRIMARY);
        ui.canvas().pop();
        if (pressed && canRegear) {
            this.onClose();
            this.module.regear();
            return;
        }
        if (Ui6Widgets.button(ui, "save", JelloText.t("kits.save", "Save my inventory"), x, y + 340.0F, w, 36.0F,
                Ui6Widgets.ButtonKind.SECONDARY)) {
            KitStore store = this.module.store();
            Kit target = kit != null ? kit : store.add(null);
            target.saveFrom(inventory);
            store.save();
        }
    }

    private static Ui6Canvas c(Ui6Context ui) {
        return ui.canvas();
    }

    /** A label with its checkbox at the right; a click anywhere in the row flips it. */
    private void check(Ui6Context ui, BooleanSetting setting, String label, float x, float middle, float w, float size) {
        boolean value = setting.getCurrentValue();
        boolean onRow = ui.input.widget("row " + label, x, middle - 15.0F, w - 30.0F, 30.0F, false).clicked();
        ui.textMiddle(Ui6Context.regular(), label, x, middle, size, Ui6Theme.ink());
        boolean wanted = Ui6Controls.checkbox(ui, label, value != onRow, x + w - 20.0F, middle - 10.0F);
        if (wanted != value) {
            setting.setCurrentValue(wanted);
        }
    }

    private @Nullable String keyLabel() {
        KeybindSetting key = this.module.regearKey;
        return key.isBound() ? PaletteIndex.keyLabel(key.getCurrentValue()) : null;
    }
}
