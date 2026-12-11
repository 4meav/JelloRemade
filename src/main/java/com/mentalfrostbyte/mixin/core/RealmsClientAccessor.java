package com.mentalfrostbyte.mixin.core;

import com.mojang.realmsclient.client.RealmsClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Drops the cached Realms client, which holds the old session, for {@code SessionAccess.swap} (C11). */
@Mixin(RealmsClient.class)
public interface RealmsClientAccessor {

    @Accessor("realmsClientInstance")
    static void sigma$setInstance(RealmsClient instance) {
        throw new AssertionError();
    }
}
