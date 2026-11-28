package com.abulix.vpn;

import android.util.Base64;
import org.json.JSONArray;
import org.json.JSONObject;
import java.net.URLDecoder;
import java.util.HashMap;
import java.util.Map;

/** پارس لینک‌های کانفیگ و ساخت JSON برای Xray و sing-box */
final class Cfg {
    static final int SOCKS = 10808;

    static final class Node {
        String link, proto, name = "", host = "", id = "", method = "";
        int port = 443, aid = 0;
        final Map<String, String> q = new HashMap<>();
        String addr = "";
        String g(String k) { String v = q.get(k); return v == null ? "" : v; }
        /** آدرس واقعی اتصال (IP حل‌شده)؛ نام اصلی سرور در SNI/Host می‌ماند */
        String a() { return addr == null || addr.isEmpty() ? host : addr; }
        /** Host برای ws/httpupgrade/xhttp */
        String hh() { return !g("hostH").isEmpty() ? g("hostH") : !g("sni").isEmpty() ? g("sni") : host; }
    }

    static final class Built { String json, lib, core; }

    // ---------- helpers ----------
    static String dec(String s) { try { return URLDecoder.decode(s, "UTF-8"); } catch (Exception e) { return s; } }

    static String b64(String s) {
        s = s.trim().replace('-', '+').replace('_', '/').replaceAll("\\s", "");
        while (s.length() % 4 != 0) s += "=";
        return new String(Base64.decode(s, Base64.DEFAULT), java.nio.charset.StandardCharsets.UTF_8);
    }

    private static void hostPort(Node n, String hp) {
        hp = hp.trim();
        if (hp.endsWith("/")) hp = hp.substring(0, hp.length() - 1);
        if (hp.startsWith("[")) {
            int e = hp.indexOf(']');
            n.host = hp.substring(1, e);
            if (hp.length() > e + 2) n.port = Integer.parseInt(hp.substring(e + 2));
        } else {
            int c = hp.lastIndexOf(':');
            if (c > 0) { n.host = hp.substring(0, c); n.port = Integer.parseInt(hp.substring(c + 1)); }
            else n.host = hp;
        }
    }

    private static void query(Node n, String qs) {
        if (qs == null || qs.isEmpty()) return;
        for (String kv : qs.split("&")) {
            int e = kv.indexOf('=');
            if (e > 0) n.q.put(kv.substring(0, e), dec(kv.substring(e + 1)));
        }
    }

    private static void norm(Node n) {
        String t = n.g("type"); if (!t.isEmpty() && n.g("net").isEmpty()) n.q.put("net", t);
        if (n.g("net").isEmpty()) n.q.put("net", "tcp");
        String s = n.g("security"); if (!s.isEmpty()) n.q.put("sec", s);
        if (n.g("sec").isEmpty()) n.q.put("sec", n.proto.equals("trojan") || n.proto.equals("hysteria2") || n.proto.equals("hysteria") || n.proto.equals("tuic") ? "tls" : "none");
        if (n.g("insecure").isEmpty()) n.q.put("insecure", !n.g("allowInsecure").isEmpty() ? n.g("allowInsecure") : n.g("allow_insecure"));
        if (n.g("sni").isEmpty() && !n.g("peer").isEmpty()) n.q.put("sni", n.g("peer"));
        if (n.g("svc").isEmpty()) n.q.put("svc", n.g("serviceName"));
        if (n.g("hostH").isEmpty()) n.q.put("hostH", n.g("host"));
        if (n.name.isEmpty()) n.name = n.host + ":" + n.port;
    }

