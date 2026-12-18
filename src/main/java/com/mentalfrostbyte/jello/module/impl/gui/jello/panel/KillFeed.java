package com.mentalfrostbyte.jello.module.impl.gui.jello.panel;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.hud.HudState;
import com.mentalfrostbyte.jello.hud.SigmaHudElement;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.gui.jello.ActiveMods;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;

/** Recent kills under ActiveMods, and a card with your kills, deaths, ratio and streak. */
public class KillFeed extends PanelModule {
    private static final float LINE = 34.0F;
    private static final float PILL = 28.0F;
    private static final float TEXT = 17.0F;
    private static final float STATS_WIDTH = 232.0F;
    private static final float STATS_HEIGHT = 92.0F;
    /** Where the feed starts when ActiveMods leaves room. */
    private static final int TOP = 224;
    /** Lines of room kept between the feed's top and the stats card. */
    private static final int RESERVED = 4;

    public KillFeed() {
        super(ModuleCategory.GUI, "Kill Feed", "Recent kills, and your kills and deaths", "jello.killfeed");
        this.registerSetting(new BooleanSetting("Everyone's kills", "Lists other players' deaths too", true));
        this.registerSetting(new NumberSetting<Float>("Stays for", "Seconds a line stays", 6.0F, 2.0F, 30.0F, 1.0F));
        this.registerSetting(new NumberSetting<Float>("Most lines", "The most lines at once", 5.0F, 1.0F, 10.0F, 1.0F));
        this.registerSetting(new BooleanSetting("Stats card", "Shows your kills and deaths", true));
        this.registerSetting(new ModeSetting("Reset stats", "When the counts start again", 0, "On join", "Never"));
        KillTracker.start();
        HudRegistry.register(new Stats(this));
    }

    @Override
    protected SigmaHudElement.Anchor anchor() {
        return SigmaHudElement.Anchor.TOP_RIGHT;
    }

    @Override
    protected int offsetX() {
        return 10;
    }

    /** Under ActiveMods, moving down as that list grows. */
    @Override
    protected int offsetY() {
        ActiveMods activeMods = (ActiveMods) Client.getInstance().moduleManager.getModuleByClass(ActiveMods.class);
        return Math.max(TOP, activeMods == null ? 0 : activeMods.listBottom() + 12);
    }

    /** The lines to show now, oldest first. */
    private List<KillTracker.Death> lines(boolean preview) {
        if (preview) {
            long now = System.currentTimeMillis();
            String me = mc.player == null ? JelloText.t("modtext.killfeed.you", "You") : mc.player.getScoreboardName();
            return List.of(new KillTracker.Death(me, new ItemStack(Items.DIAMOND_SWORD), "Blaze_77", true, now),
                    new KillTracker.Death("OakTree", new ItemStack(Items.BOW), "miro", false, now),
                    new KillTracker.Death(JelloText.t("modtext.killfeed.causeVoid", "void"), ItemStack.EMPTY, "Pixel", false, now));
        }
        KillTracker.resetOnJoin = "On join".equals(this.getStringSettingValueByName("Reset stats"));
        long oldest = System.currentTimeMillis() - (long) (this.getNumberValueBySettingName("Stays for") * 1000.0F);
        boolean everyone = this.getBooleanValueFromSettingName("Everyone's kills");
        List<KillTracker.Death> lines = new ArrayList<>();
        for (KillTracker.Death death : KillTracker.feed()) {
            if (death.at() >= oldest && (everyone || death.mine())) {
                lines.add(death);
            }
        }
        int most = (int) this.getNumberValueBySettingName("Most lines");
        return lines.size() > most ? lines.subList(lines.size() - most, lines.size()) : lines;
    }

    @Override
    protected boolean hasContent() {
        return !this.lines(false).isEmpty();
    }

    private static float width(KillTracker.Death death) {
        return 12.0F + Panels.strongWidth(death.killer(), TEXT) + 40.0F + Panels.strongWidth(death.victim(), TEXT) + 12.0F;
    }

    @Override
    protected SigmaHudElement.Size measure(boolean preview) {
        List<KillTracker.Death> lines = this.lines(preview);
        float width = 160.0F;
        for (KillTracker.Death death : lines) {
            width = Math.max(width, width(death));
        }
        return new SigmaHudElement.Size(Math.round(width), Math.round(Math.max(1, lines.size()) * LINE - (LINE - PILL)));
    }

