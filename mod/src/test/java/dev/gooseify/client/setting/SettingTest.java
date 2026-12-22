package dev.gooseify.client.setting;

import com.google.gson.JsonPrimitive;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SettingTest {
    private enum Fruit { APPLE, PEAR }

    @Test
    void sliderKeepsToItsStepsAndRange() {
        Slider slider = new Slider("s", "S", 1, 0.5, 2, 0.05);
        slider.set(1.234);
        assertEquals(1.25, slider.get());
        assertEquals("1.25", slider.text());
        slider.set(99.0);
        assertEquals(2, slider.get());
        slider.set(Double.NaN);
        assertEquals(1, slider.get());
    }

    @Test
    void changesAreToldOnceAndOnlyWhenReal() {
        AtomicInteger told = new AtomicInteger();
        Toggle toggle = new Toggle("t", "T", false);
        toggle.onChange(told::incrementAndGet);
        toggle.set(false);
        assertEquals(0, told.get());
        toggle.set(true);
        assertEquals(1, told.get());
    }

    @Test
    void colourSavesOpacityAndChroma() {
        Colour colour = new Colour("c", "C", 0xFF6CB4FF);
        colour.set(0x80102030);
        colour.setChroma(true);
        Colour other = new Colour("c", "C", 0);
        other.load(colour.save());
        assertEquals(0x80102030, other.get());
        assertTrue(other.chroma());
        other.load(new JsonPrimitive("#ff000000"));
        assertFalse(other.chroma());
    }

    @Test
    void aColourWithoutOpacityStaysSolid() {
        Colour colour = new Colour("c", "C", 0xFFFFFFFF, false);
        colour.set(0x00112233);
        assertEquals(0xFF112233, colour.get());
    }

    @Test
    void anUnknownChoiceIsRefused() {
        Choice<Fruit> choice = new Choice<>("f", "F", Fruit.APPLE);
        choice.load(new JsonPrimitive("pear"));
        assertTrue(choice.is(Fruit.PEAR));
        assertThrows(RuntimeException.class, () -> choice.load(new JsonPrimitive("banana")));
        assertTrue(choice.is(Fruit.PEAR));
    }
}
