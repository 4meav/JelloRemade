package com.mentalfrostbyte.jello.network.ui;

import com.mentalfrostbyte.jello.gui.impl.jello.hub.HubPage;
import com.mentalfrostbyte.jello.gui.impl.jello.hub.JelloHub;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.i18n.JelloNumbers;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.network.ServerLocks;
import com.mentalfrostbyte.jello.network.ServerRules;
import com.mentalfrostbyte.jello.network.ServerRulesView;
import com.mentalfrostbyte.jello.network.ServerRulesView.Mod;
import com.mentalfrostbyte.jello.network.ServerRulesView.Row;
import com.mentalfrostbyte.jello.network.ServerRulesView.Sections;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.input.Ui6Input;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Controls;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Icon;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Scroll;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6TextField;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6TextModel;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import com.mojang.blaze3d.Blaze3D;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

import java.net.URI;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The Server rules page (boards ServersJ6 and ServersJ5): every server on file on the left, and on the right what the
 * selected one's own rules say about each Jello Legit module, with its party positions switch. Opened from Jello
 * Settings and from a server's panel in Jello Multiplayer; it starts on the server it was opened for. A server not on file
 * gets a row of its own at the top. Drawn by UI 6 in either style; positions are the board's pixels.
 */
public final class ServerRulesScreen extends NetScreen {
    private static final float WIDTH = 1094.0F;
    private static final float HEIGHT = 640.0F;
    private static final float PAD = 27.0F;
    private static final float LIST_W = 373.0F;
    private static final float DETAIL_X = 449.0F;
    private static final float DETAIL_W = 618.0F;
    private static final float ROW_H = 36.7F;
    private static final float MOD_ROW = 20.0F;
    private static final int COLUMN_ROWS = 11;
    private static final int WIDE_ROWS = 6;
    private static final String EXTRA = "";

    private final Screen parent;
    private final @Nullable String address;
    /** The host it was opened for when no server on file matches it; null when there is none. */
    private final @Nullable String extraHost;
    private final Ui6TextModel search = new Ui6TextModel().maxLength(32);
    private String selected;
    private int filter = 1;
    private final Set<String> expanded = new HashSet<>();
    private List<Mod> mods = List.of();
    private final Map<String, Sections> counts = new HashMap<>();
    private long builtAt;

    /** {@code address}: the server to start on (a saved server or the one you are playing on), or null for the first. */
    public ServerRulesScreen(@Nullable String address, Screen parent) {
        super("Server rules", 1160.0F, 680.0F);
        this.parent = parent;
        this.address = address == null || address.isBlank() ? null : address;
        ServerRules.Server server = this.address == null ? null : ServerRules.server(this.address);
        this.extraHost = this.address != null && server == null ? ServerRules.host(this.address) : null;
        List<ServerRules.Server> all = ServerRules.book().servers;
        this.selected = server != null ? server.id() : this.extraHost != null ? EXTRA : all.isEmpty() ? EXTRA : all.get(0).id();
    }

    /** The page for the server you are on now, or the first one on file. */
    public static ServerRulesScreen here(Screen parent) {
        net.minecraft.client.multiplayer.ServerData data = Minecraft.getInstance().getCurrentServer();
        return new ServerRulesScreen(data == null ? null : data.ip, parent);
    }

    private static boolean legit() {
        return Client.getInstance().clientMode == ClientMode.LEGIT;
    }

    /** Opened from the Jello Hub's settings it stays in the hub, a page of theirs. */
    @Override
    public @Nullable HubPage hubPage() {
        return JelloHub.content(this.parent) != null ? HubPage.SETTINGS : null;
    }

    @Override
    public String hubTitle() {
        return JelloText.t("orbit.rules.title", "Server rules");
    }

    @Override
    public String hubBackLabel() {
        return JelloText.t("settings.servers", "Servers and proxies");
    }

    @Override
    public void hubBack() {
        this.onClose();
    }

    @Override
    protected float pageScale() {
        return JelloHub.PANE_H / (HEIGHT - 26.0F);
    }

