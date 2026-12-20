package com.mentalfrostbyte.jello.atlas.seed;

import com.mentalfrostbyte.jello.plugin.api.PluginContext;
import com.mentalfrostbyte.jello.plugin.api.PluginMap;
import com.mentalfrostbyte.jello.plugin.api.PluginSeeds;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.constantpool.ClassEntry;
import java.lang.classfile.constantpool.MemberRefEntry;
import java.lang.classfile.constantpool.PoolEntry;
import java.lang.reflect.Method;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Predicate;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Predicted land is only drawn: nothing that saves, shares, syncs or exports the map can get at it, and the seed goes
 * nowhere. Read from the compiled classes, so a new caller anywhere fails here first.
 */
class SeedIsolationTest {
    private static final String JELLO = "com/mentalfrostbyte/jello/";
    private static final String SEED = JELLO + "atlas/seed/";
    private static final String STORE = JELLO + "atlas/data/TerrainStore";

    /** What a class refers to: classes, and "owner.member" of methods and fields. */
    private record Uses(Set<String> classes, Set<String> members) {
    }

    private static final Map<String, Uses> CLASSES = new TreeMap<>();

    @BeforeAll
    static void read() throws IOException, URISyntaxException {
        Path root = Path.of(SeedMap.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        try (Stream<Path> files = Files.walk(root.resolve("com/mentalfrostbyte"))) {
            for (Path file : files.filter(f -> f.toString().endsWith(".class")).toList()) {
                ClassModel model = ClassFile.of().parse(file);
                Uses uses = new Uses(new TreeSet<>(), new TreeSet<>());
                for (PoolEntry entry : model.constantPool()) {
                    if (entry instanceof ClassEntry type) {
                        uses.classes.add(type.asInternalName());
                    } else if (entry instanceof MemberRefEntry member) {
                        uses.members.add(member.owner().asInternalName() + "." + member.name().stringValue());
                    }
                }
                CLASSES.put(model.thisClass().asInternalName(), uses);
            }
        }
        assertTrue(CLASSES.containsKey(SEED + "SeedTiles"), "the compiled classes were not found");
    }

    /** The class without its nested classes' names. */
    private static String outer(String name) {
        int at = name.indexOf('$');
        return at < 0 ? name : name.substring(0, at);
    }

    private static Set<String> usersOf(Predicate<String> type) {
        Set<String> out = new TreeSet<>();
        CLASSES.forEach((name, uses) -> {
            if (uses.classes.stream().anyMatch(type)) {
                out.add(outer(name));
            }
        });
        return out;
    }

    /** Fails if a class under one of the {@code places} refers to predicted land. */
    private static void assertBlind(String what, String... places) {
        for (String place : places) {
            assertTrue(CLASSES.keySet().stream().anyMatch(name -> name.startsWith(JELLO + place)), place + " is gone: fix this test");
            for (String user : usersOf(name -> name.startsWith(SEED) || name.startsWith(JELLO + "atlas/ui/Seed"))) {
                assertFalse(user.startsWith(JELLO + place), what + " can reach predicted land: " + user);
            }
        }
    }

    @Test
    void onlyTheMapScreenSeesPredictedLand() {
        Set<String> users = usersOf(name -> name.startsWith(SEED));
        users.removeIf(name -> name.startsWith(SEED));
        assertEquals(new TreeSet<>(List.of(
                JELLO + "atlas/Atlas", // forgets it when the world is left
                JELLO + "atlas/ui/LayersView",
                JELLO + "atlas/ui/SeedDev",
                JELLO + "atlas/ui/SeedLayer",
                JELLO + "atlas/ui/SeedView",
                JELLO + "plugin/PluginSeedsImpl")), users); // compares a seed a plugin found with the map
        Set<String> calls = new TreeSet<>();
        CLASSES.get(JELLO + "atlas/Atlas").members.stream().filter(m -> m.startsWith(SEED)).forEach(calls::add);
        assertEquals(Set.of(SEED + "SeedMap.get", SEED + "SeedMap.close"), calls);
    }

    @Test
    void savedMapNeverGetsIt() {
        assertBlind("The saved map", "atlas/data/");
        Set<String> used = new TreeSet<>();
        CLASSES.forEach((name, uses) -> {
            if (name.startsWith(SEED)) {
                uses.members.stream().filter(m -> m.startsWith(STORE + ".")).forEach(m -> used.add(m.substring(STORE.length() + 1)));
                for (String type : uses.classes) {
                    assertFalse(type.startsWith(JELLO + "atlas/data/store/") || type.startsWith(JELLO + "atlas/data/Snapshots"), name + " uses " + type);
                    assertFalse(type.startsWith("java/nio/file/") || type.startsWith("java/io/File"), name + " touches files: " + type);
                }
            }
        });
        assertFalse(used.isEmpty(), "the store was renamed: fix this test");
        for (String member : used) {
            assertTrue(Set.of("biomeName", "chunk", "chunkCount", "explored", "has", "ready", "revision").contains(member), "predicted land calls TerrainStore." + member);
        }
    }

    @Test
    void partiesNeverGetIt() {
        assertBlind("A party", "atlas/party/", "network/ping/", "network/NetworkPartyFeed");
        assertNoNetwork();
    }

    @Test
    void syncNeverGetsIt() {
        assertBlind("Sync", "network/", "cosmetics/");
        assertNoNetwork();
    }

    /** Nothing of the seed map talks to a network, only to the game's generator and the map. */
    private static void assertNoNetwork() {
        CLASSES.forEach((name, uses) -> {
            if (name.startsWith(SEED) || name.startsWith(JELLO + "atlas/ui/Seed")) {
                for (String type : uses.classes) {
                    boolean net = type.startsWith("java/net/") || type.startsWith("io/netty/") || type.startsWith("net/minecraft/network/protocol")
                            || type.startsWith(JELLO + "atlas/party/")
                            || type.startsWith(JELLO + "network/") && !outer(type).equals(JELLO + "network/ServerRules") && !type.equals(JELLO + "network/ServerLocks");
                    assertFalse(net, name + " uses " + type);
                }
            }
        });
    }

    @Test
    void exportsNeverGetIt() {
        assertBlind("An export", "atlas/render/", "atlas/ui/PosterView", "atlas/ui/ReliefView", "atlas/ui/StorageView", "atlas/ui/TimelineView",
                "studio/", "atlas/route/");
    }

    @Test
    void jelloAiNeverGetsIt() {
        assertBlind("Jello AI", "ai/", "gui/impl/jello/ai/", "pathing/", "module/impl/world/b5/");
    }

    @Test
    void theSeedGoesNowhere() {
        Set<String> users = usersOf(name -> name.equals(JELLO + "module/impl/world/seed/SeedStore"));
        users.removeIf(name -> name.startsWith(JELLO + "module/") || name.startsWith(JELLO + "command/"));
        assertEquals(new TreeSet<>(List.of(SEED + "SeedMap", JELLO + "atlas/ui/SeedView",
                JELLO + "plugin/PluginSeedsImpl")), users); // a plugin may hand a seed in; none gets one out
        for (Class<?> api : List.of(PluginContext.class, PluginSeeds.class, PluginMap.class)) {
            for (Method method : api.getMethods()) {
                assertFalse(Set.of(long.class, Long.class, OptionalLong.class).contains(method.getReturnType()), method + " could give a plugin the seed");
            }
        }
    }
}
