package com.mentalfrostbyte.jello.gui.impl.jello.ingame.buttons.keybind;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.gui.impl.jello.KeyManager;
import com.mentalfrostbyte.jello.module.Module;

/**
 * A bind target in the keyboard screen: a module or a screen. Screens are KeyManager screen names now (they were
 * screen classes), and the keyboard UI keeps working in old GLFW key codes, converted to key names here.
 */
public class Class6984 {
    public Module field30212;
    public String field30213;

    public Class6984(Module var1) {
        this.field30212 = var1;
    }

    public Class6984(String var1) {
        this.field30213 = var1;
    }

    public String method21596() {
        return this.field30212 == null ? this.field30213 : this.field30212.getName();
    }

    public String method21597() {
        return this.field30212 == null ? "Screen" : this.field30212.getCategoryBasedOnMode().name();
    }

    /** Binds the GLFW key {@code var1}; 0 (the popover's "remove") unbinds. */
    public void method21598(int var1) {
        String key = var1 == 0 ? null : KeyManager.migrateGlfwKey(var1);
        if (this.field30212 == null) {
            Client.getInstance().moduleManager.getKeyManager().bindScreen(key, this.field30213);
        } else {
            Client.getInstance().moduleManager.getKeyManager().bindModule(key, this.field30212);
        }
    }

    /** The bound GLFW key, or -1. */
    public int method21599() {
        return KeyManager.toGlfwKey(this.field30212 == null
                ? Client.getInstance().moduleManager.getKeyManager().getKeybindFor(this.field30213)
                : Client.getInstance().moduleManager.getKeyManager().getKeybindFor(this.field30212));
    }
}
