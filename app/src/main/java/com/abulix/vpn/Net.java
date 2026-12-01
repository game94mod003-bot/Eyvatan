package com.abulix.vpn;

import android.os.SystemClock;
import org.json.JSONArray;
import org.json.JSONObject;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.Socket;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** شبکه: دریافت اشتراک با چند روش جایگزین، پینگ واقعی، TCP-ping، تست سرعت، IP خروجی */
final class Net {
    static final String[] UAS = {"v2rayNG/1.9.19", "v2rayN/6.60", "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 Chrome/120.0 Mobile Safari/537.36"};
    /** بعضی پنل‌ها بر اساس User-Agent فرمت دیگری (JSON سینگ‌باکس / Clash) می‌دهند و کانفیگ‌های بیشتری دارند */
    static final String UA_SING = "sing-box/1.11.0";
    static final String UA_CLASH = "ClashMeta/1.18.0";
    static final String UA_HIDDIFY = "HiddifyNext/2.0.0 (android) like ClashMeta v2ray sing-box";

    // مهم: آدرس تست باید HTTPS باشد (اندروید HTTP ساده را روی بعضی مسیرها می‌بندد) و سبک باشد
    static final String[] TEST_URLS = {"https://cp.cloudflare.com/generate_204", "https://www.gstatic.com/generate_204"};

    static final class Res { String body, method; String info = "", title = ""; }
    static final class Redirect extends Exception { final String url; Redirect(String u) { super("redirect"); url = u; } }

    static Proxy socks() { return socks(Cfg.SOCKS); }
    static Proxy socks(int port) { return new Proxy(Proxy.Type.SOCKS, new InetSocketAddress("127.0.0.1", port)); }

    // ---------- TLS بدون بررسی گواهی (فقط آخرین راه برای دریافت اشتراک از پنل‌های با گواهی خودامضا) ----------
    private static SSLContext trustAll() throws Exception {
        TrustManager[] tm = {new X509TrustManager() {
            @Override public void checkClientTrusted(X509Certificate[] c, String a) { }
            @Override public void checkServerTrusted(X509Certificate[] c, String a) { }
            @Override public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
        }};
        SSLContext sc = SSLContext.getInstance("TLS");
        sc.init(null, tm, new SecureRandom());
        return sc;
    }

    // ---------- GET با دنبال کردن ریدایرکت (حتی http→https) ----------
    static String httpGet(String url, Proxy px, int to) throws Exception { return fetch(url, px, to, UAS[0], new Res(), 0, false); }

