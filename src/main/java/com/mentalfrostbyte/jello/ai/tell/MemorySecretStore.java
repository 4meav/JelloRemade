package com.mentalfrostbyte.jello.ai.tell;

import org.jspecify.annotations.Nullable;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Keeps secrets in memory for this session only (no credential store, and tests). */
public final class MemorySecretStore implements SecretStore {
    private final Map<String, String> secrets = new ConcurrentHashMap<>();

    @Override
    public @Nullable String read(String target) {
        return this.secrets.get(target);
    }

    @Override
    public boolean write(String target, String secret) {
        this.secrets.put(target, secret);
        return true;
    }

    @Override
    public void delete(String target) {
        this.secrets.remove(target);
    }

    @Override
    public boolean persistent() {
        return false;
    }

    @Override
    public String toString() {
        return "MemorySecretStore[" + this.secrets.size() + "]";
    }
}
