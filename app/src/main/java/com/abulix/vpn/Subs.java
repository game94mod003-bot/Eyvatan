package com.abulix.vpn;

import android.util.Base64;
import org.json.JSONArray;
import org.json.JSONObject;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** استخراج کانفیگ از «هر» نوع اشتراک: لینک ساده، Base64، JSON سینگ‌باکس/Xray/SIP008، Clash YAML و حتی صفحه‌ی HTML */
final class Subs {
    static final class Out {
        final LinkedHashMap<String, String> links = new LinkedHashMap<>();
        final LinkedHashMap<String, Integer> skipped = new LinkedHashMap<>();

        void add(String link) {
            if (link == null) return;
            Cfg.Node n = Cfg.parse(link);
            if (n == null) { skip("نامعتبر"); return; }
            String k = Cfg.key(n);
            if (!links.containsKey(k)) links.put(k, link);
        }
        void skip(String what) { Integer c = skipped.get(what); skipped.put(what, c == null ? 1 : c + 1); }
        List<String> list() { return new ArrayList<>(links.values()); }
        String skippedText() {
            if (skipped.isEmpty()) return "";
            StringBuilder sb = new StringBuilder();
            for (Map.Entry<String, Integer> e : skipped.entrySet()) {
                if (sb.length() > 0) sb.append("، ");
                sb.append(e.getKey()).append(" ×").append(e.getValue());
            }
            return sb.toString();
        }
    }

    static Out extract(String body) { Out o = new Out(); extractInto(body, o); return o; }

    static void extractInto(String body, Out out) {
        try { run(body, out, 0); } catch (Throwable ignored) { }
    }

    private static void run(String body, Out out, int depth) {
        if (body == null || depth > 3) return;
        String t = body.trim();
        if (t.startsWith("\uFEFF")) t = t.substring(1).trim();
        if (t.isEmpty()) return;
        int before = out.links.size();
        char c = t.charAt(0);
        if (c == '{' || c == '[') {
            try { json(c == '{' ? new JSONObject(t) : new JSONArray(t), out, null, 0); } catch (Throwable ignored) { }
            if (out.links.size() > before) return;
        }
        if (t.contains("proxies:")) {
            try { clash(t, out); } catch (Throwable ignored) { }
            if (out.links.size() > before) return;
        }
        fromText(t, out);
        if (out.links.size() > before) return;
        String d = decode64(t);
        if (d != null) {
            run(d, out, depth + 1);
            if (out.links.size() > before) return;
        }
        if (t.indexOf('\n') > 0) {
            for (String ln : t.split("\\r?\\n")) {
                String x = decode64(ln.trim());
                if (x != null) run(x, out, depth + 1);
            }
        }
    }

    // ---------------- متن ساده ----------------
    private static final Pattern SCHEME = Pattern.compile(
            "(?i)(?<![a-z0-9+.\\-])(vless|vmess|trojan|ssr|ss|hysteria2|hy2|hysteria|tuic|anytls|wireguard|wg|socks5|socks)://");

    static void fromText(String t, Out out) {
        Matcher m = SCHEME.matcher(t);
        List<Integer> st = new ArrayList<>();
        List<String> sc = new ArrayList<>();
        while (m.find()) { st.add(m.start()); sc.add(m.group(1).toLowerCase(Locale.ROOT)); }
        for (int i = 0; i < st.size(); i++) {
            int e = i + 1 < st.size() ? st.get(i + 1) : t.length();
            String seg = t.substring(st.get(i), e);
            int cut = seg.length();
            char[] stops = {'\n', '\r', '"', '<', '\\'};
            for (char ch : stops) { int k = seg.indexOf(ch); if (k >= 0 && k < cut) cut = k; }
            seg = seg.substring(0, cut).trim().replace("&amp;", "&");
            if (Cfg.supported(seg)) out.add(seg); else out.skip(sc.get(i));
        }
    }

