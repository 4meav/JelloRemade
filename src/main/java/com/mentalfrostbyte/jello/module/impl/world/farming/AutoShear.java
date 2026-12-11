package com.mentalfrostbyte.jello.module.impl.world.farming;

import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.animal.sheep.Sheep;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Shears every adult sheep with wool in reach, using shears from the hotbar or inventory (new Meteor-parity module).
 * With "Dye" set, a sheep of another colour is dyed first when that dye is in the inventory, so the wool comes off
 * (and regrows) in that colour.
 */
public class AutoShear extends Module {
    /** A sheep the server did not shear (or dye) is retried after this many ticks. */
    private static final int RETRY_TICKS = 20;

    private final NumberSetting<Float> range;
    private final NumberSetting<Float> delay;
    private final BooleanSetting rotate;
    private final BooleanSetting useInventory;
    private final ModeSetting dye;

    private final FarmUtil.SlotKeeper slots = new FarmUtil.SlotKeeper();
    private final Map<UUID, Long> tried = new HashMap<>();
    private int cooldown;

    public AutoShear() {
        super(ModuleCategory.WORLD, "AutoShear", "Shears sheep around you");
        this.registerSetting(this.range = new NumberSetting<>("Range", "Reach for shearing", 4.0F, 1.0F, 6.0F, 0.5F));
        this.registerSetting(this.delay = new NumberSetting<>("Delay", "Ticks between two sheep", 2.0F, 0.0F, 20.0F, 1.0F));
        this.registerSetting(this.rotate = new BooleanSetting("Rotate", "Faces the sheep server-side before shearing", true));
        this.registerSetting(this.useInventory = new BooleanSetting("Use inventory", "Takes shears and dye from the inventory, not just the hotbar", true));
        String[] colours = new String[DyeColor.values().length + 1];
        colours[0] = "Off";
        for (DyeColor colour : DyeColor.values()) {
            String name = colour.getName().replace('_', ' ');
            colours[colour.ordinal() + 1] = Character.toUpperCase(name.charAt(0)) + name.substring(1);
        }
        this.registerSetting(this.dye = new ModeSetting("Dye", "Dyes sheep this colour before shearing", 0, colours));
    }

    @Override
    public void onDisable() {
        this.slots.restore();
        this.tried.clear();
        this.cooldown = 0;
    }

    @EventTarget
    public void onMotion(EventMotion event) {
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (!event.isPre() || player == null || level == null || mc.gameMode == null || player.isSpectator()) {
            return;
        }
        if (this.cooldown > 0) {
            this.cooldown--;
            return;
        }

        long now = level.getGameTime();
        this.tried.values().removeIf(until -> until < now || until - now > RETRY_TICKS);

        boolean useInventory = this.useInventory.getCurrentValue();
        DyeColor colour = this.dyeColour();
        Item dyeItem = colour != null ? Items.DYE.pick(colour) : null;
        Predicate<ItemStack> dyePredicate = dyeItem != null ? stack -> stack.is(dyeItem) : null;
        Predicate<ItemStack> shears = stack -> stack.is(Items.SHEARS);
        boolean hasDye = dyePredicate != null && FarmUtil.has(dyePredicate, useInventory);
        if (!hasDye && !FarmUtil.has(shears, useInventory)) {
            this.slots.idle();
            return;
        }

        double range = this.range.getCurrentValue();
        Vec3 eye = player.getEyePosition();
        Sheep target = level.getEntitiesOfClass(Sheep.class, player.getBoundingBox().inflate(range + 1.0),
                        sheep -> sheep.readyForShearing() && !this.tried.containsKey(sheep.getUUID()) && FarmUtil.canReach(sheep, range))
                .stream()
                .min(Comparator.comparingDouble(sheep -> sheep.distanceToSqr(eye)))
                .orElse(null);
        if (target == null) {
            this.slots.idle();
            return;
        }

        boolean dyeFirst = hasDye && target.getColor() != colour;
        if (!FarmUtil.hold(dyeFirst ? dyePredicate : shears, useInventory, this.slots)) {
            this.slots.idle();
            return;
        }

        if (this.rotate.getCurrentValue()) {
            FarmUtil.aim(event, FarmUtil.closestPoint(target.getBoundingBox()));
        }
        event.attackPost(() -> {
            if (mc.player != null && mc.gameMode != null && target.isAlive()) {
                FarmUtil.interact(target);
                // Dyeing is retried sooner: the colour syncs at once, and shearing follows.
                this.tried.put(target.getUUID(), now + (dyeFirst ? 2 : RETRY_TICKS));
            }
        });
        this.cooldown = Math.round(this.delay.getCurrentValue());
    }

    private @Nullable DyeColor dyeColour() {
        int index = this.dye.getModeIndex();
        return index == 0 ? null : DyeColor.values()[index - 1];
    }
}
