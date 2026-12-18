package com.mentalfrostbyte.jello.module.impl.player.b5qol;

import com.mentalfrostbyte.jello.gui.base.elements.impl.Checkbox;
import com.mentalfrostbyte.jello.gui.base.elements.impl.button.types.TextButton;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.managers.ProfileManager;
import com.mentalfrostbyte.jello.managers.util.profile.Profile;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.client.render.theme.ColorHelper;
import net.minecraft.client.Minecraft;

/**
 * Config codes in the Click GUI's Profiles "+" panel (board 16): Paste code and Copy code under Blank and Duplicate,
 * and "Codes include keybinds". Copy code copies the ticked (current) profile, as Duplicate does, and reads "Copied ✓"
 * for two seconds. Shown in Jello and Jello Legit only.
 */
public final class ConfigCodePanel {
    /** How far the rows push the panel's default-profile list down. */
    public static final int HEIGHT = 84;
    private static final long COPIED_MS = 2000L;

    private ConfigCodePanel() {
    }

    /** True when the panel gets the rows: the code rows only exist in the Jello modes. */
    public static boolean shown() {
        return ConfigCodes.mode() != null;
    }

    /** The rows' height when {@link #shown()}, else 0. */
    public static int height() {
        return shown() ? HEIGHT : 0;
    }

    /** Adds the rows to {@code panel} ({@code width} wide), 40 px below its top; {@code close} folds the panel. */
    public static void install(CustomGuiScreen panel, int width, Runnable close) {
        if (!shown()) {
            return;
        }
        String pasteLabel = JelloText.t("configcode.panel.paste", "Paste code");
        String copyLabel = JelloText.t("configcode.panel.copy", "Copy code");
        String copiedLabel = JelloText.t("configcode.panel.copied", "Copied ✓");
        // A size down from Blank and Duplicate, so the two labels keep a gap in the 250 px panel.
        TextButton paste = new TextButton(panel, "pasteCodeButton", 25, 40, ResourceRegistry.JelloLightFont18.getWidth(pasteLabel), 30,
                ColorHelper.field27961, pasteLabel, ResourceRegistry.JelloLightFont18);
        paste.onClick((element, button) -> {
            close.run();
            ConfigCodes.paste(Minecraft.getInstance().gui.screen());
        });
        panel.addToList(paste);

        int copyW = Math.max(ResourceRegistry.JelloLightFont18.getWidth(copyLabel), ResourceRegistry.JelloLightFont18.getWidth(copiedLabel));
        long[] copiedAt = {0L};
        TextButton copy = new TextButton(panel, "copyCodeButton", width - 25 - copyW, 40, copyW, 30, ColorHelper.field27961, copyLabel,
                ResourceRegistry.JelloLightFont18) {
            @Override
            public void draw(float partialTicks) {
                if (copiedAt[0] != 0L && System.currentTimeMillis() - copiedAt[0] > COPIED_MS) {
                    copiedAt[0] = 0L;
                    this.setText(copyLabel);
                }
                super.draw(partialTicks);
            }
        };
        copy.onClick((element, button) -> {
            ProfileManager profiles = ProfileManager.current();
            Profile current = profiles != null ? profiles.getCurrentConfig() : null;
            if (current != null && ConfigCodes.copy(current, ConfigCodes.includeKeybinds()) >= 0) {
                copiedAt[0] = System.currentTimeMillis();
                copy.setText(copiedLabel);
            }
        });
        panel.addToList(copy);

        String keysLabel = JelloText.t("configcode.panel.keybinds", "Codes include keybinds");
        Checkbox keys = new Checkbox(panel, "codeKeybinds", width - 25 - 24, 84, 24, 24);
        keys.method13705(ConfigCodes.includeKeybinds(), false);
        keys.onPress(element -> ConfigCodes.setIncludeKeybinds(keys.method13703()));
        TextButton label = new TextButton(panel, "codeKeybindsLabel", 25, 83, ResourceRegistry.JelloLightFont14.getWidth(keysLabel), 26,
                new ColorHelper(ClientColors.MID_GREY.getColor()), keysLabel, ResourceRegistry.JelloLightFont14);
        label.onClick((element, button) -> keys.method13704(!keys.method13703()));
        panel.addToList(label);
        panel.addToList(keys);
    }
}
