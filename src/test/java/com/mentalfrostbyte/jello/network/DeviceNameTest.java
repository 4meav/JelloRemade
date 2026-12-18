package com.mentalfrostbyte.jello.network;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DeviceNameTest {
    @Test
    void windowsNameComesFirst() {
        assertEquals("DESKTOP-42", NetworkIdentity.pickDeviceName("DESKTOP-42", "other", () -> "system"));
    }

    @Test
    void macAndLinuxFallBackToTheSystemName() {
        // a game started from the Dock or a menu has neither variable
        assertEquals("Nova's MacBook Air", NetworkIdentity.pickDeviceName(null, null, () -> "Nova's MacBook Air"));
        assertEquals("nova-laptop", NetworkIdentity.pickDeviceName(" ", "", () -> "nova-laptop.local\n"));
        assertEquals("box", NetworkIdentity.pickDeviceName(null, "box", () -> "ignored"));
    }

    @Test
    void nothingUsableIsThisPc() {
        assertEquals("This PC", NetworkIdentity.pickDeviceName(null, null, () -> null));
        assertEquals("This PC", NetworkIdentity.pickDeviceName(null, null, () -> "localhost"));
        assertEquals(64, NetworkIdentity.pickDeviceName("x".repeat(100), null, () -> null).length());
    }
}
