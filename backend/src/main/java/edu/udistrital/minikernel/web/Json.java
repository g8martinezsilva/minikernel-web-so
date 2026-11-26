package edu.udistrital.minikernel.web;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** JSON minimo (sin dependencias): serializa mapas/listas y parsea objetos planos. */
public final class Json {
    private Json() { }

    public static String write(Object o) { StringBuilder sb = new StringBuilder(); w(sb, o); return sb.toString(); }

    private static void w(StringBuilder sb, Object o) {
        if (o == null) sb.append("null");
        else if (o instanceof String || o instanceof Enum) str(sb, o.toString());
        else if (o instanceof Number || o instanceof Boolean) sb.append(o);
        else if (o instanceof Map) {
            sb.append('{'); boolean first = true;
            for (Map.Entry<?, ?> e : ((Map<?, ?>) o).entrySet()) {
                if (!first) sb.append(',');
                first = false; str(sb, String.valueOf(e.getKey())); sb.append(':'); w(sb, e.getValue());
            }
            sb.append('}');
        } else if (o instanceof Collection) {
            sb.append('['); boolean first = true;
            for (Object x : (Collection<?>) o) { if (!first) sb.append(','); first = false; w(sb, x); }
            sb.append(']');
        } else if (o instanceof int[]) {
            List<Object> l = new ArrayList<>();
            for (int x : (int[]) o) l.add(x);
            w(sb, l);
        } else if (o instanceof Object[]) {
            List<Object> l = new ArrayList<>();
            for (Object x : (Object[]) o) l.add(x);
            w(sb, l);
        } else str(sb, o.toString());
    }

    private static void str(StringBuilder sb, String s) {
        sb.append('"');
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"': sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                default:
                    if (c < 0x20) sb.append(String.format("\\u%04x", (int) c)); else sb.append(c);
            }
        }
        sb.append('"');
    }

    /** Parsea un objeto JSON plano {"k": "texto" | numero | true | false | null}. */
    public static Map<String, Object> parseFlat(String s) {
        Map<String, Object> m = new LinkedHashMap<>();
        if (s == null) return m;
        int[] i = {0};
        skip(s, i);
        if (i[0] >= s.length() || s.charAt(i[0]) != '{') return m;
        i[0]++;
        while (true) {
            skip(s, i);
            if (i[0] >= s.length() || s.charAt(i[0]) == '}') break;
            String k = readStr(s, i);
            skip(s, i);
            if (i[0] < s.length() && s.charAt(i[0]) == ':') i[0]++;
            skip(s, i);
            m.put(k, readVal(s, i));
            skip(s, i);
            if (i[0] < s.length() && s.charAt(i[0]) == ',') i[0]++;
        }
        return m;
    }

    private static void skip(String s, int[] i) { while (i[0] < s.length() && Character.isWhitespace(s.charAt(i[0]))) i[0]++; }

    private static String readStr(String s, int[] i) {
        StringBuilder sb = new StringBuilder();
        if (i[0] >= s.length() || s.charAt(i[0]) != '"') return "";
        i[0]++;
        while (i[0] < s.length() && s.charAt(i[0]) != '"') {
            char c = s.charAt(i[0]++);
            if (c == '\\' && i[0] < s.length()) {
                char n = s.charAt(i[0]++);
                switch (n) {
                    case 'n': sb.append('\n'); break;
                    case 't': sb.append('\t'); break;
                    case 'r': sb.append('\r'); break;
                    case 'u':
                        sb.append((char) Integer.parseInt(s.substring(i[0], i[0] + 4), 16)); i[0] += 4; break;
                    default: sb.append(n);
                }
            } else sb.append(c);
        }
        i[0]++;
        return sb.toString();
    }

    private static Object readVal(String s, int[] i) {
        if (i[0] >= s.length()) return null;
        if (s.charAt(i[0]) == '"') return readStr(s, i);
        int st = i[0];
        while (i[0] < s.length() && ",}".indexOf(s.charAt(i[0])) < 0) i[0]++;
        String t = s.substring(st, i[0]).trim();
        if (t.equals("true")) return Boolean.TRUE;
        if (t.equals("false")) return Boolean.FALSE;
        if (t.equals("null")) return null;
        try { return Long.parseLong(t); } catch (NumberFormatException e) { return t; }
    }
}
