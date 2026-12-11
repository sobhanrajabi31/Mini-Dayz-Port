package com.minidayz.port;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.InputAdapter;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.GL20;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;

/**
 * LibGDX ApplicationAdapter hosting the MiniDayZ Java port Engine.
 * Runs Engine.tick() on a dedicated game thread (keeping long world-generation ticks off the GL/UI thread)
 * and renders the active layout via LibGdxGfx on the OpenGL thread.
 */
public final class MiniDayZGame extends ApplicationAdapter {
    private final PlatformBridge bridge;
    private final LayoutRenderer renderer = new LayoutRenderer();
    private final ReentrantLock lock = new ReentrantLock(true);
    private final ConcurrentLinkedQueue<Runnable> inputQueue = new ConcurrentLinkedQueue<Runnable>();

    private LibGdxGfx gfx;
    private LibGdxAudio fallbackAudio;
    private volatile GameData data;
    private volatile Engine engine;
    private volatile String loadError;
    private volatile boolean ready, running, paused;
    private float unit = 1f;
    private long lastBackMs;
    private Thread gameThread;

    public MiniDayZGame(PlatformBridge bridge) {
        this.bridge = bridge;
    }

    /** Routes Android 13-16 OnBackInvokedCallback and LibGDX BACK/ESCAPE key events into Engine.backButton() with debounce. */
    public void handleSystemBack() {
        long now = System.currentTimeMillis();
        if (now - lastBackMs < 120L) return;
        lastBackMs = now;
        inputQueue.add(new Runnable() {
            @Override public void run() { if (engine != null) engine.backButton(); }
        });
    }

    private String readAssetText(String path) {
        try {
            FileHandle fh = Gdx.files.internal(path);
            if (!fh.exists()) return null;
            return fh.readString("UTF-8");
        } catch (Exception ex) {
            return null;
        }
    }

    @Override public void create() {
        unit = Math.max(0.5f, bridge.density());
        gfx = new LibGdxGfx(bridge);

        Gdx.input.setCatchKey(Input.Keys.BACK, true);
        Gdx.input.setInputProcessor(new InputAdapter() {
            @Override public boolean keyDown(int keycode) {
                if (keycode == Input.Keys.BACK || keycode == Input.Keys.ESCAPE) {
                    handleSystemBack();
                    return true;
                }
                return false;
            }
            @Override public boolean touchDown(int screenX, int screenY, int pointer, int button) {
                final int id = pointer;
                final double x = screenX / (double) unit, y = screenY / (double) unit;
                inputQueue.add(new Runnable() { public void run() { if (engine != null) engine.touchDown(id, x, y); } });
                return true;
            }
            @Override public boolean touchDragged(int screenX, int screenY, int pointer) {
                final int id = pointer;
                final double x = screenX / (double) unit, y = screenY / (double) unit;
                inputQueue.add(new Runnable() { public void run() { if (engine != null) engine.touchMove(id, x, y); } });
                return true;
            }
            @Override public boolean touchUp(int screenX, int screenY, int pointer, int button) {
                final int id = pointer;
                final double x = screenX / (double) unit, y = screenY / (double) unit;
                inputQueue.add(new Runnable() { public void run() { if (engine != null) engine.touchUp(id, x, y); } });
                return true;
            }
            @Override public boolean touchCancelled(int screenX, int screenY, int pointer, int button) {
                final int id = pointer;
                final double x = screenX / (double) unit, y = screenY / (double) unit;
                inputQueue.add(new Runnable() { public void run() { if (engine != null) engine.touchUp(id, x, y); } });
                return true;
            }
        });

        final int initW = Gdx.graphics.getWidth();
        final int initH = Gdx.graphics.getHeight();
        new Thread(new Runnable() {
            @SuppressWarnings("unchecked")
            @Override public void run() {
                try {
                    String dataJs = readAssetText("data.js");
                    if (dataJs == null) throw new IllegalStateException("Missing assets/data.js");
                    String refsText = readAssetText("refs.txt");
                    if (refsText == null) throw new IllegalStateException("Missing assets/refs.txt");

                    Object root = Json.parseEmbedded(dataJs);
                    GameData d = GameData.parse(root);
                    List<String> refs = new ArrayList<String>();
                    for (String line : refsText.split("\n")) {
                        String t = line.trim();
                        if (t.length() > 0) refs.add(t);
                    }
                    Engine e = new Engine(d, EventModel.parse(((Map<String, Object>) root).get("project"), refs));

                    Lib.Persist persist = bridge.persist();
                    if (persist != null) e.lib.usePersist(persist);

                    AudioOut ao = bridge.audioOut();
                    if (ao == null) {
                        fallbackAudio = new LibGdxAudio();
                        ao = fallbackAudio;
                    }
                    e.audio = ao;
                    e.stateStore = bridge.stateStore();
                    e.assets = new Engine.Assets() {
                        @Override public String readText(String p) { return readAssetText(p); }
                    };
                    e.onExit = new Runnable() {
                        @Override public void run() { Gdx.app.postRunnable(new Runnable() { @Override public void run() { bridge.exitApp(); } }); }
                    };

                    e.viewW = initW / (double) unit;
                    e.viewH = initH / (double) unit;
                    e.startLayout("Loading");

                    data = d;
                    engine = e;
                    ready = true;
                    startGameThread();
                } catch (Throwable t) {
                    Gdx.app.error("MiniDayZ", "Initialization failed", t);
                    loadError = "Error: " + t;
                }
            }
        }, "minidayz-load").start();
    }