    @Override
    protected void paintPage(NetStyle.Ui ui, JelloHub.Pane pane) {
        refresh();
        content(ui, Math.round(pane.x() - 14.0F), Math.round(pane.y() - 24.0F));
    }

    @Override
    public void onClose() {
        this.minecraft.gui.setScreen(this.parent);
    }

    // ------------------------------------------------------------------------------------------------ data

    /** The modules the rules talk about, with the names and on states of this mode; rebuilt twice a second. */
    private void refresh() {
        long now = System.currentTimeMillis();
        if (now - this.builtAt < 500L) {
            return;
        }

        this.builtAt = now;
        ServerRules.Book book = ServerRules.book();
        Map<String, Module> loaded = new HashMap<>();
        if (Client.getInstance().moduleManager != null) {
            for (Module module : Client.getInstance().moduleManager.getModules()) {
                loaded.put(module.getClass().getSimpleName(), module);
            }
        }

        boolean legit = legit();
        List<String> classes = new ArrayList<>(book.groupOf.keySet());
        for (String cls : book.allowOnly) {
            if (!classes.contains(cls)) {
                classes.add(cls);
            }
        }

        List<Mod> out = new ArrayList<>();
        for (String cls : classes) {
            Module module = loaded.get(cls);
            if (legit && module == null) {
                continue; // a plugin's or another mode's module
            }

            String name = module != null ? module.getName() : ServerRulesView.readable(cls);
            boolean on = legit && module != null && (module.isEnabled() || ServerLocks.wanted(module));
            out.add(new Mod(cls, name, on));
        }

        this.mods = out;
        this.counts.clear();
        LocalDate today = LocalDate.now();
        for (ServerRules.Server server : book.servers) {
            this.counts.put(server.id(), ServerRulesView.sections(book, server, out, today, legit));
        }
    }

    private ServerRules.@Nullable Server selectedServer() {
        for (ServerRules.Server server : ServerRules.book().servers) {
            if (server.id().equals(this.selected)) {
                return server;
            }
        }

        return null;
    }

    private void select(String id) {
        if (!id.equals(this.selected)) {
            this.selected = id;
            this.expanded.clear();
            Ui6Scroll.of(kit(), "rules.detail").scrollTo(0.0F);
        }
    }

    // ------------------------------------------------------------------------------------------------ drawing

    @Override
    protected void paint(NetStyle.Ui ui, float width, float height) {
        refresh();
        Ui6Canvas c = ui.c();
        c.glass(0.0F, 0.0F, width, height, 0.0F, NetStyle.backdrop(false));
        float x = Math.round((width - WIDTH) / 2.0F);
        float y = Math.round((height - HEIGHT) / 2.0F);
        c.shadow(x, y, WIDTH, HEIGHT, NetStyle.cardRadius() * 1.6F, NetStyle.panelShadow());
        c.roundRect(x, y, WIDTH, HEIGHT, NetStyle.cardRadius() * 1.6F, NetStyle.white());

        content(ui, x, y);
    }

    private void content(NetStyle.Ui ui, float x, float y) {
        Ui6Canvas c = ui.c();
        NetStyle.line(c, NetStyle.medium(), JelloText.t("orbit.rules.kicker", "JELLO LEGIT · SERVER RULES"), x + PAD, y + 28.0F, 9.5F, NetStyle.accentInk());
        String about = legit() ? JelloText.t("orbit.rules.about", "What each server's own rules say about Jello Legit's modules. Pins show party positions.")
                : JelloText.t("orbit.rules.aboutJello", "What each server's own rules say about Jello Legit's modules. Pins show party positions. In Jello mode only party positions follow them.");
        NetStyle.line(c, NetStyle.body(), about, x + PAD, y + 42.0F, 10.7F, NetStyle.sub());

        drawList(ui, x + PAD, y);
        c.rect(x + 424.0F, y + 61.0F, 1.0F, HEIGHT - 101.0F, NetStyle.divider());
        ServerRules.Server server = selectedServer();
        if (server != null) {
            drawServer(ui, server, x + DETAIL_X, y);
        } else if (this.extraHost != null) {
            drawUnknown(ui, this.extraHost, x + DETAIL_X, y);
        }
    }

