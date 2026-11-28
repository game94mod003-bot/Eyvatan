package com.abulix.vpn;

import android.os.SystemClock;
import org.json.JSONArray;
import org.json.JSONObject;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.Socket;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** شبکه: دریافت اشتراک با چند روش جایگزین، پینگ واقعی، IP خروجی */
final class Net {
    static final String UA = "v2rayN/6.60 Abulix/1.0";

    static final class Res { String body, method; }

    static Proxy socks() { return new Proxy(Proxy.Type.SOCKS, new InetSocketAddress("127.0.0.1", Cfg.SOCKS)); }

    static String httpGet(String url, Proxy px, int to) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection(px);
        c.setConnectTimeout(to); c.setReadTimeout(to);
        c.setRequestProperty("User-Agent", UA);
        int code = c.getResponseCode();
        if (code / 100 != 2) throw new Exception("HTTP " + code);
        return new String(readAll(c.getInputStream()), StandardCharsets.UTF_8);
    }

    static byte[] readAll(InputStream in) throws Exception {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] b = new byte[8192]; int r;
        while ((r = in.read(b)) > 0) { o.write(b, 0, r); if (o.size() > 8_000_000) break; }
        in.close();
        return o.toByteArray();
    }

    // ---------- DoH ----------
    static final String[] DOH = {
            "https://1.1.1.1/dns-query?name=%s&type=A",
            "https://8.8.8.8/resolve?name=%s&type=A",
            "https://1.0.0.1/dns-query?name=%s&type=A",
            "https://8.8.4.4/resolve?name=%s&type=A"};

    static List<String> doh(String host) {
        List<String> ips = new ArrayList<>();
        for (String t : DOH) {
            try {
                HttpURLConnection c = (HttpURLConnection) new URL(String.format(t, host)).openConnection();
                c.setConnectTimeout(5000); c.setReadTimeout(5000);
                c.setRequestProperty("Accept", "application/dns-json");
                if (c.getResponseCode() != 200) continue;
                JSONObject j = new JSONObject(new String(readAll(c.getInputStream()), StandardCharsets.UTF_8));
                JSONArray a = j.optJSONArray("Answer");
                if (a != null) for (int i = 0; i < a.length(); i++) {
                    JSONObject r = a.getJSONObject(i);
                    if (r.optInt("type") == 1) ips.add(r.getString("data"));
                }
                if (!ips.isEmpty()) return ips;
            } catch (Exception ignored) { }
        }
        return ips;
    }

    /** اتصال مستقیم به IP با SNI/Host اصلی و بررسی گواهی */
    static String viaIp(String ip, URL u) throws Exception {
        boolean tls = u.getProtocol().equals("https");
        int port = u.getPort() > 0 ? u.getPort() : (tls ? 443 : 80);
        Socket s = new Socket();
        s.connect(new InetSocketAddress(ip, port), 8000);
        s.setSoTimeout(12000);
        if (tls) {
            SSLSocket ss = (SSLSocket) ((SSLSocketFactory) SSLSocketFactory.getDefault()).createSocket(s, u.getHost(), port, true);
            ss.startHandshake();
            if (!HttpsURLConnection.getDefaultHostnameVerifier().verify(u.getHost(), ss.getSession()))
                throw new Exception("گواهی نامعتبر");
            s = ss;
        }
        String path = u.getFile().isEmpty() ? "/" : u.getFile();
        String req = "GET " + path + " HTTP/1.1\r\nHost: " + u.getHost() + "\r\nUser-Agent: " + UA
                + "\r\nAccept: */*\r\nAccept-Encoding: identity\r\nConnection: close\r\n\r\n";
        s.getOutputStream().write(req.getBytes(StandardCharsets.UTF_8));
        s.getOutputStream().flush();
        byte[] raw = readAll(s.getInputStream());
        s.close();
        int he = indexOf(raw, "\r\n\r\n".getBytes());
        if (he < 0) throw new Exception("پاسخ نامعتبر");
        String head = new String(raw, 0, he, StandardCharsets.ISO_8859_1);
        String status = head.split("\r\n")[0];
        if (!status.contains(" 200")) throw new Exception(status);
        byte[] body = java.util.Arrays.copyOfRange(raw, he + 4, raw.length);
        if (head.toLowerCase().contains("transfer-encoding: chunked")) body = unchunk(body);
        return new String(body, StandardCharsets.UTF_8);
    }

    static int indexOf(byte[] a, byte[] p) {
        outer:
        for (int i = 0; i <= a.length - p.length; i++) {
            for (int j = 0; j < p.length; j++) if (a[i + j] != p[j]) continue outer;
            return i;
        }
        return -1;
    }

    static byte[] unchunk(byte[] b) throws Exception {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        int i = 0;
        while (i < b.length) {
            int e = indexOf(java.util.Arrays.copyOfRange(b, i, Math.min(b.length, i + 20)), "\r\n".getBytes());
            if (e < 0) break;
            int len = Integer.parseInt(new String(b, i, e, StandardCharsets.ISO_8859_1).trim().split(";")[0], 16);
            i += e + 2;
            if (len == 0) break;
            o.write(b, i, Math.min(len, b.length - i));
            i += len + 2;
        }
        return o.toByteArray();
    }

    /** دریافت اشتراک: ۱) اینترنت خودت ۲) از طریق پروکسی (اگر وصلی) ۳) DNS-over-HTTPS با چند سرور */
    static Res fetchSub(String url) throws Exception {
        Res r = new Res();
        try { r.body = httpGet(url, Proxy.NO_PROXY, 10000); r.method = "مستقیم"; return r; } catch (Exception ignored) { }
        if (AbulixVpnService.state == 2) {
            try { r.body = httpGet(url, socks(), 15000); r.method = "از طریق پروکسی"; return r; } catch (Exception ignored) { }
        }
        URL u = new URL(url);
        List<String> ips = doh(u.getHost());
        for (String ip : ips) {
            try { r.body = viaIp(ip, u); r.method = "DNS امن (" + ip + ")"; return r; } catch (Exception ignored) { }
        }
        throw new Exception("همه‌ی روش‌ها شکست خورد");
    }

    // ---------- tests ----------
    static long delay(String url, boolean proxy, int to) {
        try {
            HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection(proxy ? socks() : Proxy.NO_PROXY);
            c.setConnectTimeout(to); c.setReadTimeout(to); c.setInstanceFollowRedirects(false);
            c.setRequestProperty("User-Agent", UA);
            long t = SystemClock.elapsedRealtime();
            int code = c.getResponseCode();
            long d = SystemClock.elapsedRealtime() - t;
            c.disconnect();
            return code < 600 ? d : -1;
        } catch (Exception e) { return -1; }
    }

    static long ping() {
        long a = delay("http://cp.cloudflare.com/generate_204", true, 6000);
        long b = delay("http://cp.cloudflare.com/generate_204", true, 6000);
        if (a < 0) return b;
        if (b < 0) return a;
        return Math.min(a, b);
    }

    /** {ip, کشور، کد کشور} */
    static String[] ipInfo() {
        try {
            JSONObject j = new JSONObject(httpGet("https://ipwho.is/", socks(), 8000));
            if (j.optBoolean("success", true)) return new String[]{j.optString("ip"), j.optString("country"), j.optString("country_code")};
        } catch (Exception ignored) { }
        try {
            JSONObject j = new JSONObject(httpGet("http://ip-api.com/json/?fields=query,country,countryCode", socks(), 8000));
            return new String[]{j.optString("query"), j.optString("country"), j.optString("countryCode")};
        } catch (Exception e) { return null; }
    }

    static long tcpPing(String host, int port) {
        try {
            Socket s = new Socket();
            long t = SystemClock.elapsedRealtime();
            s.connect(new InetSocketAddress(host, port), 3000);
            long d = SystemClock.elapsedRealtime() - t;
            s.close();
            return d;
        } catch (Exception e) { return -1; }
    }

    static String flag(String cc) {
        if (cc == null || cc.length() != 2) return "🌐";
        cc = cc.toUpperCase();
        return new String(Character.toChars(0x1F1E6 + cc.charAt(0) - 'A')) + new String(Character.toChars(0x1F1E6 + cc.charAt(1) - 'A'));
    }
}
