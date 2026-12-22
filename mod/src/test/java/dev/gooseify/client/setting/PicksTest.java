package dev.gooseify.client.setting;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PicksTest {
    private final Picks picks = new Picks("columns", "Columns", List.of(new Picks.Option("a", "A", ""),
            new Picks.Option("b", "B", ""), new Picks.Option("c", "C", "")), List.of("a", "b"));

    @Test
    void turnsOnAtTheEndAndMovesBothWays() {
        picks.toggle("c");
        assertEquals(List.of("a", "b", "c"), picks.get());
        picks.move("a", "c");
        assertEquals(List.of("b", "c", "a"), picks.get());
        picks.move("a", "b");
        assertEquals(List.of("a", "b", "c"), picks.get());
        picks.toggle("b");
        assertEquals(List.of("a", "c"), picks.get());
        assertEquals("b", picks.inOrder().getLast().id());
    }

    @Test
    void dropsWhatItDoesntKnow() {
        picks.load(new JsonParser().parse("[\"c\",\"gone\",\"c\",\"a\"]"));
        assertEquals(List.of("c", "a"), picks.get());
        assertEquals("[\"c\",\"a\"]", picks.save().toString());
    }
}
