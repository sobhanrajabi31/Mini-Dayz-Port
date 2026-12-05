package com.minidayz.port;

import android.content.res.AssetFileDescriptor;
import android.content.res.AssetManager;
import android.media.AudioAttributes;
import android.media.MediaMetadataRetriever;
import android.media.MediaPlayer;
import android.media.SoundPool;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Plays media/&lt;name&gt;.ogg: short effects through SoundPool, long loops and music through MediaPlayer. */
final class AndroidAudio implements AudioOut {
    private static final long LONG_FILE = 120 * 1024;                 // files bigger than this are streamed
    private final AssetManager assets;
    private final SoundPool pool;
    private final Map<String, Integer> soundIds = new HashMap<String, Integer>();
    private final Map<Integer, Boolean> loaded = new HashMap<Integer, Boolean>();
    private final Map<String, Long> durations = new HashMap<String, Long>();
    private final Map<String, Boolean> missing = new HashMap<String, Boolean>();
    private final Map<Long, H> handles = new HashMap<Long, H>();
    private final List<H> waitingForLoad = new ArrayList<H>();
    private long nextHandle = 1; private double master = 1; private boolean silent, suspended;

    private static final class H {
        long id; String name; boolean loop, paused, started; double gain = 1, rate = 1; long startMs, durMs, pausedAt;
        int soundId, stream; MediaPlayer mp; boolean mpReady; boolean stopped;
    }

    AndroidAudio(AssetManager am) {
        assets = am;
        AudioAttributes aa = new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build();
        pool = new SoundPool.Builder().setMaxStreams(24).setAudioAttributes(aa).build();
        pool.setOnLoadCompleteListener(new SoundPool.OnLoadCompleteListener() {
            @Override public void onLoadComplete(SoundPool sp, int sampleId, int status) {
                synchronized (AndroidAudio.this) {
                    loaded.put(sampleId, status == 0);
                    for (int k = waitingForLoad.size() - 1; k >= 0; k--) { H h = waitingForLoad.get(k); if (h.soundId == sampleId) { waitingForLoad.remove(k); if (status == 0 && !h.stopped) startPool(h); } }
                }
            }
        });
    }

