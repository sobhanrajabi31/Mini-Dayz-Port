package com.minidayz.port;

import java.util.ArrayList;
import java.util.List;

/** Parses Construct 2 font strings / colours and does word wrapping + alignment. */
public final class TextLayout {
    public static int parseColor(String c) {
        if (c == null) return 0xFF000000;
        c = c.trim();
        try {
            if (c.startsWith("#")) {
                if (c.length() == 4) c = "#" + c.charAt(1) + c.charAt(1) + c.charAt(2) + c.charAt(2) + c.charAt(3) + c.charAt(3);
                return 0xFF000000 | Integer.parseInt(c.substring(1), 16);
            }
            if (c.startsWith("rgb")) {
                String[] p = c.substring(c.indexOf('(') + 1, c.indexOf(')')).split(",");
                return 0xFF000000 | (Integer.parseInt(p[0].trim()) << 16) | (Integer.parseInt(p[1].trim()) << 8) | Integer.parseInt(p[2].trim());
            }
        } catch (RuntimeException e) { /* fall through */ }
        return 0xFF000000;
    }

    /** Word-wrapped text size (width of the longest wrapped line, total wrapped height) matching Construct 2 TextWidth/TextHeight. */
    public static double[] estimate(GameData.Inst in) {
        if (in == null) return new double[]{0, 0};
        double pt = 12; boolean bold = false;
        if (in.font != null) for (String t : in.font.split(" ")) { if (t.endsWith("pt")) { try { pt = Double.parseDouble(t.substring(0, t.length() - 2)); } catch (RuntimeException e) { } break; } if (t.equals("bold")) bold = true; }
        double px = pt / 72.0 * 96.0;
        double lineH = Math.ceil(px) + 4 + in.lineOffset;
        Cache c = (Cache) in.textCache;
        if (c != null && c.w == in.w && c.text != null && c.text.equals(in.text) && c.font != null && c.font.equals(in.font) && c.lines != null) {
            double maxW = 0;
            if (c.widths != null) for (int k = 0; k < c.widths.length; k++) if (c.widths[k] > maxW) maxW = c.widths[k];
            return new double[]{ maxW, c.lines.size() * lineH };
        }
        double charW = px * (bold ? 0.60 : 0.56);
        double maxLineW = 0;
        int totalLines = 0;
        double boxW = in.w > 16 ? in.w : 1e9;
        String[] paras = (in.text == null ? "" : in.text).split("\n", -1);
        for (int pi = 0; pi < paras.length; pi++) {
            String[] words = paras[pi].split(" ", -1);
            double curW = 0;
            for (int wi = 0; wi < words.length; wi++) {
                double ww = words[wi].length() * charW;
                double sp = curW > 0 ? charW * 0.6 : 0;
                if (curW > 0 && curW + sp + ww > boxW) {
                    if (curW > maxLineW) maxLineW = curW;
                    totalLines++;
                    curW = ww;
                } else {
                    curW += sp + ww;
                }
            }
            if (curW > maxLineW) maxLineW = curW;
            totalLines++;
        }
        return new double[]{ maxLineW, Math.max(1, totalLines) * lineH };
    }
    /** Wrapped text of one Text object, cached until its text, font or width change (wrapping measures every word, so it must not run per frame). */
    private static final class Cache { String text, font, color; double w, px; String face; boolean bold, italic; int argb; List<String> lines; double[] widths; }
    /** Draws a Text object's text inside the box (x,y = top-left). */
    public static void draw(Gfx g, GameData.Inst in, double alpha, double left, double top) {
        if (in.text == null || in.text.length() == 0 || in.font == null) return;
        Cache c = (Cache) in.textCache;
        boolean fresh = c != null && c.w == in.w && c.text.equals(in.text) && c.font.equals(in.font) && (c.color == in.color || (c.color != null && c.color.equals(in.color)));
        if (!fresh) {
            c = new Cache(); c.text = in.text; c.font = in.font; c.color = in.color; c.w = in.w;
            String[] tok = in.font.split(" ");                          // font: "[italic|bold] 12pt Arial" (face may be quoted)
            double pt = 12; boolean seenSize = false; StringBuilder face = new StringBuilder();
            for (String t : tok) {
                if (t.endsWith("pt") && !seenSize) { try { pt = Double.parseDouble(t.substring(0, t.length() - 2)); seenSize = true; continue; } catch (RuntimeException e) { } }
                if (!seenSize) { if (t.equals("bold")) c.bold = true; else if (t.equals("italic")) c.italic = true; continue; }
                if (face.length() > 0) face.append(' ');
                face.append(t);
            }
            String f = face.toString().replace("\"", "").replace("'", "");
            c.face = f.length() == 0 ? "sans-serif" : f; c.px = pt / 72.0 * 96.0; c.argb = parseColor(in.color);
            g.setFont(c.face, c.px, c.bold, c.italic, c.argb);
            List<String> lines = new ArrayList<String>();
            for (String para : in.text.split("\n", -1)) {
                String[] words = para.split(" ", -1); StringBuilder cur = new StringBuilder();
                for (String w : words) {
                    String trial = cur.length() == 0 ? w : cur + " " + w;
                    if (cur.length() > 0 && g.measure(trial) > in.w) { lines.add(cur.toString()); cur = new StringBuilder(w); }
                    else { cur = new StringBuilder(trial); }
                }
                lines.add(cur.toString());
            }
            c.lines = lines; c.widths = new double[lines.size()];
            for (int k = 0; k < c.widths.length; k++) c.widths[k] = g.measure(lines.get(k));
            in.textCache = c;
        } else g.setFont(c.face, c.px, c.bold, c.italic, c.argb);
        double lineH = Math.ceil(c.px) + 4 + in.lineOffset;
        double total = c.lines.size() * lineH;
        double y = top + (in.valign == 1 ? (in.h - total) / 2 : in.valign == 2 ? in.h - total : 0);
        for (int k = 0; k < c.lines.size(); k++) {
            double wdt = c.widths[k];
            double x = left + (in.halign == 1 ? (in.w - wdt) / 2 : in.halign == 2 ? in.w - wdt : 0);
            g.drawText(c.lines.get(k), x, y + c.px * 0.85 + 2, alpha);
            y += lineH;
        }
    }
}
