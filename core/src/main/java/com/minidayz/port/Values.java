package com.minidayz.port;

/** Construct 2 style values: every value is a Double (numbers) or a String. */
public final class Values {
    private Values() {}
    public static double num(Object o) {
        if (o instanceof Double) return (Double) o;
        if (o instanceof Number) return ((Number) o).doubleValue();
        if (o instanceof Boolean) return ((Boolean) o) ? 1 : 0;
        if (o instanceof String) { try { return Double.parseDouble((String) o); } catch (NumberFormatException e) { return 0; } }
        return 0;
    }
    public static boolean isStr(Object o) { return o instanceof String; }
    public static String str(Object o) {
        if (o instanceof String) return (String) o;
        return numToStr(num(o));
    }
    /** Like JavaScript Number.toString for the values the game produces. */
    public static String numToStr(double d) {
        if (Double.isNaN(d)) return "NaN";
        if (Double.isInfinite(d)) return d > 0 ? "Infinity" : "-Infinity";
        if (d == Math.rint(d) && Math.abs(d) < 1e15) return Long.toString((long) d);
        return new java.math.BigDecimal(Double.toString(d)).stripTrailingZeros().toPlainString();
    }
    private static double parseJsNum(String s) {
        String t = s.trim();
        if (t.isEmpty()) return 0.0;
        try { return Double.parseDouble(t); } catch (NumberFormatException e) { return Double.NaN; }
    }
    public static boolean cmp(Object a, int op, Object b) {
        boolean aStr = a instanceof String, bStr = b instanceof String;
        if (aStr && bStr) {
            int c = ((String) a).compareTo((String) b);
            switch (op) { case 0: return c == 0; case 1: return c != 0; case 2: return c < 0; case 3: return c <= 0; case 4: return c > 0; default: return c >= 0; }
        }
        if (aStr || bStr) {
            if (op == 0 || op == 1) {
                int c = str(a).compareTo(str(b));
                return op == 0 ? c == 0 : c != 0;
            }
            // Exact JavaScript / Construct 2 relational coercion (<, <=, >, >=) between String and Number:
            // non-numeric strings (e.g. "Mismatch", "zero") become NaN so all relational checks return false.
            double x = aStr ? parseJsNum((String) a) : num(a);
            double y = bStr ? parseJsNum((String) b) : num(b);
            switch (op) { case 2: return x < y; case 3: return x <= y; case 4: return x > y; default: return x >= y; }
        }
        double x = num(a), y = num(b);
        switch (op) { case 0: return x == y; case 1: return x != y; case 2: return x < y; case 3: return x <= y; case 4: return x > y; default: return x >= y; }
    }
}