    static Node parse(String link) {
        try {
            link = link.trim();
            int h = link.indexOf("://");
            if (h < 0) return null;
            String sch = link.substring(0, h).toLowerCase();
            String rest = link.substring(h + 3);
            Node n = new Node(); n.link = link;
            int f = rest.indexOf('#');
            if (f >= 0) { n.name = dec(rest.substring(f + 1)).trim(); rest = rest.substring(0, f); }

            if (sch.equals("vmess")) {
                JSONObject j = new JSONObject(b64(rest));
                n.proto = "vmess"; n.host = j.optString("add"); n.port = Integer.parseInt(j.optString("port", "443"));
                n.id = j.optString("id"); n.aid = Integer.parseInt(j.optString("aid", "0").isEmpty() ? "0" : j.optString("aid", "0"));
                n.method = j.optString("scy", "auto");
                if (n.name.isEmpty()) n.name = j.optString("ps");
                n.q.put("net", j.optString("net", "tcp"));
                n.q.put("sec", j.optString("tls").equals("tls") ? "tls" : "none");
                n.q.put("sni", j.optString("sni"));
                n.q.put("host", j.optString("host"));
                n.q.put("path", j.optString("path"));
                n.q.put("alpn", j.optString("alpn"));
                n.q.put("fp", j.optString("fp"));
                n.q.put("headerType", j.optString("type"));
                norm(n);
                return n.host.isEmpty() ? null : n;
            }

            String qs = "";
            int qi = rest.indexOf('?');
            if (qi >= 0) { qs = rest.substring(qi + 1); rest = rest.substring(0, qi); }
            if (rest.endsWith("/")) rest = rest.substring(0, rest.length() - 1);
            query(n, qs);

            if (sch.equals("ss")) {
                n.proto = "ss";
                String ui, hp;
                int at = rest.lastIndexOf('@');
                if (at >= 0) {
                    ui = rest.substring(0, at); hp = rest.substring(at + 1);
                    if (!ui.contains(":")) ui = b64(dec(ui)); else ui = dec(ui);
                } else {
                    String all = b64(rest);
                    at = all.lastIndexOf('@');
                    ui = all.substring(0, at); hp = all.substring(at + 1);
                }
                int c = ui.indexOf(':');
                n.method = ui.substring(0, c); n.id = ui.substring(c + 1);
                hostPort(n, hp);
                norm(n);
                return n;
            }

            int at = rest.lastIndexOf('@');
            if (at < 0) return null;
            n.id = dec(rest.substring(0, at));
            hostPort(n, rest.substring(at + 1));
            switch (sch) {
                case "vless": n.proto = "vless"; break;
                case "trojan": n.proto = "trojan"; break;
                case "hysteria2": case "hy2": n.proto = "hysteria2"; n.q.put("sec", "tls"); break;
                case "hysteria": n.proto = "hysteria"; n.q.put("sec", "tls"); break;
                case "tuic": n.proto = "tuic"; n.q.put("sec", "tls"); break;
                case "socks": case "socks5": n.proto = "socks"; break;
                default: return null;
            }
            norm(n);
            return n.host.isEmpty() ? null : n;
        } catch (Exception e) {
            return null;
        }
    }

    static boolean supported(String line) {
        String l = line.toLowerCase();
        return l.startsWith("vless://") || l.startsWith("vmess://") || l.startsWith("trojan://")
                || l.startsWith("ss://") || l.startsWith("hysteria2://") || l.startsWith("hy2://")
                || l.startsWith("hysteria://") || l.startsWith("tuic://") || l.startsWith("socks://") || l.startsWith("socks5://");
    }

    // ---------- JSON utils ----------
    static JSONArray arr(Object... o) { JSONArray a = new JSONArray(); for (Object x : o) a.put(x); return a; }
    static JSONArray split(String s) {
        JSONArray a = new JSONArray();
        for (String x : s.split(",")) if (!x.trim().isEmpty()) a.put(x.trim());
        return a;
    }
    static String sniOf(Node n) {
        String s = n.g("sni"); if (!s.isEmpty()) return s;
        s = n.g("hostH"); return s.isEmpty() ? n.host : s;
    }
    static boolean truthy(String s) { return s.equals("1") || s.equalsIgnoreCase("true"); }

