package dev.gooseify.client.config;

import java.io.ByteArrayOutputStream;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

/** Unpacks the profiles that versions up to beta 8 shared. */
final class Packer {
    private Packer() {
    }

    /** Refuses anything that unpacks to more than the limit, since it comes from someone else. */
    static byte[] inflate(byte[] packed, int limit) throws DataFormatException {
        try (Inflater inflater = new Inflater(true)) {
            inflater.setInput(packed);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] block = new byte[4096];
            while (!inflater.finished()) {
                int read = inflater.inflate(block);
                if (read == 0 && (inflater.needsInput() || inflater.needsDictionary())) throw new DataFormatException("Cut short");
                if (out.size() + read > limit) throw new DataFormatException("Too large");
                out.write(block, 0, read);
            }
            return out.toByteArray();
        }
    }
}
