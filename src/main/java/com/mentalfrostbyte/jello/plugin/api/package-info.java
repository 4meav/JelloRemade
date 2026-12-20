/**
 * The Jello plugin API (version {@link com.mentalfrostbyte.jello.plugin.api.JelloPluginApi#VERSION}). A plugin is a
 * Fabric mod with a {@code "jello"} entrypoint implementing {@link com.mentalfrostbyte.jello.plugin.api.JelloPlugin}.
 * <p>
 * Besides this package, plugins may use these Jello classes, which are part of the API's promise for the same version:
 * {@code module.Module} (through {@link com.mentalfrostbyte.jello.plugin.api.PluginModule}),
 * {@code module.data.ModuleCategory}, the setting classes in {@code module.settings} and {@code module.settings.impl},
 * {@code command.Command}, {@code hud.SigmaHudElement}, {@code hud.ui6.HudUx} for drawing, the event classes in
 * {@code event.impl} and {@code team.sdhq.eventBus.annotations}. Since version 2 also the UI 6 widget kit and canvas,
 * {@code ui6.gfx.Ui6World} and the {@code waypoint} classes; the guide has the exact list. Anything else in Jello may change without notice.
 * Guide for authors: {@code docs/jello6/PLUGINS.md}.
 */
package com.mentalfrostbyte.jello.plugin.api;
