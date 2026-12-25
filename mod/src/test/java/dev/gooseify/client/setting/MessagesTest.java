package dev.gooseify.client.setting;

import com.google.gson.JsonParser;
import dev.gooseify.client.setting.Messages.Message;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MessagesTest {
    private final Messages messages = new Messages("messages", "Messages");

    @Test
    void aKeySendsOneMessage() {
        messages.set(List.of(new Message(34, " "), new Message(34, " good game "), new Message(34, "/spawn"), new Message(Key.NONE, "never")));
        assertEquals("good game", messages.sentBy(34));
        assertNull(messages.sentBy(35));
        assertNull(messages.sentBy(Key.NONE));
        assertFalse(messages.isTaken(1), "the one above it is empty");
        assertTrue(messages.isTaken(2));
        assertFalse(messages.isTaken(3));
    }

    @Test
    void whatAServerWouldRefuseIsLeftOut() {
        messages.set(List.of(new Message(1, "\u00a7cred\nline" + "x".repeat(200))));
        assertEquals("credline" + "x".repeat(92), messages.sentBy(1));
        for (int i = 0; i < 30; i++) messages.add();
        assertEquals(Messages.MOST, messages.get().size());
    }

    @Test
    void theyAreSavedAndNeverShared() {
        messages.set(List.of(new Message(-98, "/hub"), new Message(Key.NONE, "")));
        Messages other = new Messages("messages", "Messages");
        other.load(messages.save());
        assertEquals(messages.get(), other.get());
        assertThrows(RuntimeException.class, () -> other.load(new JsonParser().parse("[{\"key\": 3}]")));
        assertEquals(messages.get(), other.get());
        assertTrue(messages.isPersonal());
    }
}
