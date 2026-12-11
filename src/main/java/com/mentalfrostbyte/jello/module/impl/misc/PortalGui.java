package com.mentalfrostbyte.jello.module.impl.misc;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.item.util.ItemModuleUtil;

/**
 * Portals (upstream PortalGui, renamed; legacy name "PortalGui"): screens stay open while you stand in a nether portal.
 * Upstream cleared {@code inPortal} every tick; on 26.3 {@code LocalPlayerPortalsMixin} makes the portal check that
 * closes screens ({@code Screen.isAllowedInPortal}) pass while this is on.
 */
public class PortalGui extends Module {
    public PortalGui() {
        super(ModuleCategory.MISC, "Portals", "Allows GUIs while in nether portal");
        this.addLegacyName("PortalGui");
    }

    /** True while Portals is on. */
    public static boolean allowsScreens() {
        Module portals = ItemModuleUtil.findModule("Portals");
        return portals != null && portals.isEnabled();
    }
}
