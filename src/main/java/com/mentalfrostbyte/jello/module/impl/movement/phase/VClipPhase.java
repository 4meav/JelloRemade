package com.mentalfrostbyte.jello.module.impl.movement.phase;

import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.network.protocol.game.ServerboundClientTickEndPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Port of upstream {@code phase/VClipPhase}: sneaking moves the player "Blocks to clip" up or down, at most every
 * 500 ms. Upstream fed the client a fake server teleport (which also answered it with a made-up teleport id); here
 * the client moves and sends the new position directly, which is what that teleport amounted to.
 */
@InDevelopment
public class VClipPhase extends Module {
    private final NumberSetting<Double> blocksToClip;
    private long lastClipTime;

    public VClipPhase() {
        super(ModuleCategory.MOVEMENT, "VClip", "Vclip phase (click shift)");
        this.registerSetting(this.blocksToClip = new NumberSetting<>("Blocks to clip", "yes", -4, -1e2f, 1e2f, 0.02f));
    }

    @EventTarget
    public void onMotion(EventMotion event) {
        long now = System.currentTimeMillis();
        if (!event.isPre() || !mc.options.keyShift.isDown() || now - this.lastClipTime < 500L) {
            return;
        }

        this.lastClipTime = now;
        double y = mc.player.getY() + this.blocksToClip.currentValue.doubleValue();
        mc.player.setPos(mc.player.getX(), y, mc.player.getZ());
        mc.getConnection().send(new ServerboundMovePlayerPacket.PosRot(mc.player.getX(), y, mc.player.getZ(), mc.player.getYRot(),
                mc.player.getXRot(), false, false));
        // 26.x servers take one position per tick and kick on a second: each extra position ends its own tick.
        mc.getConnection().send(ServerboundClientTickEndPacket.INSTANCE);
        event.setY(y);
    }
}