    static String decode64(String t) {
        String s = t.replaceAll("\\s", "");
        if (s.length() < 12 || !s.matches("[A-Za-z0-9+/_\\-]+={0,2}")) return null;
        try { String d = Cfg.b64(s); return d.isEmpty() ? null : d; } catch (Throwable e) { return null; }
    }

    // ---------------- ساخت لینک ----------------
    private static final class P {
        String proto, id = "", pw = "", method = "", host = "", name = "";
        int port = 0, aid = 0;
        String scy = "auto", flow = "", enc = "none", net = "tcp", path = "", hostH = "", svc = "", mode = "", extra = "",
                headerType = "", seed = "", sec = "none", sni = "", fp = "", alpn = "", insecure = "", pbk = "", sid = "", spx = "",
                authority = "", obfs = "", obfsPw = "", mport = "", up = "", down = "", cc = "", udpRelay = "";
    }

    private static String enc(String s) {
        try { return URLEncoder.encode(s, "UTF-8").replace("+", "%20"); } catch (Exception e) { return s; }
    }

    private static void put(Map<String, String> q, String k, String v) { if (v != null && !v.isEmpty()) q.put(k, v); }

    private static String mk(String scheme, String user, P p, Map<String, String> q) {
        StringBuilder sb = new StringBuilder(scheme).append("://");
        if (user != null && !user.isEmpty()) sb.append(enc(user)).append('@');
        sb.append(p.host.contains(":") && !p.host.startsWith("[") ? "[" + p.host + "]" : p.host).append(':').append(p.port);
        boolean first = true;
        for (Map.Entry<String, String> e : q.entrySet()) {
            String v = e.getValue();
            if (v == null || v.isEmpty()) continue;
            sb.append(first ? '?' : '&').append(e.getKey()).append('=').append(enc(v));
            first = false;
        }
        if (!p.name.isEmpty()) sb.append('#').append(enc(p.name));
        return sb.toString();
    }

