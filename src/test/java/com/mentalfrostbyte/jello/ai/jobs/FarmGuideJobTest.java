package com.mentalfrostbyte.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.farm.FarmGuide;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Where bots are banned, Jello Legit's farm only marks things (board f07): it can't press a key or send an action. */
class FarmGuideJobTest {
    private static final BlockPos A = new BlockPos(0, 64, 0);

    private static String code(Class<?> type) throws IOException {
        try (InputStream in = type.getResourceAsStream(type.getSimpleName() + ".class")) {
            return new String(in.readAllBytes(), StandardCharsets.ISO_8859_1);
        }
    }

    /** Everything a class calls is named in its class file, so what isn't named there can't be used. */
    @Test
    void pressesNoKeysAndSendsNoActions() throws IOException {
        List<String> hands = List.of("jello/ai/exec/", "jobs/Trip", "jobs/ChestTrip", "MultiPlayerGameMode", "KeyMapping", "client/Options",
                "ClientPacketListener", "network/protocol", "Inventory", "InteractionHand", "setYRot", "setXRot", "setDeltaMovement",
                "executor", "gameMode");
        for (Class<?> type : List.of(FarmGuideJob.class, FarmGuide.class)) {
            String code = code(type);
            assertTrue(code.contains("FarmGuide"), "read the class file");
            for (String hand : hands) {
                assertFalse(code.contains(hand), type.getSimpleName() + " uses " + hand);
            }
        }
        assertTrue(code(FarmJob.class).contains("MultiPlayerGameMode"), "the farm job that works by itself does");
    }

    /** What the base job would do with the keys when pausing and ending is left out. */
    @Test
    void pausingAndEndingDriveNothing() {
        Set<String> own = Arrays.stream(FarmGuideJob.class.getDeclaredMethods()).map(Method::getName).collect(Collectors.toSet());
        assertTrue(own.containsAll(Set.of("pause", "end")));
    }

    @Test
    void whereBotsAreBannedLegitGuidesWalksAndFarms() {
        assertTrue(JelloAiEngine.guides(JobSpec.Farm.around(A, 8, List.of(), false, null, false, false, "farm")));
        assertTrue(JelloAiEngine.guides(new JobSpec.GoTo(A, Level.OVERWORLD, true, "home", JobSpec.Precision.NEAR, 2, false, false)));
        assertFalse(JelloAiEngine.guides(new JobSpec.Stash(new JobSpec.Place("chest", A, Level.OVERWORLD), "stash")));
    }
}
