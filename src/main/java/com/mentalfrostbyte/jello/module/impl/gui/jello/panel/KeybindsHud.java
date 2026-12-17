package com.mentalfrostbyte.jello.module.impl.gui.jello.panel;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.gui.impl.jello.KeyManager;
import com.mentalfrostbyte.jello.hud.SigmaHudElement;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mojang.blaze3d.platform.InputConstants;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** Lists the modules that have a key, with the key; the ones that are on are bright, the rest dim. */
public class KeybindsHud extends PanelModule {
    private static final float WIDTH = 210.0F;
    private static final float HEADER = 34.0F;
    private static final float ROW = 24.0F;
    private static final float TEXT = 18.0F;
    private static final float KEY = 13.0F;

    /** One bound module. */
    private record Entry(String name, String category, String key, boolean on) {
    }

    private static final List<Entry> SAMPLE = List.of(
            new Entry("AutoTotem", "Item", "K", true),
            new Entry("Freecam", "Player", "F4", false),
            new Entry("KillAura", "Combat", "R", true));

    public KeybindsHud() {
        super(ModuleCategory.GUI, "Keybinds HUD", "Lists your bound modules and their keys", "jello.keybinds");
        this.registerSetting(new BooleanSetting("Only enabled", "Lists only the modules that are on", false));
        this.registerSetting(new ModeSetting("Sort by", "The order of the list", 0, "Name", "Key"));
        this.registerSetting(new BooleanSetting("Key caps", "Draws each key as a small key", true));
        this.registerSetting(new BooleanSetting("Show category", "Adds each module's category", false));
        this.registerSetting(new NumberSetting<Float>("Most rows", "The most modules listed", 12.0F, 3.0F, 30.0F, 1.0F));
        this.registerSetting(new BooleanSetting("Background", "Draws the card behind the list", true));
    }

    @Override
    protected SigmaHudElement.Anchor anchor() {
        return SigmaHudElement.Anchor.TOP_LEFT;
    }

    @Override
    protected int offsetX() {
        return 14;
    }

    @Override
    protected int offsetY() {
        return 640;
    }

    @Override
    protected boolean hasContent() {
        return !this.entries().isEmpty();
    }

    private List<Entry> entries() {
        List<Entry> entries = new ArrayList<>();
        if (Client.getInstance().moduleManager == null) {
            return entries;
        }
        boolean onlyOn = this.getBooleanValueFromSettingName("Only enabled");
        for (KeyManager.Bound bound : Client.getInstance().moduleManager.getKeyManager().getBinds()) {
            if (bound.getKeybindType() != KeyManager.BindType.MODULE) {
                continue;
            }
            Module module = bound.module();
            if (onlyOn && !module.isEnabled()) {
                continue;
            }
            entries.add(new Entry(module.getName(), module.getCategory().name(), label(bound.key()), module.isEnabled()));
        }
        boolean byKey = "Key".equals(this.getStringSettingValueByName("Sort by"));
        entries.sort(Comparator.<Entry, String>comparing(entry -> (byKey ? entry.key() : entry.name()).toLowerCase(Locale.ROOT))
                .thenComparing(Entry::name));
        int most = (int) this.getNumberValueBySettingName("Most rows");
        return entries.size() > most ? entries.subList(0, most) : entries;
    }

    /** The key as a short label: "R", "F4", "Mouse 4", "Ctrl+G". */
    static String label(String keyName) {
        String prefix = "";
        String base = keyName;
        int plus = keyName.lastIndexOf('+');
        if (plus > 0) {
            prefix = "Ctrl+";
            base = keyName.substring(plus + 1);
        }
        String name;
        try {
            name = InputConstants.getKey(base).getDisplayName().getString();
        } catch (RuntimeException e) {
            name = base;
        }
        name = name.replace("Right ", "R ").replace("Left ", "L ").replace("Button ", "Mouse ").replace("Keypad ", "Num ");
        return prefix + (name.length() == 1 ? name.toUpperCase(Locale.ROOT) : name);
    }

    private float capWidth(String key) {
        return Math.max(26.0F, Panels.width(key, KEY) + 14.0F);
    }

    private float width(List<Entry> entries) {
        boolean category = this.getBooleanValueFromSettingName("Show category");
        float width = WIDTH;
        for (Entry entry : entries) {
            float row = 12.0F + Panels.strongWidth(entry.name(), TEXT) + 20.0F + this.capWidth(entry.key()) + 12.0F;
            if (category) {
                row += Panels.width(entry.category(), 13.0F) + 8.0F;
            }
            width = Math.max(width, row);
        }
        return width;
    }

    @Override
    protected SigmaHudElement.Size measure(boolean preview) {
        List<Entry> entries = preview ? SAMPLE : this.entries();
        return new SigmaHudElement.Size(Math.round(this.width(entries)), Math.round(HEADER + ROW * entries.size() + 8.0F));
    }

    @Override
    protected void draw(boolean preview) {
        List<Entry> entries = preview ? SAMPLE : this.entries();
        float width = this.width(entries);
        float height = HEADER + ROW * entries.size() + 8.0F;
        boolean caps = this.getBooleanValueFromSettingName("Key caps");
        boolean category = this.getBooleanValueFromSettingName("Show category");
        if (this.getBooleanValueFromSettingName("Background")) {
            Panels.card(0.0F, 0.0F, width, height);
        }
        Panels.text(12.0F, 7.0F, "Keybinds", 16.0F, Panels.white(0.7F));
        float y = HEADER;
        for (Entry entry : entries) {
            int color = Panels.white(entry.on() ? 0.95F : 0.62F);
            if (entry.on()) {
                Panels.strong(12.0F, y, entry.name(), TEXT, color);
            } else {
                Panels.text(12.0F, y, entry.name(), TEXT, color);
            }
            if (category) {
                float after = 12.0F + (entry.on() ? Panels.strongWidth(entry.name(), TEXT) : Panels.width(entry.name(), TEXT)) + 8.0F;
                Panels.text(after, y + 4.0F, entry.category(), 13.0F, Panels.white(0.45F));
            }
            this.key(entry, width - 12.0F, y + 1.0F, caps);
            y += ROW;
        }
    }

    private void key(Entry entry, float right, float y, boolean caps) {
        if (caps && Panels.six()) {
            float w = this.capWidth(entry.key());
            float x = right - w;
            HudUx.round(x, y, w, 20.0F, 6.0F, entry.on() ? Panels.accent() : Panels.white(0.18F));
            HudUx.roundStroke(x, y, w, 20.0F, 6.0F, 1.0F, Panels.white(0.22F));
            float textY = y + (20.0F - Panels.lineHeight(KEY)) / 2.0F;
            Panels.centre(x + w / 2.0F, textY, entry.key(), KEY, Panels.white(0.95F));
        } else {
            Panels.right(right, y + 1.0F, entry.key(), 15.0F, Panels.white(entry.on() ? 0.95F : 0.6F));
        }
    }
}
