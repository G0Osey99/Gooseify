package dev.gooseify.client.video;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;

/**
 * Writes an MP4 with H.264 video and AAC sound. Frames, sound and {@link #cancel} may each come from a thread of their own. The file only appears
 * under its name once it's whole; until then there's one beside it that ends in ".part".
 */
public final class Mp4Writer implements AutoCloseable {
    public static final int SAMPLE_RATE = AacEncoder.RATE;

    private final Path file, part, whole;
    private final int width, height, fps;
    private final FileChannel samples;
    private final VideoEncoder encoder;
    private final AacEncoder sound = new AacEncoder();
    /** Sizes of the encoded frames, in order, and which of them are key frames. Only the encoder adds to these. */
    private final List<Integer> sizes = new ArrayList<>(), keys = new ArrayList<>();
    private boolean closed;
    private volatile boolean cancelled;

    /** width and height are even. */
    public Mp4Writer(Path file, int width, int height, int fps) throws IOException {
        boolean fits = width >= 2 && height >= 2 && width <= 8192 && height <= 8192;
        if (!fits || (width | height) % 2 != 0) throw new IllegalArgumentException("Can't write video of " + width + "x" + height);
        if (fps < 1 || fps > 480) throw new IllegalArgumentException("Can't write " + fps + " frames a second");
        this.file = file.toAbsolutePath();
        this.width = width;
        this.height = height;
        this.fps = fps;
        part = this.file.resolveSibling(this.file.getFileName() + ".part");
        whole = this.file.resolveSibling(this.file.getFileName() + ".part2");
        Files.createDirectories(this.file.getParent());
        samples = FileChannel.open(part, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.READ, StandardOpenOption.WRITE);
        int cores = Runtime.getRuntime().availableProcessors();
        try {
            encoder = new VideoEncoder(width, height, fps, Math.clamp(cores - (cores > 4 ? 2 : 1), 1, 16), this::store);
        } catch (RuntimeException | OutOfMemoryError e) {
            samples.close();
            Files.deleteIfExists(part);
            throw new IOException(e);
        }
    }

    /** Rows from the top, 0xAARRGGBB; the caller may reuse the array once this returns. Blocks while the encoder is behind, so memory stays bounded. */
    public void frame(int[] argb) throws IOException {
        if (argb.length < width * height) throw new IllegalArgumentException("The frame is too small");
        Source s = encoder.blank();
        s.take(argb);
        encoder.add(s);
    }

    /** The next interleaved left/right samples, and how many numbers that is, both sides together. May be called at any pace relative to frames; a clip may also have no sound at all. */
    public void sound(short[] stereo, int length) throws IOException {
        if (cancelled) throw new IOException("The clip was cancelled");
        synchronized (sound) {
            sound.add(stereo, length);
        }
    }

    /** Finishes the file. If anything went wrong before, it says so and leaves none behind. */
    @Override
    public synchronized void close() throws IOException {
        if (closed) return;
        closed = true;
        try {
            encoder.finish();
            if (sizes.isEmpty()) throw new IOException("The clip has no frames");
            assemble();
            samples.close();
            if (cancelled) throw new IOException("The clip was cancelled");
            try {
                Files.move(whole, file, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(whole, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            tidy();
        }
    }

    /** Gives up and leaves no file behind. Does nothing once the file is finished. */
    public void cancel() {
        cancelled = true;
        // Whoever waits in frame() or close() gets an exception from this.
        encoder.stop();
        synchronized (this) {
            closed = true;
            tidy();
        }
    }

    private void tidy() {
        encoder.stop();
        try {
            samples.close();
        } catch (IOException e) {
            // It's thrown away next.
        }
        for (Path p : new Path[]{part, whole}) {
            try {
                Files.deleteIfExists(p);
            } catch (IOException e) {
                p.toFile().deleteOnExit();
            }
        }
    }

    /** Keeps an encoded frame, with its size in front, until all are there. */
    private void store(byte[] unit, boolean key) throws IOException {
        ByteBuffer b = ByteBuffer.allocate(unit.length + 4).putInt(unit.length).put(unit).flip();
        while (b.hasRemaining()) samples.write(b);
        if (key) keys.add(sizes.size());
        sizes.add(unit.length + 4);
    }

    /** Writes the index and then all samples, with sound and picture taking turns every half second. */
    private void assemble() throws IOException {
        int count = sizes.size(), step = Math.max(1, fps / 2), chunks = Math.ceilDiv(count, step);
        long length = (long) count * SAMPLE_RATE / fps;
        List<byte[]> heard = List.of();
        synchronized (sound) {
            if (sound.samples() > 0) {
                // As long as the picture: some players go by the longer of the two, others stop with the shorter.
                sound.finish(length);
                heard = sound.frames();
            }
        }
        int[] frames = new int[chunks], sounds = new int[chunks];
        long[] videoAt = new long[chunks], soundAt = new long[chunks];
        long all = 0;
        for (int c = 0, done = 0; c < chunks; c++) {
            frames[c] = Math.min(step, count - c * step);
            int until = c == chunks - 1 ? heard.size() : (int) Math.min(heard.size(), (long) (c + 1) * step * SAMPLE_RATE / fps / AacEncoder.FRAME + 1);
            sounds[c] = until - done;
            videoAt[c] = all;
            for (int i = c * step; i < c * step + frames[c]; i++) all += sizes.get(i);
            soundAt[c] = all;
            for (; done < until; done++) all += heard.get(done).length;
        }
        // The index comes first, so that a site or a browser can start before it has the rest. Its size is known from a trial.
        boolean far = all > 0xf0000000L;
        long start = head(frames, sounds, videoAt, soundAt, heard, length, far).length + (far ? 16 : 8);
        for (int c = 0; c < chunks; c++) {
            videoAt[c] += start;
            soundAt[c] += start;
        }
        try (FileChannel out = FileChannel.open(whole, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE)) {
            write(out, ByteBuffer.wrap(head(frames, sounds, videoAt, soundAt, heard, length, far)));
            ByteBuffer data = ByteBuffer.allocate(16).putInt(far ? 1 : (int) (all + 8)).put(new byte[]{'m', 'd', 'a', 't'});
            if (far) data.putLong(all + 16);
            write(out, data.flip());
            long from = 0;
            for (int c = 0, done = 0; c < chunks; c++) {
                if (cancelled) throw new IOException("The clip was cancelled");
                for (long end = from + soundAt[c] - videoAt[c]; from < end; ) {
                    long moved = samples.transferTo(from, end - from, out);
                    if (moved == 0) throw new IOException("The encoded frames have gone from " + part);
                    from += moved;
                }
                for (int i = 0; i < sounds[c]; i++) write(out, ByteBuffer.wrap(heard.get(done++)));
            }
        }
    }

    private byte[] head(int[] frames, int[] sounds, long[] videoAt, long[] soundAt, List<byte[]> heard, long length, boolean far) {
        var pictures = new Boxes.Track(sizes.stream().mapToInt(i -> i).toArray(), frames, videoAt);
        var video = new Boxes.Video(width, height, fps, encoder.sequence, encoder.picture, keys, pictures);
        if (heard.isEmpty()) return Boxes.head(video, null, far);
        return Boxes.head(video, new Boxes.Sound(length, new Boxes.Track(heard.stream().mapToInt(f -> f.length).toArray(), sounds, soundAt)), far);
    }

    private static void write(FileChannel out, ByteBuffer b) throws IOException {
        while (b.hasRemaining()) out.write(b);
    }
}
