package com.mentalfrostbyte.jello.module.impl.misc.protect;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mentalfrostbyte.jello.event.impl.game.network.EventReceivePacket;
import com.mentalfrostbyte.jello.event.impl.game.network.EventSendPacket;
import net.minecraft.SharedConstants;
import net.minecraft.network.protocol.game.ClientboundSetExperiencePacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The protect modules' block lists follow a config load (CR-C2-2), with no re-check of their own. */
class ProtectSettingsLoadTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static JsonObject json(String text) {
        return JsonParser.parseString(text).getAsJsonObject();
    }

    @Test
    void soundBlockerFollowsLoad() {
        SoundBlocker blocker = new SoundBlocker();
        Identifier explode = Identifier.parse("minecraft:entity.generic.explode");
        Identifier rain = Identifier.parse("minecraft:weather.rain");
        Identifier noteBass = Identifier.parse("minecraft:block.note_block.bass");
        assertFalse(blocker.blocks(explode));

        blocker.initialize(json("""
                {"name": "SoundBlocker", "enabled": false, "options": [
                  {"name": "Sounds", "value": ["minecraft:entity.generic.explode"]},
                  {"name": "Weather", "value": true},
                  {"name": "Other sounds", "value": ["block.note_block.b*"]}]}
                """));
        assertTrue(blocker.blocks(explode));
        assertTrue(blocker.blocks(rain));
        assertTrue(blocker.blocks(noteBass));
        assertFalse(blocker.blocks(Identifier.parse("minecraft:ui.button.click")));

        blocker.initialize(json("""
                {"name": "SoundBlocker", "enabled": false, "options": [{"name": "Sounds", "value": []}, {"name": "Weather", "value": false}, {"name": "Other sounds", "value": []}]}
                """));
        assertFalse(blocker.blocks(explode));
        assertFalse(blocker.blocks(rain));
        assertFalse(blocker.blocks(noteBass));
    }

    @Test
    void packetCancellerFollowsLoad() {
        PacketCanceller canceller = new PacketCanceller();
        canceller.initialize(json("""
                {"name": "PacketCanceller", "enabled": false, "options": [
                  {"name": "Packets", "value": ["minecraft:in/set_experience", "minecraft:out/set_carried_item"]},
                  {"name": "Notify", "value": false}]}
                """));

        EventReceivePacket xp = new EventReceivePacket(new ClientboundSetExperiencePacket(0.5F, 30, 1000));
        canceller.onReceive(xp);
        assertTrue(xp.cancelled);
        EventSendPacket slot = new EventSendPacket(new ServerboundSetCarriedItemPacket(4));
        canceller.onSend(slot);
        assertTrue(slot.cancelled);

        canceller.initialize(json("""
                {"name": "PacketCanceller", "enabled": false, "options": [{"name": "Packets", "value": []}]}
                """));
        EventReceivePacket again = new EventReceivePacket(new ClientboundSetExperiencePacket(0.5F, 30, 1000));
        canceller.onReceive(again);
        assertFalse(again.cancelled);
    }
}
