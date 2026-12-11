package com.mentalfrostbyte.jello.module.impl.world.farming;

import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.EntityTypeListSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Feeds adult animals in pairs so they breed (new Meteor-parity module).
 * <ul>
 *   <li>The food is whatever the animal itself accepts ({@code Animal.isFood}), taken from the hotbar or inventory.</li>
 *   <li>Babies are skipped ({@code isBaby} is synced). Love mode and the breeding cooldown are server-only state, so
 *   AutoBreed remembers every animal it fed and leaves it alone for the vanilla 5-minute cooldown.</li>
 *   <li>Animals are fed two of a kind at a time: a fed animal waiting for its partner is paired first, and a new pair
 *   starts only with two eligible adults and food for both.</li>
 * </ul>
 */
public class AutoBreed extends Module {
    /** Vanilla: parents cannot breed again for 6000 ticks; an unpaired animal leaves love mode after 600. */
    private static final int BREED_COOLDOWN_TICKS = 6000;
    private static final int LOVE_TICKS = 600;

    private final NumberSetting<Float> range;
    private final NumberSetting<Float> delay;
    private final EntityTypeListSetting animals;
    private final BooleanSetting rotate;
    private final BooleanSetting useInventory;

    private final FarmUtil.SlotKeeper slots = new FarmUtil.SlotKeeper();
    private final Map<UUID, Fed> fed = new LinkedHashMap<>();
    private int cooldown;

    private record Fed(EntityType<?> type, long tick) {
    }

    public AutoBreed() {
        super(ModuleCategory.WORLD, "AutoBreed", "Feeds animals in pairs so they breed");
        this.registerSetting(this.range = new NumberSetting<>("Range", "Reach for feeding", 4.0F, 1.0F, 6.0F, 0.5F));
        this.registerSetting(this.delay = new NumberSetting<>("Delay", "Ticks between two feeds", 4.0F, 0.0F, 20.0F, 1.0F));
        this.registerSetting(this.animals = new EntityTypeListSetting("Animals", "Animals to breed",
                EntityTypes.COW, EntityTypes.MOOSHROOM, EntityTypes.SHEEP, EntityTypes.PIG, EntityTypes.CHICKEN, EntityTypes.RABBIT,
                EntityTypes.GOAT));
        this.registerSetting(this.rotate = new BooleanSetting("Rotate", "Faces the animal server-side before feeding", true));
        this.registerSetting(this.useInventory = new BooleanSetting("Use inventory", "Takes food from the inventory, not just the hotbar", true));
    }

    @Override
    public void onDisable() {
        this.slots.restore();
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
        this.fed.values().removeIf(entry -> now - entry.tick() > BREED_COOLDOWN_TICKS || now < entry.tick());

        Animal target = this.pickTarget(player, level, now);
        if (target == null || !FarmUtil.hold(target::isFood, this.useInventory.getCurrentValue(), this.slots)) {
            this.slots.idle();
            return;
        }

        if (this.rotate.getCurrentValue()) {
            FarmUtil.aim(event, FarmUtil.closestPoint(target.getBoundingBox()));
        }
        event.attackPost(() -> {
            if (mc.player != null && mc.gameMode != null && target.isAlive() && target.isFood(mc.player.getMainHandItem())) {
                FarmUtil.interact(target);
                this.fed.put(target.getUUID(), new Fed(target.getType(), now));
            }
        });
        this.cooldown = Math.round(this.delay.getCurrentValue());
    }

    /** The next animal to feed: the partner of one fed last, else the nearest of a kind with two eligible adults. */
    private @Nullable Animal pickTarget(LocalPlayer player, ClientLevel level, long now) {
        double range = this.range.getCurrentValue();
        boolean useInventory = this.useInventory.getCurrentValue();
        Map<EntityType<?>, List<Animal>> byType = new HashMap<>();
        for (Animal animal : level.getEntitiesOfClass(Animal.class, player.getBoundingBox().inflate(range + 1.0))) {
            if (animal.isAlive() && !animal.isBaby() && this.animals.contains(animal.getType()) && !this.fed.containsKey(animal.getUUID())
                    && FarmUtil.canReach(animal, range)) {
                byType.computeIfAbsent(animal.getType(), type -> new ArrayList<>()).add(animal);
            }
        }
        if (byType.isEmpty()) {
            return null;
        }

        Vec3 eye = player.getEyePosition();
        Comparator<Animal> nearest = Comparator.comparingDouble(animal -> animal.distanceToSqr(eye));

        // A kind with an odd number of animals in love (fed by us within the love window) is waiting for a partner.
        Map<EntityType<?>, Integer> waiting = new HashMap<>();
        for (Fed entry : this.fed.values()) {
            if (now - entry.tick() <= LOVE_TICKS) {
                waiting.merge(entry.type(), 1, Integer::sum);
            }
        }
        for (Map.Entry<EntityType<?>, Integer> entry : waiting.entrySet()) {
            List<Animal> candidates = byType.get(entry.getKey());
            if (entry.getValue() % 2 == 1 && candidates != null) {
                Animal partner = candidates.stream().min(nearest).orElseThrow();
                if (FarmUtil.has(partner::isFood, useInventory)) {
                    return partner;
                }
            }
        }

        Animal best = null;
        for (List<Animal> candidates : byType.values()) {
            if (candidates.size() < 2) {
                continue;
            }
            Animal first = candidates.stream().min(nearest).orElseThrow();
            if (FarmUtil.count(first::isFood, useInventory) >= 2 && (best == null || nearest.compare(first, best) < 0)) {
                best = first;
            }
        }
        return best;
    }
}
