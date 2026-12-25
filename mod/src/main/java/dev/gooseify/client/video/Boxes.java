package dev.gooseify.client.video;

import java.nio.charset.StandardCharsets;
import java.util.List;

/** Builds the index of an MP4 file (ISO/IEC 14496-12, -14 and -15): what is in it, and where. */
final class Boxes {
    /** Ticks a second for whole durations, which both 60 frames and 48,000 samples go into. */
    private static final int MOVIE = 48_000;
    private static final int[] SAME = {0x10000, 0, 0, 0, 0x10000, 0, 0, 0, 0x40000000};

    private final Bits out = new Bits(1 << 16);
    private final int[] open = new int[16];
    private int depth;

    /** One track's samples: how large each is, how many are in each chunk, and where the chunks start in the file. */
    record Track(int[] sizes, int[] perChunk, long[] chunks) {
    }

    record Video(int width, int height, int fps, byte[] sequence, byte[] picture, List<Integer> keys, Track track) {
    }

    /** The length is in samples to be heard, after those that the decoder takes to get going. */
    record Sound(long length, Track track) {
    }

    /** The head of a file: its type and the index. The size doesn't depend on where the chunks are, unless that takes 64 bits. */
    static byte[] head(Video video, Sound sound, boolean far) {
        Boxes b = new Boxes();
        b.start("ftyp");
        b.text("isom");
        b.u32(0x200);
        b.text("isomiso2avc1mp41");
        b.end();
        b.start("moov");
        long length = Math.ceilDiv((long) video.track.sizes.length * MOVIE, video.fps);
        b.full("mvhd", 0, 0);
        b.u32(0, 0, MOVIE, length, 0x10000);
        b.u16(0x100);
        b.zeros(10);
        b.matrix();
        b.zeros(24);
        b.u32(sound == null ? 2 : 3);
        b.end();
        b.video(video, length, far);
        if (sound != null) b.sound(sound, far);
        b.end();
        return b.out.toBytes();
    }

    private void video(Video v, long length, boolean far) {
        int count = v.track.sizes.length;
        start("trak");
        trackHead(1, length, 0, v.width, v.height);
        edit(length, 0);
        start("mdia");
        // Two ticks a frame, as in the video itself.
        mediaHead(2 * v.fps, 2L * count);
        handler("vide", "Video");
        start("minf");
        full("vmhd", 0, 1);
        zeros(8);
        end();
        dataHere();
        start("stbl");
        full("stsd", 0, 0);
        u32(1);
        start("avc1");
        zeros(6);
        u16(1);
        zeros(16);
        u16(v.width);
        u16(v.height);
        u32(0x480000, 0x480000, 0);
        u16(1);
        zeros(32);
        u16(24);
        u16(0xffff);
        start("avcC");
        out.octet(1);
        for (int i = 1; i < 4; i++) out.octet(v.sequence[i]);
        // Four bytes tell each unit's size; one set of each kind follows.
        out.octet(0xff);
        out.octet(0xe1);
        u16(v.sequence.length);
        bytes(v.sequence);
        out.octet(1);
        u16(v.picture.length);
        bytes(v.picture);
        end();
        start("colr");
        text("nclx");
        u16(1);
        u16(1);
        u16(1);
        out.octet(0);
        end();
        start("pasp");
        u32(1, 1);
        end();
        end();
        end();
        full("stts", 0, 0);
        u32(1, count, 2);
        end();
        full("stss", 0, 0);
        u32(v.keys.size());
        for (int key : v.keys) u32(key + 1);
        end();
        samples(v.track, far);
        end();
        end();
        end();
        end();
    }