    // ------------------------------------------------------------------------------------------------ the list

    private void drawList(NetStyle.Ui ui, float x, float y) {
        Ui6Canvas c = ui.c();
        if (Ui6TextField.draw(kit(), "rules.search", this.search, x, y + 61.0F, LIST_W, 28.0F, JelloText.t("orbit.rules.search", "Search servers"),
                Ui6Icon.SEARCH)) {
            Ui6Scroll.of(kit(), "rules.list").scrollTo(0.0F);
        }

        List<ServerRules.Server> shown = new ArrayList<>();
        for (ServerRules.Server server : ServerRules.book().servers) {
            if (ServerRulesView.matches(server, this.search.text())) {
                shown.add(server);
            }
        }

        boolean extra = this.extraHost != null && (this.search.text().isBlank() || this.extraHost.contains(this.search.text().trim()));
        float top = y + 96.0F;
        float height = HEIGHT - 96.0F - 44.0F;
        float content = (shown.size() + (extra ? 1 : 0)) * ROW_H;
        Ui6Scroll scroll = Ui6Scroll.of(kit(), "rules.list");
        float rowY = top - scroll.begin(kit(), "rules.list", x - 4.0F, top, LIST_W + 8.0F, height, content);
        if (extra) {
            drawListRow(ui, EXTRA, this.extraHost, JelloText.t("orbit.rules.notOnFile", "Not on file"), x, rowY, top, height, null, ServerRules.Kind.UNCLEAR);
            rowY += ROW_H;
        }

        for (ServerRules.Server server : shown) {
            drawListRow(ui, server.id(), server.name(), String.join(", ", server.hosts()), x, rowY, top, height, server,
                    party(server).kind());
            rowY += ROW_H;
        }

        if (shown.isEmpty() && !extra) {
            NetStyle.line(c, NetStyle.body(), JelloText.t("orbit.rules.noMatch", "No server on file matches"), x + 14.0F, top + 18.0F, 11.0F, NetStyle.sub());
        }

        scroll.end(kit());
        int servers = ServerRules.book().servers.size();
        String foot = legit() ? JelloText.t("orbit.rules.footLegit", "{0} servers on file · counts are for the mods you have on", servers)
                : JelloText.t("orbit.rules.footAll", "{0} servers on file · counts are for all Jello Legit modules", servers);
        NetStyle.line(c, NetStyle.body(), foot, x + 10.0F, y + HEIGHT - 28.0F, 9.5F, NetStyle.sub());
    }

