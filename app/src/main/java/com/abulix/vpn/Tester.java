package com.abulix.vpn;

import android.content.Context;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.net.Socket;

/** Real Delay: برای هر کانفیگ یک هسته‌ی موقت بالا می‌آورد و از داخلش درخواست واقعی می‌زند (مثل v2rayN) */
final class Tester {
    static boolean portOpen(int port) {
        try (Socket s = new Socket()) { s.connect(new InetSocketAddress("127.0.0.1", port), 200); return true; }
        catch (Exception e) { return false; }
    }

    /** میلی‌ثانیه، یا -1 اگر کار نکرد */
    static long real(Context ctx, String link, int port) {
        Process p = null;
        File f = new File(ctx.getFilesDir(), "t" + port + ".json");
        try {
            Cfg.Node n = Cfg.parse(link);
            if (n == null) return -1;
            n.addr = Net.resolve(n.host);
            String dir = ctx.getApplicationInfo().nativeLibraryDir;
            Cfg.Built b = Cfg.build(dir, n, port);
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
            for (int i = 0; i < 40; i++) {
                Thread.sleep(100);
                if (portOpen(port)) { up = true; break; }
                try { p.exitValue(); return -1; } catch (IllegalThreadStateException ignored) { }
            }
            if (!up) return -1;
            long a = Net.delay(Net.TEST_URL, Net.socks(port), 7000);
            if (a < 0) return -1;
            long c = Net.delay(Net.TEST_URL, Net.socks(port), 7000);
            return c >= 0 ? Math.min(a, c) : a;
        } catch (Throwable t) {
            return -1;
        } finally {
            if (p != null) p.destroy();
            f.delete();
        }
    }
}