    // ---------- rule lists ----------
    static final String[] ADS = {"doubleclick.net", "googlesyndication.com", "googleadservices.com", "adservice.google.com",
            "ads.youtube.com", "adnxs.com", "adcolony.com", "unityads.unity3d.com", "applovin.com", "mopub.com",
            "chartboost.com", "vungle.com", "ads.tiktok.com", "analytics.google.com", "app-measurement.com",
            "graph.facebook.com/ads", "supersonicads.com", "inmobi.com", "startapp.com"};
    static final String[] GOOGLE_UPD = {"dl.google.com", "gvt1.com", "gvt2.com", "play-fe.googleapis.com"};
    static final String[] IR = {"ir", "aparat.com", "digikala.com", "shaparak.ir", "snapp.ir", "tapsi.ir"};
    static final String[] PRIVATE = {"10.0.0.0/8", "172.16.0.0/12", "192.168.0.0/16", "127.0.0.0/8", "169.254.0.0/16", "100.64.0.0/10", "fc00::/7"};

    // ---------- core selection & build ----------
    static Built build(String nativeDir, Node n) throws Exception { return build(nativeDir, n, SOCKS); }

    static Built build(String nativeDir, Node n, int port) throws Exception {
        String pref = Store.getS("core", "auto");
        boolean sing;
        boolean xhttp = n.g("net").equals("xhttp") || n.g("net").equals("splithttp");
        boolean udpProto = n.proto.equals("hysteria2") || n.proto.equals("hysteria") || n.proto.equals("tuic");
        if (n.g("net").equals("kcp")) xhttp = true;
        if (udpProto) sing = true;
        else if (xhttp) sing = false;
        else sing = pref.equals("singbox");
        String have = java.util.Arrays.toString(new java.io.File(nativeDir).list());
        java.io.File sb = new java.io.File(nativeDir, "libsingbox.so");
        java.io.File xr = new java.io.File(nativeDir, "libxray.so");
        if (sing && !sb.exists()) { if (udpProto) throw new Exception("هسته sing-box در این نسخه موجود نیست"); sing = false; }
        if (!sing && !xr.exists()) { if (sb.exists() && !xhttp) sing = true; else throw new Exception("هسته Xray در برنامه نیست. فایل‌های موجود: " + have); }
        Built b = new Built();
        b.core = sing ? "sing-box" : "xray";
        b.lib = sing ? "libsingbox.so" : "libxray.so";
        b.json = (sing ? singbox(n, port) : xray(n, port)).toString();
        return b;
    }

    // ---------- Xray ----------
    static JSONObject xrayStream(Node n) throws Exception {
        JSONObject s = new JSONObject();
        String net = n.g("net");
        String xn;
        switch (net) {
            case "ws": case "grpc": case "httpupgrade": case "xhttp": xn = net; break;
            case "splithttp": xn = "xhttp"; break;
            case "h2": case "http": xn = "h2"; break;
            case "kcp": xn = "kcp"; break;
            default: xn = "tcp";
        }
        s.put("network", xn);
        String path = n.g("path"), host = n.hh();
        switch (xn) {
            case "ws": {
                JSONObject w = new JSONObject().put("path", path.isEmpty() ? "/" : path);
                if (!host.isEmpty()) w.put("headers", new JSONObject().put("Host", host));
                s.put("wsSettings", w); break;
            }
            case "grpc": s.put("grpcSettings", new JSONObject().put("serviceName", n.g("svc"))); break;
            case "httpupgrade": s.put("httpupgradeSettings", new JSONObject().put("path", path.isEmpty() ? "/" : path).put("host", host)); break;
            case "xhttp": {
                JSONObject x = new JSONObject().put("path", path.isEmpty() ? "/" : path).put("host", host);
                if (!n.g("mode").isEmpty()) x.put("mode", n.g("mode"));
                if (!n.g("extra").isEmpty()) { try { x.put("extra", new JSONObject(n.g("extra"))); } catch (Exception ignored) { } }
                s.put("xhttpSettings", x); break;
            }
            case "kcp": s.put("kcpSettings", new JSONObject().put("header", new JSONObject().put("type", n.g("headerType").isEmpty() ? "none" : n.g("headerType")))
                    .put("seed", n.g("seed"))); break;
            case "h2": s.put("httpSettings", new JSONObject().put("path", path.isEmpty() ? "/" : path).put("host", split(host))); break;
            default:
                if (n.g("headerType").equals("http")) {
                    JSONObject req = new JSONObject().put("version", "1.1").put("method", "GET")
                            .put("path", split(path.isEmpty() ? "/" : path))
                            .put("headers", new JSONObject().put("Host", split(host)).put("User-Agent", arr("Mozilla/5.0 (Linux; Android 13)")).put("Connection", arr("keep-alive")));
                    s.put("tcpSettings", new JSONObject().put("header", new JSONObject().put("type", "http").put("request", req)));
                }
                break;
        }
        String sec = n.g("sec");
        String fp = n.g("fp").isEmpty() ? "chrome" : n.g("fp");
        if (sec.equals("tls")) {
            s.put("security", "tls");
            JSONObject t = new JSONObject().put("serverName", sniOf(n)).put("allowInsecure", truthy(n.g("insecure"))).put("fingerprint", fp);
            if (!n.g("alpn").isEmpty()) t.put("alpn", split(n.g("alpn")));
            s.put("tlsSettings", t);
        } else if (sec.equals("reality")) {
            s.put("security", "reality");
            s.put("realitySettings", new JSONObject().put("serverName", sniOf(n)).put("fingerprint", fp)
                    .put("publicKey", n.g("pbk")).put("shortId", n.g("sid")).put("spiderX", n.g("spx")));
        } else s.put("security", "none");
        return s;
    }

