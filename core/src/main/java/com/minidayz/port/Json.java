package com.minidayz.port;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Minimal, dependency-free JSON parser (works on Android and on a plain JVM). */
public final class Json {
    private final String s;
    private int p;

    private Json(String s) { this.s = s; }

    /** Parses the JSON object that starts at the first '{' of the text and ends at the last '}'. */
    public static Object parseEmbedded(String text) {
        int a = text.indexOf('{'), b = text.lastIndexOf('}');
        return new Json(text.substring(a, b + 1)).value();
    }

    private void ws() { while (p < s.length() && s.charAt(p) <= ' ') p++; }

    private Object value() {
        ws();
        char c = s.charAt(p);
        switch (c) {
            case '{': return object();
            case '[': return array();
            case '"': return string();
            case 't': p += 4; return Boolean.TRUE;
            case 'f': p += 5; return Boolean.FALSE;
            case 'n': p += 4; return null;
            default: return number();
        }
    }

    private Map<String, Object> object() {
        Map<String, Object> m = new HashMap<String, Object>();
        p++; ws();
        if (s.charAt(p) == '}') { p++; return m; }
        while (true) {
            ws(); String k = string(); ws(); p++; // ':'
            m.put(k, value()); ws();
            char c = s.charAt(p++);
            if (c == '}') return m;
        }
    }

    private List<Object> array() {
        List<Object> l = new ArrayList<Object>();
        p++; ws();
        if (s.charAt(p) == ']') { p++; return l; }
        while (true) {
            l.add(value()); ws();
            char c = s.charAt(p++);
            if (c == ']') return l;
        }
    }

    private String string() {
        p++; // opening quote
        StringBuilder sb = null; int start = p;
        while (true) {
            char c = s.charAt(p);
            if (c == '"') {
                String r = sb == null ? s.substring(start, p) : sb.append(s, start, p).toString();
                p++; return r;
            }
            if (c == '\\') {
                if (sb == null) sb = new StringBuilder();
                sb.append(s, start, p); p++;
                char e = s.charAt(p++);
                switch (e) {
                    case 'n': sb.append('\n'); break;
                    case 't': sb.append('\t'); break;
                    case 'r': sb.append('\r'); break;
                    case 'b': sb.append('\b'); break;
                    case 'f': sb.append('\f'); break;
                    case 'u': sb.append((char) Integer.parseInt(s.substring(p, p + 4), 16)); p += 4; break;
                    default: sb.append(e);
                }
                start = p;
            } else p++;
        }
    }

    private Double number() {
        int st = p;
        while (p < s.length()) {
            char c = s.charAt(p);
            if ((c >= '0' && c <= '9') || c == '-' || c == '+' || c == '.' || c == 'e' || c == 'E') p++; else break;
        }
        return Double.valueOf(s.substring(st, p));
    }
}
