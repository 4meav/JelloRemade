package com.mentalfrostbyte.jello.module.impl.player.b5qol;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.network.EventReceivePacket;
import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ButtonSetting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.world.entity.PositionMoveRotation;
import org.jspecify.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayList;
import java.util.List;

/**
 * Server Profiles (board 08): the Per server tab, where each server (and singleplayer, and any other server) gets the
 * profile that loads as you join, and module lists that turn off when you die, when the world changes or when the server
 * pulls you back. The join switch itself is the profile switcher's, from the profiles' server rules; this module turns
 * the listed modules off. In Jello Legit a profile still cannot turn on a module the server's rules lock.
 */
public class ServerProfiles extends Module {
    public final BooleanSetting tellMe;
    /** Opened on first use (the game folder is not known while modules are built). */
    private @Nullable OffLists lists;
    private @Nullable LocalPlayer lastPlayer;
    private boolean wasDead;
    private int ticksSinceReset;

    public ServerProfiles() {
        super(ModuleCategory.MISC, "ServerProfiles", "A profile per server that loads as you join, and modules that turn off when you die, the world changes or the server pulls you back");
        ButtonSetting open = new ButtonSetting("Per server", "Which profile loads on each server, and what turns off when", "Open",
                () -> ServerProfilesScreen.open(this));
        open.addObserver(setting -> {
            if (Boolean.TRUE.equals(setting.getCurrentValue())) {
                open.updateCurrentValue(false, false);
                ServerProfilesScreen.open(this);
            }
        });
        this.registerSetting(open);
        this.registerSetting(this.tellMe = new BooleanSetting("Tell me", "A notification when a module goes off", true));
    }

    OffLists lists() {
        if (this.lists == null) {
            this.lists = new OffLists(OffLists.defaultFile());
            this.lists.load();
        }
        return this.lists;
    }

    @Override
    public void onEnable() {
        this.lastPlayer = mc.player;
        this.wasDead = false;
        this.ticksSinceReset = 0;
    }

    @EventTarget
    public void onUpdate(EventUpdate event) {
        LocalPlayer player = mc.player;
        if (player == null) {
            return;
        }
        if (player != this.lastPlayer) {
            // a respawn makes a new player: its teleport is no pull-back
            this.lastPlayer = player;
            this.ticksSinceReset = 0;
        }
        this.ticksSinceReset++;
        boolean dead = player.isDeadOrDying();
        if (dead && !this.wasDead) {
            this.turnOff(OffLists.When.DEATH);
        }
        this.wasDead = dead;
    }

    @EventTarget
    public void onLoadWorld(EventLoadWorld event) {
        this.ticksSinceReset = 0;
        this.turnOff(OffLists.When.WORLD);
    }

    /** On the network thread: measured and acted on on the main thread, before the game moves the player. */
    @EventTarget
    public void onReceivePacket(EventReceivePacket event) {
        if (event.getPacket() instanceof ClientboundPlayerPositionPacket packet) {
            mc.execute(() -> {
                LocalPlayer player = mc.player;
                if (player == null || !this.isEnabled()) {
                    return;
                }
                PositionMoveRotation now = PositionMoveRotation.of(player);
                PositionMoveRotation to = PositionMoveRotation.calculateAbsolute(now, packet.change(), packet.relatives());
                if (OffLists.isPullBack(now.position().distanceTo(to.position()), this.ticksSinceReset)) {
                    this.turnOff(OffLists.When.PULL_BACK);
                }
            });
        }
    }

    private void turnOff(OffLists.When when) {
        if (Client.getInstance().moduleManager == null) {
            return;
        }
        List<String> off = new ArrayList<>();
        for (String name : this.lists().get(when)) {
            Module module = byName(name);
            if (module != null && module != this && module.isEnabled()) {
                module.setState(false);
                off.add(module.getName());
            }
        }
        if (!off.isEmpty() && this.tellMe.getCurrentValue() && Client.getInstance().notificationManager != null) {
            String why = switch (when) {
                case DEATH -> JelloText.t("serverprofiles.off.death", "You died");
                case WORLD -> JelloText.t("serverprofiles.off.world", "The world changed");
                case PULL_BACK -> JelloText.t("serverprofiles.off.pullBack", "The server pulled you back");
            };
            Client.getInstance().notificationManager.send(why, JelloText.t("serverprofiles.off.list", "Turned off {0}",
                    String.join(", ", off)));
        }
    }

    static @Nullable Module byName(String name) {
        if (Client.getInstance().moduleManager == null) {
            return null;
        }
        for (Module module : Client.getInstance().moduleManager.getModules()) {
            if (module.getName().equalsIgnoreCase(name)) {
                return module;
            }
        }
        return null;
    }
}
