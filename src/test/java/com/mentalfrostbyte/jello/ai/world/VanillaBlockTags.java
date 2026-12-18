package com.mentalfrostbyte.jello.ai.world;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystem;
import java.nio.file.FileSystemAlreadyExistsException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.tags.TagLoader;
import net.minecraft.world.level.block.Block;

/**
 * Binds the vanilla block tags from the Minecraft jar's data folder, the way a server's tag packet would, for tests
 * that classify blocks. (The vanilla pack resource manager finds nothing on the dev test classpath.)
 */
final class VanillaBlockTags {
    private static final String ROOT = "data/minecraft/tags/block/";

    private VanillaBlockTags() {
    }

    /** Returns how many tags were bound. */
    static int bind() throws IOException {
        URL probe = Block.class.getClassLoader().getResource(ROOT + "climbable.json");
        if (probe == null) {
            throw new IOException("vanilla block tags not on the classpath");
        }
        Map<String, JsonObject> files = new HashMap<>();
        URI uri = URI.create(probe.toString());
        if ("jar".equals(uri.getScheme())) {
            FileSystem fs;
            try {
                fs = FileSystems.newFileSystem(uri, Map.of());
            } catch (FileSystemAlreadyExistsException e) {
                fs = FileSystems.getFileSystem(uri);
            }
            read(fs.getPath("/" + ROOT), files);
        } else {
            read(Path.of(uri).getParent(), files);
        }
        Map<TagKey<Block>, List<Holder<Block>>> tags = new HashMap<>();
        Map<String, Set<Holder<Block>>> resolved = new HashMap<>();
        for (String name : files.keySet()) {
            Set<Holder<Block>> blocks = resolve(name, files, resolved, new LinkedHashSet<>());
            tags.put(TagKey.create(Registries.BLOCK, Identifier.parse("minecraft:" + name)), new ArrayList<>(blocks));
        }
        BuiltInRegistries.BLOCK.prepareTagReload(new TagLoader.LoadResult<>(Registries.BLOCK, tags)).apply();
        return tags.size();
    }

    private static void read(Path root, Map<String, JsonObject> files) throws IOException {
        try (Stream<Path> walk = Files.walk(root)) {
            for (Path file : (Iterable<Path>) walk.filter(p -> p.toString().endsWith(".json"))::iterator) {
                String name = root.relativize(file).toString().replace('\\', '/');
                name = name.substring(0, name.length() - ".json".length());
                try (Reader reader = new InputStreamReader(Files.newInputStream(file), StandardCharsets.UTF_8)) {
                    files.put(name, JsonParser.parseReader(reader).getAsJsonObject());
                }
            }
        }
    }

    private static Set<Holder<Block>> resolve(String name, Map<String, JsonObject> files, Map<String, Set<Holder<Block>>> done,
                                              Set<String> visiting) {
        Set<Holder<Block>> known = done.get(name);
        if (known != null) {
            return known;
        }
        Set<Holder<Block>> out = new LinkedHashSet<>();
        JsonObject file = files.get(name);
        if (file == null || !visiting.add(name)) {
            return out;
        }
        for (JsonElement value : file.getAsJsonArray("values")) {
            String id = value.isJsonObject() ? value.getAsJsonObject().get("id").getAsString() : value.getAsString();
            if (id.startsWith("#")) {
                Identifier tag = Identifier.parse(id.substring(1));
                out.addAll(resolve(tag.getPath(), files, done, visiting));
            } else {
                BuiltInRegistries.BLOCK.get(Identifier.parse(id)).ifPresent(out::add);
            }
        }
        visiting.remove(name);
        done.put(name, out);
        return out;
    }
}