    private long duration(String name) {
        Long d = durations.get(name); if (d != null) return d;
        long ms = 1000;
        try { AssetFileDescriptor fd = assets.openFd("media/" + name + ".ogg"); MediaMetadataRetriever r = new MediaMetadataRetriever(); r.setDataSource(fd.getFileDescriptor(), fd.getStartOffset(), fd.getLength());
            String v = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION); if (v != null) ms = Long.parseLong(v); r.release(); fd.close(); } catch (Exception ex) { }
        durations.put(name, ms); return ms;
    }
    private float vol(H h) { return (float) Math.max(0, Math.min(1, h.gain * master * (silent || suspended ? 0 : 1))); }

    @Override public synchronized long play(String name, boolean loop, double gain) {
        if (missing.containsKey(name)) return 0;
        long size;
        try { AssetFileDescriptor fd = assets.openFd("media/" + name + ".ogg"); size = fd.getLength(); if (size < LONG_FILE && !soundIds.containsKey(name)) { soundIds.put(name, pool.load(fd, 1)); } fd.close(); }
        catch (Exception ex) { missing.put(name, true); return 0; }
        H h = new H(); h.id = nextHandle++; h.name = name; h.loop = loop; h.gain = gain; h.durMs = duration(name); h.startMs = System.currentTimeMillis();
        handles.put(h.id, h);
        if (size >= LONG_FILE) startPlayer(h);
        else { h.soundId = soundIds.get(name); Boolean ok = loaded.get(h.soundId); if (ok == null) waitingForLoad.add(h); else if (ok) startPool(h); }
        return h.id;
    }
    private void startPool(H h) { h.stream = pool.play(h.soundId, vol(h), vol(h), 1, h.loop ? -1 : 0, (float) h.rate); h.started = true; h.startMs = System.currentTimeMillis(); }
    private void startPlayer(final H h) {
        try {
            AssetFileDescriptor fd = assets.openFd("media/" + h.name + ".ogg");
            MediaPlayer mp = new MediaPlayer(); mp.setDataSource(fd.getFileDescriptor(), fd.getStartOffset(), fd.getLength()); fd.close();
            mp.setLooping(h.loop); mp.setVolume(vol(h), vol(h));
            mp.setOnPreparedListener(new MediaPlayer.OnPreparedListener() { @Override public void onPrepared(MediaPlayer p) { synchronized (AndroidAudio.this) { h.mpReady = true; if (!h.stopped && !h.paused) { p.start(); h.started = true; h.startMs = System.currentTimeMillis(); } } } });
            mp.setOnErrorListener(new MediaPlayer.OnErrorListener() { @Override public boolean onError(MediaPlayer p, int w, int x) { synchronized (AndroidAudio.this) { h.stopped = true; } return true; } });
            h.mp = mp; mp.prepareAsync();
        } catch (Exception ex) { h.stopped = true; }
    }

    @Override public synchronized void setGain(long handle, double gain) {
        H h = handles.get(handle); if (h == null) return; h.gain = gain;
        if (h.mp != null) { try { h.mp.setVolume(vol(h), vol(h)); } catch (Exception ex) { } } else if (h.started) pool.setVolume(h.stream, vol(h), vol(h));
    }
    @Override public synchronized void stop(long handle) { H h = handles.remove(handle); if (h != null) release(h); }
    private void release(H h) {
        h.stopped = true;
        if (h.mp != null) { try { h.mp.stop(); } catch (Exception ex) { } try { h.mp.release(); } catch (Exception ex) { } h.mp = null; }
        else if (h.started) pool.stop(h.stream);
    }
    @Override public synchronized void setRate(long handle, double rate) {
        H h = handles.get(handle); if (h == null) return; h.rate = Math.max(0.5, Math.min(2, rate));
        if (h.mp == null && h.started) pool.setRate(h.stream, (float) h.rate);
    }
    @Override public synchronized void pause(long handle, boolean paused) {
        H h = handles.get(handle); if (h == null || h.paused == paused) return; h.paused = paused;
        if (h.mp != null) { try { if (paused) h.mp.pause(); else if (h.mpReady) h.mp.start(); } catch (Exception ex) { } }
        else if (h.started) { if (paused) { pool.pause(h.stream); h.pausedAt = System.currentTimeMillis(); } else { pool.resume(h.stream); h.startMs += System.currentTimeMillis() - h.pausedAt; } }
    }
    @Override public synchronized boolean isPlaying(long handle) {
        H h = handles.get(handle); if (h == null || h.stopped) { if (h != null) handles.remove(handle); return false; }
        if (h.loop || h.paused) return true;
        if (!h.started) return true;                                                           // still loading
        boolean ended = h.mp != null ? (h.mpReady && !safePlaying(h.mp)) : System.currentTimeMillis() - h.startMs > h.durMs / Math.max(0.5, h.rate) + 30;
        if (ended) { handles.remove(handle); release(h); return false; }
        return true;
    }
    private static boolean safePlaying(MediaPlayer m) { try { return m.isPlaying(); } catch (Exception ex) { return false; } }
    @Override public synchronized void setMaster(double g) { master = g; refreshAll(); }
    @Override public synchronized void setSilent(boolean s) { silent = s; refreshAll(); }
    private void refreshAll() { for (H h : handles.values()) { if (h.mp != null) { try { h.mp.setVolume(vol(h), vol(h)); } catch (Exception ex) { } } else if (h.started) pool.setVolume(h.stream, vol(h), vol(h)); } }
    @Override public synchronized void stopAll() { for (H h : handles.values()) release(h); handles.clear(); waitingForLoad.clear(); }

    /** Called when the app goes to the background / returns. */
    synchronized void suspend(boolean on) {
        suspended = on; refreshAll();
        for (H h : handles.values()) { if (h.mp != null) { try { if (on) h.mp.pause(); else if (!h.paused && h.mpReady) h.mp.start(); } catch (Exception ex) { } } }
    }
    synchronized void release() { stopAll(); pool.release(); }
}
