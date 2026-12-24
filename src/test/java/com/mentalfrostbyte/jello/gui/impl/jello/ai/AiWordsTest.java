package com.mentalfrostbyte.jello.gui.impl.jello.ai;

import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.MineRules;
import com.mentalfrostbyte.jello.ai.api.RouteView;
import com.mentalfrostbyte.jello.i18n.JelloLanguage;
import com.mentalfrostbyte.jello.testutil.MinecraftBootstrap;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The Jello AI screens' wording helpers: numbers, times, dates and job names as the boards write them. */
class AiWordsTest {
    private static final ZoneId UTC = ZoneOffset.UTC;

    @BeforeAll
    static void bootstrap() {
        MinecraftBootstrap.init();
    }

    @Test
    void numbersUseARealMinus() {
        assertEquals("1,204", AiWords.num(1204));
        assertEquals("−58", AiWords.num(-58));
        assertEquals("0", AiWords.num(0));
        // Coordinates are never grouped, in any language.
        assertEquals("1204", AiWords.coord(1204));
        assertEquals("−58", AiWords.coord(-58));
        assertEquals("12345 64 −180", AiWords.coords(new BlockPos(12345, 64, -180)));
        assertEquals("12345 ~ −180", AiWords.coords(new BlockPos(12345, 64, -180), false));
    }

    @Test
    void germanNounsKeepTheirCapitals() {
        assertEquals("Seitengang 6 von 12", AiWords.lowerFirst("Seitengang 6 von 12", JelloLanguage.GERMAN));
        assertEquals("den Hügel hinauf", AiWords.lowerFirst("Den Hügel hinauf", JelloLanguage.GERMAN));
        assertEquals("Rohes Eisen", AiWords.lower("Rohes Eisen", JelloLanguage.GERMAN));
        assertEquals("branch 6 of 12", AiWords.lowerFirst("Branch 6 of 12", JelloLanguage.ENGLISH));
        assertEquals("raw iron", AiWords.lower("Raw Iron", JelloLanguage.ENGLISH));
        assertEquals("rama 6 de 12", AiWords.lowerFirst("Rama 6 de 12", JelloLanguage.SPANISH));
        assertEquals("", AiWords.lowerFirst("", JelloLanguage.GERMAN));
    }

    @Test
    void distances() {
        assertEquals("287 m", AiWords.distance(287.4));
        assertEquals("1.2 km", AiWords.distance(1204));
        assertEquals("–", AiWords.distance(-1));
    }

    @Test
    void clocks() {
        assertEquals("1:12", AiWords.clock(72_000L));
        assertEquals("1:02:40", AiWords.clock(3_760_000L));
        assertEquals("–", AiWords.clock(-1L));
        assertEquals("0:05", AiWords.eta(100.0));
    }

    @Test
    void longTimesInWords() {
        assertEquals("40 min", AiWords.about(40 * 1200.0));
        assertEquals("1 hour", AiWords.about(70 * 1200.0));
        assertEquals("6 hours", AiWords.about(6 * 72_000.0));
        assertEquals("16 hours", AiWords.about(15.7 * 72_000.0));
        assertEquals("–", AiWords.about(-1));
    }

    @Test
    void lowerFirstKeepsTheRest() {
        assertEquals("branch mine at Y −58", AiWords.lowerFirst("Branch mine at Y −58"));
        assertEquals("", AiWords.lowerFirst(""));
    }

    @Test
    void historyDates() {
        LocalDate today = LocalDate.of(2026, 12, 17);
        assertEquals("Today 14:22", AiWords.when(ms(LocalDateTime.of(2026, 12, 17, 14, 22)), today, UTC));
        assertEquals("Yesterday", AiWords.when(ms(LocalDateTime.of(2026, 12, 16, 9, 0)), today, UTC));
        assertEquals("Mon", AiWords.when(ms(LocalDateTime.of(2026, 12, 14, 9, 0)), today, UTC));
        assertEquals("2 Dec", AiWords.when(ms(LocalDateTime.of(2026, 12, 2, 9, 0)), today, UTC));
    }

