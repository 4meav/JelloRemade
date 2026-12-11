package com.mentalfrostbyte.jello.module.impl.gui.jello;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/** Port of upstream {@code module/impl/gui/jello/BrainFreeze} (f07acc6b): a toggle that the Jello ClickGUI reads to show its snow overlay. */
public class BrainFreeze extends Module {
    public BrainFreeze() {
        super(ModuleCategory.GUI, "BrainFreeze", "Render snow in the ClickGUI");
    }
}
