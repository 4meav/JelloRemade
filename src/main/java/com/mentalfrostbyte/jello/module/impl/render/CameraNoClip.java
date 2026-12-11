package com.mentalfrostbyte.jello.module.impl.render;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M5's.
 * Upstream: module.impl.render.CameraNoClip.
 * <p>Renamed from "CameraNoClip" (research 07 §B); the legacy name keeps old configs and keybinds loading.
 */
@InDevelopment
public class CameraNoClip extends Module {
	public CameraNoClip() {
		super(ModuleCategory.RENDER, "CameraTweaks", "Camera clips through walls in F5");
		this.addLegacyName("CameraNoClip");
	}
}
