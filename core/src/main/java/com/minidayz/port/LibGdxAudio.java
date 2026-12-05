package com.minidayz.port;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.audio.Music;
import com.badlogic.gdx.audio.Sound;
import com.badlogic.gdx.files.FileHandle;
import java.util.HashMap;
import java.util.Map;

/** Fallback LibGDX AudioOut implementation (used on platforms without AndroidAudio). */
public final class LibGdxAudio implements AudioOut {
    private static final long LONG_FILE = 120 * 1024;
    private final Map<String, Sound> sounds = new HashMap<String, Sound>();
    private final Map<String, Boolean> missing = new HashMap<String, Boolean>();
    private final Map<Long, Handle> handles = new HashMap<Long, Handle>();
    private long nextHandle = 1;
    private double master = 1.0;
    private boolean silent;

    private static final class Handle {
        long id;
        boolean loop, paused, stopped;
        double gain = 1.0, pan = 0.0, rate = 1.0;
        long startMs;
        Sound sound;
        long soundStreamId = -1;
        Music music;
    }

    private float vol(Handle h) {
        return (float) Math.max(0.0, Math.min(1.0, h.gain * master * (silent ? 0.0 : 1.0)));
    }

    private float pan(Handle h) {
        return (float) Math.max(-1.0, Math.min(1.0, h.pan));
    }

    @Override public synchronized long play(String name, boolean loop, double gain) {
        return play(name, loop, gain, 0.0);
    }

    @Override public synchronized long play(String name, boolean loop, double gain, double panVal) {
        if (missing.containsKey(name)) return 0;
        FileHandle fh = Gdx.files.internal("media/" + name + ".ogg");
        if (!fh.exists()) { missing.put(name, true); return 0; }
        Handle h = new Handle();
        h.id = nextHandle++;
        h.loop = loop;
        h.gain = gain;
        h.pan = panVal;
        h.startMs = System.currentTimeMillis();
        try {
            if (fh.length() >= LONG_FILE) {
                Music m = Gdx.audio.newMusic(fh);
                m.setLooping(loop);
                m.setPan(pan(h), vol(h));
                m.play();
                h.music = m;
            } else {
                Sound s = sounds.get(name);
                if (s == null) {
                    s = Gdx.audio.newSound(fh);
                    sounds.put(name, s);
                }
                h.sound = s;
                h.soundStreamId = loop ? s.loop(vol(h), 1f, pan(h)) : s.play(vol(h), 1f, pan(h));
            }
            handles.put(h.id, h);
            return h.id;
        } catch (Exception ex) {
            missing.put(name, true);
            return 0;
        }
    }

    @Override public synchronized void setGain(long handle, double gain) {
        Handle h = handles.get(handle);
        if (h == null) return;
        h.gain = gain;
        if (h.music != null) h.music.setPan(pan(h), vol(h));
        else if (h.sound != null && h.soundStreamId >= 0) h.sound.setPan(h.soundStreamId, pan(h), vol(h));
    }

    @Override public synchronized void setGainPan(long handle, double gain, double panVal) {
        Handle h = handles.get(handle);
        if (h == null) return;
        h.gain = gain;
        h.pan = panVal;
        if (h.music != null) h.music.setPan(pan(h), vol(h));
        else if (h.sound != null && h.soundStreamId >= 0) h.sound.setPan(h.soundStreamId, pan(h), vol(h));
    }

    @Override public synchronized void stop(long handle) {
        Handle h = handles.remove(handle);
        if (h != null) releaseHandle(h);
    }

    private void releaseHandle(Handle h) {
        h.stopped = true;
        if (h.music != null) {
            try { h.music.stop(); h.music.dispose(); } catch (Exception ignored) { }
            h.music = null;
        } else if (h.sound != null && h.soundStreamId >= 0) {
            h.sound.stop(h.soundStreamId);
        }
    }

    @Override public synchronized void setRate(long handle, double rate) {
        Handle h = handles.get(handle);
        if (h == null) return;
        h.rate = Math.max(0.5, Math.min(2.0, rate));
        if (h.sound != null && h.soundStreamId >= 0) h.sound.setPitch(h.soundStreamId, (float) h.rate);
    }

    @Override public synchronized void pause(long handle, boolean paused) {
        Handle h = handles.get(handle);
        if (h == null || h.paused == paused) return;
        h.paused = paused;
        if (h.music != null) { if (paused) h.music.pause(); else h.music.play(); }
        else if (h.sound != null && h.soundStreamId >= 0) {
            if (paused) h.sound.pause(h.soundStreamId); else h.sound.resume(h.soundStreamId);
        }
    }

    @Override public synchronized boolean isPlaying(long handle) {
        Handle h = handles.get(handle);
        if (h == null || h.stopped) { if (h != null) handles.remove(handle); return false; }
        if (h.loop || h.paused) return true;
        if (h.music != null) {
            if (!h.music.isPlaying()) { handles.remove(handle); releaseHandle(h); return false; }
            return true;
        }
        if (System.currentTimeMillis() - h.startMs > 1500) {
            handles.remove(handle);
            return false;
        }
        return true;
    }

    @Override public synchronized void setMaster(double gain) { master = gain; refreshAll(); }
    @Override public synchronized void setSilent(boolean s) { silent = s; refreshAll(); }

    private void refreshAll() {
        for (Handle h : handles.values()) {
            if (h.music != null) h.music.setPan(pan(h), vol(h));
            else if (h.sound != null && h.soundStreamId >= 0) h.sound.setPan(h.soundStreamId, pan(h), vol(h));
        }
    }

    @Override public synchronized void stopAll() {
        for (Handle h : handles.values()) releaseHandle(h);
        handles.clear();
    }

    public synchronized void dispose() {
        stopAll();
        for (Sound s : sounds.values()) { try { s.dispose(); } catch (Exception ignored) { } }
        sounds.clear();
    }
}
