package com.mentalfrostbyte.jello.pathing.impl;

import com.mentalfrostbyte.jello.ai.api.AiSettings;
import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.api.Permission;
import com.mentalfrostbyte.jello.pathing.ai.JelloAiBackend;
import com.mentalfrostbyte.jello.pathing.BuildEngine;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Proxy;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Plan 5's routing table without Baritone (as on 26.4.1): Jello AI, guide, or a refusal with a reason. */
class EngineRouterTest {
    private final AiSettings settings = new AiSettings();

    /** A Jello AI that is in a world and answers {@code walk} / {@code dig} for the server's rules. */
    private JelloAi ai(boolean available, Permission.Value walk, Permission.Value dig) {
        return (JelloAi) Proxy.newProxyInstance(JelloAi.class.getClassLoader(), new Class<?>[]{JelloAi.class}, (proxy, method, args) ->
                switch (method.getName()) {
                    case "available" -> available;
                    case "settings" -> this.settings;
                    case "permission" -> new Permission(args[0] == Permission.Activity.MINE ? dig : walk, "example.net", null);
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    default -> null;
                });
    }

    private EngineRouter router(Path dir) {
        PathingConfig config = PathingConfig.load(dir.resolve("pathing.json"));
        return new EngineRouter(config, new BaritoneProbe.Result(false, "", "Baritone is not installed"), b -> null);
    }

    @AfterEach
    void reset() {
        JelloAi.install(null);
    }

    @Test
    void jelloAiRunsEverythingButBaritonesOwnWorkWithoutBaritone(@TempDir Path dir) {
        JelloAi.install(this.ai(true, Permission.Value.ALLOWED, Permission.Value.ALLOWED));
        EngineRouter router = this.router(dir);
        assertInstanceOf(JelloAiBackend.class, router.pick(EngineRouter.Work.WALK, false).backend());
        assertInstanceOf(JelloAiBackend.class, router.pick(EngineRouter.Work.DIG, false).backend());
        EngineRouter.Pick farm = router.pick(EngineRouter.Work.BARITONE_ONLY, false);
        assertNull(farm.backend());
        assertEquals("Needs the Baritone add-on", farm.refusal());
        assertTrue(router.canMove(false));
        assertEquals("Jello AI 1.0", router.nameForWalk(false));
        assertNull(router.whyNot(false));
        assertSame(router.jello(), router.forCommand("tunnel", false));
        assertSame(router.jello(), router.forCommand("farm 10", false), "Jello AI farms too (CR-B5-AI-FARM)");
        assertInstanceOf(JelloAiBackend.class, router.pick(EngineRouter.Work.FARM, false).backend(),
                "PathingService.farm runs Jello AI's farm without Baritone");
        assertNull(router.forCommand("build house", false), "no Baritone: its own commands go nowhere");
    }

    @Test
    void farmingFollowsTheServersRulesForFarming(@TempDir Path dir) {
        JelloAi.install(this.ai(true, Permission.Value.OFF, Permission.Value.ALLOWED));
        EngineRouter.Pick off = this.router(dir).pick(EngineRouter.Work.FARM, false);
        assertNull(off.backend());
        assertEquals("Farming is off on this server: its rules ban bots", off.refusal());
        JelloAi.install(this.ai(false, Permission.Value.ALLOWED, Permission.Value.ALLOWED));
        assertEquals("Jello AI is not running", this.router(dir).pick(EngineRouter.Work.FARM, false).refusal());
    }

    @Test
    void baritoneChosenButMissingFallsBackWithOneNotice(@TempDir Path dir) {
        JelloAi.install(this.ai(true, Permission.Value.ALLOWED, Permission.Value.ALLOWED));
        this.settings.setEngine(AiSettings.Engine.BARITONE);
        EngineRouter router = this.router(dir);
        EngineRouter.Pick first = router.pick(EngineRouter.Work.WALK, false);
        assertInstanceOf(JelloAiBackend.class, first.backend());
        assertNotNull(first.notice());
        assertNull(router.pick(EngineRouter.Work.WALK, false).notice(), "the notice comes once");
        assertFalse(router.baritoneChosen(false));
    }

    @Test
    void schematicsKeepTheirOwnEngineChoice(@TempDir Path dir) {
        JelloAi.install(this.ai(true, Permission.Value.ALLOWED, Permission.Value.ALLOWED));
        EngineRouter router = this.router(dir);
        assertInstanceOf(JelloAiBackend.class, router.pickBuild(false).backend());
        PathingConfig config = PathingConfig.load(dir.resolve("pathing.json"));
        assertEquals(BuildEngine.AUTO, config.buildEngine());
        config.setBuildEngine(BuildEngine.BARITONE);
        assertEquals(BuildEngine.BARITONE, PathingConfig.load(dir.resolve("pathing.json")).buildEngine());
        EngineRouter picked = this.router(dir);
        assertInstanceOf(JelloAiBackend.class, picked.pickBuild(false).backend(), "picked, but not installed any more");
        assertEquals("Jello AI 1.0", picked.nameForBuild(false));
    }

    @Test
    void legitWhereRulesBan(@TempDir Path dir) {
        JelloAi.install(this.ai(true, Permission.Value.GUIDE_ONLY, Permission.Value.OFF));
        EngineRouter router = this.router(dir);
        EngineRouter.Pick walk = router.pick(EngineRouter.Work.WALK, true);
        FallbackPathing guide = assertInstanceOf(FallbackPathing.class, walk.backend());
        assertFalse(guide.isAvailable());
        EngineRouter.Pick dig = router.pick(EngineRouter.Work.DIG, true);
        assertNull(dig.backend());
        assertNotNull(dig.refusal());
        assertFalse(router.canMove(true));
        assertEquals("Guide", router.nameForWalk(true));
        assertNotNull(router.whyNot(true));
    }

    @Test
    void unansweredRulesGuideWalksAndRefuseDigging(@TempDir Path dir) {
        JelloAi.install(this.ai(true, Permission.Value.ASK, Permission.Value.ASK));
        EngineRouter router = this.router(dir);
        EngineRouter.Pick walk = router.pick(EngineRouter.Work.WALK, true);
        assertInstanceOf(FallbackPathing.class, walk.backend());
        assertNotNull(walk.notice());
        assertNull(router.pick(EngineRouter.Work.DIG, true).backend());
    }

    @Test
    void jelloModeAgainstTheRulesStillRuns(@TempDir Path dir) {
        JelloAi.install(this.ai(true, Permission.Value.AGAINST_RULES, Permission.Value.AGAINST_RULES));
        EngineRouter router = this.router(dir);
        assertInstanceOf(JelloAiBackend.class, router.pick(EngineRouter.Work.DIG, false).backend());
        assertTrue(router.canMove(false));
    }

    @Test
    void noJelloAiAndNoBaritoneIsGuideMode(@TempDir Path dir) {
        JelloAi.install(this.ai(false, Permission.Value.ALLOWED, Permission.Value.ALLOWED));
        EngineRouter router = this.router(dir);
        assertInstanceOf(FallbackPathing.class, router.pick(EngineRouter.Work.WALK, false).backend());
        assertNull(router.pick(EngineRouter.Work.DIG, false).backend());
        assertFalse(router.canMove(false));
        assertEquals("Baritone is not installed", router.whyNot(false));
    }
}
