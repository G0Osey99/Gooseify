package dev.gooseify.core.util;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.util.ArrayList;
import java.util.List;

/** Lenient reading of JSON with the Gson that Minecraft 1.8.9 carries (2.2.4). Missing or odd values are defaults. */
public final class Json {
    private static final Gson PLAIN = new GsonBuilder().disableHtmlEscaping().create();
    private static final Gson PRETTY = new GsonBuilder().disableHtmlEscaping().setPrettyPrinting().create();

    private Json() {}

    /** JsonNull if it isn't JSON. */
    public static JsonElement parse(String text) {
        try {
            JsonElement e = new JsonParser().parse(text);
            return e == null ? JsonNull.INSTANCE : e;
        } catch (RuntimeException | StackOverflowError e) {
            return JsonNull.INSTANCE;
        }
    }

    public static String write(JsonElement e) { return PLAIN.toJson(e); }
    public static String pretty(JsonElement e) { return PRETTY.toJson(e); }

    public static JsonElement get(JsonElement o, String key) {
        if (o == null || !o.isJsonObject()) return JsonNull.INSTANCE;
        JsonElement v = o.getAsJsonObject().get(key);
        return v == null ? JsonNull.INSTANCE : v;
    }

    public static boolean has(JsonElement o, String key) { return o != null && o.isJsonObject() && o.getAsJsonObject().has(key); }
    public static boolean isNumber(JsonElement e) { return e.isJsonPrimitive() && e.getAsJsonPrimitive().isNumber(); }
    public static boolean isString(JsonElement e) { return e.isJsonPrimitive() && e.getAsJsonPrimitive().isString(); }
    public static boolean isBoolean(JsonElement e) { return e.isJsonPrimitive() && e.getAsJsonPrimitive().isBoolean(); }

    public static String str(JsonElement o, String key) {
        JsonElement v = get(o, key);
        return isString(v) ? v.getAsString() : "";
    }

    public static double num(JsonElement o, String key, double missing) {
        JsonElement v = get(o, key);
        return isNumber(v) ? v.getAsDouble() : missing;
    }

    public static int integer(JsonElement o, String key, int missing) { return (int) num(o, key, missing); }
    public static long whole(JsonElement o, String key) { return (long) num(o, key, 0); }

    public static boolean bool(JsonElement o, String key, boolean missing) {
        JsonElement v = get(o, key);
        return isBoolean(v) ? v.getAsBoolean() : missing;
    }

    /** The array's elements, or none. */
    public static List<JsonElement> items(JsonElement a) {
        List<JsonElement> out = new ArrayList<>();
        if (a != null && a.isJsonArray()) a.getAsJsonArray().forEach(out::add);
        return out;
    }

    public static JsonObject object(Object... pairs) {
        JsonObject o = new JsonObject();
        for (int i = 0; i < pairs.length; i += 2) o.add((String) pairs[i], element(pairs[i + 1]));
        return o;
    }

    public static JsonArray array(Iterable<?> values) {
        JsonArray a = new JsonArray();
        for (Object v : values) a.add(element(v));
        return a;
    }

    public static JsonElement element(Object v) {
        return switch (v) {
            case null -> JsonNull.INSTANCE;
            case JsonElement e -> e;
            case String s -> new JsonPrimitive(s);
            case Number n -> new JsonPrimitive(n);
            case Boolean b -> new JsonPrimitive(b);
            default -> throw new IllegalArgumentException("not JSON: " + v.getClass());
        };
    }
}