    static String fetch(String url, Proxy px, int to, String ua, Res out, int depth, boolean insecure) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection(px);
        if (insecure && c instanceof HttpsURLConnection) {
            ((HttpsURLConnection) c).setSSLSocketFactory(trustAll().getSocketFactory());
            ((HttpsURLConnection) c).setHostnameVerifier((h, s) -> true);
        }
        c.setConnectTimeout(to); c.setReadTimeout(to); c.setInstanceFollowRedirects(false);
        c.setRequestProperty("User-Agent", ua);
        c.setRequestProperty("Accept", "*/*");
        int code = c.getResponseCode();
        if (code >= 300 && code < 400 && depth < 6) {
            String loc = c.getHeaderField("Location");
            if (loc != null) return fetch(new URL(new URL(url), loc).toString(), px, to, ua, out, depth + 1, insecure);
        }
        if (code / 100 != 2) throw new Exception("HTTP " + code);
        grab(c, out);
        return new String(readAll(c.getInputStream()), StandardCharsets.UTF_8);
    }

    private static void grab(HttpURLConnection c, Res out) {
        try {
            String ui = c.getHeaderField("Subscription-Userinfo");
            if (ui != null && out.info.isEmpty()) out.info = ui;
            String t = c.getHeaderField("Profile-Title");
            if (t != null && out.title.isEmpty()) out.title = title(t);
        } catch (Exception ignored) { }
    }

    static String title(String t) {
        t = t.trim();
        try {
            if (t.toLowerCase().startsWith("base64:")) return Cfg.b64(t.substring(7)).trim();
            return java.net.URLDecoder.decode(t, "UTF-8").trim();
        } catch (Exception e) { return t; }
    }

    static byte[] readAll(InputStream in) throws Exception {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] b = new byte[8192]; int r;
        while ((r = in.read(b)) > 0) { o.write(b, 0, r); if (o.size() > 8_000_000) break; }
        in.close();
        return o.toByteArray();
    }

    /** با چند User-Agent امتحان می‌کند (فقط اگر سرور جواب داده ولی رد کرده باشد) */
    static String getUA(String url, Proxy px, int to, String[] uas, Res out, boolean insecure) throws Exception {
        Exception last = null;
        for (String ua : uas) {
            try { return fetch(url, px, to, ua, out, 0, insecure); }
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
    static String viaIp(String ip, URL u, String ua, Res out) throws Exception {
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
        for (String line : head.split("\r\n")) {
            String lo = line.toLowerCase();
            if (lo.startsWith("subscription-userinfo:") && out.info.isEmpty()) out.info = line.substring(22).trim();
            if (lo.startsWith("profile-title:") && out.title.isEmpty()) out.title = title(line.substring(14));
        }
        byte[] body = java.util.Arrays.copyOfRange(raw, he + 4, raw.length);
        if (head.toLowerCase().contains("transfer-encoding: chunked")) body = unchunk(body);
        return new String(body, StandardCharsets.UTF_8);
    }

    static String fetchByDoh(URL u, int depth, String ua, Res out) throws Exception {
        Exception last = new Exception("DNS امن: آدرس پیدا نشد");
        for (String ip : doh(u.getHost())) {
            try { return viaIp(ip, u, ua, out); }
            catch (Redirect r) { if (depth < 5) return fetchByDoh(new URL(r.url), depth + 1, ua, out); }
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

    /**
     * دریافت اشتراک: ۱) اینترنت خودت ۲) از طریق پروکسی (اگر وصلی) ۳) DNS امن (DoH) ۴) TLS بدون بررسی گواهی (برای پنل‌های خودامضا)
     * quick=true: اگر سرور جواب HTTP داد (مثل 403) سراغ روش‌های بعدی نرود (برای درخواست‌های ثانویه).
     */
    static Res fetchSub(String url, String[] uas, boolean quick) throws Exception {
        url = url.trim();
        Res r = new Res();
        StringBuilder err = new StringBuilder();
        try { r.body = getUA(url, Proxy.NO_PROXY, 15000, uas, r, false); r.method = "مستقیم"; return r; }
        catch (Exception e) {
            err.append("مستقیم: ").append(why(e));
            if (quick && e.getMessage() != null && e.getMessage().startsWith("HTTP ")) throw e;
        }
        if (AbulixVpnService.state == 2) {
            try { r.body = getUA(url, socks(), 20000, uas, r, false); r.method = "از طریق پروکسی"; return r; }
            catch (Exception e) { err.append(" | پروکسی: ").append(why(e)); }
        }
        try { r.body = fetchByDoh(new URL(url), 0, uas[0], r); r.method = "DNS امن"; return r; }
        catch (Exception e) { err.append(" | DNS امن: ").append(why(e)); }
        if (url.toLowerCase().startsWith("https")) {
            try { r.body = getUA(url, Proxy.NO_PROXY, 15000, uas, r, true); r.method = "مستقیم (گواهی خودامضا)"; return r; }
            catch (Exception e) { err.append(" | گواهی: ").append(why(e)); }
        }
        throw new Exception(err.toString());
    }

    static Res fetchSub(String url) throws Exception { return fetchSub(url, UAS, false); }

    // ---------- tests ----------
    static long delay(String url, Proxy px, int to) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection(px);
            int timeout = Math.max(900, Math.min(to, 1800));
            c.setConnectTimeout(timeout);
            c.setReadTimeout(timeout);
            c.setInstanceFollowRedirects(false);
            c.setRequestProperty("User-Agent", UAS[0]);
            c.setRequestProperty("Accept", "*/*");
            c.setUseCaches(false);
            long t = SystemClock.elapsedRealtime();
            int code = c.getResponseCode();
            long elapsed = SystemClock.elapsedRealtime() - t;
            return code >= 200 && code < 500 ? Math.max(1, elapsed) : -1;
        } catch (Exception e) {
            return -1;
        } finally {
            if (c != null) try { c.disconnect(); } catch (Throwable ignored) { }
        }
    }

    static long delay(String url, boolean proxy, int to) { return delay(url, proxy ? socks() : Proxy.NO_PROXY, to); }

    /** «ریل‌دیلی»: زمان پاسخ HTTP(S) از داخل تونل؛ دو نمونه از نخستین مقصد پاسخ‌گو. */
    static long best(Proxy px, int to) {
        String selected = null;
        long first = -1;
        for (String endpoint : TEST_URLS) {
            first = delay(endpoint, px, to);
            if (first >= 0) { selected = endpoint; break; }
        }
        if (selected == null) return -1;
        long second = delay(selected, px, to);
        if (second < 0) return first;
        return Math.max(1, (first + second) / 2L);
    }

    static long ping() { return best(socks(), 6000); }

    /**
     * RTT تونل برای پروتکل‌های UDP-only: دو نمونه‌ی کوتاه از شروع اتصال SOCKS تا پاسخ HTTP.
     * این معیار جایگزین پینگ TCP مستقیم است؛ ICMP واقعی از API عمومی VPN قابل‌اندازه‌گیری نیست.
     */
    static long tunnelPing(Proxy px, int to) {
        int timeout = Math.max(900, Math.min(to, 1800));
        long[] samples = new long[2];
        int count = 0;
        for (int i = 0; i < samples.length; i++) {
            Socket socket = null;
            try {
                socket = new Socket(px);
                socket.setSoTimeout(timeout);
                long started = SystemClock.elapsedRealtime();
                socket.connect(InetSocketAddress.createUnresolved("cp.cloudflare.com", 80), timeout);
                socket.getOutputStream().write(("GET /generate_204 HTTP/1.1\r\n"
                        + "Host: cp.cloudflare.com\r\n"
                        + "Connection: close\r\n"
                        + "User-Agent: Abulix-RTT/1.0\r\n\r\n").getBytes(StandardCharsets.ISO_8859_1));
                socket.getOutputStream().flush();
                int firstByte = socket.getInputStream().read();
                long elapsed = SystemClock.elapsedRealtime() - started;
                if (firstByte >= 0) samples[count++] = Math.max(1, elapsed);
            } catch (Exception ignored) {
                // Continue with the remaining sample; one transient timeout must not erase good samples.
            } finally {
                if (socket != null) try { socket.close(); } catch (Exception ignored) { }
            }
        }
        if (count == 0) return -1;
        java.util.Arrays.sort(samples, 0, count);
        return samples[count / 2];
    }

    private static final Map<String, String> DNS_CACHE = new ConcurrentHashMap<>();

    /**
     * Server RTT: TCP handshake directly to the selected node, outside the tunnel.
     * This is intentionally distinct from the HTTP real-delay measured through SOCKS.
     */
    static long tcpPing(String host, int port) {
        if (host == null || host.trim().isEmpty() || port < 1 || port > 65535) return -1;
        try {
            String ip = host;
            if (!host.matches("^[0-9.]+$") && !host.contains(":")) {
                ip = DNS_CACHE.get(host);
                if (ip == null) {
                    ip = resolve(host);
                    if (!bogus(ip)) DNS_CACHE.put(host, ip);
                }
            }
            if (bogus(ip)) return -1;
            long sum = 0;
            int valid = 0;
            for (int i = 0; i < 2; i++) {
                try (Socket socket = new Socket()) {
                    long started = SystemClock.elapsedRealtime();
                    socket.connect(new InetSocketAddress(ip, port), 1300);
                    long sample = Math.max(1, SystemClock.elapsedRealtime() - started);
                    sum += sample;
                    valid++;
                } catch (Exception ignored) {
                    // A second short sample can still succeed after a transient network loss.
                }
            }
            return valid == 0 ? -1 : Math.max(1, sum / valid);
        } catch (Exception e) { return -1; }
    }

    /** سرعت دانلود تقریبی (Mbps) از داخل پروکسی؛ کم‌مصرف: حداکثر maxBytes بایت. -1 = ناموفق */
    static double speedMbps(Proxy px, int maxBytes, int maxMs) {
        String[] urls = {"https://speed.cloudflare.com/__down?bytes=" + maxBytes, "https://cachefly.cachefly.net/1mb.test"};
        for (String u : urls) {
            HttpURLConnection c = null;
            try {
                c = (HttpURLConnection) new URL(u).openConnection(px);
                c.setConnectTimeout(8000); c.setReadTimeout(8000); c.setUseCaches(false);
                c.setRequestProperty("User-Agent", UAS[0]);
                long t0 = SystemClock.elapsedRealtime(), tf = -1, total = 0;
                InputStream in = c.getInputStream();
                byte[] buf = new byte[16384]; int r;
                while ((r = in.read(buf)) > 0) {
                    long now = SystemClock.elapsedRealtime();
                    if (tf < 0) tf = now;
                    total += r;
                    if (total >= maxBytes || now - t0 > maxMs) break;
                }
                in.close();
                long dt = SystemClock.elapsedRealtime() - (tf < 0 ? t0 : tf);
                if (total < 60_000 || dt <= 0) continue;
                return total * 8.0 / (dt / 1000.0) / 1e6;
            } catch (Exception ignored) {
            } finally { if (c != null) { try { c.disconnect(); } catch (Exception ignored) { } } }
        }
        return -1;
    }

    /** {ip, کشور، کد کشور} */
    static String[] ipInfo() {
        try {
            JSONObject j = new JSONObject(httpGet("https://ipwho.is/", socks(), 8000));
            if (j.optBoolean("success", true)) return new String[]{j.optString("ip"), j.optString("country"), j.optString("country_code")};
        } catch (Exception ignored) { }
        try {
            JSONObject j = new JSONObject(httpGet("https://ipinfo.io/json", socks(), 8000));
            return new String[]{j.optString("ip"), j.optString("country"), j.optString("country")};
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
