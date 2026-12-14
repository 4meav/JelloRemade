package com.mentalfrostbyte.mixin.menus;

import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.world.entity.player.PlayerSkin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.function.Supplier;

/** The Skins screen ({@code SkinServices.applyLocally}): after Wear, the local player's tab-list entry draws the new skin. */
@Mixin(PlayerInfo.class)
public interface PlayerInfoAccessor {
    @Accessor("skinLookup")
    void sigma$setSkinLookup(Supplier<PlayerSkin> skinLookup);
}
