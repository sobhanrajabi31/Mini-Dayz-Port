package com.minidayz.port;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.glutils.FrameBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * LibGDX OpenGL ES backend implementing Gfx:
 * - Nearest-neighbour filtering for crisp pixel art
 * - Incremental glTexSubImage2D ShelfAtlas for sprites & text (collapses GPU draw calls with zero CPU page Pixmap overhead)
 * - Y-down camera matching Construct 2 / Android Canvas coordinates
 * - Full support for mirrored/rotated sprites, 8-way tile flips, GLES2-safe tiled backgrounds
 * - GPU-cached rasterized text via PlatformBridge for exact Unicode & font metrics
 */
public final class LibGdxGfx implements Gfx {
    private static final int MAX_TEXT_CACHE = 512;
    private static final int ATLAS_PAGE_SIZE = 1024;
    private static final int MAX_ATLAS_SPRITE_DIM = 384;
    private static final int MAX_SPRITE_ATLAS_PAGES = 6;
    private static final int MAX_TEXT_ATLAS_PAGES = 2;

    private final PlatformBridge bridge;
    private final SpriteBatch batch;
    private final OrthographicCamera camera = new OrthographicCamera();
    private final Map<String, Texture> textures = new HashMap<String, Texture>();
    private final Map<String, AtlasEntry> spriteEntries = new HashMap<String, AtlasEntry>();
    private final ShelfAtlas spriteAtlas = new ShelfAtlas(ATLAS_PAGE_SIZE, MAX_SPRITE_ATLAS_PAGES, 2, Texture.TextureFilter.Nearest, true);
    private final ShelfAtlas textAtlas = new ShelfAtlas(ATLAS_PAGE_SIZE, MAX_TEXT_ATLAS_PAGES, 2, Texture.TextureFilter.Linear, false);
    private final double[][] layerStack = new double[16][7];
    private int stackTop;

    private static final class AtlasEntry {
        final Texture tex;
        final int ox, oy, w, h;
        final boolean standalone;
        AtlasEntry(Texture tex, int ox, int oy, int w, int h, boolean standalone) {
            this.tex = tex; this.ox = ox; this.oy = oy; this.w = w; this.h = h; this.standalone = standalone;
        }
    }

    /** Lightweight incremental shelf texture atlas using Texture.draw(Pixmap, x, y) (glTexSubImage2D) with zero retained CPU page Pixmaps. */
    private static final class ShelfAtlas {
        final int pageSize, maxPages, pad;
        final Texture.TextureFilter filter;
        final boolean duplicateBorder;
        final List<Texture> pages = new ArrayList<Texture>();
        int curX, curY, shelfH;

        ShelfAtlas(int pageSize, int maxPages, int pad, Texture.TextureFilter filter, boolean duplicateBorder) {
            this.pageSize = pageSize; this.maxPages = maxPages; this.pad = pad; this.filter = filter;
            this.duplicateBorder = duplicateBorder;
            this.curX = pad; this.curY = pad;
        }

        boolean isFull() { return pages.size() >= maxPages; }

        int[] pack(Pixmap pm, Texture[] outTex) {
            int pw = pm.getWidth(), ph = pm.getHeight();
            if (pw <= 0 || ph <= 0 || pw + pad * 2 > pageSize || ph + pad * 2 > pageSize) return null;
            if (pages.isEmpty()) {
                if (!allocPage()) return null;
            }
            if (curX + pw + pad > pageSize) {
                curX = pad;
                curY += shelfH + pad;
                shelfH = 0;
            }
            if (curY + ph + pad > pageSize) {
                if (!allocPage()) return null;
            }
            Texture page = pages.get(pages.size() - 1);
            if (duplicateBorder) {
                // Convert any RGB888/non-RGBA8888 Pixmap (e.g. indexed PNGs without tRNS) to RGBA8888 AND extrude 1px borders to prevent sub-pixel edge bleed
                Pixmap src = new Pixmap(pw + 2, ph + 2, Pixmap.Format.RGBA8888);
                src.setBlending(Pixmap.Blending.None);
                src.drawPixmap(pm, 0, 0, pw, ph, 1, 1, pw, ph);
                src.drawPixmap(pm, 0, 0, pw, 1, 1, 0, pw, 1);
                src.drawPixmap(pm, 0, ph - 1, pw, 1, 1, ph + 1, pw, 1);
                src.drawPixmap(pm, 0, 0, 1, ph, 0, 1, 1, ph);
                src.drawPixmap(pm, pw - 1, 0, 1, ph, pw + 1, 1, 1, ph);
                src.drawPixmap(pm, 0, 0, 1, 1, 0, 0, 1, 1);
                src.drawPixmap(pm, pw - 1, 0, 1, 1, pw + 1, 0, 1, 1);
                src.drawPixmap(pm, 0, ph - 1, 1, 1, 0, ph + 1, 1, 1);
                src.drawPixmap(pm, pw - 1, ph - 1, 1, 1, pw + 1, ph + 1, 1, 1);
                page.draw(src, curX - 1, curY - 1);
                src.dispose();
            } else if (pm.getFormat() != Pixmap.Format.RGBA8888) {
                Pixmap src = new Pixmap(pw, ph, Pixmap.Format.RGBA8888);
                src.setBlending(Pixmap.Blending.None);
                src.drawPixmap(pm, 0, 0, pw, ph, 0, 0, pw, ph);
                page.draw(src, curX, curY);
                src.dispose();
            } else {
                page.draw(pm, curX, curY);
            }
            int ox = curX, oy = curY;
            curX += pw + pad;
            if (ph > shelfH) shelfH = ph;
            outTex[0] = page;
            return new int[]{ ox, oy };
        }

