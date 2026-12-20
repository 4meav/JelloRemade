package com.mentalfrostbyte.jello.plugin;

import com.mentalfrostbyte.jello.plugin.api.PluginSecrets;
import com.mentalfrostbyte.jello.util.vault.TokenVault;

import java.util.Objects;
import java.util.regex.Pattern;

/** A plugin's part of the {@link TokenVault}: every entry is {@code Jello/plugin/<plugin id>/<name>}. */
final class PluginSecretsImpl implements PluginSecrets {
    private static final Pattern NAME = Pattern.compile("[a-z0-9._-]{1,64}");

    private final String pluginId;
    private final TokenVault vault;

    PluginSecretsImpl(String pluginId, TokenVault vault) {
        this.pluginId = pluginId;
        this.vault = vault;
    }

    private String target(String name) {
        if (!NAME.matcher(Objects.requireNonNull(name, "name")).matches()) {
            throw new IllegalArgumentException("A secret's name is 1 to 64 of a-z 0-9 . _ -");
        }
        return "Jello/plugin/" + this.pluginId + "/" + name;
    }

    @Override
    public String read(String name) {
        return this.vault.read(this.target(name));
    }

    @Override
    public boolean save(String name, String secret) {
        return this.vault.write(this.target(name), Objects.requireNonNull(secret, "secret"));
    }

    @Override
    public boolean delete(String name) {
        return this.vault.delete(this.target(name));
    }

    @Override
    public boolean persistent() {
        return this.vault.persistent();
    }

    @Override
    public String where() {
        return this.vault.displayName();
    }
}
