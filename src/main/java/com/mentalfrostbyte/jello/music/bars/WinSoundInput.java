package com.mentalfrostbyte.jello.music.bars;

import com.sun.jna.Callback;
import com.sun.jna.CallbackReference;
import com.sun.jna.Function;
import com.sun.jna.Memory;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.WString;
import com.sun.jna.win32.StdCallLibrary;

import java.io.IOException;
import java.lang.ref.Reference;
import java.util.Arrays;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Windows' loopback capture (WASAPI) through JNA: the sound on its way to the speakers, never a microphone. Two ways:
 * <ul>
 *   <li><b>Process loopback</b> (Windows 10 2004 and later): every program but this one and the programs it started, so
 *       Minecraft's own sound is left out. It isn't tied to one output device.</li>
 *   <li><b>The output device</b> (older versions, or when Windows refuses the first): all that the default device plays,
 *       Minecraft included. When another device becomes the default, {@link #read} throws, so the caller opens that one.</li>
 * </ul>
 * jna-platform has no WASAPI binding, so the few COM calls are made by their place in each interface's method table.
 */
final class WinSoundInput implements SoundInput {
    /** Process loopback works from this build on (Microsoft documents 20348; 2004, build 19041, already has it). */
    private static final int PROCESS_LOOPBACK_BUILD = 19_041;

    private static final Pointer IID_AUDIO_CLIENT = guid("1CB9AD4C-DBFA-4C32-B178-C2F568A703B2");
    private static final Pointer IID_CAPTURE_CLIENT = guid("C8ADBD64-E71E-48A0-A4DE-185C395CD317");
    private static final Pointer CLSID_DEVICE_ENUMERATOR = guid("BCDE0395-E52F-467C-8E3D-C4579291692E");
    private static final Pointer IID_DEVICE_ENUMERATOR = guid("A95664D2-9614-4F35-A746-DE8DB63617E6");

    private static final int CLSCTX_ALL = 23;
    private static final int SHARED = 0;
    private static final int LOOPBACK = 0x00020000;
    /** Windows converts whatever the device runs at to the format asked for. */
    private static final int AUTO_CONVERT = 0x80000000 | 0x08000000;
    /** In 100 ns: how much sound Windows keeps for us between two reads. */
    private static final long BUFFER = 2_000_000L;
    private static final int BUFFER_EMPTY = 0x08890001;
    private static final int PACKET_SILENT = 2;
    private static final int FRAME_BYTES = 4;
    private static final long DEVICE_CHECK_NANOS = TimeUnit.SECONDS.toNanos(1);

    /** Windows refused process loopback although the device can be listened to: not tried again until a restart. */
    private static volatile boolean processLoopbackRefused;
    private static Boolean processLoopbackKnown;

    private final Memory out = new Memory(32);
    private Pointer enumerator;
    private Pointer client;
    private Pointer capture;
    // The capture client's three methods that every read calls, looked up once it is open: a lookup per call made a
    // JNA Function (and formatted its address into a name) three times a read.
    private Function packetSize;
    private Function getBuffer;
    private Function releaseBuffer;
    private final Pointer framesOut = this.out.share(8);
    private final Pointer flagsOut = this.out.share(12);
    /** The default device's id in output-device mode, else null. */
    private String device;
    private long nextDeviceCheck;

    private WinSoundInput() {
    }

    /** True when Minecraft's own sound can be left out on this Windows. */
    static synchronized boolean leavesOutOwnSound() {
        if (processLoopbackKnown == null) {
            processLoopbackKnown = build() >= PROCESS_LOOPBACK_BUILD;
        }
        return processLoopbackKnown && !processLoopbackRefused;
    }

    /** Captures only: listens to the whole output device, as on an older Windows. Counts from the next {@link #open()}. */
    static void useWholeDevice(boolean whole) {
        processLoopbackRefused = whole;
    }

    /** Starts listening on the calling thread; that thread must also read and close. */
    static SoundInput open() throws IOException {
        return open(leavesOutOwnSound());
    }

    static SoundInput open(boolean withoutOwnSound) throws IOException {
        IOException refused = null;
        if (withoutOwnSound) {
            try {
                return start(true);
            } catch (IOException e) {
                refused = e;
            }
        }
        SoundInput whole = start(false);
        if (refused != null) {
            processLoopbackRefused = true;
        }
        return whole;
    }

    private static SoundInput start(boolean withoutOwnSound) throws IOException {
        int hr = Ole32.INSTANCE.CoInitializeEx(null, 0); // any thread may call; balanced in close()
        check(hr, "CoInitializeEx");
        WinSoundInput input = new WinSoundInput();
        try {
            if (withoutOwnSound) {
                input.client = activateWithoutOwnSound();
            } else {
                input.activateDefaultDevice();
            }
            input.listen();
            return input;
        } catch (IOException | RuntimeException | Error e) {
            input.close();
            throw e;
        }
    }

    // ---- opening ----

    private void activateDefaultDevice() throws IOException {
        check(Ole32.INSTANCE.CoCreateInstance(CLSID_DEVICE_ENUMERATOR, null, CLSCTX_ALL, IID_DEVICE_ENUMERATOR, this.out), "MMDeviceEnumerator");
        this.enumerator = this.out.getPointer(0);
        Pointer endpoint = this.defaultDevice();
        try {
            this.device = this.deviceId(endpoint);
            check(call(endpoint, 3, IID_AUDIO_CLIENT, CLSCTX_ALL, null, this.out), "IMMDevice.Activate");
            this.client = this.out.getPointer(0);
        } finally {
            release(endpoint);
        }
    }

    private Pointer defaultDevice() throws IOException {
        check(call(this.enumerator, 4, 0, 1, this.out), "GetDefaultAudioEndpoint"); // eRender, eMultimedia
        return this.out.getPointer(0);
    }

    private String deviceId(Pointer endpoint) throws IOException {
        check(call(endpoint, 5, this.out), "IMMDevice.GetId");
        Pointer text = this.out.getPointer(0);
        try {
            return text.getWideString(0);
        } finally {
            Ole32.INSTANCE.CoTaskMemFree(text);
        }
    }

    /** An IAudioClient on every process but this one's tree. Windows answers on a thread of its own. */
    private static Pointer activateWithoutOwnSound() throws IOException {
        Memory params = new Memory(12); // AUDIOCLIENT_ACTIVATION_PARAMS
        params.setInt(0, 1); // PROCESS_LOOPBACK
        params.setInt(4, (int) ProcessHandle.current().pid());
        params.setInt(8, 1); // EXCLUDE_TARGET_PROCESS_TREE
        Memory variant = new Memory(24); // PROPVARIANT holding the params as a BLOB
        variant.clear();
        variant.setShort(0, (short) 65);
        variant.setInt(8, (int) params.size());
        variant.setPointer(16, params);

        Memory out = new Memory(16);
        out.clear();
        CountDownLatch done = new CountDownLatch(1);
        Completion.waiting = done;
        check(MmDevApi.INSTANCE.ActivateAudioInterfaceAsync(new WString("VAD\\Process_Loopback"), IID_AUDIO_CLIENT, variant, Completion.OBJECT, out),
                "ActivateAudioInterfaceAsync");
        Pointer operation = out.getPointer(0);
        try {
            if (!done.await(3, TimeUnit.SECONDS)) {
                throw new IOException("Windows didn't answer ActivateAudioInterfaceAsync");
            }
            out.clear();
            check(call(operation, 3, out, out.share(8)), "GetActivateResult");
            check(out.getInt(0), "process loopback");
            return out.getPointer(8);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("interrupted", e);
        } finally {
            release(operation);
            Reference.reachabilityFence(params);
            Reference.reachabilityFence(variant);
        }
    }

    private void listen() throws IOException {
        Memory format = new Memory(18); // WAVEFORMATEX: 16-bit stereo PCM
        format.setShort(0, (short) 1);
        format.setShort(2, (short) 2);
        format.setInt(4, SoundSpectrum.RATE);
        format.setInt(8, SoundSpectrum.RATE * FRAME_BYTES);
        format.setShort(12, (short) FRAME_BYTES);
        format.setShort(14, (short) 16);
        format.setShort(16, (short) 0);
        check(call(this.client, 3, SHARED, LOOPBACK | AUTO_CONVERT, BUFFER, 0L, format, null), "IAudioClient.Initialize");
        check(call(this.client, 14, IID_CAPTURE_CLIENT, this.out), "IAudioClient.GetService");
        this.capture = this.out.getPointer(0);
        this.packetSize = method(this.capture, 5);
        this.getBuffer = method(this.capture, 3);
        this.releaseBuffer = method(this.capture, 4);
        check(call(this.client, 10), "IAudioClient.Start");
        this.nextDeviceCheck = System.nanoTime() + DEVICE_CHECK_NANOS;
    }

    // ---- reading ----

    @Override
    public int read(short[] buffer) throws IOException {
        this.checkDevice();
        check(this.packetSize.invokeInt(new Object[]{this.capture, this.out}), "GetNextPacketSize");
        if (this.out.getInt(0) == 0) {
            return 0;
        }
        int hr = this.getBuffer.invokeInt(new Object[]{this.capture, this.out, this.framesOut, this.flagsOut, null, null});
        if (hr == BUFFER_EMPTY) {
            return 0;
        }
        check(hr, "GetBuffer");
        int frames = this.out.getInt(8);
        int kept = Math.min(frames, buffer.length / 2);
        if ((this.out.getInt(12) & PACKET_SILENT) != 0) {
            Arrays.fill(buffer, 0, kept * 2, (short) 0);
        } else {
            this.out.getPointer(0).read((long) (frames - kept) * FRAME_BYTES, buffer, 0, kept * 2);
        }
        check(this.releaseBuffer.invokeInt(new Object[]{this.capture, frames}), "ReleaseBuffer");
        return kept;
    }

    /** Output-device mode: Windows keeps the old device open after another one became the default, so look now and then. */
    private void checkDevice() throws IOException {
        if (this.device == null || System.nanoTime() - this.nextDeviceCheck < 0) {
            return;
        }
        this.nextDeviceCheck = System.nanoTime() + DEVICE_CHECK_NANOS;
        Pointer endpoint = this.defaultDevice();
        try {
            if (!this.device.equals(this.deviceId(endpoint))) {
                throw new IOException("another output device is the default now");
            }
        } finally {
            release(endpoint);
        }
    }

    @Override
    public void close() {
        if (this.capture != null) {
            call(this.client, 11); // Stop
        }
        release(this.capture);
        release(this.client);
        release(this.enumerator);
        this.capture = null;
        this.packetSize = null;
        this.getBuffer = null;
        this.releaseBuffer = null;
        this.client = null;
        this.enumerator = null;
        Ole32.INSTANCE.CoUninitialize();
    }

    // ---- COM ----

    /** Calls the {@code index}-th method of a COM object's table. */
    private static int call(Pointer object, int index, Object... args) {
        Object[] all = new Object[args.length + 1];
        all[0] = object;
        System.arraycopy(args, 0, all, 1, args.length);
        return method(object, index).invokeInt(all);
    }

    /** The {@code index}-th method of a COM object's table. */
    private static Function method(Pointer object, int index) {
        Pointer method = object.getPointer(0).getPointer((long) index * Native.POINTER_SIZE);
        return Function.getFunction(method, Function.ALT_CONVENTION);
    }

    private static void release(Pointer object) {
        if (object != null) {
            call(object, 2);
        }
    }

    private static void check(int hr, String what) throws IOException {
        if (hr < 0) {
            throw new IOException(what + " failed: 0x" + Integer.toHexString(hr));
        }
    }

    private static Memory guid(String text) {
        UUID id = UUID.fromString(text);
        Memory m = new Memory(16);
        m.setInt(0, (int) (id.getMostSignificantBits() >>> 32));
        m.setShort(4, (short) (id.getMostSignificantBits() >>> 16));
        m.setShort(6, (short) id.getMostSignificantBits());
        for (int i = 0; i < 8; i++) {
            m.setByte(8 + i, (byte) (id.getLeastSignificantBits() >>> 56 - 8 * i));
        }
        return m;
    }

    /** Windows' build number, 0 when it can't be read. */
    private static int build() {
        try {
            Memory info = new Memory(276); // OSVERSIONINFOW
            info.clear();
            info.setInt(0, (int) info.size());
            return NtDll.INSTANCE.RtlGetVersion(info) == 0 ? info.getInt(12) : 0;
        } catch (LinkageError e) {
            return 0;
        }
    }

    /**
     * The IActivateAudioInterfaceCompletionHandler Windows calls back. One object for the whole session, never freed, so
     * a late answer can't reach freed memory; it only says "done", and the opener then asks for the result itself.
     */
    private static final class Completion {
        private static final byte[][] KNOWN = {
                guid("00000000-0000-0000-C000-000000000046").getByteArray(0, 16), // IUnknown
                guid("94EA2B94-E9CC-49E0-C0FF-EE64CA8F5B90").getByteArray(0, 16), // IAgileObject: callable from any thread
                guid("41D949AB-9862-444A-80F6-C261334DA5EB").getByteArray(0, 16)};
        private static final int E_NOINTERFACE = 0x80004002;

        private static volatile CountDownLatch waiting;

        private static final Query QUERY = (self, iid, out) -> {
            byte[] asked = iid.getByteArray(0, 16);
            for (byte[] known : KNOWN) {
                if (Arrays.equals(known, asked)) {
                    out.setPointer(0, self);
                    return 0;
                }
            }
            out.setPointer(0, null);
            return E_NOINTERFACE;
        };
        private static final Count COUNT = self -> 1;
        private static final Completed COMPLETED = (self, operation) -> {
            CountDownLatch latch = waiting;
            if (latch != null) {
                latch.countDown();
            }
            return 0;
        };
        private static final Memory TABLE = table(QUERY, COUNT, COUNT, COMPLETED);
        static final Memory OBJECT = new Memory(Native.POINTER_SIZE);

        static {
            OBJECT.setPointer(0, TABLE);
        }

        private static Memory table(Callback... methods) {
            Memory table = new Memory((long) methods.length * Native.POINTER_SIZE);
            for (int i = 0; i < methods.length; i++) {
                table.setPointer((long) i * Native.POINTER_SIZE, CallbackReference.getFunctionPointer(methods[i]));
            }
            return table;
        }

        interface Query extends StdCallLibrary.StdCallCallback {
            int invoke(Pointer self, Pointer iid, Pointer out);
        }

        interface Count extends StdCallLibrary.StdCallCallback {
            int invoke(Pointer self);
        }

        interface Completed extends StdCallLibrary.StdCallCallback {
            int invoke(Pointer self, Pointer operation);
        }
    }

    @SuppressWarnings("checkstyle:MethodName")
    interface Ole32 extends StdCallLibrary {
        Ole32 INSTANCE = Native.load("Ole32", Ole32.class);

        int CoInitializeEx(Pointer reserved, int mode);

        void CoUninitialize();

        int CoCreateInstance(Pointer clsid, Pointer outer, int context, Pointer iid, Pointer out);

        void CoTaskMemFree(Pointer memory);
    }

    @SuppressWarnings("checkstyle:MethodName")
    interface MmDevApi extends StdCallLibrary {
        MmDevApi INSTANCE = Native.load("Mmdevapi", MmDevApi.class);

        int ActivateAudioInterfaceAsync(WString device, Pointer iid, Pointer params, Pointer handler, Pointer operation);
    }

    @SuppressWarnings("checkstyle:MethodName")
    interface NtDll extends StdCallLibrary {
        NtDll INSTANCE = Native.load("ntdll", NtDll.class);

        int RtlGetVersion(Pointer info);
    }
}