        private boolean allocPage() {
            if (pages.size() >= maxPages) return false;
            Texture t = new Texture(pageSize, pageSize, Pixmap.Format.RGBA8888);
            t.setFilter(filter, filter);
            pages.add(t);
            curX = pad; curY = pad; shelfH = 0;
            return true;
        }

        void dispose() {
            for (int i = 0; i < pages.size(); i++) {
                Texture t = pages.get(i);
                if (t != null) t.dispose();
            }
            pages.clear();
            curX = pad; curY = pad; shelfH = 0;
        }
    }

    private boolean batchOpen;
    private FrameBuffer layerFbo;
    private Texture whiteTex;
    private int fboW, fboH;
    private boolean inFbo;
    private int curBlendMode = BLEND_NORMAL;
    private double scrW = 1, scrH = 1, unit = 1;
    private double viewL, viewT, viewR, viewB;
    private double curCx, curCy, curScale = 1;
    public int culled, lastDrawCalls;
    public boolean lastUsedFbo;

    // Current text state
    private String fontFace = "sans-serif";
    private double fontSizePx = 16;
    private boolean fontBold, fontItalic;
    private int fontArgb = 0xFFFFFFFF;

    private static final class TextTex {
        final Texture tex;
        final int ox, oy, tw, th;
        final boolean standalone;
        final float baselineOffset;
        final float scale;
        final float padX;
        TextTex(Texture tex, int ox, int oy, int tw, int th, boolean standalone, float baselineOffset, float scale, float padX) {
            this.tex = tex;
            this.ox = ox;
            this.oy = oy;
            this.tw = tw;
            this.th = th;
            this.standalone = standalone;
            this.baselineOffset = baselineOffset;
            this.scale = scale;
            this.padX = padX;
        }
    }

