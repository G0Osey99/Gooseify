package dev.gooseify.client.module.pvp;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import javax.sound.sampled.AudioFileFormat;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The game's own reader never comes back from most of the bad files here. */
@Timeout(20)
class SoundReaderTest {
    @TempDir
    Path folder;

    private static byte[] tone() throws IOException {
        try (var from = SoundReaderTest.class.getResourceAsStream("/sounds/tone.ogg")) {
            return from.readAllBytes();
        }
    }

    private SoundReader.Samples read(String name, byte[] bytes) throws IOException {
        return SoundReader.read(Files.write(folder.resolve(name), bytes));
    }

    private Path wav(AudioFormat format, int frames) throws IOException {
        Path file = folder.resolve("made.wav");
        byte[] sound = new byte[frames * format.getFrameSize()];
        Arrays.fill(sound, (byte) 0x20);
        AudioSystem.write(new AudioInputStream(new ByteArrayInputStream(sound), format, frames), AudioFileFormat.Type.WAVE, file.toFile());
        return file;
    }

    private static int loudest(byte[] sound) {
        int most = 0;
        for (int i = 0; i + 1 < sound.length; i += 2) most = Math.max(most, Math.abs((short) (sound[i] & 255 | sound[i + 1] << 8)));
        return most;
    }

    @Test
    void readsOgg() throws IOException {
        var sound = read("hit.ogg", tone());
        assertEquals(2, sound.format().getChannels());
        assertEquals(22050, sound.format().getSampleRate());
        assertEquals(0.25, sound.bytes().length / 4 / 22050.0, 0.03);
        // As loud as ffmpeg finds it, -21 dB.
        assertEquals(0.089 * Short.MAX_VALUE, loudest(sound.bytes()), 150);
    }

    @Test
    void readsEveryKindOfWav() throws IOException {
        for (int bits : new int[]{8, 16, 24, 32}) {
            for (int channels : new int[]{1, 2}) {
                var sound = SoundReader.read(wav(new AudioFormat(44100, bits, channels, bits > 8, false), 4410));
                assertEquals(16, sound.format().getSampleSizeInBits());
                assertEquals(channels, sound.format().getChannels());
                assertEquals(4410 * 2 * channels, sound.bytes().length, bits + " bits");
            }
        }
        var three = assertThrows(IOException.class, () -> SoundReader.read(wav(new AudioFormat(44100, 16, 3, true, false), 4410)));
        assertTrue(three.getMessage().startsWith("It has 3 channels"));
    }

    @Test
    void stopsAfterHalfAMinute() throws IOException {
        var sound = SoundReader.read(wav(new AudioFormat(8000, 16, 1, true, false), 8000 * 40));
        assertEquals(8000 * 2 * SoundReader.LONGEST, sound.bytes().length);
    }

    @Test
    void comesBackFromAFileThatIsSomethingElse() {
        byte[] noise = new byte[60_000], music = new byte[60_000];
        new Random(1).nextBytes(noise);
        System.arraycopy(new byte[]{'I', 'D', '3', 3, 0}, 0, music, 0, 5);
        for (String type : new String[]{".ogg", ".wav"}) {
            for (byte[] bytes : new byte[][]{noise, music, new byte[0], new byte[100], Arrays.copyOf(noise, 100)}) {
                assertThrows(IOException.class, () -> read("odd" + type, bytes));
            }
        }
    }

    @Test
    void comesBackFromHalfADownload() throws IOException {
        byte[] whole = tone();
        for (int length = 0; length < whole.length; length += 37) {
            byte[] part = Arrays.copyOf(whole, length);
            try {
                assertTrue(read("part.ogg", part).bytes().length > 0);
            } catch (IOException e) {
                assertTrue(length < whole.length);
            }
        }
        Random random = new Random(2);
        for (int i = 0; i < 200; i++) {
            byte[] damaged = whole.clone();
            for (int k = 0; k < 8; k++) damaged[random.nextInt(damaged.length)] = (byte) random.nextInt();
            try {
                read("damaged.ogg", damaged);
            } catch (IOException expected) {
                // As good as playing what's left of it.
            }
        }
    }
}
