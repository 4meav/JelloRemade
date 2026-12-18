package com.mentalfrostbyte.jello.studio.play;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.module.impl.misc.replay.ReplayPlayback;
import com.mentalfrostbyte.jello.studio.media.Library;
import com.mentalfrostbyte.jello.studio.model.CameraPath;
import com.mentalfrostbyte.jello.studio.model.StudioProject;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Drives a replay for Studio: keeps the replayed world at the project's output time {@link #time}, says where the camera
 * is, and keeps the Studio screen up while the replay loads worlds underneath it. There is at most one.
 */
public final class Director {
	/** How far ahead of the clock the replay may be asked to run instead of seeking. */
	private static final double SEEK_AHEAD_MS = 1500.0;
	/** How far behind the clock still counts as "there": the replay cannot step back without rebuilding the world. */
	private static final double BEHIND_MS = 600.0;

	private static @Nullable Director active;
	private static boolean installed;

	private StudioProject project;
	private @Nullable Screen screen;
	private double time;
	private boolean playing;
	private boolean loop;
	private boolean scrubbing;
	private boolean freeView;
	private boolean freeInit;
	private double freeX;
	private double freeY;
	private double freeZ;
	private float freeYaw;
	private float freePitch;
	private float freeFov = 70.0F;
	private @Nullable String error;
	/** The replay file of the running session, as the clip names it. */
	private @Nullable String openReplay;
	/** Another screen is up on purpose (a plane being photographed). */
	private boolean screenHeld;
	private boolean peeking;
	private @Nullable List<StudioProject.CameraKey> draft;
	/** Set while an export runs: the exporter owns the replay clock. */
	private boolean exporting;
	/** The replay has to be (re)started: done on the next tick, never in the middle of a frame. */
	private boolean reloadPending;

	private Director(StudioProject project, Screen screen) {
		this.project = project;
		this.screen = screen;
	}

	private static synchronized void install() {
		if (!installed) {
			installed = true;
			ClientTickEvents.END_CLIENT_TICK.register(mc -> {
				Director d = active;
				if (d != null) {
					d.startPending();
				}
				d = active;
				if (d != null) {
					d.keepScreen(mc);
				}
			});
		}
	}

	public static @Nullable Director active() {
		return active;
	}

	/** Starts directing a project. Leaves whatever world the player is in: the replay builds its own. */
	public static Director open(StudioProject project, Screen screen) {
		install();
		Director current = active;
		if (current != null && current.project == project) {
			current.screen = screen;
			return current;
		}
		if (current != null) {
			current.close();
		}
		Director d = new Director(project, screen);
		active = d;
		Minecraft.getInstance().gameRenderer.setRenderBlockOutline(false);
		d.load(0.0);
		return d;
	}

	/** Ends playback and leaves the replayed world. The caller sets the next screen. */
	public void close() {
		if (active == this) {
			active = null;
		}
		this.screen = null;
		Minecraft mc = Minecraft.getInstance();
		mc.gameRenderer.setRenderBlockOutline(true);
		if (mc.player != null) {
			mc.setCameraEntity(mc.player);
		}
		ReplayPlayback.Session s = ReplayPlayback.current();
		if (s != null && s.studio()) {
			ReplayPlayback.stop();
		}
	}

	/** The screen kept up while this runs (the editor, or the export progress). */
	public void show(Screen screen) {
		this.screen = screen;
	}

	public void holdScreen(boolean on) {
		this.screenHeld = on;
	}

	/** While on, the camera is the path's, even in free view: for drawing the camera-view inset. */
	public void peek(boolean on) {
		this.peeking = on;
	}

	public boolean peeking() {
		return this.peeking;
	}

	public StudioProject project() {
		return this.project;
	}

	/** The exporter renders a copy with its cuts on the beat, then puts the real one back. */
	public void swap(StudioProject other) {
		this.project = other;
	}

	public double time() {
		return this.time;
	}

	public boolean playing() {
		return this.playing;
	}

	public boolean loop() {
		return this.loop;
	}

	public @Nullable String error() {
		return this.error;
	}

	public void toggleLoop() {
		this.loop = !this.loop;
	}

	public void setPlaying(boolean play) {
		if (play && this.time >= this.project.duration() - 0.05) {
			this.seek(0.0);
		}
		this.playing = play;
	}

	/** Moves to an output time. Going back far restarts the replay, which {@link #scrubbing} defers to the release. */
	public void seek(double t) {
		this.time = Math.max(0.0, Math.min(this.project.duration(), t));
	}

	public void scrubbing(boolean on) {
		this.scrubbing = on;
	}

	public void exporting(boolean on) {
		this.exporting = on;
		this.playing = false;
		if (on) {
			this.freeView = false;
		}
	}

	/** The replay is in its world, at (or past) the wanted time, and not loading. */
	public boolean ready() {
		Minecraft mc = Minecraft.getInstance();
		ReplayPlayback.Session s = ReplayPlayback.current();
		return !this.reloadPending && s != null && s.studio() && !s.seeking() && mc.level != null && mc.player != null
				&& this.error == null;
	}

