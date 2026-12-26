package dev.gooseify.client.replay;

import dev.gooseify.client.Gooseify;
import dev.gooseify.client.mixin.replay.MinecraftAccessor;
import dev.gooseify.client.video.Mp4Writer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.pipeline.RenderTarget;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.client.render.vertex.BufferBuilder;
import net.minecraft.client.render.vertex.DefaultVertexFormat;
import net.minecraft.client.render.vertex.Tesselator;
import net.minecraft.client.sound.instance.SoundInstance;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

import java.io.IOException;
import java.nio.IntBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * Makes a video of part of a replay. Each frame is drawn into a picture of its own size, whatever the window's is, and
 * takes as long as it takes: the replay's clock only goes on by one frame of the video.
 */
public final class Filming {
    public enum Shape {
        WIDE(1920, 1080),
        /** For a phone. */
        TALL(1080, 1920);

        public final int width, height;

        Shape(int width, int height) {
            this.width = width;
            this.height = height;
        }
    }

    /** Which part, how many times its real speed, and how it's seen. */
    public record Plan(int from, int to, double speed, Shape shape) {
        public int frames() {
            return Math.max(1, (int) (length() * RATE / 1000L));
        }

        /** Of the video, in milliseconds. */
        public int length() {
            return (int) ((to - from) / speed);
        }
    }

    /** Hears how it went. */
    public interface Ending {
        /** The clip is null if there's none. */
        void filmed(Filming filming, Path clip);
    }

    private static final class Frame {
        final int[] picture;
        final short[] sound = new short[Mp4Writer.SAMPLE_RATE / RATE * 2 + 2];
        /** How long the sound is. There are two numbers for each, left and right. */
        int samples;

        Frame(int pixels) {
            picture = new int[pixels];
        }
    }

    /** Frames a second. */
    public static final int RATE = 60;
    /** The world has to be drawn for this long first, or parts of it would still be missing. */
    private static final long SETTLE = 1_200_000_000L;
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("yyyy-MM-dd HH.mm.ss");
    private static final Frame LAST = new Frame(0);

    private static Filming now;

    public final Plan plan;
    /** Not static: the game's clock asks whether there's a clip before there's a game. */
    private final Minecraft mc = Minecraft.getInstance();
    private final Playback replay;
    private final Ending ending;
    private final Path file;
    private final Mp4Writer video;
    private final Mixer mixer = new Mixer(Mp4Writer.SAMPLE_RATE);
    private final RenderTarget picture;
    private final IntBuffer pixels;
    /** Pictures go round: filled by the game's thread, emptied by the one that makes the video. */
    private final BlockingQueue<Frame> empty = new ArrayBlockingQueue<>(4), full = new ArrayBlockingQueue<>(5);
    private final Thread work = new Thread(this::write, "Gooseify clip");
    private final long clock = Minecraft.getTime();
    private long started;
    private volatile IOException failed;
    private RenderTarget window;
    private int windowWidth, windowHeight, taken;
    private boolean cancelled, ended;

    private Filming(Playback replay, Plan plan, Ending ending) throws IOException {
        this.replay = replay;
        this.plan = plan;
        this.ending = ending;
        Files.createDirectories(folder());
        file = folder().resolve(replay.replay.info().title().replaceAll("[^\\p{L}\\p{N} ._-]", "_") + " " + WHEN.format(LocalDateTime.now()) + ".mp4");
        tidy();
        video = new Mp4Writer(file, plan.shape.width, plan.shape.height, RATE);
        try {
            for (int i = 0; i < 4; i++) empty.add(new Frame(plan.shape.width * plan.shape.height));
            pixels = BufferUtils.createIntBuffer(plan.shape.width * plan.shape.height);
            picture = new RenderTarget(plan.shape.width, plan.shape.height, true);
        } catch (RuntimeException | OutOfMemoryError e) {
            video.cancel();
            throw new IOException(e);
        }
        picture.setClearColor(0, 0, 0, 0);
        work.setDaemon(true);
    }

