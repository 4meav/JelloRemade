package com.mentalfrostbyte.jello.module.impl.render.legit;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender2DCustom;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender3D;
import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.gui.host.SigmaClock;
import com.mentalfrostbyte.jello.hud.combat.CombatDraw;
import com.mentalfrostbyte.jello.hud.ui6.HudLook;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.misc.hypixel.ChatFeed;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Speech Bubbles (Jello Legit visuals): a player's chat line floats over their head for a few seconds. A line is
 * matched to a player by the name at its start: {@code <Name> text}, {@code Name: text}, {@code Name » text} or
 * {@code Name > text}, after any bracketed tags such as ranks ({@code [MVP+] Name: text}); the name must be a player the
 * client has loaded within "Range". Lines it cannot match stay in chat only. A player's newer line replaces the older
 * bubble; the bubble fades in its last quarter. With "Keep in chat" off, matched lines leave the chat.
 */
public class SpeechBubbles extends Module {
    private static final String EVERYONE = "Everyone";
    private static final String FRIENDS = "Friends";
    private static final int MAX_LINES = 3;

    private final ModeSetting showFor;
    private final NumberSetting<Float> stays;
    private final NumberSetting<Float> range;
    private final NumberSetting<Float> maxWidth;
    private final BooleanSetting keepInChat;
    private final BooleanSetting mine;
    private final BooleanSetting walls;

    private record Said(String text, long at) {
    }

    /** Where a bubble goes this frame: the bottom middle, in window pixels. */
    private record Placed(float x, float y, String text, float alpha, double depth) {
    }

    /** The latest line of each player, by lower-case name (the name the line was matched by). */
    private final Map<String, Said> said = new HashMap<>();
    private final List<Placed> placed = new ArrayList<>();

    static {
        // One filter for every instance (a mode switch builds new modules); it finds the live one.
        ChatFeed.filter(SpeechBubbles::onChat);
    }

    public SpeechBubbles() {
        super(ModuleCategory.RENDER, "Speech Bubbles", "Chat floats over the player who sent it");
        this.registerSetting(this.showFor = new ModeSetting("Show for", "Whose lines get a bubble", EVERYONE, EVERYONE, FRIENDS));
        this.registerSetting(this.stays = new NumberSetting<Float>("Stays for", "Seconds a bubble stays", 6.0F, 2.0F, 15.0F, 0.5F));
        this.registerSetting(this.range = new NumberSetting<Float>("Range", "How far away players get bubbles, in blocks", 24.0F, 4.0F, 64.0F, 1.0F));
        this.registerSetting(this.maxWidth = new NumberSetting<Float>("Max width", "The widest a bubble gets, in pixels", 240.0F, 120.0F, 480.0F, 10.0F));
        this.registerSetting(this.keepInChat = new BooleanSetting("Keep in chat", "Lines with a bubble also stay in chat", true));
        this.registerSetting(this.mine = new BooleanSetting("My own messages", "A bubble over you too, in third person", false));
        this.registerSetting(this.walls = new BooleanSetting("Hide behind walls", "No bubble for a player behind a block", true));
    }

    @Override
    public void onDisable() {
        this.said.clear();
        this.placed.clear();
        super.onDisable();
    }

    @EventTarget
    public void onWorld(EventLoadWorld event) {
        this.said.clear();
    }

    /** The chat filter: records a bubble, and keeps the line unless "Keep in chat" is off. */
    private static boolean onChat(Component message) {
        SpeechBubbles module = Client.getInstance().getModule(SpeechBubbles.class);
        if (module == null || !module.isEnabled()) {
            return true;
        }
        return !module.heard(message.getString()) || module.keepInChat.getCurrentValue();
    }

    /** Matches the line to a player and records it; true if it got a bubble. */
    private boolean heard(String line) {
        if (mc.player == null || mc.level == null) {
            return false;
        }
        String[] split = split(line);
        if (split == null) {
            return false;
        }
        for (Player player : mc.level.players()) {
            if (!player.getGameProfile().name().equalsIgnoreCase(split[0])) {
                continue;
            }
            if (player == mc.player && !this.mine.getCurrentValue()
                    || player.distanceTo(mc.player) > this.range.getCurrentValue()
                    || FRIENDS.equals(this.showFor.getCurrentValue()) && !this.isFriend(player)) {
                return false;
            }
            this.said.put(key(player), new Said(split[1], SigmaClock.millis()));
            return true;
        }
        return false;
    }

    private static String key(Player player) {
        return player.getGameProfile().name().toLowerCase(Locale.ROOT);
    }

    private boolean isFriend(Player player) {
        Client client = Client.getInstance();
        return client.friendManager != null && client.friendManager.isFriend(player);
    }

