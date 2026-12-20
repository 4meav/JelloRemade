package com.mentalfrostbyte.jello.gui.impl.jello.ai;

import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.Known;
import com.mentalfrostbyte.jello.ai.api.MineRules;
import com.mentalfrostbyte.jello.ai.api.Permission;
import com.mentalfrostbyte.jello.ai.farm.FarmScan;
import com.mentalfrostbyte.jello.ai.jobs.AiGrammar;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs.AiMineScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs.AiPlaces;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxIcons;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight.PaletteIndex;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight.PaletteItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Jello AI in the Spotlight (board 18). Typed phrases get a "Jello AI" group of jobs to start ("mine 32 diamonds", "go
 * home", "farm wheat", "follow Kaito", "stop"); the index gets Jello AI's screens and a few of its switches.
 */
public final class AiSpotlight {
    private static final Pattern MINE = Pattern.compile("^(?:mine|dig|get)\\s+(?:(\\d{1,4})\\s+)?([a-z ]+?)$");
    // longest first: "go to village" is "village", not "to village"
    private static final Pattern GO = Pattern.compile("^(?:go to|goto|go|walk to|take me to)\\s+(.+)$");
    private static final Pattern FOLLOW = Pattern.compile("^follow\\s+(\\S+)$");
    private static final Pattern FARM = Pattern.compile("^(keep )?(?:auto ?)?(?:farm|harvest)(?:ing)?(?:\\s+(.+))?$");
    /** Words of a farm phrase that change nothing. */
    private static final List<String> FILLERS = List.of("here", "around", "me", "all", "crops", "and", "my", "the", "farm", "farming");
    private static final int ACCENT = 0xFF3D99F6;

    private AiSpotlight() {
    }

    // ------------------------------------------------------------------------------------------------ phrases

    /** The Jello AI rows for what was typed; empty when it is not a Jello AI phrase or Jello AI is not running. */
    public static List<PaletteItem> answer(String typed) {
        JelloAi ai = JelloAi.get();
        String q = typed.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
        List<PaletteItem> out = new ArrayList<>();
        if (!ai.available() || q.length() < 3 || Minecraft.getInstance().player == null) {
            return out;
        }

        if ((q.equals("stop") || q.equals("stop farming") && ai.status().job() instanceof JobSpec.Farm) && ai.status().active()) {
            out.add(row("stop", t("ai.spot.stop", "Stop Jello AI"), AiWords.jobTitle(ai.status().job(), ai.route()), UxIcons.STOP, null, ai::stop));
        } else if ((q.equals("pause") || q.equals("resume")) && ai.status().active()) {
            out.add(row("pause", ai.isPaused() ? t("ai.spot.resume", "Resume Jello AI") : t("ai.spot.pause", "Pause Jello AI"),
                    AiWords.jobTitle(ai.status().job(), ai.route()), ai.isPaused() ? UxIcons.PLAY : UxIcons.PAUSE, null, ai::togglePause));
        }

        Matcher mine = MINE.matcher(q);
        if (mine.matches()) {
            AiMineScreen.Ore ore = ore(mine.group(2));
            if (ore != null) {
                mine(out, ore, mine.group(1) == null ? 32 : Math.max(1, Integer.parseInt(mine.group(1))));
            }
        }

        String where = goWhere(q);
        if (where != null) {
            for (AiPlaces.Place place : AiPlaces.all()) {
                if (place.name().toLowerCase(Locale.ROOT).startsWith(where)) {
                    JobSpec.GoTo spec = new JobSpec.GoTo(place.pos(), place.dim(), place.yKnown(), place.name(), JobSpec.Precision.NEAR, 2,
                            false, false);
                    out.add(row("go:" + place.name(), t("ai.spot.go", "Go to {0}", place.name()), away(place.pos()), UxIcons.GO,
                            t("ai.spot.enter", "Enter"), () -> AiActions.run(spec, false)));
                    if (out.size() >= 3) {
                        break;
                    }
                }
            }
        }

        Farming farm = farming(q);
        if (farm != null) {
            farm(out, farm);
        }

        Matcher follow = FOLLOW.matcher(q);
        if (follow.matches()) {
            for (AbstractClientPlayer player : Minecraft.getInstance().level.players()) {
                String name = player.getName().getString();
                if (player != Minecraft.getInstance().player && name.toLowerCase(Locale.ROOT).startsWith(follow.group(1))) {
                    JobSpec.Follow spec = new JobSpec.Follow(name, false, 3, name);
                    out.add(row("follow:" + name, t("ai.spot.follow", "Follow {0}", name), away(player.blockPosition()), UxIcons.FRIEND,
                            t("ai.spot.enter", "Enter"), () -> AiActions.run(spec, false)));
                }
            }
        }

        return out;
    }

    /**
     * Spotlight Go to (r2-g7): "go to " (or "goto ") typed in the Spotlight hands the rest to Go to's own field, scoped
     * to places, blocks, players and coordinates. Returns whether it took over.
     */
    public static boolean goToScope(String typed) {
        String q = typed.toLowerCase(Locale.ROOT);
        int cut = q.startsWith("go to ") ? 6 : q.startsWith("goto ") ? 5 : -1;
        if (cut < 0 || !JelloAi.get().available() || Minecraft.getInstance().player == null) {
            return false;
        }

        String rest = typed.substring(cut);
        Minecraft mc = Minecraft.getInstance();
        mc.schedule(() -> mc.gui.setScreen(new com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs.AiGoToSpotlight(rest)));
        return true;
    }

    /** The place a go phrase names ("go to the village" is "village"), or null when it is not one. */
    static @Nullable String goWhere(String q) {
        Matcher go = GO.matcher(q);
        return go.matches() ? go.group(1).replaceFirst("^the ", "") : null;
    }

    /** The crops a farm phrase names, and whether it goes on. */
    record Farming(List<JobSpec.Crop> crops, boolean keep) {
    }

    /** "farm", "auto farm", "farm carrots and potatoes", "keep farming wheat", "harvest here"; null for anything else. */
    static @Nullable Farming farming(String q) {
        Matcher m = FARM.matcher(q);
        if (!m.matches()) {
            return null;
        }

        List<JobSpec.Crop> crops = new ArrayList<>();
        boolean keep = m.group(1) != null;
        String[] words = m.group(2) == null ? new String[0] : m.group(2).split("[ ,]+");
        for (int i = 0; i < words.length; i++) {
            JobSpec.Crop crop = AiGrammar.crop(words[i]);
            if (crop != null) {
                if (!crops.contains(crop)) {
                    crops.add(crop);
                }
            } else if (words[i].equals("keep")) {
                keep = true;
            } else if (!FILLERS.contains(words[i]) && !(i + 1 < words.length && (words[i].equals("nether") || words[i].equals("sweet"))
                    && AiGrammar.crop(words[i + 1]) != null)) {
                return null;
            }
        }

        return new Farming(List.copyOf(crops), keep);
    }

    /**
     * Board f08: "Farm wheat · around you · 20 blocks · 28 ripe" (Tab opens Farm setup on it), "Farm wheat, keep farming",
     * and every crop there is when some were named.
     */
    private static void farm(List<PaletteItem> out, Farming asked) {
        BlockPos feet = Minecraft.getInstance().player.blockPosition();
        FarmScan scan = FarmScan.around(feet, AiGrammar.FARM_RADIUS);
        String what = AiFarmWords.crops(asked.crops());
        String item = asked.crops().isEmpty() ? "minecraft:wheat" : AiFarmWords.item(asked.crops().getFirst());
        JobSpec.Farm once = around(feet, asked.crops(), false);
        JobSpec.Farm keep = around(feet, asked.crops(), true);
        int ripe = 0;
        for (Map.Entry<JobSpec.Crop, FarmScan.Counts> e : scan.counts().entrySet()) {
            ripe += once.farms(e.getKey()) ? e.getValue().ripe() : 0;
        }

        String here = t("ai.spot.farm_around", "around you · {0} blocks · {1} ripe", AiGrammar.FARM_RADIUS, AiWords.num(ripe));
        PaletteItem first = farmRow("farm", t("ai.spot.farm", "Farm {0}", what), here, item, once);
        PaletteItem second = farmRow("farm_keep", t("ai.spot.farm_on", "Farm {0}, keep farming", what),
                t("ai.spot.farm_on_sub", "goes round again as it grows"), item, keep);
        out.add(asked.keep() ? second : first);
        out.getLast().right = () -> t("ai.spot.enter_tab", "Enter · Tab to set up");
        out.add(asked.keep() ? first : second);
        if (!asked.crops().isEmpty()) {
            out.add(farmRow("farm_all", t("ai.spot.farm_all", "Farm all crops here"), t("ai.spot.farm_all_sub", "{0} ripe within {1} blocks",
                    AiWords.num(scan.ripe()), AiGrammar.FARM_RADIUS), "minecraft:wheat_seeds", around(feet, List.of(), asked.keep())));
        }
    }

    private static JobSpec.Farm around(BlockPos feet, List<JobSpec.Crop> crops, boolean keep) {
        return JobSpec.Farm.around(feet, AiGrammar.FARM_RADIUS, crops, true, null, false, keep, AiFarmWords.crops(crops));
    }

    private static PaletteItem farmRow(String key, String title, String sub, String item, JobSpec.Farm farm) {
        PaletteItem row = row(key, title, sub, UxIcons.PLAY, null, () -> AiActions.run(farm, false));
        row.art = new PaletteItem.Art.Item(item);
        row.tab = () -> AiScreens.edit(null, farm, false);
        return row;
    }

    /** "Mine 32 diamonds", "Go to the nearest diamond ore", "Mine diamonds until I stop". */
    private static void mine(List<PaletteItem> out, AiMineScreen.Ore ore, int count) {
        JelloAi ai = JelloAi.get();
        MineRules rules = ai.settings().mineRules();
        String what = ore.chip().toLowerCase(Locale.ROOT);
        String label = count + " " + what;
        JobSpec.Mine branch = new JobSpec.Mine(ore.blocks(), count, JobSpec.Pattern.BRANCH, ore.bestY(), 3, 32, 1, 2, null, true, rules,
                label);
        PaletteItem first = row("mine", t("ai.spot.mine", "Mine {0}", label),
                t("ai.spot.branch_at", "{0} at Y {1}", AiWords.pattern(JobSpec.Pattern.BRANCH), AiWords.coord(ore.bestY())), UxIcons.PLAY,
                t("ai.spot.enter_tab", "Enter · Tab to set up"), () -> AiActions.run(branch, false));
        first.tab = () -> AiScreens.mineBlock(ore.blocks().getFirst());
        out.add(first);

        Known known = knownOf(ore.blocks());
        if (known.nearest() != null) {
            BlockPos at = known.nearest();
            String name = singular(ore);
            JobSpec.GoTo spec = new JobSpec.GoTo(at, Minecraft.getInstance().level.dimension(), true,
                    t("ai.spot.nearest_label", "the nearest {0}", name), JobSpec.Precision.NEAR, 2, false, false);
            out.add(row("nearest", t("ai.spot.nearest", "Go to the nearest {0}", name), AiWords.distance(known.distance()) + " · "
                            + (known.seenOnly() ? t("ai.spot.seen", "seen") : t("ai.spot.loaded", "in loaded chunks")), UxIcons.GO, null,
                    () -> AiActions.run(spec, false)));
        }

        JobSpec.Mine strip = new JobSpec.Mine(ore.blocks(), 0, JobSpec.Pattern.STRIP, Minecraft.getInstance().player.getBlockY(), 3, 0, 1, 2,
                Minecraft.getInstance().player.getDirection(), true, rules, what);
        out.add(row("until", t("ai.spot.until", "Mine {0} until I stop", what), t("ai.spot.strip_ahead", "Strip mine, straight ahead"),
                UxIcons.PLAY, null, () -> AiActions.run(strip, false)));
    }

    private static Known knownOf(List<String> blocks) {
        return JelloAi.get().known(blocks).values().stream().filter(k -> k.nearest() != null)
                .min(java.util.Comparator.comparingDouble(Known::distance)).orElse(Known.NONE);
    }

    private static AiMineScreen.@Nullable Ore ore(String word) {
        String w = word.trim();
        for (AiMineScreen.Ore ore : AiMineScreen.PICKS) {
            String key = ore.key();
            String chip = ore.chip().toLowerCase(Locale.ROOT);
            if (w.equals(key) || w.equals(chip) || key.startsWith(w) && w.length() >= 3 || (w + "s").equals(key)
                    || w.equals(singular(ore)) || w.equals(singular(ore).replace(" ore", ""))) {
                return ore;
            }
        }

        return w.equals("netherite") ? AiMineScreen.PICKS.stream().filter(o -> o.key().equals("debris")).findFirst().orElse(null) : null;
    }

    /** "diamond ore", "ancient debris". */
    private static String singular(AiMineScreen.Ore ore) {
        String id = ore.blocks().getFirst();
        return id.substring(id.indexOf(':') + 1).replace('_', ' ');
    }

    private static String away(BlockPos pos) {
        Player me = Minecraft.getInstance().player;
        return me == null ? AiWords.coords(pos) : AiWords.distance(Math.sqrt(me.blockPosition().distSqr(pos))) + " · " + AiWords.coords(pos);
    }

    private static PaletteItem row(String key, String title, String subtitle, UxIcons icon, @Nullable String right, Runnable run) {
        PaletteItem item = PaletteIndex.action("ai:" + key, title, subtitle, icon, run);
        item.art = new PaletteItem.Art.Tile(ACCENT, icon);
        if (right != null) {
            item.right = () -> right;
        }

        return item;
    }

    /** A section under the Jello AI rows: its kind's header and the rows. */
    public record Section(PaletteItem.Kind kind, List<PaletteItem> items) {
    }

    /**
     * The sections under a mine phrase (board 18): the hub and Mine setup, then the Torches switch; and under a farm phrase
     * (board f08): Farm setup and the hub, then the server rules on farming. Taken from the index so pins and recents
     * work as everywhere else. Empty for any other phrase.
     */
    public static List<Section> related(String typed, List<PaletteItem> all) {
        String q = typed.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
        Matcher mine = MINE.matcher(q);
        boolean farm = farming(q) != null;
        if (!JelloAi.get().available() || q.length() < 3 || !farm && (!mine.matches() || ore(mine.group(2)) == null)) {
            return List.of();
        }

        List<Section> out = new ArrayList<>();
        // PaletteIndex.screen's keys
        List<PaletteItem> screens = farm ? pick(all, "action:ai:farm", "action:open:hub") : pick(all, "action:open:hub", "action:ai:mine");
        if (!screens.isEmpty()) {
            out.add(new Section(PaletteItem.Kind.SCREEN, screens));
        }
        List<PaletteItem> settings = pick(all, farm ? "action:ai-set:farm_rules" : "action:ai-set:torches");
        if (!settings.isEmpty()) {
            out.add(new Section(PaletteItem.Kind.SETTING, settings));
        }
        return out;
    }

    private static List<PaletteItem> pick(List<PaletteItem> all, String... keys) {
        List<PaletteItem> out = new ArrayList<>();
        for (String key : keys) {
            all.stream().filter(item -> key.equals(item.key)).findFirst().ifPresent(out::add);
        }
        return out;
    }

    // ------------------------------------------------------------------------------------------------ index

    /** Jello AI's screens and switches, searchable like the rest of the Spotlight (the hub is ScreenItems' "Open Jello AI"). */
    public static void add(List<PaletteItem> items) {
        items.add(screen("mine", t("ai.spot.mine_setup", "Mine setup"), t("ai.spot.mine_setup_sub", "Pick blocks, pattern and rules"),
                UxIcons.PLAY, "jello ai mine ore strip branch", parent -> AiScreens.mine(parent, false)));
        items.add(screen("goto", t("ai.spot.goto", "Go to"), t("ai.spot.goto_sub", "A place, coordinates or a player"), UxIcons.GO,
                "jello ai walk travel path", parent -> AiScreens.goTo(parent, false)));
        items.add(screen("area", t("ai.spot.area", "Clear an area"), t("ai.spot.area_sub", "Dig out a box, layer by layer"), UxIcons.MAP,
                "jello ai area excavate quarry", parent -> AiScreens.area(parent, false)));
        PaletteItem farm = screen("farm", t("ai.spot.farm_setup", "Farm setup"), t("ai.spot.farm_setup_sub", "Area, crops and options"), UxIcons.PLAY,
                "jello ai farm auto harvest crops wheat", parent -> AiScreens.farm(parent, false));
        farm.art = new PaletteItem.Art.Item("minecraft:wheat");
        items.add(farm);
        items.add(screen("queue", t("ai.spot.queue", "Jello AI queue"), t("ai.spot.queue_sub", "Jobs waiting and done"), UxIcons.LIST,
                "jello ai jobs history", AiScreens::queue));
        items.add(screen("settings", t("ai.spot.settings", "Jello AI settings"), t("ai.spot.settings_sub", "Engine, safety, mining rules, keys"),
                UxIcons.SETTING, "jello ai engine baritone safety keys", parent -> AiScreens.settings(parent, 0)));

        JelloAi ai = JelloAi.get();
        items.add(toggle("torches", t("ai.spot.torches", "Torches"), t("ai.spot.torches_sub", "One when the light reaches 0"),
                () -> ai.settings().mineRules().torches(), on -> ai.settings().setMineRules(torches(ai.settings().mineRules(), on))));
        items.add(toggle("path", t("ai.spot.path", "Show the path"), t("ai.spot.path_sub", "In the world while a job runs"),
                () -> ai.settings().showPath(), on -> ai.settings().setShowPath(on)));
        items.add(farmRules(ai));
    }

    private static PaletteItem screen(String key, String title, String subtitle, UxIcons icon, String alt,
                                      Consumer<net.minecraft.client.gui.screens.@Nullable Screen> open) {
        PaletteItem item = PaletteIndex.screen("ai:" + key, title, subtitle, icon, () -> open.accept(Minecraft.getInstance().gui.screen()));
        item.alt = alt;
        return item;
    }

    private static PaletteItem toggle(String key, String title, String subtitle, java.util.function.BooleanSupplier get,
                                      Consumer<Boolean> set) {
        PaletteItem item = new PaletteItem(PaletteItem.Kind.SETTING, "action:ai-set:" + key, title, subtitle, UxIcons.SETTING);
        item.path = new String[]{"Jello AI"};
        item.alt = "jello ai";
        item.state = get;
        item.tab = () -> set.accept(!get.getAsBoolean());
        item.run = host -> item.tab.run();
        return item;
    }

    /** "Server rules › Auto farming · Allowed in singleplayer": opens that page of Jello AI's settings. */
    private static PaletteItem farmRules(JelloAi ai) {
        PaletteItem item = new PaletteItem(PaletteItem.Kind.SETTING, "action:ai-set:farm_rules", t("ai.srv.farm", "Auto farming"),
                farmRule(ai.available() && Minecraft.getInstance().player != null ? ai.permission(Permission.Activity.FARM) : null), UxIcons.LOCK);
        item.path = new String[]{t("ai.set.rules", "Server rules")};
        item.alt = "jello ai server rules auto farming";
        item.run = host -> {
            host.closeQuietly();
            AiScreens.settings(Minecraft.getInstance().gui.screen(), 7);
        };
        return item;
    }

    /** What the rules where the player is say about farming, in a few words. */
    static String farmRule(@Nullable Permission p) {
        if (p == null) {
            return t("ai.spot.rules_none", "What each server’s rules say");
        }

        if (p.server() == null || p.server().isEmpty()) {
            return t("ai.spot.rules_single", "Allowed in singleplayer");
        }

        return switch (p.value()) {
            case ALLOWED -> t("ai.spot.rules_allowed", "Allowed on {0}", p.server());
            case ASK -> t("ai.spot.rules_ask", "{0} doesn’t say", p.server());
            case GUIDE_ONLY, OFF, WARN, AGAINST_RULES -> t("ai.spot.rules_banned", "Banned on {0}", p.server());
        };
    }

    private static MineRules torches(MineRules r, boolean on) {
        return new MineRules(r.whenFull(), r.slotsLeft(), r.stash(), r.junk(), r.fortune(), r.silkTouch(), r.neverBreakTool(), r.toolFloor(),
                r.hotbarOnly(), on, r.eat(), r.eatBelow(), r.whenDone());
    }

    private static String t(String key, String english, Object... args) {
        return AiWords.t(key, english, args);
    }
}
