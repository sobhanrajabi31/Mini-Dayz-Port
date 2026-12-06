package com.minidayz.port;

/** Draws one layout: Sprite, Tilemap, TiledBg, NinePatch and Text (particles / text boxes: later phases). */
public final class LayoutRenderer {
    public int drawn, skippedInvisible, unsupported;
    public final int[] unsupportedByPlugin = new int[32];
    /**
     * @param scrollX,scrollY world point at the centre of the screen (the layout "scroll")
     * @param layoutScale     layout zoom (1 = normal); each layer applies its own zoom rate to it
     */
    public void draw(GameData d, GameData.Layout layout, Gfx g, double scrollX, double scrollY,
                     double screenWpx, double screenHpx, double unit, double layoutScale) {
        drawn = skippedInvisible = unsupported = 0;
        java.util.Arrays.fill(unsupportedByPlugin, 0);
        g.beginFrame(screenWpx, screenHpx, unit);
        double ox = d.designW / 2.0, oy = d.designH / 2.0;      // Construct 2 parallax origin
        GameData.Inst openList = null;
        double olCx = 0, olCy = 0, olS = 1, olVl = 0, olVt = 0, olVr = 0, olVb = 0;
        for (GameData.Layer ly : layout.layers) {
            if (!ly.visible) continue;
            double cx = (scrollX - ox) * ly.parallaxX + ox;      // layer centre in layer coordinates
            double cy = (scrollY - oy) * ly.parallaxY + oy;
            double s = ((layoutScale - 1) * ly.zoomRate + 1) * (ly.scale > 0 ? ly.scale : 1);      // layers with zoom rate 0 (UI) ignore the zoom; layer scale = SetLayerScale
            g.pushLayer(cx, cy, s);
            double hw = screenWpx / unit / s / 2, hh = screenHpx / unit / s / 2;
            double vl = cx - hw, vt = cy - hh, vr = cx + hw, vb = cy + hh;
            for (GameData.Inst in : ly.insts) {
                drawInst(in, ly, g, vl, vt, vr, vb);
                if (in.type.plugin == GameData.P_LIST && !in.dead && in.visible && in.listOpen && in.listItems != null && !in.listItems.isEmpty()) {
                    openList = in; olCx = cx; olCy = cy; olS = s; olVl = vl; olVt = vt; olVr = vr; olVb = vb;
                }
            }
            g.popLayer();
        }
        // Render open List dropdown popup above all layers so it is never occluded by sibling buttons or text
        if (openList != null) {
            g.pushLayer(olCx, olCy, olS);
            drawListPopup(g, openList, olVl, olVt, olVr, olVb);
            g.popLayer();
        }
    }

    /** Returns {x, y, w, h} of the closed dropdown box in layer coordinates (expanded slightly vertically for comfortable touch). */
    public static double[] listBoxBounds(GameData.Inst in) {
        double left = in.x - in.hx * in.w;
        double top = in.y - in.hy * in.h;
        double bw = Math.max(in.w, 140.0);
        double bh = Math.max(in.h, 34.0);
        double by = top + (in.h - bh) * 0.5;
        return new double[]{ left, by, bw, bh };
    }

    /** Returns {x, y, w, h, rowH} of the expanded dropdown popup clamped safely inside the viewport above the bottom bar. */
    public static double[] listPopupBounds(GameData.Inst in, double vl, double vt, double vr, double vb) {
        double[] box = listBoxBounds(in);
        int n = in.listItems == null ? 0 : in.listItems.size();
        double safeTop = vt + 8.0;
        double safeBot = vb - 52.0;
        double availH = Math.max(120.0, safeBot - safeTop);
        double rowH = Math.max(22.0, Math.min(30.0, (availH - 8.0) / Math.max(1, n)));
        double popW = Math.max(box[2], 210.0);
        double popH = n * rowH + 6.0;
        double popX = Math.max(vl + 8.0, Math.min(vr - popW - 8.0, box[0]));
        double popY = box[1] + box[3] + 3.0;
        if (popY + popH > safeBot) popY = Math.max(safeTop, safeBot - popH);
        return new double[]{ popX, popY, popW, popH, rowH };
    }

