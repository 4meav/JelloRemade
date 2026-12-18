package com.mentalfrostbyte.jello.network.dev;

import com.mentalfrostbyte.jello.cosmetics.Cosmetic;
import com.mentalfrostbyte.jello.cosmetics.CosmeticCategory;
import com.mentalfrostbyte.jello.cosmetics.CosmeticStore;
import com.mentalfrostbyte.jello.cosmetics.Emote;
import com.mentalfrostbyte.jello.cosmetics.EmotePlayer;
import com.mentalfrostbyte.jello.cosmetics.WardrobeScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxScreens;
import com.mentalfrostbyte.jello.hud.HudLayoutStore;
import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.hud.SigmaHudElement;
import com.mentalfrostbyte.jello.hud.party.PartyHud;
import com.mentalfrostbyte.jello.hud.party.PartyListOptions;
import com.mentalfrostbyte.jello.hud.party.PartyListOptionsScreen;
import com.mentalfrostbyte.jello.network.LegitServers;
import com.mentalfrostbyte.jello.network.NetworkEntry;
import com.mentalfrostbyte.jello.network.NetModels;
import com.mentalfrostbyte.jello.network.NetworkClient;
import com.mentalfrostbyte.jello.network.NetworkMock;
import com.mentalfrostbyte.jello.network.ui.FriendsScreen;
import com.mentalfrostbyte.jello.network.ui.OrbitHubScreen;
import net.minecraft.client.gui.screens.Screen;
import com.mentalfrostbyte.jello.network.ui.ProfileScreen;
import com.mentalfrostbyte.jello.network.ui.Toasts;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.WaypointIcons;
import net.minecraft.client.Minecraft;

/**
 * The capture runner's {@code net <board>} command (boards need {@code -Djello.network.mock=true}). Mock or not:
 * {@code net share} shares a pin with the party, {@code net puppets} stands the other members in front of the player,
 * {@code net wear} puts cosmetics on and {@code net emote} waves.
 */
public final class NetworkCapture {
    private NetworkCapture() {
    }

    public static void run(Minecraft mc, String board) {
        if (board.startsWith("page ")) {
            // net page <home|party|privacy|account|profile>: the open hub's page, keeping the scene.
            String page = board.substring(5).trim();
            Screen parent = mc.gui.screen() instanceof OrbitHubScreen ? null : mc.gui.screen();
            if (page.equals("profile")) {
                mc.gui.setScreen(ProfileScreen.self(new OrbitHubScreen(OrbitHubScreen.Page.HOME, parent)));
            } else {
                mc.gui.setScreen(new OrbitHubScreen(OrbitHubScreen.Page.valueOf(page.toUpperCase(java.util.Locale.ROOT)),
                        parent));
            }

            return;
        }

        if (partyListCommand(mc, board)) {
            return;
        }

        if (board.startsWith("pings")) {
            pings(mc, board.substring(5).trim());
            return;
        }

        if (!board.equals("skins") && !board.equals("wardrobe-notjoined")) {
            NetworkMock.scene(board);
        }

        switch (board) {
            case "friends" -> mc.gui.setScreen(new FriendsScreen());
            case "share" -> NetworkClient.get().shareWaypoint(Waypoint.create("Harbor", mc.player.blockPosition().offset(14, 0, 10),
                    mc.level.dimension(), 0xFF3D99F6, WaypointIcons.PIN, Waypoint.Type.MANUAL));
            case "puppets" -> puppets(mc);
            case "wear" -> wearOutfit();
            case "emote" -> EmotePlayer.play(Emote.WAVE);
            // Orbit's button states: the scene only, so the main menu stays open under them.
            case "notjoined", "signingin", "offline", "signedin", "unread", "invite", "nomicrosoft", "down", "signedout" -> {
            }
            // Skins as the hub's tile opens it (the hub comes back when it closes).
            case "skins" -> {
                NetworkEntry.reopenHubAfter(OrbitHubScreen.Page.HOME);
                UxScreens.open(com.mentalfrostbyte.jello.gui.impl.jello.skins.SkinsScreen::new);
            }
            case "wardrobe-notjoined" -> {
                NetworkEntry.reopenHubAfter(OrbitHubScreen.Page.HOME);
                UxScreens.open(WardrobeScreen::new);
            }
            case "hub" -> mc.gui.setScreen(new OrbitHubScreen(OrbitHubScreen.Page.HOME, mc.gui.screen()));
            case "profile" -> mc.gui.setScreen(new ProfileScreen(NetworkMock.profileFriend(), new FriendsScreen()));
            case "wardrobe" -> {
                wearOutfit();
                UxScreens.open(() -> {
                    WardrobeScreen wardrobe = new WardrobeScreen();
                    wardrobe.showCategory(CosmeticCategory.WINGS);
                    return wardrobe;
                });
            }
            default -> mc.gui.setScreen(null);
        }
    }