    private void drawListRow(NetStyle.Ui ui, String id, String name, String hosts, float x, float y, float top, float height,
                             ServerRules.@Nullable Server server, ServerRules.Kind party) {
        if (y + ROW_H < top || y > top + height) {
            return;
        }

        Ui6Canvas c = ui.c();
        boolean selected = id.equals(this.selected);
        Ui6Input.State state = ui.widget("rules.row." + id, x, y, LIST_W, ROW_H - 1.0F);
        float hover = ui.hover("rules.row." + id, state.hovered());
        float radius = NetStyle.buttonRadius(ROW_H);
        if (selected) {
            c.roundRect(x, y, LIST_W, ROW_H - 1.0F, radius, NetStyle.accentWash());
            c.push();
            c.clip(x, y, 2.0F, ROW_H - 1.0F);
            c.roundRect(x, y, LIST_W, ROW_H - 1.0F, radius, NetStyle.accent());
            c.pop();
        } else if (hover > 0.01F) {
            c.roundRect(x, y, LIST_W, ROW_H - 1.0F, radius, Ui6Color.withAlpha(NetStyle.soft(), hover));
        }

        if (state.clicked()) {
            select(id);
        }

        float cy = y + (ROW_H - 1.0F) / 2.0F;
        float avatar = 25.0F;
        c.roundRect(x + 10.0F, cy - avatar / 2.0F, avatar, avatar, NetStyle.avatarRadius(avatar), NetStyle.soft());
        NetStyle.line(c, NetStyle.medium(), name.substring(0, 1).toUpperCase(Locale.ROOT), x + 10.0F + avatar / 2.0F, cy,
                11.0F, NetStyle.sub(), Ui6Canvas.Align.CENTER);

        // Chips, right to left, before the party pin.
        float right = x + LIST_W - 30.0F;
        NetIcons.PIN.draw(c, right + 10.0F, cy - 6.5F, 13.0F, switch (party) {
            case ALLOWED -> NetStyle.accent();
            case BANNED -> NetStyle.divider();
            default -> NetStyle.sub();
        });
        if (server == null) {
            right = chip(c, JelloText.t("orbit.rules.noRules", "No rules on file"), right, cy, NetStyle.soft(), NetStyle.sub());
        } else if (server.unchecked()) {
            right = chip(c, JelloText.t("orbit.rules.notChecked", "Rules not checked"), right, cy, NetStyle.soft(), NetStyle.sub());
        } else {
            Sections s = this.counts.get(server.id());
            if (s != null && !s.unclear().isEmpty()) {
                right = chip(c, JelloText.t("orbit.rules.unclear", "{0} unclear", s.unclear().size()), right, cy, warnWash(), warnInk());
            }

            if (s != null && !s.off().isEmpty()) {
                right = chip(c, JelloText.t("orbit.rules.off", "{0} off", s.off().size()), right, cy, NetStyle.dangerWash(), NetStyle.danger());
            }
        }

        float textW = right - (x + 44.0F) - 6.0F;
        NetStyle.line(c, NetStyle.medium(), c.fit(NetStyle.medium(), name, NetStyle.size(12.0F), textW), x + 44.0F, cy - 7.0F,
                12.0F, NetStyle.text());
        NetStyle.line(c, NetStyle.body(), c.fit(NetStyle.body(), hosts, NetStyle.size(9.5F), textW), x + 44.0F, cy + 8.0F,
                9.5F, NetStyle.sub());
    }

    /** A small filled chip whose right edge is {@code right}; returns where the next one ends. */
    private static float chip(Ui6Canvas c, String text, float right, float cy, int fill, int ink) {
        float w = NetStyle.width(c, NetStyle.medium(), text, 9.5F) + 12.0F;
        float h = 16.0F;
        c.roundRect(right - w, cy - h / 2.0F, w, h, NetStyle.chipRadius(h), fill);
        NetStyle.line(c, NetStyle.medium(), text, right - w / 2.0F, cy, 9.5F, ink, Ui6Canvas.Align.CENTER);
        return right - w - 5.0F;
    }

    private static int warnWash() {
        return Ui6Color.lerp(NetStyle.white(), NetStyle.warning(), 0.14F) | 0xFF000000;
    }

    private static int warnInk() {
        return Ui6Color.darken(NetStyle.warning(), 0.35F);
    }

    // ------------------------------------------------------------------------------------------------ one server

    private record Party(ServerRules.Kind kind, String why) {
    }

    private static Party party(ServerRules.Server server) {
        ServerRules.Verdict v = server.rules().get(ServerRules.book().partyGroup);
        if (server.unchecked() || v == null) {
            return new Party(ServerRules.Kind.UNCLEAR, server.unchecked() ? JelloText.t("orbit.rules.notRead", "Its rules were not read") : JelloText.t("orbit.rules.verdict.dontSay", "Its rules don't say"));
        }

        return new Party(v.kind(), v.why());
    }

