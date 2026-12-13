package com.mentalfrostbyte.jello.module.impl.gui.info;

import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;

/**
 * "Look info": what the crosshair is on. Two movable HUD elements, each with its own toggle:
 * <ul>
 *   <li><b>Block info</b> ({@link BlockInfoCard}): a white card with the block's icon and name, the right tool and
 *   whether you carry one, the break time with your held tool and effects, and the drops with your held tool's
 *   Fortune or Silk Touch. Entities get a glass line instead: name, health, distance.</li>
 *   <li><b>Break ring</b> ({@link BreakRing}): a thin ring round the crosshair that fills as you mine, with the
 *   percentage and the time left; green with a check when the block breaks.</li>
 * </ul>
 * Legit-safe: it reads vanilla's own crosshair target and mining progress, never extends reach or shows anything
 * hidden. Off by default, like every module.
 */
public class LookInfo extends Module {
    static final String BLOCK_INFO = "Block info";
    static final String BREAK_RING = "Break ring";
    static final String ENTITIES = "Entities";

    public LookInfo() {
        super(ModuleCategory.GUI, "Look Info", "Shows what you are looking at and how long it takes to break");
        this.registerSetting(new BooleanSetting(BLOCK_INFO, "A card about the block you look at", true));
        this.registerSetting(new BooleanSetting(ENTITIES, "Block info also shows mobs and players: health and distance", true));
        this.registerSetting(new BooleanSetting(BREAK_RING, "A ring round the crosshair that fills as you mine", true));
        HudRegistry.register(new BlockInfoCard(this));
        HudRegistry.register(new BreakRing(this));
    }

    boolean showsBlockInfo() {
        return InfoStyle.live(this) && this.getBooleanValueFromSettingName(BLOCK_INFO);
    }

    boolean showsEntities() {
        return this.getBooleanValueFromSettingName(ENTITIES);
    }

    boolean showsBreakRing() {
        return InfoStyle.live(this) && this.getBooleanValueFromSettingName(BREAK_RING);
    }
}
