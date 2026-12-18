package com.mentalfrostbyte.jello.module.impl.combat.pvp;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.gui.legit.BoxElement;
import com.mentalfrostbyte.jello.module.impl.gui.legit.LegitHud;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import com.mentalfrostbyte.compat.SoundCompat;

/**
 * Feedback on your jump reset: after a hit taken on the ground, was your jump on the same tick as the knockback
 * ("Perfect"), a tick or two off ("Early", "Late"), or missing. It reads your own jump key and the hit the server
 * reports; it never presses anything and sends nothing.
 */
public class JumpReset extends Module {
    static final String RESULT = "Result text";
    static final String STREAK = "Streak";
    static final String DOTS = "Last 10 dots";
    static final String STAYS = "Stays for";
    static final String SOUND = "Sound";
    static final String PLAYERS_ONLY = "Only player hits";
    static final String BACKGROUND = "Background";

    /** Ticks either side of the hit that still count as Early or Late. */
    public static final int WINDOW = 2;

    private static final int WIDTH = 280;
    private static final int HEIGHT = 54;
    private static final int GREEN = 0xFF8EF07A;
    private static final int ORANGE = 0xFFFFB454;
    private static final int RED = 0xFFFF6B63;

    public enum Verdict {
        PERFECT(GREEN), EARLY(ORANGE), LATE(ORANGE), MISSED(RED);

        final int color;

        String label() {
            return switch (this) {
                case PERFECT -> JelloText.t("modtext.jumpreset.perfect", "Perfect");
                case EARLY -> JelloText.t("modtext.jumpreset.early", "Early");
                case LATE -> JelloText.t("modtext.jumpreset.late", "Late");
                case MISSED -> JelloText.t("modtext.jumpreset.missed", "Missed");
            };
        }
        Verdict(int color) {
            this.color = color;
        }
    }

    record Result(Verdict verdict, String detail, List<Verdict> history, int streak) {
    }

    private int tick;
    private boolean jumpWasDown;
    private int groundedTick = Integer.MIN_VALUE;
    private final ArrayDeque<Integer> jumps = new ArrayDeque<>();
    /** The tick of the hit being judged, or -1. */
    private int hitTick = -1;
    private final ArrayDeque<Verdict> history = new ArrayDeque<>();
    private int streak;
    private @Nullable Result result;
    private long resultAt;

    public JumpReset() {
        super(ModuleCategory.COMBAT, "Jump Reset", "How well you timed your jump after a hit");
        this.registerSetting(new BooleanSetting(RESULT, "Perfect, Early, Late or Missed", true));
        this.registerSetting(new BooleanSetting(STREAK, "Perfect jumps in a row", true));
        this.registerSetting(new BooleanSetting(DOTS, "A dot for each of the last ten hits", true));
        this.registerSetting(new NumberSetting<Float>(STAYS, "Seconds the result stays", 1.5F, 0.5F, 5.0F, 0.5F));
        this.registerSetting(new BooleanSetting(SOUND, "A sound with the result", false));
        this.registerSetting(new BooleanSetting(PLAYERS_ONLY, "Ignore hits from mobs", false));
        this.registerSetting(new BooleanSetting(BACKGROUND, "Draw the translucent box behind the text", true));
        HudRegistry.register(new Element(this));
    }

    /** The verdict for a jump {@code delta} ticks after the hit, or before it when negative. */
    public static Verdict judge(int delta) {
        if (delta == 0) {
            return Verdict.PERFECT;
        }
        if (Math.abs(delta) > WINDOW) {
            return Verdict.MISSED;
        }
        return delta < 0 ? Verdict.EARLY : Verdict.LATE;
    }

    /** Called on the client thread for every damage event packet. */
    public static void onDamage(ClientboundDamageEventPacket packet) {
        Client client = Client.getInstance();
        JumpReset module = client == null ? null : client.getModule(JumpReset.class);
        Minecraft mc = Minecraft.getInstance();
        if (module == null || !module.isEnabled() || mc.player == null || mc.level == null || packet.entityId() != mc.player.getId()) {
            return;
        }
        // only hits somebody dealt: a fall or fire gives no knockback to reset
        Entity cause = packet.sourceCauseId() < 0 ? null : mc.level.getEntity(packet.sourceCauseId());
        if (cause == null || cause == mc.player
                || module.getBooleanValueFromSettingName(PLAYERS_ONLY) && !(cause instanceof Player)) {
            return;
        }
        // a jump can only reset knockback taken on (or a moment after leaving) the ground
        if (module.tick - module.groundedTick > WINDOW + 1 || module.hitTick >= 0) {
            return;
        }
        // the next player tick is the first one that moves with the knockback
        module.hitTick = module.tick + 1;
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        if (mc.player == null) {
            return;
        }
        this.tick++;
        boolean down = mc.options.keyJump.isDown();
        boolean ground = mc.player.onGround();
        // a press, or a held key on the ground (it jumps this tick)
        if (down && (!this.jumpWasDown || ground)) {
            this.jumps.addLast(this.tick);
        }
        this.jumpWasDown = down;
        if (ground) {
            this.groundedTick = this.tick;
        }
        while (!this.jumps.isEmpty() && this.tick - this.jumps.peekFirst() > WINDOW * 4) {
            this.jumps.removeFirst();
        }
        if (this.hitTick >= 0 && this.tick >= this.hitTick + WINDOW) {
            this.finish();
        }
    }

