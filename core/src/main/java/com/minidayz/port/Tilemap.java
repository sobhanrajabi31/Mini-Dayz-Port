package com.minidayz.port;

/** Tilemap plugin of Construct 2: tiles are ints (-1 = empty), the top bits are the flip flags; the map grows when the object is made larger. */
final class Tilemap {
    static final int ID_MASK = 0x1FFFFFFF, FLAGS_MASK = 0xE0000000, FLIP_H = 0x80000000, FLIP_V = 0x40000000, FLIP_D = 0x20000000;
    private Tilemap() { }

    /** Like maybeResizeTilemap(): when the object is larger than the map the map is extended with empty cells. */
    static void grow(GameData.Inst in) {
        if (in.tiles == null || in.tileW <= 0 || in.tileH <= 0) return;
        int cw = (int) Math.floor(in.w / in.tileW), ch = (int) Math.floor(in.h / in.tileH);
        if (cw <= in.mapW && ch <= in.mapH) return;
        int nw = Math.max(cw, in.mapW), nh = Math.max(ch, in.mapH);
        int[] t = new int[nw * nh]; java.util.Arrays.fill(t, -1);
        for (int y = 0; y < in.mapH; y++) System.arraycopy(in.tiles, y * in.mapW, t, y * nw, in.mapW);
        in.tiles = t; in.mapW = nw; in.mapH = nh;
    }
    static int get(GameData.Inst in, double x, double y) {
        int tx = (int) Math.floor(x), ty = (int) Math.floor(y);
        if (in.tiles == null || tx < 0 || ty < 0 || tx >= in.mapW || ty >= in.mapH) return -1;
        return in.tiles[ty * in.mapW + tx];
    }
    static void set(GameData.Inst in, double x, double y, int tile) {
        int tx = (int) Math.floor(x), ty = (int) Math.floor(y);
        if (in.tiles == null || tx < 0 || ty < 0 || tx >= in.mapW || ty >= in.mapH) return;
        in.tiles[ty * in.mapW + tx] = tile;
    }
    static int flags(int state) {
        switch (state) {
            case 1: return FLIP_H; case 2: return FLIP_V; case 3: return FLIP_H | FLIP_D; case 4: return FLIP_H | FLIP_V;
            case 5: return FLIP_V | FLIP_D; case 6: return FLIP_H | FLIP_V | FLIP_D; case 7: return FLIP_D; default: return 0;
        }
    }
    static void range(GameData.Inst in, double tx, double ty, double tw, double th, int tile, boolean erase) {
        int fx = (int) Math.floor(Math.max(tx, 0)), fy = (int) Math.floor(Math.max(ty, 0));
        int ex = (int) Math.floor(Math.min(tx + tw, in.mapW)), ey = (int) Math.floor(Math.min(ty + th, in.mapH));
        for (int y = fy; y < ey; y++) for (int x = fx; x < ex; x++) in.tiles[y * in.mapW + x] = erase ? -1 : tile;
    }
}