    /**
     * The sender's name and the text, or null when the line does not start with a name: bracketed tags first, then
     * {@code <Name> text} or a name followed by {@code :}, {@code »} or {@code >}.
     */
    static String @Nullable [] split(String line) {
        String s = line.strip();
        // leading tags: [MVP+], [123✫], (Team) and the like
        while (!s.isEmpty() && (s.charAt(0) == '[' || s.charAt(0) == '(')) {
            int close = s.indexOf(s.charAt(0) == '[' ? ']' : ')');
            if (close < 0 || close > 40) {
                return null;
            }
            s = s.substring(close + 1).stripLeading();
        }
        if (s.startsWith("<")) {
            int close = s.indexOf('>');
            if (close < 2 || close > 17) {
                return null;
            }
            String name = s.substring(1, close);
            String text = s.substring(close + 1).strip();
            return isName(name) && !text.isEmpty() ? new String[]{name, text} : null;
        }
        int end = 0;
        while (end < s.length() && end < 17 && isNameChar(s.charAt(end))) {
            end++;
        }
        if (end == 0 || end > 16) {
            return null;
        }
        String name = s.substring(0, end);
        String rest = s.substring(end).stripLeading();
        if (rest.startsWith(":") || rest.startsWith("»") || rest.startsWith(">")) {
            String text = rest.substring(1).strip();
            return text.isEmpty() ? null : new String[]{name, text};
        }
        return null;
    }

    private static boolean isName(String name) {
        if (name.isEmpty() || name.length() > 16) {
            return false;
        }
        for (int i = 0; i < name.length(); i++) {
            if (!isNameChar(name.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    private static boolean isNameChar(char c) {
        return c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c >= '0' && c <= '9' || c == '_';
    }

    @EventTarget
    public void onRender3D(EventRender3D event) {
        this.placed.clear();
        if (mc.player == null || mc.level == null || this.said.isEmpty()) {
            return;
        }
        long now = SigmaClock.millis();
        float life = this.stays.getCurrentValue() * 1000.0F;
        this.said.values().removeIf(s -> now - s.at() >= life);
        boolean firstPerson = mc.options.getCameraType().isFirstPerson();
        for (Player player : mc.level.players()) {
            Said line = this.said.get(key(player));
            if (line == null || player == mc.player && firstPerson || player.isInvisibleTo(mc.player)
                    || player.distanceTo(mc.player) > this.range.getCurrentValue()) {
                continue;
            }
            // just over the name tag, which vanilla puts half a block over the head
            Vec3 anchor = player.getPosition(1.0F).add(0.0, player.getBbHeight() + 0.75, 0.0);
            float[] at = WorldLabels.project(anchor, !this.walls.getCurrentValue());
            if (at == null) {
                continue;
            }
            float age = (now - line.at()) / life;
            float alpha = age < 0.75F ? 1.0F : Math.max(0.0F, 1.0F - (age - 0.75F) / 0.25F);
            this.placed.add(new Placed(at[0], at[1], line.text(), alpha, player.distanceTo(mc.player)));
        }
        // farthest first, so the nearest is drawn on top
        this.placed.sort((a, b) -> Double.compare(b.depth(), a.depth()));
    }

    @EventTarget
    public void onRender2D(EventRender2DCustom event) {
        if (this.placed.isEmpty()) {
            return;
        }
        boolean six = HudLook.six();
        float maxW = this.maxWidth.getCurrentValue();
        HudUx.frame(() -> {
            Ui6Canvas c = HudUx.canvas();
            for (Placed bubble : this.placed) {
                // 16 px up close, down to 13 px at 24 blocks
                float size = (float) Math.max(13.0, Math.min(16.0, 16.0 - (bubble.depth() - 8.0) * 3.0 / 16.0));
                drawBubble(c, bubble, size, maxW, six);
            }
        });
    }

    private static void drawBubble(Ui6Canvas c, Placed bubble, float size, float maxW, boolean six) {
        float padX = six ? 13.0F : 11.0F;
        float padTop = six ? 8.0F : 6.0F;
        float padBottom = six ? 9.0F : 7.0F;
        float lineH = size + (six ? 5.0F : 6.0F);
        List<String> lines = c.wrap(CombatDraw.plain(), bubble.text(), size, maxW - 2.0F * padX, MAX_LINES);
        float textW = 0.0F;
        for (String line : lines) {
            textW = Math.max(textW, c.textWidth(CombatDraw.plain(), line, size));
        }
        float w = textW + 2.0F * padX;
        float h = padTop + lines.size() * lineH + padBottom;
        float tailH = six ? 9.0F : 7.0F;
        float tailW = six ? 18.0F : 14.0F;
        float bottom = bubble.y() - 8.0F - tailH;
        float x = bubble.x() - w / 2.0F;
        float y = bottom - h;
        c.push();
        c.opacity(bubble.alpha());
        HudUx.glass(x, y, w, h, six ? 14.0F : 0.0F, 1.0F);
        int tail = six ? 0x8C04101A : 0x8C010101;
        c.triangle(bubble.x() - tailW / 2.0F, bottom - (six ? 1.0F : 0.0F), bubble.x() + tailW / 2.0F, bottom - (six ? 1.0F : 0.0F),
                bubble.x(), bottom + tailH, 0.0F, tail);
        float ty = y + padTop;
        for (String line : lines) {
            CombatDraw.centredOn(c, CombatDraw.plain(), line, bubble.x(), ty + lineH / 2.0F, size, 0xFFFFFFFF, Ui6Canvas.Align.CENTER);
            ty += lineH;
        }
        c.pop();
    }
}
