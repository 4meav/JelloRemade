package com.mentalfrostbyte.jello.module.impl.misc;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender3D;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.misc.noteblock.NbsSong;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6World;
import com.mentalfrostbyte.jello.util.game.MinecraftUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.NoteBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import com.mentalfrostbyte.compat.MthCompat;

/**
 * Plays a Note Block Studio song on the noteblocks around you: it tunes them by right-clicking, then hits them in time.
 * Songs are the {@code .nbs} files in {@code sigma5/nbs} (read when the client starts, as upstream); with none, the
 * bundled demo song plays. Survival only (in creative a hit breaks the noteblock).
 * <p>Fixes vs upstream:
 * <ul>
 * <li>Timing: it played one song tick every {@code tempo} game ticks (a 10 t/s song at 2 t/s); now song ticks follow
 * the song's tempo, several per game tick above 20 t/s.</li>
 * <li>Instruments: its per-instrument count never incremented, so any noteblock with the right pitch played any
 * instrument. Now a note plays on a noteblock of its instrument; only an instrument with no noteblock in reach (or a
 * custom one) falls back to spare noteblocks.</li>
 * <li>Tuning: it only bumped noteblocks that shared a pitch until all pitches differed, and learned each pitch from the
 * sound of hitting it. Now each noteblock is assigned a note the song needs (fewest clicks first) and tuned to it,
 * reading the pitch from the block state.</li>
 * <li>It never released the hit, so the server kept "breaking" the last noteblock (crack animation); each hit is now
 * followed by an abort. Noteblocks with a block on top (silent) are skipped. Keys outside the noteblock range are
 * moved by octaves instead of being dropped.</li>
 * <li>It NPE'd when enabled without a world; it now starts when you are in one. Non-NBS files and dotfiles in
 * {@code sigma5/nbs} are no longer listed. NBS version 4+ files load (see {@link NbsSong}).</li>
 * </ul>
 */
public class NoteblockPlayer extends Module {
	private static final String DEMO_SONG = "/assets/sigma/gui/music/rememberthis.nbs";
	/** NBS instrument ids 0-15 in Note Block Studio order. */
	private static final NoteBlockInstrument[] NBS_INSTRUMENTS = {
		NoteBlockInstrument.HARP, NoteBlockInstrument.BASS, NoteBlockInstrument.BASEDRUM, NoteBlockInstrument.SNARE,
		NoteBlockInstrument.HAT, NoteBlockInstrument.GUITAR, NoteBlockInstrument.FLUTE, NoteBlockInstrument.BELL,
		NoteBlockInstrument.CHIME, NoteBlockInstrument.XYLOPHONE, NoteBlockInstrument.IRON_XYLOPHONE,
		NoteBlockInstrument.COW_BELL, NoteBlockInstrument.DIDGERIDOO, NoteBlockInstrument.BIT, NoteBlockInstrument.BANJO,
		NoteBlockInstrument.PLING
	};
	private static final int NOTES = 25;
	/** Ticks to wait for the server's block update after a tuning click before clicking that noteblock again. */
	private static final int TUNE_WAIT_TICKS = 10;

	/** A noteblock in reach and the note it is assigned (-1: none). */
	private static final class Noteblock {
		final BlockPos pos;
		final NoteBlockInstrument instrument;
		int target = -1;
		int clickedAtTick = Integer.MIN_VALUE;
		int noteWhenClicked = -1;

		Noteblock(BlockPos pos, NoteBlockInstrument instrument) {
			this.pos = pos;
			this.instrument = instrument;
		}
	}

	private final List<String> songs;
	private @Nullable NbsSong song;
	private boolean started;
	private int ticks;
	private int songTick;
	private double songTime;
	private @Nullable BlockPos scannedFrom;
	private boolean rescan;
	private final List<Noteblock> noteblocks = new ArrayList<>();
	private final Map<NoteBlockInstrument, Noteblock[]> byInstrument = new EnumMap<>(NoteBlockInstrument.class);
	/** Notes of instruments with no noteblock in reach (and custom instruments), on spare noteblocks. */
	private final Noteblock[] fallback = new Noteblock[NOTES];
	private final List<BlockPos> highlighted = new ArrayList<>();

	public NoteblockPlayer() {
		super(ModuleCategory.MISC, "NoteblockPlayer", "Plays noteblocks! Needs NBS files in sigma5/nbs");
		this.songs = listSongs();
		// As upstream: the setting only exists when there are songs.
		if (!this.songs.isEmpty()) {
			this.registerSetting(new ModeSetting("Song", "songs", 0, this.songs.toArray(new String[0])));
		}
	}

	private static File songDir() {
		return new File(Client.getInstance().file, "nbs");
	}

