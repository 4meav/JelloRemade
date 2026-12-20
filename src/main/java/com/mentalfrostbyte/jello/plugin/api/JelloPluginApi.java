package com.mentalfrostbyte.jello.plugin.api;

/**
 * Version numbers and names of the Jello plugin API. A plugin says which API version it was built for in its
 * {@code fabric.mod.json} ({@code "custom": {"jello:plugin": {"api": 2}}}); Jello starts it only when
 * {@link #MIN_SUPPORTED} &lt;= that number &lt;= {@link #VERSION}.
 * <p>
 * {@link #VERSION} goes up when something is added to the API, {@link #MIN_SUPPORTED} only when something a plugin may
 * use is removed or changed incompatibly.
 * <p>
 * Both numbers are also in Jello's own {@code fabric.mod.json} ({@code "custom": {"jello:pluginApi": {"version": ...,
 * "minSupported": ...}}}), where the launcher reads them without running code. Change both together; a test checks.
 */
public final class JelloPluginApi {
    /**
     * The API version this Jello provides.
     * <ol>
     *   <li>Modules, HUD elements, commands, Spotlight actions, settings, event listeners.</li>
     *   <li>Screens, notifications, background tasks, secrets, translations, the world seed.</li>
     * </ol>
     */
    public static final int VERSION = 2;
    /** The oldest API version this Jello still runs. */
    public static final int MIN_SUPPORTED = 1;
    /** The Fabric entrypoint a plugin's {@link JelloPlugin} is declared under. */
    public static final String ENTRYPOINT = "jello";
    /** The key of the plugin's block under {@code "custom"} in {@code fabric.mod.json}. */
    public static final String METADATA_KEY = "jello:plugin";

    private JelloPluginApi() {
    }
}
