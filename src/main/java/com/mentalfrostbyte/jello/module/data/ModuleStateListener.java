package com.mentalfrostbyte.jello.module.data;

import com.mentalfrostbyte.jello.module.Module;

/**
 * Told when a {@link ModuleWithModuleSettings} switches its active mode (drives the ClickGUI mode panels).
 */
public interface ModuleStateListener {
    void onModuleEnabled(ModuleWithModuleSettings parent, Module module, boolean enabled);
}
