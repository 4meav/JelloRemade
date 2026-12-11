package com.mentalfrostbyte.jello.gui.impl.jello.baritone.common;

import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.WaypointIcons;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Waypoint icon keys drawn as vanilla items. Sigma has no icon art for these, and item icons are already
 * accepted as 26.x-looking (plan section 9), so the edit card and the list rows use them.
 */
public final class WaypointIconItems {
    private WaypointIconItems() {
    }

    public static ItemStack stack(String icon) {
        if (icon == null) {
            return new ItemStack(Items.COMPASS);
        }

        return switch (icon) {
            case WaypointIcons.HOME -> new ItemStack(Items.BED.pick(DyeColor.RED));
            case WaypointIcons.STAR -> new ItemStack(Items.NETHER_STAR);
            case WaypointIcons.FLAG -> new ItemStack(Items.BANNER.white());
            case WaypointIcons.PORTAL -> new ItemStack(Items.OBSIDIAN);
            case WaypointIcons.STASH -> new ItemStack(Items.CHEST);
            case WaypointIcons.DEATH -> new ItemStack(Items.SKELETON_SKULL);
            default -> new ItemStack(Items.COMPASS);
        };
    }

    /** Default icon for a waypoint type (death → skull, portal → obsidian, ...). */
    public static String defaultIcon(Waypoint.Type type) {
        return switch (type) {
            case DEATH -> WaypointIcons.DEATH;
            case PORTAL -> WaypointIcons.PORTAL;
            case STASH -> WaypointIcons.STASH;
            case LOGOUT -> WaypointIcons.FLAG;
            case MANUAL -> WaypointIcons.PIN;
        };
    }
}
