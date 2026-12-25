package dev.gooseify.client.video;

import net.sourceforge.jaad.aac.Decoder;
import net.sourceforge.jaad.aac.SampleBuffer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Timeout(value = 20, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class AacEncoderTest {
    private static final int SECOND = AacEncoder.RATE;

    private interface Wave {
        double at(int i, boolean right);
    }

    private static short[] sound(int length, Wave wave) {
        short[] s = new short[length * 2];
        for (int i = 0; i < s.length; i++) s[i] = (short) Math.clamp(Math.round(wave.at(i / 2, i % 2 == 1)), -32768, 32767);
        return s;
    }

    private static AacEncoder encode(short[] s) {
        AacEncoder e = new AacEncoder();
        // In pieces of odd lengths, as the game's sound comes.
        for (int at = 0, n; at < s.length; at += n) {
            n = Math.min(2 * 777, s.length - at);
            e.add(Arrays.copyOfRange(s, at, at + n), n);
        }
        e.finish(s.length / 2);
        for (byte[] f : e.frames()) assertTrue(f.length * 8 <= 2 * 6144, "A frame is too long: " + f.length);
        return e;
    }

    private static short[] decode(AacEncoder e, int length) throws IOException {
        Decoder decoder = new Decoder(AacEncoder.CONFIG);
        SampleBuffer to = new SampleBuffer();
        ByteArrayOutputStream pcm = new ByteArrayOutputStream();
        for (byte[] f : e.frames()) {
            decoder.decodeFrame(f, to);
            pcm.write(to.getData());
        }
        short[] out = new short[length];
        ByteBuffer.wrap(pcm.toByteArray(), 4 * AacEncoder.FRAME, length * 2).asShortBuffer().get(out);
        return out;
    }

    /** How far the noise lies below the sound, in dB. */
    private static double clean(short[] in) throws IOException {
        short[] out = decode(encode(in), in.length);
        double signal = 0, noise = 1;
        for (int i = 0; i < in.length; i++) {
            signal += (double) in[i] * in[i];
            noise += (double) (out[i] - in[i]) * (out[i] - in[i]);
        }
        return 10 * Math.log10(signal / noise);
    }

    @Test
    void keepsTonesClean() throws IOException {
        assertTrue(clean(sound(SECOND, (i, r) -> 12000 * Math.sin(i * 0.0576))) > 40);
        // Different ones on each side.
        assertTrue(clean(sound(SECOND, (i, r) -> 9000 * Math.sin(i * (r ? 0.31 : 0.05)))) > 40);
        // As loud as can be.
        assertTrue(clean(sound(SECOND, (i, r) -> 32767 * Math.sin(i * 0.02))) > 40);
    }

    @Test
    void startsQuietly() throws IOException {
        assertTrue(clean(sound(SECOND, (i, r) -> Math.min(i / 200.0, 100) * Math.sin(i * 0.03))) > 20);
    }

    @Test
    void keepsNoiseAndClicks() throws IOException {
        Random random = new Random(2);
        assertTrue(clean(sound(SECOND, (i, r) -> 4000 * random.nextGaussian())) > 6);
        assertTrue(clean(sound(SECOND, (i, r) -> (r ? 9000 : 20000) * Math.sin(i * 0.3) * Math.exp(-(i % 9000) / 300.0))) > 12);
    }

    @Test
    void leavesSilenceBeforeAClick() throws IOException {
        int click = 20_000;
        short[] out = decode(encode(sound(SECOND, (i, r) -> i < click ? 0 : 25000 * Math.sin((i - click) * 0.4) * Math.exp(-(i - click) / 200.0))), SECOND * 2);
        for (int i = 0; i < 2 * (click - 384); i++) assertTrue(Math.abs(out[i]) < 30, "Noise " + (click - i / 2) + " samples before");
    }

    @Test
    void lastsAsLongAsAsked() {
        for (int length : new int[]{1, 1023, 1024, 1025, 5000}) {
            AacEncoder e = encode(new short[length * 2]);
            assertEquals((length + 1023) / 1024 + 1, e.frames().size());
            int size = 0;
            for (byte[] f : e.frames()) size += f.length;
            assertTrue(size <= 8 * e.frames().size(), "Silence takes " + size + " bytes");
        }
        AacEncoder cut = new AacEncoder();
        cut.add(new short[20_000], 20_000);
        cut.finish(3000);
        assertEquals(4, cut.frames().size());
    }

    @Test
    void stopsAt234Kbit() {
        Random random = new Random(3);
        AacEncoder e = encode(sound(2 * SECOND, (i, r) -> 3000 * random.nextGaussian() + 8000 * Math.sin(i * 0.1)));
        long bytes = 0;
        for (byte[] f : e.frames()) bytes += f.length;
        assertTrue(bytes * 8 / 2 < 250_000, bytes * 8 / 2 + " bit/s");
    }
}
