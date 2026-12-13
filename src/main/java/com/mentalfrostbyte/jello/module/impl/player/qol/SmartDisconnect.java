package com.mentalfrostbyte.jello.module.impl.player.qol;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import org.jspecify.annotations.Nullable;

/** The pause menu's Disconnect / Save and Quit button asks for confirmation first (mixin.pvpqol.ReportingContextMixin). */
public class SmartDisconnect extends Module {
    public SmartDisconnect() {
        super(ModuleCategory.MISC, "SmartDisconnect", "Asks before the pause menu disconnects you");
    }

    public static @Nullable SmartDisconnect active() {
        SmartDisconnect module = Client.getInstance().getModule(SmartDisconnect.class);
        return module != null && module.isEnabled() ? module : null;
    }
}