    private void finish() {
        int delta = Integer.MAX_VALUE;
        for (int jump : this.jumps) {
            int d = jump - this.hitTick;
            if (Math.abs(d) <= WINDOW && (delta == Integer.MAX_VALUE || Math.abs(d) < Math.abs(delta))) {
                delta = d;
            }
        }
        this.hitTick = -1;
        Verdict verdict = delta == Integer.MAX_VALUE ? Verdict.MISSED : judge(delta);
        this.history.addLast(verdict);
        while (this.history.size() > 10) {
            this.history.removeFirst();
        }
        this.streak = verdict == Verdict.PERFECT ? this.streak + 1 : 0;
        String detail = switch (verdict) {
            case PERFECT -> JelloText.t("modtext.jumpreset.sameTick", "same tick as the hit");
            case EARLY -> delta == -1 ? JelloText.t("modtext.jumpreset.tickBefore.one", "{0} tick before the hit", -delta) : JelloText.t("modtext.jumpreset.tickBefore.many", "{0} ticks before the hit", -delta);
            case LATE -> delta == 1 ? JelloText.t("modtext.jumpreset.tickAfter.one", "{0} tick after the hit", delta) : JelloText.t("modtext.jumpreset.tickAfter.many", "{0} ticks after the hit", delta);
            case MISSED -> JelloText.t("modtext.jumpreset.noJump", "no jump");
        };
        this.result = new Result(verdict, detail, new ArrayList<>(this.history), this.streak);
        this.resultAt = System.currentTimeMillis();
        if (this.getBooleanValueFromSettingName(SOUND)) {
            mc.getSoundManager().play(SoundCompat.ui(
                    verdict == Verdict.PERFECT ? SoundEvents.NOTE_BLOCK_PLING.value() : SoundEvents.NOTE_BLOCK_BASS.value(),
                    verdict == Verdict.PERFECT ? 1.6F : 0.8F));
        }
    }

    @Override
    public void onDisable() {
        this.hitTick = -1;
        this.result = null;
        this.jumps.clear();
        this.history.clear();
        this.streak = 0;
    }

    private static final class Element extends BoxElement<Result> {
        private final JumpReset owner;

        Element(JumpReset owner) {
            super(owner, "legit.jump_reset", Anchor.CENTER);
            this.owner = owner;
        }

        @Override
        public int defaultOffsetX() {
            return 0;
        }

        /** Under the crosshair. */
        @Override
        public int defaultOffsetY() {
            return 77;
        }

        @Override
        protected @Nullable Result live() {
            Result result = this.owner.result;
            if (result == null || System.currentTimeMillis() - this.owner.resultAt > this.owner.getNumberValueBySettingName(STAYS) * 1000.0F) {
                return null;
            }
            return result;
        }

        @Override
        protected Result sample() {
            Verdict p = Verdict.PERFECT;
            return new Result(p, JelloText.t("modtext.jumpreset.sameTick", "same tick as the hit"), List.of(p, p, p, Verdict.LATE, p, p, p, Verdict.EARLY, p, p), 4);
        }

        @Override
        protected Size measure(Result result) {
            boolean second = this.owner.getBooleanValueFromSettingName(DOTS) || this.owner.getBooleanValueFromSettingName(STREAK);
            boolean first = this.owner.getBooleanValueFromSettingName(RESULT);
            return new Size(WIDTH, first && second ? HEIGHT : 34);
        }

        @Override
        protected void paint(Result result, Size size) {
            if (this.owner.getBooleanValueFromSettingName(BACKGROUND)) {
                LegitHud.box(0, 0, size.width(), size.height(), 1.0F);
            }
            float y = 6.0F;
            float centre = size.width() / 2.0F;
            if (this.owner.getBooleanValueFromSettingName(RESULT)) {
                float textY = y + (22 - HudUx.height(HudUx.LIGHT18)) / 2.0F;
                int first = HudUx.width(HudUx.LIGHT18, result.verdict().label());
                float x = centre - (first + 8 + HudUx.width(HudUx.LIGHT18, result.detail())) / 2.0F;
                HudUx.text(HudUx.LIGHT18, x, textY, result.verdict().label(), result.verdict().color);
                HudUx.text(HudUx.LIGHT18, x + first + 8, textY, result.detail(), LegitHud.LABEL);
                y += 26.0F;
            }

            boolean dots = this.owner.getBooleanValueFromSettingName(DOTS);
            boolean streak = this.owner.getBooleanValueFromSettingName(STREAK);
            if (!dots && !streak) {
                return;
            }
            String count = streak ? JelloText.t("modtext.jumpreset.inARow", "{0} in a row", result.streak()) : "";
            float dotsWidth = dots ? result.history().size() * 12.0F - 4.0F : 0.0F;
            float countWidth = streak ? HudUx.width(HudUx.LIGHT14, count) : 0.0F;
            float x = centre - (dotsWidth + (dots && streak ? 12.0F : 0.0F) + countWidth) / 2.0F;
            if (dots) {
                for (Verdict verdict : result.history()) {
                    HudUx.round(x, y + 4.0F, 8.0F, 8.0F, 0.0F, verdict.color);
                    x += 12.0F;
                }
                x += streak ? 8.0F : 0.0F;
            }
            if (streak) {
                HudUx.text(HudUx.LIGHT14, x, y + (16 - HudUx.height(HudUx.LIGHT14)) / 2.0F, count, LegitHud.DETAIL);
            }
        }
    }
}