    private static void emit(P p, Out out) {
        if (p.host.isEmpty() || p.port <= 0) return;
        Map<String, String> q = new LinkedHashMap<>();
        switch (p.proto) {
            case "vless": case "trojan": {
                put(q, "type", p.net); put(q, "security", p.sec);
                if (p.proto.equals("vless")) { put(q, "encryption", p.enc); put(q, "flow", p.flow); }
                put(q, "sni", p.sni); put(q, "fp", p.fp); put(q, "alpn", p.alpn);
                if (Cfg.truthy(p.insecure)) q.put("allowInsecure", "1");
                put(q, "path", p.path); put(q, "host", p.hostH); put(q, "serviceName", p.svc); put(q, "authority", p.authority);
                put(q, "mode", p.mode); put(q, "extra", p.extra); put(q, "headerType", p.headerType); put(q, "seed", p.seed);
                put(q, "pbk", p.pbk); put(q, "sid", p.sid); put(q, "spx", p.spx);
                out.add(mk(p.proto, p.proto.equals("vless") ? p.id : p.pw.isEmpty() ? p.id : p.pw, p, q));
                break;
            }
            case "vmess": {
                try {
                    JSONObject j = new JSONObject().put("v", "2").put("ps", p.name).put("add", p.host).put("port", String.valueOf(p.port))
                            .put("id", p.id).put("aid", String.valueOf(p.aid)).put("scy", p.scy.isEmpty() ? "auto" : p.scy)
                            .put("net", p.net).put("type", p.headerType.isEmpty() ? "none" : p.headerType).put("host", p.hostH)
                            .put("path", p.net.equals("grpc") ? p.svc : p.net.equals("kcp") ? p.seed : p.path)
                            .put("tls", p.sec.equals("tls") ? "tls" : "").put("sni", p.sni).put("alpn", p.alpn).put("fp", p.fp)
                            .put("allowInsecure", Cfg.truthy(p.insecure) ? "1" : "0");
                    out.add("vmess://" + Base64.encodeToString(j.toString().getBytes("UTF-8"), Base64.NO_WRAP));
                } catch (Exception ignored) { }
                break;
            }
            case "ss": {
                try {
                    String ui = Base64.encodeToString((p.method + ":" + p.pw).getBytes("UTF-8"), Base64.NO_WRAP | Base64.NO_PADDING | Base64.URL_SAFE);
                    out.add(mk("ss", ui, p, new LinkedHashMap<String, String>()));
                } catch (Exception ignored) { }
                break;
            }
            case "hysteria2": {
                put(q, "sni", p.sni); if (Cfg.truthy(p.insecure)) q.put("insecure", "1");
                put(q, "obfs", p.obfs); put(q, "obfs-password", p.obfsPw); put(q, "mport", p.mport); put(q, "alpn", p.alpn);
                out.add(mk("hysteria2", p.pw.isEmpty() ? p.id : p.pw, p, q));
                break;
            }
            case "hysteria": {
                put(q, "auth", p.pw.isEmpty() ? p.id : p.pw); put(q, "peer", p.sni);
                if (Cfg.truthy(p.insecure)) q.put("insecure", "1");
                put(q, "upmbps", p.up); put(q, "downmbps", p.down); put(q, "alpn", p.alpn); put(q, "obfsParam", p.obfsPw);
                out.add(mk("hysteria", "", p, q));
                break;
            }
            case "tuic": {
                put(q, "sni", p.sni); put(q, "alpn", p.alpn); put(q, "congestion_control", p.cc); put(q, "udp_relay_mode", p.udpRelay);
                if (Cfg.truthy(p.insecure)) q.put("allow_insecure", "1");
                out.add(mk("tuic", p.id + ":" + p.pw, p, q));
                break;
            }
            case "socks": {
                out.add(mk("socks5", p.id.isEmpty() ? "" : p.pw.isEmpty() ? p.id : p.id + ":" + p.pw, p, q));
                break;
            }
            case "anytls": {
                put(q, "sni", p.sni); put(q, "fp", p.fp); put(q, "alpn", p.alpn);
                if (Cfg.truthy(p.insecure)) q.put("insecure", "1");
                out.add(mk("anytls", p.pw.isEmpty() ? p.id : p.pw, p, q));
                break;
            }
            default: out.skip(p.proto);
        }
    }

    // ---------------- JSON ----------------
    private static String first(Object v) {
        if (v == null || v == JSONObject.NULL) return "";
        if (v instanceof JSONArray) {
            JSONArray a = (JSONArray) v; StringBuilder sb = new StringBuilder();
            for (int i = 0; i < a.length(); i++) { if (i > 0) sb.append(','); sb.append(a.optString(i)); }
            return sb.toString();
        }
        return String.valueOf(v);
    }

    private static void json(Object o, Out out, String remarks, int depth) {
        if (depth > 6) return;
        if (o instanceof JSONArray) {
            JSONArray a = (JSONArray) o;
            for (int i = 0; i < a.length(); i++) json(a.opt(i), out, remarks, depth + 1);
            return;
        }
        if (!(o instanceof JSONObject)) return;
        JSONObject j = (JSONObject) o;
        String rm = j.optString("remarks", j.optString("remark", j.optString("ps", remarks == null ? "" : remarks)));
        JSONArray ob = j.optJSONArray("outbounds");
        if (ob != null) {
            for (int i = 0; i < ob.length(); i++) { JSONObject x = ob.optJSONObject(i); if (x != null) outbound(x, out, rm); }
        }
        if (j.has("protocol") && j.has("settings")) outbound(j, out, rm);
        else if (j.has("type") && j.has("server") && j.has("server_port")) outbound(j, out, rm);
        JSONArray sv = j.optJSONArray("servers");
        if (sv != null) {
            for (int i = 0; i < sv.length(); i++) {
                JSONObject s = sv.optJSONObject(i);
                if (s == null || !s.has("method")) continue;
                P p = new P(); p.proto = "ss"; p.host = s.optString("server"); p.port = s.optInt("server_port", s.optInt("port"));
                p.method = s.optString("method"); p.pw = s.optString("password"); p.name = s.optString("remarks", s.optString("name"));
                emit(p, out);
            }
        }
        JSONArray px = j.optJSONArray("proxies");
        if (px != null) {
            for (int i = 0; i < px.length(); i++) {
                JSONObject x = px.optJSONObject(i);
                if (x != null) clashProxy(jsonToMap(x), out);
            }
        }
        String[] keys = {"data", "configs", "list", "result", "profiles", "items", "config"};
        for (String k : keys) {
            Object v = j.opt(k);
            if (v instanceof JSONArray || v instanceof JSONObject) json(v, out, rm, depth + 1);
        }
    }

