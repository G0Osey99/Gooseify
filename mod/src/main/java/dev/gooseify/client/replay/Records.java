package dev.gooseify.client.replay;

import io.netty.buffer.ByteBuf;

import java.io.EOFException;
import java.util.Arrays;

/** Records in memory, one after another: how long after the last one, what it is, and its bytes. */
final class Records {
    byte[] bytes;
    int length;

    Records(int room) {
        bytes = new byte[room];
    }

    /** The body is read, from where its reader is to its end. */
    void add(int after, int type, ByteBuf body) {
        int size = body.readableBytes();
        room(size + 15);
        number(after);
        number(type);
        number(size);
        body.readBytes(bytes, length, size);
        length += size;
    }

    private void room(int more) {
        if (length + more > bytes.length) bytes = Arrays.copyOf(bytes, Math.max(bytes.length * 2, length + more));
    }

    private void number(int value) {
        while ((value & ~127) != 0) {
            bytes[length++] = (byte) (value & 127 | 128);
            value >>>= 7;
        }
        bytes[length++] = (byte) value;
    }

    /** Goes through them. */
    static final class Reader {
        final byte[] bytes;
        private final int end;
        /** Of the record it is at. */
        int after, type, from, size;
        private int next;

        Reader(byte[] bytes, int length) {
            this.bytes = bytes;
            end = length;
        }

        /** Goes to the next record. False at the end. */
        boolean next() throws EOFException {
            if (next >= end) return false;
            after = number();
            type = number();
            size = number();
            from = next;
            if (after < 0 || size < 0 || size > end - next) throw new EOFException("A record is cut off");
            next += size;
            return true;
        }

        /** Where the next record is, for {@link #to}. */
        int at() {
            return next;
        }

        void to(int at) {
            next = at;
        }

        private int number() throws EOFException {
            int value = 0;
            for (int shift = 0; shift < 35; shift += 7) {
                if (next >= end) throw new EOFException("A record is cut off");
                byte read = bytes[next++];
                value |= (read & 127) << shift;
                if (read >= 0) return value;
            }
            throw new EOFException("A number is too long");
        }
    }
}
