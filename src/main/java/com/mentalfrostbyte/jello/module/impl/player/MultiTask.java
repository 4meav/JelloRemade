package com.mentalfrostbyte.jello.module.impl.player;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.item.util.ItemModuleUtil;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import org.jetbrains.annotations.Nullable;

/**
 * Eat, drink, block or draw a bow while mining or attacking. New module (module wave, player lane).
 * <p>Vanilla refuses each while the other is going on; the hooks are in {@code MinecraftWaveMixin}:
 * <ul>
 *   <li>"Attack while using": attack clicks are no longer swallowed while an item is in use (they attack or start a
 *       break as usual), and holding attack keeps mining while you eat.</li>
 *   <li>"Use while mining": the use key starts using an item (or placing) while a block is being mined.</li>
 * </ul>
 * A vanilla server accepts both: it never checks one against the other.
 */
public class MultiTask extends Module {
    private final BooleanSetting attackWhileUsing;
    private final BooleanSetting useWhileMining;

    public MultiTask() {
        super(ModuleCategory.PLAYER, "MultiTask", "Use items while mining or attacking");
        this.registerSetting(this.attackWhileUsing = new BooleanSetting("Attack while using", "Attack and mine while eating, drinking, blocking or drawing a bow", true));
        this.registerSetting(this.useWhileMining = new BooleanSetting("Use while mining", "Start eating or using an item while you mine a block", true));
    }

    private static @Nullable MultiTask active() {
        return ItemModuleUtil.findModule("MultiTask") instanceof MultiTask module && module.isEnabled() ? module : null;
    }

    /** True when attacks and mining should go on while an item is in use. */
    public static boolean attacksWhileUsing() {
        MultiTask module = active();
        return module != null && module.attackWhileUsing.getCurrentValue();
    }

    /** True when the use key should work while a block is being mined. */
    public static boolean usesWhileMining() {
        MultiTask module = active();
        return module != null && module.useWhileMining.getCurrentValue();
    }
}
