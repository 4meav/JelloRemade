package com.mentalfrostbyte.jello.module.impl.render.visx;

import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.Setting;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * BossBarStack (lane VISX): boss bars with the same name, colour and style are drawn once with a "×N" count (ten
 * withers make one bar instead of a wall), optionally smaller, or hidden. The drawing is done by
 * {@code mixin.visx.BossHealthOverlayVisxMixin} from {@link VisxHooks}; lane M5's NoRender "Boss bar" option still
 * removes the whole overlay first when it is on.
 */
public class BossBarStack extends Module {
    private final BooleanSetting stack;
    private final BooleanSetting hide;
    private final NumberSetting<Float> scale;

    public BossBarStack() {
        super(ModuleCategory.RENDER, "BossBarStack", "Merges identical boss bars into one");
        this.registerSetting(this.stack = new BooleanSetting("Stack", "Merge identical boss bars with a count", true));
        this.registerSetting(this.hide = new BooleanSetting("Hide", "Hide every boss bar", false));
        this.registerSetting(this.scale = new NumberSetting<>("Scale", "Size of the boss bars", 1.0F, 0.5F, 1.5F, 0.05F));

        for (Setting<?> setting : this.getSettingMap().values()) {
            setting.addObserver(changed -> {
                if (this.isEnabled()) {
                    this.apply();
                }
            });
        }
    }

    @Override
    public void onEnable() {
        this.apply();
    }

    @Override
    public void onDisable() {
        VisxHooks.bossBars = false;
    }

    /** After a config load, which sets the enabled flag and values without onEnable/onDisable or observers. */
    @Override
    public void initialize() {
        super.initialize();
        if (this.isEnabled()) {
            this.onEnable();
        } else {
            this.onDisable();
        }
    }

    @EventTarget
    public void onUpdate(EventUpdate event) {
        this.apply();
    }

    private void apply() {
        VisxHooks.bossBars = true;
        VisxHooks.bossStack = this.stack.getCurrentValue();
        VisxHooks.bossHide = this.hide.getCurrentValue();
        VisxHooks.bossScale = this.scale.getCurrentValue();
    }
}
