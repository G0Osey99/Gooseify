package dev.gooseify.client.config;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.CRC32;

/**
 * A profile as a word short enough for a chat message. It holds only what the player changed, by number: everything
 * that can be changed has a line in share-codes.txt, and its number is how far down that is. So lines are only ever
 * added at the end, and what a newer version can change and this one can't is always the last part of a code.
 *
 * <p>Inside are the profile's version, the changes in the order of their numbers, and a checksum. A change starts with
 * how many numbers it skips and one bit for its value, which is all that most of them need.
 */
final class ShareCode {
    /** Letters and digits only: a double click selects all of it, and no chat takes a part for bold or a link. */
    private static final String ALPHABET = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz";
    private static final BigInteger BASE = BigInteger.valueOf(ALPHABET.length());
    private static final String START = "GOOSE";
    /** Anywhere in the text, so a whole message can be copied. Much longer than a code with everything changed. */
    private static final Pattern CODE = Pattern.compile("\\b" + START + "([0-9A-Za-z]{3,10000})\\b");
    static final List<Line> LINES = lines();

    /** One thing that can be changed. Choices are numbered by their place here too. */
    record Line(String kind, String module, String setting, List<String> choices) {
    }

    private ShareCode() {
    }

    private static List<Line> lines() {
        try (InputStream in = ShareCode.class.getResourceAsStream("/assets/gooseify/share-codes.txt")) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).lines().filter(l -> !l.startsWith("#")).map(l -> {
                String[] part = l.split(" ");
                return new Line(part[0], part[1], part.length > 2 ? part[2] : "", part.length > 3 ? List.of(part[3].split(",")) : List.of());
            }).toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    // --- Writing ---