    private void drawServer(NetStyle.Ui ui, ServerRules.Server server, float x, float y) {
        Ui6Canvas c = ui.c();
        boolean legit = legit();
        LocalDate today = LocalDate.now();
        ServerRules.Book book = ServerRules.book();
        Sections all = ServerRulesView.sections(book, server, this.mods, today, false);

        float titleRight = x + DETAIL_W;
        if (legit && !server.unchecked()) {
            float segW = 150.0F;
            int count = all.total();
            this.filter = Ui6Controls.segmented(kit(), "rules.filter", new String[]{JelloText.t("orbit.rules.modsIUse", "Mods I use"), JelloText.t("orbit.rules.all", "All {0}", count)}, this.filter,
                    titleRight - segW, y + 62.0F, segW, 23.0F);
            titleRight -= segW + 12.0F;
        }

        NetStyle.line(c, NetStyle.medium(), c.fit(NetStyle.medium(), server.name(), NetStyle.size(22.0F), titleRight - x), x,
                y + 74.0F, 22.0F, NetStyle.text());
        float mx = x;
        String meta = String.join(", ", server.hosts()) + " · "
                + (server.unchecked() ? JelloText.t("orbit.rules.metaUnchecked", "rules not checked") : JelloText.t("orbit.rules.metaChecked", "rules checked {0}", JelloNumbers.date(server.checked())));
        mx += NetStyle.line(c, NetStyle.body(), meta, mx, y + 96.0F, 10.5F, NetStyle.sub());
        if (!server.sources().isEmpty()) {
            mx += NetStyle.line(c, NetStyle.body(), " · ", mx, y + 96.0F, 10.5F, NetStyle.sub());
            ServerRules.Source source = server.sources().get(0);
            // The page's own name, without the research's note in brackets.
            String name = source.title().contains(" (") ? source.title().substring(0, source.title().indexOf(" (")) : source.title();
            String title = c.fit(NetStyle.body(), name, NetStyle.size(10.5F), x + DETAIL_W - mx - 16.0F);
            link(ui, "rules.source", title, mx, y + 96.0F, 10.5F, source.url(), true);
        }

        float py = y + 116.0F;
        for (String line : c.wrap(NetStyle.body(), server.policy(), NetStyle.size(11.0F), DETAIL_W, 2)) {
            NetStyle.line(c, NetStyle.body(), line, x, py, 11.0F, NetStyle.bodyText());
            py += 15.0F;
        }

        String warning = null;
        if (server.wholeClient() != null && legit) {
            warning = JelloText.t("orbit.rules.wholeClient", "{0} may judge the whole client: {1}", server.name(), Character.toLowerCase(server.wholeClient().charAt(0))
                    + server.wholeClient().substring(1));
        } else if (!server.unchecked() && book.stale(server, today)) {
            warning = JelloText.t("orbit.rules.stale", "Rules checked over six months ago: they only warn until they are checked again.");
        }
        if (warning != null) {
            NetIcons.ALERT.draw(c, x, py - 6.0F, 12.0F, warnInk());
            NetStyle.line(c, NetStyle.body(), c.fit(NetStyle.body(), warning, NetStyle.size(10.5F), DETAIL_W - 18.0F), x + 18.0F,
                    py, 10.5F, warnInk());
            py += 15.0F;
        }

        float cardY = Math.max(y + 135.0F, py + 2.0F);
        float top = cardY + drawParty(ui, server, x, cardY) + 9.0F;
        float height = y + HEIGHT - 24.0F - top;
        if (server.unchecked()) {
            drawUnread(ui, server, x, top);
            return;
        }

        Sections s = legit && this.filter == 0 ? ServerRulesView.sections(book, server, this.mods, today, true) : all;
        drawSections(ui, server, s, x, top, height);
    }

    /** The card's height: its line may take a second row. */
    private float drawParty(NetStyle.Ui ui, ServerRules.Server server, float x, float y) {
        Party party = party(server);
        String sub = switch (party.kind()) {
            case BANNED -> JelloText.t("orbit.rules.partyLocked", "Locked off: {0}. The same entry locks the party panel's switch.", lower(party.why()));
            case ALLOWED -> JelloText.t("orbit.rules.partyAllowed", "Its rules allow them ({0}). Turn them on or off here.", lower(party.why()));
            default -> JelloText.t("orbit.rules.partyUp", "{0}: it's up to you.", party.why());
        };
        return drawPartyCard(ui, x, y, party.kind() == ServerRules.Kind.BANNED, sub, server.hosts().get(0));
    }

