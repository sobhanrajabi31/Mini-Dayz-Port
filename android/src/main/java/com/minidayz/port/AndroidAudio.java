package com.minidayz.port;

import android.annotation.TargetApi;
import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.content.res.AssetManager;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaMetadataRetriever;
import android.media.MediaPlayer;
import android.media.PlaybackParams;
import android.media.SoundPool;
import android.os.Build;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Plays media/&lt;name&gt;.ogg: short effects through SoundPool, long loops and music through MediaPlayer, with stereo panning. */
final class AndroidAudio implements AudioOut {
    private static final long LONG_FILE = 120 * 1024;                 // files bigger than this are streamed
    private final AssetManager assets;
    private final AudioManager audioManager;
    private final AudioAttributes audioAttrs;
    private final SoundPool pool;
    private final AudioManager.OnAudioFocusChangeListener focusListener;
    private Object focusRequestToken;
    private final Map<String, Integer> soundIds = new HashMap<String, Integer>();
    private final Map<Integer, Boolean> loaded = new HashMap<Integer, Boolean>();
    private final Map<String, Long> durations = new HashMap<String, Long>();
    private final Map<String, Boolean> missing = new HashMap<String, Boolean>();
    private final Map<Long, H> handles = new HashMap<Long, H>();
    private final List<H> waitingForLoad = new ArrayList<H>();
    private long nextHandle = 1; private double master = 1, focusScale = 1; private boolean silent, suspended, focusLost;

    private static final class H {
        long id; String name; boolean loop, paused, started, completed, stopped, mpReady;
        double gain = 1, pan = 0, rate = 1;
        long startMs, durMs, pausedAt;
        int soundId, stream;
        MediaPlayer mp;
    }

    AndroidAudio(Context ctx) {
        assets = ctx.getAssets();
        audioManager = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
        audioAttrs = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build();
        focusListener = new AudioManager.OnAudioFocusChangeListener() {
            @Override public void onAudioFocusChange(int change) {
                onFocusChanged(change);
            }
        };
        pool = new SoundPool.Builder().setMaxStreams(32).setAudioAttributes(audioAttrs).build();
        pool.setOnLoadCompleteListener(new SoundPool.OnLoadCompleteListener() {
            @Override public void onLoadComplete(SoundPool sp, int sampleId, int status) {
                synchronized (AndroidAudio.this) {
                    loaded.put(sampleId, status == 0);
                    for (int k = waitingForLoad.size() - 1; k >= 0; k--) {
                        H h = waitingForLoad.get(k);
                        if (h.soundId == sampleId) {
                            waitingForLoad.remove(k);
                            if (status == 0 && !h.stopped && !h.paused) startPool(h);
                        }
                    }
                }
            }
        });
        requestAudioFocus();
        preloadUiSounds("pad_open", "pad_page", "geardrop1", "geardrop2");
    }