    private static Map<String, Object> jsonToMap(JSONObject j) {
        Map<String, Object> m = new LinkedHashMap<>();
        java.util.Iterator<String> it = j.keys();
        while (it.hasNext()) {
            String k = it.next();
            Object v = j.opt(k);
            if (v instanceof JSONObject) v = jsonToMap((JSONObject) v);
            else if (v instanceof JSONArray) {
                List<Object> l = new ArrayList<>();
                JSONArray a = (JSONArray) v;
                for (int i = 0; i < a.length(); i++) { Object x = a.opt(i); l.add(x instanceof JSONObject ? jsonToMap((JSONObject) x) : x); }
                v = l;
            }
            m.put(k, v);
        }
        return m;
    }

    private static void outbound(JSONObject o, Out out, String rm) {
        try {
            if (o.has("protocol")) xrayOutbound(o, out, rm); else singboxOutbound(o, out, rm);
        } catch (Throwable ignored) { }
    }

    private static void singboxOutbound(JSONObject o, Out out, String rm) {
        String type = o.optString("type").toLowerCase(Locale.ROOT);
        P p = new P();
        p.host = o.optString("server"); p.port = o.optInt("server_port", 0);
        if (p.host.isEmpty() || p.port == 0) return;
        String tag = o.optString("tag");
        p.name = !tag.isEmpty() ? tag : rm == null ? "" : rm;
        JSONObject tls = o.optJSONObject("tls");
        if (tls != null && tls.optBoolean("enabled", false)) {
            p.sec = "tls"; p.sni = tls.optString("server_name"); p.insecure = tls.optBoolean("insecure", false) ? "1" : "";
            p.alpn = first(tls.opt("alpn"));
            JSONObject ut = tls.optJSONObject("utls"); if (ut != null) p.fp = ut.optString("fingerprint");
            JSONObject re = tls.optJSONObject("reality");
            if (re != null && re.optBoolean("enabled", false)) { p.sec = "reality"; p.pbk = re.optString("public_key"); p.sid = re.optString("short_id"); }
        }
        JSONObject tr = o.optJSONObject("transport");
        if (tr != null) {
            String tt = tr.optString("type");
            JSONObject hd = tr.optJSONObject("headers");
            String hh = hd != null ? first(hd.opt("Host") != null ? hd.opt("Host") : hd.opt("host")) : "";
            if (hh.isEmpty()) hh = first(tr.opt("host"));
            switch (tt) {
                case "ws": p.net = "ws"; p.path = tr.optString("path"); p.hostH = hh; break;
                case "grpc": p.net = "grpc"; p.svc = tr.optString("service_name"); break;
                case "http": p.net = "h2"; p.path = first(tr.opt("path")); p.hostH = hh; break;
                case "httpupgrade": p.net = "httpupgrade"; p.path = tr.optString("path"); p.hostH = hh; break;
                default: break;
            }
        }
        switch (type) {
            case "vless": p.proto = "vless"; p.id = o.optString("uuid"); p.flow = o.optString("flow"); break;
            case "vmess": p.proto = "vmess"; p.id = o.optString("uuid"); p.aid = o.optInt("alter_id", 0); p.scy = o.optString("security", "auto"); break;
            case "trojan": p.proto = "trojan"; p.pw = o.optString("password"); break;
            case "shadowsocks": p.proto = "ss"; p.method = o.optString("method"); p.pw = o.optString("password"); break;
            case "hysteria2": {
                p.proto = "hysteria2"; p.pw = o.optString("password");
                JSONObject ob = o.optJSONObject("obfs");
                if (ob != null) { p.obfs = ob.optString("type"); p.obfsPw = ob.optString("password"); }
                p.mport = first(o.opt("server_ports")).replace(':', '-');
                break;
            }
            case "hysteria": p.proto = "hysteria"; p.pw = o.optString("auth_str"); p.up = o.optString("up_mbps"); p.down = o.optString("down_mbps"); p.obfsPw = o.optString("obfs"); break;
            case "tuic": p.proto = "tuic"; p.id = o.optString("uuid"); p.pw = o.optString("password"); p.cc = o.optString("congestion_control"); p.udpRelay = o.optString("udp_relay_mode"); break;
            case "anytls": p.proto = "anytls"; p.pw = o.optString("password"); break;
            case "selector": case "urltest": case "direct": case "block": case "dns": return;
            default: out.skip(type); return;
        }
        emit(p, out);
    }

