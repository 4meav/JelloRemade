package com.mentalfrostbyte.jello.hud.elements;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.hud.HudLayoutStore;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.jello.module.impl.gui.jello.panel.BiomeHud;
import com.mentalfrostbyte.jello.module.impl.gui.jello.panel.KillTracker;
import com.mentalfrostbyte.jello.module.impl.gui.jello.panel.Panels;
import com.mentalfrostbyte.jello.module.impl.gui.jello.panel.ServerClock;
import com.mentalfrostbyte.jello.module.impl.gui.jello.panel.TextHud;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.level.Level;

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
 * Placeholders: {@code {fps} {ping} {x} {y} {z} {facing} {biome} {speed} {name} {server} {time}} and
 * {@link #MORE_PLACEHOLDERS}. Anything else in braces is drawn as written.
 * <p>
 * In Jello the Text HUD module owns it: on and off, up to eight lines, size, alignment and a card behind them.
 */
public final class TextElement extends TextListElement {
    public static final String ID = "sigma.text";
    public static final String DEFAULT_FORMAT = "{fps} FPS  {ping} ms";
    public static final String PLACEHOLDERS = "{fps} {ping} {x} {y} {z} {facing} {biome} {speed} {name} {server} {time}";
    /** The names added with the Text HUD module; both sets work everywhere. */
    public static final String MORE_PLACEHOLDERS = "{dim} {nether_x} {nether_z} {tps} {health} {kills} {deaths}";
    private static final int PAD_X = 12;
    private static final int PAD_Y = 8;
    private static final Pattern TOKEN = Pattern.compile("\\{([a-z_]+)}");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    @Override
    public String id() {
        return ID;
    }

    @Override
    public String displayName() {
        return JelloText.t("hud.element.text", "Text");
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

    /** The Text HUD module, or null in the modes without it, where this is a single line shown by the HUD editor. */
    private static TextHud module() {
        Client client = Client.getInstance();
        return client == null || client.moduleManager == null ? null : client.moduleManager.getModuleByClass(TextHud.class);
    }

    @Override
    public boolean defaultShown() {
        return module() != null;
    }

    @Override
    public boolean isVisible() {
        TextHud module = module();
        return module == null || module.isEnabled();
    }

    @Override
    public Size size() {
        TextHud module = module();
        if (module == null) {
            return super.size();
        }
        List<String> lines = this.moduleLines(module);
        float size = module.getNumberValueBySettingName("Size");
        boolean background = module.getBooleanValueFromSettingName("Background");
        float width = 1.0F;
        for (String line : lines) {
            width = Math.max(width, Panels.width(line, size));
        }
        float height = lines.size() * (Panels.lineHeight(size) + 1.0F);
        return new Size(Math.round(width + (background ? PAD_X * 2 : 0)), Math.max(1, Math.round(height + (background ? PAD_Y * 2 : 0))));
    }

    /** The module's lines, or its templates while none of them has a value (the editor needs something to grab). */
    private List<String> moduleLines(TextHud module) {
        List<String> filled = module.filled();
        return filled.isEmpty() ? List.of(DEFAULT_FORMAT) : filled;
    }

    @Override
    public void render(float partialTicks) {
        TextHud module = module();
        if (module == null) {
            super.render(partialTicks);
        } else if (!module.filled().isEmpty()) {
            this.drawModule(module);
        }
    }

    @Override
    public void renderPreview(float partialTicks) {
        TextHud module = module();
        if (module == null) {
            super.renderPreview(partialTicks);
        } else {
            this.drawModule(module);
        }
    }

    private void drawModule(TextHud module) {
        List<String> lines = this.moduleLines(module);
        Size box = this.size();
        float size = module.getNumberValueBySettingName("Size");
        boolean background = module.getBooleanValueFromSettingName("Background");
        String align = module.getStringSettingValueByName("Align");
        float pad = background ? PAD_X : 0;
        HudUx.frame(() -> {
            if (background) {
                Panels.card(0.0F, 0.0F, box.width(), box.height());
            }
            float y = background ? PAD_Y : 0;
            for (String line : lines) {
                float width = Panels.width(line, size);
                float x = "Right".equals(align) ? box.width() - pad - width : "Centre".equals(align) ? (box.width() - width) / 2.0F : pad;
                Panels.text(x, y, line, size, Panels.white(0.95F));
                y += Panels.lineHeight(size) + 1.0F;
            }
        });
    }

    public static String apply(String format) {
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
                yield mc.isLocalServer() ? JelloText.t("hud.text.singleplayer", "Singleplayer") : server != null ? server.ip : "-";
            }
            case "x" -> player != null ? String.valueOf(player.getBlockX()) : "-";
            case "y" -> player != null ? String.valueOf(player.getBlockY()) : "-";
            case "z" -> player != null ? String.valueOf(player.getBlockZ()) : "-";
            case "name" -> player != null ? player.getName().getString() : "-";
            case "facing" -> player != null ? capitalize(player.getDirection().getName()) : "-";
            case "dim" -> player != null && mc.level != null ? BiomeHud.dimensionName(mc.level.dimension()) : "-";
            case "nether_x" -> netherCoordinate(true);
            case "nether_z" -> netherCoordinate(false);
            case "tps" -> {
                float tps = ServerClock.tps();
                yield Float.isNaN(tps) ? "-" : String.format(Locale.ROOT, "%.1f", tps);
            }
            case "health" -> player != null ? String.valueOf(Math.round(player.getHealth() + player.getAbsorptionAmount())) : "-";
            case "kills" -> String.valueOf(KillTracker.kills());
            case "deaths" -> String.valueOf(KillTracker.deaths());
            case "speed" -> {
                if (player == null) {
                    yield "-";
                }
                double dx = player.getX() - player.xo;
                double dz = player.getZ() - player.zo;
                yield String.format(Locale.ROOT, "%.1f", Math.sqrt(dx * dx + dz * dz) * 20.0);
            }
            case "biome" -> player != null && mc.level != null ? BiomeHud.biomeName() : "-";
            default -> null;
        };
    }

    /** Your position as a Nether coordinate: an eighth of an Overworld one; none in the End. */
    private static String netherCoordinate(boolean x) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.level.dimension() == Level.END) {
            return "-";
        }
        double value = x ? mc.player.getX() : mc.player.getZ();
        return String.valueOf((int) Math.floor(mc.level.dimension() == Level.NETHER ? value : value / 8.0));
    }

    private static String capitalize(String text) {
        return text.isEmpty() ? text : Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }
}
