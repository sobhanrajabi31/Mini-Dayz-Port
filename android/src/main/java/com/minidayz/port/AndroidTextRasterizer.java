package com.minidayz.port;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import com.badlogic.gdx.graphics.Pixmap;
import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.Map;

/** Uses Android's native Typeface/Paint for exact font metrics and crisp Unicode text textures. */
final class AndroidTextRasterizer {
    private static final int MAX_TEX_DIM = 2048;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Map<String, Typeface> faces = new HashMap<String, Typeface>();
    private final float rasterScale;

    AndroidTextRasterizer(float density) {
        this.rasterScale = Math.max(1f, Math.min(2.5f, density));
    }

    private Typeface typeface(String face, boolean bold, boolean italic) {
        int style = (bold ? Typeface.BOLD : 0) | (italic ? Typeface.ITALIC : 0);
        String key = face + "|" + style;
        Typeface tf = faces.get(key);
        if (tf == null) {
            tf = Typeface.create(face, style);
            faces.put(key, tf);
        }
        return tf;
    }

    synchronized double measure(String text, String face, double sizePx, boolean bold, boolean italic) {
        paint.setTypeface(typeface(face, bold, italic));
        paint.setTextSize((float) sizePx);
        return paint.measureText(text);
    }

    synchronized Pixmap rasterize(String text, String face, double sizePx, boolean bold, boolean italic, float[] outMetrics) {
        float sc = rasterScale;
        paint.setTypeface(typeface(face, bold, italic));
        paint.setTextSize((float) (sizePx * sc));
        paint.setColor(Color.WHITE);

        Paint.FontMetrics fm = paint.getFontMetrics();
        float padPx = 2f * sc;
        float textW = paint.measureText(text);
        int bw = Math.max(1, Math.min(MAX_TEX_DIM, (int) Math.ceil(textW + padPx * 2f)));
        int bh = Math.max(1, Math.min(MAX_TEX_DIM, (int) Math.ceil((-fm.top + fm.bottom) + 2f * sc)));

        Bitmap bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);
        float drawX = padPx;
        float baselinePx = -fm.top + sc;
        canvas.drawText(text, drawX, baselinePx, paint);

        int[] argb = new int[bw * bh];
        bmp.getPixels(argb, 0, bw, 0, 0, bw, bh);
        bmp.recycle();

        Pixmap pm = new Pixmap(bw, bh, Pixmap.Format.RGBA8888);
        ByteBuffer buf = pm.getPixels();
        buf.rewind();
        for (int i = 0; i < argb.length; i++) {
            int p = argb[i];
            buf.put((byte) ((p >> 16) & 0xFF));
            buf.put((byte) ((p >> 8) & 0xFF));
            buf.put((byte) (p & 0xFF));
            buf.put((byte) ((p >>> 24) & 0xFF));
        }
        buf.rewind();

        outMetrics[0] = baselinePx / sc;
        outMetrics[1] = sc;
        outMetrics[2] = padPx / sc;
        return pm;
    }
}
