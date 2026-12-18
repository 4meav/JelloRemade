package com.mentalfrostbyte.jello.music.spotify.vault;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Keeps secrets for this launch only (macOS and Linux for now, and tests). */
public final class MemoryVault implements TokenVault {
    private final Map<String, String> secrets = new ConcurrentHashMap<>();

    @Override
    public String read(String target) {
        return this.secrets.get(target);
    }

    @Override
    public boolean write(String target, String secret) {
        this.secrets.put(target, secret);
        return true;
    }

    @Override
    public boolean delete(String target) {
        this.secrets.remove(target);
        return true;
    }

    @Override
    public boolean persistent() {
        return false;
    }

    @Override
    public String displayName() {
        return "memory";
    }
}
