package com.mentalfrostbyte.jello.music.bars;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender2DCustom;
import net.minecraft.client.InactivityFpsLimit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import team.sdhq.eventBus.EventBus;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Capture commands for the music bars' "Computer sound" ({@code computersound <what>}). The log gets bar heights and
 * frame times, never samples.
 * <ul>
 *   <li>{@code computersound on|off}: the setting</li>
 *   <li>{@code computersound whole on|off}: the whole output device (as on older Windows), or without Minecraft's sound</li>
 *   <li>{@code computersound bars start|<label>}: from {@code start} to {@code <label>}, the tallest bar seen</li>
 *   <li>{@code computersound game <volume>}: Minecraft itself plays a note, at this master volume (0 to 1)</li>
 *   <li>{@code computersound frames start|<label>}: from {@code start} to {@code <label>}, uncapped frame times</li>
 *   <li>{@code computersound other-system}: as on macOS and Linux, until the game closes</li>
 * </ul>
 */
public final class ComputerSoundCapture {
    private static final Logger LOGGER = LogManager.getLogger("Jello computer sound");
    private static final Meter METER = new Meter();

    private ComputerSoundCapture() {
    }

    public static void run(String arg) {
        String[] a = arg.trim().split("\\s+", 2);
        String rest = a.length > 1 ? a[1] : "";
        Minecraft mc = Minecraft.getInstance();
        switch (a[0]) {
            case "on", "off" -> Client.getInstance().musicManager.setComputerSound(a[0].equals("on"));
            case "whole" -> WinSoundInput.useWholeDevice(rest.equals("on"));
            case "bars" -> METER.bars(rest);
            case "game" -> {
                mc.options.getSoundSourceOptionInstance(SoundSource.MASTER).set(Double.parseDouble(rest));
                mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_BIT, 1.0F, 1.0F));
            }
            case "frames" -> {
                mc.options.enableVsync().set(false);
                mc.options.framerateLimit().set(260);
                mc.options.inactivityFpsLimit().set(InactivityFpsLimit.MINIMIZED); // else 30 fps after a minute without input
                METER.frames(rest);
            }
            case "other-system" -> ComputerSound.install(new ComputerSound(null, System::nanoTime));
            default -> throw new IllegalArgumentException("computersound " + arg);
        }
    }

    /** Looks at every HUD frame while it is registered. */
    public static final class Meter {
        private final long[] frames = new long[200_000];
        private int count;
        private long last;
        private float tallest;
        private int tallestBar;
        private boolean registered;

        private void start() {
            if (!this.registered) {
                this.registered = true;
                EventBus.register(this);
            }
            this.count = 0;
            this.last = 0;
            this.tallest = 0;
            this.tallestBar = -1;
        }

        @EventTarget
        public void onFrame(EventRender2DCustom event) {
            long now = System.nanoTime();
            if (this.last != 0 && this.count < this.frames.length) {
                this.frames[this.count++] = now - this.last;
            }
            this.last = now;
            List<Double> levels = Client.getInstance().musicManager.amplitudes;
            for (int i = 0; i < Math.min(MusicBars.COUNT, levels.size()); i++) {
                float height = MusicBars.height(levels.get(i), 1.0F);
                if (height > this.tallest) {
                    this.tallest = height;
                    this.tallestBar = i;
                }
            }
        }

        void bars(String label) {
            if (label.equals("start")) {
                this.start();
                return;
            }
            ComputerSound sound = ComputerSound.get();
            LOGGER.info("bars {}: on={} listening={} tallest={} px (bar {})", label, sound.isOn(), sound.listening(),
                    String.format(Locale.ROOT, "%.1f", this.tallest), this.tallestBar);
        }

        void frames(String label) {
            if (label.equals("start")) {
                this.start();
                return;
            }
            long[] sorted = Arrays.copyOf(this.frames, this.count);
            Arrays.sort(sorted);
            LOGGER.info("frames {}: listening={} {} frames, mean {} ms, median {} ms, 99% {} ms, tallest bar {} px", label,
                    ComputerSound.get().listening(), sorted.length, ms(Arrays.stream(sorted).average().orElse(0)), ms(at(sorted, 0.5)), ms(at(sorted, 0.99)),
                    String.format(Locale.ROOT, "%.1f", this.tallest));
        }

        private static double at(long[] sorted, double part) {
            return sorted.length == 0 ? 0 : sorted[(int) Math.min(sorted.length - 1, sorted.length * part)];
        }

        private static String ms(double nanos) {
            return String.format(Locale.ROOT, "%.3f", nanos / 1_000_000.0);
        }
    }
}
