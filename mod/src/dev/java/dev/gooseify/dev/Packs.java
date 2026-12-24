package dev.gooseify.dev;

import net.minecraft.client.Minecraft;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.List;

/** Resource packs with nothing but a name and a picture, to try the page that picks them. */
final class Packs {
    private static final List<Path> MADE = new java.util.ArrayList<>();

    private Packs() {
    }

    static void run(Minecraft mc, String[] a) {
        List<String> names = List.of(a).subList(2, a.length);
        try {
            switch (a[1]) {
                case "make" -> {
                    for (String name : names) make(mc.getResourcePacks().getDirectory().toPath().resolve(name), name);
                }
                // As if someone put a new version of it in the folder.
                case "update" -> {
                    for (String name : names) {
                        Path pack = mc.getResourcePacks().getDirectory().toPath().resolve(name);
                        Files.setLastModifiedTime(pack, FileTime.fromMillis(Files.getLastModifiedTime(pack).toMillis() + 60_000));
                    }
                }
                case "used" -> {
                    List<String> used = mc.options.resourcePacks.reversed();
                    if (!used.equals(names)) Harness.say("CHECK FAILED: the packs in use are " + used + ", not " + names);
                }
                default -> {
                    for (Path pack : MADE) {
                        for (String file : List.of("pack.mcmeta", "pack.png")) Files.delete(pack.resolve(file));
                        Files.delete(pack);
                    }
                    MADE.clear();
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void make(Path pack, String name) throws IOException {
        Files.createDirectories(pack);
        MADE.add(pack);
        int format = name.startsWith("New") ? 3 : 1;
        Files.writeString(pack.resolve("pack.mcmeta"), "{\"pack\":{\"pack_format\":" + format + ",\"description\":\"The pack called " + name + "\"}}");
        BufferedImage picture = new BufferedImage(64, 64, BufferedImage.TYPE_INT_RGB);
        int colour = Color.HSBtoRGB(name.hashCode() % 97 / 97f, 0.5f, 0.7f);
        for (int i = 0; i < 64 * 64; i++) picture.setRGB(i % 64, i / 64, colour);
        ImageIO.write(picture, "png", pack.resolve("pack.png").toFile());
    }
}
