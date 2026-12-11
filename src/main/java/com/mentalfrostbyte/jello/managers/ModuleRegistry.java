package com.mentalfrostbyte.jello.managers;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.util.client.ClientMode;

import java.util.ArrayList;
import java.util.List;

// F3 replaces: temporary stub owned by lane F1 until lane F3's registry is merged.
public final class ModuleRegistry {
    private ModuleRegistry() {
    }

    /**
     * Creates a fresh instance of every module available in {@code mode}.
     */
    public static List<Module> create(ClientMode mode) {
        return new ArrayList<>();
    }
}
