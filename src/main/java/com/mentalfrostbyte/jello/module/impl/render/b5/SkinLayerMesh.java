package com.mentalfrostbyte.jello.module.impl.render.b5;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.core.ClientAsset;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * One voxel mesh per skin (and arm width), built once from the skin's pixels and kept while it is in use: six model
 * parts, one per body part, drawn with the skin texture like the game's own layers. Render thread only.
 */
public final class SkinLayerMesh {
    private static final Logger LOGGER = LoggerFactory.getLogger("Jello/SkinLayers3D");
    private static final int MAX = 64;
    private static final long RETRY_MS = 5000L;
    private static final float INSET = 0.1F;

    /** The parts, any of them null when that layer is empty on this skin. */
    public record Mesh(@Nullable ModelPart hat, @Nullable ModelPart jacket, @Nullable ModelPart rightSleeve,
                       @Nullable ModelPart leftSleeve, @Nullable ModelPart rightPants, @Nullable ModelPart leftPants) {
    }

    private record Key(Identifier texture, boolean slim) {
    }

    private static final Map<Key, Mesh> MESHES = new LinkedHashMap<>(16, 0.75F, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Key, Mesh> eldest) {
            return this.size() > MAX;
        }
    };
    private static final Map<Key, Long> FAILED = new LinkedHashMap<>();

    private record Pixels(int width, int height, int[] argb) {
    }

    /** Downloaded skins' pixels, copied as each one is registered (26.4.1 frees them after the upload). */
    private static final Map<Identifier, Pixels> DOWNLOADED = new ConcurrentHashMap<>();
    private static final int MAX_DOWNLOADED = 256;

    private SkinLayerMesh() {
    }

    /** The mesh for this skin, built on first use; null while its pixels can't be read. */
    public static @Nullable Mesh get(PlayerSkin skin) {
        Key key = new Key(skin.body().texturePath(), skin.model() == PlayerModelType.SLIM);
        Mesh mesh = MESHES.get(key);
        if (mesh != null) {
            return mesh;
        }
        Long failedAt = FAILED.get(key);
        if (failedAt != null && System.currentTimeMillis() - failedAt < RETRY_MS) {
            return null;
        }
        try {
            mesh = build(skin.body(), key.slim());
        } catch (RuntimeException exception) {
            LOGGER.debug("Could not build the 3D layers of {}", key.texture(), exception);
            mesh = null;
        }
        if (mesh == null) {
            FAILED.put(key, System.currentTimeMillis());
            return null;
        }
        FAILED.remove(key);
        MESHES.put(key, mesh);
        return mesh;
    }

    private static @Nullable Mesh build(ClientAsset.Texture body, boolean slim) {
        int[] argb;
        int width;
        int height;
        Minecraft mc = Minecraft.getInstance();
        if (body instanceof ClientAsset.DownloadedTexture) {
            Pixels pixels = DOWNLOADED.get(body.texturePath());
            if (pixels == null) {
                return null;
            }
            width = pixels.width();
            height = pixels.height();
            argb = pixels.argb();
        } else {
            Optional<Resource> resource = mc.getResourceManager().getResource(body.texturePath());
            if (resource.isEmpty()) {
                return null;
            }
            try (InputStream in = resource.get().open(); NativeImage image = NativeImage.read(in)) {
                width = image.getWidth();
                height = image.getHeight();
                argb = pixels(image);
            } catch (Exception exception) {
                LOGGER.debug("Could not read {}", body.texturePath(), exception);
                return null;
            }
        }
        return new Mesh(
                part(argb, width, height, SkinVoxels.HAT),
                part(argb, width, height, SkinVoxels.JACKET),
                part(argb, width, height, slim ? SkinVoxels.RIGHT_SLEEVE_SLIM : SkinVoxels.RIGHT_SLEEVE),
                part(argb, width, height, slim ? SkinVoxels.LEFT_SLEEVE_SLIM : SkinVoxels.LEFT_SLEEVE),
                part(argb, width, height, SkinVoxels.RIGHT_PANTS),
                part(argb, width, height, SkinVoxels.LEFT_PANTS));
    }

    /** Keeps a copy of a downloaded skin's pixels; any thread. Only 64 x 64 and 64 x 32 skins are kept. */
    public static void offer(Identifier texture, NativeImage image) {
        int width = image.getWidth();
        int height = image.getHeight();
        if (width != 64 || (height != 64 && height != 32)) {
            return;
        }
        if (DOWNLOADED.size() >= MAX_DOWNLOADED) {
            DOWNLOADED.clear();
        }
        DOWNLOADED.put(texture, new Pixels(width, height, pixels(image)));
    }

    private static int[] pixels(NativeImage image) {
        int[] argb = new int[image.getWidth() * image.getHeight()];
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                argb[y * image.getWidth() + x] = image.getPixel(x, y);
            }
        }
        return argb;
    }

    /** A model part of one-pixel cubes, every face showing its own pixel. */
    private static @Nullable ModelPart part(int[] argb, int width, int height, SkinVoxels.Box box) {
        List<SkinVoxels.Voxel> voxels = SkinVoxels.build(argb, width, height, box);
        if (voxels.isEmpty()) {
            return null;
        }
        List<ModelPart.Cube> cubes = new ArrayList<>(voxels.size());
        for (SkinVoxels.Voxel voxel : voxels) {
            ModelPart.Cube cube = new ModelPart.Cube(0, 0, voxel.x(), voxel.y(), voxel.z(), 1.0F, 1.0F, 1.0F, 0.0F, 0.0F, 0.0F,
                    false, width, height, faces(voxel.faces()));
            float u0 = (voxel.pu() + INSET) / width;
            float u1 = (voxel.pu() + 1.0F - INSET) / width;
            float v0 = (voxel.pv() + INSET) / height;
            float v1 = (voxel.pv() + 1.0F - INSET) / height;
            for (int i = 0; i < cube.polygons.length; i++) {
                ModelPart.Polygon polygon = cube.polygons[i];
                ModelPart.Vertex[] vertices = polygon.vertices().clone();
                vertices[0] = vertices[0].remap(u1, v0);
                vertices[1] = vertices[1].remap(u0, v0);
                vertices[2] = vertices[2].remap(u0, v1);
                vertices[3] = vertices[3].remap(u1, v1);
                cube.polygons[i] = new ModelPart.Polygon(vertices, polygon.normal());
            }
            cubes.add(cube);
        }
        return new ModelPart(cubes, Map.of());
    }

    private static Set<Direction> faces(int mask) {
        Set<Direction> faces = EnumSet.noneOf(Direction.class);
        if ((mask & SkinVoxels.DOWN) != 0) {
            faces.add(Direction.DOWN);
        }
        if ((mask & SkinVoxels.UP) != 0) {
            faces.add(Direction.UP);
        }
        if ((mask & SkinVoxels.NORTH) != 0) {
            faces.add(Direction.NORTH);
        }
        if ((mask & SkinVoxels.SOUTH) != 0) {
            faces.add(Direction.SOUTH);
        }
        if ((mask & SkinVoxels.WEST) != 0) {
            faces.add(Direction.WEST);
        }
        if ((mask & SkinVoxels.EAST) != 0) {
            faces.add(Direction.EAST);
        }
        return faces;
    }
}
