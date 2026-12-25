package dev.gooseify.client.video;

/**
 * The Huffman codes of AAC. Codes count up through the lengths, so a book is only how many codes there are of each length and which values they stand
 * for in turn. Both were taken from the decoder tables of JAAD, which is in the public domain.
 */
final class AacBooks {
    /** One code book: for each value, its code and how long that is. */
    static final class Book {
        final int[] code;
        final byte[] length;

        /** The counts for 1 bit, 2 bits and so on, and the values, three hexadecimal digits each. */
        Book(String counts, String values) {
            code = new int[values.length() / 3];
            length = new byte[code.length];
            int next = 0, at = 0, bits = 0;
            for (String count : counts.split(" ")) {
                bits++;
                next <<= 1;
                for (int i = Integer.parseInt(count); i > 0; i--, at += 3) {
                    int value = Integer.parseInt(values, at, at + 3, 16);
                    code[value] = next++;
                    length[value] = (byte) bits;
                }
            }
        }
    }

    /** How many values make one code in each book, and the largest size a value may have. */
    static final int[] GROUP = {0, 4, 4, 4, 4, 2, 2, 2, 2, 2, 2, 2}, MOST = {0, 1, 1, 2, 2, 4, 4, 7, 7, 12, 12, 8191};
    /** The book whose value 16 says that the real one follows. */
    static final int ESCAPE = 11;

    /** Books 1 to 11 are for the spectrum, at their number less one. The last is for steps between scale factors, from -60 to 60. */
    private static final Book[] BOOKS = {
            new Book("1 0 0 0 8 0 24 0 24 8 16",
                    "02804300d02703102902502b01f03a01602602e02202a04c02400401c04003001002c04602003403200a04400c04200e01e04901303d03302f02302103704102d01900f00701d"
                    + "03b03901500101b03504504d01704f00500904b03f00b00301104703c01401803805000804800600004a03e01a01200203604e"),
            new Book("0 0 1 1 7 24 15 19 14",
                    "02804300d02902502701f02b03102201602e02a03002600c03a04000402404604402001003201c00e01e00a04c03402c04202f04101302103d04b04701901d04f00f00100b037"
                    + "04903b01500701100500301b04503f02d03501700903303902304d03c01403800001801a05000603e01200804803600204a04e"),
            new Book("1 0 0 4 2 6 3 5 15 15 8 9 3 3 5 2",
                    "00001b00100900302400400c00a01e00d01c02702801f02503600200503f03000701002d00e04200601500f01200b03903101602a02b02e02102201304302904002000801104b"
                    + "03301d03701904803402603a02c04c01801702304904504e01a04f04603203501403c02f03d04404105004d04703b03804a03e"),
            new Book("0 0 0 10 6 0 9 21 8 14 11 2",
                    "02800d02502701f01b02400000401e01c00c00100a00300904302b03102904204003003a01000e02a01602002e02602203f03902d03700b01500500f01301d007021036002012"
                    + "00603404c04602c03204403304b04501901104901703d02304f02f03b04103504704d01804800803c01403805001a04e04a03e"),
            new Book("1 0 0 4 4 0 4 12 12 12 18 10 4",
                    "02801f03102902703002001e03201602a03a02601503b01d03301703902102f00d04302502b00c03404401c00e04202e02201803c01403800b04101903704503d00f013024004"
                    + "04d04c00302c04b01b03502300502d04000a01001a00204e03603e04600601204a03f00100704701104f049009048008050000"),
            new Book("0 0 0 9 0 16 13 8 23 8 4",
                    "02803102702901f03202003001e03903b01701501602103a02f03302601d02a03801801403c00e04404202200c03402e01c04300d02502b04500b01903d04103701300f046040"
                    + "00a01002d01b04d00500303504b02302400600203e01200404e04a01a04c03602c00901103f04904704f007001050008000048"),
            new Book("1 0 2 1 0 4 5 10 14 15 8 4",
                    "00000800100901100a01000201900b01201800301301a00c02100d02901b01400402002201502a00503102800e02301d01c02b01603200f01e00603002403902503a02c033017"
                    + "03b03402d02601f03800703502e03c02702f03d03e03603703f"),
            new Book("0 0 1 5 7 10 14 15 8 4",
                    "00901100800a00101200001000201900b01a01301b02100c02201401800302301c02a02901500d02b01d02402c00402502001603203100e01e03302d02803400502603903a017"
                    + "03503b00f02e01f03603c03002700603d03e03702f03800703f"),
            new Book("1 0 2 1 0 4 3 8 11 20 31 38 32 14 4",
                    "00000d00100e01b00f01a00202801c01002700301d02901103501e01203602a00403404201f01302b04304f03700502004101402c01506903804405005c00606a02202d021039"
                    + "07601605d04e04505106b00707702f03a02e00808305202304606805b05e08407806c01705f05304703c03b03009004907506d08502400909107905409d03d06e01807a086048"
                    + "06002501909e09203104a05506f09300a06109f08208703e05602607b07c03f08f05703204b0700630a10330940620a009508804006404c00b0a205809c08904d06507d00c096"
                    + "07107e08a0660a305907309706705a07208b07407f08008108d0a508c0980a40990a60a708e09a09b0a8"),
            new Book("0 0 0 3 8 14 17 25 31 41 22 8",
                    "00e00f01b01c00d00101002902801d02a01a00201e03601103500003702b02700303801f04301204204402c04503905002005103404f00401302d04605203a05305d02e021047"
                    + "06a05e04105c00506901406b05f03b02205406001502f06c03c04806d04906105507704e05607803007602300606e07903d08401606206f07a06308504a08602408303107b057"
                    + "06803e05b09106409208801709007c00707008703204b07109400809302506505808903f01809e07d09f09504c0a00960a103305907508a08209d00904007e0a202607207f019"
                    + "0970a306604d05a08b0730a400a06708f08c09809900b09a08008d09c0740a508e08109b0a700c0a60a8"),
            new Book("0 0 0 2 6 7 16 59 55 95 43 6",
                    "00001212001100102301302401403403502202500203604501504602604703703300305605702704801605803805904906802806706903901705404311511311406a11604404a"
                    + "00403205a06511711211802907903a06b05b07611a07a07811908702101804b11b07b11c09811106c0a902a05c0ba11d08b08a03b05511e0cb07c04c06d07d00508c11f0dc019"
                    + "0890fe05d0ed03c08d07e02b08e09b09c10f04d06e06609d05e08f07f01a0ad0060ac09a09e04e02c09f03d06f0ae0900af0a00be01b0770b008003e05f0ab04f0bd0df0700e0"
                    + "02d1100600c00bf0a10810910100510070400c10de0e10cf02f0e20920710b20b10f00d001c0500bc03f01e0ce0820410610620f20520c20f10d10e30d20880c302e0a20f3073"
                    + "0b41010930a30f40b30630c40ef03007201d0e50080e40830d30841020cd07403110410301f0a40530f50950e60940640420b50c50d41051060961000850990090a60a50d50f6"
                    + "0b70f70d60750860a71070c60c90200b60b80e80e70c80c70970f90e90d91080f80aa0d70a800a0d80bb0da0b90ea00d0fa10910a0ca0fb0dd00b0eb10b10c0db0ee0fc0ec0cc"
                    + "0fd00e00c10d0ff00f10e"),
            new Book("1 0 1 3 2 4 3 5 4 6 6 6 5 8 4 7 3 7 46",
                    "03c03b03d03a03e03903f03804003704104203604303504403404503304603203104704803004902f04a02e04c04b04d04e02d02b02c04f02a029050028051027052026053025"
                    + "02305502102402205402005705901e01f05601d01a01b01c01805801901601705a01501300300100200006206306406506607506105b05c05d05e05f06006806f070071072073"
                    + "07406e06906a06b06c06d07600600800900a00506707807700400700f01001201401100b00c00e00d")};
    static final Book SCALE = BOOKS[11];

