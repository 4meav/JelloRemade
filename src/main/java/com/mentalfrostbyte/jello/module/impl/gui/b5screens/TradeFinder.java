package com.mentalfrostbyte.jello.module.impl.gui.b5screens;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.network.EventReceivePacket;
import com.mentalfrostbyte.jello.gui.impl.jello.b5screens.TradeFinderPanel;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import team.sdhq.eventBus.annotations.EventTarget;
import net.minecraft.network.protocol.game.ClientboundMerchantOffersPacket;

/**
 * Trade Finder (beta 5, board 06): remembers the trades of every villager whose trade screen you open, and beside the
 * trade screen searches them, ranks them by price or distance, and shows a villager on Atlas. It never clicks a trade.
 * <p>What is remembered and when is {@link TradeMemory}; the panel is {@link TradeFinderPanel}.
 */
public class TradeFinder extends Module {
    public TradeFinder() {
        super(ModuleCategory.GUI, "TradeFinder", "Remembers villagers' trades and finds them from the trade screen");
        TradeMemory.install();
        TradeFinderPanel.install();
    }

    /** True while the Trade Finder of the mode in use is on (a server lock keeps it off). */
    public static boolean active() {
        Client client = Client.getInstance();
        TradeFinder module = client != null ? client.getModule(TradeFinder.class) : null;
        return module != null && module.isEnabled();
    }

    @EventTarget
    public void onPacket(EventReceivePacket event) {
        // Netty thread: recorded on the game thread, after the game has applied the offers itself.
        if (event.getPacket() instanceof ClientboundMerchantOffersPacket offers) {
            mc.execute(() -> TradeMemory.record(offers));
        }
    }
}
