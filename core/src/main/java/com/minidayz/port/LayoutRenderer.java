package com.minidayz.port;

/** Draws one layout: Sprite, Tilemap, TiledBg, NinePatch, Text, SpriteFont2 and Particles. */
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
        double layoutGray = 0.0;
        if (layout.effectKinds != null && layout.effectEnabled != null && layout.effectParams != null) {
            for (int k = 0; k < layout.effectKinds.length; k++) {
                if (layout.effectKinds[k] == GameData.EFF_GRAYSCALE && layout.effectEnabled[k]
                        && layout.effectParams[k] != null && layout.effectParams[k].length > 0) {
                    double v = Math.max(0.0, Math.min(1.0, layout.effectParams[k][0]));
                    layoutGray = 1.0 - (1.0 - layoutGray) * (1.0 - v);
                }
            }
        }
        boolean usingPost = layoutGray > 0.005 && g.beginPostProcess();
        double ox = d.designW / 2.0, oy = d.designH / 2.0;      // Construct 2 parallax origin
        boolean openDirect = false;
        double openCx = 0, openCy = 0, openS = -1;
        int activeBlend = Gfx.BLEND_NORMAL;
        for (int li = 0, ln = layout.layers.size(); li < ln; li++) {
            GameData.Layer ly = layout.layers.get(li);
            if (!ly.visible || ly.opacity <= 0.003) continue;
            double cx = (scrollX - ox) * ly.parallaxX + ox;      // layer centre in layer coordinates
            double cy = (scrollY - oy) * ly.parallaxY + oy;
            double s = ((layoutScale - 1) * ly.zoomRate + 1) * (ly.scale > 0 ? ly.scale : 1);      // layers with zoom rate 0 (UI) ignore the zoom; layer scale = SetLayerScale
            double hw = screenWpx / unit / s / 2, hh = screenHpx / unit / s / 2;
            double vl = cx - hw, vt = cy - hh, vr = cx + hw, vb = cy + hh;

            boolean anyDrawable = false;
            boolean hasOnScreenDstMask = false;
            for (int k = 0, n = ly.insts.size(); k < n; k++) {
                GameData.Inst in = ly.insts.get(k);
                if (!in.visible || in.opacity <= 0.003) continue;
                if (in.type.plugin != GameData.P_TILEMAP && in.type.plugin != GameData.P_PARTICLES) {
                    double r = Math.abs(in.w) + Math.abs(in.h);
                    if (in.x + r < vl || in.x - r > vr || in.y + r < vt || in.y - r > vb) continue;
                }
                anyDrawable = true;
                int bm = in.blendMode;
                if (bm == Gfx.BLEND_DEST_OUT || bm == Gfx.BLEND_DEST_IN
                        || bm == Gfx.BLEND_SRC_IN || bm == Gfx.BLEND_SRC_OUT
                        || bm == Gfx.BLEND_SRC_ATOP || bm == Gfx.BLEND_DEST_ATOP) {
                    hasOnScreenDstMask = true;
                }
            }
            if (!anyDrawable) continue;

            boolean wantFbo = ly.forceOwnTexture || hasOnScreenDstMask;
            if (wantFbo) {
                if (openDirect) {
                    if (activeBlend != Gfx.BLEND_NORMAL) { g.setBlendMode(Gfx.BLEND_NORMAL); activeBlend = Gfx.BLEND_NORMAL; }
                    g.popLayer();
                    openDirect = false;
                }
                boolean usingFbo = g.beginLayerTexture(cx, cy, s);
                double layerAlphaMul = usingFbo ? 1.0 : ly.opacity;
                int fboBlend = Gfx.BLEND_NORMAL;
                for (int k = 0, n = ly.insts.size(); k < n; k++) {
                    GameData.Inst in = ly.insts.get(k);
                    if (!usingFbo && (in.blendMode == Gfx.BLEND_DEST_OUT || in.blendMode == Gfx.BLEND_DEST_IN)) continue;
                    if (in.blendMode != fboBlend) {
                        g.setBlendMode(in.blendMode);
                        fboBlend = in.blendMode;
                    }
                    drawInst(in, layerAlphaMul, g, vl, vt, vr, vb, fboBlend);
                }
                if (fboBlend != Gfx.BLEND_NORMAL) g.setBlendMode(Gfx.BLEND_NORMAL);
                if (usingFbo) g.endLayerTexture(ly.opacity);
                else g.popLayer();
            } else {
                // Coalesce consecutive non-FBO layers sharing identical camera (cx, cy, s) into one SpriteBatch pass
                if (!openDirect || openCx != cx || openCy != cy || openS != s) {
                    if (openDirect) {
                        if (activeBlend != Gfx.BLEND_NORMAL) { g.setBlendMode(Gfx.BLEND_NORMAL); activeBlend = Gfx.BLEND_NORMAL; }
                        g.popLayer();
                    }
                    g.pushLayer(cx, cy, s);
                    openDirect = true; openCx = cx; openCy = cy; openS = s;
                    activeBlend = Gfx.BLEND_NORMAL;
                }
                double layerAlphaMul = ly.opacity;
                for (int k = 0, n = ly.insts.size(); k < n; k++) {
                    GameData.Inst in = ly.insts.get(k);
                    if (in.blendMode == Gfx.BLEND_DEST_OUT || in.blendMode == Gfx.BLEND_DEST_IN) continue;
                    if (in.blendMode != activeBlend) {
                        g.setBlendMode(in.blendMode);
                        activeBlend = in.blendMode;
                    }
                    drawInst(in, layerAlphaMul, g, vl, vt, vr, vb, activeBlend);
                }
            }
        }
        if (openDirect) {
            if (activeBlend != Gfx.BLEND_NORMAL) g.setBlendMode(Gfx.BLEND_NORMAL);
            g.popLayer();
        }
        if (usingPost) g.endPostProcess(layoutGray);
    }

    private static void drawSpriteFont(Gfx g, GameData.Inst in, double alpha, double left, double top) {
        if (in.type.tex == null || in.text == null || in.text.isEmpty() || in.sfCharW <= 0 || in.sfCharH <= 0 || in.sfCharset == null || in.sfCharset.isEmpty()) return;
        String tex = in.type.tex;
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

    private void drawInst(GameData.Inst in, double layerAlphaMul, Gfx g, double vl, double vt, double vr, double vb, int layerBlend) {
        GameData.Type t = in.type; double alpha = in.opacity * layerAlphaMul;
        double left = in.x - in.hx * in.w, top = in.y - in.hy * in.h;
        if (t.plugin != GameData.P_TILEMAP && t.plugin != GameData.P_PARTICLES) { // cheap rejection before any drawing / text wrapping work
            if (alpha <= 0.003) return;
            double r = Math.abs(in.w) + Math.abs(in.h);
            if (in.x + r < vl || in.x - r > vr || in.y + r < vt || in.y - r > vb) return;
        }
        boolean hasTint = false, hasShader = false, overlayGlow = false;
        if (in.effEnabled != null || t.index == 746) {
            double tintR = 1.0, tintG = 1.0, tintB = 1.0;
            double hue = 0.0, sat = 1.0, lum = 1.0;
            boolean hasSetColor = false;
            double scR = 1.0, scG = 1.0, scB = 1.0;
            double outR = 0.0, outG = 0.0, outB = 0.0, outW = 0.0;
            boolean justOut = false;
            if (in.effEnabled != null && in.effParams != null && t.effectKinds != null) {
                for (int ei = 0; ei < t.effectKinds.length && ei < in.effEnabled.length; ei++) {
                    if (!in.effEnabled[ei]) continue;
                    double[] p = in.effParams[ei];
                    if (p == null) continue;
                    switch (t.effectKinds[ei]) {
                        case GameData.EFF_TINT:
                            if (p.length >= 3) {
                                tintR *= Math.max(0.0, Math.min(2.0, p[0]));
                                tintG *= Math.max(0.0, Math.min(2.0, p[1]));
                                tintB *= Math.max(0.0, Math.min(2.0, p[2]));
                            }
                            break;
                        case GameData.EFF_HSL:
                            if (p.length >= 3) {
                                hue += p[0];
                                sat *= p[1];
                                lum *= p[2];
                            }
                            break;
                        case GameData.EFF_SETCOLOR:
                            if (p.length >= 3) {
                                hasSetColor = true;
                                scR = Math.max(0.0, Math.min(1.0, p[0]));
                                scG = Math.max(0.0, Math.min(1.0, p[1]));
                                scB = Math.max(0.0, Math.min(1.0, p[2]));
                            }
                            break;
                        case GameData.EFF_OUTLINE:
                            if (p.length >= 5 && p[3] > 0.01) {
                                outR = p[0]; outG = p[1]; outB = p[2];
                                outW = p[3]; justOut = p[4] >= 0.5;
                            }
                            break;
                        case GameData.EFF_OVERLAY:
                            if (in.blendMode == Gfx.BLEND_NORMAL) overlayGlow = true;
                            break;
                        default: break;
                    }
                }
            }
            if (t.index == 746 && Math.abs(hue) < 0.001) {
                if (Math.abs(in.sfHueShift) >= 5.0) hue = in.sfHueShift / 100.0;
                else if (in.text != null && in.text.startsWith("+")) hue = 0.50;
            }
            hasTint = Math.abs(tintR - 1.0) > 0.004 || Math.abs(tintG - 1.0) > 0.004 || Math.abs(tintB - 1.0) > 0.004;
            hasShader = Math.abs(hue) > 0.002 || Math.abs(sat - 1.0) > 0.004 || Math.abs(lum - 1.0) > 0.004
                    || hasSetColor || outW > 0.01;
            if (hasTint) g.setTint(tintR, tintG, tintB);
            if (hasShader) g.setShaderEffect(hue, sat, lum, hasSetColor, scR, scG, scB, outR, outG, outB, outW, justOut);
            if (overlayGlow) {
                g.setBlendMode(Gfx.BLEND_ADDITIVE);
                alpha *= 0.45;
            }
        }
        try {
            drawInstBody(in, alpha, g, vl, vt, vr, vb, left, top);
        } finally {
            if (overlayGlow) g.setBlendMode(layerBlend);
            if (hasTint || hasShader) g.clearEffect();
        }
    }

    private void drawInstBody(GameData.Inst in, double alpha, Gfx g, double vl, double vt, double vr, double vb, double left, double top) {
        GameData.Type t = in.type;
        switch (t.plugin) {
            case GameData.P_SPRITE: {
                if (!in.visible) { skippedInvisible++; return; }
                java.util.List<GameData.Frame> frames;
                if (in.anim != null) {
                    if (in.acache == in.anim && in.afr != null) frames = in.afr;
                    else {
                        frames = t.anims.get(in.anim);
                        if (frames != null) { in.acache = in.anim; in.afr = frames; in.aap = t.animProps.get(in.anim); }
                        else frames = t.firstAnim;
                    }
                } else {
                    frames = t.firstAnim;
                }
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
            case GameData.P_PARTICLES: {
                if (!in.visible || alpha <= 0.003 || t.tex == null) { skippedInvisible++; return; }
                GameData.ParticleSystem ps = in.partSys;
                if (ps == null || ps.count <= 0) return;
                if (ps.boxR < vl || ps.boxL > vr || ps.boxB < vt || ps.boxT > vb) return;
                int iw = g.imageWidth(t.tex), ih = g.imageHeight(t.tex);
                if (iw <= 0 || ih <= 0) return;
                for (int k = 0, n = ps.count; k < n; k++) {
                    double sz = ps.psize[k];
                    if (sz < 1.0) continue;
                    double px = ps.px[k], py = ps.py[k], hs = sz * 0.5;
                    if (px + hs < vl || px - hs > vr || py + hs < vt || py - hs > vb) continue;
                    double curOp = alpha * ps.popacity[k];
                    if (ps.destroyMode == 0 && ps.timeout > 0.0) curOp *= Math.max(0.0, 1.0 - ps.page[k] / ps.timeout);
                    if (curOp <= 0.003) continue;
                    g.sprite(t.tex, 0, 0, iw, ih, px, py, sz, sz, 0.5, 0.5, 0.0, curOp);
                }
                drawn++; return;
            }
            default:
                unsupported++; unsupportedByPlugin[t.plugin]++;
        }
    }
}
