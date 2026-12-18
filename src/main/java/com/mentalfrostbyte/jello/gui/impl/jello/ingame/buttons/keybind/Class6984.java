package com.mentalfrostbyte.jello.gui.impl.jello.ingame.buttons.keybind;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.gui.impl.jello.KeyManager;
import com.mentalfrostbyte.jello.module.Module;

/**
 * A bind target in the keyboard screen: a module, a screen or a profile. Screens are KeyManager screen names now (they
 * were screen classes), and the keyboard UI keeps working in old GLFW key codes, converted to key names here.
 */
public class Class6984 {
    public Module field30212;
    public String field30213;
    /** A profile target (KeyManager "profile" binds); null for modules and screens. */
    public String profile;

    /** A profile bind target. */
    public static Class6984 forProfile(String profileName) {
        Class6984 target = new Class6984((String) null);
        target.profile = profileName;
        return target;
    }

    public Class6984(Module var1) {
        this.field30212 = var1;
    }

    public Class6984(String var1) {
        this.field30213 = var1;
    }

    public String method21596() {
        if (this.profile != null) {
            return this.profile;
        }
        return this.field30212 == null ? this.field30213 : this.field30212.getName();
    }

    public String method21597() {
        if (this.profile != null) {
            return JelloText.t("screens.keybinds.profile", "Profile");
        }
        return this.field30212 == null ? JelloText.t("screens.keybinds.screen", "Screen") : this.field30212.getCategoryBasedOnMode().name();
    }

    /** Binds the GLFW key {@code var1}; 0 (the popover's "remove") unbinds. */
    public void method21598(int var1) {
        String key = var1 == 0 ? null : KeyManager.migrateGlfwKey(var1);
        if (this.profile != null) {
            Client.getInstance().moduleManager.getKeyManager().bindProfile(key, this.profile);
        } else if (this.field30212 == null) {
            Client.getInstance().moduleManager.getKeyManager().bindScreen(key, this.field30213);
        } else {
            Client.getInstance().moduleManager.getKeyManager().bindModule(key, this.field30212);
        }
    }

    /** The bound GLFW key, or -1. */
    public int method21599() {
        if (this.profile != null) {
            return KeyManager.toGlfwKey(Client.getInstance().moduleManager.getKeyManager().getKeybindForProfile(this.profile));
        }
        return KeyManager.toGlfwKey(this.field30212 == null
                ? Client.getInstance().moduleManager.getKeyManager().getKeybindFor(this.field30213)
                : Client.getInstance().moduleManager.getKeyManager().getKeybindFor(this.field30212));
    }
}
