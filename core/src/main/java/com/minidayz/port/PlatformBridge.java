package com.minidayz.port;

import com.badlogic.gdx.graphics.Pixmap;

/** Platform services supplied by Android (or Desktop) to the LibGDX MiniDayZ core. */
public interface PlatformBridge {
    /** Display density (device pixels per layout unit; 1 layout unit = 1 dp). */
    float density();

    /** Local key-value persistence (SharedPreferences on Android). Offline only. */
    Lib.Persist persist();

    /** Binary state save/load slots (files in app private storage). */
    Engine.StateStore stateStore();

    /** Optional platform audio backend; if null, MiniDayZGame falls back to LibGdxAudio. */
    AudioOut audioOut();

    /** Suspends or resumes platform audio when the app goes to background/foreground. */
    void suspendAudio(boolean paused);

    /** Releases platform audio resources on shutdown. */
    void releaseAudio();

    /** Closes the app when Browser: Close is invoked. */
    void exitApp();

    /** Measures single-line text width in layout pixels. */
    double measureText(String text, String face, double sizePx, boolean bold, boolean italic);

    /**
     * Rasterizes a single line of white text into an RGBA8888 Pixmap (caller disposes it).
     * outMetrics[0] = baseline Y offset from top of pixmap (in layout units).
     * outMetrics[1] = raster scale factor used (pixels per layout unit).
     * outMetrics[2] = horizontal left padding (in layout units).
     */
    Pixmap rasterizeText(String text, String face, double sizePx, boolean bold, boolean italic, float[] outMetrics);
}
