package dev.gooseify.client.apps;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MixTest {
    private static final long BEGIN = 123_456_789_000L, MS = 1_000_000;
    private static final int PACKET = 480;

    /** Every frame's left sample, by its number since the beginning. */
    private final short[] heard = new short[Mix.RATE * 70];
    private int count, end;
    private final List<Long> pauses = new ArrayList<>();
    private long next = Long.MIN_VALUE;
    private final Mix mix = new Mix((nanos, samples, frames) -> {
        if (next != Long.MIN_VALUE && Math.abs(nanos - next) > 1) pauses.add(nanos - next);
        next = nanos + Mix.nanos(frames);
        int at = (int) Mix.frame(nanos - BEGIN);
        for (int i = 0; i < frames; i++) heard[at + i] = samples[i * 2];
        count += frames;
        end = at + frames;
    });

    private static float[] packet(float value) {
        float[] samples = new float[PACKET * 2];
        Arrays.fill(samples, value);
        return samples;
    }

    private void assertAllAre(int sample) {
        for (int i = 0; i < end; i++) assertEquals(sample, heard[i], "Frame " + i);
    }

    @Test
    void countsFramesExactly() {
        assertEquals(48_000, Mix.frame(1_000_000_000));
        assertEquals(1_000_000_000, Mix.nanos(48_000));
        assertEquals(-48, Mix.frame(-MS));
        for (long frame = 0; frame < 48_000L * 60 * 60 * 24; frame += 9_999_991) assertEquals(frame, Mix.frame(Mix.nanos(frame)));
    }

    @Test
    void wobblingTimesLeaveNoHoles() {
        Mix.Voice voice = mix.new Voice();
        for (int i = 0; i < 100; i++) voice.add(BEGIN + i * 10 * MS + i % 3 * 200_000L, true, packet(0.5f), PACKET);
        mix.sendAll();
        assertEquals(List.of(), pauses);
        assertEquals(100 * PACKET, count);
        assertAllAre(16_384);
    }

    @Test
    void aPauseDoesNotShiftWhatFollows() {
        Mix.Voice voice = mix.new Voice();
        voice.add(BEGIN, true, packet(0.25f), PACKET);
        mix.sendUntil(BEGIN + 2000 * MS);
        voice.add(BEGIN + 3000 * MS, true, packet(0.5f), PACKET);
        mix.sendAll();
        assertEquals(1, pauses.size());
        assertEquals(2 * PACKET, count);
        assertEquals(8192, heard[0]);
        assertEquals(16_384, heard[3 * 48_000]);
    }

    @Test
    void followsASoundCardThatRunsFast() {
        // After a minute, 0.05 % too fast would be 30 ms off.
        Mix.Voice voice = mix.new Voice();
        long last = 0;
        for (int i = 0; i < 6000; i++) {
            last = BEGIN + i * 10 * MS * 9995 / 10_000;
            voice.add(last, true, packet(0.5f), PACKET);
            mix.sendUntil(last);
        }
        mix.sendAll();
        assertEquals(List.of(), pauses);
        assertEquals(Mix.frame(last - BEGIN) + PACKET, end, 60);
        assertAllAre(16_384);
    }

    @Test
    void severalProcessesAreHeardAsOne() {
        Mix.Voice one = mix.new Voice(), other = mix.new Voice();
        for (int i = 0; i < 50; i++) {
            one.add(BEGIN + i * 10 * MS, true, packet(0.25f), PACKET);
            // The second one plays from 0.2 s on and is always read 30 ms later.
            if (i >= 23) other.add(BEGIN + (i - 3) * 10 * MS, true, packet(0.5f), PACKET);
            mix.sendUntil(BEGIN + (i + 1) * 10 * MS);
        }
        mix.sendAll();
        assertEquals(List.of(), pauses);
        assertEquals(8192, heard[20 * 480 - 1]);
        assertEquals(24_576, heard[20 * 480]);
        assertEquals(24_576, heard[47 * 480 - 1]);
        assertEquals(8192, heard[47 * 480]);
    }

    @Test
    void tooLoudIsNoCrackle() {
        assertEquals(Short.MAX_VALUE, Mix.sample(1.7f));
        assertEquals(Short.MIN_VALUE, Mix.sample(-1.7f));
        assertEquals(0, Mix.sample(Float.NaN));
    }

    @Test
    void readsLateWithoutLosingAnything() {
        // The computer was busy for two seconds, and then everything comes at once.
        Mix.Voice voice = mix.new Voice();
        for (int i = 0; i < 10; i++) voice.add(BEGIN + i * 10 * MS, true, packet(0.5f), PACKET);
        mix.sendUntil(BEGIN + 100 * MS);
        for (int i = 10; i < 210; i++) voice.add(BEGIN + i * 10 * MS, true, packet(0.5f), PACKET);
        mix.sendUntil(BEGIN + 2100 * MS);
        mix.sendAll();
        assertEquals(List.of(), pauses);
        assertEquals(210 * PACKET, count);
    }

    @Test
    void aListenerThatIsTooSlowLosesTheOldest() {
        Mix.Voice voice = mix.new Voice();
        for (int i = 0; i < 1000; i++) voice.add(BEGIN + i * 10 * MS, true, packet(i < 600 ? 0.25f : 0.5f), PACKET);
        mix.sendAll();
        assertEquals(4 * Mix.RATE, count);
        assertEquals(1000 * PACKET, end);
        assertEquals(16_384, heard[600 * PACKET]);
    }

    @Test
    void aHoleIsSilence() {
        // As when the game stood still for longer than Windows keeps sound.
        Mix.Voice voice = mix.new Voice();
        for (int i = 0; i < 50; i++) if (i < 20 || i > 24) voice.add(BEGIN + i * 10 * MS, true, packet(0.5f), PACKET);
        mix.sendAll();
        assertEquals(List.of(), pauses);
        assertEquals(50 * PACKET, count);
        assertEquals(16_384, heard[20 * PACKET - 1]);
        assertEquals(0, heard[20 * PACKET]);
        assertEquals(0, heard[25 * PACKET - 1]);
        assertEquals(16_384, heard[25 * PACKET]);
    }

    @Test
    void aClockThatIsWrongStillGivesWholeSound() {
        // Only the time of reading is known, which jumps by up to 30 ms.
        Mix.Voice voice = mix.new Voice();
        for (int i = 0; i < 100; i++) voice.add(BEGIN + i * 10 * MS + i * 7 % 30 * MS, false, packet(0.5f), PACKET);
        mix.sendAll();
        assertEquals(List.of(), pauses);
        assertEquals(100 * PACKET, count);
    }
}