	/** True while the replay is being built or wound to the wanted time. */
	public boolean loading() {
		if (this.error != null) {
			return false;
		}
		if (!this.ready()) {
			return true;
		}
		ReplayPlayback.Session s = ReplayPlayback.current();
		return s != null && Math.abs(this.wantedMs() - s.reachedMs()) > SEEK_AHEAD_MS;
	}

	private double wantedMs() {
		return this.project.replayMsAt(Math.min(this.time, Math.max(0.0, this.project.duration() - 0.001)));
	}

	private @Nullable String replayAt(double t) {
		int index = this.project.clipAt(t);
		return index < 0 ? null : this.project.clips.get(index).replay;
	}

	/** Asks for the replay of the clip at {@code t} to be (re)started. */
	public void load(double t) {
		this.time = Math.max(0.0, Math.min(this.project.duration(), t));
		this.error = null;
		this.reloadPending = true;
	}

	/**
	 * Winds the running clip's replay to output time {@code t}. Forward is immediate; going back rebuilds the world,
	 * which waits for the tick.
	 */
	public void windTo(double t) {
		ReplayPlayback.Session s = ReplayPlayback.current();
		int ms = (int) this.project.replayMsAt(Math.min(t, Math.max(0.0, this.project.duration() - 0.001)));
		if (s == null || ms < s.reachedMs()) {
			this.load(t);
		} else {
			ReplayPlayback.seekTo(ms);
		}
	}

	/** Starting a replay leaves a world and builds another, which only works outside rendering. */
	private void startPending() {
		if (!this.reloadPending) {
			return;
		}
		this.reloadPending = false;
		String replay = this.replayAt(this.time);
		if (replay == null) {
			this.error = JelloText.t("studio.play.noClips", "This project has no clips");
			return;
		}
		Path file = Library.resolve(replay);
		if (!Files.isRegularFile(file)) {
			this.error = JelloText.t("studio.play.replayGone", "The replay this clip was cut from is gone");
			return;
		}
		this.openReplay = replay;
		this.error = ReplayPlayback.startStudio(file, (int) this.wantedMs());
	}

	/** Once a rendered frame: advances playback and keeps the replay with the output time. */
	public void frame(double dt) {
		if (this.exporting || this.reloadPending || this.error != null) {
			return;
		}
		ReplayPlayback.Session s = ReplayPlayback.current();
		if (s == null || !s.studio()) {
			this.error = JelloText.t("studio.export.replayStopped", "The replay stopped");
			this.playing = false;
			return;
		}
		boolean ready = this.ready();
		double duration = this.project.duration();
		if (this.playing && ready && !this.scrubbing) {
			this.time += dt;
			if (this.time >= duration) {
				if (this.loop) {
					this.time = 0.0;
				} else {
					this.time = duration;
					this.playing = false;
				}
			}
		}
		this.follow(s, ready);
		this.aimCamera();
	}

	private void follow(ReplayPlayback.Session s, boolean ready) {
		if (s.seeking()) {
			return;
		}
		double wanted = this.wantedMs();
		String replay = this.replayAt(this.time);
		double behind = s.reachedMs() - wanted;
		boolean other = replay != null && !replay.equals(this.openReplay);
		if (other || behind > BEHIND_MS && !this.scrubbing) {
			this.load(this.time);
			return;
		}
		if (!ready) {
			return;
		}
		double ahead = wanted - s.reachedMs();
		if (ahead > (this.playing ? SEEK_AHEAD_MS : 60.0)) {
			this.windTo(this.time);
			return;
		}
		boolean run = this.playing && !this.scrubbing && ahead > -150.0;
		ReplayPlayback.setPaused(!run);
		if (run) {
			float speed = (float) this.project.speedAt(this.time);
			// Nudge the tick speed to close what drift is left.
			ReplayPlayback.setSpeed((float) Math.max(0.05, speed * (1.0 + Math.max(-0.25, Math.min(0.25, ahead / 600.0)))));
		}
	}

	// ---- camera ----

	public boolean freeView() {
		return this.freeView;
	}

	public void setFreeView(boolean on) {
		if (on && !this.freeView) {
			CameraPath.Pose pose = this.pose();
			if (pose != null) {
				this.placeFree(pose.x(), pose.y(), pose.z(), pose.yaw(), pose.pitch(), pose.fov());
			} else {
				this.freeFromView();
			}
		}
		this.freeView = on;
	}

	private void freeFromView() {
		Camera camera = Minecraft.getInstance().gameRenderer.mainCamera();
		Vec3 at = camera.position();
		this.placeFree(at.x, at.y, at.z, camera.yRot(), camera.xRot(), this.freeFov);
	}

	private void placeFree(double x, double y, double z, float yaw, float pitch, float fov) {
		this.freeX = x;
		this.freeY = y;
		this.freeZ = z;
		this.freeYaw = yaw;
		this.freePitch = pitch;
		this.freeFov = fov;
		this.freeInit = true;
	}

