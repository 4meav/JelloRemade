package com.mentalfrostbyte.jello.module.impl.combat.pvp;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ColorSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;

/**
 * Styles vanilla's F3+B hitbox boxes. It only changes how the boxes vanilla already draws look (and hides some of
 * them); with hitboxes off nothing is drawn. Applied by {@code EntityHitboxDebugRendererMixin}.
 */
public class Hitbox extends Module {
    public Hitbox() {
        super(ModuleCategory.RENDER, "Hitbox", "Customizes the F3+B hitboxes");
        this.registerSetting(new ColorSetting("Color", "The hitbox color", 0xFFFFFFFF));
        this.registerSetting(new NumberSetting<Float>("Line Width", "Thickness of the box lines", 2.5F, 1.0F, 6.0F, 0.5F));
        this.registerSetting(new BooleanSetting("Players", "Show player hitboxes", true));
        this.registerSetting(new BooleanSetting("Items", "Show dropped item hitboxes", true));
        this.registerSetting(new BooleanSetting("Others", "Show every other entity's hitbox", true));
        this.registerSetting(new BooleanSetting("Look Vector", "Show the blue line of where an entity looks", true));
    }

    /** The active module, or null while it is off. */
    public static Hitbox active() {
        Hitbox module = Client.getInstance().getModule(Hitbox.class);
        return module != null && module.isEnabled() ? module : null;
    }

    public boolean shouldDraw(Entity entity) {
        String setting = entity instanceof Player ? "Players" : entity instanceof ItemEntity ? "Items" : "Others";
        return this.getBooleanValueFromSettingName(setting);
    }

    public int argb() {
        return 0xFF000000 | this.parseSettingValueToIntBySettingName("Color") & 0xFFFFFF;
    }

    public float lineWidth() {
        return this.getNumberValueBySettingName("Line Width");
    }

    public boolean lookVector() {
        return this.getBooleanValueFromSettingName("Look Vector");
    }
}
