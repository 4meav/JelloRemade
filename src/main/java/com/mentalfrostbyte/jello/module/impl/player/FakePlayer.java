package com.mentalfrostbyte.jello.module.impl.player;

import com.mentalfrostbyte.jello.event.impl.game.network.EventSendPacket;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.InputSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mojang.authlib.GameProfile;
import net.minecraft.network.protocol.game.ServerboundAttackPacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.world.entity.Entity;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.UUID;

/**
 * A client-side copy of you to test combat modules on. New module (no upstream).
 * <p>It stands where you were when you turned the module on. Your hits on it are never sent to the server; it takes
 * the damage vanilla's attack code computes for them, less its armor, and shows it ({@link FakePlayerEntity}). After
 * the death animation it is back at full health, or gone with Respawn off. Leaving the world turns the module off.
 */
public class FakePlayer extends Module {
    /** Its entity id: negative, so no server entity has it (Blink's copy is -1). */
    public static final int ENTITY_ID = -2;

    private FakePlayerEntity fake;

    public FakePlayer() {
        super(ModuleCategory.PLAYER, "FakePlayer", "Spawns a client-side copy of you that takes damage");
        this.registerSetting(new InputSetting("Name", "Its name", "FakePlayer"));
        this.registerSetting(new NumberSetting<>("Health", "Its max health (20 = 10 hearts)", 20.0F, 1.0F, 100.0F, 1.0F));
        this.registerSetting(new BooleanSetting("Copy Equipment", "Wear and hold what you do (its armor counts)", true));
        this.registerSetting(new BooleanSetting("Respawn", "Back to full health after dying, else it disappears", true));
    }

    /** The FakePlayer entity, or null. */
    public @org.jetbrains.annotations.Nullable FakePlayerEntity getFake() {
        return this.fake;
    }

    @Override
    public void onEnable() {
        if (mc.player == null || mc.level == null) {
            this.setEnabled(false);
            return;
        }
        String name = this.getStringSettingValueByName("Name").trim();
        FakePlayerEntity entity = new FakePlayerEntity(mc.level, new GameProfile(UUID.randomUUID(), name.isEmpty() ? "FakePlayer" : name,
                mc.player.getGameProfile().properties()));
        entity.setId(ENTITY_ID);
        entity.copyFrom(mc.player, this.getBooleanValueFromSettingName("Copy Equipment"));
        entity.setMaxHealthAndHeal(this.getNumberValueBySettingName("Health"));
        mc.level.addEntity(entity);
        this.fake = entity;
    }

    @Override
    public void onDisable() {
        if (this.fake != null && mc.level != null && this.fake.level() == mc.level) {
            mc.level.removeEntity(ENTITY_ID, Entity.RemovalReason.DISCARDED);
        }
        this.fake = null;
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        if (!this.isEnabled() || this.fake == null) {
            return;
        }
        if (this.fake.isRemoved() || this.fake.level() != mc.level) {
            this.fake = null;
            this.setEnabled(false);
        } else if (this.fake.deathTime >= 20) {
            if (this.getBooleanValueFromSettingName("Respawn")) {
                this.fake.respawn();
            } else {
                this.setEnabled(false);
            }
        }
    }

    /** The server doesn't know the copy: attacks on and uses of it stay client-side. */
    @EventTarget
    public void onSendPacket(EventSendPacket event) {
        if (this.isEnabled() && (event.getPacket() instanceof ServerboundAttackPacket attack && attack.entityId() == ENTITY_ID
                || event.getPacket() instanceof ServerboundInteractPacket interact && interact.entityId() == ENTITY_ID)) {
            event.setCancelled(true);
        }
    }
}