    private float drawPartyCard(NetStyle.Ui ui, float x, float y, boolean locked, String sub, String host) {
        Ui6Canvas c = ui.c();
        float tw = Ui6Controls.toggleWidth();
        float th = Ui6Controls.toggleHeight();
        float textW = DETAIL_W - 36.0F - tw - 24.0F;
        List<String> lines = c.wrap(NetStyle.body(), sub, NetStyle.size(9.7F), textW, 2);
        float h = 41.0F + 13.0F * (lines.size() - 1);
        c.roundRect(x, y, DETAIL_W, h, NetStyle.buttonRadius(h), NetStyle.soft());
        NetIcons.PIN.draw(c, x + 12.0F, y + h / 2.0F - 7.0F, 14.0F, locked ? NetStyle.sub() : NetStyle.accent());
        NetStyle.line(c, NetStyle.medium(), JelloText.t("orbit.friends.positionsHere", "Party positions here"), x + 36.0F, y + 13.0F, 11.5F,
                locked ? NetStyle.sub() : NetStyle.text());
        for (int i = 0; i < lines.size(); i++) {
            NetStyle.line(c, NetStyle.body(), lines.get(i), x + 36.0F, y + 28.0F + 13.0F * i, 9.7F, NetStyle.sub());
        }

        float tx = x + DETAIL_W - tw - 14.0F;
        float ty = y + (h - th) / 2.0F;
        if (locked) {
            // Off, and not for changing: a greyed switch.
            c.roundRect(tx, ty, tw, th, th / 2.0F, NetStyle.softHover());
            c.circle(tx + th / 2.0F, ty + th / 2.0F, th * 0.4F, NetStyle.white());
        } else {
            boolean allowed = ServerRules.allowsPosition(host);
            if (Ui6Controls.toggle(kit(), "rules.party." + host, allowed, tx, ty) != allowed) {
                ServerRules.setAllowsPosition(host, !allowed);
            }
        }

        return h;
    }

    private void drawSections(NetStyle.Ui ui, ServerRules.Server server, Sections s, float x, float top, float height) {
        Ui6Canvas c = ui.c();
        float colW = 300.0F;
        float right = x + DETAIL_W - colW;
        boolean openOff = this.expanded.contains("off");
        boolean openAllowed = this.expanded.contains("allowed");
        boolean openUnclear = this.expanded.contains("unclear");
        float columns = 26.0F + Math.max(rowsHeight(s.off().size(), COLUMN_ROWS, openOff),
                rowsHeight(s.allowed().size(), COLUMN_ROWS, openAllowed));
        float wide = s.unclear().isEmpty() ? 0.0F : 16.0F + 26.0F + rowsHeight(s.unclear().size(), WIDE_ROWS, openUnclear);
        float content = columns + wide + (server.sources().isEmpty() ? 0.0F : 36.0F) + 8.0F;

        Ui6Scroll scroll = Ui6Scroll.of(kit(), "rules.detail");
        float y = top + 6.0F - scroll.begin(kit(), "rules.detail", x - 6.0F, top, DETAIL_W + 12.0F, height, content);
        heading(c, NetIcons.LOCK, NetStyle.danger(), JelloText.t("orbit.rules.offHere", "Off here"), s.off().size(), x, y + 8.0F);
        heading(c, NetIcons.CHECK, NetStyle.online(), JelloText.t("orbit.rules.allowed", "Allowed"), s.allowed().size(), right, y + 8.0F);
        rows(ui, "off", s.off(), COLUMN_ROWS, openOff, x, y + 26.0F, colW);
        rows(ui, "allowed", s.allowed(), COLUMN_ROWS, openAllowed, right, y + 26.0F, colW);
        y = y + columns;
        if (!s.unclear().isEmpty()) {
            y += 16.0F;
            heading(c, NetIcons.ALERT, warnInk(), JelloText.t("orbit.rules.notCovered", "Not covered by its rules"), s.unclear().size(), x, y + 8.0F);
            rows(ui, "unclear", s.unclear(), WIDE_ROWS, openUnclear, x, y + 26.0F, DETAIL_W);
            y += 26.0F + rowsHeight(s.unclear().size(), WIDE_ROWS, openUnclear);
        }

        if (!server.sources().isEmpty()) {
            y += 20.0F;
            float lx = x + NetStyle.line(c, NetStyle.body(), JelloText.t("orbit.rules.lookWrong", "Rules look wrong? "), x, y, 10.5F, NetStyle.sub());
            link(ui, "rules.report", JelloText.t("orbit.rules.openPage", "Open {0}'s rules page", server.name()), lx, y, 10.5F, server.sources().get(0).url(), false);
        }

        scroll.end(kit());
    }

