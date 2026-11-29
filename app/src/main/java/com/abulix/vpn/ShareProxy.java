package com.abulix.vpn;

import android.content.Context;
import android.net.wifi.WifiManager;
import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * پروکسی اشتراکی (SOCKS5 + HTTP روی یک پورت): کامپیوتر یا گوشی دیگر در همان شبکه‌ی وای‌فای/هات‌اسپات
 * می‌تواند از VPN همین گوشی استفاده کند. همه‌ی اتصال‌ها و ترافیک شمرده و لاگ می‌شوند.
 */
final class ShareProxy {
    static final class Ev { long t; String client, target, status; }
    static final class Client {
        String ip; volatile long last;
        final AtomicInteger conns = new AtomicInteger();
        final AtomicLong up = new AtomicLong(), dn = new AtomicLong();
    }

    static volatile boolean running;
    static volatile int port = 8888;
    static volatile String user = "", pass = "";
    static final AtomicInteger active = new AtomicInteger();
    static final AtomicLong totUp = new AtomicLong(), totDn = new AtomicLong(), totConns = new AtomicLong();
    static final List<Ev> EV = new LinkedList<>();
    static final Map<String, Client> CLIENTS = new ConcurrentHashMap<>();

    private static final long[] bUp = new long[60], bDn = new long[60], stamp = new long[60];
    private static final Object BL = new Object();
    private static ServerSocket ss;
    private static ExecutorService pool;
    private static WifiManager.WifiLock wl;