    static JSONObject xray(Node n, int port) throws Exception {
        JSONObject o = new JSONObject().put("tag", "proxy");
        switch (n.proto) {
            case "vless": {
                JSONObject u = new JSONObject().put("id", n.id).put("encryption", n.g("encryption").isEmpty() ? "none" : n.g("encryption"));
                if (!n.g("flow").isEmpty()) u.put("flow", n.g("flow"));
                o.put("protocol", "vless").put("settings", new JSONObject().put("vnext", arr(new JSONObject()
                        .put("address", n.a()).put("port", n.port).put("users", arr(u)))));
                break;
            }
            case "vmess":
                o.put("protocol", "vmess").put("settings", new JSONObject().put("vnext", arr(new JSONObject()
                        .put("address", n.a()).put("port", n.port).put("users", arr(new JSONObject()
                                .put("id", n.id).put("alterId", n.aid).put("security", n.method.isEmpty() ? "auto" : n.method))))));
                break;
            case "trojan":
                o.put("protocol", "trojan").put("settings", new JSONObject().put("servers", arr(new JSONObject()
                        .put("address", n.a()).put("port", n.port).put("password", n.id))));
                break;
            case "socks": {
                JSONObject sv = new JSONObject().put("address", n.a()).put("port", n.port);
                String ui = n.id;
                if (!ui.isEmpty() && !ui.contains(":")) { try { ui = b64(ui); } catch (Exception ignored) { } }
                int ci = ui.indexOf(':');
                if (ci > 0) sv.put("users", arr(new JSONObject().put("user", ui.substring(0, ci)).put("pass", ui.substring(ci + 1))));
                o.put("protocol", "socks").put("settings", new JSONObject().put("servers", arr(sv)));
                break;
            }
            case "ss":
                o.put("protocol", "shadowsocks").put("settings", new JSONObject().put("servers", arr(new JSONObject()
                        .put("address", n.a()).put("port", n.port).put("method", n.method).put("password", n.id))));
                break;
            default: throw new Exception("پروتکل " + n.proto + " با Xray پشتیبانی نمی‌شود");
        }
        boolean frag = false;
        if (!n.proto.equals("ss") && !n.proto.equals("socks")) {
            JSONObject ss0 = xrayStream(n);
            frag = Store.getB("fragment", false) && (n.g("sec").equals("tls") || n.g("sec").equals("reality"));
            if (frag) ss0.put("sockopt", new JSONObject().put("dialerProxy", "frag"));
            o.put("streamSettings", ss0);
        }
        if (Store.getB("mux", false) && n.g("flow").isEmpty() && !n.g("net").equals("grpc"))
            o.put("mux", new JSONObject().put("enabled", true).put("concurrency", 8));

        JSONArray rules = new JSONArray();
        rules.put(new JSONObject().put("type", "field").put("ip", split(String.join(",", PRIVATE))).put("outboundTag", "direct"));
        if (Store.getB("blockAds", true)) rules.put(new JSONObject().put("type", "field").put("domain", prefix("domain:", ADS)).put("outboundTag", "block"));
        if (Store.getB("blockGoogleUpd", false)) rules.put(new JSONObject().put("type", "field").put("domain", prefix("domain:", GOOGLE_UPD)).put("outboundTag", "block"));
        if (Store.getB("directIr", true)) rules.put(new JSONObject().put("type", "field").put("domain", prefix("domain:", IR)).put("outboundTag", "direct"));
        if (Store.getB("blockQuic", true)) rules.put(new JSONObject().put("type", "field").put("network", "udp").put("port", "443").put("outboundTag", "block"));

        return new JSONObject()
                .put("log", new JSONObject().put("loglevel", "warning"))
                .put("dns", new JSONObject().put("servers", arr("1.1.1.1", "8.8.8.8")).put("queryStrategy", "UseIPv4"))
                .put("policy", new JSONObject().put("levels", new JSONObject().put("0", new JSONObject()
                        .put("handshake", 4).put("connIdle", 90).put("uplinkOnly", 1).put("downlinkOnly", 1).put("bufferSize", 4))))
                .put("inbounds", arr(new JSONObject().put("tag", "socks").put("listen", "127.0.0.1").put("port", port)
                        .put("protocol", "socks").put("settings", new JSONObject().put("udp", true).put("auth", "noauth"))
                        .put("sniffing", new JSONObject().put("enabled", true).put("routeOnly", true)
                                .put("destOverride", arr("http", "tls")))))
                .put("outbounds", arr(o, frag ? new JSONObject().put("tag", "frag").put("protocol", "freedom")
                                .put("settings", new JSONObject().put("domainStrategy", "AsIs").put("fragment",
                                        new JSONObject().put("packets", "tlshello").put("length", "100-200").put("interval", "10-20")))
                                : new JSONObject().put("tag", "unused").put("protocol", "blackhole"),
                        new JSONObject().put("tag", "direct").put("protocol", "freedom").put("settings", new JSONObject().put("domainStrategy", "UseIPv4")),
                        new JSONObject().put("tag", "block").put("protocol", "blackhole")))
                .put("routing", new JSONObject().put("domainStrategy", "AsIs").put("rules", rules));
    }