    /** Rows shown: all when open or when only one more would hide behind the link, else {@code limit}. */
    private static int shownRows(int size, int limit, boolean open) {
        return open || size <= limit + 1 ? size : limit;
    }

    /** "N more" when rows are hidden, "Show fewer" when they were opened. */
    private static boolean hasLink(int size, int limit, boolean open) {
        return size > limit + 1;
    }

    private static float rowsHeight(int size, int limit, boolean open) {
        return Math.max(1, shownRows(size, limit, open)) * MOD_ROW + (hasLink(size, limit, open) ? MOD_ROW : 0.0F);
    }

    private static void heading(Ui6Canvas c, NetIcons icon, int color, String title, int count, float x, float cy) {
        icon.draw(c, x, cy - 6.5F, 13.0F, color);
        float w = NetStyle.line(c, NetStyle.medium(), title, x + 19.0F, cy, 12.0F, NetStyle.text());
        if (count >= 0) {
            NetStyle.line(c, NetStyle.body(), String.valueOf(count), x + 19.0F + w + 5.0F, cy, 10.5F, NetStyle.sub());
        }
    }

    /** Draws a section's rows and its "N more" / "Show fewer" link. */
    private void rows(NetStyle.Ui ui, String key, List<Row> rows, int limit, boolean open, float x, float y, float w) {
        Ui6Canvas c = ui.c();
        if (rows.isEmpty()) {
            NetStyle.line(c, NetStyle.body(), JelloText.t("orbit.rules.none", "None"), x, y + MOD_ROW / 2.0F, 10.5F, NetStyle.sub());
            return;
        }

        int shown = shownRows(rows.size(), limit, open);
        for (int i = 0; i < shown; i++) {
            Row row = rows.get(i);
            float cy = y + MOD_ROW / 2.0F;
            float nameW = NetStyle.line(c, NetStyle.medium(), c.fit(NetStyle.medium(), row.mod().name(), NetStyle.size(11.3F), w * 0.5F),
                    x, cy, 11.3F, NetStyle.text());
            float after = x + nameW + 6.0F;
            if (row.mod().on()) {
                String on = JelloText.t("orbit.rules.on", "on");
                float cw = NetStyle.width(c, NetStyle.medium(), on, 8.5F) + 10.0F;
                c.roundRect(after, cy - 6.5F, cw, 13.0F, NetStyle.chipRadius(13.0F), NetStyle.accentWash());
                NetStyle.line(c, NetStyle.medium(), on, after + cw / 2.0F, cy, 8.5F, NetStyle.accentInk(), Ui6Canvas.Align.CENTER);
                after += cw + 6.0F;
            }

            String why = row.verdict().stale() ? JelloText.t("orbit.rules.mayHaveChanged", "Rules may have changed: {0}", lower(row.verdict().why())) : row.verdict().why();
            NetStyle.line(c, NetStyle.body(), c.fit(NetStyle.body(), why, NetStyle.size(9.7F), x + w - after - 4.0F), x + w, cy,
                    9.7F, NetStyle.sub(), Ui6Canvas.Align.RIGHT);
            c.rect(x, y + MOD_ROW - 0.5F, w, 0.7F, NetStyle.divider());
            y += MOD_ROW;
        }

        if (hasLink(rows.size(), limit, open)) {
            String label = open ? JelloText.t("orbit.rules.showFewer", "Show fewer") : JelloText.t("orbit.rules.more", "{0} more", rows.size() - shown);
            Ui6Input.State state = ui.widget("rules.more." + key, x, y + 2.0F, NetStyle.width(c, NetStyle.medium(), label, 10.5F) + 4.0F,
                    MOD_ROW - 4.0F);
            NetStyle.line(c, NetStyle.medium(), label, x, y + MOD_ROW / 2.0F, 10.5F,
                    Ui6Color.lerp(NetStyle.accentInk(), NetStyle.text(), ui.hover("rules.more." + key, state.hovered()) * 0.4F));
            if (state.clicked()) {
                if (open) {
                    this.expanded.remove(key);
                } else {
                    this.expanded.add(key);
                }
            }
        }
    }

