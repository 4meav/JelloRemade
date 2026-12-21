package com.mentalfrostbyte.jello.screenshots;

import org.junit.jupiter.api.Test;
import org.newdawn.slick.opengl.Texture;

import java.lang.reflect.Proxy;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ThumbnailsSweepTest {
    private final AtomicInteger released = new AtomicInteger();

    private Texture texture() {
        return (Texture) Proxy.newProxyInstance(Texture.class.getClassLoader(), new Class<?>[]{Texture.class}, (proxy, method, args) -> {
            if (method.getName().equals("release")) {
                this.released.incrementAndGet();
            }
            return method.getReturnType() == int.class ? 0 : method.getReturnType() == float.class ? 0.0F
                    : method.getReturnType() == boolean.class ? false : null;
        });
    }

    @Test
    void letsGoOfOnlyTheUnseenOnes() {
        long start = TimeUnit.HOURS.toMillis(10);
        Thumbnails.put("GRID:old", this.texture(), start);
        Thumbnails.put("GRID:recent", this.texture(), start + Thumbnails.UNSEEN_MS - TimeUnit.SECONDS.toMillis(10));
        int before = Thumbnails.kept();

        Thumbnails.sweep(start + Thumbnails.UNSEEN_MS);
        assertEquals(1, this.released.get(), "five minutes unseen");
        assertEquals(before - 1, Thumbnails.kept());

        Thumbnails.sweep(start + Thumbnails.UNSEEN_MS + TimeUnit.SECONDS.toMillis(15));
        assertEquals(1, this.released.get(), "sweeps only every 30 s");

        Thumbnails.sweep(start + Thumbnails.UNSEEN_MS + TimeUnit.SECONDS.toMillis(30));
        assertEquals(1, this.released.get(), "the other was seen 40 s ago");

        Thumbnails.sweep(start + 2 * Thumbnails.UNSEEN_MS);
        assertEquals(2, this.released.get());
        assertEquals(before - 2, Thumbnails.kept());
    }
}
