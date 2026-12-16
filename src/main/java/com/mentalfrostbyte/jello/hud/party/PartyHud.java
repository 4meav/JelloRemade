package com.mentalfrostbyte.jello.hud.party;

import com.mentalfrostbyte.jello.hud.HudColumn;
import com.mentalfrostbyte.jello.hud.HudLayout;
import com.mentalfrostbyte.jello.hud.HudLayoutStore;
import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.module.impl.gui.jello.InfoHudPlayerModel;
import com.mentalfrostbyte.jello.hud.HudState;
import com.mentalfrostbyte.jello.hud.SigmaHudElement;
import com.mentalfrostbyte.jello.network.NetModels.Member;
import com.mentalfrostbyte.jello.network.NetModels.Party;
import com.mentalfrostbyte.jello.network.NetModels.Position;
import com.mentalfrostbyte.jello.network.NetworkClient;
import com.mentalfrostbyte.jello.network.NetworkEntry;
import com.mentalfrostbyte.jello.network.ui.Avatars;
import com.mentalfrostbyte.jello.network.ui.Describe;
import com.mentalfrostbyte.jello.network.ui.NetIcons;
import com.mentalfrostbyte.jello.network.ui.NetStyle;
import com.mentalfrostbyte.jello.ui6.anim.Ui6Anim;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * The party panel (board "network-PartyHud"): each other member with the way to them. It takes a place in the HUD's left
 * column, so it sits under TabGUI; where the column has no room for it (above the Info HUD model and the music player) it
 * sits to the right of them instead, so it covers nothing of the 5.1 layout. It can be moved, hidden or resized in the
 * HUD editor, and draws itself on UI 6.
 */
public final class PartyHud implements HudColumn.Member {
    private static final float WIDTH = 252.0F;
    private static final float HEADER = 26.0F;
    private static final float ROW = 44.0F;
    /** The place beside the column: right of TabGUI's lists and the player model's box, under the compass. */
    private static final int BESIDE_X = 400;
    private static final int BESIDE_Y = 106; // below the compass strip, which ends at 104 on 1080p
    /** What the bottom-left music player card takes. */
    private static final int MUSIC_CARD = 115;
    private final Ui6Anim anim = new Ui6Anim();

    private PartyHud() {
    }