    /** A server whose rules were not read: nothing turns off there but what only works where rules allow it. */
    private void drawUnread(NetStyle.Ui ui, ServerRules.Server server, float x, float y) {
        Ui6Canvas c = ui.c();
        y += 8.0F;
        heading(c, NetIcons.ALERT, NetStyle.sub(), JelloText.t("orbit.rules.notChecked", "Rules not checked"), -1, x, y);
        String text = JelloText.t("orbit.rules.unreadBody", "{0}'s rules on client mods were not read, so Jello Legit turns nothing off there. Surround stays off: it only works where a server's rules allow it. Check its own rules before you play.", server.name());
        float ly = y + 22.0F;
        for (String line : c.wrap(NetStyle.body(), text, NetStyle.size(11.0F), DETAIL_W, 3)) {
            NetStyle.line(c, NetStyle.body(), line, x, ly, 11.0F, NetStyle.bodyText());
            ly += 16.0F;
        }
    }

    /** The server it was opened for, when none on file matches it. */
    private void drawUnknown(NetStyle.Ui ui, String host, float x, float y) {
        Ui6Canvas c = ui.c();
        NetStyle.line(c, NetStyle.medium(), c.fit(NetStyle.medium(), host, NetStyle.size(22.0F), DETAIL_W), x, y + 74.0F, 22.0F,
                NetStyle.text());
        NetStyle.line(c, NetStyle.body(), JelloText.t("orbit.rules.noRules", "No rules on file"), x, y + 96.0F, 10.5F, NetStyle.sub());
        String text = JelloText.t("orbit.rules.unknownBody", "Jello Legit has no rules on file for this server, so it turns nothing off here. Surround stays off: it only works where a server's rules allow it. Check the server's own rules before you play.");
        float ly = y + 116.0F;
        for (String line : c.wrap(NetStyle.body(), text, NetStyle.size(11.0F), DETAIL_W, 3)) {
            NetStyle.line(c, NetStyle.body(), line, x, ly, 11.0F, NetStyle.bodyText());
            ly += 15.0F;
        }

        drawPartyCard(ui, x, Math.max(y + 150.0F, ly + 4.0F), false, JelloText.t("orbit.rules.notOnFileUp", "Not on file: it's up to you."), host);
    }

    private void link(NetStyle.Ui ui, String id, String text, float x, float cy, float size, String url, boolean external) {
        Ui6Canvas c = ui.c();
        float w = NetStyle.width(c, NetStyle.body(), text, size);
        Ui6Input.State state = ui.widget(id, x, cy - 8.0F, w + (external ? 14.0F : 0.0F), 16.0F);
        int color = Ui6Color.lerp(NetStyle.accentInk(), NetStyle.accent(), ui.hover(id, state.hovered()));
        NetStyle.line(c, NetStyle.body(), text, x, cy, size, color);
        if (external) {
            NetIcons.EXTERNAL.draw(c, x + w + 3.0F, cy - 5.0F, 10.0F, color);
        }

        if (state.clicked()) {
            Blaze3D.openUri(URI.create(url));
        }
    }

    private static String lower(String text) {
        return text.isEmpty() ? text : Character.toLowerCase(text.charAt(0)) + text.substring(1);
    }
}
