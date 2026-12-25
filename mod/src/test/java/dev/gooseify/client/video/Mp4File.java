package dev.gooseify.client.video;

import net.sourceforge.jaad.aac.Decoder;
import net.sourceforge.jaad.aac.SampleBuffer;
import org.jcodec.codecs.h264.H264Decoder;
import org.jcodec.codecs.h264.io.model.SeqParameterSet;
import org.jcodec.common.model.ColorSpace;
import org.jcodec.common.model.Picture;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Reads an MP4 back for the tests, going by what the boxes say, and decodes it with JCodec and JAAD. */
final class Mp4File {
    record Box(String type, ByteBuffer body, int at, List<Box> inside) {
        Box in(String path) {
            Box b = this;
            for (String type : path.split("/")) {
                b = b.inside.stream().filter(x -> x.type.equals(type)).findFirst().orElseThrow(() -> new AssertionError("No " + type + " in " + path));
            }
            return b;
        }

        /** The 32-bit number at a place in the body. */
        int u32(int at) {
            return body.getInt(at);
        }
    }

    /** One track, and the samples it's made of. */
    final class Track {
        final Box box;
        final String kind;
        final int rate, start, length;
        final List<ByteBuffer> samples = new ArrayList<>();

        private Track(Box box) {
            this.box = box;
            kind = text(box.in("mdia/hdlr").body, 8);
            rate = box.in("mdia/mdhd").u32(12);
            Box edit = box.in("edts/elst");
            length = edit.u32(8);
            start = edit.u32(12);
            Box table = box.in("mdia/minf/stbl"), chunks = table.in("stco"), runs = table.in("stsc"), sizes = table.in("stsz");
            for (int c = 0, run = 0, i = 0; c < chunks.u32(4); c++) {
                while (run + 1 < runs.u32(4) && runs.u32(8 + 12 * (run + 1)) <= c + 1) run++;
                int at = chunks.u32(8 + 4 * c);
                for (int k = 0; k < runs.u32(12 + 12 * run); k++, i++) {
                    int size = sizes.u32(12 + 4 * i);
                    samples.add(ByteBuffer.wrap(all, at, size).slice());
                    at += size;
                }
            }
        }

        /** How long all samples last, in seconds, before anything is cut off. */
        double lasts() {
            Box times = box.in("mdia/minf/stbl/stts");
            double sum = 0;
            for (int i = 0; i < times.u32(4); i++) sum += (double) times.u32(8 + 8 * i) * times.u32(12 + 8 * i);
            return sum / rate;
        }
    }

    final byte[] all;
    final Box root;
    Track video, sound;

    Mp4File(Path path) throws IOException {
        all = Files.readAllBytes(path);
        root = new Box("", null, 0, boxes(0, all.length));
        for (Box b : root.in("moov").inside) {
            if (!b.type.equals("trak")) continue;
            Track t = new Track(b);
            if (t.kind.equals("vide")) video = t;
            else sound = t;
        }
    }

    private static String text(ByteBuffer b, int at) {
        byte[] four = new byte[4];
        b.get(at, four);
        return new String(four, StandardCharsets.US_ASCII);
    }

    private List<Box> boxes(int from, int to) {
        List<Box> found = new ArrayList<>();
        ByteBuffer b = ByteBuffer.wrap(all);
        for (int at = from; at < to; ) {
            int size = b.getInt(at);
            if (size < 8 || at + size > to) throw new AssertionError("A box of " + size + " at " + at + " doesn't fit before " + to);
            String type = text(b, at + 4);
            boolean more = List.of("moov", "trak", "edts", "mdia", "minf", "dinf", "stbl").contains(type);
            found.add(new Box(type, b.slice(at + 8, size - 8), at, more ? boxes(at + 8, at + size) : List.of()));
            at += size;
        }
        return found;
    }

    /** Decodes all frames. */
    List<byte[][]> pictures() {
        ByteBuffer entry = video.box.in("mdia/minf/stbl/stsd").body;
        // The parameter sets, behind the boxes' heads and the picture's description.
        int sets = 8 + 8 + 78 + 8 + 6, first = entry.getShort(sets), second = entry.getShort(sets + 2 + first + 1);
        List<byte[]> units = new ArrayList<>();
        for (ByteBuffer s : video.samples) {
            assertEquals(s.limit() - 4, s.getInt(0), "One unit makes one frame");
            units.add(bytes(s.slice(4, s.limit() - 4)));
        }
        return decode(bytes(entry.slice(sets + 2, first)), bytes(entry.slice(sets + 2 + first + 3, second)), units);
    }

    /** Decodes H.264 units; each picture is the luma and the two chroma planes, whole macroblocks as they are. */
    static List<byte[][]> decode(byte[] sequence, byte[] picture, List<byte[]> units) {
        H264Decoder decoder = new H264Decoder();
        ByteBuffer sps = ByteBuffer.wrap(sequence, 1, sequence.length - 1).slice();
        decoder.addSps(List.of(sps.duplicate()));
        decoder.addPps(List.of(ByteBuffer.wrap(picture, 1, picture.length - 1).slice()));
        SeqParameterSet set = SeqParameterSet.read(sps);
        int w = (set.picWidthInMbsMinus1 + 1) * 16, h = (set.picHeightInMapUnitsMinus1 + 1) * 16;
        List<byte[][]> out = new ArrayList<>();
        for (byte[] unit : units) {
            Picture p = decoder.decodeFrameFromNals(List.of(ByteBuffer.wrap(unit.clone())), Picture.create(w, h, ColorSpace.YUV420J).getData());
            if (p == null) throw new AssertionError("Frame " + out.size() + " can't be decoded");
            byte[][] planes = new byte[3][];
            for (int c = 0; c < 3; c++) {
                planes[c] = p.getPlaneData(c).clone();
                // JCodec counts from -128.
                for (int i = 0; i < planes[c].length; i++) planes[c][i] += (byte) 128;
            }
            out.add(planes);
        }
        return out;
    }

    /** Decodes the sound and cuts it as the edit list says. */
    short[] heard() throws IOException {
        Decoder decoder = new Decoder(AacEncoder.CONFIG);
        SampleBuffer to = new SampleBuffer();
        to.setBigEndian(true);
        ByteArrayOutputStream pcm = new ByteArrayOutputStream();
        for (ByteBuffer s : sound.samples) {
            decoder.decodeFrame(bytes(s), to);
            pcm.write(to.getData());
        }
        short[] out = new short[sound.length * 2];
        ByteBuffer.wrap(pcm.toByteArray(), sound.start * 4, out.length * 2).asShortBuffer().get(out);
        return out;
    }

    static byte[] bytes(ByteBuffer b) {
        byte[] out = new byte[b.remaining()];
        b.get(b.position(), out);
        return out;
    }
}
