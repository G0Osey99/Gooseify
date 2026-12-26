// Another app on the computer, for WindowsSoundsTest: plays a tone when told to, and says when it could be heard.
// Windows comes with a compiler for this, csc.exe, which only knows C# 5.
using System;
using System.Diagnostics;
using System.Reflection;
using System.Runtime.InteropServices;
using System.Threading;

[assembly: AssemblyTitle("TITLE")]

[ComImport, Guid("BCDE0395-E52F-467C-8E3D-C4579291692E")]
class DeviceEnumerator { }

[ComImport, Guid("A95664D2-9614-4F35-A746-DE8DB63617E6"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
interface IMMDeviceEnumerator {
    void EnumAudioEndpoints(int flow, int states, out IntPtr devices);
    [PreserveSig] int GetDefaultAudioEndpoint(int flow, int role, out IMMDevice device);
}

[ComImport, Guid("D666063F-1587-4E43-81F1-B948E807363F"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
interface IMMDevice {
    void Activate(ref Guid id, int context, IntPtr options, [MarshalAs(UnmanagedType.IUnknown)] out object found);
}

[ComImport, Guid("1CB9AD4C-DBFA-4C32-B178-C2F568A703B2"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
interface IAudioClient {
    void Initialize(int share, uint flags, long duration, long period, ref WaveFormat format, IntPtr session);
    void GetBufferSize(out int frames);
    void GetStreamLatency(out long latency);
    void GetCurrentPadding(out int frames);
    void IsFormatSupported(int share, IntPtr format, out IntPtr closest);
    void GetMixFormat(out IntPtr format);
    void GetDevicePeriod(out long usual, out long least);
    void Start();
    void Stop();
    void Reset();
    void SetEventHandle(IntPtr handle);
    void GetService(ref Guid id, [MarshalAs(UnmanagedType.IUnknown)] out object service);
}

[ComImport, Guid("F294ACFC-3146-4483-A7BF-ADDCA7C260E2"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
interface IAudioRenderClient {
    void GetBuffer(int frames, out IntPtr data);
    void ReleaseBuffer(int frames, int flags);
}

[ComImport, Guid("CD63314F-3FBA-4A1B-812C-EF96358728E7"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
interface IAudioClock {
    void GetFrequency(out ulong frequency);
    void GetPosition(out ulong position, out ulong time);
}

[ComImport, Guid("87CE5498-68D6-44E5-9215-6DA47EF883D8"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
interface ISimpleAudioVolume {
    void SetMasterVolume(float level, IntPtr context);
}

[StructLayout(LayoutKind.Sequential, Pack = 2)]
struct WaveFormat {
    public short Tag, Channels;
    public int Rate, Bytes;
    public short Block, Bits, Extra;
}

class Tone {
    const int Rate = 48000, Lead = 9600;

    static IAudioClient client;
    static IAudioRenderClient render;
    static IAudioClock clock;
    static int room;
    static double hertz, level;
    static long written;
    static bool on;

    static object Service(Type type) {
        Guid id = type.GUID;
        object service;
        client.GetService(ref id, out service);
        return service;
    }

    static bool Open() {
        IMMDevice device;
        if (((IMMDeviceEnumerator) new DeviceEnumerator()).GetDefaultAudioEndpoint(0, 0, out device) != 0) return false;
        Guid id = typeof(IAudioClient).GUID;
        object found;
        device.Activate(ref id, 23, IntPtr.Zero, out found);
        client = (IAudioClient) found;
        WaveFormat format = new WaveFormat { Tag = 1, Channels = 2, Rate = Rate, Bytes = Rate * 4, Block = 4, Bits = 16 };
        // Have Windows bring it to what the speakers want.
        client.Initialize(0, 0x88000000, 2000000, 0, ref format, IntPtr.Zero);
        client.GetBufferSize(out room);
        render = (IAudioRenderClient) Service(typeof(IAudioRenderClient));
        clock = (IAudioClock) Service(typeof(IAudioClock));
        return true;
    }

    static void Fill() {
        int waiting;
        client.GetCurrentPadding(out waiting);
        int frames = room - waiting;
        if (frames == 0) return;
        IntPtr data;
        render.GetBuffer(frames, out data);
        short[] samples = new short[frames * 2];
        for (int i = 0; i < frames; i++, written++)
            if (written >= Lead) samples[i * 2] = samples[i * 2 + 1] = (short) (32767 * level * Math.Sin(2 * Math.PI * hertz * (written - Lead) / Rate));
        Marshal.Copy(samples, 0, data, samples.Length);
        render.ReleaseBuffer(frames, 0);
    }

    // The tone starts after a short silence. Once it's well under way, the speakers' own clock tells when its first frame came out of them.
    static void Play() {
        lock (typeof(Tone)) {
            client.Reset();
            written = 0;
            Fill();
            client.Start();
            on = true;
        }
        Thread.Sleep(700);
        ulong frequency, position, time;
        clock.GetFrequency(out frequency);
        clock.GetPosition(out position, out time);
        Console.WriteLine("playing " + (long) (time + ((double) Lead / Rate - (double) position / frequency) * 1e7));
    }

    static void Stop() {
        lock (typeof(Tone)) {
            on = false;
            client.Stop();
        }
        Console.WriteLine("stopped " + (long) (Stopwatch.GetTimestamp() * 1e7 / Stopwatch.Frequency));
    }

    static void Main(string[] arguments) {
        hertz = double.Parse(arguments[0]);
        level = double.Parse(arguments[1]) / 100;
        // At 0 Hz it's an app that has nothing to do with sound, but may start others that do.
        if (hertz > 0 && !Open()) {
            Console.WriteLine("no sound");
            return;
        }
        Thread filling = new Thread(delegate() {
            while (true) {
                lock (typeof(Tone)) if (on) Fill();
                Thread.Sleep(10);
            }
        });
        filling.IsBackground = true;
        filling.Priority = ThreadPriority.Highest;
        filling.Start();
        Console.WriteLine("ready " + Process.GetCurrentProcess().Id);
        // The end of the input is the end of whoever started this.
        for (string line; (line = Console.ReadLine()) != null;) {
            string[] words = line.Split('|');
            if (words[0] == "play") Play();
            else if (words[0] == "stop") Stop();
            else if (words[0] == "volume") {
                ((ISimpleAudioVolume) Service(typeof(ISimpleAudioVolume))).SetMasterVolume(int.Parse(words[1]) / 100f, IntPtr.Zero);
                Console.WriteLine("done");
            }
            else if (words[0] == "start") {
                // Another app, started by this one. It plays right away.
                ProcessStartInfo info = new ProcessStartInfo(words[1], words[2]) { UseShellExecute = false, RedirectStandardInput = true, RedirectStandardOutput = true };
                Process other = Process.Start(info);
                Console.WriteLine("started " + other.StandardOutput.ReadLine());
                other.StandardInput.WriteLine("play");
                Console.WriteLine(other.StandardOutput.ReadLine());
                children.Add(other);
            }
        }
    }

    static readonly System.Collections.Generic.List<Process> children = new System.Collections.Generic.List<Process>();
}
