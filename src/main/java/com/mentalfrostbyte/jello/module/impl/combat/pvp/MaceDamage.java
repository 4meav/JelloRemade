package com.mentalfrostbyte.jello.module.impl.combat.pvp;

import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import com.mentalfrostbyte.compat.MthCompat;

/**
 * What a mace smash does to a target, by the game's own formulas: a full-strength critical hit with the smash bonus for
 * the fall, Density or Breach, the target's armour and Protection. Only what the client is told goes in, so Resistance
 * and whatever a server does on its own are not counted.
 */
final class MaceDamage {
    /** A player's attack damage with empty hands. */
    private static final double BARE_HANDS = 1.0;
    private static final double SEARCH_LIMIT = 512.0;
    private static final EquipmentSlot[] ARMOUR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    private final float attack;
    private final boolean critical;
    private final int density;
    private final int breach;
    private final float extra;
    private final double armour;
    private final double toughness;
    private final int protection;

    private MaceDamage(float attack, boolean critical, int density, int breach, float extra, double armour, double toughness,
                       int protection) {
        this.attack = attack;
        this.critical = critical;
        this.density = density;
        this.breach = breach;
        this.extra = extra;
        this.armour = armour;
        this.toughness = toughness;
        this.protection = protection;
    }

    static MaceDamage of(Player player, ItemStack mace, LivingEntity target, boolean countArmour, boolean countEnchants,
                         boolean countProtection) {
        double attack = BARE_HANDS;
        ItemAttributeModifiers modifiers = mace.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY);
        for (ItemAttributeModifiers.Entry entry : modifiers.modifiers()) {
            if (entry.attribute().equals(Attributes.ATTACK_DAMAGE) && entry.slot().test(EquipmentSlot.MAINHAND)
                    && entry.modifier().operation() == AttributeModifier.Operation.ADD_VALUE) {
                attack += entry.modifier().amount();
            }
        }
        attack += effect(player.getEffect(MobEffects.STRENGTH), 3.0);
        attack -= effect(player.getEffect(MobEffects.WEAKNESS), 4.0);

        boolean critical = !player.onClimbable() && !player.isInWater() && !player.hasEffect(MobEffects.BLINDNESS)
                && !player.isPassenger() && !player.isSprinting();

        float extra = 0.0F;
        if (target.getType().builtInRegistryHolder().is(EntityTypeTags.SENSITIVE_TO_SMITE)) {
            extra += 2.5F * level(mace, Enchantments.SMITE);
        }
        if (target.getType().builtInRegistryHolder().is(EntityTypeTags.SENSITIVE_TO_BANE_OF_ARTHROPODS)) {
            extra += 2.5F * level(mace, Enchantments.BANE_OF_ARTHROPODS);
        }

        int protection = 0;
        if (countProtection) {
            for (EquipmentSlot slot : ARMOUR) {
                protection += level(target.getItemBySlot(slot), Enchantments.PROTECTION);
            }
        }
        return new MaceDamage((float) Math.max(0.0, attack), critical,
                countEnchants ? level(mace, Enchantments.DENSITY) : 0, countEnchants ? level(mace, Enchantments.BREACH) : 0, extra,
                countArmour ? target.getArmorValue() : 0.0, countArmour ? target.getAttributeValue(Attributes.ARMOR_TOUGHNESS) : 0.0,
                Math.min(20, protection));
    }

    private static double effect(MobEffectInstance effect, double perLevel) {
        return effect == null ? 0.0 : perLevel * (effect.getAmplifier() + 1);
    }

    static int level(ItemStack stack, ResourceKey<Enchantment> key) {
        for (var entry : stack.getEnchantments().entrySet()) {
            Holder<Enchantment> enchantment = entry.getKey();
            if (enchantment.is(key)) {
                return entry.getIntValue();
            }
        }
        return 0;
    }

    /** The damage of a smash after falling {@code fall} blocks. */
    float after(double fall) {
        double smash = fall <= 3.0 ? 4.0 * fall : fall <= 8.0 ? 12.0 + 2.0 * (fall - 3.0) : 22.0 + fall - 8.0;
        float damage = this.attack + (float) (smash + 0.5 * this.density * fall);
        if (this.critical) {
            damage *= 1.5F;
        }
        damage += this.extra;
        if (this.armour > 0.0) {
            float armour = (float) this.armour;
            float worn = MthCompat.clamp(armour - damage / (2.0F + (float) this.toughness / 4.0F), armour * 0.2F, 20.0F);
            damage *= 1.0F - MthCompat.clamp(worn / 25.0F - 0.15F * this.breach, 0.0F, 1.0F);
        }
        return damage * (1.0F - this.protection / 25.0F);
    }

    /** The shortest fall whose smash does {@code health} damage, or a negative number when no fall does. */
    double killsFrom(float health) {
        double low = 1.5;
        double high = SEARCH_LIMIT;
        if (this.after(high) < health) {
            return -1.0;
        }
        for (int i = 0; i < 40; i++) {
            double middle = (low + high) / 2.0;
            if (this.after(middle) >= health) {
                high = middle;
            } else {
                low = middle;
            }
        }
        return high;
    }
}
