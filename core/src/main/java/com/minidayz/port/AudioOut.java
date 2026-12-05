package com.minidayz.port;

/** Sound output of the Audio plugin (implemented by the platform). Gains are linear (1 = full volume), pan is [-1 (left) .. +1 (right)]. */
public interface AudioOut {
    /** Starts a sound from media/&lt;name&gt;.ogg; returns a handle (&gt; 0) or 0 when the sound does not exist. */
    long play(String name, boolean loop, double gain, double pan);
    long play(String name, boolean loop, double gain);
    void setGain(long handle, double gain);
    void setGainPan(long handle, double gain, double pan);
    void stop(long handle);
    void setRate(long handle, double rate);
    void pause(long handle, boolean paused);
    boolean isPlaying(long handle);
    void setMaster(double gain);
    void setSilent(boolean silent);
    void stopAll();
}
