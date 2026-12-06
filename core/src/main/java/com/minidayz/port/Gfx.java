package com.minidayz.port;

/** Drawing backend (Android Canvas on device, Java2D in the desktop preview). */
public interface Gfx {
    int TILE_H = 1, TILE_V = 2, TILE_D = 4;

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

    // ---- primitives & text ----
    void rect(double x, double y, double w, double h, int argb, double alpha);
    void setFont(String face, double sizePx, boolean bold, boolean italic, int argb);
    double measure(String s);
    /** Draws a string with its baseline at y. */
    void drawText(String s, double x, double baselineY, double alpha);
}
