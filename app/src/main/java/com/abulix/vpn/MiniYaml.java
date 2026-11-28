package com.abulix.vpn;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** پارسر کوچک YAML (فقط به اندازه‌ی لازم برای بخش proxies فایل‌های Clash) */
final class MiniYaml {
    private final List<String> ls = new ArrayList<>();
    private final List<Integer> ind = new ArrayList<>();
    private int p = 0;

    static Object parse(String text) {
        MiniYaml y = new MiniYaml();
        for (String raw : text.split("\\r?\\n")) {
            String s = stripComment(raw.replace("\t", "  "));
            String t = s.trim();
            if (t.isEmpty() || t.equals("---") || t.equals("...")) continue;
            int i = 0;
            while (i < s.length() && s.charAt(i) == ' ') i++;
            y.ls.add(t);
            y.ind.add(i);
        }
        if (y.ls.isEmpty()) return null;
        return y.node(y.ind.get(0));
    }

    private static String stripComment(String s) {
        boolean sq = false, dq = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\'' && !dq) sq = !sq;
            else if (c == '"' && !sq) dq = !dq;
            else if (c == '#' && !sq && !dq && (i == 0 || Character.isWhitespace(s.charAt(i - 1)))) return s.substring(0, i);
        }
        return s;
    }

    private boolean isDash(String c) { return c.equals("-") || c.startsWith("- "); }

    private Object node(int indent) {
        String c = ls.get(p);
        return isDash(c) ? seq(indent) : map(indent);
    }

    private Object seq(int indent) {
        List<Object> list = new ArrayList<>();
        while (p < ls.size() && ind.get(p) == indent && isDash(ls.get(p))) {
            String c = ls.get(p);
            int off = 1;
            while (off < c.length() && c.charAt(off) == ' ') off++;
            String rest = c.substring(off);
            if (rest.isEmpty()) {
                p++;
                if (p < ls.size() && ind.get(p) > indent) list.add(node(ind.get(p))); else list.add(null);
            } else if (keyColon(rest) >= 0) {
                ls.set(p, rest);
                ind.set(p, indent + off);
                list.add(map(indent + off));
            } else {
                list.add(value(rest));
                p++;
            }
        }
        return list;
    }

    private Object map(int indent) {
        Map<String, Object> m = new LinkedHashMap<>();
        while (p < ls.size() && ind.get(p) == indent && !isDash(ls.get(p))) {
            String c = ls.get(p);
            int k = keyColon(c);
            if (k < 0) { p++; continue; }
            String key = unq(c.substring(0, k).trim());
            String val = c.substring(k + 1).trim();
            p++;
            if (val.isEmpty()) {
                if (p < ls.size() && ind.get(p) > indent) m.put(key, node(ind.get(p)));
                else if (p < ls.size() && ind.get(p) == indent && isDash(ls.get(p))) m.put(key, seq(indent));
                else m.put(key, null);
            } else m.put(key, value(val));
        }
        return m;
    }

    /** موقعیت «:» جداکننده‌ی کلید و مقدار (بیرون از کوتیشن)، یا -1 */
    private static int keyColon(String s) {
        if (s.startsWith("{") || s.startsWith("[")) return -1;
        boolean sq = false, dq = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\'' && !dq) sq = !sq;
            else if (c == '"' && !sq) dq = !dq;
            else if (c == ':' && !sq && !dq && (i == s.length() - 1 || s.charAt(i + 1) == ' ')) return i;
        }
        return -1;
    }

    private static String unq(String s) {
        if (s.length() >= 2) {
            char a = s.charAt(0), b = s.charAt(s.length() - 1);
            if ((a == '"' && b == '"') || (a == '\'' && b == '\'')) {
                String in = s.substring(1, s.length() - 1);
                return a == '\'' ? in.replace("''", "'") : in.replace("\\\"", "\"").replace("\\\\", "\\");
            }
        }
        return s;
    }

    private static Object value(String v) {
        v = v.trim();
        if (v.startsWith("{") || v.startsWith("[")) {
            try { return flow(v, new int[]{0}); } catch (Exception e) { return v; }
        }
        if (v.equals("~") || v.equals("null")) return null;
        return unq(v);
    }

    // ---------- flow ({a: b, c: [1, 2]}) ----------
    private static void ws(String s, int[] i) { while (i[0] < s.length() && Character.isWhitespace(s.charAt(i[0]))) i[0]++; }

    private static Object flow(String s, int[] i) {
        ws(s, i);
        if (i[0] >= s.length()) return "";
        char c = s.charAt(i[0]);
        if (c == '{') {
            i[0]++;
            Map<String, Object> m = new LinkedHashMap<>();
            while (true) {
                ws(s, i);
                if (i[0] >= s.length()) break;
                if (s.charAt(i[0]) == '}') { i[0]++; break; }
                String k = scalar(s, i, true);
                ws(s, i);
                if (i[0] < s.length() && s.charAt(i[0]) == ':') i[0]++;
                Object v = flow(s, i);
                m.put(k, v);
                ws(s, i);
                if (i[0] < s.length() && s.charAt(i[0]) == ',') i[0]++;
            }
            return m;
        }
        if (c == '[') {
            i[0]++;
            List<Object> l = new ArrayList<>();
            while (true) {
                ws(s, i);
                if (i[0] >= s.length()) break;
                if (s.charAt(i[0]) == ']') { i[0]++; break; }
                l.add(flow(s, i));
                ws(s, i);
                if (i[0] < s.length() && s.charAt(i[0]) == ',') i[0]++;
            }
            return l;
        }
        return scalar(s, i, false);
    }

    private static String scalar(String s, int[] i, boolean key) {
        ws(s, i);
        if (i[0] >= s.length()) return "";
        char q = s.charAt(i[0]);
        if (q == '"' || q == '\'') {
            StringBuilder sb = new StringBuilder();
            i[0]++;
            while (i[0] < s.length()) {
                char c = s.charAt(i[0]);
                if (q == '"' && c == '\\' && i[0] + 1 < s.length()) { sb.append(s.charAt(i[0] + 1)); i[0] += 2; continue; }
                if (c == q) {
                    if (q == '\'' && i[0] + 1 < s.length() && s.charAt(i[0] + 1) == '\'') { sb.append('\''); i[0] += 2; continue; }
                    i[0]++;
                    break;
                }
                sb.append(c); i[0]++;
            }
            return sb.toString();
        }
        int st = i[0];
        while (i[0] < s.length()) {
            char c = s.charAt(i[0]);
            if (c == ',' || c == '}' || c == ']') break;
            if (key && c == ':' && (i[0] + 1 >= s.length() || s.charAt(i[0] + 1) == ' ')) break;
            i[0]++;
        }
        return s.substring(st, i[0]).trim();
    }
}
