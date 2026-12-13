package com.mentalfrostbyte.jello.gui.impl.jello.ingame.clickgui;

import com.mentalfrostbyte.jello.gui.base.elements.impl.Dropdown;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.managers.ProfileManager;
import com.mentalfrostbyte.jello.managers.util.profile.Profile;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The profile switcher at the top right of the ClickGUI (the top centre is the status pill's): a white pill naming
 * the current profile that opens the list of
 * profiles; picking one switches to it with a "Profile: name" toast ({@link ProfileManager#switchTo}). It shows only
 * while there are two or more profiles, so a user with just the default profile sees the 1.16 ClickGUI.
 */
public class ProfileSwitcher extends Dropdown {
    private static final String PREFIX = "Profile: ";
    private static final int HEIGHT = 24;
    private static final int TOP = 8;
    private static final int RIGHT = 10;

    /** The profiles and current profile this switcher shows ({@link #signature()}); it is rebuilt when they change. */
    public final String signature;

    private ProfileSwitcher(CustomGuiScreen parent, int x, int width, List<String> names, int index, String signature) {
        super(parent, "profileSwitcher", x, TOP, width, HEIGHT, names, index);
        this.signature = signature;
        this.onPress(element -> {
            ProfileManager profiles = ProfileManager.current();
            if (profiles != null && this.getIndex() >= 0 && this.getIndex() < this.values.size()) {
                profiles.switchTo(this.values.get(this.getIndex()), "ClickGUI");
            }
        });
    }

    /** A switcher at the top right of {@code screenWidth}, or null while there are fewer than two profiles. */
    public static @Nullable ProfileSwitcher create(CustomGuiScreen parent, int screenWidth) {
        ProfileManager profiles = ProfileManager.current();
        String signature = signature();
        if (profiles == null || signature == null) {
            return null;
        }
        List<String> names = new ArrayList<>();
        int index = 0;
        int width = 0;
        for (Profile profile : profiles.getAllConfigs()) {
            if (profile == profiles.getCurrentConfig()) {
                index = names.size();
            }
            names.add(profile.profileName);
            width = Math.max(width, ResourceRegistry.JelloLightFont18.getWidth(PREFIX + profile.profileName));
        }
        width = Math.max(150, Math.min(280, width + 44));
        return new ProfileSwitcher(parent, screenWidth - width - RIGHT, width, names, index, signature);
    }

    /** The profile names and the current one, or null while there are fewer than two profiles. */
    public static @Nullable String signature() {
        ProfileManager profiles = ProfileManager.current();
        if (profiles == null || profiles.getAllConfigs().size() < 2) {
            return null;
        }
        StringBuilder signature = new StringBuilder();
        for (Profile profile : profiles.getAllConfigs()) {
            signature.append(profile == profiles.getCurrentConfig() ? '*' : '|').append(profile.profileName);
        }
        return signature.toString();
    }

    @Override
    public String getText() {
        String name = super.getText();
        return name == null ? null : PREFIX + name;
    }

    @Override
    public void draw(float partialTicks) {
        // A white pill with the panels' soft shadow, so the label reads on the blurred backdrop.
        float x = (float) this.getXA();
        float y = (float) this.getYA();
        float width = (float) this.getWidthA();
        float height = (float) this.getHeightA();
        RenderUtil.drawRoundedRect(x, y, width, height, 10.0F, partialTicks * 0.35F);
        RenderUtil.drawRoundedRect(x, y, width, height, 4.0F, RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), partialTicks));
        super.draw(partialTicks);
    }
}