    /** Takes away what's left of clips that were being made when the game was killed. */
    private static void tidy() throws IOException {
        long old = System.currentTimeMillis() - TimeUnit.HOURS.toMillis(1);
        try (Stream<Path> files = Files.list(folder())) {
            for (Path left : files.filter(f -> f.getFileName().toString().matches(".+\\.mp4\\.part2?")).toList()) {
                if (Files.getLastModifiedTime(left).toMillis() < old) Files.deleteIfExists(left);
            }
        }
    }

    public static Path folder() {
        return Minecraft.getInstance().gameDir.toPath().resolve("clips");
    }

    /** Whether other apps' sound is in a clip that's so fast. */
    public static boolean hearsApps(double speed) {
        return Tapes.hears(speed);
    }

    public static boolean on() {
        return now != null;
    }

    public static Filming now() {
        return now;
    }

    /** From a replay that's open. */
    public static void start(Plan plan, Ending ending) throws IOException {
        Playback replay = Playback.now();
        Filming made = new Filming(replay, plan, ending);
        made.mc.getSoundManager().stop();
        replay.playing = false;
        replay.covered = 0;
        try {
            replay.to(plan.from);
            made.work.start();
        } catch (OutOfMemoryError e) {
            made.video.cancel();
            made.picture.destroyBuffers();
            throw new IOException(e);
        }
        made.started = System.nanoTime();
        now = made;
        made.reshaped();
    }

    /** What to tell the player about a clip that wasn't made. */
    public static String why(Throwable problem) {
        for (Throwable cause = problem; cause != null; cause = cause.getCause()) {
            if (cause instanceof OutOfMemoryError) return "There isn't enough memory for it";
        }
        return "Is there room on this computer?";
    }

    /** Stops it, with no video. */
    public static void cancel() {
        if (now != null) now.cancelled = true;
    }

