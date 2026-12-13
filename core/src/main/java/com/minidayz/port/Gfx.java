package com.minidayz.port;

/** Drawing backend (Android Canvas on device, Java2D in the desktop preview). */
public interface Gfx {
    int TILE_H = 1, TILE_V = 2, TILE_D = 4;
    int BLEND_NORMAL = 0, BLEND_ADDITIVE = 1, BLEND_COPY = 3, BLEND_DEST_OVER = 4,
            BLEND_SRC_IN = 5, BLEND_DEST_IN = 6, BLEND_SRC_OUT = 7, BLEND_DEST_OUT = 8,
            BLEND_SRC_ATOP = 9, BLEND_DEST_ATOP = 10;

    /** Draws a sub-rectangle of an image so that (hx,hy) of the w*h box sits at (x,y), rotated by angle (radians, clockwise). */
    void sprite(String file, int sx, int sy, int sw, int sh,
                double x, double y, double w, double h, double hx, double hy, double angle, double alpha);

    /** Draws one tile (axis aligned) with optional flips (TILE_* bit flags). */
    void tile(String file, int sx, int sy, int sw, int sh, double x, double y, double w, double h, int flags);

    /** Fills the rectangle with the image repeated, pattern origin at the rectangle's top-left corner. */
    void tiled(String file, double x, double y, double w, double h, double alpha);

    int imageWidth(String file);
    int imageHeight(String file);

    /** Call once per frame: screen size in pixels and device pixels per layout unit (1 unit = 1 dp). */
    void beginFrame(double screenWpx, double screenHpx, double unit);
    /** Starts a layer: layer point (cx,cy) is placed at the screen centre and drawn at the given scale. Balanced by popLayer(). */
    void pushLayer(double cx, double cy, double scale);
    void popLayer();
    /** Sets the active Construct 2 blend mode (BLEND_*). Resets to BLEND_NORMAL on each layer start. */
    void setBlendMode(int mode);
    /** Begins an off-screen RGBA layer texture ("Force own texture") cleared to transparent black; returns true if active (else falls back to pushLayer). */
    boolean beginLayerTexture(double cx, double cy, double scale);
    /** Composites the active off-screen layer texture onto the screen at layerAlpha (0..1) and pops the layer. */
    void endLayerTexture(double layerAlpha);

    // ---- text ----
    void setFont(String face, double sizePx, boolean bold, boolean italic, int argb);
    double measure(String s);
    /** Draws a string with its baseline at y. */
    void drawText(String s, double x, double baselineY, double alpha);

    // ---- WebGL / OpenGL ES shader effects ----
    /** Multiplies subsequent sprite/text RGB by (r,g,b) using the default SpriteBatch shader (zero shader switch). */
    default void setTint(double r, double g, double b) {}
    /** Activates the unified per-instance GLES shader (AdjustHSL, SetColor, Outline). */
    default void setShaderEffect(double hue, double sat, double lum,
                                 boolean setColor, double scR, double scG, double scB,
                                 double outR, double outG, double outB, double outW, boolean justOut) {}
    /** Resets tint to (1,1,1) and restores default SpriteBatch shader. */
    default void clearEffect() {}
    /** Begins full-frame post-process FBO capture (used only when layout Grayscale/Hit_effect > 0). */
    default boolean beginPostProcess() { return false; }
    /** Composites the post-process FBO onto the default framebuffer with Grayscale intensity (0..1). */
    default void endPostProcess(double grayscaleIntensity) {}
}
