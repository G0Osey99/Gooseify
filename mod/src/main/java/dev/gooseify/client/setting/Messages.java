package dev.gooseify.client.setting;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;

/** Lines of chat, each with the key that sends it. */
public final class Messages extends Setting<List<Messages.Message>> {
    /** The key is in the same numbering as {@link Key}. */
    public record Message(int key, String text) {
    }

    /** The length is as much as Minecraft sends. */
    public static final int MOST = 20, LENGTH = 100;

    public Messages(String id, String name) {
        super(id, name, List.of());
    }

    public Messages about(String text) {
        setAbout(text);
        return this;
    }

    public void add() {
        List<Message> next = new ArrayList<>(value);
        next.add(new Message(Key.NONE, ""));
        set(next);
    }

    public void put(int index, Message message) {
        if (index >= value.size()) return;
        List<Message> next = new ArrayList<>(value);
        next.set(index, message);
        set(next);
    }

    public void remove(int index) {
        List<Message> next = new ArrayList<>(value);
        next.remove(index);
        set(next);
    }

    /** What a key sends, which is never more than one message. Null for nothing. */
    public String sentBy(int key) {
        if (key == Key.NONE) return null;
        for (Message message : value) if (message.key == key && !message.text.isBlank()) return message.text.strip();
        return null;
    }

    /** Whether another one further up already has its key, so this one is never sent. */
    public boolean isTaken(int index) {
        int key = value.get(index).key;
        return key != Key.NONE && value.subList(0, index).stream().anyMatch(m -> m.key == key && !m.text.isBlank());
    }

    /** Servers throw out whoever sends a colour code or a line break. */
    @Override
    protected List<Message> check(List<Message> next) {
        return next.stream().limit(MOST).map(m -> {
            String text = m.text.replaceAll("[\\p{Cntrl}\u00a7]", "");
            return new Message(m.key, text.length() > LENGTH ? text.substring(0, LENGTH) : text);
        }).toList();
    }

    @Override
    public boolean isPersonal() {
        return true;
    }

    @Override
    public JsonElement save() {
        JsonArray json = new JsonArray();
        for (Message message : value) {
            JsonObject each = new JsonObject();
            each.addProperty("key", message.key);
            each.addProperty("text", message.text);
            json.add(each);
        }
        return json;
    }

    @Override
    public void load(JsonElement json) {
        List<Message> next = new ArrayList<>();
        for (JsonElement each : json.getAsJsonArray()) {
            JsonObject message = each.getAsJsonObject();
            next.add(new Message(message.get("key").getAsInt(), message.get("text").getAsString()));
        }
        set(next);
    }
}
