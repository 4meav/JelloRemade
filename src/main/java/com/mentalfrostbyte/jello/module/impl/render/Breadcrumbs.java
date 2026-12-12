package com.mentalfrostbyte.jello.module.impl.render;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.maps.MapView;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ColorSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.waypoint.trail.BreadcrumbTrail;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.Objects;

/**
 * Breadcrumbs: the trail you walked, a point every 2 blocks, up to "Trail length" points per dimension of the current
 * world (in memory, cleared on a new world). Drawn through walls as a thin line that fades with age, and on Maps
 * ({@link BreadcrumbTrail}). Replaces upstream's 24-block Render module of the same name (user's choice, 2026-12-11):
 * same name, "Fade Out" and "Color" kept for profiles, now in World. The class stays in this package so lane M4's
 * world-render self-test still finds it.
 */
public class Breadcrumbs extends Module {
    private static boolean worldPassRegistered;
    private static Breadcrumbs active;
    private String worldKey;

    public Breadcrumbs() {
        super(ModuleCategory.WORLD, "Breadcrumbs", "Shows the trail you walked, in the world and on Maps");
        this.registerSetting(new NumberSetting<>("Trail length", "Points kept per dimension (one every 2 blocks)", 2000.0F, 100.0F, 5000.0F, 100.0F));
        this.registerSetting(new BooleanSetting("Fade Out", "Older parts of the trail fade out", true));
        this.registerSetting(new ColorSetting("Color", "The trail color", ClientColors.LIGHT_GREYISH_BLUE.getColor()));
        if (!worldPassRegistered) {
            worldPassRegistered = true;
            UxRender.onWorldPass(Breadcrumbs::drawInWorld);
        }
    }

    /** The enabled module, for Maps; null when off. */
    public static Breadcrumbs active() {
        return active;
    }

    /** Maps: the trail under the route, when the module is on. One call from the map frame's draw. */
    public static void drawOnMap(MapView view, float ox, float oy, float alpha) {
        Breadcrumbs module = active;
        if (module != null && module.isEnabled()) {
            BreadcrumbTrail.drawOnMap(view, ox, oy, alpha, module.color());
        }
    }

    public int color() {
        return this.parseSettingValueToIntBySettingName("Color");
    }

    @Override
    public void onEnable() {
        active = this;
    }

    @Override
    public void onDisable() {
        active = null;
        BreadcrumbTrail.clear();
    }

    @EventTarget
    public void onUpdate(EventUpdate event) {
        active = this;
        BreadcrumbTrail.setCap(Math.round(this.getNumberValueBySettingName("Trail length")));
        BreadcrumbTrail.tick();
    }

    /** A new world or server clears every trail; a dimension change keeps each dimension's own. */
    @EventTarget
    public void onWorldLoad(EventLoadWorld event) {
        String key = Client.getInstance().waypointsManager == null ? null : Client.getInstance().waypointsManager.getWorldKey();
        if (!Objects.equals(key, this.worldKey)) {
            this.worldKey = key;
            BreadcrumbTrail.clear();
        }
    }

    private static void drawInWorld() {
        Breadcrumbs module = active;
        if (module != null && module.isEnabled()) {
            BreadcrumbTrail.drawInWorld(module.color(), module.getBooleanValueFromSettingName("Fade Out"));
        }
    }
}
