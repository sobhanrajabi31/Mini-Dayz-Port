package com.minidayz.port;

import android.content.SharedPreferences;
import android.os.Bundle;
import android.util.Log;
import android.view.WindowManager;
import com.badlogic.gdx.backends.android.AndroidApplication;
import com.badlogic.gdx.backends.android.AndroidApplicationConfiguration;
import com.badlogic.gdx.graphics.Pixmap;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

public final class AndroidLauncher extends AndroidApplication {
    private AndroidAudio androidAudio;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        final float density = getResources().getDisplayMetrics().density;
        final SharedPreferences sp = getSharedPreferences("minidayz_save", MODE_PRIVATE);
        final AndroidTextRasterizer rasterizer = new AndroidTextRasterizer(density);
        androidAudio = new AndroidAudio(getAssets());

        final Lib.Persist persist = new Lib.Persist() {
            @Override public Map<String, String> all() {
                Map<String, String> m = new HashMap<String, String>();
                for (Map.Entry<String, ?> en : sp.getAll().entrySet()) {
                    m.put(en.getKey(), String.valueOf(en.getValue()));
                }
                return m;
            }
            @Override public void put(String k, String v) { sp.edit().putString(k, v).apply(); }
            @Override public void remove(String k) { sp.edit().remove(k).apply(); }
            @Override public void clear() { sp.edit().clear().apply(); }
        };

        final Engine.StateStore stateStore = new Engine.StateStore() {
            private File slotFile(String slot) {
                return new File(getFilesDir(), "state_" + slot.replaceAll("[^A-Za-z0-9_]", "_") + ".bin");
            }
            @Override public void put(String slot, byte[] data) {
                try {
                    File tmp = new File(getFilesDir(), "state.tmp");
                    FileOutputStream o = new FileOutputStream(tmp);
                    o.write(data);
                    o.getFD().sync();
                    o.close();
                    tmp.renameTo(slotFile(slot));
                } catch (IOException ex) {
                    Log.e("MiniDayZ", "save failed", ex);
                }
            }
            @Override public byte[] get(String slot) {
                File f = slotFile(slot);
                if (!f.exists()) return null;
                try {
                    FileInputStream in = new FileInputStream(f);
                    byte[] b = new byte[(int) f.length()];
                    int n = 0;
                    while (n < b.length) {
                        int r = in.read(b, n, b.length - n);
                        if (r < 0) break;
                        n += r;
                    }
                    in.close();
                    return b;
                } catch (IOException ex) {
                    return null;
                }
            }
        };

        PlatformBridge bridge = new PlatformBridge() {
            @Override public float density() { return density; }
            @Override public Lib.Persist persist() { return persist; }
            @Override public Engine.StateStore stateStore() { return stateStore; }
            @Override public AudioOut audioOut() { return androidAudio; }
            @Override public void suspendAudio(boolean paused) { if (androidAudio != null) androidAudio.suspend(paused); }
            @Override public void releaseAudio() { if (androidAudio != null) { androidAudio.release(); androidAudio = null; } }
            @Override public void exitApp() { finish(); }
            @Override public double measureText(String text, String face, double sizePx, boolean bold, boolean italic) {
                return rasterizer.measure(text, face, sizePx, bold, italic);
            }
            @Override public Pixmap rasterizeText(String text, String face, double sizePx, boolean bold, boolean italic, float[] outMetrics) {
                return rasterizer.rasterize(text, face, sizePx, bold, italic, outMetrics);
            }
        };

        AndroidApplicationConfiguration config = new AndroidApplicationConfiguration();
        config.useAccelerometer = false;
        config.useCompass = false;
        config.useGyroscope = false;
        config.useImmersiveMode = true;
        config.useWakelock = false; // FLAG_KEEP_SCREEN_ON is used instead (zero permissions required)
        config.disableAudio = true; // AndroidAudio handles SoundPool + MediaPlayer directly
        initialize(new MiniDayZGame(bridge), config);
    }
}