    /** null = موفق، وگرنه متن خطا */
    static synchronized String start(Context ctx, int p, String u, String pw) {
        stop();
        try {
            ss = new ServerSocket();
            ss.setReuseAddress(true);
            ss.bind(new InetSocketAddress(p), 64);
        } catch (IOException e) {
            ss = null;
            return "پورت " + p + " در دسترس نیست: " + (e.getMessage() == null ? "" : e.getMessage());
        }
        port = p; user = u == null ? "" : u; pass = pw == null ? "" : pw;
        synchronized (EV) { EV.clear(); }
        CLIENTS.clear(); totUp.set(0); totDn.set(0); totConns.set(0); active.set(0);
        synchronized (BL) { java.util.Arrays.fill(stamp, 0); java.util.Arrays.fill(bUp, 0); java.util.Arrays.fill(bDn, 0); }
        pool = Executors.newCachedThreadPool();
        running = true;
        try {
            WifiManager wm = (WifiManager) ctx.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            wl = wm.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "abulix:share");
            wl.setReferenceCounted(false);
            wl.acquire();
        } catch (Throwable ignored) { }
        final ServerSocket server = ss;
        final ExecutorService ex = pool;
        new Thread(() -> {
            while (running) {
                try {
                    final Socket c = server.accept();
                    if (!allowed(c) || active.get() >= 300) { closeQ(c); continue; }
                    ex.execute(() -> handle(c));
                } catch (Throwable e) { if (!running) break; }
            }
        }, "abulix-share-accept").start();
        return null;
    }

    static synchronized void stop() {
        running = false;
        try { if (ss != null) ss.close(); } catch (Exception ignored) { }
        ss = null;
        try { if (pool != null) pool.shutdownNow(); } catch (Exception ignored) { }
        pool = null;
        try { if (wl != null && wl.isHeld()) wl.release(); } catch (Exception ignored) { }
        wl = null;
    }

    /** فقط دستگاه‌های شبکه‌ی داخلی (وای‌فای/هات‌اسپات) اجازه‌ی استفاده دارند، نه اینترنت */
    private static boolean allowed(Socket c) {
        InetAddress a = c.getInetAddress();
        if (a == null) return false;
        byte[] b = a.getAddress();
        return a.isSiteLocalAddress() || a.isLoopbackAddress() || a.isLinkLocalAddress() || (b.length == 16 && (b[0] & 0xFE) == 0xFC);
    }

    static List<String> localIps() {
        List<String> r = new ArrayList<>();
        try {
            Enumeration<NetworkInterface> en = NetworkInterface.getNetworkInterfaces();
            while (en.hasMoreElements()) {
                NetworkInterface ni = en.nextElement();
                if (!ni.isUp() || ni.isLoopback()) continue;
                String nm = ni.getName();
                if (nm.startsWith("tun") || nm.startsWith("rmnet") || nm.startsWith("ccmni") || nm.startsWith("v4-")) continue;
                for (InetAddress a : Collections.list(ni.getInetAddresses()))
                    if (a instanceof Inet4Address && a.isSiteLocalAddress()) r.add(a.getHostAddress());
            }
        } catch (Throwable ignored) { }
        return r;
    }

    // ---------------- آمار ----------------
    private static void event(String client, String target, String status) {
        Ev e = new Ev(); e.t = System.currentTimeMillis(); e.client = client; e.target = target; e.status = status;
        synchronized (EV) { EV.add(e); while (EV.size() > 200) EV.remove(0); }
    }

    private static void addBytes(Client cl, boolean upDir, long n) {
        long sec = System.currentTimeMillis() / 1000;
        int i = (int) (sec % 60);
        synchronized (BL) {
            if (stamp[i] != sec) { stamp[i] = sec; bUp[i] = 0; bDn[i] = 0; }
            if (upDir) bUp[i] += n; else bDn[i] += n;
        }
        if (upDir) { totUp.addAndGet(n); cl.up.addAndGet(n); } else { totDn.addAndGet(n); cl.dn.addAndGet(n); }
        cl.last = System.currentTimeMillis();
    }

    /** ترافیک ۶۰ ثانیه‌ی اخیر (بایت در هر ثانیه) */
    static void last60(float[] up, float[] dn) {
        long now = System.currentTimeMillis() / 1000;
        synchronized (BL) {
            for (int k = 0; k < 60; k++) {
                long s = now - 59 + k;
                int i = (int) (s % 60);
                boolean ok = stamp[i] == s;
                up[k] = ok ? bUp[i] : 0; dn[k] = ok ? bDn[i] : 0;
            }
        }
    }

    // ---------------- اتصال ----------------
    private static void closeQ(Socket s) { try { if (s != null) s.close(); } catch (Exception ignored) { } }

    private static void readFully(InputStream in, byte[] b) throws IOException {
        int o = 0;
        while (o < b.length) { int r = in.read(b, o, b.length - o); if (r < 0) throw new IOException("eof"); o += r; }
    }

    private static Socket openUpstream(String host, int p) {
        Socket u = new Socket(Net.socks());
        try {
            try { u.setReceiveBufferSize(262144); u.setSendBufferSize(262144); } catch (Exception ignored) { }
            u.connect(InetSocketAddress.createUnresolved(host, p), 15000);
            u.setTcpNoDelay(true);
            return u;
        } catch (IOException e) { closeQ(u); return null; }
    }

    private static void handle(Socket c) {
        String ip = c.getInetAddress().getHostAddress();
        Client cl = CLIENTS.get(ip);
        if (cl == null) { cl = new Client(); cl.ip = ip; CLIENTS.put(ip, cl); }
        cl.last = System.currentTimeMillis(); cl.conns.incrementAndGet();
        active.incrementAndGet(); totConns.incrementAndGet();
        Socket up = null;
        try {
            c.setTcpNoDelay(true); c.setSoTimeout(15000);
            try { c.setReceiveBufferSize(262144); c.setSendBufferSize(262144); } catch (Exception ignored) { }
            BufferedInputStream in = new BufferedInputStream(c.getInputStream(), 8192);
            OutputStream out = c.getOutputStream();
            int b = in.read();
            if (b < 0) return;
            up = b == 5 ? socks5(in, out, ip) : http(b, in, out, ip);
            if (up == null) return;
            c.setSoTimeout(180000); up.setSoTimeout(180000);
            pipe(c, in, out, up, cl);
        } catch (Throwable ignored) {
        } finally {
            closeQ(up); closeQ(c);
            active.decrementAndGet();
        }
    }

    private static Socket socks5(InputStream in, OutputStream out, String ip) throws IOException {
        int n = in.read();
        if (n < 0) return null;
        byte[] m = new byte[n]; readFully(in, m);
        boolean needAuth = !user.isEmpty();
        int pick = -1;
        for (byte x : m) { if (needAuth && x == 2) pick = 2; if (!needAuth && x == 0) pick = 0; }
        if (pick < 0) { out.write(new byte[]{5, (byte) 0xFF}); out.flush(); event(ip, "-", "✕ رمز لازم است"); return null; }
        out.write(new byte[]{5, (byte) pick}); out.flush();
        if (pick == 2) {
            in.read();
            byte[] u = new byte[in.read()]; readFully(in, u);
            byte[] p = new byte[in.read()]; readFully(in, p);
            boolean ok = user.equals(new String(u, "UTF-8")) && pass.equals(new String(p, "UTF-8"));
            out.write(new byte[]{1, (byte) (ok ? 0 : 1)}); out.flush();
            if (!ok) { event(ip, "-", "✕ رمز اشتباه"); return null; }
        }
        byte[] h = new byte[4]; readFully(in, h);
        if (h[1] != 1) { reply(out, 7); return null; }
        String host;
        if (h[3] == 1) { byte[] a = new byte[4]; readFully(in, a); host = (a[0] & 255) + "." + (a[1] & 255) + "." + (a[2] & 255) + "." + (a[3] & 255); }
        else if (h[3] == 3) { byte[] a = new byte[in.read()]; readFully(in, a); host = new String(a, "UTF-8"); }
        else if (h[3] == 4) { byte[] a = new byte[16]; readFully(in, a); host = InetAddress.getByAddress(a).getHostAddress(); }
        else { reply(out, 8); return null; }
        int p = (in.read() << 8) | in.read();
        String tgt = host + ":" + p;
        Socket u = openUpstream(host, p);
        if (u == null) { reply(out, 5); event(ip, tgt, "✕ ناموفق"); return null; }
        reply(out, 0);
        event(ip, tgt, "✓ SOCKS5");
        return u;
    }

    private static void reply(OutputStream out, int rep) throws IOException {
        out.write(new byte[]{5, (byte) rep, 0, 1, 0, 0, 0, 0, 0, 0}); out.flush();
    }

    private static void httpErr(OutputStream out, String line, String extra) throws IOException {
        out.write(("HTTP/1.1 " + line + "\r\n" + extra + "Content-Length: 0\r\nConnection: close\r\n\r\n").getBytes("ISO-8859-1")); out.flush();
    }

    private static Socket http(int first, InputStream in, OutputStream out, String ip) throws IOException {
        ByteArrayOutputStream hb = new ByteArrayOutputStream();
        hb.write(first);
        int s = 0;   // پیدا کردن \r\n\r\n
        int ch;
        while (hb.size() < 16384 && (ch = in.read()) >= 0) {
            hb.write(ch);
            s = (ch == '\r' && (s == 0 || s == 2)) ? s + 1 : (ch == '\n' && (s == 1 || s == 3)) ? s + 1 : 0;
            if (s == 4) break;
        }
        String head = new String(hb.toByteArray(), "ISO-8859-1");
        String[] lines = head.split("\r\n");
        String[] rl = lines[0].split(" ");
        if (rl.length < 3) return null;
        String method = rl[0], target = rl[1], ver = rl[2];
        if (!user.isEmpty()) {
            String want = "Basic " + android.util.Base64.encodeToString((user + ":" + pass).getBytes("UTF-8"), android.util.Base64.NO_WRAP);
            boolean ok = false;
            for (String l : lines) if (l.toLowerCase().startsWith("proxy-authorization:") && l.substring(20).trim().equals(want)) ok = true;
            if (!ok) { httpErr(out, "407 Proxy Authentication Required", "Proxy-Authenticate: Basic realm=\"Abulix\"\r\n"); event(ip, "-", "✕ رمز لازم است"); return null; }
        }
        String host; int p;
        if (method.equalsIgnoreCase("CONNECT")) {
            int c = target.lastIndexOf(':');
            host = c > 0 ? target.substring(0, c) : target; p = c > 0 ? Cfg.toInt(target.substring(c + 1), 443) : 443;
            if (host.startsWith("[") && host.endsWith("]")) host = host.substring(1, host.length() - 1);
            Socket u = openUpstream(host, p);
            if (u == null) { httpErr(out, "502 Bad Gateway", ""); event(ip, target, "✕ ناموفق"); return null; }
            out.write("HTTP/1.1 200 Connection Established\r\n\r\n".getBytes("ISO-8859-1")); out.flush();
            event(ip, target, "✓ HTTPS");
            return u;
        }
        if (!target.toLowerCase().startsWith("http://")) { httpErr(out, "400 Bad Request", ""); return null; }
        String rest = target.substring(7);
        int sl = rest.indexOf('/');
        String hp = sl < 0 ? rest : rest.substring(0, sl), path = sl < 0 ? "/" : rest.substring(sl);
        int c = hp.lastIndexOf(':');
        host = c > 0 && !hp.endsWith("]") ? hp.substring(0, c) : hp; p = c > 0 && !hp.endsWith("]") ? Cfg.toInt(hp.substring(c + 1), 80) : 80;
        Socket u = openUpstream(host, p);
        if (u == null) { httpErr(out, "502 Bad Gateway", ""); event(ip, hp, "✕ ناموفق"); return null; }
        StringBuilder sb = new StringBuilder(method).append(' ').append(path).append(' ').append(ver).append("\r\n");
        for (int i = 1; i < lines.length; i++) {
            String l = lines[i], lo = l.toLowerCase();
            if (l.isEmpty() || lo.startsWith("proxy-") || lo.startsWith("connection:")) continue;
            sb.append(l).append("\r\n");
        }
        sb.append("Connection: close\r\n\r\n");
        u.getOutputStream().write(sb.toString().getBytes("ISO-8859-1")); u.getOutputStream().flush();
        event(ip, hp + path, "✓ HTTP");
        return u;
    }

    private static void pipe(final Socket c, final InputStream cin, final OutputStream cout, final Socket u, final Client cl) {
        final ExecutorService ex = pool;
        if (ex == null) return;
        ex.execute(() -> {
            try {
                OutputStream uo = u.getOutputStream();
                byte[] buf = new byte[65536]; int r;
                while ((r = cin.read(buf)) > 0) { uo.write(buf, 0, r); addBytes(cl, true, r); }
                try { u.shutdownOutput(); } catch (Exception ignored) { }
            } catch (Throwable ignored) { }
        });
        try {
            InputStream ui = u.getInputStream();
            byte[] buf = new byte[65536]; int r;
            while ((r = ui.read(buf)) > 0) { cout.write(buf, 0, r); addBytes(cl, false, r); }
        } catch (Throwable ignored) { }
    }
}