    static JSONArray prefix(String p, String[] a) { JSONArray r = new JSONArray(); for (String s : a) r.put(p + s); return r; }
    static JSONArray plain(String[] a) { JSONArray r = new JSONArray(); for (String s : a) r.put(s); return r; }

    // ---------- sing-box ----------
    static JSONObject sbTls(Node n) throws Exception {
        JSONObject t = new JSONObject().put("enabled", true).put("server_name", sniOf(n)).put("insecure", truthy(n.g("insecure")));
        if (!n.g("alpn").isEmpty()) t.put("alpn", split(n.g("alpn")));
        if (!n.proto.equals("hysteria2") && !n.proto.equals("hysteria") && !n.proto.equals("tuic")) {
            t.put("utls", new JSONObject().put("enabled", true).put("fingerprint", n.g("fp").isEmpty() ? "chrome" : n.g("fp")));
            if (n.g("sec").equals("reality"))
                t.put("reality", new JSONObject().put("enabled", true).put("public_key", n.g("pbk")).put("short_id", n.g("sid")));
        }
        return t;
    }

    static JSONObject singbox(Node n, int port) throws Exception {
        JSONObject o = new JSONObject().put("tag", "proxy").put("server", n.a()).put("server_port", n.port);
        switch (n.proto) {
            case "vless": o.put("type", "vless").put("uuid", n.id).put("packet_encoding", "xudp");
                if (!n.g("flow").isEmpty()) o.put("flow", n.g("flow")); break;
            case "vmess": o.put("type", "vmess").put("uuid", n.id).put("alter_id", n.aid).put("security", n.method.isEmpty() ? "auto" : n.method); break;
            case "trojan": o.put("type", "trojan").put("password", n.id); break;
            case "ss": o.put("type", "shadowsocks").put("method", n.method).put("password", n.id); break;
            case "hysteria2":
                o.put("type", "hysteria2").put("password", n.id);
                if (!n.g("obfs").isEmpty()) o.put("obfs", new JSONObject().put("type", n.g("obfs")).put("password", n.g("obfs-password")));
                break;
            case "hysteria":
                o.put("type", "hysteria").put("auth_str", n.g("auth").isEmpty() ? n.id : n.g("auth"))
                        .put("up_mbps", n.g("upmbps").isEmpty() ? 20 : Integer.parseInt(n.g("upmbps")))
                        .put("down_mbps", n.g("downmbps").isEmpty() ? 100 : Integer.parseInt(n.g("downmbps")));
                if (!n.g("obfsParam").isEmpty()) o.put("obfs", n.g("obfsParam"));
                break;
            case "tuic": {
                String[] up = n.id.split(":", 2);
                o.put("type", "tuic").put("uuid", up[0]).put("password", up.length > 1 ? up[1] : "")
                        .put("congestion_control", n.g("congestion_control").isEmpty() ? "bbr" : n.g("congestion_control"))
                        .put("udp_relay_mode", n.g("udp_relay_mode").isEmpty() ? "native" : n.g("udp_relay_mode"));
                break;
            }
            default: throw new Exception("پروتکل پشتیبانی نمی‌شود");
        }
        if (!n.proto.equals("ss") && (n.g("sec").equals("tls") || n.g("sec").equals("reality") || n.proto.equals("hysteria2") || n.proto.equals("hysteria") || n.proto.equals("tuic"))) o.put("tls", sbTls(n));
        if (n.proto.equals("vless") || n.proto.equals("vmess") || n.proto.equals("trojan")) {
            String net = n.g("net"), path = n.g("path").isEmpty() ? "/" : n.g("path"), host = n.hh();
            if (net.equals("ws")) {
                JSONObject t = new JSONObject().put("type", "ws").put("path", path);
                if (!host.isEmpty()) t.put("headers", new JSONObject().put("Host", host));
                o.put("transport", t);
            } else if (net.equals("grpc")) o.put("transport", new JSONObject().put("type", "grpc").put("service_name", n.g("svc")));
            else if (net.equals("httpupgrade")) o.put("transport", new JSONObject().put("type", "httpupgrade").put("path", path).put("host", host));
            else if (net.equals("h2") || net.equals("http")) o.put("transport", new JSONObject().put("type", "http").put("path", path).put("host", split(host)));
        }
        if (Store.getB("mux", false) && n.g("flow").isEmpty() && (n.proto.equals("vless") || n.proto.equals("vmess") || n.proto.equals("trojan")))
            o.put("multiplex", new JSONObject().put("enabled", true).put("protocol", "h2mux").put("max_connections", 4));

        JSONArray rules = new JSONArray();
        rules.put(new JSONObject().put("action", "sniff"));
        rules.put(new JSONObject().put("ip_is_private", true).put("action", "route").put("outbound", "direct"));
        if (Store.getB("blockAds", true)) rules.put(new JSONObject().put("domain_suffix", plain(ADS)).put("action", "reject"));
        if (Store.getB("blockGoogleUpd", false)) rules.put(new JSONObject().put("domain_suffix", plain(GOOGLE_UPD)).put("action", "reject"));
        if (Store.getB("directIr", true)) rules.put(new JSONObject().put("domain_suffix", plain(IR)).put("action", "route").put("outbound", "direct"));
        if (Store.getB("blockQuic", true)) rules.put(new JSONObject().put("network", "udp").put("port", 443).put("action", "reject"));

        return new JSONObject()
                .put("log", new JSONObject().put("level", "warn"))
                .put("inbounds", arr(new JSONObject().put("type", "socks").put("tag", "in").put("listen", "127.0.0.1").put("listen_port", port)))
                .put("outbounds", arr(o, new JSONObject().put("type", "direct").put("tag", "direct")))
                .put("route", new JSONObject().put("rules", rules).put("final", "proxy"));
    }
}
