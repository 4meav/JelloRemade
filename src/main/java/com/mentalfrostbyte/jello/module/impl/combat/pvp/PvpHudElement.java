package com.mentalfrostbyte.jello.module.impl.combat.pvp;

import com.mentalfrostbyte.jello.hud.ui6.HudLook;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.jello.hud.HudColumn;
import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.module.Module;

import java.util.List;
import java.util.function.Supplier;

/**
 * A HUD box owned by a PvP module, in the Jello notification style (dark rounded panel with a soft shadow, Jello Light
 * fonts): rows of {@code label} and {@code value}. Visible while its module is enabled.
 */
final class PvpHudElement implements HudColumn.Member {
    /** One row: dim label on the left, value on the right. */
    record Row(String label, String value) {
    }

    private static final int WIDTH = 120;
    private static final int PADDING = 8;
    private static final int ROW_HEIGHT = 22;

    private final Module module;
    private final String id;
    private final String name;
    private final Supplier<List<Row>> rows;

    private PvpHudElement(Module module, String id, String name, Supplier<List<Row>> rows) {
        this.module = module;
        this.id = id;
        this.name = name;
        this.rows = rows;
    }

    static void register(Module module, String id, String name, Supplier<List<Row>> rows) {
        HudRegistry.register(new PvpHudElement(module, id, name, rows));
    }

    @Override
    public String id() {
        return this.id;
    }

    @Override
    public String displayName() {
        return this.name;
    }

    @Override
    public Size size() {
        return new Size(WIDTH, PADDING + ROW_HEIGHT * this.rows.get().size() - 2);
    }

    @Override
    public boolean isVisible() {
        return this.module.isEnabled();
    }

    @Override
    public void render(float partialTicks) {
        List<Row> list = this.rows.get();
        int height = this.size().height();
        HudUx.frame(() -> {
            HudUx.darkCard(0.0F, 0.0F, WIDTH, height, 1.0F);
            for (int i = 0; i < list.size(); i++) {
                Row row = list.get(i);
                float y = PADDING - 2 + ROW_HEIGHT * i;
                HudUx.text(HudUx.LIGHT14, PADDING, y + 5, row.label(), HudLook.alpha(0xFFFFFF, 0.6F));
                HudUx.text(HudUx.LIGHT20, WIDTH - PADDING - HudUx.width(HudUx.LIGHT20, row.value()), y, row.value(), 0xFFFFFFFF);
            }
        });
    }
}
