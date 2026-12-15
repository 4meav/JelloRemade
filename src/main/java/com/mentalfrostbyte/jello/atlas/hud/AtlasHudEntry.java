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
import com.mentalfrostbyte.jello.module.impl.gui.jello.Compass;
import com.mentalfrostbyte.jello.module.impl.gui.jello.MiniMap;
import com.mentalfrostbyte.jello.ui6.Ui6Scale;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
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

/**
 * Entry point of the Atlas HUD: MiniMap 2, the compass strip and the in-world markers, which draw for the MiniMap,
 * Compass, Beacons and Waypoints modules. They look like whichever style is on because they take their colours, fonts,
 * radii, shadows and glass from the UI 6 tokens (see {@link HudStyle}).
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
        HudElementRegistry.attachElementBefore(VanillaHudElements.CROSSHAIR,
                Identifier.fromNamespaceAndPath("sigma", "atlas_markers"), AtlasHudEntry::markers);
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("sigma", "atlas_hud"), AtlasHudEntry::hud);
        EventBus.register(new Keys());
        // the status effect icons sit where MiniMap 2 does: move them left of it
        HudElementRegistry.replaceElement(VanillaHudElements.MOB_EFFECTS,
                effects -> (graphics, delta) -> effects(effects, graphics, delta));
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

    /**
     * Window pixels that the top right of the HUD is taken by MiniMap 2, for the module list to start under it; 0 when
     * the map is off or the player moved it.
     */
    public static int topRightReserved() {
        return MiniMapView.reservedHeight();
    }

    private static void effects(HudElement effects, GuiGraphicsExtractor graphics, DeltaTracker delta) {
        float shift = MiniMapView.reservedWidth() * HudPainter.boardScale() * Ui6Scale.get()
                / (float) Minecraft.getInstance().getWindow().getGuiScale();
        graphics.pose().pushMatrix();
        graphics.pose().translate(-shift, 0.0F);
        effects.extractRenderState(graphics, delta);
        graphics.pose().popMatrix();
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
        if (!active() || failed) {
            return;
        }
        PartySource party = PartySource.current();
        if (!HudWaypoints.anyWorldMarkers() && party.members().isEmpty() && party.pings().isEmpty()) {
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
        if (!active() || failed) {
            return;
        }
        MiniMap map = module(MiniMap.class);
        Compass compass = module(Compass.class);
        boolean showMap = map != null && map.isEnabled() && !HudState.isDebugOpen();
        boolean showCompass = compass != null && compass.isEnabled();
        if (!showMap && !showCompass) {
            return;
        }
        float partial = delta.getGameTimeDeltaPartialTick(false);
        try (HudPainter painter = new HudPainter(graphics)) {
            if (!painter.enabled()) {
                return;
            }
            if (showCompass) {
                CompassStrip.draw(painter, compass, partial);
            }
            if (showMap) {
                MiniMapView.draw(painter, map, partial);
            }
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
