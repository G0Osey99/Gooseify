package dev.gooseify.client.module.pvp;

import dev.gooseify.client.Gooseify;
import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.module.Category;
import dev.gooseify.client.module.Module;
import dev.gooseify.client.setting.Toggle;
import dev.gooseify.client.ui.Notices;
import net.minecraft.text.ClickEvent;
import net.minecraft.text.Formatting;
import net.minecraft.text.HoverEvent;
import net.minecraft.text.LiteralText;
import net.minecraft.text.Text;

import javax.imageio.ImageIO;
import java.awt.image.RenderedImage;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** Copy, open or delete a screenshot from the chat line that says it was saved. */
public final class Screenshots extends Module {
    private enum Job { COPY, DELETE }

    /** A word in the chat line. Minecraft opens files by itself, the rest is ours. */
    private static final class Click extends ClickEvent {
        final Job job;

        Click(Job job, File file) {
            super(ClickEvent.Action.OPEN_FILE, file.getPath());
            this.job = job;
        }
    }

    private static final long CONFIRM = 4000;
    /** The picture's path is given beside the command, so nothing in a folder's name can be taken for one. */
    private static final String PATH = "GOOSEIFY_PICTURE";
    private static final String WINDOWS_COPY = "$ErrorActionPreference = 'Stop'; Add-Type -AssemblyName System.Windows.Forms, System.Drawing; "
            + "$picture = [Drawing.Image]::FromFile($env:" + PATH + "); [Windows.Forms.Clipboard]::SetImage($picture); $picture.Dispose()";
    private static final String MAC_COPY = "set the clipboard to (read (POSIX file (system attribute \"" + PATH + "\")) as \u00abclass PNGf\u00bb)";

    private final Toggle copy = toggle("copy", "Copy every screenshot", false).about("Ready to paste somewhere else");

    /** One at a time and in order, so a picture is on disk before anything else happens to it. */
    private final ExecutorService work = Executors.newSingleThreadExecutor(task -> new Thread(task, "Gooseify screenshots"));
    private File saved, asked;
    private long askedAt;

    public Screenshots() {
        super("screenshots", "Screenshots", "Copy, open or delete one from chat", Icons.CAMERA, Category.UTILITY, true);
        keywords("screenshot picture image f2 clipboard paste folder capture");
    }

    /** Writes the file on another thread. The game used to stand still for it. False if Minecraft should do it. */
    public boolean save(RenderedImage picture, File file) throws IOException {
        saved = null;
        if (!active()) return false;
        File target = file.getAbsoluteFile();
        Files.createFile(target.toPath());  // the next one looks for a free name
        saved = target;
        boolean copies = copy.on();
        work.execute(() -> {
            try {
                if (!ImageIO.write(picture, "png", target)) throw new IOException("no PNG writer");
                if (copies) copy(target);
            } catch (IOException e) {
                Gooseify.LOG.warn("Couldn't save {}", target, e);
                Notices.show(Notices.Kind.BAD, "The screenshot wasn't saved", "Is the disk full?");
            }
        });
        return true;
    }

    /** The chat line about the picture just saved. Minecraft's own has the file's name, which leaves no room for the rest. */
    public Text line(Text line) {
        File file = saved;
        saved = null;
        if (file == null) return line;
        Text ours = new LiteralText("Screenshot saved");
        add(ours, "Open", new ClickEvent(ClickEvent.Action.OPEN_FILE, file.getPath()), file.getName(), Formatting.AQUA);
        add(ours, "Copy", new Click(Job.COPY, file), "Copy the picture, to paste somewhere else", Formatting.AQUA);
        add(ours, "Folder", new ClickEvent(ClickEvent.Action.OPEN_FILE, file.getParent()), "Open the screenshots folder", Formatting.AQUA);
        add(ours, "Delete", new Click(Job.DELETE, file), "Click twice to delete the picture", Formatting.RED);
        return ours;
    }

    private static void add(Text line, String word, ClickEvent click, String hint, Formatting colour) {
        Text part = new LiteralText(word);
        part.getStyle().setColor(colour).setClickEvent(click).setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, new LiteralText(hint)));
        line.append("  ").append(part);
    }

    /** True if this was one of our words. */
    public boolean clicked(ClickEvent event) {
        if (!(event instanceof Click click)) return false;
        File file = new File(click.getValue());
        switch (click.job) {
            case COPY -> work.execute(() -> copy(file));
            case DELETE -> {
                long now = System.currentTimeMillis();
                if (!file.equals(asked) || now - askedAt > CONFIRM) {
                    asked = file;
                    askedAt = now;
                    Notices.show(Notices.Kind.CAUTION, "Click Delete again to delete it", file.getName());
                } else {
                    asked = null;
                    work.execute(() -> delete(file));
                }
            }
        }
        return true;
    }

    private static void delete(File file) {
        try {
            Files.deleteIfExists(file.toPath());
            Notices.show(Notices.Kind.INFO, "Screenshot deleted", file.getName());
        } catch (IOException e) {
            Gooseify.LOG.warn("Couldn't delete {}", file, e);
            Notices.show(Notices.Kind.BAD, "The screenshot wasn't deleted", "Another program may be using it");
        }
    }

    /** The system does this: the game runs without Java's own window toolkit, which has the only clipboard for pictures. */
    private static void copy(File file) {
        if (!file.exists()) {
            Notices.show(Notices.Kind.CAUTION, "That screenshot is gone", file.getName());
            return;
        }
        boolean mac = System.getProperty("os.name").toLowerCase(Locale.ROOT).contains("mac");
        ProcessBuilder copier = mac
                ? new ProcessBuilder("/usr/bin/osascript", "-e", MAC_COPY)
                : new ProcessBuilder(System.getenv("SystemRoot") + "\\System32\\WindowsPowerShell\\v1.0\\powershell.exe",
                "-NoProfile", "-NonInteractive", "-STA", "-Command", WINDOWS_COPY);
        copier.environment().put(PATH, file.getPath());
        copier.redirectErrorStream(true);
        try {
            Process process = copier.start();
            process.getOutputStream().close();
            String said = new String(process.getInputStream().readAllBytes()).strip();
            if (process.waitFor() != 0) throw new IOException(said);
            Notices.show(Notices.Kind.GOOD, "Screenshot copied", file.getName());
        } catch (IOException e) {
            Gooseify.LOG.warn("Couldn't copy {}", file, e);
            Notices.show(Notices.Kind.BAD, "The screenshot wasn't copied", "Open it and copy it from there");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** The game is closing. A picture taken just before still gets written. */
    public void finish() {
        work.shutdown();
        try {
            work.awaitTermination(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
