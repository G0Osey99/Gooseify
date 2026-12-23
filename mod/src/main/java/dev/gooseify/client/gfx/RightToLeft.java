package dev.gooseify.client.gfx;

import com.ibm.icu.text.ArabicShaping;
import com.ibm.icu.text.ArabicShapingException;
import com.ibm.icu.text.Bidi;

/** Arabic and Hebrew, turned around and joined up so they read right when they're drawn from left to right. */
final class RightToLeft {
    private RightToLeft() {
    }

    static String shown(String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= 0x590 && c < 0x900 || c >= 0xFB1D && c < 0xFE00 || c >= 0xFE70 && c < 0xFEFD) return turned(text);
        }
        return text;
    }

    private static String turned(String text) {
        try {
            text = new ArabicShaping(ArabicShaping.LETTERS_SHAPE).shape(text);
        } catch (ArabicShapingException e) {
            // Then its letters stay apart, but in the right order.
        }
        Bidi order = new Bidi(text, Bidi.LEVEL_DEFAULT_RTL);
        order.setReorderingMode(Bidi.REORDER_DEFAULT);
        return order.writeReordered(Bidi.DO_MIRRORING);
    }
}