    private static void drawListBox(Gfx g, GameData.Inst in, double alpha) {
        double[] b = listBoxBounds(in);
        double x = b[0], y = b[1], w = b[2], h = b[3];
        // Border + dark wood/charcoal fill matching Mini DAYZ UI palette
        g.rect(x - 1.5, y - 1.5, w + 3.0, h + 3.0, in.listOpen ? 0xFFE0C070 : 0xFF8C7A62, alpha);
        g.rect(x, y, w, h, 0xEE1F1B17, alpha);
        // Right chevron button strip
        double chevW = 26.0;
        g.rect(x + w - chevW, y, chevW, h, 0xFF2F2821, alpha);
        g.setFont("sans-serif", 13.0, true, false, 0xFFE5C878);
        String arrow = in.listOpen ? "▲" : "▼";
        double aw = g.measure(arrow);
        g.drawText(arrow, x + w - chevW + (chevW - aw) * 0.5, y + h * 0.5 + 4.5, alpha);
        // Selected item label
        String label = "";
        if (in.listItems != null && in.listSel >= 0 && in.listSel < in.listItems.size()) {
            label = in.listItems.get(in.listSel);
        } else if (in.listItems != null && !in.listItems.isEmpty()) {
            label = in.listItems.get(0);
        }
        if (!label.isEmpty()) {
            g.setFont("sans-serif", 13.5, false, false, 0xFFF2EDE4);
            double maxTw = Math.max(20.0, w - chevW - 14.0);
            String shown = label;
            while (shown.length() > 3 && g.measure(shown) > maxTw) shown = shown.substring(0, shown.length() - 1);
            if (!shown.equals(label) && shown.length() > 2) shown = shown.substring(0, shown.length() - 1) + "…";
            g.drawText(shown, x + 9.0, y + h * 0.5 + 4.8, alpha);
        }
    }

    private static void drawListPopup(Gfx g, GameData.Inst in, double vl, double vt, double vr, double vb) {
        if (in.listItems == null || in.listItems.isEmpty()) return;
        double[] p = listPopupBounds(in, vl, vt, vr, vb);
        double x = p[0], y = p[1], w = p[2], h = p[3], rowH = p[4];
        // Subtle dim backdrop shadow & crisp border
        g.rect(x - 2.0, y - 2.0, w + 4.0, h + 4.0, 0xFFB89E68, 0.96);
        g.rect(x, y, w, h, 0xFA181512, 0.98);
        double fontPx = rowH >= 27.0 ? 13.5 : 12.0;
        for (int k = 0; k < in.listItems.size(); k++) {
            double ry = y + 3.0 + k * rowH;
            boolean sel = (k == in.listSel);
            if (sel) g.rect(x + 2.0, ry, w - 4.0, rowH, 0xFF3E5233, 1.0);
            else if ((k & 1) == 1) g.rect(x + 2.0, ry, w - 4.0, rowH, 0xFF201C18, 0.85);
            if (k > 0) g.rect(x + 6.0, ry, w - 12.0, 1.0, 0x44FFFFFF, 0.5);
            String txt = in.listItems.get(k);
            if (txt == null) txt = "";
            g.setFont("sans-serif", fontPx, sel, false, sel ? 0xFFFFFFFF : 0xFFDCD6CC);
            double maxTw = Math.max(20.0, w - 18.0);
            String shown = txt;
            while (shown.length() > 3 && g.measure(shown) > maxTw) shown = shown.substring(0, shown.length() - 1);
            if (!shown.equals(txt) && shown.length() > 2) shown = shown.substring(0, shown.length() - 1) + "…";
            g.drawText(shown, x + 10.0, ry + rowH * 0.5 + fontPx * 0.34, 1.0);
        }
    }

