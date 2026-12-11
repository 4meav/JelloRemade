package com.mentalfrostbyte.mixin.misc;

import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.DisconnectionDetails;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * AutoReconnect: the screen to return to (the server list) and the disconnect reason.
 */
@Mixin(DisconnectedScreen.class)
public interface DisconnectedScreenAccessor {
	@Accessor("parent")
	Screen sigmaMisc$getParent();

	@Accessor("details")
	DisconnectionDetails sigmaMisc$getDetails();
}
