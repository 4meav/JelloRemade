package com.mentalfrostbyte.jello.module.impl.player;

import com.mentalfrostbyte.jello.event.impl.game.network.EventReceivePacket;
import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.world.item.Items;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Delays the teleport of a chorus fruit. New module (module wave, player lane).
 * <p>From the tick you eat a chorus fruit until 2 seconds after, the server's teleport (a player-position packet) is
 * held instead of applied: you stay where you are on your screen, and the server, which waits for the client to
 * confirm a teleport, ignores your movement meanwhile and repeats the teleport every second (those are held too).
 * After "Delay", or at once when you sneak with "Sneak to accept", the newest held teleport is applied as vanilla
 * would (its confirmation goes out as usual). Turning the module off or changing world applies or drops it.
 */
public class ChorusControl extends Module {
    /** Ticks after eating chorus fruit during which a teleport counts as the chorus teleport. */
    private static final int ARM_TICKS = 40;

    private final NumberSetting<Float> delay;
    private final BooleanSetting sneakToAccept;

    /** Ticks left in which an incoming teleport is held; written on the main thread, read on Netty's. */
    private volatile int armedTicks;
    /** The newest held teleport (null: none held); set on Netty's thread, taken on the main thread. */
    private volatile ClientboundPlayerPositionPacket held;
    /** Ticks the teleport has been held. Main thread. */
    private int heldTicks;

    public ChorusControl() {
        super(ModuleCategory.PLAYER, "ChorusControl", "Delay chorus fruit teleports");
        this.registerSetting(this.delay = new NumberSetting<>("Delay", "Seconds before the teleport happens", 2.0F, 0.0F, 10.0F, 0.5F));
        this.registerSetting(this.sneakToAccept = new BooleanSetting("Sneak to accept", "Sneak to teleport now", true));
    }

    @Override
    public void onEnable() {
        this.armedTicks = 0;
        this.held = null;
        this.heldTicks = 0;
    }

    @Override
    public void onDisable() {
        this.accept();
        this.armedTicks = 0;
    }

    @EventTarget
    public void onLoadWorld(EventLoadWorld event) {
        this.held = null;
        this.armedTicks = 0;
    }

    /** Netty thread: hold teleports while armed (the first one arms the hold for the server's repeats too). */
    @EventTarget
    public void onReceive(EventReceivePacket event) {
        if (this.isEnabled() && event.getPacket() instanceof ClientboundPlayerPositionPacket teleport
                && (this.armedTicks > 0 || this.held != null)) {
            this.held = teleport;
            event.setCancelled(true);
        }
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        LocalPlayer player = mc.player;
        if (!this.isEnabled() || player == null) {
            return;
        }

        if (player.isUsingItem() && player.getUseItem().is(Items.CHORUS_FRUIT)) {
            this.armedTicks = ARM_TICKS;
        } else if (this.armedTicks > 0) {
            this.armedTicks--;
        }

        if (this.held == null) {
            this.heldTicks = 0;
            return;
        }
        this.heldTicks++;
        if (this.heldTicks >= this.delay.getCurrentValue() * 20.0F
                || this.sneakToAccept.getCurrentValue() && mc.options.keyShift.isDown()) {
            this.accept();
        }
    }

    /** Main thread: applies the newest held teleport, as vanilla would have on arrival. */
    private void accept() {
        ClientboundPlayerPositionPacket teleport = this.held;
        this.held = null;
        this.heldTicks = 0;
        this.armedTicks = 0;
        ClientPacketListener connection = mc.getConnection();
        if (teleport != null && connection != null && mc.player != null) {
            teleport.handle(connection);
        }
    }
}
