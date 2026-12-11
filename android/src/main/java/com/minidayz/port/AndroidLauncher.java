package com.minidayz.port;

import android.annotation.TargetApi;
import android.app.Activity;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;
import com.badlogic.gdx.backends.android.AndroidApplication;
import com.badlogic.gdx.backends.android.AndroidApplicationConfiguration;
import com.badlogic.gdx.graphics.Pixmap;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/**
 * Android launcher hardened for Android 5.0–16 (API 21–36, covering Android 7–16):
 * - Display cutout (notch / punch-hole) full-bleed rendering (API 28+)
 * - Modern WindowInsetsController edge-to-edge immersive mode (API 30–36) + sticky immersive fallback (API 21–29)
 * - Predictive Back gesture routing via OnBackInvokedCallback (API 33–36)
 * - Safe atomic save replacement across all OEM filesystems
 */
public final class AndroidLauncher extends AndroidApplication {
    private AndroidAudio androidAudio;
    private MiniDayZGame game;
    private Object backInvokedCallback;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Window win = getWindow();
        if (win != null) {
            win.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            if (Build.VERSION.SDK_INT >= 28) Api28Cutout.enable(win);
            if (Build.VERSION.SDK_INT < 30) {
                @SuppressWarnings("deprecation")
                int fsFlag = WindowManager.LayoutParams.FLAG_FULLSCREEN;
                win.addFlags(fsFlag);
            }
        }

        final float density = getResources().getDisplayMetrics().density;
        final SharedPreferences sp = getSharedPreferences("minidayz_save", MODE_PRIVATE);
        final AndroidTextRasterizer rasterizer = new AndroidTextRasterizer(density);
        androidAudio = new AndroidAudio(this);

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
                File dst = slotFile(slot);
                File tmp = new File(getFilesDir(), dst.getName() + ".tmp");
                try {
                    FileOutputStream o = new FileOutputStream(tmp);
                    try {
                        o.write(data);
                        o.getFD().sync();
                    } finally {
                        o.close();
                    }
                    if (!tmp.renameTo(dst)) {
                        if (dst.exists()) dst.delete();
                        if (!tmp.renameTo(dst)) {
                            FileOutputStream direct = new FileOutputStream(dst);
                            try {
                                direct.write(data);
                                direct.getFD().sync();
                            } finally {
                                direct.close();
                            }
                            tmp.delete();
                        }
                    }
                } catch (IOException ex) {
                    Log.e("MiniDayZ", "save failed", ex);
                }
            }
            @Override public byte[] get(String slot) {
                File f = slotFile(slot);
                if (!f.exists()) return null;
                try {
                    FileInputStream in = new FileInputStream(f);
                    try {
                        byte[] b = new byte[(int) f.length()];
                        int n = 0;
                        while (n < b.length) {
                            int r = in.read(b, n, b.length - n);
                            if (r < 0) break;
                            n += r;
                        }
                        return b;
                    } finally {
                        in.close();
                    }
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
        config.depth = 0; // pure 2D SpriteBatch renderer needs no depth buffer (saves GPU bandwidth on PowerVR/Mali)
        config.stencil = 0;
        config.useAccelerometer = false;
        config.useCompass = false;
        config.useGyroscope = false;
        config.useImmersiveMode = true;
        config.useWakelock = false; // FLAG_KEEP_SCREEN_ON is used instead (zero permissions required)
        config.disableAudio = true; // AndroidAudio handles SoundPool + MediaPlayer directly
        game = new MiniDayZGame(bridge);
        initialize(game, config);

        applyImmersiveSystemUi();
        if (Build.VERSION.SDK_INT >= 33) {
            backInvokedCallback = Api33Back.register(this, game);
        }
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) applyImmersiveSystemUi();
    }

    @Override protected void onDestroy() {
        if (Build.VERSION.SDK_INT >= 33 && backInvokedCallback != null) {
            Api33Back.unregister(this, backInvokedCallback);
            backInvokedCallback = null;
        }
        super.onDestroy();
    }

    private void applyImmersiveSystemUi() {
        Window win = getWindow();
        if (win == null) return;
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                Api30Insets.hideBars(win);
            } else {
                hideBarsLegacy(win);
            }
        } catch (Throwable ignored) { }
    }

    @SuppressWarnings("deprecation")
    private static void hideBarsLegacy(Window win) {
        View decor = win.getDecorView();
        if (decor == null) return;
        decor.setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
    }

    /** Isolated API 28+ Display Cutout helper so ART verifier on Android 7 never loads API 28+ symbols. */
    @TargetApi(30)
    private static final class Api28Cutout {
        static void enable(Window win) {
            WindowManager.LayoutParams lp = win.getAttributes();
            if (lp == null) return;
            lp.layoutInDisplayCutoutMode = Build.VERSION.SDK_INT >= 30
                    ? WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                    : WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            win.setAttributes(lp);
        }
    }

    /** Isolated API 30–36 WindowInsetsController helper for edge-to-edge immersive fullscreen. */
    @TargetApi(30)
    private static final class Api30Insets {
        @SuppressWarnings("deprecation")
        static void hideBars(Window win) {
            if (Build.VERSION.SDK_INT < 35) {
                win.setDecorFitsSystemWindows(false);
            }
            WindowInsetsController ctrl = win.getInsetsController();
            if (ctrl != null) {
                ctrl.hide(WindowInsets.Type.statusBars() | WindowInsets.Type.navigationBars());
                ctrl.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        }
    }

    /** Isolated API 33–36 Predictive Back helper routing system back gestures directly to MiniDayZGame. */
    @TargetApi(33)
    private static final class Api33Back {
        static Object register(Activity act, final MiniDayZGame game) {
            OnBackInvokedCallback cb = new OnBackInvokedCallback() {
                @Override public void onBackInvoked() {
                    if (game != null) game.handleSystemBack();
                }
            };
            act.getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT, cb);
            return cb;
        }
        static void unregister(Activity act, Object cb) {
            if (cb instanceof OnBackInvokedCallback) {
                act.getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback((OnBackInvokedCallback) cb);
            }
        }
    }
}
