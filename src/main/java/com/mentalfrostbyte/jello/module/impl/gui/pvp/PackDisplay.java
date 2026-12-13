package com.mentalfrostbyte.jello.module.impl.gui.pvp;

import net.minecraft.server.packs.repository.Pack;

import java.util.ArrayList;
import com.mentalfrostbyte.jello.module.settings.impl.*;
import net.minecraft.client.Minecraft;

import java.util.List;

/** The resource packs you have switched on. */
public class PackDisplay extends PvpHudModule {
    public static final String MAX = "Max packs";

    public PackDisplay() {
        super("Pack Display", "Lists your active resource packs", "pvp.packs", LEFT_COLUMN, 0, 0);
        this.registerSetting(new NumberSetting<Integer>(MAX, "Most packs listed", 5.0F, 1.0F, 15.0F, 1.0F));
    }

    @Override
    protected List<Row> rows() {
        List<Row> rows = new ArrayList<>();
        int max = this.parseSettingValueToIntBySettingName(MAX);
        // Highest priority first: the selected list is in load order, last wins.
        List<Pack> packs = new ArrayList<>(Minecraft.getInstance().getResourcePackRepository().getSelectedPacks());
        for (int i = packs.size() - 1; i >= 0 && rows.size() < max; i--) {
            Pack pack = packs.get(i);
            if (!pack.isRequired() && !pack.getId().startsWith("fabric") && !pack.getId().startsWith("mod_")) {
                rows.add(Row.text(pack.getTitle().getString()));
            }
        }
        return rows;
    }

    @Override
    protected List<Row> sampleRows() {
        return List.of(Row.text("Faithful 32x"), Row.text("Low Fire"));
    }
}
