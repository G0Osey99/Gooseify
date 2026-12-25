package dev.gooseify.client.replay;

/** A screen that a replay is watched on. */
public interface Viewer {
    /** Before every frame: moves the camera by the keys that are held. */
    void steer(float seconds);

    /** Over the window while a clip is made, in the window's own size. */
    void filming(Filming filming);
}
