package com.mentalfrostbyte.jello.hud.elements;

import com.mentalfrostbyte.jello.hud.HudLayoutStore;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.player.LocalPlayer;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A line of the user's text with placeholders, drawn like ActiveMods. The format is edited by double-clicking the
 * element in the HUD editor and saved in {@code hud.json}. New in the port (P1); hidden until shown in the editor.
 * <p>
 * Placeholders: {@code {fps} {ping} {x} {y} {z} {facing} {biome} {speed} {name} {server} {time}}. Anything else in
 * braces is drawn as written.
 */
public final class TextElement extends TextListElement {
    public static final String ID = "sigma.text";
    public static final String DEFAULT_FORMAT = "{fps} FPS  {ping} ms";
    public static final String PLACEHOLDERS = "{fps} {ping} {x} {y} {z} {facing} {biome} {speed} {name} {server} {time}";
    private static final Pattern TOKEN = Pattern.compile("\\{([a-z]+)}");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    @Override
    public String id() {
        return ID;
    }

    @Override
    public String displayName() {
        return "Text";
    }

    /**
     * Middle of the right edge, a place no other element takes by default. It sat above the hotbar centre, which the
     * Armor, Saturation, Cooldowns and Speedometer elements crowd, and at 854x480 it covered the Speedometer.
     */
    @Override
    public Anchor defaultAnchor() {
        return Anchor.MIDDLE_RIGHT;
    }

    @Override
    public int defaultOffsetY() {
        return 0;
    }

    public String format() {
        String format = HudLayoutStore.getText(ID);
        return format != null ? format : DEFAULT_FORMAT;
    }

    public void setFormat(String format) {
        HudLayoutStore.setText(ID, format);
    }

    @Override
    protected List<Line> lines() {
        String text = apply(this.format());
        return text.isBlank() ? List.of() : List.of(new Line(text, null));
    }

    /** Hidden, or with an empty format: the format's own placeholders show where it goes. */
    @Override
    protected List<Line> previewLines() {
        String format = this.format();
        return List.of(new Line(format.isBlank() ? DEFAULT_FORMAT : apply(format), null));
    }

    static String apply(String format) {
        Matcher matcher = TOKEN.matcher(format);
        StringBuilder out = new StringBuilder();
        while (matcher.find()) {
            String value = value(matcher.group(1));
            matcher.appendReplacement(out, Matcher.quoteReplacement(value != null ? value : matcher.group()));
        }
        matcher.appendTail(out);
        return out.toString();
    }

    private static String value(String name) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        return switch (name) {
            case "fps" -> String.valueOf(mc.getFps());
            case "time" -> LocalTime.now().format(TIME);
            case "ping" -> {
                PlayerInfo info = player != null && mc.getConnection() != null ? mc.getConnection().getPlayerInfo(player.getUUID()) : null;
                yield info != null ? String.valueOf(info.getLatency()) : "-";
            }
            case "server" -> {
                ServerData server = mc.getCurrentServer();
                yield mc.isLocalServer() ? "Singleplayer" : server != null ? server.ip : "-";
            }
            case "x" -> player != null ? String.valueOf(player.getBlockX()) : "-";
            case "y" -> player != null ? String.valueOf(player.getBlockY()) : "-";
            case "z" -> player != null ? String.valueOf(player.getBlockZ()) : "-";
            case "name" -> player != null ? player.getName().getString() : "-";
            case "facing" -> player != null ? capitalize(player.getDirection().getName()) : "-";
            case "speed" -> {
                if (player == null) {
                    yield "-";
                }
                double dx = player.getX() - player.xo;
                double dz = player.getZ() - player.zo;
                yield String.format(Locale.ROOT, "%.1f", Math.sqrt(dx * dx + dz * dz) * 20.0);
            }
            case "biome" -> player != null && mc.level != null
                    ? mc.level.getBiome(player.blockPosition()).unwrapKey()
                    .map(key -> capitalize(key.identifier().getPath().replace('_', ' '))).orElse("-")
                    : "-";
            default -> null;
        };
    }

    private static String capitalize(String text) {
        return text.isEmpty() ? text : Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }
}
