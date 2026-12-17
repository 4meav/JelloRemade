package com.mentalfrostbyte.jello.module.impl.combat;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.EventRayTraceResult;
import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Sticks to one target: KillAura, Aimbot and the combat modules (TriggerBot, the crystal set, MaceKill, SpearKill)
 * fight only the locked entity until it dies or gets further than "Range". It locks the first entity you hit, or the
 * nearest one the modules find.
 */
public class TargetLock extends Module {
    private static @Nullable Entity locked;

    public TargetLock() {
        super(ModuleCategory.COMBAT, "TargetLock", "Sticks to one target until it dies or leaves");
        this.registerSetting(new ModeSetting("Lock on", "Which entity becomes the target", 0, "First hit", "Nearest"));
        this.registerSetting(new NumberSetting<Float>("Range", "The lock lets go beyond this distance", 16.0F, 4.0F, 64.0F, 1.0F));
        this.registerSetting(new BooleanSetting("Only locked", "Never fights anything else while a target is locked", true));
    }

    @Override
    public void onDisable() {
        locked = null;
        super.onDisable();
    }

    /** The locked entity, or null. */
    public static @Nullable Entity locked() {
        return active() == null ? null : locked;
    }

    private static @Nullable TargetLock active() {
        TargetLock module = Client.getInstance().getModule(TargetLock.class);
        return module != null && module.isEnabled() ? module : null;
    }

    @EventTarget
    public void onAttack(EventRayTraceResult event) {
        if (event.isHovering() && locked == null && event.getEntity() instanceof LivingEntity living && living.isAlive()) {
            locked = living;
        }
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        if (locked == null || mc.player == null) {
            return;
        }
        if (locked.isRemoved() || !locked.isAlive() || mc.player.distanceTo(locked) > this.getNumberValueBySettingName("Range")) {
            locked = null;
        }
    }

    @EventTarget
    public void onWorldLoad(EventLoadWorld event) {
        locked = null;
    }

    /** {@code candidates} as the lock allows: only the locked one (nothing while it is out of reach), else all. */
    public static <T extends Entity> List<T> filter(List<T> candidates) {
        return filter(candidates, entity -> entity);
    }

    /** As {@link #filter(List)}, for lists of wrappers (KillAura's timed targets). */
    public static <T> List<T> filter(List<T> candidates, Function<T, Entity> entityOf) {
        TargetLock module = active();
        if (module == null) {
            return candidates;
        }
        if (locked == null && !candidates.isEmpty() && module.getStringSettingValueByName("Lock on").equals("Nearest")) {
            locked = entityOf.apply(candidates.get(0));
        }
        if (locked == null) {
            return candidates;
        }
        List<T> only = new ArrayList<>(1);
        for (T candidate : candidates) {
            if (entityOf.apply(candidate) == locked) {
                only.add(candidate);
                return only;
            }
        }
        return module.getBooleanValueFromSettingName("Only locked") ? only : candidates;
    }

    /** For single-target pickers (Aimbot): the locked entity if {@code valid}, else {@code nearest} as the lock allows. */
    public static @Nullable Entity pick(@Nullable Entity nearest, Predicate<Entity> valid) {
        TargetLock module = active();
        if (module == null) {
            return nearest;
        }
        if (locked == null && nearest != null && module.getStringSettingValueByName("Lock on").equals("Nearest")) {
            locked = nearest;
        }
        if (locked == null) {
            return nearest;
        }
        if (valid.test(locked)) {
            return locked;
        }
        return module.getBooleanValueFromSettingName("Only locked") ? null : nearest;
    }
}