    private AacBooks() {
    }

    static Book of(int number) {
        return BOOKS[number - 1];
    }

    /** What a run of levels takes in a book, or a lot if they don't fit. */
    static int bits(int[] q, int from, int to, int number, int most) {
        if (number == 0) return most == 0 ? 0 : 1 << 20;
        if (most > MOST[number]) return 1 << 20;
        byte[] length = BOOKS[number - 1].length;
        int all = 0;
        for (int i = from; i < to; i += GROUP[number]) {
            all += length[index(q, i, number)];
            if (number > 6 || number == 3 || number == 4) for (int k = i; k < i + GROUP[number]; k++) if (q[k] != 0) all++;
            if (number == ESCAPE) all += beyond(q[i]) + beyond(q[i + 1]);
        }
        return all;
    }

    /** The bits of an escaped value: as many ones as it has bits more than 5, a nought, and all but its highest. */
    private static int beyond(int v) {
        int size = Math.abs(v);
        return size < 16 ? 0 : 2 * (31 - Integer.numberOfLeadingZeros(size)) - 3;
    }

    static void write(Bits out, int[] q, int from, int to, int number) {
        Book book = BOOKS[number - 1];
        for (int i = from; i < to; i += GROUP[number]) {
            int at = index(q, i, number);
            out.put(book.length[at], book.code[at]);
            if (number == 1 || number == 2 || number == 5 || number == 6) continue;
            for (int k = i; k < i + GROUP[number]; k++) if (q[k] != 0) out.put(1, q[k] < 0 ? 1 : 0);
            if (number == ESCAPE) for (int k = i; k < i + 2; k++) escape(out, Math.abs(q[k]));
        }
    }

    private static void escape(Bits out, int size) {
        if (size < 16) return;
        int high = 31 - Integer.numberOfLeadingZeros(size);
        out.put(high - 3, (1 << high - 3) - 2);
        out.put(high, size);
    }

    private static int index(int[] q, int i, int number) {
        return switch (number) {
            case 1, 2 -> ((q[i] + 1) * 3 + q[i + 1] + 1) * 9 + (q[i + 2] + 1) * 3 + q[i + 3] + 1;
            case 3, 4 -> (Math.abs(q[i]) * 3 + Math.abs(q[i + 1])) * 9 + Math.abs(q[i + 2]) * 3 + Math.abs(q[i + 3]);
            case 5, 6 -> (q[i] + 4) * 9 + q[i + 1] + 4;
            case 7, 8 -> Math.abs(q[i]) * 8 + Math.abs(q[i + 1]);
            case 9, 10 -> Math.abs(q[i]) * 13 + Math.abs(q[i + 1]);
            default -> Math.min(Math.abs(q[i]), 16) * 17 + Math.min(Math.abs(q[i + 1]), 16);
        };
    }
}
