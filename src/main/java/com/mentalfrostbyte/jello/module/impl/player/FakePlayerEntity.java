package com.mentalfrostbyte.jello.module.impl.player;

import com.mojang.authlib.GameProfile;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * FakePlayer's client-only copy of you: your skin, cape and (optionally) equipment, standing still. It takes the
 * damage vanilla's attack code computes for your hits (see {@code PlayerFakePlayerAttackMixin}), less its armor, with
 * vanilla's hurt cooldown, and shows it: the red flash, hurt and death sounds and the death animation.
 */
public class FakePlayerEntity extends RemotePlayer {
    /** Hurt cooldown (vanilla's invulnerableTime): 20 after a hit; above 10 only damage beyond the last hit counts. */
    private int cooldown;

    public FakePlayerEntity(ClientLevel level, GameProfile profile) {
        super(level, profile);
    }

    /** Copies the position, rotation and, if {@code equipment}, the worn and held items of {@code player}. */
    public void copyFrom(LocalPlayer player, boolean equipment) {
        this.snapTo(player.getX(), player.getY(), player.getZ(), player.getYRot(), player.getXRot());
        this.setYHeadRot(player.getYHeadRot());
        this.yBodyRot = player.yBodyRot;
        if (equipment) {
            for (EquipmentSlot slot : EquipmentSlot.VALUES) {
                ItemStack stack = player.getItemBySlot(slot).copy();
                this.setItemSlot(slot, stack);
                // Equipment attributes (armor, toughness) are only applied server-side; do it here for the armor math.
                stack.forEachModifier(slot, (attribute, modifier) -> {
                    AttributeInstance instance = this.getAttributes().getInstance(attribute);
                    if (instance != null) {
                        instance.addOrUpdateTransientModifier(modifier);
                    }
                });
            }
        }
    }

    public void setMaxHealthAndHeal(float maxHealth) {
        AttributeInstance attribute = this.getAttribute(Attributes.MAX_HEALTH);
        if (attribute != null) {
            attribute.setBaseValue(maxHealth);
        }
        this.setHealth(this.getMaxHealth());
    }

    /**
     * A melee hit by {@code attacker} for {@code clientDamage}, what vanilla's attack code computed client-side. That
     * misses the weapon: the client never applies held-item attribute modifiers (the server does), so the damage is
     * scaled by real/client attack damage. Enchantment bonuses (Sharpness...) are server-only and not counted.
     * True if it did damage.
     */
    public boolean hurtBy(Player attacker, DamageSource source, float clientDamage) {
        float clientBase = (float) attacker.getAttributeValue(Attributes.ATTACK_DAMAGE);
        float damage = clientBase > 0.0F ? clientDamage * weaponAttackDamage(attacker) / clientBase : clientDamage;
        if (this.isDeadOrDying() || damage <= 0.0F) {
            return false;
        }

        float dealt = damage;
        if (this.cooldown > 10) {
            if (damage <= this.lastHurt) {
                return false;
            }
            dealt = damage - this.lastHurt;
        } else {
            this.cooldown = 20;
            this.handleDamageEvent(source); // red flash, hurt sound
        }
        this.lastHurt = damage;

        this.setHealth(Math.max(0.0F, this.getHealth() - this.getDamageAfterArmorAbsorb(source, dealt)));
        if (this.isDeadOrDying()) {
            this.handleEntityEvent((byte) 3); // death sound
        }
        return true;
    }

    /** The attacker's attack damage with the held weapon's modifiers, as the server computes it. */
    private static float weaponAttackDamage(Player attacker) {
        AttributeInstance base = attacker.getAttribute(Attributes.ATTACK_DAMAGE);
        if (base == null) {
            return 1.0F;
        }
        AttributeInstance withWeapon = new AttributeInstance(Attributes.ATTACK_DAMAGE, instance -> {
        });
        withWeapon.replaceFrom(base);
        attacker.getMainHandItem().forEachModifier(EquipmentSlot.MAINHAND, (attribute, modifier) -> {
            if (attribute.equals(Attributes.ATTACK_DAMAGE)) {
                withWeapon.addOrUpdateTransientModifier(modifier);
            }
        });
        return (float) withWeapon.getValue();
    }

    /** Back to full health after the death animation. */
    public void respawn() {
        this.deathTime = 0;
        this.hurtTime = 0;
        this.cooldown = 0;
        this.setHealth(this.getMaxHealth());
    }

    @Override
    public void tick() {
        super.tick();
        if (this.cooldown > 0) {
            this.cooldown--;
        }
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    /** Your own skin and cape. */
    @Override
    protected @Nullable PlayerInfo getPlayerInfo() {
        Minecraft mc = Minecraft.getInstance();
        return mc.getConnection() == null || mc.player == null ? null : mc.getConnection().getPlayerInfo(mc.player.getUUID());
    }
}
