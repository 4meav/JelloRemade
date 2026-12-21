package com.mentalfrostbyte.jello.atlas.hud;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.atlas.hud.gfx.HudPainter;
import com.mentalfrostbyte.jello.atlas.hud.party.DemoParty;
import com.mentalfrostbyte.jello.atlas.hud.party.PartySource;
import com.mentalfrostbyte.jello.event.impl.game.action.EventKeyPress;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.W2Services;
import com.mentalfrostbyte.jello.hud.HudState;
import com.mentalfrostbyte.jello.managers.ModuleManager;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.impl.gui.jello.MiniMap;
import com.mentalfrostbyte.jello.ui6.Ui6Scale;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import team.sdhq.eventBus.EventBus;
import team.sdhq.eventBus.annotations.EventTarget;
import com.mentalfrostbyte.compat.HudCompat;

/**
 * Entry point of the Atlas HUD: MiniMap 2 and the in-world markers, which draw for the MiniMap, Beacons and Waypoints
 * modules. The compass strip ({@link CompassStrip}) is no longer drawn: the Compass module draws the 1.16 one. They
 * take their colours, fonts, radii, shadows and glass from the UI 6 tokens (see {@link HudStyle}); the HUD draws in the
 * Jello 5 style.
 */
public final class AtlasHudEntry {
    private static final Logger LOGGER = LoggerFactory.getLogger("Sigma");
    private static boolean initialized;
    private static boolean failed;

    private AtlasHudEntry() {
    }

    public static void init() {
        if (initialized) {
            return;
        }
        initialized = true;
        HudCompat.attachElementBefore(VanillaHudElements.CROSSHAIR,
                Identifier.fromNamespaceAndPath("sigma", "atlas_markers"), AtlasHudEntry::markers);
        HudCompat.addLast(Identifier.fromNamespaceAndPath("sigma", "atlas_hud"), AtlasHudEntry::hud);
        EventBus.register(new Keys());
        // with chat open (the mouse is free), a click on the minimap opens its options
        ScreenEvents.AFTER_INIT.register((mc, screen, width, height) -> {
            if (screen instanceof ChatScreen) {
                ScreenMouseEvents.allowMouseClick(screen).register((s, event) -> {
                    float k = HudPainter.boardScale();
                    if (event.button() == 0 && active()
                            && MiniMapView.contains(Ui6Scale.mouseX() / k, Ui6Scale.mouseY() / k)) {
                        AtlasHudPanelScreen.open(null);
                        return false;
                    }
                    return true;
                });
            }
        });
        if (DemoParty.requested()) {
            PartySource.install(new DemoParty());
        }
    }

    public static final class Keys {
        @EventTarget
        public void onKey(EventKeyPress event) {
            // isPressed() is a key repeat
            if (event.isPressed() || event.getBlockPos() != null) {
                return;
            }
            if (LookCard.INSTANCE.key(event.getKey())) {
                event.setCancelled(true);
            }
        }
    }

    /** For capture scenarios: Go to (or stop going to) a waypoint of this dimension, so a shot can show the route. */
    public static void devGo(String waypointName) {
        for (Waypoint waypoint : HudWaypoints.visible(Minecraft.getInstance().level)) {
            if (waypoint.name().equals(waypointName)) {
                W2Services.gotoOrStop(waypoint);
                return;
            }
        }
        throw new IllegalArgumentException("no waypoint named " + waypointName);
    }

    static <T extends Module> @Nullable T module(Class<T> type) {
        ModuleManager modules = Client.getInstance().moduleManager;
        return modules == null ? null : modules.getModuleByClass(type);
    }

    static double renderDistanceBlocks() {
        return Minecraft.getInstance().options.getEffectiveRenderDistance() * 16.0;
    }

    private static boolean active() {
        Minecraft mc = Minecraft.getInstance();
        return mc.level != null && mc.player != null && !HudState.isHudHidden()
                && Client.getInstance().moduleManager != null && Client.getInstance().clientMode.isJello();
    }

    private static void markers(GuiGraphicsExtractor graphics, DeltaTracker delta) {
        long probe = com.mentalfrostbyte.jello.ai.dev.PerfProbe.start(); // TODO(release-remove)
        try {
            markersBody(graphics, delta);
        } finally {
            com.mentalfrostbyte.jello.ai.dev.PerfProbe.stop("hud.markers", probe);
        }
    }

    private static void markersBody(GuiGraphicsExtractor graphics, DeltaTracker delta) {
        if (!active() || failed) {
            return;
        }
        var beacons = HudWaypoints.beacons();
        if (beacons != null) {
            LookCard.INSTANCE.place(beacons);
        }
        PartySource party = PartySource.current();
        if (!HudWaypoints.anyWorldMarkers() && party.members().isEmpty() && party.pings().isEmpty() && party.marks().isEmpty()) {
            return;
        }
        Screen screen = Minecraft.getInstance().gui.screen();
        boolean labels = screen == null || screen instanceof ChatScreen || screen instanceof AtlasHudPanelScreen;
        try (HudPainter painter = new HudPainter(graphics)) {
            if (painter.enabled()) {
                WorldMarkers.draw(painter, delta.getGameTimeDeltaPartialTick(false), labels);
            }
        } catch (RuntimeException e) {
            fail(e);
        }
    }

    private static void hud(GuiGraphicsExtractor graphics, DeltaTracker delta) {
        long probe = com.mentalfrostbyte.jello.ai.dev.PerfProbe.start(); // TODO(release-remove)
        try {
            hudBody(graphics, delta);
        } finally {
            com.mentalfrostbyte.jello.ai.dev.PerfProbe.stop("hud.minimap", probe);
        }
    }

    private static void hudBody(GuiGraphicsExtractor graphics, DeltaTracker delta) {
        if (!active() || failed) {
            return;
        }
        // The Compass module draws its 1.16 strip itself again (user, 2026-12-17), so the Atlas strip is not drawn.
        MiniMap map = module(MiniMap.class);
        boolean showMap = map != null && map.isEnabled() && !HudState.isDebugOpen();
        if (!showMap) {
            return;
        }
        float partial = delta.getGameTimeDeltaPartialTick(false);
        try (HudPainter painter = new HudPainter(graphics)) {
            if (!painter.enabled()) {
                return;
            }
            MiniMapView.draw(painter, map, partial);
        } catch (RuntimeException e) {
            fail(e);
        }
    }

    /** A drawing error must not take the game down; say so once and stop drawing. */
    private static void fail(RuntimeException e) {
        failed = true;
        LOGGER.error("The Atlas HUD stopped drawing after an error", e);
    }
}
