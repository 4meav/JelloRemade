package com.mentalfrostbyte.jello.gui.impl.jello.ai;

import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.MineRules;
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
        JobSpec.Area area = new JobSpec.Area(new BlockPos(100, 60, -200), new BlockPos(112, 49, -188), JobSpec.AreaOrder.LAYERS,
                JobSpec.Keep.ORES, true, true, MineRules.DEFAULTS, "13 × 12 × 13");
        assertEquals("13 × 12 × 13 · 2,028 blocks", AiWords.jobDetail(area));
    }

    private static long ms(LocalDateTime at) {
        return at.toInstant(ZoneOffset.UTC).toEpochMilli();
    }
}
