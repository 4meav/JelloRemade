package com.mentalfrostbyte.jello.module.impl.gui.b5hud;

import net.minecraft.SharedConstants;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The pure parts of the beta 5 HUD trio: charge fractions, caption kinds and sides, flight readings. */
class B5HudLogicTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void bowIsReadyAtFullDraw() {
        assertFalse(ChargeMeter.bow(5).ready());
        assertTrue(ChargeMeter.bow(20).ready());
        assertEquals(1.0F, ChargeMeter.bow(40).fraction());
        assertEquals("ready", ChargeMeter.label(ChargeMeter.bow(20)));
        assertEquals("50%", ChargeMeter.label(new ChargeMeter.Charge(0.5F, false)));
    }

    @Test
    void crossbowTridentAndSpear() {
        assertEquals(0.5F, ChargeMeter.crossbow(12, 24).fraction());
        assertTrue(ChargeMeter.crossbow(25, 25).ready());
        assertFalse(ChargeMeter.trident(9).ready());
        assertTrue(ChargeMeter.trident(10).ready());
        // a spear charges for its delay, hits until its damage window ends, then is spent
        assertFalse(ChargeMeter.spear(5, 10, 40).ready());
        assertTrue(ChargeMeter.spear(12, 10, 40).ready());
        assertNull(ChargeMeter.spear(40, 10, 40));
    }

    @Test
    void captionKinds() {
        assertEquals(Captions.Kind.COMBAT, Captions.kindOf(SoundSource.NEUTRAL, Identifier.withDefaultNamespace("entity.arrow.shoot")));
        assertEquals(Captions.Kind.COMBAT, Captions.kindOf(SoundSource.HOSTILE, Identifier.withDefaultNamespace("entity.zombie.ambient")));
        assertEquals(Captions.Kind.PLAYERS, Captions.kindOf(SoundSource.PLAYERS, Identifier.withDefaultNamespace("entity.player.burp")));
        assertEquals(Captions.Kind.BLOCKS, Captions.kindOf(SoundSource.BLOCKS, Identifier.withDefaultNamespace("block.chest.open")));
        assertEquals(Captions.Kind.AMBIENT, Captions.kindOf(SoundSource.WEATHER, Identifier.withDefaultNamespace("weather.rain")));
        assertEquals(Captions.Kind.MOBS, Captions.kindOf(SoundSource.NEUTRAL, Identifier.withDefaultNamespace("entity.cow.ambient")));
        assertEquals(Captions.Kind.OTHER, Captions.kindOf(SoundSource.RECORDS, null));
    }

    @Test
    void captionSidesFollowVanilla() {
        Vec3 forward = new Vec3(0, 0, 1);
        Vec3 right = new Vec3(-1, 0, 0);
        assertEquals(Captions.Side.NONE, Captions.sideOf(new Vec3(0, 0, 1), forward, right));
        assertEquals(Captions.Side.RIGHT, Captions.sideOf(new Vec3(-1, 0, 0), forward, right));
        assertEquals(Captions.Side.LEFT, Captions.sideOf(new Vec3(1, 0, 0), forward, right));
        assertEquals(Captions.Side.LEFT, Captions.sideOf(new Vec3(0.6, 0, -0.8), forward, right));
    }

    @Test
    void captionRingPointsInEightDirections() {
        Vec3 forward = new Vec3(0, 0, 1);
        Vec3 right = new Vec3(-1, 0, 0);
        assertEquals(0, Captions.directionOf(new Vec3(0, 0, 5), forward, right));
        assertEquals(90, Captions.directionOf(new Vec3(-3, 0, 0), forward, right));
        assertEquals(180, Captions.directionOf(new Vec3(0, 2, -4), forward, right));
        assertEquals(270, Captions.directionOf(new Vec3(7, 0, 0), forward, right));
        assertEquals(45, Captions.directionOf(new Vec3(-1, 0, 1), forward, right));
        assertEquals(225, Captions.directionOf(new Vec3(1, 0, -1), forward, right));
        assertEquals(0, Captions.directionOf(new Vec3(0, 6, 0), forward, right));
    }

    @Test
    void captionsFadeOverTheirTime() {
        assertEquals(1.0F, Captions.brightness(0, false, 1.0));
        assertEquals(0.3F, Captions.brightness(3000, false, 1.0), 1.0E-4);
        assertEquals(1.0F, Captions.brightness(400, true, 1.0));
    }

    @Test
    void flightReadings() {
        assertEquals(10.0, FlightHud.glideRatio(30.0, -3.0), 1.0E-9);
        assertTrue(Double.isNaN(FlightHud.glideRatio(30.0, 2.0)));
        assertEquals(14, FlightHud.secondsToGround(63, -4.5));
        assertEquals(-1, FlightHud.secondsToGround(-1, -4.5));
        assertEquals(-1, FlightHud.secondsToGround(63, 1.0));
        // the board: looking 8 degrees down puts the horizon 64 px above the crosshair
        assertEquals(165.0F - 64.0F, FlightHud.ladderY(165.0F, -8.0F, 0.0F));
        assertEquals(165.0F - 144.0F, FlightHud.ladderY(165.0F, -8.0F, 10.0F));
    }
}
