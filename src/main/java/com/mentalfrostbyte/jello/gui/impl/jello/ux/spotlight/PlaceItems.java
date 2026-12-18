package com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.network.NetModels;
import com.mentalfrostbyte.jello.network.NetworkClient;
import com.mentalfrostbyte.jello.atlas.AtlasEntry;
import com.mentalfrostbyte.jello.atlas.AtlasPartyFeed;
import com.mentalfrostbyte.jello.atlas.party.AtlasParty;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.W2Services;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxIcons;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.pill.StatusPill;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.WaypointStore;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import org.jspecify.annotations.Nullable;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Jello Atlas places: the player's waypoints and the ones the party shared. */
final class PlaceItems {
    private PlaceItems() {
    }

    static void add(List<PaletteItem> items) {
        if (!W2Services.inWorld()) {
            return;
        }

        Set<UUID> seen = new HashSet<>();
        for (Waypoint waypoint : WaypointStore.current().all()) {
            seen.add(waypoint.id());
            items.add(place(waypoint, null));
        }

        AtlasPartyFeed feed = AtlasParty.current();
        if (feed != null && feed.connected()) {
            for (AtlasPartyFeed.Folder folder : feed.folders()) {
                for (AtlasPartyFeed.Shared shared : folder.waypoints()) {
                    if (seen.add(shared.waypoint().id())) {
                        items.add(place(shared.waypoint(), shared.ownerName()));
                    }
                }
            }
        }
    }

    /** @param sharedBy the party member who shared it, or null for one of the player's own */
    private static PaletteItem place(Waypoint waypoint, @Nullable String sharedBy) {
        String dimension = W2Services.dimensionName(waypoint.dim());
        String coords = W2Services.formatCoords(waypoint.pos(), waypoint.yKnown());
        String subtitle = dimension + "  ·  " + coords + "  ·  " + (sharedBy == null ? JelloText.t("spotlight.place.atlasPlace", "Atlas place") : JelloText.t("spotlight.place.sharedBy", "shared by {0}", sharedBy));
        PaletteItem item = new PaletteItem(PaletteItem.Kind.PLACE, "waypoint:" + waypoint.id(), waypoint.name(), subtitle,
                UxIcons.WAYPOINT);
        item.art = new PaletteItem.Art.Tile(0xFF000000 | waypoint.color(), UxIcons.WAYPOINT);
        item.alt = "place waypoint atlas " + dimension;
        item.right = () -> {
            double d = distance(waypoint);
            return d < 0 ? dimension : W2Services.formatDistance(d);
        };
        item.rightTabular = true;
        item.heading = () -> heading(waypoint);
        item.distance = () -> {
            double d = distance(waypoint);
            return d < 0 ? Double.MAX_VALUE : d;
        };
        double d = distance(waypoint);
        item.boost = d < 0 ? 0 : 20 + (int) Math.max(0.0, 20.0 - d / 50.0);
        item.run = host -> {
            host.closeQuietly();
            AtlasEntry.show(waypoint);
        };
        item.second = host -> {
            host.closeQuietly();
            PaletteIndex.gotoWaypoint(waypoint);
        };
        if (sharedBy == null) {
            item.tab = () -> WaypointStore.current().byId(waypoint.id()).ifPresent(live -> {
                WaypointStore.current().update(live.withVisible(!live.visible()));
                StatusPill.post(UxIcons.WAYPOINT, live.visible() ? JelloText.t("spotlight.place.markerOff", "HUD marker off") : JelloText.t("spotlight.place.markerOn", "HUD marker on"), live.name());
            });
        }

        menu(item, waypoint, sharedBy == null);
        return item;
    }

    private static void menu(PaletteItem item, Waypoint waypoint, boolean own) {
        item.more.add(new PaletteItem.Action(JelloText.t("spotlight.quick.showOnAtlas", "Show on Atlas"), UxIcons.MAP, JelloText.t("spotlight.key.return", "Return"), item.run));
        item.more.add(new PaletteItem.Action(PaletteIndex.goThereLabel(), UxIcons.GO, JelloText.t("spotlight.key.shiftReturn", "Shift+Return"), item.second));
        AtlasPartyFeed feed = AtlasParty.current();
        if (own && feed != null && feed.connected()) {
            // the count the party panel shows
            NetModels.Party party = NetworkClient.get().party();
            String size = JelloText.t("spotlight.party.size", "{0} of 8", party == null ? feed.members().size() + 1 : party.members().size());
            item.more.add(new PaletteItem.Action(JelloText.t("spotlight.place.share", "Share with party"), UxIcons.FRIEND, size, host -> {
                AtlasPartyFeed live = AtlasParty.current();
                if (live != null && live.connected()) {
                    live.share(waypoint);
                    StatusPill.post(UxIcons.FRIEND, JelloText.t("spotlight.place.shared", "Shared with the party"), waypoint.name());
                }

                host.closeQuietly();
            }));
        }

        String text = waypoint.yKnown() ? waypoint.pos().getX() + " " + waypoint.pos().getY() + " " + waypoint.pos().getZ()
                : waypoint.pos().getX() + " " + waypoint.pos().getZ();
        item.more.add(new PaletteItem.Action(JelloText.t("spotlight.place.copyCoords", "Copy coords"), UxIcons.COPY, text, host -> {
            Minecraft.getInstance().keyboardHandler.setClipboard(text);
            StatusPill.post(UxIcons.COPY, JelloText.t("spotlight.copied", "Copied"), text);
            host.closeQuietly();
        }));
        item.more.add(PaletteIndex.pin(item));
        item.more.add(new PaletteItem.Action(JelloText.t("spotlight.place.edit", "Edit place"), UxIcons.EDIT, host -> {
            host.closeQuietly();
            AtlasEntry.show(waypoint);
        }));
        if (own) {
            item.more.add(new PaletteItem.Action(JelloText.t("spotlight.place.delete", "Delete place"), UxIcons.CROSS, host -> {
                WaypointStore.current().remove(waypoint.id());
                StatusPill.post(UxIcons.CROSS, JelloText.t("spotlight.place.deleted", "Deleted place"), waypoint.name());
                host.rebuild();
            }, "", true));
        }
    }

    /** Blocks away, or below 0 when it is in another dimension. */
    private static double distance(Waypoint waypoint) {
        return W2Services.distanceTo(waypoint.pos(), waypoint.dim(), waypoint.yKnown());
    }

    /** The way to it relative to where the player looks (0 ahead, 90 to the right), NaN when not in this dimension. */
    private static double heading(Waypoint waypoint) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || !mc.level.dimension().equals(waypoint.dim())) {
            return Double.NaN;
        }

        double dx = waypoint.pos().getX() + 0.5 - mc.player.getX();
        double dz = waypoint.pos().getZ() + 0.5 - mc.player.getZ();
        double yaw = Math.toDegrees(Math.atan2(-dx, dz));
        return Mth.wrapDegrees(yaw - mc.player.getYRot());
    }
}
