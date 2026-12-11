package com.mentalfrostbyte.jello.module.impl.combat;

import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Raises the client's entity and block interaction range to at least "Range" blocks (also known as Reach).
 * <p>
 * 26.x: reach is the {@code entity_interaction_range} / {@code block_interaction_range} attributes, so a transient
 * modifier on the local player makes vanilla's own crosshair pick, attack and use reach that far. Upstream re-ran
 * the raytrace on each click. Never lowers a range (creative's +2 and server modifiers stay). Servers still check
 * range on their side.
 */
// Ported; remove once lane A's event hooks and lane D's facade bodies are in and it is verified in game.
@InDevelopment
public class InteractRange extends Module {
    private static final Identifier MODIFIER_ID = Identifier.fromNamespaceAndPath("sigma", "interact_range");

    public InteractRange() {
        super(ModuleCategory.COMBAT, "InteractRange", "Allows you to interact farer away");
        this.registerSetting(new NumberSetting<>("Range", "Range value", 4.0F, 3.0F, 8.0F, 0.01F));
    }

    @Override
    public void onDisable() {
        LocalPlayer player = mc.player;
        if (player != null) {
            removeModifier(player, Attributes.ENTITY_INTERACTION_RANGE);
            removeModifier(player, Attributes.BLOCK_INTERACTION_RANGE);
        }
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        LocalPlayer player = mc.player;
        if (player == null) {
            return;
        }
        float range = this.getNumberValueBySettingName("Range");
        apply(player, Attributes.ENTITY_INTERACTION_RANGE, range);
        apply(player, Attributes.BLOCK_INTERACTION_RANGE, range);
    }

    private static void apply(LocalPlayer player, Holder<Attribute> attribute, double range) {
        AttributeInstance instance = player.getAttribute(attribute);
        if (instance == null) {
            return;
        }
        AttributeModifier current = instance.getModifier(MODIFIER_ID);
        double withoutOurs = instance.getValue() - (current != null ? current.amount() : 0.0);
        double extra = Math.max(0.0, range - withoutOurs);
        if (current == null || current.amount() != extra) {
            instance.addOrUpdateTransientModifier(new AttributeModifier(MODIFIER_ID, extra, AttributeModifier.Operation.ADD_VALUE));
        }
    }

    private static void removeModifier(LocalPlayer player, Holder<Attribute> attribute) {
        AttributeInstance instance = player.getAttribute(attribute);
        if (instance != null) {
            instance.removeModifier(MODIFIER_ID);
        }
    }
}
