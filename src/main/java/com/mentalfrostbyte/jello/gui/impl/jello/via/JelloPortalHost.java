package com.mentalfrostbyte.jello.gui.impl.jello.via;

import org.jspecify.annotations.Nullable;

/** Implemented by the multiplayer screen ({@code mixin.via.JoinMultiplayerScreenMixin}). */
public interface JelloPortalHost {
    /** The screen's Jello Portal, or null when it is hidden (Classic mode, or no ViaFabricPlus). */
    @Nullable JelloPortal sigmaVia$getPortal();
}
