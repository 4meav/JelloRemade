package com.mentalfrostbyte.jello.module.impl.combat.crystal;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender2DCustom;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender3D;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.module.impl.combat.util.BlockPlaceModule;
import com.mentalfrostbyte.jello.module.impl.combat.util.CombatHelper;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import org.jspecify.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayList;
import java.util.List;

/**
 * Boxes your own head in obsidian (the four blocks around it and the one above), or your feet too, so crystals
 * placed at head height and players jumping on you cannot reach you.
 */
public class SelfTrap extends BlockPlaceModule {
    public SelfTrap() {
        super("SelfTrap", "Boxes your own head in obsidian");
        this.registerSetting(blockSetting());
        this.registerSetting(new ModeSetting("Shape", "Which blocks to place", 0, "Head", "Head and feet"));
        this.registerSetting(new NumberSetting<Float>("Blocks per tick", "How many blocks are placed each tick", 2.0F, 1.0F, 8.0F, 1.0F));
        this.registerSetting(new BooleanSetting("Rotate", "Looks at each block before placing it", true));
        this.registerSetting(new BooleanSetting("Placement preview", "Shows the blocks still to place", true));
        this.registerSetting(new BooleanSetting("Off when done", "Turns off once every block is placed", false));
    }

    @Override
    protected List<BlockPos> wanted(LocalPlayer player, ClientLevel level) {
        List<BlockPos> wanted = new ArrayList<>();
        if (this.getStringSettingValueByName("Shape").equals("Head and feet")) {
            wanted.addAll(CombatHelper.ring(player, 0));
        }
        wanted.addAll(CombatHelper.ring(player, 1));
        for (BlockPos cell : CombatHelper.cells(player)) {
            wanted.add(cell.above(2));
        }
        return wanted;
    }

    @Override
    protected void afterPlan(int wanted, int pending) {
        if (this.getBooleanValueFromSettingName("Off when done") && wanted > 0 && pending == 0) {
            this.setEnabled(false);
        }
    }

    @Override
    protected @Nullable String label(int wanted, int pending) {
        return pending == 0 ? null : JelloText.t("modtext.selftrap.toPlace", "SelfTrap · {0} to place", pending);
    }

    @EventTarget
    @Override
    public void onMotion(EventMotion event) {
        super.onMotion(event);
    }

    @EventTarget
    @Override
    public void onRender3D(EventRender3D event) {
        super.onRender3D(event);
    }

    @EventTarget
    @Override
    public void onRender2D(EventRender2DCustom event) {
        super.onRender2D(event);
    }
}
