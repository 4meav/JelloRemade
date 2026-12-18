package com.mentalfrostbyte.jello.module.impl.misc.b5chat;

import com.mentalfrostbyte.jello.atlas.AtlasEntry;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.module.impl.world.util.WorldActions;
import com.mentalfrostbyte.jello.pathing.GotoHandle;
import com.mentalfrostbyte.jello.pathing.GotoOptions;
import com.mentalfrostbyte.jello.pathing.PathingService;
import com.mentalfrostbyte.jello.util.client.render.theme.WaypointColors;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.WaypointIcons;
import com.mentalfrostbyte.jello.waypoint.WaypointStore;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Coordinates in chat (board 05): turned into links when a line arrives (light blue, underlined, carrying a copy click so
 * they still copy if nothing else handles them), or hidden while streaming; and what the link menu does.
 */
public final class ChatLinks {
    static final int LINK = 0x7CC4FF;

    private ChatLinks() {
    }

    private record Run(String text, Style style) {
    }

    /** The line with its coordinates as links or hidden; the line itself when there are none or both are off. */
    public static Component rewrite(Component message) {
        boolean hide = CoordGuard.hiding();
        if (!hide && !ChatTabs.linksOn()) {
            return message;
        }
        String text = message.getString();
        List<ChatRules.Coords> found = ChatRules.coords(text);
        if (found.isEmpty()) {
            return message;
        }
        List<Run> runs = new ArrayList<>();
        message.visitUnbounded((style, part) -> {
            if (!part.isEmpty()) {
                runs.add(new Run(part, style));
            }
            return Optional.empty();
        }, Style.EMPTY);

        MutableComponent out = Component.empty();
        int pos = 0;
        int next = 0;
        for (Run run : runs) {
            int runEnd = pos + run.text().length();
            int cursor = pos;
            while (cursor < runEnd) {
                while (next < found.size() && found.get(next).end() <= cursor) {
                    next++;
                }
                ChatRules.Coords c = next < found.size() ? found.get(next) : null;
                if (c == null || c.start() >= runEnd) {
                    out.append(Component.literal(text.substring(cursor, runEnd)).setStyle(run.style()));
                    cursor = runEnd;
                } else if (c.start() > cursor) {
                    out.append(Component.literal(text.substring(cursor, c.start())).setStyle(run.style()));
                    cursor = c.start();
                } else {
                    int end = Math.min(c.end(), runEnd);
                    if (hide) {
                        if (cursor == c.start()) {
                            out.append(Component.literal(ChatRules.hidden(c)).setStyle(run.style()));
                        }
                    } else {
                        out.append(Component.literal(text.substring(cursor, end)).setStyle(run.style().withColor(LINK)
                                .withUnderlined(true).withClickEvent(new ClickEvent.CopyToClipboard(c.text()))));
                    }
                    cursor = end;
                }
            }
            pos = runEnd;
        }
        return out;
    }

    /** The coordinates a clicked style links to, or null. */
    public static @Nullable BlockPos target(@Nullable Style style) {
        if (style != null && style.getClickEvent() instanceof ClickEvent.CopyToClipboard copy && ChatRules.isCoords(copy.value())) {
            String[] p = copy.value().split(" ");
            return new BlockPos(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2]));
        }
        return null;
    }

    static String text(BlockPos pos) {
        return pos.getX() + " " + pos.getY() + " " + pos.getZ();
    }

    static void addWaypoint(BlockPos pos) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        String name = text(pos);
        WaypointStore.current().add(Waypoint.create(name, pos, mc.level.dimension(), WaypointColors.GRAY.color, WaypointIcons.PIN,
                Waypoint.Type.MANUAL));
        WorldActions.chat("ChatTabs", JelloText.t("b5chat.link.added", "Added waypoint \"{0}\"", name));
    }

    static void showOnAtlas(BlockPos pos) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null) {
            mc.gui.setScreen(null);
            AtlasEntry.show(mc.level.dimension(), pos.getX() + 0.5, pos.getZ() + 0.5);
        }
    }

    static void copy(BlockPos pos) {
        Minecraft.getInstance().keyboardHandler.setClipboard(text(pos));
    }

    static void goThere(BlockPos pos) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        mc.gui.setScreen(null);
        GotoHandle handle = PathingService.get().goTo(pos, mc.level.dimension(), GotoOptions.defaults(text(pos)));
        if (!handle.accepted()) {
            String reason = handle.failureReason();
            WorldActions.chat("ChatTabs", reason != null ? reason : JelloText.t("b5chat.link.noGo", "Could not go there"));
        }
    }
}
