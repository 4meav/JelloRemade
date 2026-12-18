package com.mentalfrostbyte.jello.module.impl.gui.b5screens;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.ai.api.AiStatus;
import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.StartResult;
import com.mentalfrostbyte.jello.atlas.AtlasPartyFeed;
import com.mentalfrostbyte.jello.atlas.party.AtlasParty;
import com.mentalfrostbyte.jello.event.impl.game.action.EventKeyPress;
import com.mentalfrostbyte.jello.event.impl.game.action.EventMouseHover;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.features.BuiltInFeature;
import com.mentalfrostbyte.jello.gui.impl.jello.KeyManager;
import com.mentalfrostbyte.jello.gui.impl.jello.b5screens.PlayerMenuScreen;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.managers.FriendManager;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.misc.b5chat.ChatMutes;
import com.mentalfrostbyte.jello.module.impl.world.util.WorldActions;
import com.mentalfrostbyte.jello.module.settings.impl.KeybindSetting;
import com.mentalfrostbyte.jello.network.NetModels;
import com.mentalfrostbyte.jello.network.NetworkClient;
import com.mentalfrostbyte.jello.pathing.GotoHandle;
import com.mentalfrostbyte.jello.pathing.GotoOptions;
import com.mentalfrostbyte.jello.pathing.PathingService;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Toast;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Toasts;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Player Menu (beta 5, board 10): hold the menu key (comma by default) on a player for a ring of actions. Jello Legit
 * has only shortcuts for things you could do by hand (chat, Orbit, your own mute and friend lists); Jello adds Follow and
 * Track (through {@link PathingService}), "Follow this player" through Jello AI, and a ring on mobs: Name tag, Mount,
 * Leash.
 * <p>Press and release come from the client's own key events (press: {@link EventKeyPress}, release:
 * {@link EventMouseHover}), so the menu opens once the key has been held for {@link #HOLD_TICKS} ticks over the same
 * target; once it is open, the screen sees the release.
 */
public class PlayerMenu extends Module {
    /** 200 ms: a quick tap of the key does nothing. */
    static final int HOLD_TICKS = 4;
    private static final double RANGE = 64.0;

    private final KeybindSetting key;
    private @Nullable Entity pressed;
    private int heldTicks = -1;

    /** One action on the ring. {@code jello} ones are drawn grey with "· Jello", as on the board. */
    public record Action(String label, boolean jello, Runnable run) {
    }

    public PlayerMenu() {
        super(ModuleCategory.GUI, "PlayerMenu", "Hold comma on a player for a ring of actions");
        this.registerSetting(this.key = new KeybindSetting("Key", "Hold while looking at a player to open the menu", "key.keyboard.comma"));
    }

    public KeybindSetting key() {
        return this.key;
    }

    @Override
    public void onDisable() {
        this.pressed = null;
        this.heldTicks = -1;
    }

    @EventTarget
    public void onKeyPress(EventKeyPress event) {
        if (event.isPressed() || mc.gui.screen() != null || !this.matches(event.getKey())) {
            return;
        }
        Entity target = mc.crosshairPickEntity;
        if (opensOn(target)) {
            this.pressed = target;
            this.heldTicks = 0;
        }
    }

    /** The client's key-release event (its name is the 1.16 one). */
    @EventTarget
    public void onKeyRelease(EventMouseHover event) {
        if (this.matches(event.getMouseButton())) {
            this.pressed = null;
            this.heldTicks = -1;
        }
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        if (this.pressed == null) {
            return;
        }
        if (mc.gui.screen() != null || mc.crosshairPickEntity != this.pressed || !opensOn(this.pressed)) {
            this.pressed = null;
            this.heldTicks = -1;
            return;
        }
        if (++this.heldTicks >= HOLD_TICKS) {
            Entity target = this.pressed;
            this.pressed = null;
            this.heldTicks = -1;
            mc.gui.setScreen(new PlayerMenuScreen(this, target, actions(target)));
        }
    }

    private boolean matches(int code) {
        return this.key.isBound() && KeyManager.toGlfwKey(this.key.getCurrentValue()) == code;
    }

    /** Players other than you; in Jello, mobs too. */
    static boolean opensOn(@Nullable Entity target) {
        if (target == null || target == mc.player || target.isRemoved() || mc.player == null || mc.player.distanceTo(target) > RANGE) {
            return false;
        }
        return target instanceof Player player ? !player.isSpectator() : jello() && target instanceof Mob;
    }

    public static boolean stillThere(Entity target) {
        return !target.isRemoved() && mc.player != null && mc.player.distanceTo(target) <= RANGE;
    }

    private static boolean jello() {
        return Client.getInstance().clientMode == ClientMode.JELLO;
    }

    // ------------------------------------------------------------------------------------------------ actions

    /** The ring's actions for {@code target}, clockwise from the top. */
    static List<Action> actions(Entity target) {
        List<Action> actions = new ArrayList<>();
        String name = target.getName().getString();
        if (target instanceof Player player) {
            playerActions(actions, player, name);
        }
        if (jello()) {
            UUID id = target.getUUID();
            actions.add(new Action(JelloText.t("b5screens.menu.follow", "Follow"), true, () -> follow(id, name)));
            if (target instanceof Player) {
                boolean following = aiFollowing(name);
                actions.add(new Action(following ? JelloText.t("b5screens.menu.aiStop", "Stop following")
                        : JelloText.t("b5screens.menu.aiFollow", "Follow this player"), true, () -> aiFollow(name, following)));
            }
            actions.add(new Action(JelloText.t("b5screens.menu.track", "Track"), true, () -> track(target, name)));
            if (target instanceof Mob mob) {
                actions.add(new Action(JelloText.t("b5screens.menu.nameTag", "Name tag"), false, () -> useOn(mob, Items.NAME_TAG,
                        JelloText.t("b5screens.menu.noNameTag", "No name tag in your hotbar"))));
                actions.add(new Action(JelloText.t("b5screens.menu.mount", "Mount"), false, () -> useOn(mob, null, null)));
                actions.add(new Action(JelloText.t("b5screens.menu.leash", "Leash"), false, () -> useOn(mob, Items.LEAD,
                        JelloText.t("b5screens.menu.noLead", "No lead in your hotbar"))));
            }
        }
        return actions;
    }

    private static void playerActions(List<Action> actions, Player player, String name) {
        UUID id = player.getUUID();
        boolean orbit = BuiltInFeature.ORBIT.isEnabled();
        NetworkClient client = orbit ? NetworkClient.get() : null;
        NetModels.Friend orbitFriend = client != null ? client.friend(id) : null;
        if (orbitFriend != null && !inMyParty(client, id)) {
            actions.add(new Action(JelloText.t("b5screens.menu.invite", "Invite to party"), false, () -> client.invite(orbitFriend)));
        }
        actions.add(new Action(JelloText.t("b5screens.menu.message", "Message"), false,
                () -> mc.gui.setScreen(new ChatScreen("/msg " + name + " ", false))));
        if (orbit) {
            actions.add(new Action(JelloText.t("b5screens.menu.ping", "Ping here"), false, () -> ping(player)));
        }
        actions.add(new Action(JelloText.t("b5screens.menu.skin", "View skin"), false, () -> ConfirmLinkScreen.confirmLinkNow(null,
                URI.create("https://namemc.com/profile/" + URLEncoder.encode(name, StandardCharsets.UTF_8)))));
        boolean muted = ChatMutes.isMuted(name);
        actions.add(new Action(muted ? JelloText.t("b5screens.menu.unmute", "Unmute in chat") : JelloText.t("b5screens.menu.mute", "Mute in chat"),
                false, () -> say(ChatMutes.toggle(name)
                ? JelloText.t("b5screens.menu.muted", "{0} is muted in chat", name)
                : JelloText.t("b5screens.menu.unmuted", "{0} is no longer muted in chat", name))));
        actions.add(new Action(JelloText.t("b5screens.menu.copy", "Copy name"), false, () -> {
            mc.keyboardHandler.setClipboard(name);
            say(JelloText.t("b5screens.menu.copied", "Copied {0}", name));
        }));
        FriendManager friends = Client.getInstance().friendManager;
        if (friends != null && !friends.isNetworkFriend(name)) {
            boolean friend = friends.isFriend(name);
            actions.add(new Action(friend ? JelloText.t("b5screens.menu.unfriend", "Remove friend") : JelloText.t("b5screens.menu.friend", "Add friend"),
                    false, () -> {
                if (friend) {
                    friends.removeFriend(name);
                    say(JelloText.t("b5screens.menu.unfriended", "{0} is no longer your friend.", name));
                } else {
                    friends.addFriend(name);
                    say(JelloText.t("b5screens.menu.friended", "{0} is now your friend.", name));
                }
            }));
        }
    }

    static boolean inMyParty(NetworkClient client, UUID id) {
        NetModels.Party party = client.party();
        return party != null && party.members().stream().anyMatch(member -> member.uuid().equals(id));
    }

    private static void ping(Player player) {
        AtlasPartyFeed feed = AtlasParty.current();
        if (feed == null || !feed.connected()) {
            say(JelloText.t("b5screens.menu.noParty", "Join a party to ping"));
        } else if (feed.ping(player.blockPosition(), player.level().dimension()) == null) {
            say(JelloText.t("b5screens.menu.noPing", "Could not ping right now"));
        }
    }

    private static void follow(UUID id, String name) {
        PathingService pathing = PathingService.get();
        if (!pathing.follow(entity -> entity.getUUID().equals(id))) {
            String reason = pathing.unavailableReason();
            say(reason != null ? reason : JelloText.t("b5screens.menu.noFollow", "Could not follow {0}", name));
        }
    }

    /** Distance Jello AI keeps from the player it follows. */
    private static final int AI_FOLLOW_DISTANCE = 3;

    /** True while Jello AI is following {@code name}. */
    static boolean aiFollowing(String name) {
        AiStatus status = JelloAi.get().status();
        return status.phase() != AiStatus.Phase.IDLE && status.phase() != AiStatus.Phase.DONE
                && status.job() instanceof JobSpec.Follow follow && !follow.mob() && follow.target().equalsIgnoreCase(name);
    }

    /**
     * "Follow this player" through Jello AI. A refusal (while no engine is installed: "Jello AI is not running") or a
     * question about this server's rules shows as a toast.
     */
    private static void aiFollow(String name, boolean following) {
        JelloAi ai = JelloAi.get();
        if (following) {
            ai.stop();
            return;
        }
        StartResult result = ai.start(new JobSpec.Follow(name, false, AI_FOLLOW_DISTANCE, name));
        if (!result.accepted()) {
            String why = result.reason() != null ? result.reason()
                    : JelloText.t("b5screens.menu.aiAsk", "Jello AI needs your answer about this server first");
            Ui6Toasts.show(new Ui6Toast(JelloText.t("b5screens.menu.aiTitle", "Jello AI")).body(why).seconds(4.0F));
        }
    }

    /** Walks to where the target is now. */
    private static void track(Entity target, String name) {
        GotoHandle handle = PathingService.get().goTo(target.blockPosition(), target.level().dimension(), GotoOptions.defaults(name));
        if (!handle.accepted()) {
            String reason = handle.failureReason();
            say(reason != null ? reason : JelloText.t("b5screens.menu.noTrack", "Could not go to {0}", name));
        }
    }

    /** Right-clicks the mob with {@code item} from the hotbar, or with an empty hand (any hand when there is none). */
    private static void useOn(Mob mob, @Nullable Item item, @Nullable String missing) {
        LocalPlayer player = mc.player;
        if (player == null || mc.gameMode == null) {
            return;
        }
        Inventory inventory = player.getInventory();
        int slot = -1;
        for (int i = 0; i < Inventory.getSelectionSize() && slot < 0; i++) {
            if (item != null ? inventory.getItem(i).is(item) : inventory.getItem(i).isEmpty()) {
                slot = i;
            }
        }
        if (slot < 0 && item != null) {
            say(missing);
            return;
        }
        int previous = inventory.getSelectedSlot();
        if (slot >= 0) {
            inventory.setSelectedSlot(slot);
        }
        WorldActions.interact(player, mob);
        inventory.setSelectedSlot(previous);
    }

    private static void say(@Nullable String text) {
        if (text != null) {
            WorldActions.chat("PlayerMenu", text);
        }
    }
}