    /** From modules as a profile has them, each with only what was changed. */
    static String write(int version, JsonObject modules) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(version);
        int next = 0;
        for (int number = 0; number < LINES.size(); number++) {
            Line line = LINES.get(number);
            JsonElement value = find(modules, line);
            if (value == null) continue;
            byte[] rest = value(line, value);
            if (rest == null) continue;
            number(out, (number - next) << 1 | rest[0]);
            out.write(rest, 1, rest.length - 1);
            next = number + 1;
        }
        return seal(out.toByteArray());
    }

    /** Adds the checksum and makes it a code. */
    static String seal(byte[] bytes) {
        int sum = checksum(bytes, bytes.length);
        return START + letters(ByteBuffer.allocate(bytes.length + 2).put(bytes).putShort((short) sum).array());
    }

    private static JsonElement find(JsonObject modules, Line line) {
        JsonObject module = modules.getAsJsonObject(line.module);
        if (module == null) return null;
        if (line.setting.isEmpty()) return module.get(line.kind);
        JsonObject settings = module.getAsJsonObject("settings");
        return settings == null ? null : settings.get(line.setting);
    }

    /** The bit for the start of the change, then what follows it. Null if it can't be said. */
    private static byte[] value(Line line, JsonElement value) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        switch (line.kind) {
            case "on", "toggle" -> out.write(value.getAsBoolean() ? 1 : 0);
            case "slider" -> {
                long hundredths = Math.round(value.getAsDouble() * 100);
                boolean whole = hundredths % 100 == 0;
                out.write(whole ? 1 : 0);
                signed(out, (int) (whole ? hundredths / 100 : hundredths));
            }
            case "key" -> {
                out.write(0);
                signed(out, value.getAsInt());
            }
            case "colour" -> {
                boolean chroma = value.isJsonObject();
                String hex = chroma ? value.getAsJsonObject().get("colour").getAsString() : value.getAsString();
                out.write(chroma ? 1 : 0);
                out.writeBytes(ByteBuffer.allocate(4).putInt(Integer.parseUnsignedInt(hex.substring(1), 16)).array());
            }
            case "choice" -> {
                int choice = line.choices.indexOf(value.getAsString());
                if (choice < 0) return null;
                out.write(0);
                number(out, choice);
            }
            case "picks" -> {
                List<Integer> picked = new ArrayList<>();
                for (JsonElement pick : value.getAsJsonArray()) if (line.choices.contains(pick.getAsString())) picked.add(line.choices.indexOf(pick.getAsString()));
                out.write(0);
                number(out, picked.size());
                for (int choice : picked) number(out, choice);
            }
            // Quarters of a unit are less than a pixel on any screen.
            case "place" -> {
                JsonObject place = value.getAsJsonObject();
                int scale = Math.round(place.get("scale").getAsFloat() * 100);
                out.write(scale == 100 ? 0 : 1);
                out.write(place.get("column").getAsInt() * 3 + place.get("row").getAsInt());
                signed(out, Math.round(place.get("x").getAsFloat() * 4));
                signed(out, Math.round(place.get("y").getAsFloat() * 4));
                if (scale != 100) number(out, scale);
            }
            default -> throw new IllegalStateException("share-codes.txt has a " + line.kind);
        }
        return out.toByteArray();
    }

    /** Seven bits at a time, the smallest first, with the eighth set while there's more. */
    private static void number(ByteArrayOutputStream out, int value) {
        for (; (value & ~0x7F) != 0; value >>>= 7) out.write(value & 0x7F | 0x80);
        out.write(value);
    }

    /** Small numbers stay small on both sides of zero. */
    private static void signed(ByteArrayOutputStream out, int value) {
        number(out, value << 1 ^ value >> 31);
    }

    private static int checksum(byte[] bytes, int length) {
        CRC32 crc = new CRC32();
        crc.update(bytes, 0, length);
        return (int) crc.getValue() & 0xFFFF;
    }

    /** The bytes as one large number, the last digit first. They never start with a zero, which would be lost. */
    private static String letters(byte[] bytes) {
        StringBuilder text = new StringBuilder();
        for (BigInteger left = new BigInteger(1, bytes); left.signum() > 0; ) {
            BigInteger[] split = left.divideAndRemainder(BASE);
            text.append(ALPHABET.charAt(split[1].intValue()));
            left = split[0];
        }
        return text.toString();
    }

    // --- Reading ---

    /** The profile in a text, with only what was changed. Null if there's no code in it; throws if the code is damaged. */
    static JsonObject read(String text) {
        Matcher found = CODE.matcher(text);
        if (!found.find()) return null;
        BigInteger number = BigInteger.ZERO;
        String letters = found.group(1);
        for (int i = letters.length() - 1; i >= 0; i--) number = number.multiply(BASE).add(BigInteger.valueOf(ALPHABET.indexOf(letters.charAt(i))));
        byte[] bytes = number.toByteArray();
        int end = bytes.length - 2;
        if (end < 1 || checksum(bytes, end) != ((bytes[end] & 0xFF) << 8 | bytes[end + 1] & 0xFF)) throw new IllegalArgumentException("The checksum is wrong");

        ByteBuffer in = ByteBuffer.wrap(bytes, 0, end);
        JsonObject json = new JsonObject(), modules = new JsonObject();
        json.addProperty("version", in.get());
        json.add("modules", modules);
        for (int next = 0; in.hasRemaining(); next++) {
            int start = number(in);
            next += start >>> 1;
            if (next >= LINES.size()) break;  // from a newer version, and so is everything after it
            Line line = LINES.get(next);
            JsonElement value = value(line, (start & 1) == 1, in);
            if (value != null) put(modules, line, value);
        }
        return json;
    }

    private static void put(JsonObject modules, Line line, JsonElement value) {
        JsonObject at = child(modules, line.module);
        if (line.setting.isEmpty()) at.add(line.kind, value);
        else child(at, "settings").add(line.setting, value);
    }

    private static JsonObject child(JsonObject json, String name) {
        if (!json.has(name)) json.add(name, new JsonObject());
        return json.getAsJsonObject(name);
    }

    /** Null for a choice that only a newer version has. */
    private static JsonElement value(Line line, boolean bit, ByteBuffer in) {
        return switch (line.kind) {
            case "on", "toggle" -> new JsonPrimitive(bit);
            case "slider" -> new JsonPrimitive(bit ? signed(in) : signed(in) / 100.0);
            case "key" -> new JsonPrimitive(signed(in));
            case "colour" -> {
                JsonPrimitive hex = new JsonPrimitive(String.format("#%08x", in.getInt()));
                if (!bit) yield hex;
                JsonObject chroma = new JsonObject();
                chroma.add("colour", hex);
                chroma.addProperty("chroma", true);
                yield chroma;
            }
            case "choice" -> {
                int choice = number(in);
                yield choice < line.choices.size() ? new JsonPrimitive(line.choices.get(choice)) : null;
            }
            case "picks" -> {
                JsonArray picks = new JsonArray();
                for (int left = number(in); left > 0; left--) {
                    int choice = number(in);
                    if (choice < line.choices.size()) picks.add(new JsonPrimitive(line.choices.get(choice)));
                }
                yield picks;
            }
            case "place" -> {
                JsonObject place = new JsonObject();
                byte at = in.get();
                place.addProperty("column", at / 3);
                place.addProperty("row", at % 3);
                place.addProperty("x", signed(in) / 4f);
                place.addProperty("y", signed(in) / 4f);
                place.addProperty("scale", bit ? number(in) / 100f : 1);
                yield place;
            }
            default -> throw new IllegalStateException("share-codes.txt has a " + line.kind);
        };
    }

    private static int number(ByteBuffer in) {
        int value = bits(in);
        if (value < 0) throw new IllegalArgumentException("A number is too large");
        return value;
    }

    private static int bits(ByteBuffer in) {
        int value = 0;
        for (int shift = 0; shift < 35; shift += 7) {
            byte next = in.get();
            value |= (next & 0x7F) << shift;
            if (next >= 0) return value;
        }
        throw new IllegalArgumentException("A number is too long");
    }

    private static int signed(ByteBuffer in) {
        int value = bits(in);
        return value >>> 1 ^ -(value & 1);
    }
}