    /**
     * The party list and Jello Legit shots, keeping the scene: {@code net server <host>|none} (the world counts as that
     * server), {@code net legit reset|allow|sample}, {@code net partyopts compact|expanded|nearest|party|reset},
     * {@code net partyoptions} (the options card), {@code net gear} (the friends panel's gear), {@code net hudshow} (shows
     * the list, which starts hidden in Legit). True when {@code board} was one of them.
     */
    private static boolean partyListCommand(Minecraft mc, String board) {
        String[] words = board.trim().split("\\s+");
        switch (words[0]) {
            case "server" -> {
                if (words.length < 2 || words[1].equals("none")) {
                    System.clearProperty("jello.network.world");
                } else {
                    System.setProperty("jello.network.world", words[1]);
                }
            }
            case "legit" -> {
                NetModels.ServerRef here = NetworkClient.currentServer();
                String what = words.length < 2 ? "" : words[1];
                switch (what) {
                    case "reset" -> {
                        LegitServers.clear();
                        NetworkEntry.forgetAsked();
                    }
                    case "allow" -> {
                        if (here != null) {
                            LegitServers.set(here.address(), true, LegitServers.How.SWITCH);
                            Toasts.closeAsk(here.address());
                        }
                    }
                    case "quiet" -> {
                        // close the ask without answering it, for shots it would cover
                        if (here != null) {
                            Toasts.closeAsk(here.address());
                        }
                    }
                    case "sample" -> {
                        long now = System.currentTimeMillis();
                        LegitServers.put("hypixel.net", false, now - 26 * 3_600_000L, LegitServers.How.RULES);
                        LegitServers.put("pinegrove.mc-host.net", false, now - 2 * 3_600_000L, LegitServers.How.NOT_NOW);
                        LegitServers.put("bluecove-smp.net", true, now - 3 * 86_400_000L - 3_600_000L,
                                LegitServers.How.SWITCH);
                    }
                    default -> {
                    }
                }
            }
            case "partyopts" -> {
                String what = words.length < 2 ? "" : words[1];
                switch (what) {
                    case "compact" -> PartyListOptions.setCompact(true);
                    case "expanded" -> PartyListOptions.setCompact(false);
                    case "nearest" -> PartyListOptions.setNearestFirst(true);
                    case "party" -> PartyListOptions.setNearestFirst(false);
                    case "reset" -> PartyListOptions.reset();
                    default -> {
                    }
                }
            }
            case "partyoptions" -> PartyListOptionsScreen.open(null);
            case "gear" -> mc.gui.setScreen(new FriendsScreen().withSettingsOpen());
            case "hudshow" -> {
                SigmaHudElement element = HudRegistry.get(PartyHud.ID);
                if (element != null) {
                    HudLayoutStore.set(PartyHud.ID, HudLayoutStore.get(element).withShown(true));
                }
            }
            default -> {
                return false;
            }
        }

        return true;
    }

    /** Client-side stand-ins, so what the other members wear has someone to be drawn on. */
    /**
     * Orbit pings ({@code net pings <scene>}): the mock scenes (demo, near, far, walls, stack, edge, feed, local, solo),
     * {@code wheel} (the wheel over the demo, Danger hovered), {@code settings} (Orbit › Pings), {@code key-wait} and
     * {@code key-clash} (its key row's states), {@code opts reset|calm|large|cb|edge|nofeed} and {@code clear}; a scene
     * with {@code keep} leaves the open screen.
     */
    private static void pings(Minecraft mc, String scene) {
        String[] parts = scene.split("\\s+", 2);
        switch (parts[0]) {
            case "wheel" -> {
                NetworkMock.pings("demo");
                com.mentalfrostbyte.jello.network.ui.PingWheelScreen wheel = new com.mentalfrostbyte.jello.network.ui.PingWheelScreen(
                        com.mentalfrostbyte.jello.network.ping.PingAim.aim(mc, true, 512), null);
                wheel.demo(1);
                mc.gui.setScreen(wheel);
            }
            case "settings" -> {
                com.mentalfrostbyte.jello.network.ui.PingsPage.demoKey(null);
                mc.gui.setScreen(new OrbitHubScreen(OrbitHubScreen.Page.PINGS, null));
            }
            case "key-wait", "key-clash" -> {
                com.mentalfrostbyte.jello.network.ui.PingsPage.demoKey(parts[0].substring(4));
                mc.gui.setScreen(new OrbitHubScreen(OrbitHubScreen.Page.PINGS, null));
            }
            case "opts" -> {
                String what = parts.length > 1 ? parts[1] : "reset";
                switch (what) {
                    case "calm" -> com.mentalfrostbyte.jello.network.ping.PingOptions.setCalm(true);
                    case "large" -> com.mentalfrostbyte.jello.network.ping.PingOptions.setSize(
                            com.mentalfrostbyte.jello.network.ping.PingOptions.Size.LARGE);
                    case "cb" -> com.mentalfrostbyte.jello.network.ping.PingOptions.setColourBlind(true);
                    case "edge" -> com.mentalfrostbyte.jello.network.ping.PingOptions.setArrows(
                            com.mentalfrostbyte.jello.network.ping.PingOptions.Arrows.EDGE);
                    case "nofeed" -> com.mentalfrostbyte.jello.network.ping.PingOptions.setFeed(false);
                    default -> com.mentalfrostbyte.jello.network.ping.PingOptions.reset();
                }
            }
            case "clear" -> NetworkMock.scene("none");
            default -> {
                // "keep" leaves the open screen (the Atlas) as it is
                NetworkMock.pings(parts[0]);
                if (parts.length < 2 || !parts[1].equals("keep")) {
                    mc.gui.setScreen(null);
                }
            }
        }
    }

    private static void puppets(Minecraft mc) {
        NetworkClient client = NetworkClient.get();
        NetModels.Party party = client.party();
        if (party == null) {
            return;
        }

        float turn = 0.0F;
        double side = 1.8;
        for (NetModels.Member member : party.members()) {
            if (!client.isMe(member.uuid())) {
                NetworkMock.puppet(mc, new NetModels.UserRef(member.uuid(), member.name()), 3.5, side, turn);
                side = -side;
                turn = 180.0F;
            }
        }
    }

    private static void wearOutfit() {
        wear(CosmeticCategory.WINGS, "dragon");
        wear(CosmeticCategory.HATS, "top_hat");
    }

    private static void wear(CosmeticCategory category, String id) {
        Cosmetic cosmetic = Cosmetic.byId(category, id);
        if (cosmetic != null && !CosmeticStore.isEquipped(cosmetic)) {
            CosmeticStore.toggle(cosmetic);
        }
    }
}