	private static List<String> listSongs() {
		String[] names = songDir().list((dir, name) -> !name.startsWith(".") && name.toLowerCase(Locale.ROOT).endsWith(".nbs"));
		if (names == null) {
			return List.of();
		}
		Arrays.sort(names, String.CASE_INSENSITIVE_ORDER);
		return List.of(names);
	}

	@Override
	public void onEnable() {
		this.reset();
	}

	@Override
	public void onDisable() {
		this.reset();
	}

	private void reset() {
		this.started = false;
		this.song = null;
		this.noteblocks.clear();
		this.byInstrument.clear();
		Arrays.fill(this.fallback, null);
		this.highlighted.clear();
		this.scannedFrom = null;
		this.rescan = false;
	}

	@EventTarget
	public void onMotion(EventMotion event) {
		if (!event.isPre() || mc.player == null || mc.level == null || mc.gameMode == null || mc.getConnection() == null) {
			return;
		}
		this.ticks++;
		if (mc.gameMode.getPlayerMode() != GameType.SURVIVAL) {
			MinecraftUtil.addChatMessage(mc.gameMode.getPlayerMode() == GameType.CREATIVE
				? "§c" + JelloText.t("modtext.noteblockplayer.creative", "NoteBlockPlayer isn't available in creative mode!") : "§c" + JelloText.t("modtext.noteblockplayer.survival", "NoteBlockPlayer only works in survival mode!"));
			this.setEnabled(false);
			return;
		}
		if (!this.started) {
			this.started = true;
			if (!this.start()) {
				this.setEnabled(false);
			}
			return;
		}
		NbsSong song = this.song;
		if (song == null) {
			return;
		}
		if (this.rescan || this.scannedFrom == null || !this.scannedFrom.closerThan(mc.player.blockPosition(), 2.0)) {
			this.scanAndAssign(song);
		}
		if (this.tune(event)) {
			return;
		}
		this.play(event, song);
	}

	/** Loads the song and finds the noteblocks; false when there is nothing to play. */
	private boolean start() {
		NbsSong song;
		if (this.songs.isEmpty()) {
			MinecraftUtil.addChatMessage("§c" + JelloText.t("modtext.noteblockplayer.noSong", "No Song available! Place NBS formated files in sigma5/nbs and restart the client to try again!"));
			MinecraftUtil.addChatMessage("§c" + JelloText.t("modtext.noteblockplayer.demo", "Playing the only integrated demo song!"));
			try (InputStream input = NoteblockPlayer.class.getResourceAsStream(DEMO_SONG)) {
				song = input != null ? NbsSong.read(input, "Remember This") : null;
			} catch (IOException exception) {
				song = null;
			}
			if (song == null) {
				MinecraftUtil.addChatMessage("§c" + JelloText.t("modtext.noteblockplayer.demoError", "Error loading included song, wtf!"));
				return false;
			}
		} else {
			String file = this.getStringSettingValueByName("Song");
			try (InputStream input = new FileInputStream(new File(songDir(), file))) {
				song = NbsSong.read(input, file.substring(0, file.length() - 4));
			} catch (IOException exception) {
				MinecraftUtil.addChatMessage("§c" + JelloText.t("modtext.noteblockplayer.loadError", "Error loading song! ({0})", exception.getMessage()));
				return false;
			}
		}
		if (song.length() == 0) {
			MinecraftUtil.addChatMessage("§c" + JelloText.t("modtext.noteblockplayer.empty", "The song has no notes!"));
			return false;
		}

		this.song = song;
		this.songTick = 0;
		this.songTime = 1.0;
		MinecraftUtil.addChatMessage(JelloText.t("modtext.noteblockplayer.playing", "Now Playing: {0}", song.name()) + (song.author().isBlank() ? "" : JelloText.t("modtext.noteblockplayer.by", " §7by {0}", song.author())));
		this.scanAndAssign(song);
		if (this.noteblocks.isEmpty()) {
			MinecraftUtil.addChatMessage("§c" + JelloText.t("modtext.noteblockplayer.none", "No noteblocks in reach! (each needs air above it)"));
			return false;
		}
		return true;
	}