    private void startGameThread() {
        if (running) return;
        running = true;
        gameThread = new Thread(new Runnable() {
            @Override public void run() { gameLoop(); }
        }, "minidayz-game");
        gameThread.start();
    }

    private void gameLoop() {
        long last = System.nanoTime();
        while (running) {
            long now = System.nanoTime();
            if (paused) {
                last = now;
                try { Thread.sleep(50); } catch (InterruptedException ignored) { return; }
                continue;
            }
            double dt = Math.min((now - last) / 1e9, 0.05);
            last = now;

            lock.lock();
            try {
                Runnable r;
                while ((r = inputQueue.poll()) != null) r.run();
                if (engine != null) engine.tick(dt);
            } catch (Throwable t) {
                Gdx.app.error("MiniDayZ", "tick failed", t);
            } finally {
                lock.unlock();
            }

            long spentMs = (System.nanoTime() - now) / 1000000L;
            if (spentMs < 15) {
                try { Thread.sleep(15 - spentMs); } catch (InterruptedException ignored) { return; }
            }
        }
    }

    @Override public void resize(int width, int height) {
        if (width <= 0 || height <= 0) return;
        final double vw = width / (double) unit;
        final double vh = height / (double) unit;
        inputQueue.add(new Runnable() {
            @Override public void run() {
                if (engine != null) { engine.viewW = vw; engine.viewH = vh; }
            }
        });
    }

    @Override public void render() {
        int w = Gdx.graphics.getWidth();
        int h = Gdx.graphics.getHeight();
        if (w <= 0 || h <= 0) return;
        if (!ready) {
            Gdx.gl.glClearColor(0f, 0f, 0f, 1f);
            Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);
            if (loadError != null) {
                gfx.beginFrame(w, h, unit);
                gfx.pushLayer(w / (2.0 * unit), h / (2.0 * unit), 1.0);
                gfx.setFont("sans-serif", 16, true, false, 0xFFFF5555);
                gfx.drawText(loadError, 16, 40, 1.0);
                gfx.popLayer();
            }
            return;
        }

        boolean got = false;
        try { got = lock.tryLock(30, TimeUnit.MILLISECONDS); } catch (InterruptedException ignored) { }
        if (!got) {
            // Engine is inside a long frame (e.g. world generation); keep screen black/clean without blocking GL thread
            return;
        }
        try {
            if (engine != null && engine.layout != null) {
                renderer.draw(data, engine.layout, gfx, engine.scrollX, engine.scrollY, w, h, unit, 1.0);
            }
        } catch (Throwable t) {
            Gdx.app.error("MiniDayZ", "render failed", t);
        } finally {
            lock.unlock();
        }
    }

    @Override public void pause() {
        inputQueue.add(new Runnable() { public void run() { if (engine != null) engine.pageVisibility(false); } });
        paused = true;
        bridge.suspendAudio(true);
    }

    @Override public void resume() {
        paused = false;
        bridge.suspendAudio(false);
        inputQueue.add(new Runnable() { public void run() { if (engine != null) engine.pageVisibility(true); } });
    }

    @Override public void dispose() {
        running = false;
        if (gameThread != null) {
            gameThread.interrupt();
            try { gameThread.join(500); } catch (InterruptedException ignored) { }
        }
        bridge.releaseAudio();
        if (fallbackAudio != null) fallbackAudio.dispose();
        if (gfx != null) gfx.dispose();
    }
}
