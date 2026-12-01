package com.abulix.vpn;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.net.VpnService;
import android.os.Build;
import android.os.ParcelFileDescriptor;
import android.os.PowerManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Set;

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
    private volatile int gen = 0;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private volatile boolean delayedStopPending;
    private final Runnable delayedStopAction = new Runnable() {
        @Override public void run() {
            delayedStopPending = false;
            stopAll(false);
            stopForeground(true);
            stopSelf();
        }
    };

    static void log(String s) { synchronized (LOG) { LOG.add(s); while (LOG.size() > 300) LOG.remove(0); } }

    /** اعمال دوباره‌ی لیست برنامه‌های مسدود/مستقیم روی تونل (فقط وقتی وصل است) */
    static void reload(Context c) {
        if (state != 2) return;
        try { c.startService(new Intent(c, AbulixVpnService.class).setAction("RELOAD")); } catch (Throwable ignored) { }
    }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        Store.init(this);
        if (i != null && "STOP".equals(i.getAction())) {
            mainHandler.removeCallbacks(delayedStopAction);
            delayedStopPending = false;
            stopAll(false);
            stopForeground(true);
            stopSelf();
            return START_NOT_STICKY;
        }
        if (i != null && "STOP_NOTIFICATION".equals(i.getAction())) {
            if (!delayedStopPending && (state == 1 || state == 2)) {
                delayedStopPending = true;
                mainHandler.postDelayed(delayedStopAction, 5000L);
                try {
                    ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(7,
                            buildNotif("⏳ قطع اتصال تا ۵ ثانیه‌ی دیگر…", "درخواست قطع از نوار اعلان ثبت شد. برای قطع فوری، دکمه خاموش داخل برنامه را بزنید."));
                } catch (Throwable ignored) { }
            }
            return START_NOT_STICKY;
        }
        if (i != null && "RELOAD".equals(i.getAction())) {
            if (state == 2) new Thread(this::rebuildTun, "abulix-reload").start();
            else if (state != 1) stopSelf();
            return START_NOT_STICKY;
        }
        if (state == 1 || state == 2) return START_NOT_STICKY;
        foreground("در حال اتصال…");
        stopping = false;
        final int ticket = ++gen;
        state = 1; err = "";
        new Thread(() -> startAll(ticket), "abulix-start").start();
        return START_NOT_STICKY;
    }

    static volatile String selSubUrl = "";   // اشتراکِ کانفیگ فعلی (برای شمارش مصرف محلی هر اشتراک)
    static volatile long notifPing = -2;   // HTTP response delay داخل تونل؛ هر ۳۰ دقیقه یک‌بار

    static String fmtB(long v) {
        if (v < 1024) return v + " B";
        if (v < 1048576) return String.format(Locale.US, "%.0f KB", v / 1024.0);
        return String.format(Locale.US, "%.1f MB", v / 1048576.0);
    }

    private Notification buildNotif(String text, String big) {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(new NotificationChannel("abx", "Abulix", NotificationManager.IMPORTANCE_LOW));
            b = new Notification.Builder(this, "abx");
        } else b = new Notification.Builder(this);
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        Intent st = new Intent(this, AbulixVpnService.class).setAction("STOP_NOTIFICATION");
        PendingIntent stop = PendingIntent.getService(this, 2, st, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        b.setSmallIcon(android.R.drawable.ic_lock_lock).setContentTitle("ابولیکس").setContentText(text)
                .setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true).setShowWhen(false)
                .addAction(new Notification.Action.Builder(null, "قطع (۵ ثانیه)", stop).build());
        if (big != null) b.setStyle(new Notification.BigTextStyle().bigText(big));
        return b.build();
    }

    private void foreground(String text) {
        Notification n = buildNotif(text, null);
        try {
            if (Build.VERSION.SDK_INT >= 34) startForeground(7, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED);
            else startForeground(7, n);
        } catch (Throwable t1) {
            try {
                if (Build.VERSION.SDK_INT >= 34) startForeground(7, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
                else startForeground(7, n);
            } catch (Throwable t2) { log("foreground: " + t2); }
        }
    }

    /** اعلان زنده: نام کانفیگ + سرعت لحظه‌ای + تاخیر HTTP (فقط وقتی صفحه روشن است بروز می‌شود تا باتری نسوزد) */
    private void updateNotif() {
        try {
            Cfg.Node n = Cfg.parse(Store.getS("sel", ""));
            String name = n == null ? "" : n.name;
            String speed = "↓ " + fmtB(dnSp) + "/s   ↑ " + fmtB(upSp) + "/s";
            String ping = notifPing >= 0 ? "   •   HTTP Delay " + notifPing + " ms" : "";
            Notification nt = buildNotif("● " + name, name + "\n" + speed + ping);
            ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(7, nt);
        } catch (Throwable ignored) { }
    }

    private boolean portOpen() {
        try (Socket s = new Socket()) { s.connect(new InetSocketAddress("127.0.0.1", Cfg.SOCKS), 250); return true; }
        catch (Exception e) { return false; }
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

    /** فایل‌های geoip/geosite (برای مستقیم‌کردن ایران) از داخل APK کپی می‌شوند؛ اگر در APK نباشند مشکلی نیست */
    private void copyAssets() {
        try {
            long upd = getPackageManager().getPackageInfo(getPackageName(), 0).lastUpdateTime;
            for (String name : new String[]{"geoip.dat", "geosite.dat", "geoip-ir.srs", "geosite-ir.srs"}) {
                try {
                    File out = new File(getFilesDir(), name);
                    if (out.exists() && out.lastModified() >= upd && out.length() > 0) continue;
                    try (InputStream in = getAssets().open(name); FileOutputStream o = new FileOutputStream(out)) {
                        byte[] buf = new byte[65536]; int r;
                        while ((r = in.read(buf)) > 0) o.write(buf, 0, r);
                    }
                    out.setLastModified(System.currentTimeMillis());
                } catch (Exception ignored) { }
            }
        } catch (Throwable ignored) { }
    }

    /** هسته را اجرا می‌کند؛ اگر بالا نیامد: یک بار بدون فایل geo، بعد با هسته‌ی دیگر (ترکیبی) */
    private Cfg.Built launchCore(Cfg.Node n, int ticket) throws Exception {
        String dir = getApplicationInfo().nativeLibraryDir;
        boolean alt = false, geoRetried = false;
        while (true) {
            boolean geoUsed = Cfg.geo();
            Cfg.Built b = Cfg.build(dir, n, Cfg.SOCKS, false, alt);
            log("core=" + b.core + " server=" + n.host + ":" + n.port + " proto=" + n.proto + (geoUsed ? " geo=on" : ""));

            File cfg = new File(getFilesDir(), "core.json");
            try (FileOutputStream o = new FileOutputStream(cfg)) { o.write(b.json.getBytes("UTF-8")); }

            String lib = dir + "/" + b.lib;
            ProcessBuilder pb = b.core.equals("sing-box")
                    ? new ProcessBuilder(lib, "run", "-c", cfg.getPath(), "-D", getFilesDir().getPath())
                    : new ProcessBuilder(lib, "run", "-c", cfg.getPath());
            pb.environment().put("XRAY_LOCATION_ASSET", getFilesDir().getPath());
            pb.environment().put("GOGC", Store.getI("speedMode", 1) >= 2 ? "400" : "200");   // کمتر زباله‌روبی = CPU کمتر و سرعت بیشتر
            pb.redirectErrorStream(true);
            final Process p;
            synchronized (lock) {
                if (!startCurrent(ticket)) return b;
                p = pb.start();
                proc = p;
            }
            new Thread(() -> {
                try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                    String l; while ((l = r.readLine()) != null) log(l);
                } catch (Exception ignored) { }
            }, "abulix-core-log").start();

            boolean up = false; String fail = null;
            for (int i = 0; i < 45 && !stopping; i++) {
                Thread.sleep(100);
                if (portOpen()) { up = true; break; }
                try { p.exitValue(); fail = "هسته بسته شد: " + lastLog(); break; } catch (IllegalThreadStateException ignored) { }
            }
            if (!startCurrent(ticket) || up) return b;
            if (fail == null) fail = "هسته راه نیفتاد: " + lastLog();
            try { p.destroy(); } catch (Exception ignored) { }
            synchronized (lock) { if (proc == p) proc = null; }
            if (!geoRetried && geoUsed && b.core.equals("xray")) {
                Cfg.noGeo = true; geoRetried = true;
                log("خطا با فایل geo؛ تلاش دوباره بدون آن");
                Thread.sleep(300);
                continue;
            }
            if (!alt && Cfg.hasAlt(n, dir)) {
                alt = true;
                log("تلاش دوباره با هسته‌ی دیگر (ترکیبی)");
                Thread.sleep(300);
                continue;
            }
            throw new Exception(fail);
        }
    }

    private ParcelFileDescriptor buildTun() throws Exception {
        Builder bd = new Builder().setSession("Abulix").setMtu(mtu()).addAddress("26.26.26.1", 30).addRoute("0.0.0.0", 0)
                .addDnsServer(DnsManager.primary());
        Set<String> ex = AppStats.excluded();                       // مسدود (این اتصال) + مستقیم (دائمی)
        List<String> sel = new ArrayList<>();
        for (String s : Store.getS("apps", "").split("\n")) if (!s.isEmpty()) sel.add(s);
        boolean per = Store.getB("perApp", false);   // حالت «فقط انتخابی»: هر برنامه‌ی دیگر اصلاً تونل نمی‌شود
        if (per) {
            int cnt = 0;
            for (String s : sel) {
                if (ex.contains(s)) continue;
                try { bd.addAllowedApplication(s); cnt++; } catch (Exception ignored) { }
            }
            if (cnt == 0) {   // چیزی انتخاب نشده (یا همه مستقیم/مسدودند): فقط خود برنامه مجاز باشد، نه تمام برنامه‌ها
                try { bd.addAllowedApplication(getPackageName()); }
                catch (Exception e) { throw new IllegalStateException("فهرست برنامه‌های مجاز خالی است", e); }
            }
        } else {
            try { bd.addDisallowedApplication(getPackageName()); } catch (Exception ignored) { }
            for (String s : ex) { try { bd.addDisallowedApplication(s); } catch (Exception ignored) { } }
        }
        return bd.establish();
    }

    /** MTU محافظه‌کارانه برای جلوگیری از fragmentation در مسیرهای موبایل و تونل */
    private static int mtu() { int v = Store.getI("mtu", 1500); return Math.max(1280, Math.min(v, 1500)); }

    private void startHev() throws Exception {
        File yml = new File(getFilesDir(), "hev.yml");
        String y = "tunnel:\n  mtu: " + mtu() + "\n  ipv4: 26.26.26.1\nsocks5:\n  port: " + Cfg.SOCKS + "\n  address: 127.0.0.1\n  udp: 'udp'\n"
                + "misc:\n  task-stack-size: 86016\n  tcp-buffer-size: 65536\n  connect-timeout: 8000\n  limit-nofile: 65535\n";
        try (FileOutputStream o = new FileOutputStream(yml)) { o.write(y.getBytes("UTF-8")); }
        TProxyService.TProxyStartService(yml.getPath(), tun.getFd());
        hevOn = true;
    }

    private boolean startCurrent(int ticket) { return !stopping && ticket == gen; }

    private void startAll(final int myGen) {
        try {
            if (!startCurrent(myGen)) return;
            Cfg.assetDir = getFilesDir();
            Cfg.noGeo = false;
            AppStats.blocked.clear();
            // Wait only for the bundled/local blocklist snapshot, never for remote updates.
            // This keeps Application startup smooth while giving the first connection its filters.
            AdBlockLists.awaitReady(700L);
            copyAssets();
            if (!startCurrent(myGen)) return;
            Cfg.Node n = Cfg.parse(Store.getS("sel", ""));
            if (n == null) throw new Exception("کانفیگ معتبری انتخاب نشده");
            synchronized (LOG) { LOG.clear(); }
            try {
                String sl = Store.getS("sel", ""); String su = "";
                org.json.JSONArray cf = Store.getA("cfgs");
                for (int i = 0; i < cf.length(); i++) if (cf.getJSONObject(i).optString("link").equals(sl)) { su = cf.getJSONObject(i).optString("sub"); break; }
                selSubUrl = su;
            } catch (Throwable ignored) { selSubUrl = ""; }
            // DNS scans run asynchronously; connection start never waits for dozens of resolvers.
            if (Store.getB("dnsAuto", true) || Store.getB("sanctionDns", false) || Store.getB("malwareDns", false)) DnsManager.choose(this);
            else DnsManager.choose(this); // freezes the manual resolver for this connection
            if (!startCurrent(myGen)) return;
            n.addr = Net.resolve(n.host);
            if (!startCurrent(myGen)) return;
            launchCore(n, myGen);
            if (!startCurrent(myGen)) return;

            ParcelFileDescriptor newTun = buildTun();
            if (!startCurrent(myGen)) { if (newTun != null) try { newTun.close(); } catch (Exception ignored) { } return; }
            if (newTun == null) throw new Exception("مجوز VPN داده نشد");
            synchronized (lock) {
                if (!startCurrent(myGen)) { try { newTun.close(); } catch (Exception ignored) { } return; }
                tun = newTun;
                startHev();
            }
            if (!startCurrent(myGen)) return;

            sUp = 0; sDn = 0; upSp = 0; dnSp = 0; notifPing = -2;
            java.util.Arrays.fill(hUp, 0); java.util.Arrays.fill(hDn, 0);
            state = 2;
            foreground("متصل به " + n.name);
            final Context ctx = getApplicationContext();
            new Thread(() -> AppStats.begin(ctx), "abulix-stats-begin").start();
            if (Store.getB("share", false)) {
                String e2 = ShareProxy.start(ctx, Store.getI("sharePort", 8888), Store.getB("shareAuth", false) ? Store.getS("shareUser", "abulix") : "", Store.getB("shareAuth", false) ? Store.getS("sharePass", "") : "");
                if (e2 != null) log("پروکسی اشتراکی: " + e2);
            }
            ticker(myGen);
        } catch (Throwable e) {
            if (!startCurrent(myGen)) { log("start cancelled"); return; }
            String m = e.getMessage() == null ? e.toString() : e.getMessage();
            if (e instanceof UnsatisfiedLinkError) m = "کتابخانه‌ی tun2socks لود نشد: " + m;
            stopAll(true);
            err = m; state = 3;
            stopForeground(true);
            stopSelf();
        }
    }

    /** تونل را با لیست جدید برنامه‌های مسدود/مستقیم دوباره می‌سازد (هسته‌ی اصلی دست نمی‌خورد) */
    private void rebuildTun() {
        synchronized (lock) {
            if (state != 2 || stopping) return;
            try {
                if (hevOn) { try { TProxyService.TProxyStopService(); } catch (Throwable ignored) { } hevOn = false; }
                if (tun != null) { try { tun.close(); } catch (Exception ignored) { } tun = null; }
                tun = buildTun();
                if (tun == null) throw new Exception("مجوز VPN داده نشد");
                startHev();
                log("tunnel rebuilt (blocked/direct apps applied)");
            } catch (Throwable e) {
                String m = e.getMessage() == null ? e.toString() : e.getMessage();
                stopAll(true);
                err = m; state = 3;
                stopForeground(true);
                stopSelf();
            }
        }
    }

    /** شمارش مصرف. با صرفه‌جویی، صفحه‌ی خاموش فقط هر ۱۵ ثانیه نمونه‌برداری می‌شود. */
    private void ticker(int myGen) {
        long lu = 0, ld = 0, accU = 0, accD = 0;
        String day = new SimpleDateFormat("yyyyMMdd", Locale.US).format(new Date());
        if (!day.equals(Store.getS("day", ""))) { Store.putS("day", day); Store.putL("dayUp", 0); Store.putL("dayDn", 0); }
        PowerManager pm = null;
        try { pm = (PowerManager) getSystemService(POWER_SERVICE); } catch (Throwable ignored) { }
        long lastT = SystemClock.elapsedRealtime(), lastFlush = lastT, lastBusy = lastT, lastPing = lastT - 25 * 60_000L;   // اولین پینگ حدود ۵ دقیقه بعد از اتصال
        int nTick = 0;
        long lastChk = lastT;
        final int lowBat = Store.getI("lowBat", 0), capMB = Store.getI("capMB", 0);
        final int idleMin = Store.getI("idleMin", 0);
        while (state == 2 && !stopping && gen == myGen) {
            boolean on = true;
            try { on = pm == null || pm.isInteractive(); } catch (Throwable ignored) { }
            try { Thread.sleep(on ? (Store.getB("batterySaver", true) ? 2000 : 1000) : (Store.getB("batterySaver", true) ? 15000 : 10000)); } catch (InterruptedException e) { break; }
            if (state != 2 || stopping || gen != myGen) break;
            long[] st;
            try { st = TProxyService.TProxyGetStats(); } catch (Throwable t) { continue; }
            if (st == null || st.length < 4) continue;
            long now = SystemClock.elapsedRealtime(), dt = Math.max(1, now - lastT);
            lastT = now;
            long u = st[1], d = st[3];
            if (u < lu) lu = 0;      // شمارنده‌ی hev بعد از ساخت دوباره‌ی تونل صفر می‌شود
            if (d < ld) ld = 0;
            long du = Math.max(0, u - lu), dd = Math.max(0, d - ld);
            lu = u; ld = d;
            upSp = du * 1000 / dt; dnSp = dd * 1000 / dt;
            sUp += du; sDn += dd; accU += du; accD += dd;
            if (du + dd > 4096 || ShareProxy.active.get() > 0) lastBusy = now;
            if (idleMin > 0 && !on && now - lastBusy > idleMin * 60_000L) {   // صفحه خاموش و بی‌مصرف: قطع شود تا باتری نسوزد
                log("قطع خودکار به‌خاطر بی‌مصرفی");
                flushTotals(accU, accD);
                stopAll(false);
                stopForeground(true);
                stopSelf();
                return;
            }
            if (on) {
                System.arraycopy(hUp, 1, hUp, 0, 59); System.arraycopy(hDn, 1, hDn, 0, 59);
                hUp[59] = upSp; hDn[59] = dnSp;
            }
            if (capMB > 0 && sUp + sDn >= capMB * 1_000_000L) { autoStop("سقف حجم این اتصال (" + capMB + " MB) پر شد", accU, accD); return; }
            if (lowBat > 0 && now - lastChk > 30_000L) {   // باتری کم: قطع می‌شود تا گوشی خاموش نشود
                lastChk = now;
                try {
                    Intent bi = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
                    if (bi != null) {
                        int lv = bi.getIntExtra("level", -1), sc = bi.getIntExtra("scale", 100), pl = bi.getIntExtra("plugged", 0);
                        if (lv >= 0 && lv * 100 / Math.max(1, sc) <= lowBat && pl == 0) { autoStop("باتری کم شد (" + lowBat + "٪)", accU, accD); return; }
                    }
                } catch (Throwable ignored) { }
            }
            if (on && (++nTick % 2 == 0)) updateNotif();
            if (now - lastPing >= 30 * 60_000L) {   // هر ۳۰ دقیقه یک‌بار پینگ را بروز کن (بی‌صدا)
                lastPing = now;
                new Thread(() -> { try { notifPing = Net.ping(); } catch (Throwable ignored) { } }, "abulix-ping").start();
            }
            if (now - lastFlush >= 15000) { flushTotals(accU, accD); accU = 0; accD = 0; lastFlush = now; }
        }
        flushTotals(accU, accD);
    }

    /** قطع خودکار با اعلان دلیل (باتری کم، سقف حجم) */
    private void autoStop(String why, long accU, long accD) {
        log("قطع خودکار: " + why);
        flushTotals(accU, accD);
        stopAll(false);
        stopForeground(true);
        try {
            Notification n = buildNotif("⏹ " + why, null);
            ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(8, n);
        } catch (Throwable ignored) { }
        stopSelf();
    }

    private void flushTotals(long u, long d) {
        if (u == 0 && d == 0) return;
        Store.putL("totUp", Store.getL("totUp", 0) + u); Store.putL("totDn", Store.getL("totDn", 0) + d);
        String su = selSubUrl;
        if (!su.isEmpty()) Store.putL("subLoc:" + su, Store.getL("subLoc:" + su, 0) + u + d);
        Store.putL("dayUp", Store.getL("dayUp", 0) + u); Store.putL("dayDn", Store.getL("dayDn", 0) + d);
    }

    private void stopAll(boolean fromError) {
        synchronized (lock) {
            stopping = true;
            gen++; // invalidate any in-flight start/reload worker before closing resources
            if (hevOn) { try { TProxyService.TProxyStopService(); } catch (Throwable ignored) { } hevOn = false; }
            if (tun != null) { try { tun.close(); } catch (Exception ignored) { } tun = null; }
            if (proc != null) { proc.destroy(); proc = null; }
            upSp = 0; dnSp = 0;
            AppStats.blocked.clear();   // «مسدود» فقط تا پایان همین اتصال است
            try { ShareProxy.stop(); } catch (Throwable ignored) { }
            AppStats.reset();
            DnsManager.clearActive();
            if (!fromError) state = 0;
        }
    }

    @Override public void onRevoke() { stopAll(false); stopForeground(true); stopSelf(); }
    @Override public void onDestroy() {
        mainHandler.removeCallbacks(delayedStopAction);
        delayedStopPending = false;
        if (state != 3) stopAll(false);
        super.onDestroy();
    }
}
