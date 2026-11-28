package com.abulix.vpn;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Intent;
import android.net.VpnService;
import android.os.Build;
import android.os.ParcelFileDescriptor;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class AbulixVpnService extends VpnService {
    static volatile int state = 0;          // 0 خاموش، 1 در حال اتصال، 2 وصل، 3 خطا
    static volatile String err = "";
    static volatile long upSp, dnSp, sUp, sDn;
    static final float[] hUp = new float[60], hDn = new float[60];
    static final List<String> LOG = new ArrayList<>();

    private Process proc;
    private ParcelFileDescriptor tun;
    private volatile boolean hevOn, stopping;
    private final Object lock = new Object();

    static void log(String s) { synchronized (LOG) { LOG.add(s); while (LOG.size() > 300) LOG.remove(0); } }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        Store.init(this);
        if (i != null && "STOP".equals(i.getAction())) {
            stopAll(false);
            stopForeground(true);
            stopSelf();
            return START_NOT_STICKY;
        }
        if (state == 1 || state == 2) return START_NOT_STICKY;
        foreground("در حال اتصال…");
        state = 1; err = "";
        new Thread(this::startAll, "abulix-start").start();
        return START_NOT_STICKY;
    }

    private void foreground(String text) {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(new NotificationChannel("abx", "Abulix", NotificationManager.IMPORTANCE_LOW));
            b = new Notification.Builder(this, "abx");
        } else b = new Notification.Builder(this);
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        Intent st = new Intent(this, AbulixVpnService.class).setAction("STOP");
        PendingIntent stop = PendingIntent.getService(this, 1, st, PendingIntent.FLAG_IMMUTABLE);
        b.setSmallIcon(android.R.drawable.ic_lock_lock).setContentTitle("ابولیکس").setContentText(text)
                .setContentIntent(open).setOngoing(true)
                .addAction(new Notification.Action.Builder(null, "قطع", stop).build());
        startForeground(7, b.build());
    }

    private boolean portOpen() {
        try (Socket s = new Socket()) { s.connect(new InetSocketAddress("127.0.0.1", Cfg.SOCKS), 250); return true; }
        catch (Exception e) { return false; }
    }

    /** حل کردن آدرس سرور با DNS گوشی (هسته‌ی Go روی اندروید DNS سیستم ندارد) و جایگزین DoH */
    private String resolve(String host) throws Exception {
        if (host.matches("^[0-9.]+$") || host.contains(":")) return host;
        try {
            java.net.InetAddress[] all = java.net.InetAddress.getAllByName(host);
            for (java.net.InetAddress a : all) if (a instanceof java.net.Inet4Address) return a.getHostAddress();
            if (all.length > 0) return all[0].getHostAddress();
        } catch (Exception ignored) { }
        List<String> l = Net.doh(host);
        if (!l.isEmpty()) return l.get(0);
        throw new Exception("آدرس سرور پیدا نشد: " + host);
    }

    static String tail(int n) {
        synchronized (LOG) {
            StringBuilder sb = new StringBuilder();
            for (int i = Math.max(0, LOG.size() - n); i < LOG.size(); i++) sb.append(LOG.get(i)).append('\n');
            return sb.toString().trim();
        }
    }

    private String lastLog() {
        synchronized (LOG) { int n = LOG.size(); return n == 0 ? "" : LOG.get(n - 1); }
    }

    private void startAll() {
        try {
            stopping = false;
            Cfg.Node n = Cfg.parse(Store.getS("sel", ""));
            if (n == null) throw new Exception("کانفیگ معتبری انتخاب نشده");
            synchronized (LOG) { LOG.clear(); }
            n.addr = resolve(n.host);
            Cfg.Built b = Cfg.build(getApplicationInfo().nativeLibraryDir, n);
            log("core=" + b.core + " server=" + n.host + ":" + n.port + " proto=" + n.proto);

            File cfg = new File(getFilesDir(), "core.json");
            try (FileOutputStream o = new FileOutputStream(cfg)) { o.write(b.json.getBytes("UTF-8")); }

            String lib = getApplicationInfo().nativeLibraryDir + "/" + b.lib;
            ProcessBuilder pb = b.core.equals("sing-box")
                    ? new ProcessBuilder(lib, "run", "-c", cfg.getPath(), "-D", getFilesDir().getPath())
                    : new ProcessBuilder(lib, "run", "-c", cfg.getPath());
            pb.environment().put("XRAY_LOCATION_ASSET", getFilesDir().getPath());
            pb.redirectErrorStream(true);
            proc = pb.start();
            final Process p = proc;
            new Thread(() -> {
                try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                    String l; while ((l = r.readLine()) != null) log(l);
                } catch (Exception ignored) { }
            }, "abulix-core-log").start();

            boolean up = false;
            for (int i = 0; i < 40 && !stopping; i++) {
                Thread.sleep(150);
                if (portOpen()) { up = true; break; }
                try { p.exitValue(); throw new Exception("هسته بسته شد: " + lastLog()); } catch (IllegalThreadStateException ignored) { }
            }
            if (!up) throw new Exception("هسته راه نیفتاد: " + lastLog());
            if (stopping) return;

            Builder bd = new Builder().setSession("Abulix").setMtu(1500).addAddress("26.26.26.1", 30).addRoute("0.0.0.0", 0)
                    .addDnsServer(Store.getS("dns", "1.1.1.1")).addDnsServer("8.8.8.8");
            String[] pk = Store.getS("apps", "").split("\n");
            boolean per = Store.getB("perApp", false), any = false;
            if (per) for (String s : pk) if (!s.isEmpty()) {
                try { bd.addAllowedApplication(s); any = true; } catch (Exception ignored) { }
            }
            if (!any) { try { bd.addDisallowedApplication(getPackageName()); } catch (Exception ignored) { } }
            tun = bd.establish();
            if (tun == null) throw new Exception("مجوز VPN داده نشد");

            File yml = new File(getFilesDir(), "hev.yml");
            String y = "tunnel:\n  mtu: 1500\n  ipv4: 26.26.26.1\nsocks5:\n  port: " + Cfg.SOCKS + "\n  address: 127.0.0.1\n  udp: 'udp'\n";
            try (FileOutputStream o = new FileOutputStream(yml)) { o.write(y.getBytes("UTF-8")); }
            TProxyService.TProxyStartService(yml.getPath(), tun.getFd());
            hevOn = true;

            sUp = 0; sDn = 0; upSp = 0; dnSp = 0;
            java.util.Arrays.fill(hUp, 0); java.util.Arrays.fill(hDn, 0);
            state = 2;
            foreground("متصل به " + n.name);
            ticker();
        } catch (Throwable e) {
            String m = e.getMessage() == null ? e.toString() : e.getMessage();
            if (e instanceof UnsatisfiedLinkError) m = "کتابخانه‌ی tun2socks لود نشد: " + m;
            stopAll(true);
            err = m; state = 3;
            stopForeground(true);
            stopSelf();
        }
    }

    private void ticker() {
        long lu = 0, ld = 0, since = 0;
        String day = new SimpleDateFormat("yyyyMMdd", Locale.US).format(new Date());
        if (!day.equals(Store.getS("day", ""))) { Store.putS("day", day); Store.putL("dayUp", 0); Store.putL("dayDn", 0); }
        long accU = 0, accD = 0;
        while (state == 2 && !stopping) {
            try { Thread.sleep(1000); } catch (InterruptedException e) { break; }
            long[] st;
            try { st = TProxyService.TProxyGetStats(); } catch (Throwable t) { continue; }
            if (st == null || st.length < 4) continue;
            long u = st[1], d = st[3];
            long du = Math.max(0, u - lu), dd = Math.max(0, d - ld);
            lu = u; ld = d;
            upSp = du; dnSp = dd; sUp = u; sDn = d; accU += du; accD += dd;
            System.arraycopy(hUp, 1, hUp, 0, 59); System.arraycopy(hDn, 1, hDn, 0, 59);
            hUp[59] = du; hDn[59] = dd;
            if (++since >= 5) { flushTotals(accU, accD); accU = 0; accD = 0; since = 0; }
        }
        flushTotals(accU, accD);
    }

    private void flushTotals(long u, long d) {
        if (u == 0 && d == 0) return;
        Store.putL("totUp", Store.getL("totUp", 0) + u); Store.putL("totDn", Store.getL("totDn", 0) + d);
        Store.putL("dayUp", Store.getL("dayUp", 0) + u); Store.putL("dayDn", Store.getL("dayDn", 0) + d);
    }

    private void stopAll(boolean fromError) {
        synchronized (lock) {
            stopping = true;
            if (hevOn) { try { TProxyService.TProxyStopService(); } catch (Throwable ignored) { } hevOn = false; }
            if (tun != null) { try { tun.close(); } catch (Exception ignored) { } tun = null; }
            if (proc != null) { proc.destroy(); proc = null; }
            upSp = 0; dnSp = 0;
            if (!fromError) state = 0;
        }
    }

    @Override public void onRevoke() { stopAll(false); stopForeground(true); stopSelf(); }
    @Override public void onDestroy() { if (state != 3) stopAll(false); super.onDestroy(); }
}
