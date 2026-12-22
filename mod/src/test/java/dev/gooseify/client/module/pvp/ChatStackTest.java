package dev.gooseify.client.module.pvp;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ChatStackTest {
    private final ChatStack stack = new ChatStack();

    @Test
    void aRepeatKeepsTheNumberAndCounts() {
        ChatStack.Line first = stack.add("Hello", 0), second = stack.add("Hello", 1000), third = stack.add("Hello", 2000);
        assertEquals(1, first.count());
        assertEquals(3, third.count());
        assertEquals(first.id(), second.id());
        assertEquals(first.id(), third.id());
    }

    @Test
    void differentLinesHaveDifferentNumbers() {
        assertNotEquals(stack.add("a", 0).id(), stack.add("b", 0).id());
        assertNotEquals(stack.nextId(), stack.nextId());
    }

    @Test
    void anOldLineStartsAgain() {
        ChatStack.Line first = stack.add("Hello", 0), later = stack.add("Hello", ChatStack.RECENT + 1);
        assertEquals(1, later.count());
        assertNotEquals(first.id(), later.id());
    }

    @Test
    void ourNumbersAreTold() {
        assertTrue(ChatStack.owns(stack.nextId()));
        assertFalse(ChatStack.owns(0));
        assertFalse(ChatStack.owns(-1));
        assertFalse(ChatStack.owns(1234));
    }

    @Test
    void decorationIsLeftAlone() {
        assertFalse(ChatStack.stackable(""));
        assertFalse(ChatStack.stackable("-----------"));
        assertTrue(ChatStack.stackable("GG"));
        assertTrue(ChatStack.stackable("- 1 -"));
    }
}