    public static void register() {
        PartyHud element = new PartyHud();
        HudRegistry.register(element);
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("sigma", "party_hud"), element::extract);
    }

    @Override
    public String id() {
        return "network.party";
    }

    @Override
    public String displayName() {
        return "Party";
    }

    @Override
    public int defaultOffsetX() {
        return fitsColumn() ? HudColumn.Member.super.defaultOffsetX() : BESIDE_X;
    }

    @Override
    public int defaultOffsetY() {
        return fitsColumn() ? HudColumn.Member.super.defaultOffsetY() : BESIDE_Y;
    }

    private boolean fitsColumn() {
        if (HudColumn.Member.super.defaultOffsetX() != HudColumn.X) {
            return false; // the column wrapped, to where TabGUI opens its lists
        }

        int bottom = HudState.height() - MUSIC_CARD;
        SigmaHudElement model = HudRegistry.get(InfoHudPlayerModel.ID);
        if (model != null && model.isVisible() && HudLayoutStore.getOverride(InfoHudPlayerModel.ID) == null) {
            bottom = HudState.height() - model.defaultOffsetY() - model.size().height() - HudColumn.GAP;
        }

        return HudColumn.Member.super.defaultOffsetY() + size().height() <= bottom;
    }

    @Override
    public boolean hideInDebug() {
        return true;
    }

    private static List<Member> others() {
        NetworkClient client = NetworkClient.get();
        Party party = client.party();
        if (party == null || !NetworkEntry.active()) {
            return List.of();
        }

        return party.members().stream().filter(member -> !client.isMe(member.uuid())).toList();
    }

    @Override
    public boolean isVisible() {
        return !others().isEmpty();
    }

    @Override
    public Size size() {
        float s = NetStyle.BOARD; // window pixels, as the old HUD around it
        float height = 10.0F + HEADER + ROW * Math.max(1, others().size()) + 8.0F;
        return new Size(Math.round(WIDTH * s), Math.round(height * s));
    }

    /** Sigma's HUD pass only reserves the place; {@link #extract} draws. */
    @Override
    public void render(float partialTicks) {
    }

    private void extract(GuiGraphicsExtractor graphics, DeltaTracker delta) {
        List<Member> members = others();
        HudLayout layout = HudLayoutStore.get(this);
        Minecraft mc = Minecraft.getInstance();
        if (members.isEmpty() || mc.player == null || !layout.shown() || HudState.isHudHidden() || HudState.isDebugOpen()) {
            return;
        }

        Size size = size();
        float s = NetStyle.BOARD;
        float x = layout.resolveX(HudState.width(), size.width()) / s;
        float y = layout.resolveY(HudState.height(), size.height()) / s;
        try (Ui6Canvas c = new Ui6Canvas(graphics, NetStyle.hudDensity())) {
            if (c.isEnabled()) {
                c.push();
                c.scaleAbout(layout.scale(), x, y);
                draw(c, members, x, y);
                c.pop();
            }
        }
    }

    private void draw(Ui6Canvas c, List<Member> members, float x, float y) {
        NetworkClient client = NetworkClient.get();
        Party party = client.party();
        float height = 10.0F + HEADER + ROW * members.size() + 8.0F;
        c.glass(x, y, WIDTH, height, NetStyle.toastRadius(), NetStyle.darkGlass());
        float middle = y + 10.0F + HEADER / 2.0F;
        NetStyle.line(c, NetStyle.medium(), "PARTY · " + party.members().size() + " OF 8", x + 14.0F, middle, 12.0F,
                NetStyle.onDark(0.82F));
        Member leader = party.member(party.leader());
        if (leader != null) {
            String name = client.isMe(leader.uuid()) ? "You" : leader.name();
            float width = NetStyle.line(c, NetStyle.body(), name, x + WIDTH - 14.0F, middle, 12.0F, NetStyle.onDark(0.82F),
                    Ui6Canvas.Align.RIGHT);
            NetIcons.CROWN.draw(c, x + WIDTH - 14.0F - width - 18.0F, middle - 6.5F, 13.0F, NetStyle.warningBright(0.35F));
        }

        float row = y + 10.0F + HEADER;
        for (Member member : members) {
            row(c, client, member, x, row);
            row += ROW;
        }
    }

    private void row(Ui6Canvas c, NetworkClient client, Member member, float x, float y) {
        Minecraft mc = Minecraft.getInstance();
        Avatars.draw(c, member.uuid(), x + 14.0F, y + 7.0F, 30.0F);
        String here = mc.level.dimension().identifier().toString();
        Position position = client.positionOf(member.uuid());
        Double distance = client.distanceTo(member.uuid());
        boolean elsewhere = position != null && distance == null && !client.sameWorld(position.server());
        String dimension = distance != null ? here : position == null || elsewhere ? null : position.dimension();
        String where = !member.online() ? "Offline" : elsewhere ? "Another server" : dimension == null ? "Position hidden"
                : dimension.equals(here) ? Describe.dimension(dimension) : "Other dimension";
        NetStyle.line(c, NetStyle.medium(), NetStyle.medium().fit(member.name(), 14.0F, 120.0F), x + 54.0F, y + 14.0F, 14.0F,
                NetStyle.onDark());
        NetStyle.line(c, NetStyle.body(), where, x + 54.0F, y + 31.0F, 12.0F, NetStyle.onDark(0.78F));

        float right = x + WIDTH - 14.0F;
        float middle = y + ROW / 2.0F;
        if (distance != null) {
            float width = NetStyle.line(c, NetStyle.medium(), Describe.distance(distance), right, middle, 14.0F,
                    NetStyle.onDark(), Ui6Canvas.Align.RIGHT);
            Float bearing = bearing(client, member, position);
            if (bearing != null) {
                // The icon points up and to the right; take that 45 degrees off.
                float turn = this.anim.value01(member.uuid(), 0, 1.0F, com.mentalfrostbyte.jello.ui6.Ui6Tokens.spring("quick"));
                NetIcons.ARROW.drawRotated(c, right - width - 26.0F, middle - 9.0F, 18.0F, NetStyle.accentBright(0.3F),
                        (bearing - 45.0F) * turn);
            }
        } else if (dimension != null && !dimension.equals(here)) {
            String name = Describe.dimension(dimension);
            float width = NetStyle.line(c, NetStyle.medium(), name, right, middle, 13.0F, NetStyle.warningBright(0.25F), Ui6Canvas.Align.RIGHT);
            NetIcons.LOGIN.draw(c, right - width - 23.0F, middle - 8.0F, 16.0F, NetStyle.warningBright(0.25F));
        }
    }

    /** Degrees clockwise from straight ahead to the member, or null when only the distance is known. */
    private static @Nullable Float bearing(NetworkClient client, Member member, @Nullable Position position) {
        Minecraft mc = Minecraft.getInstance();
        double dx;
        double dz;
        var entity = mc.level.players().stream().filter(p -> p.getUUID().equals(member.uuid())).findFirst().orElse(null);
        if (entity != null) {
            dx = entity.getX() - mc.player.getX();
            dz = entity.getZ() - mc.player.getZ();
        } else if (position != null) {
            dx = position.x() - mc.player.getX();
            dz = position.z() - mc.player.getZ();
        } else {
            return null;
        }

        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        return net.minecraft.util.Mth.wrapDegrees(yaw - mc.player.getYRot());
    }
}