    private final LinkedHashMap<String, TextTex> textCache = new LinkedHashMap<String, TextTex>(256, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, TextTex> eldest) {
            if (size() > MAX_TEXT_CACHE) {
                TextTex tt = eldest.getValue();
                if (tt != null && tt.standalone && tt.tex != null) tt.tex.dispose();
                return true;
            }
            return false;
        }
    };

    public LibGdxGfx(PlatformBridge bridge) {
        this.bridge = bridge;
        this.batch = new SpriteBatch(4096);
    }

    private boolean pauseBatchForUpload() {
        if (!batchOpen) return false;
        batch.end();
        lastDrawCalls += batch.renderCalls;
        batchOpen = false;
        return true;
    }

    private void resumeBatchAfterUpload(boolean wasOpen) {
        if (!wasOpen) return;
        applyBlendFunc(curBlendMode);
        batch.begin();
        batchOpen = true;
    }

    private Pixmap loadPixmap(String file) {
        if (file == null) return null;
        int hueIdx = file.indexOf("#hue");
        if (hueIdx > 0) {
            String baseFile = file.substring(0, hueIdx);
            double hueDelta = Double.parseDouble(file.substring(hueIdx + 4)) / 100.0;
            FileHandle fh = Gdx.files.internal(baseFile);
            if (!fh.exists()) return null;
            Pixmap pm = new Pixmap(fh);
            shiftPixmapHue(pm, hueDelta);
            return pm;
        }
        FileHandle fh = Gdx.files.internal(file);
        return fh.exists() ? new Pixmap(fh) : null;
    }

    /** Loads a sprite into the shared Nearest-filtered PixmapPacker atlas (for textures <= 384x384) to minimize GPU draw calls, or standalone if larger. */
    private AtlasEntry spriteEntry(String file) {
        AtlasEntry e = spriteEntries.get(file);
        if (e != null || spriteEntries.containsKey(file)) return e;
        boolean wasOpen = pauseBatchForUpload();
        try {
            Texture existing = textures.get(file);
            if (existing != null) {
                e = new AtlasEntry(existing, 0, 0, existing.getWidth(), existing.getHeight(), false);
            } else {
                Pixmap pm = loadPixmap(file);
                if (pm != null) {
                    int pw = pm.getWidth(), ph = pm.getHeight();
                    boolean packed = false;
                    if (pw > 0 && ph > 0 && pw <= MAX_ATLAS_SPRITE_DIM && ph <= MAX_ATLAS_SPRITE_DIM) {
                        try {
                            Texture[] outTex = new Texture[1];
                            int[] pos = spriteAtlas.pack(pm, outTex);
                            if (pos != null && outTex[0] != null) {
                                e = new AtlasEntry(outTex[0], pos[0], pos[1], pw, ph, false);
                                packed = true;
                            }
                        } catch (Throwable packEx) {
                            Gdx.app.error("MiniDayZ", "Sprite atlas pack fallback: " + file, packEx);
                        }
                    }
                    if (!packed) {
                        Texture t = new Texture(pm, false);
                        t.setFilter(Texture.TextureFilter.Nearest, Texture.TextureFilter.Nearest);
                        textures.put(file, t);
                        e = new AtlasEntry(t, 0, 0, pw, ph, true);
                    }
                    pm.dispose();
                }
            }
        } catch (Exception ex) {
            Gdx.app.error("MiniDayZ", "Sprite load failed: " + file, ex);
            e = null;
        } finally {
            resumeBatchAfterUpload(wasOpen);
        }
        spriteEntries.put(file, e);
        return e;
    }

    private Texture texture(String file) {
        Texture t = textures.get(file);
        if (t == null && !textures.containsKey(file)) {
            boolean wasOpen = pauseBatchForUpload();
            try {
                Pixmap pm = loadPixmap(file);
                if (pm != null) {
                    t = new Texture(pm, false);
                    t.setFilter(Texture.TextureFilter.Nearest, Texture.TextureFilter.Nearest);
                    pm.dispose();
                }
            } catch (Exception ex) {
                Gdx.app.error("MiniDayZ", "Texture load failed: " + file, ex);
                t = null;
            } finally {
                resumeBatchAfterUpload(wasOpen);
            }
            textures.put(file, t);
        }
        return t;
    }

    /** Applies Construct 2 AdjustHSL hue shift (delta in 0..1 cycles) to a small Pixmap (e.g. SpriteFont2 heat sheet). */
    private static void shiftPixmapHue(Pixmap pm, double hueDelta) {
        pm.setBlending(Pixmap.Blending.None);
        int w = pm.getWidth(), h = pm.getHeight();
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int rgba = pm.getPixel(x, y);
                int a = rgba & 0xFF;
                if (a == 0) continue;
                double r = ((rgba >>> 24) & 0xFF) / 255.0;
                double g = ((rgba >>> 16) & 0xFF) / 255.0;
                double b = ((rgba >>> 8) & 0xFF) / 255.0;
                double max = Math.max(r, Math.max(g, b));
                double min = Math.min(r, Math.min(g, b));
                double l = (max + min) * 0.5;
                if (max != min) {
                    double d = max - min;
                    double s = l > 0.5 ? d / (2.0 - max - min) : d / (max + min);
                    double hue;
                    if (max == r) hue = (g - b) / d + (g < b ? 6.0 : 0.0);
                    else if (max == g) hue = (b - r) / d + 2.0;
                    else hue = (r - g) / d + 4.0;
                    hue = (hue / 6.0 + hueDelta) % 1.0;
                    if (hue < 0) hue += 1.0;
                    double q = l < 0.5 ? l * (1.0 + s) : l + s - l * s;
                    double p = 2.0 * l - q;
                    r = hue2rgb(p, q, hue + 1.0 / 3.0);
                    g = hue2rgb(p, q, hue);
                    b = hue2rgb(p, q, hue - 1.0 / 3.0);
                }
                int nr = Math.max(0, Math.min(255, (int) Math.round(r * 255.0)));
                int ng = Math.max(0, Math.min(255, (int) Math.round(g * 255.0)));
                int nb = Math.max(0, Math.min(255, (int) Math.round(b * 255.0)));
                pm.drawPixel(x, y, (nr << 24) | (ng << 16) | (nb << 8) | a);
            }
        }
    }

    private static double hue2rgb(double p, double q, double t) {
        if (t < 0) t += 1.0;
        if (t > 1) t -= 1.0;
        if (t < 1.0 / 6.0) return p + (q - p) * 6.0 * t;
        if (t < 0.5) return q;
        if (t < 2.0 / 3.0) return p + (q - p) * (2.0 / 3.0 - t) * 6.0;
        return p;
    }

    @Override public int imageWidth(String file) {
        AtlasEntry se = spriteEntries.get(file);
        if (se != null) return se.w;
        Texture t = textures.get(file);
        if (t != null) return t.getWidth();
        if (file != null && (file.contains("tilemap") || file.contains("tiledbg"))) {
            t = texture(file);
            return t == null ? 0 : t.getWidth();
        }
        se = spriteEntry(file);
        return se == null ? 0 : se.w;
    }

    @Override public int imageHeight(String file) {
        AtlasEntry se = spriteEntries.get(file);
        if (se != null) return se.h;
        Texture t = textures.get(file);
        if (t != null) return t.getHeight();
        if (file != null && (file.contains("tilemap") || file.contains("tiledbg"))) {
            t = texture(file);
            return t == null ? 0 : t.getHeight();
        }
        se = spriteEntry(file);
        return se == null ? 0 : se.h;
    }

    @Override public void beginFrame(double screenWpx, double screenHpx, double u) {
        scrW = Math.max(1.0, screenWpx);
        scrH = Math.max(1.0, screenHpx);
        unit = Math.max(0.1, u);
        culled = 0;
        lastDrawCalls = 0;
        lastUsedFbo = false;
        stackTop = 0;
        if (batchOpen) { batch.end(); batchOpen = false; }
        if (inFbo && layerFbo != null) {
            try { layerFbo.end(); } catch (Throwable ignored) { }
        }
        inFbo = false;
        curBlendMode = BLEND_NORMAL;
        Gdx.gl.glClearColor(0f, 0f, 0f, 1f);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);
    }

    private boolean ensureFbo(int w, int h) {
        if (w < 1) w = 1;
        if (h < 1) h = 1;
        if (layerFbo != null && fboW == w && fboH == h) return true;
        if (layerFbo != null) {
            try { layerFbo.dispose(); } catch (Throwable ignored) { }
            layerFbo = null;
            fboW = fboH = 0;
        }
        try {
            layerFbo = new FrameBuffer(Pixmap.Format.RGBA8888, w, h, false);
            layerFbo.getColorBufferTexture().setFilter(Texture.TextureFilter.Nearest, Texture.TextureFilter.Nearest);
            fboW = w;
            fboH = h;
            return true;
        } catch (Throwable t) {
            Gdx.app.error("MiniDayZ", "FBO allocation failed (" + w + "x" + h + ")", t);
            layerFbo = null;
            fboW = fboH = 0;
            return false;
        }
    }

    private void applyBlendFunc(int mode) {
        curBlendMode = mode;
        if (inFbo) {
            // Inside RGBA8888 FBO we accumulate premultiplied RGB + exact Porter-Duff alpha
            // from straight-alpha SpriteBatch textures so Destination-Out cutouts carve cleanly.
            switch (mode) {
                case BLEND_ADDITIVE:
                    batch.setBlendFunctionSeparate(GL20.GL_SRC_ALPHA, GL20.GL_ONE, GL20.GL_ONE, GL20.GL_ONE);
                    break;
                case BLEND_COPY:
                    batch.setBlendFunctionSeparate(GL20.GL_SRC_ALPHA, GL20.GL_ZERO, GL20.GL_ONE, GL20.GL_ZERO);
                    break;
                case BLEND_DEST_OVER:
                    batch.setBlendFunctionSeparate(GL20.GL_ONE_MINUS_DST_ALPHA, GL20.GL_ONE, GL20.GL_ONE_MINUS_DST_ALPHA, GL20.GL_ONE);
                    break;
                case BLEND_SRC_IN:
                    batch.setBlendFunctionSeparate(GL20.GL_DST_ALPHA, GL20.GL_ZERO, GL20.GL_DST_ALPHA, GL20.GL_ZERO);
                    break;
                case BLEND_DEST_IN:
                    batch.setBlendFunction(GL20.GL_ZERO, GL20.GL_SRC_ALPHA);
                    break;
                case BLEND_SRC_OUT:
                    batch.setBlendFunctionSeparate(GL20.GL_ONE_MINUS_DST_ALPHA, GL20.GL_ZERO, GL20.GL_ONE_MINUS_DST_ALPHA, GL20.GL_ZERO);
                    break;
                case BLEND_DEST_OUT:
                    batch.setBlendFunction(GL20.GL_ZERO, GL20.GL_ONE_MINUS_SRC_ALPHA);
                    break;
                case BLEND_SRC_ATOP:
                    batch.setBlendFunctionSeparate(GL20.GL_DST_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA, GL20.GL_ZERO, GL20.GL_ONE);
                    break;
                case BLEND_DEST_ATOP:
                    batch.setBlendFunctionSeparate(GL20.GL_ONE_MINUS_DST_ALPHA, GL20.GL_SRC_ALPHA, GL20.GL_ONE, GL20.GL_ZERO);
                    break;
                default:
                    batch.setBlendFunctionSeparate(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA, GL20.GL_ONE, GL20.GL_ONE_MINUS_SRC_ALPHA);
                    break;
            }
        } else {
            switch (mode) {
                case BLEND_ADDITIVE:
                    batch.setBlendFunction(GL20.GL_SRC_ALPHA, GL20.GL_ONE);
                    break;
                case BLEND_COPY:
                    batch.setBlendFunction(GL20.GL_SRC_ALPHA, GL20.GL_ZERO);
                    break;
                case BLEND_DEST_OVER:
                    batch.setBlendFunction(GL20.GL_ONE_MINUS_DST_ALPHA, GL20.GL_ONE);
                    break;
                case BLEND_SRC_IN:
                    batch.setBlendFunction(GL20.GL_DST_ALPHA, GL20.GL_ZERO);
                    break;
                case BLEND_DEST_IN:
                    batch.setBlendFunction(GL20.GL_ZERO, GL20.GL_SRC_ALPHA);
                    break;
                case BLEND_SRC_OUT:
                    batch.setBlendFunction(GL20.GL_ONE_MINUS_DST_ALPHA, GL20.GL_ZERO);
                    break;
                case BLEND_DEST_OUT:
                    batch.setBlendFunction(GL20.GL_ZERO, GL20.GL_ONE_MINUS_SRC_ALPHA);
                    break;
                case BLEND_SRC_ATOP:
                    batch.setBlendFunction(GL20.GL_DST_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
                    break;
                case BLEND_DEST_ATOP:
                    batch.setBlendFunction(GL20.GL_ONE_MINUS_DST_ALPHA, GL20.GL_SRC_ALPHA);
                    break;
                default:
                    batch.setBlendFunction(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
                    break;
            }
        }
    }

    private void applyLayer(double cx, double cy, double scale) {
        curCx = cx; curCy = cy; curScale = scale;
        double k = unit * scale;
        if (k <= 1e-6) k = 1e-6;
        double vw = scrW / k, vh = scrH / k;
        // Snap camera centre to exact physical screen pixel boundaries to prevent sub-pixel shimmer on repeating pixel-art tilemaps
        double halfWpx = scrW * 0.5, halfHpx = scrH * 0.5;
        double snapCx = (Math.floor(cx * k - halfWpx + 0.5) + halfWpx) / k;
        double snapCy = (Math.floor(cy * k - halfHpx + 0.5) + halfHpx) / k;
        camera.setToOrtho(true, (float) vw, (float) vh);
        camera.position.set((float) snapCx, (float) snapCy, 0f);
        camera.update();
        viewL = snapCx - vw * 0.5;
        viewR = snapCx + vw * 0.5;
        viewT = snapCy - vh * 0.5;
        viewB = snapCy + vh * 0.5;
        batch.setProjectionMatrix(camera.combined);
    }

    private void pushStack() {
        if (stackTop < layerStack.length) {
            double[] slot = layerStack[stackTop++];
            slot[0] = curCx; slot[1] = curCy; slot[2] = curScale;
            slot[3] = viewL; slot[4] = viewT; slot[5] = viewR; slot[6] = viewB;
        }
    }

    @Override public void pushLayer(double cx, double cy, double scale) {
        if (batchOpen) { batch.end(); lastDrawCalls += batch.renderCalls; batchOpen = false; }
        pushStack();
        applyLayer(cx, cy, scale);
        applyBlendFunc(BLEND_NORMAL);
        batch.begin();
        batchOpen = true;
    }

    @Override public void popLayer() {
        if (batchOpen) { batch.end(); lastDrawCalls += batch.renderCalls; batchOpen = false; }
        if (stackTop > 0) {
            double[] p = layerStack[--stackTop];
            if (stackTop > 0) {
                applyLayer(p[0], p[1], p[2]);
                applyBlendFunc(BLEND_NORMAL);
                batch.begin();
                batchOpen = true;
            } else {
                viewL = p[3]; viewT = p[4]; viewR = p[5]; viewB = p[6];
            }
        }
    }

    @Override public void setBlendMode(int mode) {
        if (mode != curBlendMode) applyBlendFunc(mode);
    }

    @Override public boolean beginLayerTexture(double cx, double cy, double scale) {
        int w = Math.max(1, (int) Math.round(scrW));
        int h = Math.max(1, (int) Math.round(scrH));
        if (!ensureFbo(w, h)) {
            pushLayer(cx, cy, scale);
            return false;
        }
        if (batchOpen) { batch.end(); lastDrawCalls += batch.renderCalls; batchOpen = false; }
        pushStack();
        layerFbo.begin();
        Gdx.gl.glClearColor(0f, 0f, 0f, 0f);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);
        inFbo = true;
        lastUsedFbo = true;
        applyLayer(cx, cy, scale);
        applyBlendFunc(BLEND_NORMAL);
        batch.begin();
        batchOpen = true;
        return true;
    }

    @Override public void endLayerTexture(double layerAlpha) {
        if (!inFbo || layerFbo == null) {
            popLayer();
            return;
        }
        if (batchOpen) { batch.end(); lastDrawCalls += batch.renderCalls; batchOpen = false; }
        layerFbo.end();
        inFbo = false;
        curBlendMode = BLEND_NORMAL;

        float a = (float) Math.max(0.0, Math.min(1.0, layerAlpha));
        if (a > 0.001f) {
            camera.setToOrtho(true, (float) scrW, (float) scrH);
            camera.update();
            batch.setProjectionMatrix(camera.combined);
            batch.setBlendFunction(GL20.GL_ONE, GL20.GL_ONE_MINUS_SRC_ALPHA);
            batch.begin();
            batch.setColor(a, a, a, a);
            Texture tex = layerFbo.getColorBufferTexture();
            // FBO was rendered with Y-down projection (top of world at GL texture v=1),
            // so flipY=false maps v=1 back to screen top (y=0) under the Y-down screen camera.
            batch.draw(tex, 0f, 0f, (float) scrW, (float) scrH, 0, 0, fboW, fboH, false, false);
            batch.end();
            lastDrawCalls += batch.renderCalls;
            batch.setColor(1f, 1f, 1f, 1f);
            batch.setBlendFunction(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
        }

        if (stackTop > 0) {
            double[] p = layerStack[--stackTop];
            if (stackTop > 0) {
                applyLayer(p[0], p[1], p[2]);
                applyBlendFunc(BLEND_NORMAL);
                batch.begin();
                batchOpen = true;
            } else {
                viewL = p[3]; viewT = p[4]; viewR = p[5]; viewB = p[6];
            }
        }
    }

    private void ensureWhiteTex() {
        if (whiteTex != null) return;
        boolean wasOpen = pauseBatchForUpload();
        try {
            Pixmap pm = new Pixmap(1, 1, Pixmap.Format.RGBA8888);
            pm.setColor(1f, 1f, 1f, 1f);
            pm.fill();
            whiteTex = new Texture(pm, false);
            pm.dispose();
        } finally {
            resumeBatchAfterUpload(wasOpen);
        }
    }

    /** Draws a compact translucent performance overlay in layout units (called only when Show FPS is enabled). */
    public void drawPerfOverlay(String line1, String line2, int fps, double x, double y) {
        if (line1 == null || line1.isEmpty()) return;
        ensureWhiteTex();
        double vw = scrW / unit, vh = scrH / unit;
        pushLayer(vw * 0.5, vh * 0.5, 1.0);
        setFont("monospace", 10.5, true, false, 0xFFFFFFFF);
        double w1 = measure(line1);
        double w2 = (line2 != null && !line2.isEmpty()) ? measure(line2) : 0.0;
        double padX = 6.0, padY = 4.0, lineH = 13.0;
        double boxW = Math.max(w1, w2) + padX * 2.0;
        double boxH = padY * 2.0 + lineH + (w2 > 0.0 ? lineH : 0.0);
        batch.setColor(0f, 0f, 0f, 0.65f);
        batch.draw(whiteTex, (float) x, (float) y, (float) boxW, (float) boxH);
        int c1 = fps >= 55 ? 0xFF6CFF6C : (fps >= 40 ? 0xFFFFE066 : 0xFFFF6B6B);
        setFont("monospace", 10.5, true, false, c1);
        drawText(line1, x + padX, y + padY + 10.0, 1.0);
        if (w2 > 0.0) {
            setFont("monospace", 10.5, false, false, 0xFFE6E6E6);
            drawText(line2, x + padX, y + padY + 10.0 + lineH, 1.0);
        }
        popLayer();
    }

    @Override public void sprite(String file, int sx, int sy, int sw, int sh, double x, double y,
                                 double w, double h, double hx, double hy, double angle, double alpha) {
        double r = Math.abs(w) + Math.abs(h);
        if (x + r < viewL || x - r > viewR || y + r < viewT || y - r > viewB) { culled++; return; }
        AtlasEntry e = spriteEntry(file);
        if (e == null || e.tex == null) return;
        if (sw == 0 || sh == 0) { sw = e.w; sh = e.h; }
        float a = (float) Math.max(0.0, Math.min(1.0, alpha));
        if (a <= 0.001f) return;

        float aw = (float) Math.abs(w);
        float ah = (float) Math.abs(h);
        boolean flipX = w < 0;
        boolean flipY = h >= 0; // Y-down camera requires flipY=true for normal upright textures
        float drawX = (float) (w >= 0 ? x - hx * aw : x - (1.0 - hx) * aw);
        float drawY = (float) (h >= 0 ? y - hy * ah : y - (1.0 - hy) * ah);
        float originX = (float) (x - drawX);
        float originY = (float) (y - drawY);
        float rotDeg = (float) Math.toDegrees(angle);

        batch.setColor(1f, 1f, 1f, a);
        batch.draw(e.tex, drawX, drawY, originX, originY, aw, ah, 1f, 1f, rotDeg, e.ox + sx, e.oy + sy, sw, sh, flipX, flipY);
    }

    @Override public void tile(String file, int sx, int sy, int sw, int sh, double x, double y, double w, double h, int flags) {
        if (x + w < viewL || x > viewR || y + h < viewT || y > viewB) { culled++; return; }
        Texture t = texture(file);
        if (t == null) return;
        batch.setColor(1f, 1f, 1f, 1f);
        if (flags == 0) {
            batch.draw(t, (float) x, (float) y, (float) w, (float) h, sx, sy, sw, sh, false, true);
            return;
        }
        boolean d = (flags & TILE_D) != 0;
        boolean hFlip = (flags & TILE_H) != 0;
        boolean vFlip = (flags & TILE_V) != 0;
        float rotDeg = d ? 90f : 0f;
        boolean flipX = hFlip;
        boolean flipY = (d == vFlip);
        batch.draw(t, (float) x, (float) y, (float) (w * 0.5), (float) (h * 0.5),
                (float) w, (float) h, 1f, 1f, rotDeg, sx, sy, sw, sh, flipX, flipY);
    }

    @Override public void tiled(String file, double x, double y, double w, double h, double alpha) {
        Texture t = texture(file);
        if (t == null) return;
        int tw = t.getWidth(), th = t.getHeight();
        if (tw <= 0 || th <= 0 || w <= 0 || h <= 0) return;
        float a = (float) Math.max(0.0, Math.min(1.0, alpha));
        if (a <= 0.001f) return;

        double rx0 = Math.max(x, viewL), ry0 = Math.max(y, viewT);
        double rx1 = Math.min(x + w, viewR), ry1 = Math.min(y + h, viewB);
        if (rx1 <= rx0 || ry1 <= ry0) { culled++; return; }

        int col0 = (int) Math.floor((rx0 - x) / tw);
        int col1 = (int) Math.floor((rx1 - x - 1e-6) / tw);
        int row0 = (int) Math.floor((ry0 - y) / th);
        int row1 = (int) Math.floor((ry1 - y - 1e-6) / th);

        batch.setColor(1f, 1f, 1f, a);
        for (int row = row0; row <= row1; row++) {
            double ty = y + row * (double) th;
            double drawH = Math.min(th, (y + h) - ty);
            if (drawH <= 0) continue;
            int srcH = Math.max(1, Math.min(th, (int) Math.round(drawH)));
            for (int col = col0; col <= col1; col++) {
                double tx = x + col * (double) tw;
                double drawW = Math.min(tw, (x + w) - tx);
                if (drawW <= 0) continue;
                int srcW = Math.max(1, Math.min(tw, (int) Math.round(drawW)));
                batch.draw(t, (float) tx, (float) ty, (float) drawW, (float) drawH, 0, 0, srcW, srcH, false, true);
            }
        }
    }

    @Override public void setFont(String face, double sizePx, boolean bold, boolean italic, int argb) {
        this.fontFace = face == null ? "sans-serif" : face;
        this.fontSizePx = sizePx > 0 ? sizePx : 12;
        this.fontBold = bold;
        this.fontItalic = italic;
        this.fontArgb = argb;
    }

    @Override public double measure(String s) {
        if (s == null || s.isEmpty()) return 0;
        return bridge.measureText(s, fontFace, fontSizePx, fontBold, fontItalic);
    }

    @Override public void drawText(String s, double x, double baselineY, double alpha) {
        if (s == null || s.isEmpty()) return;
        float baseA = ((fontArgb >>> 24) & 0xFF) / 255f;
        float finalA = (float) Math.max(0.0, Math.min(1.0, alpha * baseA));
        if (finalA <= 0.001f) return;

        int sizeKey = (int) Math.round(fontSizePx * 4.0);
        String key = fontFace + "|" + sizeKey + "|" + (fontBold ? 1 : 0) + (fontItalic ? 1 : 0) + "|" + s;
        TextTex tt = textCache.get(key);
        if (tt == null) {
            float[] m = new float[3];
            Pixmap pm = bridge.rasterizeText(s, fontFace, fontSizePx, fontBold, fontItalic, m);
            if (pm == null) return;
            int pw = pm.getWidth(), ph = pm.getHeight();
            float sc = m[1] > 0 ? m[1] : 1f;
            boolean wasOpen = pauseBatchForUpload();
            try {
                boolean packed = false;
                if (pw > 0 && ph > 0 && pw <= ATLAS_PAGE_SIZE - 8 && ph <= ATLAS_PAGE_SIZE - 8) {
                    try {
                        Texture[] outTex = new Texture[1];
                        int[] pos = textAtlas.pack(pm, outTex);
                        if (pos == null && (textAtlas.isFull() || textCache.size() >= MAX_TEXT_CACHE)) {
                            // Reset text atlas cleanly when full so dynamic HUD counters (e.g. FPS/time) never bloat VRAM
                            for (TextTex old : textCache.values()) if (old != null && old.standalone && old.tex != null) old.tex.dispose();
                            textCache.clear();
                            textAtlas.dispose();
                            pos = textAtlas.pack(pm, outTex);
                        }
                        if (pos != null && outTex[0] != null) {
                            tt = new TextTex(outTex[0], pos[0], pos[1], pw, ph, false, m[0], sc, m[2]);
                            packed = true;
                        }
                    } catch (Throwable packEx) {
                        Gdx.app.error("MiniDayZ", "Text atlas pack fallback", packEx);
                    }
                }
                if (!packed) {
                    Texture tex = new Texture(pm, false);
                    tex.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
                    tt = new TextTex(tex, 0, 0, pw, ph, true, m[0], sc, m[2]);
                }
            } finally {
                pm.dispose();
                resumeBatchAfterUpload(wasOpen);
            }
            if (tt == null) return;
            textCache.put(key, tt);
        }

        float r = ((fontArgb >> 16) & 0xFF) / 255f;
        float g = ((fontArgb >> 8) & 0xFF) / 255f;
        float b = (fontArgb & 0xFF) / 255f;
        batch.setColor(r, g, b, finalA);
        float w = tt.tw / tt.scale;
        float h = tt.th / tt.scale;
        batch.draw(tt.tex, (float) (x - tt.padX), (float) (baselineY - tt.baselineOffset), w, h,
                tt.ox, tt.oy, tt.tw, tt.th, false, true);
    }

    public void dispose() {
        if (batchOpen) { batch.end(); batchOpen = false; }
        if (inFbo && layerFbo != null) {
            try { layerFbo.end(); } catch (Throwable ignored) { }
            inFbo = false;
        }
        if (layerFbo != null) { layerFbo.dispose(); layerFbo = null; fboW = fboH = 0; }
        if (whiteTex != null) { whiteTex.dispose(); whiteTex = null; }
        batch.dispose();
        spriteAtlas.dispose();
        spriteEntries.clear();
        for (Texture t : textures.values()) { if (t != null) t.dispose(); }
        textures.clear();
        textAtlas.dispose();
        for (TextTex tt : textCache.values()) { if (tt != null && tt.standalone && tt.tex != null) tt.tex.dispose(); }
        textCache.clear();
    }
}