	/** Finds the playable noteblocks in reach and gives each a note the song needs. */
	private void scanAndAssign(NbsSong song) {
		this.rescan = false;
		this.scannedFrom = mc.player.blockPosition();
		this.noteblocks.clear();
		this.byInstrument.clear();
		Arrays.fill(this.fallback, null);

		int radius = Mth.ceil(mc.player.blockInteractionRange()) + 1;
		BlockPos eye = BlockPos.containing(mc.player.getEyePosition());
		for (BlockPos pos : BlockPos.betweenClosed(eye.offset(-radius, -radius, -radius), eye.offset(radius, radius, radius))) {
			BlockState state = mc.level.getBlockState(pos);
			if (state.getBlock() instanceof NoteBlock && state.getValue(NoteBlock.INSTRUMENT).isTunable()
				&& mc.level.getBlockState(pos.above()).isAir() && mc.player.isWithinBlockInteractionRange(pos, 0.0)) {
				this.noteblocks.add(new Noteblock(pos.immutable(), state.getValue(NoteBlock.INSTRUMENT)));
			}
		}

		Map<NoteBlockInstrument, List<Noteblock>> blocks = new EnumMap<>(NoteBlockInstrument.class);
		for (Noteblock block : this.noteblocks) {
			blocks.computeIfAbsent(block.instrument, instrument -> new ArrayList<>()).add(block);
		}
		Map<NoteBlockInstrument, Set<Integer>> needed = new EnumMap<>(NoteBlockInstrument.class);
		Set<Integer> fallbackNeeded = new TreeSet<>();
		for (List<NbsSong.Note> notes : song.ticks()) {
			for (NbsSong.Note note : notes) {
				NoteBlockInstrument instrument = instrumentOf(note);
				if (instrument != null && blocks.containsKey(instrument)) {
					needed.computeIfAbsent(instrument, i -> new TreeSet<>()).add(noteOf(note));
				} else {
					fallbackNeeded.add(noteOf(note));
				}
			}
		}

		Set<Noteblock> used = new HashSet<>();
		for (Map.Entry<NoteBlockInstrument, Set<Integer>> entry : needed.entrySet()) {
			Noteblock[] table = new Noteblock[NOTES];
			assign(entry.getValue(), blocks.get(entry.getKey()), table, used);
			this.byInstrument.put(entry.getKey(), table);
		}
		List<Noteblock> spare = new ArrayList<>(this.noteblocks);
		spare.removeAll(used);
		assign(fallbackNeeded, spare, this.fallback, used);
	}

	/** Assigns each note a noteblock: one already on that note first, then the one needing the fewest clicks. */
	private static void assign(Set<Integer> notes, List<Noteblock> blocks, Noteblock[] table, Set<Noteblock> used) {
		List<Integer> open = new ArrayList<>();
		for (int note : notes) {
			Noteblock match = null;
			for (Noteblock block : blocks) {
				if (!used.contains(block) && currentNote(block) == note) {
					match = block;
					break;
				}
			}
			if (match != null) {
				claim(match, note, table, used);
			} else {
				open.add(note);
			}
		}
		for (int note : open) {
			Noteblock best = null;
			int bestClicks = Integer.MAX_VALUE;
			for (Noteblock block : blocks) {
				int clicks = Math.floorMod(note - currentNote(block), NOTES);
				if (!used.contains(block) && clicks < bestClicks) {
					best = block;
					bestClicks = clicks;
				}
			}
			if (best == null) {
				return; // more notes than noteblocks: the rest stay silent
			}
			claim(best, note, table, used);
		}
	}

	private static void claim(Noteblock block, int note, Noteblock[] table, Set<Noteblock> used) {
		block.target = note;
		table[note] = block;
		used.add(block);
	}

	/** Right-clicks one noteblock that is not on its note yet; true while tuning is not done. */
	private boolean tune(EventMotion event) {
		boolean tuning = false;
		for (Noteblock block : this.noteblocks) {
			if (block.target < 0) {
				continue;
			}
			int note = currentNote(block);
			if (note < 0) {
				this.rescan = true;
				return true;
			}
			if (note == block.target) {
				continue;
			}
			tuning = true;
			boolean answered = note != block.noteWhenClicked;
			if (!answered && this.ticks - block.clickedAtTick < TUNE_WAIT_TICKS) {
				continue; // the last click's block update has not arrived yet
			}
			block.clickedAtTick = this.ticks;
			block.noteWhenClicked = note;
			this.aimAt(event, block.pos);
			this.highlighted.clear();
			this.highlighted.add(block.pos);
			BlockPos pos = block.pos;
			event.attackPost(() -> this.rightClick(pos));
			return true;
		}
		return tuning;
	}