    @Test
    void jobNames() {
        JobSpec.Mine iron = new JobSpec.Mine(List.of("minecraft:iron_ore"), 64, JobSpec.Pattern.STRIP, 16, 3, 24, 1, 2, null, true,
                MineRules.DEFAULTS, "64 iron");
        assertEquals("Mine 64 iron", AiWords.jobName(iron));
        assertEquals("Strip mine at Y 16", AiWords.mineHow(iron));
        assertEquals("Explore north", AiWords.jobName(new JobSpec.Explore(net.minecraft.core.Direction.NORTH, 2000, "north")));
        assertEquals("Stash everything at Storage", AiWords.jobName(new JobSpec.Stash(
                new JobSpec.Place("Storage", BlockPos.ZERO, net.minecraft.world.level.Level.OVERWORLD), "Storage")));
        JobSpec.Place storage = new JobSpec.Place("Storage", BlockPos.ZERO, net.minecraft.world.level.Level.OVERWORLD);
        assertEquals("Take 32 × cobblestone from Storage", AiWords.jobName(
                new JobSpec.Stash(storage, "Storage", true, List.of("minecraft:cobblestone"), 32)));
        assertEquals("Put dirt and 2 more in Storage", AiWords.jobName(
                new JobSpec.Stash(storage, "Storage", false, List.of("minecraft:dirt", "minecraft:sand", "minecraft:gravel"), 0)));
        assertEquals("Take everything from Storage", AiWords.jobName(new JobSpec.Stash(storage, "Storage", true, List.of(), 0)));
        JobSpec.Area area = new JobSpec.Area(new BlockPos(100, 60, -200), new BlockPos(112, 49, -188), JobSpec.AreaOrder.LAYERS,
                JobSpec.Keep.ORES, true, true, MineRules.DEFAULTS, "13 × 12 × 13");
        assertEquals("13 × 12 × 13 · 2,028 blocks", AiWords.jobDetail(area));
    }

    @Test
    void aFlyJobOnTheGroundSaysWhereItWalks() {
        JobSpec.Fly home = new JobSpec.Fly(new BlockPos(1200, 70, -400), net.minecraft.world.level.Level.OVERWORLD, true, "Home",
                com.mentalfrostbyte.jello.ai.api.ElytraFlight.TakeOff.HIGH_SPOT_FIRST);
        RouteView rest = route(new BlockPos(1197, 70, -396));
        RouteView spot = route(new BlockPos(12, 80, 30));
        assertEquals("Flying to Home", AiWords.jobTitle(home, rest, true));
        assertEquals("Walking to Home", AiWords.jobTitle(home, rest, false));
        assertEquals("Walking to the take-off spot", AiWords.jobTitle(home, spot, false));
        assertEquals("Flying to Home", AiWords.jobTitle(home, RouteView.NONE, false));
        assertEquals("Flying to Home", AiWords.jobTitle(home, null, false));
        JobSpec.GoTo village = JobSpec.GoTo.near(new BlockPos(412, 64, -180), net.minecraft.world.level.Level.OVERWORLD, "Village");
        assertEquals(AiWords.jobTitle(village), AiWords.jobTitle(village, rest, false));
    }

    @Test
    void sentencesEndWithAFullStop() {
        assertEquals("No way down: stopped 86 blocks above. This trip is set to walk only.",
                AiWords.sentences("No way down: stopped 86 blocks above", "This trip is set to walk only."));
        assertEquals("The cave mouth is fenced in. This trip is set to walk only.",
                AiWords.sentences("The cave mouth is fenced in.", "This trip is set to walk only."));
        assertEquals("This trip is set to walk only.", AiWords.sentences("", "This trip is set to walk only."));
        assertEquals("道がありません。この移動は歩くだけに設定されています。",
                AiWords.sentences("道がありません", "この移動は歩くだけに設定されています。"));
        assertEquals("没有路。本次行程设为仅行走。", AiWords.sentences("没有路。", "本次行程设为仅行走。"));
        assertEquals("Нет пути.", AiWords.sentence("Нет пути"));
        assertEquals("", AiWords.sentence(" "));
    }

    private static RouteView route(BlockPos goal) {
        return new RouteView(RouteView.State.READY, null, List.of(BlockPos.ZERO, goal), List.of(), 0, List.of(), List.of(), goal,
                List.of(), List.of(), null, List.of(), 0, 0, 0, 0, false, false, 0, null, null);
    }

    private static long ms(LocalDateTime at) {
        return at.toInstant(ZoneOffset.UTC).toEpochMilli();
    }
}