    private static void drawSpriteFont(Gfx g, GameData.Inst in, double alpha, double left, double top) {
        if (in.type.tex == null || in.text == null || in.text.isEmpty() || in.sfCharW <= 0 || in.sfCharH <= 0 || in.sfCharset == null || in.sfCharset.isEmpty()) return;
        String tex = in.type.tex;
        double hue = in.sfHueShift;
        // Preserve warm orange tint on t746 heat counter across Save/Load even if hueShift wasn't persisted
        if (hue == 0 && in.type.index == 746 && in.text.startsWith("+")) hue = 50.0;
        if (Math.abs(hue) >= 5.0) tex = tex + "#hue" + Math.round(hue);
        int iw = g.imageWidth(tex);
        if (iw <= 0) return;
        int cols = Math.max(1, iw / in.sfCharW);
        double sc = in.sfScale > 0 ? in.sfScale : 1.0;
        double cw = in.sfCharW * sc;
        double ch = in.sfCharH * sc;
        double sp = in.sfCharSpace * sc;
        double step = cw + sp;
        double lineH = ch + in.sfLineH;
        String[] lines = in.text.split("\n", -1);
        double totalH = lines.length * lineH;
        double y = top + (in.valign == 1 ? (in.h - totalH) * 0.5 : in.valign == 2 ? (in.h - totalH) : 0.0);
        for (int li = 0; li < lines.length; li++) {
            String ln = lines[li];
            int len = ln.length();
            if (len > 0) {
                double lineW = len * cw + (len - 1) * sp;
                double x = left + (in.halign == 1 ? (in.w - lineW) * 0.5 : in.halign == 2 ? (in.w - lineW) : 0.0);
                for (int ci = 0; ci < len; ci++) {
                    int idx = in.sfCharset.indexOf(ln.charAt(ci));
                    if (idx >= 0) {
                        int sx = (idx % cols) * in.sfCharW;
                        int sy = (idx / cols) * in.sfCharH;
                        g.sprite(tex, sx, sy, in.sfCharW, in.sfCharH, x, y, cw, ch, 0, 0, 0, alpha);
                    }
                    x += step;
                }
            }
            y += lineH;
        }
    }

    /** Draws one nine-patch piece; zero-sized pieces are skipped. */
    private static void piece(Gfx g, String tex, int sx, int sy, int sw, int sh, double x, double y, double w, double h, double alpha) {
        if (sw <= 0 || sh <= 0 || w <= 0 || h <= 0) return;
        g.sprite(tex, sx, sy, sw, sh, x, y, w, h, 0, 0, 0, alpha);
    }

