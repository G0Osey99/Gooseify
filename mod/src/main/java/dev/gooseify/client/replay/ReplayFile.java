package dev.gooseify.client.replay;

import java.io.Closeable;
import java.io.EOFException;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/**
 * A replay on disk: a page about it, then blocks of a few seconds. Each block is packed by itself and says how long it
 * is, so watching can start at any of them, and a crash while recording costs the last seconds and nothing else.
 */
final class ReplayFile implements Closeable {
    static final String EXTENSION = ".goosereplay";
    private static final String MAGIC = "GOOSEIFY REPLAY 1\n";
    private static final int PAGE = 32 * 1024, BLOCK_HEAD = 16;
    /** Far more than a block ever has. A damaged file mustn't ask for all the memory there is. */
    private static final int MOST = 256 << 20;

    /** Where a block is, and what time its first and last records have. */
    record Block(long at, int packed, int raw, int start, int end) {
    }

    private final RandomAccessFile file;
    private final Deflater deflater = new Deflater(Deflater.BEST_SPEED + 2);
    private final List<Block> blocks = new ArrayList<>();
    private byte[] room = new byte[1 << 16];

    private ReplayFile(Path path, String mode) throws IOException {
        file = new RandomAccessFile(path.toFile(), mode);
    }

    static ReplayFile create(Path path, ReplayInfo info) throws IOException {
        ReplayFile made = new ReplayFile(path, "rw");
        try {
            made.file.setLength(0);
            made.write(info);
            return made;
        } catch (IOException e) {
            made.close();
            throw e;
        }
    }

    static ReplayFile open(Path path) throws IOException {
        ReplayFile opened = new ReplayFile(path, "r");
        try {
            opened.find();
            return opened;
        } catch (IOException e) {
            opened.close();
            throw e;
        }
    }

    // --- The page about it ---

    static ReplayInfo info(Path path) throws IOException {
        try (RandomAccessFile file = new RandomAccessFile(path.toFile(), "r")) {
            byte[] page = new byte[PAGE];
            file.readFully(page);
            String text = new String(page, StandardCharsets.UTF_8);
            if (!text.startsWith(MAGIC)) throw new IOException("Not a replay");
            return ReplayInfo.load(text.substring(MAGIC.length()).strip());
        } catch (RuntimeException e) {
            throw new IOException("The page about it is damaged", e);
        }
    }

    static void info(Path path, ReplayInfo info) throws IOException {
        byte[] page = page(info);
        if (!Files.exists(path)) throw new IOException("Its file is gone");
        try (RandomAccessFile file = new RandomAccessFile(path.toFile(), "rw")) {
            file.write(page);
        }
    }

    void write(ReplayInfo info) throws IOException {
        byte[] page = page(info);
        file.seek(0);
        file.write(page);
    }

    private static byte[] page(ReplayInfo info) throws IOException {
        byte[] text = (MAGIC + info.save()).getBytes(StandardCharsets.UTF_8);
        if (text.length > PAGE) throw new IOException("Too many marks and camera points");
        byte[] page = Arrays.copyOf(text, PAGE);
        Arrays.fill(page, text.length, PAGE, (byte) ' ');
        return page;
    }

    // --- Blocks ---

    void add(byte[] raw, int length, int start, int end) throws IOException {
        deflater.reset();
        deflater.setInput(raw, 0, length);
        deflater.finish();
        int packed = 0;
        while (!deflater.finished()) {
            if (packed == room.length) room = Arrays.copyOf(room, room.length * 2);
            packed += deflater.deflate(room, packed, room.length - packed);
        }
        file.seek(file.length());
        file.writeInt(packed);
        file.writeInt(length);
        file.writeInt(start);
        file.writeInt(end);
        file.write(room, 0, packed);
    }

    private void find() throws IOException {
        long at = PAGE, size = file.length();
        while (at + BLOCK_HEAD <= size) {
            file.seek(at);
            Block block = new Block(at + BLOCK_HEAD, file.readInt(), file.readInt(), file.readInt(), file.readInt());
            // The last one may be cut off. After one that makes no sense there's no telling where the next begins.
            if (block.packed < 0 || block.raw < 0 || block.raw > MOST || block.start < 0 || block.end < block.start || block.at + block.packed > size) break;
            blocks.add(block);
            at = block.at + block.packed;
        }
        if (blocks.isEmpty()) throw new EOFException("Nothing was recorded");
    }

    List<Block> blocks() {
        return blocks;
    }

    byte[] read(Block block) throws IOException {
        byte[] packed = new byte[block.packed], raw = new byte[block.raw];
        file.seek(block.at);
        file.readFully(packed);
        try (Inflater inflater = new Inflater()) {
            inflater.setInput(packed);
            int length = 0;
            while (length < raw.length) {
                int more = inflater.inflate(raw, length, raw.length - length);
                if (more == 0) throw new EOFException("A block is too short");
                length += more;
            }
            return raw;
        } catch (DataFormatException e) {
            throw new IOException("A block is damaged", e);
        }
    }

    @Override
    public void close() throws IOException {
        deflater.end();
        file.close();
    }
}