    private static void xrayOutbound(JSONObject o, Out out, String rm) {
        String proto = o.optString("protocol").toLowerCase(Locale.ROOT);
        if (proto.equals("freedom") || proto.equals("blackhole") || proto.equals("dns") || proto.equals("loopback")) return;
        JSONObject st = o.optJSONObject("settings");
        if (st == null) return;
        P p = new P();
        p.name = o.optString("tag", "");
        if (rm != null && !rm.isEmpty()) p.name = rm;
        if (p.name.equals("proxy") || p.name.equals("direct")) p.name = rm == null ? "" : rm;
        JSONArray vn = st.optJSONArray("vnext"), sv = st.optJSONArray("servers");
        if (vn != null && vn.length() > 0) {
            JSONObject s = vn.optJSONObject(0);
            p.host = s.optString("address"); p.port = s.optInt("port");
            JSONArray us = s.optJSONArray("users");
            JSONObject u = us != null && us.length() > 0 ? us.optJSONObject(0) : null;
            if (u != null) { p.id = u.optString("id"); p.flow = u.optString("flow"); p.enc = u.optString("encryption", "none"); p.aid = u.optInt("alterId", 0); p.scy = u.optString("security", "auto"); }
        } else if (sv != null && sv.length() > 0) {
            JSONObject s = sv.optJSONObject(0);
            p.host = s.optString("address"); p.port = s.optInt("port"); p.pw = s.optString("password"); p.method = s.optString("method");
        } else {
            p.host = st.optString("address"); p.port = st.optInt("port"); p.id = st.optString("id"); p.flow = st.optString("flow");
            p.enc = st.optString("encryption", "none"); p.pw = st.optString("password"); p.method = st.optString("method");
        }
        switch (proto) {
            case "vless": p.proto = "vless"; break;
            case "vmess": p.proto = "vmess"; break;
            case "trojan": p.proto = "trojan"; break;
            case "shadowsocks": p.proto = "ss"; break;
            default: out.skip(proto); return;
        }
        JSONObject ss = o.optJSONObject("streamSettings");
        if (ss != null) {
            String net = ss.optString("network", "tcp");
            p.net = net; p.sec = ss.optString("security", "none");
            switch (net) {
                case "ws": {
                    JSONObject w = ss.optJSONObject("wsSettings");
                    if (w != null) { p.path = w.optString("path"); JSONObject h = w.optJSONObject("headers"); p.hostH = h != null ? first(h.opt("Host")) : ""; if (p.hostH.isEmpty()) p.hostH = w.optString("host"); }
                    break;
                }
                case "grpc": {
                    JSONObject g = ss.optJSONObject("grpcSettings");
                    if (g != null) { p.svc = g.optString("serviceName"); p.authority = g.optString("authority"); if (g.optBoolean("multiMode", false)) p.mode = "multi"; }
                    break;
                }
                case "httpupgrade": {
                    JSONObject w = ss.optJSONObject("httpupgradeSettings");
                    if (w != null) { p.path = w.optString("path"); p.hostH = w.optString("host"); }
                    break;
                }
                case "xhttp": case "splithttp": {
                    p.net = "xhttp";
                    JSONObject x = ss.optJSONObject("xhttpSettings");
                    if (x == null) x = ss.optJSONObject("splithttpSettings");
                    if (x != null) {
                        p.path = x.optString("path"); p.hostH = x.optString("host"); p.mode = x.optString("mode");
                        JSONObject ex = x.optJSONObject("extra"); if (ex != null) p.extra = ex.toString();
                    }
                    break;
                }
                case "h2": case "http": {
                    p.net = "h2";
                    JSONObject h = ss.optJSONObject("httpSettings");
                    if (h != null) { p.path = h.optString("path"); p.hostH = first(h.opt("host")); }
                    break;
                }
                case "kcp": case "mkcp": {
                    p.net = "kcp";
                    JSONObject k = ss.optJSONObject("kcpSettings");
                    if (k != null) { p.seed = k.optString("seed"); JSONObject hd = k.optJSONObject("header"); if (hd != null) p.headerType = hd.optString("type"); }
                    break;
                }
                default: {
                    JSONObject t = ss.optJSONObject("tcpSettings");
                    JSONObject hd = t != null ? t.optJSONObject("header") : null;
                    if (hd != null && hd.optString("type").equals("http")) {
                        p.headerType = "http";
                        JSONObject rq = hd.optJSONObject("request");
                        if (rq != null) {
                            p.path = first(rq.opt("path"));
                            JSONObject hh = rq.optJSONObject("headers");
                            if (hh != null) p.hostH = first(hh.opt("Host"));
                        }
                    }
                }
            }
            JSONObject tl = ss.optJSONObject("tlsSettings");
            if (tl != null) {
                p.sni = tl.optString("serverName"); p.fp = tl.optString("fingerprint"); p.alpn = first(tl.opt("alpn"));
                p.insecure = tl.optBoolean("allowInsecure", false) ? "1" : "";
            }
            JSONObject re = ss.optJSONObject("realitySettings");
            if (re != null) {
                p.sni = re.optString("serverName"); p.fp = re.optString("fingerprint"); p.pbk = re.optString("publicKey");
                p.sid = re.optString("shortId"); p.spx = re.optString("spiderX");
            }
        }
        emit(p, out);
    }

