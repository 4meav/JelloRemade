package com.mentalfrostbyte.jello.atlas.ui;

import com.mentalfrostbyte.jello.ai.api.JobSpec;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;

/**
 * Dev and capture hooks for Jello AI on the Atlas (the capture's {@code ai atlas ...}), since a capture cannot drag or
 * right-click the map: {@code goto <x> <z>} is a right-click there (the menu and the Go to panel), {@code menu off} closes
 * that menu, {@code area <x1> <z1> <x2> <z2>} opens the Area panel with that box, {@code farm <x1> <z1> <x2> <z2>} the
 * Farm panel, {@code leave} goes back to the board.
 * The Atlas must be open and drawn once.
 */
public final class AiAtlasDev {
    private AiAtlasDev() {
    }

    public static void run(Minecraft mc, String arg) {
        if (!(mc.gui.screen() instanceof AtlasScreen screen)) {
            throw new IllegalStateException("ai atlas: the Atlas is not open");
        }

        String[] a = arg.trim().split("\\s+");
        MapPane map = screen.map;
        switch (a[0]) {
            case "goto" -> {
                int x = Integer.parseInt(a[1]);
                int z = Integer.parseInt(a[2]);
                if (!AiAtlas.menu(screen, map, map.sx(x + 0.5), map.sy(z + 0.5))) {
                    throw new IllegalStateException("ai atlas goto: no Jello AI here");
                }
            }
            case "menu" -> {
                if (AiAtlas.current(screen) instanceof AiGoToView go) {
                    go.closeMenu();
                }
            }
            case "area" -> {
                int x1 = Integer.parseInt(a[1]);
                int z1 = Integer.parseInt(a[2]);
                AiAreaView area = new AiAreaView(screen, new BlockPos(x1, screen.surfaceY(x1, z1, screen.dim), z1));
                area.box(x1, z1, Integer.parseInt(a[3]), Integer.parseInt(a[4]));
                AiAtlas.leave(screen);
                AiAtlas.open(screen, area);
            }
            case "farm" -> {
                BlockPos one = new BlockPos(Integer.parseInt(a[1]), 0, Integer.parseInt(a[2]));
                BlockPos two = new BlockPos(Integer.parseInt(a[3]), 0, Integer.parseInt(a[4]));
                boolean rounds = a.length > 5 && a[5].equals("rounds"); // keep farming, with the nearest chest picked
                BlockPos chest = rounds ? com.mentalfrostbyte.jello.ai.farm.FarmScan.around(
                        net.minecraft.client.Minecraft.getInstance().player.blockPosition(), 20).nearestChest() : null;
                AiAtlas.leave(screen);
                screen.showFarm(new JobSpec.Farm(one, two, java.util.List.of(), true, chest, false, rounds, ""),
                        back -> com.mentalfrostbyte.jello.gui.impl.jello.ai.AiScreens.edit(null, back, false));
            }
            case "leave" -> AiAtlas.leave(screen);
            default -> throw new UnsupportedOperationException("ai atlas " + a[0]);
        }
    }
}
