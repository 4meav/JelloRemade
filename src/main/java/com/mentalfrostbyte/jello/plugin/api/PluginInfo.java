package com.mentalfrostbyte.jello.plugin.api;

import java.util.List;

/**
 * What a plugin says about itself, read from its {@code fabric.mod.json}: the standard fields (id, name, version,
 * description, authors, contact) and its {@code "jello:plugin"} block ({@code api}, {@code legitSafe},
 * {@code needsRestart}, {@code minJello}).
 *
 * @param id           the Fabric mod id
 * @param apiVersion   the plugin API version it was built for (0 when it does not say)
 * @param legitSafe    the author's promise that it only adds what servers allow, so it may run in Jello Legit
 * @param needsRestart turning it on or off takes effect after a restart (it sets things up only at start)
 * @param minJello     the oldest Jello version it runs on, or null
 * @param website      homepage, or null
 * @param sources      source code link, or null
 * @param issues       issue tracker link, or null
 */
public record PluginInfo(String id, String name, String version, String description, List<String> authors, int apiVersion,
                         boolean legitSafe, boolean needsRestart, String minJello, String website, String sources, String issues) {
    public PluginInfo {
        authors = List.copyOf(authors);
    }

    /** "by A, B", or "" when no author is given. */
    public String byline() {
        return this.authors.isEmpty() ? "" : "by " + String.join(", ", this.authors);
    }
}