    private void drawInst(GameData.Inst in, GameData.Layer ly, Gfx g, double vl, double vt, double vr, double vb) {
        GameData.Type t = in.type; double alpha = in.opacity * ly.opacity;
        double left = in.x - in.hx * in.w, top = in.y - in.hy * in.h;
        if (t.plugin != GameData.P_TILEMAP) {                                // cheap rejection before any drawing / text wrapping work
            if (alpha <= 0.003) return;
            double r = Math.abs(in.w) + Math.abs(in.h);
            if (in.x + r < vl || in.x - r > vr || in.y + r < vt || in.y - r > vb) return;
        }
        switch (t.plugin) {
            case GameData.P_SPRITE: {
                if (!in.visible) { skippedInvisible++; return; }
                java.util.List<GameData.Frame> frames = in.anim != null && t.anims.containsKey(in.anim) ? t.anims.get(in.anim) : t.firstAnim;
                if (frames == null || frames.isEmpty()) return;
                GameData.Frame f = frames.get(Math.max(0, Math.min(in.frame, frames.size() - 1)));
                g.sprite(f.file, f.ox, f.oy, f.w, f.h, in.x, in.y, in.w, in.h, in.hx, in.hy, in.angle, alpha);
                drawn++; return;
            }
            case GameData.P_TILEMAP: {
                if (!in.visible || in.tiles == null || t.tex == null || in.tileW <= 0 || in.tileH <= 0 || in.w <= 0 || in.h <= 0) return;
                int iw = g.imageWidth(t.tex), ih = g.imageHeight(t.tex);
                int cols = (iw - in.tileXOff + in.tileXSp) / (in.tileW + in.tileXSp);
                if (cols <= 0) return;
                double cl = Math.max(vl, left), cr = Math.min(vr, left + in.w);
                double ct = Math.max(vt, top),  cb = Math.min(vb, top + in.h);
                if (cr <= cl || cb <= ct) return;
                int maxTx = Math.min(in.mapW - 1, (int) Math.ceil(in.w / in.tileW) - 1);
                int maxTy = Math.min(in.mapH - 1, (int) Math.ceil(in.h / in.tileH) - 1);
                int x0 = Math.max(0, (int) Math.floor((cl - left) / in.tileW)), x1 = Math.min(maxTx, (int) Math.floor((cr - 1e-6 - left) / in.tileW));
                int y0 = Math.max(0, (int) Math.floor((ct - top) / in.tileH)),  y1 = Math.min(maxTy, (int) Math.floor((cb - 1e-6 - top) / in.tileH));
                double rightBound = left + in.w, bottomBound = top + in.h;
                for (int ty = y0; ty <= y1; ty++) for (int tx = x0; tx <= x1; tx++) {
                    int id = in.tiles[ty * in.mapW + tx];
                    if (id == -1) continue;
                    int idx = id & 0x1FFFFFFF;
                    int sx = in.tileXOff + (idx % cols) * (in.tileW + in.tileXSp), sy = in.tileYOff + (idx / cols) * (in.tileH + in.tileYSp);
                    int fl = ((id & 0x80000000) != 0 ? Gfx.TILE_H : 0) | ((id & 0x40000000) != 0 ? Gfx.TILE_V : 0) | ((id & 0x20000000) != 0 ? Gfx.TILE_D : 0);
                    double dx = left + tx * in.tileW, dy = top + ty * in.tileH;
                    double dw = Math.min(in.tileW, rightBound - dx), dh = Math.min(in.tileH, bottomBound - dy);
                    if (dw <= 0 || dh <= 0) continue;
                    int sw = dw < in.tileW ? Math.max(1, (int) Math.round(in.tileW * (dw / in.tileW))) : in.tileW;
                    int sh = dh < in.tileH ? Math.max(1, (int) Math.round(in.tileH * (dh / in.tileH))) : in.tileH;
                    g.tile(t.tex, sx, sy, sw, sh, dx, dy, dw, dh, fl);
                }
                drawn++; return;
            }
            case GameData.P_TILEDBG:
                if (!in.visible || t.tex == null) { skippedInvisible++; return; }
                g.tiled(t.tex, left, top, in.w, in.h, alpha); drawn++; return;
            case GameData.P_NINEPATCH: {
                if (!in.visible || t.tex == null) { skippedInvisible++; return; }
                int iw = g.imageWidth(t.tex), ih = g.imageHeight(t.tex);
                int l = in.mL, r = in.mR, tp = in.mT, b = in.mB;
                double cw = in.w - l - r, ch = in.h - tp - b;
                if (cw < 0 || ch < 0) return;
                int mw = iw - l - r, mh = ih - tp - b;
                piece(g, t.tex, 0, 0, l, tp, left, top, l, tp, alpha);
                piece(g, t.tex, iw - r, 0, r, tp, left + in.w - r, top, r, tp, alpha);
                piece(g, t.tex, 0, ih - b, l, b, left, top + in.h - b, l, b, alpha);
                piece(g, t.tex, iw - r, ih - b, r, b, left + in.w - r, top + in.h - b, r, b, alpha);
                if (mw > 0) {
                    piece(g, t.tex, l, 0, mw, tp, left + l, top, cw, tp, alpha);
                    piece(g, t.tex, l, ih - b, mw, b, left + l, top + in.h - b, cw, b, alpha);
                }
                if (mh > 0) {
                    piece(g, t.tex, 0, tp, l, mh, left, top + tp, l, ch, alpha);
                    piece(g, t.tex, iw - r, tp, r, mh, left + in.w - r, top + tp, r, ch, alpha);
                }
                if (mw > 0 && mh > 0) piece(g, t.tex, l, tp, mw, mh, left + l, top + tp, cw, ch, alpha);
                drawn++; return;
            }
            case GameData.P_TEXT:
                if (!in.visible) { skippedInvisible++; return; }
                TextLayout.draw(g, in, alpha, left, top); drawn++; return;
            case GameData.P_SPRITEFONT:
                if (!in.visible) { skippedInvisible++; return; }
                drawSpriteFont(g, in, alpha, left, top); drawn++; return;
            case GameData.P_LIST:
                if (!in.visible) { skippedInvisible++; return; }
                drawListBox(g, in, alpha); drawn++; return;
            default:
                unsupported++; unsupportedByPlugin[t.plugin]++;
        }
    }
}