    // ---------------- Clash YAML ----------------
    @SuppressWarnings("unchecked")
    private static void clash(String text, Out out) {
        Object root = MiniYaml.parse(text);
        if (!(root instanceof Map)) return;
        Object px = ((Map<String, Object>) root).get("proxies");
        if (!(px instanceof List)) return;
        for (Object x : (List<Object>) px) if (x instanceof Map) clashProxy((Map<String, Object>) x, out);
    }

    private static String str(Map<String, Object> m, String k) {
        Object v = m == null ? null : m.get(k);
        if (v == null) return "";
        if (v instanceof List) { StringBuilder sb = new StringBuilder(); for (Object x : (List<?>) v) { if (sb.length() > 0) sb.append(','); sb.append(x); } return sb.toString(); }
        return String.valueOf(v);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> sub(Map<String, Object> m, String k) {
        Object v = m == null ? null : m.get(k);
        return v instanceof Map ? (Map<String, Object>) v : null;
    }

    private static void clashProxy(Map<String, Object> m, Out out) {
        try {
            String type = str(m, "type").toLowerCase(Locale.ROOT);
            P p = new P();
            p.host = str(m, "server"); p.port = Cfg.toInt(str(m, "port"), 0); p.name = str(m, "name");
            if (p.host.isEmpty() || p.port <= 0) return;
            boolean tls = Cfg.truthy(str(m, "tls"));
            p.sni = !str(m, "servername").isEmpty() ? str(m, "servername") : str(m, "sni");
            p.insecure = Cfg.truthy(str(m, "skip-cert-verify")) ? "1" : "";
            p.fp = str(m, "client-fingerprint"); p.alpn = str(m, "alpn");
            switch (type) {
                case "vless": p.proto = "vless"; p.id = str(m, "uuid"); p.flow = str(m, "flow"); p.enc = str(m, "encryption").isEmpty() ? "none" : str(m, "encryption"); break;
                case "vmess": p.proto = "vmess"; p.id = str(m, "uuid"); p.aid = Cfg.toInt(str(m, "alterId"), 0); p.scy = str(m, "cipher").isEmpty() ? "auto" : str(m, "cipher"); break;
                case "trojan": p.proto = "trojan"; p.pw = str(m, "password"); tls = true; break;
                case "ss": p.proto = "ss"; p.method = str(m, "cipher"); p.pw = str(m, "password"); break;
                case "hysteria2": case "hy2": p.proto = "hysteria2"; p.pw = str(m, "password"); p.obfs = str(m, "obfs"); p.obfsPw = str(m, "obfs-password"); p.mport = str(m, "ports"); tls = true; break;
                case "hysteria": p.proto = "hysteria"; p.pw = !str(m, "auth-str").isEmpty() ? str(m, "auth-str") : str(m, "auth_str"); p.up = str(m, "up").replaceAll("[^0-9]", ""); p.down = str(m, "down").replaceAll("[^0-9]", ""); p.obfsPw = str(m, "obfs"); tls = true; break;
                case "tuic": p.proto = "tuic"; p.id = str(m, "uuid"); p.pw = str(m, "password"); p.cc = str(m, "congestion-controller"); p.udpRelay = str(m, "udp-relay-mode"); tls = true; break;
                case "anytls": p.proto = "anytls"; p.pw = str(m, "password"); tls = true; break;
                case "socks5": p.proto = "socks"; p.id = str(m, "username"); p.pw = str(m, "password"); break;
                default: out.skip(type); return;
            }
            Map<String, Object> ro = sub(m, "reality-opts");
            if (ro != null) { p.sec = "reality"; p.pbk = str(ro, "public-key"); p.sid = str(ro, "short-id"); }
            else p.sec = tls ? "tls" : "none";
            String net = str(m, "network");
            if (!net.isEmpty() && (p.proto.equals("vless") || p.proto.equals("vmess") || p.proto.equals("trojan"))) {
                switch (net) {
                    case "ws": {
                        p.net = "ws"; Map<String, Object> w = sub(m, "ws-opts");
                        if (w != null) { p.path = str(w, "path"); Map<String, Object> h = sub(w, "headers"); if (h != null) p.hostH = !str(h, "Host").isEmpty() ? str(h, "Host") : str(h, "host"); }
                        break;
                    }
                    case "grpc": { p.net = "grpc"; Map<String, Object> g = sub(m, "grpc-opts"); if (g != null) p.svc = str(g, "grpc-service-name"); break; }
                    case "h2": { p.net = "h2"; Map<String, Object> h = sub(m, "h2-opts"); if (h != null) { p.path = str(h, "path"); p.hostH = str(h, "host"); } break; }
                    case "http": { p.net = "tcp"; p.headerType = "http"; Map<String, Object> h = sub(m, "http-opts"); if (h != null) { p.path = str(h, "path"); Map<String, Object> hh = sub(h, "headers"); if (hh != null) p.hostH = str(hh, "Host"); } break; }
                    case "xhttp": case "splithttp": { p.net = "xhttp"; Map<String, Object> x = sub(m, "xhttp-opts"); if (x != null) { p.path = str(x, "path"); p.hostH = str(x, "host"); p.mode = str(x, "mode"); } break; }
                    default: break;
                }
            }
            emit(p, out);
        } catch (Throwable ignored) { }
    }
}
