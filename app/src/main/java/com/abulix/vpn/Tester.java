package com.abulix.vpn;

import android.content.Context;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.ConcurrentHashMap;

/** تست هر کانفیگ: یک هسته‌ی موقت بالا می‌آورد؛ «پینگ» و «ریل دیلی» را از داخل همان کانفیگ می‌گیرد */
final class Tester {
    /** دلیل شکست هر کانفیگ (برای نمایش به کاربر) */
    static final Map<String, String> ERR = new ConcurrentHashMap<>();

    static boolean portOpen(int port) {
        try (Socket s = new Socket()) { s.connect(new InetSocketAddress("127.0.0.1", port), 200); return true; }
        catch (Exception e) { return false; }
    }

    /** {پینگ، ریل دیلی} به میلی‌ثانیه؛ -1 = ناموفق */
    static long[] measure(Context ctx, String link, int port) {
        ERR.remove(link);
        for (int attempt = 0; attempt < 2; attempt++) {
            Process p = null;
            File f = new File(ctx.getFilesDir(), "t" + port + ".json");
            try {
                Cfg.Node n = Cfg.parse(link);
                if (n == null) { ERR.put(link, "لینک نامعتبر"); return new long[]{-1, -1}; }
                n.addr = Net.resolve(n.host);
                String dir = ctx.getApplicationInfo().nativeLibraryDir;
                if (attempt == 1 && !Cfg.hasAlt(n, dir)) break;
                Cfg.Built b = Cfg.build(dir, n, port, true, attempt == 1);
                try (FileOutputStream o = new FileOutputStream(f)) { o.write(b.json.getBytes("UTF-8")); }
                String lib = dir + "/" + b.lib;
                ProcessBuilder pb = b.core.equals("sing-box")
                        ? new ProcessBuilder(lib, "run", "-c", f.getPath(), "-D", ctx.getFilesDir().getPath())
                        : new ProcessBuilder(lib, "run", "-c", f.getPath());
                pb.environment().put("XRAY_LOCATION_ASSET", ctx.getFilesDir().getPath());
                pb.redirectErrorStream(true);
                p = pb.start();
                final Process pp = p;
                new Thread(() -> {
                    try (InputStream in = pp.getInputStream()) { byte[] buf = new byte[1024]; while (in.read(buf) > 0) { } }
                    catch (Exception ignored) { }
                }).start();
                boolean up = false;
                for (int i = 0; i < 25; i++) {
                    Thread.sleep(80);
                    if (portOpen(port)) { up = true; break; }
                    try { p.exitValue(); break; } catch (IllegalThreadStateException ignored) { }
                }
                if (!up) { ERR.put(link, "هسته بالا نیامد (" + b.core + ")"); continue; }   // یک بار با هسته‌ی دیگر
                // Ping = TCP handshake to the node itself. For UDP-only protocols the
                // SOCKS-through-tunnel probe is used because a TCP connect has no meaning.
                long ping = n.udp()
                        ? Net.tunnelPing(Net.socks(port), 2600)
                        : Net.tcpPing(n.a(), n.port);
                // Real delay = first HTTP response through the actual proxy tunnel.
                // Keep the measurements independent; one may succeed while the other fails.
                long real = Net.best(Net.socks(port), 2800);
                if (real < 0) ERR.put(link, "اینترنت از این کانفیگ رد نمی‌شود");
                return new long[]{ping, real};
            } catch (Throwable t) {
                ERR.put(link, Net.why(t instanceof Exception ? (Exception) t : new Exception(String.valueOf(t))));
                return new long[]{-1, -1};
            } finally {
                if (p != null) {
                    try {
                        p.destroy();
                        if (!p.waitFor(350, TimeUnit.MILLISECONDS)) p.destroyForcibly();
                    } catch (InterruptedException interrupted) {
                        p.destroyForcibly();
                        Thread.currentThread().interrupt();
                    } catch (Throwable ignored) { try { p.destroyForcibly(); } catch (Throwable ignoredAgain) { } }
                }
                f.delete();
            }
        }
        return new long[]{-1, -1};
    }

    static long real(Context ctx, String link, int port) { return measure(ctx, link, port)[1]; }
}
