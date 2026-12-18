package com.mentalfrostbyte.jello.module.impl.world.b5;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.gui.impl.jello.KeyManager;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight.PaletteIndex;
import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.WaypointStore;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Portal Linker (board 03): near a nether portal, a card says where the portal leads, which of your known portals on
 * the other side will catch you, and where the game will build one if none will, with a small Atlas map of the other
 * side; the maps key then opens Atlas on the exit point. The client's auto waypoints save both ends of every trip, so
 * the card knows a portal next time; when a portal moved, its waypoint moves with it ({@link PortalMoves}). It reads
 * only what the client already knows (your position and your own portal waypoints) and sends nothing.
 */
public class PortalLinker extends Module {
    private static final int SCAN_EVERY = 5;

    /** What the card shows; replaced as a whole each scan. */
    record Shown(String from, BlockPos at, ResourceKey<Level> to, PortalLink.Link link) {
    }

    private final NumberSetting<Float> within;
    final BooleanSetting miniMap;
    private final PortalMoves moves = new PortalMoves();

    private volatile @Nullable Shown shown;
    private int ticks;

    public PortalLinker() {
        super(ModuleCategory.WORLD, "PortalLinker", "Near a nether portal: where it leads and which of your portals catches you");
        this.registerSetting(this.within = new NumberSetting<>("Show within", "Blocks from a portal at which the card shows", 4.0F, 1.0F, 8.0F, 1.0F));
        this.registerSetting(this.miniMap = new BooleanSetting("Mini map", "An Atlas map of the other side beside the card", true));
        HudRegistry.register(new PortalLinkerCard(this));
    }

    @Override
    public void onDisable() {
        this.shown = null;
        this.moves.reset();
    }

    @EventTarget
    public void onLoadWorld(EventLoadWorld event) {
        this.shown = null;
    }

    @EventTarget
    public void onUpdate(EventUpdate event) {
        if (mc.player == null || mc.level == null) {
            return;
        }
        this.moves.tick(mc);
        if (++this.ticks % SCAN_EVERY == 0) {
            this.shown = this.scan();
        }
    }

    /** The maps key opened {@code atlas} (no screen was open): while the card shows, centre it on the exit point. */
    public static void onMapsKey(Screen atlas) {
        Client client = Client.getInstance();
        Module module = client == null || client.moduleManager == null ? null : client.moduleManager.getModuleMap().get(PortalLinker.class);
        if (module instanceof PortalLinker linker && linker.isEnabled() && linker.shown != null) {
            Shown shown = linker.shown;
            AtlasPeek.showAt(atlas, shown.to(), shown.link().exit().getX() + 0.5, shown.link().exit().getZ() + 0.5);
        }
    }

    @Nullable Shown shown() {
        return this.shown;
    }

    private @Nullable Shown scan() {
        ResourceKey<Level> here = mc.level.dimension();
        boolean toNether;
        if (here == Level.OVERWORLD) {
            toNether = true;
        } else if (here == Level.NETHER) {
            toNether = false;
        } else {
            return null;
        }
        BlockPos portal = this.nearestPortal(Math.round(this.within.getCurrentValue()));
        if (portal == null) {
            return null;
        }
        // standing in the portal: the game uses your own position; near it, the middle of the nearest portal block
        AABB box = mc.player.getBoundingBox();
        boolean inside = box.intersects(new AABB(portal));
        double x = inside ? mc.player.getX() : portal.getX() + 0.5;
        double y = inside ? mc.player.getY() : portal.getY();
        double z = inside ? mc.player.getZ() : portal.getZ() + 0.5;
        BlockPos exit = PortalLink.exit(x, y, z, toNether);
        ResourceKey<Level> to = toNether ? Level.NETHER : Level.OVERWORLD;
        PortalLink.Link link = PortalLink.link(exit, toNether, known(to));
        return new Shown(here == Level.NETHER ? "nether" : "overworld", mc.player.blockPosition(), to, link);
    }

    /** The nether portal block nearest the player within {@code range} blocks, or null. */
    private @Nullable BlockPos nearestPortal(int range) {
        BlockPos feet = mc.player.blockPosition();
        BlockPos best = null;
        double bestDistance = Double.MAX_VALUE;
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int dx = -range; dx <= range; dx++) {
            for (int dy = -range; dy <= range; dy++) {
                for (int dz = -range; dz <= range; dz++) {
                    at.set(feet.getX() + dx, feet.getY() + dy, feet.getZ() + dz);
                    if (mc.level.getBlockState(at).is(Blocks.NETHER_PORTAL)) {
                        double distance = at.distToCenterSqr(mc.player.position());
                        if (distance < bestDistance) {
                            bestDistance = distance;
                            best = at.immutable();
                        }
                    }
                }
            }
        }
        return best;
    }

    /** Your portal waypoints in {@code dimension}. */
    private static List<PortalLink.Known> known(ResourceKey<Level> dimension) {
        List<PortalLink.Known> known = new ArrayList<>();
        for (Waypoint waypoint : WaypointStore.current().inDimension(dimension)) {
            if (waypoint.type() == Waypoint.Type.PORTAL) {
                known.add(new PortalLink.Known(waypoint.name(), waypoint.pos()));
            }
        }
        return known;
    }

    /** "808 · 70 · −1200". */
    static String coords(BlockPos pos) {
        return number(pos.getX()) + " · " + number(pos.getY()) + " · " + number(pos.getZ());
    }

    static String number(int value) {
        return value < 0 ? "−" + -(long) value : Integer.toString(value);
    }

    /** A name the player gave the portal, or null for the names Jello gives portals it records by itself. */
    static @Nullable String givenName(String name) {
        String lower = name.toLowerCase(Locale.ROOT).trim();
        return lower.isEmpty() || lower.equals("portal") || lower.startsWith("portal to ") ? null : name;
    }

    static String sideName(ResourceKey<Level> dimension) {
        return dimension == Level.NETHER
                ? JelloText.t("portallinker.side.nether", "Nether side")
                : JelloText.t("portallinker.side.overworld", "Overworld side");
    }

    static String dimensionName(ResourceKey<Level> dimension) {
        return dimension == Level.NETHER
                ? JelloText.t("portallinker.dim.nether", "Nether")
                : JelloText.t("portallinker.dim.overworld", "Overworld");
    }

    /** The key that opens Atlas ("M"), or null when unbound. */
    static @Nullable String atlasKey() {
        Client client = Client.getInstance();
        if (client == null || client.moduleManager == null) {
            return null;
        }
        return PaletteIndex.keyLabel(client.moduleManager.getKeyManager().getKeybindFor(KeyManager.MAPS_SCREEN));
    }
}
