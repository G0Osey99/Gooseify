package dev.gooseify.client.module.pvp;

import com.jcraft.jogg.Packet;
import com.jcraft.jogg.Page;
import com.jcraft.jogg.StreamState;
import com.jcraft.jogg.SyncState;
import com.jcraft.jorbis.Block;
import com.jcraft.jorbis.Comment;
import com.jcraft.jorbis.DspState;
import com.jcraft.jorbis.Info;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.UnsupportedAudioFileException;
import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Turns a player's own file into plain sound. The game has a reader for these too, but that one never comes back from
 * an ogg file it can't read, and the whole game waits for it.
 */
final class SoundReader {
    /** Seconds. What comes after isn't played. */
    static final int LONGEST = 30;
    private static final int CHUNK = 8192, HEADERS = 3;

    /** 16 bits, mono or stereo. */
    record Samples(byte[] bytes, AudioFormat format) {
    }

    private SoundReader() {
    }

    /** The message of what it throws is for the player. */
    static Samples read(Path file) throws IOException {
        try (InputStream from = new BufferedInputStream(Files.newInputStream(file))) {
            Samples samples = file.toString().endsWith(".ogg") ? ogg(from) : wav(from);
            if (samples.bytes.length == 0) throw new IOException("There's no sound in it");
            return samples;
        } catch (RuntimeException e) {
            throw new IOException("The file is damaged", e);
        }
    }

    private static AudioFormat format(float rate, int channels) throws IOException {
        if (channels != 1 && channels != 2) throw new IOException("It has " + channels + " channels. Save it in stereo or mono");
        return new AudioFormat(rate, 16, channels, true, false);
    }

    private static int most(AudioFormat format) {
        return (int) format.getSampleRate() * LONGEST * format.getFrameSize();
    }

    private static Samples wav(InputStream from) throws IOException {
        try (AudioInputStream stored = AudioSystem.getAudioInputStream(from)) {
            AudioFormat format = format(stored.getFormat().getSampleRate(), stored.getFormat().getChannels());
            try (AudioInputStream plain = AudioSystem.getAudioInputStream(format, stored)) {
                return new Samples(plain.readNBytes(most(format)), format);
            }
        } catch (UnsupportedAudioFileException e) {
            throw new IOException("It isn't a WAV file inside", e);
        }
    }

    private static Samples ogg(InputStream from) throws IOException {
        SyncState file = new SyncState();
        StreamState stream = new StreamState();
        Page page = new Page();
        Packet packet = new Packet();
        Info info = new Info();
        Comment comment = new Comment();
        DspState decoder = new DspState();
        Block block = new Block(decoder);
        file.init();
        info.init();
        comment.init();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        AudioFormat format = null;
        int headers = 0;
        boolean begun = false;
        while (format == null || out.size() < most(format)) {
            int found = file.pageout(page);
            if (found == 0) {
                int at = file.buffer(CHUNK), read = from.read(file.data, at, CHUNK);
                if (read < 0) break;
                file.wrote(read);
            }
            if (found != 1) continue;
            if (!begun) stream.init(page.serialno());
            begun = true;
            if (stream.pagein(page) < 0) continue;
            for (int next = stream.packetout(packet); next != 0; next = stream.packetout(packet)) {
                if (next < 0) continue;
                if (headers < HEADERS) {
                    if (info.synthesis_headerin(comment, packet) < 0) throw new IOException("It isn't Ogg Vorbis inside");
                    if (++headers < HEADERS) continue;
                    format = format(info.rate, info.channels);
                    decoder.synthesis_init(info);
                    block.init(decoder);
                } else if (block.synthesis(packet) == 0) {
                    decoder.synthesis_blockin(block);
                    take(decoder, info.channels, out);
                }
            }
        }
        if (format == null) throw new IOException(begun ? "The file is damaged" : "It isn't an ogg file inside");
        return new Samples(out.toByteArray(), format);
    }

    /** Everything that has been worked out so far. */
    private static void take(DspState decoder, int channels, ByteArrayOutputStream out) {
        float[][][] sound = new float[1][][];
        int[] at = new int[channels];
        for (int count = decoder.synthesis_pcmout(sound, at); count > 0; count = decoder.synthesis_pcmout(sound, at)) {
            for (int i = 0; i < count; i++) {
                for (int channel = 0; channel < channels; channel++) {
                    int value = Math.clamp(Math.round(sound[0][channel][at[channel] + i] * 32767), Short.MIN_VALUE, Short.MAX_VALUE);
                    out.write(value);
                    out.write(value >> 8);
                }
            }
            decoder.synthesis_read(count);
        }
    }
}