    private synchronized void onFocusChanged(int change) {
        if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
            focusLost = true;
            focusScale = 0.0;
        } else if (change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) {
            focusLost = false;
            focusScale = 0.25;
        } else if (change == AudioManager.AUDIOFOCUS_GAIN) {
            focusLost = false;
            focusScale = 1.0;
        }
        refreshAll();
    }

    @SuppressWarnings("deprecation")
    private void requestAudioFocus() {
        if (audioManager == null) return;
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                focusRequestToken = Api26Focus.request(audioManager, audioAttrs, focusListener);
            } else {
                audioManager.requestAudioFocus(focusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN);
            }
        } catch (Exception ignored) { }
    }

    @SuppressWarnings("deprecation")
    private void abandonAudioFocus() {
        if (audioManager == null) return;
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                if (focusRequestToken != null) {
                    Api26Focus.abandon(audioManager, focusRequestToken);
                    focusRequestToken = null;
                }
            } else {
                audioManager.abandonAudioFocus(focusListener);
            }
        } catch (Exception ignored) { }
    }

    @TargetApi(26)
    private static final class Api26Focus {
        static Object request(AudioManager am, AudioAttributes aa, AudioManager.OnAudioFocusChangeListener l) {
            AudioFocusRequest req = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(aa)
                    .setOnAudioFocusChangeListener(l)
                    .build();
            am.requestAudioFocus(req);
            return req;
        }
        static void abandon(AudioManager am, Object token) {
            if (token instanceof AudioFocusRequest) am.abandonAudioFocusRequest((AudioFocusRequest) token);
        }
    }

    /** Warms frequently used short UI sounds into SoundPool at startup so the first tap has zero decode latency. */
    private void preloadUiSounds(String... names) {
        for (int k = 0; k < names.length; k++) {
            String name = names[k];
            if (soundIds.containsKey(name) || missing.containsKey(name)) continue;
            try {
                AssetFileDescriptor fd = assets.openFd("media/" + name + ".ogg");
                if (fd.getLength() < LONG_FILE) {
                    soundIds.put(name, pool.load(fd, 1));
                    duration(name);
                }
                fd.close();
            } catch (Exception ignored) { }
        }
    }

    private long duration(String name) {
        Long d = durations.get(name);
        if (d != null) return d;
        long ms = 1000;
        AssetFileDescriptor fd = null;
        MediaMetadataRetriever r = null;
        try {
            fd = assets.openFd("media/" + name + ".ogg");
            r = new MediaMetadataRetriever();
            r.setDataSource(fd.getFileDescriptor(), fd.getStartOffset(), fd.getLength());
            String v = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            if (v != null) ms = Long.parseLong(v);
        } catch (Exception ignored) {
        } finally {
            if (r != null) { try { r.release(); } catch (Exception ignored) { } }
            if (fd != null) { try { fd.close(); } catch (Exception ignored) { } }
        }
        durations.put(name, ms);
        return ms;
    }

    private float baseVol(H h) {
        return (float) Math.max(0.0, Math.min(1.0, h.gain * master * focusScale * (silent || suspended || focusLost ? 0.0 : 1.0)));
    }

    /** Equal-power-like stereo balance with 18% crossfeed for natural headphone & speaker listening. */
    private float leftVol(H h) {
        float base = baseVol(h);
        double p = Math.max(-1.0, Math.min(1.0, h.pan));
        if (p <= 0.0) return base;
        return base * (float) (0.18 + 0.82 * Math.cos(p * Math.PI * 0.5));
    }

    private float rightVol(H h) {
        float base = baseVol(h);
        double p = Math.max(-1.0, Math.min(1.0, h.pan));
        if (p >= 0.0) return base;
        return base * (float) (0.18 + 0.82 * Math.cos(-p * Math.PI * 0.5));
    }

    private void applyVolume(H h) {
        float lv = leftVol(h), rv = rightVol(h);
        if (h.mp != null) {
            try { h.mp.setVolume(lv, rv); } catch (Exception ignored) { }
        } else if (h.started && h.stream != 0) {
            pool.setVolume(h.stream, lv, rv);
        }
    }

    private void applyRate(H h) {
        if (h.mp != null) {
            if (h.mpReady && Build.VERSION.SDK_INT >= 23) {
                try {
                    PlaybackParams pp = h.mp.getPlaybackParams();
                    pp.setSpeed((float) h.rate);
                    h.mp.setPlaybackParams(pp);
                } catch (Exception ignored) { }
            }
        } else if (h.started && h.stream != 0) {
            pool.setRate(h.stream, (float) h.rate);
        }
    }

    @Override public synchronized long play(String name, boolean loop, double gain) {
        return play(name, loop, gain, 0.0);
    }

    @Override public synchronized long play(String name, boolean loop, double gain, double pan) {
        if (missing.containsKey(name)) return 0;
        long size;
        try {
            AssetFileDescriptor fd = assets.openFd("media/" + name + ".ogg");
            size = fd.getLength();
            if (size < LONG_FILE && !soundIds.containsKey(name)) {
                soundIds.put(name, pool.load(fd, 1));
            }
            fd.close();
        } catch (Exception ex) {
            missing.put(name, true);
            return 0;
        }
        H h = new H();
        h.id = nextHandle++;
        h.name = name;
        h.loop = loop;
        h.gain = gain;
        h.pan = pan;
        h.durMs = duration(name);
        h.startMs = System.currentTimeMillis();
        handles.put(h.id, h);
        if (size >= LONG_FILE) {
            startPlayer(h);
        } else {
            h.soundId = soundIds.get(name);
            Boolean ok = loaded.get(h.soundId);
            if (ok == null) waitingForLoad.add(h);
            else if (ok) startPool(h);
            else h.stopped = true;
        }
        return h.id;
    }

    private void startPool(H h) {
        int stream = pool.play(h.soundId, leftVol(h), rightVol(h), h.loop ? 2 : 1, h.loop ? -1 : 0, (float) h.rate);
        if (stream == 0) {
            h.stopped = true;
            return;
        }
        h.stream = stream;
        h.started = true;
        h.startMs = System.currentTimeMillis();
    }

    private void startPlayer(final H h) {
        try {
            AssetFileDescriptor fd = assets.openFd("media/" + h.name + ".ogg");
            MediaPlayer mp = new MediaPlayer();
            mp.setAudioAttributes(audioAttrs);
            mp.setDataSource(fd.getFileDescriptor(), fd.getStartOffset(), fd.getLength());
            fd.close();
            mp.setLooping(h.loop);
            mp.setVolume(leftVol(h), rightVol(h));
            mp.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                @Override public void onPrepared(MediaPlayer p) {
                    synchronized (AndroidAudio.this) {
                        h.mpReady = true;
                        if (!h.stopped && !h.paused && !suspended) {
                            p.setVolume(leftVol(h), rightVol(h));
                            if (h.rate != 1.0) applyRate(h);
                            p.start();
                            h.started = true;
                            h.startMs = System.currentTimeMillis();
                        }
                    }
                }
            });
            mp.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                @Override public void onCompletion(MediaPlayer p) {
                    synchronized (AndroidAudio.this) {
                        if (!h.loop) h.completed = true;
                    }
                }
            });
            mp.setOnErrorListener(new MediaPlayer.OnErrorListener() {
                @Override public boolean onError(MediaPlayer p, int w, int x) {
                    synchronized (AndroidAudio.this) { h.stopped = true; }
                    return true;
                }
            });
            h.mp = mp;
            mp.prepareAsync();
        } catch (Exception ex) {
            h.stopped = true;
        }
    }

    @Override public synchronized void setGain(long handle, double gain) {
        H h = handles.get(handle);
        if (h == null) return;
        h.gain = gain;
        applyVolume(h);
    }

    @Override public synchronized void setGainPan(long handle, double gain, double pan) {
        H h = handles.get(handle);
        if (h == null) return;
        h.gain = gain;
        h.pan = pan;
        applyVolume(h);
    }

    @Override public synchronized void stop(long handle) {
        H h = handles.remove(handle);
        if (h != null) release(h);
    }

    private void release(H h) {
        h.stopped = true;
        if (h.mp != null) {
            try { h.mp.stop(); } catch (Exception ignored) { }
            try { h.mp.release(); } catch (Exception ignored) { }
            h.mp = null;
        } else if (h.started && h.stream != 0) {
            pool.stop(h.stream);
        }
    }

    @Override public synchronized void setRate(long handle, double rate) {
        H h = handles.get(handle);
        if (h == null) return;
        h.rate = Math.max(0.5, Math.min(2.0, rate));
        applyRate(h);
    }

    @Override public synchronized void pause(long handle, boolean paused) {
        H h = handles.get(handle);
        if (h == null || h.paused == paused) return;
        h.paused = paused;
        if (h.mp != null) {
            try {
                if (paused) {
                    if (h.mpReady && safePlaying(h.mp)) h.mp.pause();
                } else if (h.mpReady && !suspended && !h.stopped) {
                    h.mp.setVolume(leftVol(h), rightVol(h));
                    h.mp.start();
                    h.started = true;
                }
            } catch (Exception ignored) { }
        } else if (h.started && h.stream != 0) {
            if (paused) {
                pool.pause(h.stream);
                h.pausedAt = System.currentTimeMillis();
            } else {
                pool.resume(h.stream);
                h.startMs += System.currentTimeMillis() - h.pausedAt;
            }
        } else if (!paused && !h.stopped) {
            Boolean ok = loaded.get(h.soundId);
            if (Boolean.TRUE.equals(ok)) startPool(h);
        }
    }

    @Override public synchronized boolean isPlaying(long handle) {
        H h = handles.get(handle);
        if (h == null || h.stopped) {
            if (h != null) handles.remove(handle);
            return false;
        }
        if (h.loop || h.paused) return true;
        if (h.completed) {
            handles.remove(handle);
            release(h);
            return false;
        }
        if (!h.started) return true;                                                           // still loading
        boolean ended = h.mp != null
                ? (h.mpReady && !suspended && !safePlaying(h.mp))
                : System.currentTimeMillis() - h.startMs > h.durMs / Math.max(0.5, h.rate) + 30;
        if (ended) {
            handles.remove(handle);
            release(h);
            return false;
        }
        return true;
    }

    private static boolean safePlaying(MediaPlayer m) { try { return m.isPlaying(); } catch (Exception ex) { return false; } }
    @Override public synchronized void setMaster(double g) { master = g; refreshAll(); }
    @Override public synchronized void setSilent(boolean s) { silent = s; refreshAll(); }
    private void refreshAll() { for (H h : handles.values()) applyVolume(h); }
    @Override public synchronized void stopAll() { for (H h : handles.values()) release(h); handles.clear(); waitingForLoad.clear(); }

    /** Called when the app goes to the background / returns. */
    synchronized void suspend(boolean on) {
        suspended = on;
        if (on) {
            abandonAudioFocus();
            try { pool.autoPause(); } catch (Exception ignored) { }
        } else {
            focusLost = false;
            focusScale = 1.0;
            requestAudioFocus();
            try { pool.autoResume(); } catch (Exception ignored) { }
        }
        refreshAll();
        for (H h : handles.values()) {
            if (h.mp != null) {
                try {
                    if (on) {
                        if (h.mpReady && safePlaying(h.mp)) h.mp.pause();
                    } else if (!h.paused && !h.stopped && h.mpReady && !h.completed) {
                        h.mp.setVolume(leftVol(h), rightVol(h));
                        h.mp.start();
                        h.started = true;
                    }
                } catch (Exception ignored) { }
            }
        }
    }

    synchronized void release() { abandonAudioFocus(); stopAll(); pool.release(); }
}
