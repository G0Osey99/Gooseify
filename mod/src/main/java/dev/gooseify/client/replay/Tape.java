package dev.gooseify.client.replay;

import dev.gooseify.client.video.AacEncoder;

import java.util.Arrays;

/** The sound of one app on its way into a replay, packed as it comes. Silence takes no room. */
final class Tape {
    /** Where the packed sound goes. At is where it belongs, in samples from when the replay began. */
    interface Out {
        void packet(int at, byte[] sound);
    }

    static final int RATE = 48_000;
    /** Bits a second. */
    static final int MUSIC = 128_000, VOICE = 64_000;
    /** In samples. As far as a sound can be from where it should be until it's put there, and as long as nothing can come before it's a new one. */
    private static final int SLACK = RATE / 20, GAP = RATE / 2;
    /** Apps that play nothing often hiss as quietly as there is. */
    private static final int HISS = 2;

    private final int bits;
    private final Out out;
    private AacEncoder encoder;
    private short[] room = new short[0];
    /** Where this stretch began, how much of it has come, and how many packets it has made. */
    private long from, come;
    private int packets;
    private boolean silent;

    Tape(int bits, Out out) {
        this.bits = bits;
        this.out = out;
    }

    /** At is in samples from when the replay began. Left and right after each other. */
    void heard(long at, short[] samples, int frames) {
        // Nothing before the replay did.
        int skipped = (int) Math.clamp(-at, 0, frames);
        if (skipped == frames) return;
        at += skipped;
        frames -= skipped;
        if (room.length < frames * 2) room = new short[frames * 2];
        boolean quiet = true;
        for (int i = 0; i < frames * 2; i++) {
            room[i] = samples[skipped * 2 + i];
            quiet &= Math.abs(room[i]) <= HISS;
        }
        if (quiet) Arrays.fill(room, 0, frames * 2, (short) 0);
        long off = at - (from + come);
        if (encoder != null && off > SLACK && off <= GAP) {
            add(new short[(int) off * 2], (int) off);
        } else if (encoder == null || Math.abs(off) > SLACK) {
            end();
            encoder = new AacEncoder(bits);
            from = at;
            come = packets = 0;
            silent = false;
        }
        add(room, frames);
    }

    private void add(short[] samples, int frames) {
        encoder.add(samples, frames * 2);
        come += frames;
        write();
    }

    private void write() {
        for (byte[] packet; (packet = encoder.next()) != null; packets++) {
            // The first silent one lets the sound before it end.
            boolean was = silent;
            silent = AacEncoder.silent(packet);
            // What comes out of one is what went in with the one before it.
            if (!silent || !was) out.packet((int) (from + (packets - 1L) * AacEncoder.FRAME), packet);
        }
    }

    /** Nothing more is coming for now. */
    void end() {
        if (encoder == null) return;
        encoder.finish(encoder.samples());
        write();
        encoder = null;
    }
}
