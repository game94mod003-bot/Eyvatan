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
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.Socket;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** شبکه: دریافت اشتراک با چند روش جایگزین، پینگ واقعی، IP خروجی */
final class Net {
    static final String[] UAS = {"v2rayNG/1.9.19", "v2rayN/6.60", "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 Chrome/120.0 Mobile Safari/537.36"};
    static final String TEST_URL = "http://cp.cloudflare.com/generate_204";

    static final class Res { String body, method; }
    static final class Redirect extends Exception { final String url; Redirect(String u) { super("redirect"); url = u; } }

    static Proxy socks() { return socks(Cfg.SOCKS); }
    static Proxy socks(int port) { return new Proxy(Proxy.Type.SOCKS, new InetSocketAddress("127.0.0.1", port)); }

    // ---------- GET با دنبال کردن ریدایرکت (حتی http→https) ----------
    static String httpGet(String url, Proxy px, int to) throws Exception { return httpGet(url, px, to, UAS[0], 0); }

    static String httpGet(String url, Proxy px, int to, String ua, int depth) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection(px);
        c.setConnectTimeout(to); c.setReadTimeout(to); c.setInstanceFollowRedirects(false);
        c.setRequestProperty("User-Agent", ua);
        c.setRequestProperty("Accept", "*/*");
        int code = c.getResponseCode();
        if (code >= 300 && code < 400 && depth < 6) {
            String loc = c.getHeaderField("Location");
            if (loc != null) return httpGet(new URL(new URL(url), loc).toString(), px, to, ua, depth + 1);
        }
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

    /** با چند User-Agent امتحان می‌کند (فقط اگر سرور جواب داده ولی رد کرده باشد) */
    static String getUA(String url, Proxy px, int to) throws Exception {
        Exception last = null;
        for (String ua : UAS) {
            try { return httpGet(url, px, to, ua, 0); }
            catch (Exception e) {
                last = e;
                if (e.getMessage() == null || !e.getMessage().startsWith("HTTP ")) throw e; // خطای شبکه؛ UA مشکل نیست
            }
        }
        throw last;
    }

    // ---------- DoH ----------
    static final String[] DOH = {
            "https://1.1.1.1/dns-query?name=%s&type=A",
            "https://8.8.8.8/resolve?name=%s&type=A",
            "https://1.0.0.1/dns-query?name=%s&type=A",
            "https://8.8.4.4/resolve?name=%s&type=A"};