    @Override
    protected void draw(boolean preview) {
        List<KillTracker.Death> lines = this.lines(preview);
        float right = this.measure(preview).width();
        float stays = this.getNumberValueBySettingName("Stays for") * 1000.0F;
        long now = System.currentTimeMillis();
        float y = 0.0F;
        for (KillTracker.Death death : lines) {
            // the last second fades out
            float alpha = preview ? 1.0F : Math.max(0.15F, Math.min(1.0F, (stays - (now - death.at())) / 1000.0F));
            this.line(death, right, y, alpha);
            y += LINE;
        }
    }

    private void line(KillTracker.Death death, float right, float y, float alpha) {
        float width = width(death);
        float x = right - width;
        HudUx.canvas().push();
        HudUx.canvas().opacity(alpha);
        Panels.card(x, y, width, PILL);
        if (death.mine()) {
            HudUx.roundStroke(x, y, width, PILL, 0.0F, 1.0F, Panels.accent());
        }
        float textY = y + (PILL - Panels.lineHeight(TEXT)) / 2.0F;
        int killerColour = Panels.white(0.95F);
        if (death.mine()) {
            Panels.strong(x + 12.0F, textY, death.killer(), TEXT, killerColour);
        } else {
            Panels.text(x + 12.0F, textY, death.killer(), TEXT, killerColour);
        }
        float icon = x + 12.0F + Panels.strongWidth(death.killer(), TEXT) + 12.0F;
        if (death.weapon().isEmpty()) {
            Panels.text(icon + 2.0F, textY, "✕", 15.0F, Panels.white(0.7F));
        } else {
            HudUx.item(death.weapon(), icon, y + 6.0F, 16.0F);
        }
        Panels.right(right - 12.0F, textY, death.victim(), TEXT, Panels.white(0.95F));
        HudUx.canvas().pop();
    }

    /** The session card under the feed: its own HUD element, so it moves on its own. */
    private static final class Stats implements SigmaHudElement {
        private final KillFeed module;

        private Stats(KillFeed module) {
            this.module = module;
        }

        @Override
        public String id() {
            return "jello.killstats";
        }

        @Override
        public String displayName() {
            return JelloText.t("modtext.killfeed.statsName", "Kill stats");
        }

        @Override
        public Anchor defaultAnchor() {
            return Anchor.TOP_RIGHT;
        }

        @Override
        public int defaultOffsetY() {
            int lines = Math.max(RESERVED, this.module.isEnabled() ? this.module.lines(false).size() : 0);
            return this.module.offsetY() + Math.round(lines * LINE) + 8;
        }

        @Override
        public boolean isVisible() {
            return this.module.isEnabled() && this.module.getBooleanValueFromSettingName("Stats card");
        }

        @Override
        public boolean hideInDebug() {
            return true;
        }

        @Override
        public Size size() {
            return new Size(Math.round(STATS_WIDTH), Math.round(STATS_HEIGHT));
        }

        @Override
        public void render(float partialTicks) {
            if (!HudState.isHudHidden()) {
                HudUx.frame(Stats::draw);
            }
        }

        private static void draw() {
            Panels.card(0.0F, 0.0F, STATS_WIDTH, STATS_HEIGHT);
            Panels.text(12.0F, 7.0F, JelloText.t("modtext.killfeed.session", "This session"), 16.0F, Panels.white(0.7F));
            Panels.right(STATS_WIDTH - 12.0F, 7.0F, JelloText.t("modtext.killfeed.minutes", "{0} min", KillTracker.minutes()), 16.0F, Panels.white(0.5F));
            int kills = KillTracker.kills();
            int deaths = KillTracker.deaths();
            String ratio = deaths == 0 ? Integer.toString(kills) : String.format(java.util.Locale.ROOT, "%.1f", (float) kills / deaths);
            String[][] columns = {{Integer.toString(kills), JelloText.t("modtext.killfeed.kills", "Kills")}, {Integer.toString(deaths), JelloText.t("modtext.killfeed.deaths", "Deaths")}, {ratio, JelloText.t("modtext.killfeed.kd", "K/D")},
                    {Integer.toString(KillTracker.streak()), JelloText.t("modtext.killfeed.streak", "Streak")}};
            float column = (STATS_WIDTH - 24.0F) / columns.length;
            for (int i = 0; i < columns.length; i++) {
                float centre = 12.0F + column * i + column / 2.0F;
                Panels.strongCentre(centre, 34.0F, columns[i][0], 24.0F, Panels.white(0.95F));
                Panels.centre(centre, 66.0F, columns[i][1], 13.0F, Panels.white(0.6F));
            }
        }
    }
}