	/** Flies the free camera with WASD, space and shift (control is faster). */
	public void fly(double dt) {
		if (!this.freeView) {
			return;
		}
		double forward = key(InputConstants.KEY_W) - key(InputConstants.KEY_S);
		double left = key(InputConstants.KEY_A) - key(InputConstants.KEY_D);
		double up = key(InputConstants.KEY_SPACE) - key(InputConstants.KEY_LSHIFT);
		double speed = (InputConstants.isKeyDown(InputConstants.KEY_LCONTROL) ? 40.0 : 12.0) * dt;
		double yaw = Math.toRadians(this.freeYaw);
		double sin = Math.sin(yaw);
		double cos = Math.cos(yaw);
		this.freeX += (-sin * forward + cos * left) * speed;
		this.freeZ += (cos * forward + sin * left) * speed;
		this.freeY += up * speed;
	}

	private static double key(int code) {
		return InputConstants.isKeyDown(code) ? 1.0 : 0.0;
	}

	public void look(float yaw, float pitch) {
		this.freeYaw += yaw;
		this.freePitch = Math.max(-90.0F, Math.min(90.0F, this.freePitch + pitch));
	}

	public void freeFov(float change) {
		this.freeFov = Math.max(20.0F, Math.min(110.0F, this.freeFov + change));
	}

	/** Where the camera is meant to be now; null means "through the recording player's eyes". */
	public CameraPath.@Nullable Pose pose() {
		if (this.freeView && this.freeInit && !this.peeking) {
			return new CameraPath.Pose(this.freeX, this.freeY, this.freeZ, this.freeYaw, this.freePitch, 0.0F,
					this.freeFov, false, 20.0, 2.0F);
		}
		CameraPath.Pose pose = this.project.cameraAt(this.draft != null ? this.draft : this.project.camera, this.time);
		if (pose != null && this.project.aim.equals("player")) {
			ReplayPlayback.Session s = ReplayPlayback.current();
			Entity avatar = s == null ? null : s.avatar();
			if (avatar != null) {
				Vec3 eyes = avatar.getEyePosition();
				float[] look = CameraPath.lookAt(pose.x(), pose.y(), pose.z(), eyes.x, eyes.y, eyes.z);
				pose = new CameraPath.Pose(pose.x(), pose.y(), pose.z(), look[0], look[1], pose.roll(), pose.fov(), pose.focus(),
						pose.focusDistance(), pose.aperture());
			}
		}
		return pose;
	}

	/** Keys to play instead of the project's, to try a move before keeping it; null to go back. */
	public void draft(@Nullable List<StudioProject.CameraKey> keys) {
		this.draft = keys;
	}

	/** The point of view: with no camera path the game looks out of the recording player. */
	private void aimCamera() {
		Minecraft mc = Minecraft.getInstance();
		ReplayPlayback.Session s = ReplayPlayback.current();
		if (s == null || mc.player == null) {
			return;
		}
		Entity wanted = this.pose() == null ? s.avatar() : mc.player;
		if (wanted != null && mc.getCameraEntity() != wanted) {
			mc.setCameraEntity(wanted);
		}
	}

	/** Focus and aperture for depth of field now, from the camera path or a depth-of-field effect; null for none. */
	public double @Nullable [] lens() {
		if (this.freeView && !this.peeking) {
			return null;
		}
		for (StudioProject.Fx fx : this.project.fx) {
			if (fx.type.equals("dof") && this.time >= fx.start && this.time < fx.end) {
				return new double[]{fx.a > 0.0 ? fx.a : 20.0, fx.b > 0.0 ? fx.b : 2.0};
			}
		}
		CameraPath.Pose pose = CameraPath.sample(this.project.camera, this.time);
		return pose != null && pose.focus() ? new double[]{pose.focusDistance(), pose.aperture()} : null;
	}

	/** For the camera mixin: the pose to force on the game's camera, or null to leave it alone. */
	public static CameraPath.@Nullable Pose cameraOverride() {
		Director d = active;
		if (d == null) {
			return null;
		}
		ReplayPlayback.Session s = ReplayPlayback.current();
		return s != null && s.studio() ? d.pose() : null;
	}

	/** Brings the camera up to date outside {@link #frame} (the exporter's clock). */
	public void exportAt(double t) {
		this.time = t;
		this.aimCamera();
	}

	/** True when the clip at {@code t} comes from a replay other than the running one. */
	public boolean needsReload(double t) {
		String replay = this.replayAt(t);
		ReplayPlayback.Session s = ReplayPlayback.current();
		return replay != null && (s == null || !replay.equals(this.openReplay)
				|| s.reachedMs() - this.project.replayMsAt(t) > BEHIND_MS);
	}

	// ---- screen ----

	/** Loading a world swaps screens underneath us; put the Studio screen back. */
	private void keepScreen(Minecraft mc) {
		Screen mine = this.screen;
		if (mine == null || this.screenHeld || mc.gui.screen() == mine || mc.level == null || mc.player == null) {
			return;
		}
		ReplayPlayback.Session s = ReplayPlayback.current();
		if (s != null && s.studio()) {
			mc.gui.setScreen(mine);
		}
	}
}
