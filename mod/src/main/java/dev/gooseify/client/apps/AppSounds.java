package dev.gooseify.client.apps;

import org.apache.logging.log4j.LogManager;

import java.io.IOException;
import java.util.List;

/** The apps on this computer that make sound, each by itself. Every call can take a moment, the first half a second, so none is for the game's thread. */
public interface AppSounds extends AutoCloseable {
    /**
     * @param id   stays the same for an app from one day to the next: its exe's file name in lower case, without .exe
     * @param name for people: "Discord", "Spotify", "Google Chrome"
     */
    record App(String id, String name, int pid) {
    }

    interface Listener {
        /**
         * 48 kHz, 16 bit, left and right after each other. One thread calls all listeners, 0.1 to 0.2 s after the sound was played; the array is reused.
         * Each call goes on exactly where the last one ended, unless nothing came for a while. Sound is lost if they take more than about 3 s.
         *
         * @param nanos System.nanoTime() when the first frame was played
         */
        void heard(long nanos, short[] samples, int frames);
    }

    interface Capture extends AutoCloseable {
        /** It has ended or can't be captured any more. Still to be closed. */
        boolean gone();

        /** What was heard until now still comes before this returns, and nothing after. So don't hold a lock here that the listener needs. */
        @Override
        void close();
    }

    /** Every app that plays something now, except this process, and those that can't be told apart from it or from another app that they started. */
    List<App> playing();

    /** Throws with a reason for people if it can't. */
    Capture capture(App app, Listener listener) throws IOException;

    /** The player's own microphone, the one Windows uses for calls. */
    Capture microphone(Listener listener) throws IOException;

    /** Ends every capture as well. */
    @Override
    void close();

    /** Null where it doesn't work: not Windows, or too old a Windows. Never throws. */
    static AppSounds open() {
        if (!System.getProperty("os.name").startsWith("Windows")) return null;
        try {
            return new WindowsSounds();
        } catch (Throwable e) {
            LogManager.getLogger("Gooseify").warn("Can't record the sound of other apps on this computer", e);
            return null;
        }
    }
}