    /** The game is closing. */
    public static void close() {
        if (now == null) return;
        Thread work = now.work;
        now.cancelled = true;
        now.end();
        try {
            // It takes away the part of the video there was.
            work.join(2000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    // --- A frame ---

    /** At the start of one: where the replay has to be for it. The game draws into the picture from here on. */
    double before() {
        window = mc.getRenderTarget();
        windowWidth = mc.width;
        windowHeight = mc.height;
        ((MinecraftAccessor) mc).gooseify$renderTarget(picture);
        mc.width = plan.shape.width;
        mc.height = plan.shape.height;
        return plan.from + taken * 1000.0 * plan.speed / RATE;
    }

    /** Once it's drawn, and before anything that isn't part of it. */
    public static void frame() {
        if (now != null && now.window != null) now.after();
    }

    private void after() {
        boolean stopping = cancelled || failed != null, settled = System.nanoTime() - started > SETTLE;
        if (settled && !stopping && taken < plan.frames()) take();
        back();
        show();
        if (stopping) end();
        else if (taken == plan.frames()) {
            // It may still be busy with the last few.
            if (!ended) ended = full.offer(LAST);
            if (ended && !work.isAlive()) end();
        }
        if (now != null && mc.screen instanceof Viewer viewer) viewer.filming(this);
    }

    /** Another shape sees other parts of the world, and the game only looks for those again once the camera has moved. */
    private void reshaped() {
        mc.worldRenderer.onViewChanged();
    }

    /** The window's own picture and size again. */
    private void back() {
        ((MinecraftAccessor) mc).gooseify$renderTarget(window);
        mc.width = windowWidth;
        mc.height = windowHeight;
        window.bindWrite(true);
        window = null;
    }

    private void take() {
        Frame frame;
        try {
            do {
                frame = empty.poll(100, TimeUnit.MILLISECONDS);
                if (frame == null && !work.isAlive()) return;
            } while (frame == null);
        } catch (InterruptedException e) {
            cancelled = true;
            return;
        }
        int wide = plan.shape.width, tall = plan.shape.height;
        pixels.clear();
        GL11.glReadPixels(0, 0, wide, tall, GL12.GL_BGRA, GL12.GL_UNSIGNED_INT_8_8_8_8_REV, pixels);
        for (int y = 0; y < tall; y++) pixels.get((tall - 1 - y) * wide, frame.picture, y * wide, wide);
        taken++;
        frame.samples = (int) (taken * (long) Mp4Writer.SAMPLE_RATE / RATE - (taken - 1) * (long) Mp4Writer.SAMPLE_RATE / RATE);
        mixer.mix(frame.sound, frame.samples, replay.lens, replay.tapes, (plan.from + (taken - 1) * 1000.0 * plan.speed / RATE) * Mp4Writer.SAMPLE_RATE / 1000, plan.speed);
        full.add(frame);
    }

    /** The picture in the window, as large as it fits. */
    private void show() {
        float scale = Math.min(mc.width / (float) plan.shape.width, mc.height / (float) plan.shape.height);
        double w = plan.shape.width * scale, h = plan.shape.height * scale, x = (mc.width - w) / 2, y = (mc.height - h) / 2;
        GlStateManager.clearColor(0, 0, 0, 1);
        GlStateManager.clear(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT);
        GlStateManager.matrixMode(GL11.GL_PROJECTION);
        GlStateManager.loadIdentity();
        GlStateManager.ortho(0, mc.width, mc.height, 0, 1000, 3000);
        GlStateManager.matrixMode(GL11.GL_MODELVIEW);
        GlStateManager.loadIdentity();
        GlStateManager.translatef(0, 0, -2000);
        GlStateManager.enableTexture();
        GlStateManager.disableLighting();
        GlStateManager.disableAlphaTest();
        GlStateManager.disableBlend();
        GlStateManager.disableDepthTest();
        GlStateManager.color4f(1, 1, 1, 1);
        picture.bindRead();
        Tesselator tesselator = Tesselator.getInstance();
        BufferBuilder corners = tesselator.getBuffer();
        corners.begin(GL11.GL_QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        corners.vertex(x, y + h, 0).texture(0, 0).color(255, 255, 255, 255).nextVertex();
        corners.vertex(x + w, y + h, 0).texture(1, 0).color(255, 255, 255, 255).nextVertex();
        corners.vertex(x + w, y, 0).texture(1, 1).color(255, 255, 255, 255).nextVertex();
        corners.vertex(x, y, 0).texture(0, 1).color(255, 255, 255, 255).nextVertex();
        tesselator.end();
        picture.unbindRead();
        GlStateManager.enableDepthTest();
        GlStateManager.enableAlphaTest();
    }

    // --- The other thread ---

    private void write() {
        try {
            while (true) {
                Frame frame = full.take();
                if (frame == LAST) break;
                video.frame(frame.picture);
                video.sound(frame.sound, frame.samples * 2);
                empty.add(frame);
            }
            video.close();
        } catch (InterruptedException e) {
            video.cancel();
        } catch (Throwable e) {
            // Whatever it is, a clip that can't be made mustn't take the game with it.
            failed = e instanceof IOException io ? io : new IOException(e);
            video.cancel();
        }
    }

    private void end() {
        now = null;
        if (window != null) back();
        reshaped();
        boolean made = !cancelled && failed == null;
        if (!made) work.interrupt();
        if (failed != null && !cancelled) Gooseify.LOG.warn("Can't make a clip", failed);
        // One of these may still be bound, and nothing else is drawn until the next frame.
        RenderTarget bound = mc.getRenderTarget();
        picture.destroyBuffers();
        bound.bindWrite(true);
        ending.filmed(this, made ? file : null);
    }

    // --- What the rest asks ---

    /** From 0 to 1. */
    public float done() {
        return taken / (float) plan.frames();
    }

    public int taken() {
        return taken;
    }

    /** In seconds, or -1 while it's too soon to say. */
    public int left() {
        double spent = (System.nanoTime() - started - SETTLE) / 1e9;
        return spent < 2 || taken == 0 ? -1 : (int) Math.ceil(spent / taken * (plan.frames() - taken));
    }

    public boolean wasCancelled() {
        return cancelled;
    }

    /** Null if it went well. */
    public IOException problem() {
        return failed;
    }

    void sound(SoundInstance sound, int delay) {
        mixer.add(sound, delay);
    }

    void tick() {
        mixer.tick();
    }

    /** The game's own clock, going at the video's pace. */
    public static long clock() {
        return now.clock + now.replay.time() - now.plan.from;
    }
}