    private void sound(Sound s, boolean far) {
        int count = s.track.sizes.length;
        long bytes = 0, most = 0;
        for (int size : s.track.sizes) {
            bytes += size;
            most = Math.max(most, size);
        }
        long mean = bytes * 8 * AacEncoder.RATE / ((long) count * AacEncoder.FRAME), peak = most * 8 * AacEncoder.RATE / AacEncoder.FRAME;
        start("trak");
        trackHead(2, s.length, 0x100, 0, 0);
        // Starts after what comes out of the decoder before the sound proper, so that it's in time with the picture.
        edit(s.length, AacEncoder.FRAME);
        start("mdia");
        mediaHead(AacEncoder.RATE, (long) count * AacEncoder.FRAME);
        handler("soun", "Sound");
        start("minf");
        full("smhd", 0, 0);
        zeros(4);
        end();
        dataHere();
        start("stbl");
        full("stsd", 0, 0);
        u32(1);
        start("mp4a");
        zeros(6);
        u16(1);
        zeros(8);
        u16(2);
        u16(16);
        zeros(4);
        u32((long) AacEncoder.RATE << 16);
        full("esds", 0, 0);
        // The elementary stream, its decoder's settings, what those are for AAC, and how it's laid out.
        out.octet(3);
        out.octet(23 + AacEncoder.CONFIG.length);
        u16(2);
        out.octet(0);
        out.octet(4);
        out.octet(15 + AacEncoder.CONFIG.length);
        out.octet(0x40);
        out.octet(0x15);
        out.put(24, 6144 * 2 / 8);
        u32(peak, mean);
        out.octet(5);
        out.octet(AacEncoder.CONFIG.length);
        bytes(AacEncoder.CONFIG);
        out.octet(6);
        out.octet(1);
        out.octet(2);
        end();
        end();
        end();
        full("stts", 0, 0);
        u32(1, count, AacEncoder.FRAME);
        end();
        samples(s.track, far);
        // Each frame needs the one before it to be decoded too.
        full("sgpd", 1, 0);
        text("roll");
        u32(2, 1);
        u16(-1);
        end();
        full("sbgp", 0, 0);
        text("roll");
        u32(1, count, 1);
        end();
        end();
        end();
        end();
        end();
    }

    private void trackHead(int id, long length, int volume, int width, int height) {
        // Enabled, and part of the film.
        full("tkhd", 0, 3);
        u32(0, 0, id, 0, length);
        zeros(8);
        u16(0);
        u16(id == 1 ? 0 : 1);
        u16(volume);
        u16(0);
        matrix();
        u32((long) width << 16, (long) height << 16);
        end();
    }

    private void edit(long length, int from) {
        start("edts");
        full("elst", 0, 0);
        u32(1, length, from, 0x10000);
        end();
        end();
    }

    private void mediaHead(int rate, long length) {
        full("mdhd", 0, 0);
        u32(0, 0, rate, length);
        // The language isn't told.
        u16(0x55c4);
        u16(0);
        end();
    }

    private void handler(String kind, String name) {
        full("hdlr", 0, 0);
        u32(0);
        text(kind);
        zeros(12);
        text(name);
        out.octet(0);
        end();
    }

    /** The samples are in this same file. */
    private void dataHere() {
        start("dinf");
        full("dref", 0, 0);
        u32(1);
        full("url ", 0, 1);
        end();
        end();
        end();
    }

    private void samples(Track t, boolean far) {
        full("stsc", 0, 0);
        int runs = 0;
        for (int i = 0; i < t.perChunk.length; i++) if (i == 0 || t.perChunk[i] != t.perChunk[i - 1]) runs++;
        u32(runs);
        for (int i = 0; i < t.perChunk.length; i++) if (i == 0 || t.perChunk[i] != t.perChunk[i - 1]) u32(i + 1, t.perChunk[i], 1);
        end();
        full("stsz", 0, 0);
        u32(0, t.sizes.length);
        for (int size : t.sizes) u32(size);
        end();
        full(far ? "co64" : "stco", 0, 0);
        u32(t.chunks.length);
        for (long at : t.chunks) {
            if (far) u32(at >>> 32);
            u32(at);
        }
        end();
    }

    // ---- The parts of a box ----

    private void start(String type) {
        open[depth++] = out.size;
        u32(0);
        text(type);
    }

    private void full(String type, int version, int flags) {
        start(type);
        u32((long) version << 24 | flags);
    }

    /** Ends the innermost box, whose size is known now. */
    private void end() {
        int at = open[--depth], size = out.size - at;
        for (int i = 0; i < 4; i++) out.bytes[at + i] = (byte) (size >>> 24 - 8 * i);
    }

    private void u16(int value) {
        out.put(16, value);
    }

    private void u32(long... values) {
        for (long v : values) out.put(32, v);
    }

    private void zeros(int count) {
        for (int i = 0; i < count; i++) out.octet(0);
    }

    private void bytes(byte[] all) {
        for (byte b : all) out.octet(b);
    }

    private void text(String s) {
        bytes(s.getBytes(StandardCharsets.US_ASCII));
    }

    private void matrix() {
        for (int v : SAME) u32(v);
    }
}