    static boolean bogus(String ip) {
        return ip.startsWith("10.") || ip.startsWith("127.") || ip.startsWith("0.") || ip.startsWith("192.168.")
                || ip.startsWith("169.254.") || ip.matches("^172\\.(1[6-9]|2\\d|3[01])\\..*");
    }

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
                    if (r.optInt("type") == 1 && !bogus(r.getString("data"))) ips.add(r.getString("data"));
                }
                if (!ips.isEmpty()) return ips;
            } catch (Exception ignored) { }
        }
        return ips;
    }

    /** آدرس سرور → IP. اول DNS گوشی؛ اگر خراب/جعلی بود DNS امن (DoH) */
    static String resolve(String host) throws Exception {
        if (host.matches("^[0-9.]+$") || host.contains(":")) return host;
        String sys = null;
        try {
            InetAddress[] all = InetAddress.getAllByName(host);
            for (InetAddress a : all) if (a instanceof java.net.Inet4Address) { sys = a.getHostAddress(); break; }
            if (sys == null && all.length > 0) sys = all[0].getHostAddress();
        } catch (Exception ignored) { }
        if (sys != null && !bogus(sys)) return sys;
        List<String> l = doh(host);
        if (!l.isEmpty()) return l.get(0);
        if (sys != null) return sys;
        throw new Exception("آدرس سرور پیدا نشد: " + host);
    }

    /** اتصال مستقیم به IP با SNI/Host اصلی و بررسی گواهی */
    static String viaIp(String ip, URL u, String ua) throws Exception {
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
        String req = "GET " + path + " HTTP/1.1\r\nHost: " + u.getHost() + "\r\nUser-Agent: " + ua
                + "\r\nAccept: */*\r\nAccept-Encoding: identity\r\nConnection: close\r\n\r\n";
        s.getOutputStream().write(req.getBytes(StandardCharsets.UTF_8));
        s.getOutputStream().flush();
        byte[] raw = readAll(s.getInputStream());
        s.close();
        int he = indexOf(raw, "\r\n\r\n".getBytes());
        if (he < 0) throw new Exception("پاسخ نامعتبر");
        String head = new String(raw, 0, he, StandardCharsets.ISO_8859_1);
        String status = head.split("\r\n")[0];
        if (status.matches("HTTP/\\S+ 30\\d.*")) {
            for (String line : head.split("\r\n")) if (line.toLowerCase().startsWith("location:"))
                throw new Redirect(new URL(u, line.substring(9).trim()).toString());
        }
        if (!status.contains(" 200")) throw new Exception(status);
        byte[] body = java.util.Arrays.copyOfRange(raw, he + 4, raw.length);
        if (head.toLowerCase().contains("transfer-encoding: chunked")) body = unchunk(body);
        return new String(body, StandardCharsets.UTF_8);
    }

    static String fetchByDoh(URL u, int depth) throws Exception {
        Exception last = new Exception("DNS امن: آدرس پیدا نشد");
        for (String ip : doh(u.getHost())) {
            try { return viaIp(ip, u, UAS[0]); }
            catch (Redirect r) { if (depth < 5) return fetchByDoh(new URL(r.url), depth + 1); }
            catch (Exception e) { last = e; }
        }
        throw last;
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

    static String why(Exception e) {
        String m = e.getMessage();
        if (m == null) m = e.getClass().getSimpleName();
        return m.length() > 60 ? m.substring(0, 60) : m;
    }

    /** دریافت اشتراک: ۱) اینترنت خودت ۲) از طریق پروکسی (اگر وصلی) ۳) DNS امن (DoH) */
    static Res fetchSub(String url) throws Exception {
        Res r = new Res();
        StringBuilder err = new StringBuilder();
        try { r.body = getUA(url, Proxy.NO_PROXY, 15000); r.method = "مستقیم"; return r; }
        catch (Exception e) { err.append("مستقیم: ").append(why(e)); }
        if (AbulixVpnService.state == 2) {
            try { r.body = getUA(url, socks(), 20000); r.method = "از طریق پروکسی"; return r; }
            catch (Exception e) { err.append(" | پروکسی: ").append(why(e)); }
        }
        try { r.body = fetchByDoh(new URL(url), 0); r.method = "DNS امن"; return r; }
        catch (Exception e) { err.append(" | DNS امن: ").append(why(e)); }
        throw new Exception(err.toString());
    }

    // ---------- tests ----------
    static long delay(String url, Proxy px, int to) {
        try {
            HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection(px);
            c.setConnectTimeout(to); c.setReadTimeout(to); c.setInstanceFollowRedirects(false);
            c.setRequestProperty("User-Agent", UAS[0]);
            long t = SystemClock.elapsedRealtime();
            int code = c.getResponseCode();
            long d = SystemClock.elapsedRealtime() - t;
            c.disconnect();
            return code < 600 ? d : -1;
        } catch (Exception e) { return -1; }
    }

    static long delay(String url, boolean proxy, int to) { return delay(url, proxy ? socks() : Proxy.NO_PROXY, to); }

    static long ping() {
        long a = delay(TEST_URL, true, 6000);
        long b = delay(TEST_URL, true, 6000);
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

    static String flag(String cc) {
        if (cc == null || cc.length() != 2) return "🌐";
        cc = cc.toUpperCase();
        return new String(Character.toChars(0x1F1E6 + cc.charAt(0) - 'A')) + new String(Character.toChars(0x1F1E6 + cc.charAt(1) - 'A'));
    }
}