	private void rightClick(BlockPos pos) {
		if (mc.player == null || mc.gameMode == null) {
			return;
		}
		Direction face = this.faceFor(pos);
		// A mob head in hand on the top face would place the head instead of tuning.
		if (face == Direction.UP && mc.player.getMainHandItem().is(ItemTags.NOTE_BLOCK_TOP_INSTRUMENTS)) {
			Vec3 delta = mc.player.getEyePosition().subtract(Vec3.atCenterOf(pos));
			face = Direction.getApproximateNearest(delta.x, 0.0, delta.z);
		}
		Vec3 hit = Vec3.atCenterOf(pos).add(face.getStepX() * 0.5, face.getStepY() * 0.5, face.getStepZ() * 0.5);
		mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, new BlockHitResult(hit, face, pos, false));
		mc.player.swing(InteractionHand.MAIN_HAND, mc.player.getMainHandItem().getAttackAnimation(), false);
	}

	/** Advances the song by its tempo and hits the noteblocks of every song tick that is due. */
	private void play(EventMotion event, NbsSong song) {
		this.songTime += song.tempo() / 20.0;
		List<BlockPos> hits = new ArrayList<>();
		while (this.songTime >= 1.0) {
			this.songTime -= 1.0;
			for (NbsSong.Note note : song.notesAt(this.songTick)) {
				Noteblock block = this.blockFor(note);
				if (block != null && !hits.contains(block.pos) && currentNote(block) == block.target
					&& mc.player.isWithinBlockInteractionRange(block.pos, 0.0)) {
					hits.add(block.pos);
				}
			}
			this.songTick = (this.songTick + 1) % song.length();
		}
		if (hits.isEmpty()) {
			return;
		}
		this.aimAt(event, hits.get(0));
		this.highlighted.clear();
		this.highlighted.addAll(hits);
		event.attackPost(() -> {
			if (mc.player == null || mc.getConnection() == null) {
				return;
			}
			for (BlockPos pos : hits) {
				Direction face = this.faceFor(pos);
				// The hit plays the note; the abort ends the dig so the server does not keep "breaking" the block.
				mc.getConnection().send(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK, pos, face));
				mc.getConnection().send(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.ABORT_DESTROY_BLOCK, pos, face));
			}
			mc.player.swing(InteractionHand.MAIN_HAND, mc.player.getMainHandItem().getAttackAnimation(), false);
		});
	}

	private @Nullable Noteblock blockFor(NbsSong.Note note) {
		NoteBlockInstrument instrument = instrumentOf(note);
		Noteblock[] table = instrument != null ? this.byInstrument.get(instrument) : null;
		return (table != null ? table : this.fallback)[noteOf(note)];
	}

	/** The top face, or the bottom one for a noteblock above your eyes (as upstream). */
	private Direction faceFor(BlockPos pos) {
		return pos.getY() + 0.5 > mc.player.getEyeY() ? Direction.DOWN : Direction.UP;
	}

	private void aimAt(EventMotion event, BlockPos pos) {
		Direction face = this.faceFor(pos);
		Vec3 target = Vec3.atCenterOf(pos).add(0.0, face.getStepY() * 0.5, 0.0);
		Vec3 delta = target.subtract(mc.player.getEyePosition());
		double horizontal = Math.sqrt(delta.x * delta.x + delta.z * delta.z);
		float yaw = (float) Math.toDegrees(Math.atan2(delta.z, delta.x)) - 90.0F;
		float pitch = (float) -Math.toDegrees(Math.atan2(delta.y, horizontal));
		event.setYaw(mc.player.getYRot() + Mth.wrapDegrees(yaw - mc.player.getYRot()));
		event.setPitch(MthCompat.clamp(pitch, -90.0F, 90.0F));
	}

	/** The noteblock's note from the block state, or -1 when it is no longer a playable noteblock. */
	private static int currentNote(Noteblock block) {
		BlockState state = mc.level.getBlockState(block.pos);
		if (!(state.getBlock() instanceof NoteBlock) || state.getValue(NoteBlock.INSTRUMENT) != block.instrument
			|| !mc.level.getBlockState(block.pos.above()).isAir()) {
			return -1;
		}
		return state.getValue(NoteBlock.NOTE);
	}

	private static @Nullable NoteBlockInstrument instrumentOf(NbsSong.Note note) {
		return !note.custom() && note.instrument() < NBS_INSTRUMENTS.length ? NBS_INSTRUMENTS[note.instrument()] : null;
	}

	/** Noteblock note 0-24 for a piano key (33 = F#3 = note 0), moved by octaves into range. */
	private static int noteOf(NbsSong.Note note) {
		int value = note.key() - 33;
		while (value < 0) {
			value += 12;
		}
		while (value >= NOTES) {
			value -= 12;
		}
		return value;
	}

	/** A line from the crosshair to each noteblock being tuned or played, as upstream. */
	@EventTarget
	public void onRender3D(EventRender3D event) {
		if (this.highlighted.isEmpty() || mc.player == null) {
			return;
		}
		Vec3 camera = mc.gameRenderer.mainCamera().position();
		Vec3 look = mc.player.getLookAngle();
		try (Ui6World world = Ui6World.begin()) {
			world.start(Ui6World.Mode.LINES);
			for (BlockPos pos : this.highlighted) {
				world.vertex(look.x, look.y, look.z, -1);
				world.vertex(pos.getX() + 0.5 - camera.x, pos.getY() + 1.0 - camera.y, pos.getZ() + 0.5 - camera.z, -1);
			}
			world.end();
		}
	}
}
