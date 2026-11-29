package com.abulix.vpn;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.TrafficStats;
import android.os.Process;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * مصرف هر برنامه از شمارنده‌های خود اندروید (TrafficStats) — بدون هیچ مجوز اضافه‌ای.
 * (مجوز «دسترسی به آمار مصرف» عمداً حذف شد تا اندروید/Play Protect حساسیت نشان ندهد.)
 */
final class AppStats {
    static final class Row {
        int uid; String pkg, label;
        long rx, tx;            // مصرف این اتصال
        long lastActive;        // آخرین زمانی که مصرفش تغییر کرد
        boolean active;
    }

    private static volatile Map<Integer, long[]> base = new HashMap<>();
    private static volatile Map<Integer, long[]> prev = new HashMap<>();
    private static final Map<Integer, Long> lastAct = new java.util.concurrent.ConcurrentHashMap<>();
    private static volatile long startMs = 0;
    private static volatile boolean baseOk = false;
    private static volatile boolean trafficOk = false;
    private static volatile Set<Integer> uidCache = null;
    static volatile List<Row> rows = new ArrayList<>();
    static volatile int version = 0;
    static volatile long lastRefresh = 0;
    private static volatile boolean busy = false;

    private static Set<Integer> uids(Context c) {
        Set<Integer> u = uidCache;
        if (u != null) return u;
        u = new HashSet<>();
        try {
            PackageManager pm = c.getPackageManager();
            Intent mi = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            for (android.content.pm.ResolveInfo ri : pm.queryIntentActivities(mi, 0)) u.add(ri.activityInfo.applicationInfo.uid);
        } catch (Throwable ignored) { }
        uidCache = u;
        return u;
    }

    private static Map<Integer, long[]> read(Context c) {
        try {
            Map<Integer, long[]> m = new HashMap<>();
            long sum = 0;
            for (int uid : uids(c)) {
                long rx = TrafficStats.getUidRxBytes(uid), tx = TrafficStats.getUidTxBytes(uid);
                if (rx == TrafficStats.UNSUPPORTED || tx == TrafficStats.UNSUPPORTED) continue;
                m.put(uid, new long[]{rx, tx});
                sum += rx + tx;
            }
            if (m.isEmpty() || sum <= 0) return null;   // این گوشی آمار برنامه‌های دیگر را نمی‌دهد
            trafficOk = true;
            return m;
        } catch (Throwable t) { return null; }
    }

    /** آیا این گوشی آمار هر برنامه را می‌دهد؟ */
    static boolean available(Context c) { return trafficOk || read(c) != null; }

    static void begin(Context c) {
        try {
            startMs = System.currentTimeMillis();
            lastAct.clear();
            rows = new ArrayList<>();
            Map<Integer, long[]> m = read(c);
            baseOk = m != null;
            base = m == null ? new HashMap<Integer, long[]>() : m;
            prev = copy(base);
            version++;
        } catch (Throwable ignored) { }
    }

    private static Map<Integer, long[]> copy(Map<Integer, long[]> m) {
        Map<Integer, long[]> r = new HashMap<>();
        for (Map.Entry<Integer, long[]> e : m.entrySet()) r.put(e.getKey(), new long[]{e.getValue()[0], e.getValue()[1]});
        return r;
    }

    /** باید از ترد پس‌زمینه صدا زده شود */
    static void refresh(Context c) {
        if (busy) return;
        busy = true;
        try {
            lastRefresh = System.currentTimeMillis();
            if (startMs == 0 || !baseOk) { begin(c); if (!baseOk) return; }
            Map<Integer, long[]> now = read(c);
            if (now == null) return;
            PackageManager pm = c.getPackageManager();
            long t = System.currentTimeMillis();
            List<Row> out = new ArrayList<>();
            for (Map.Entry<Integer, long[]> e : now.entrySet()) {
                int uid = e.getKey();
                if (uid < 10000 || uid == Process.myUid()) continue;
                long[] cur = e.getValue(), b = base.get(uid), pv = prev.get(uid);
                long brx = b == null ? 0 : b[0], btx = b == null ? 0 : b[1];
                long rx = cur[0] - brx, tx = cur[1] - btx;
                boolean grew = pv == null ? (cur[0] > brx || cur[1] > btx) : (cur[0] > pv[0] || cur[1] > pv[1]);
                if (grew) lastAct.put(uid, t);
                if (rx <= 0 && tx <= 0) continue;
                String[] pk = null;
                try { pk = pm.getPackagesForUid(uid); } catch (Throwable ignored) { }
                if (pk == null || pk.length == 0) continue;
                Row r = new Row();
                r.uid = uid; r.pkg = pk[0]; r.rx = rx; r.tx = tx;
                try { r.label = pm.getApplicationLabel(pm.getApplicationInfo(r.pkg, 0)).toString(); } catch (Throwable ex) { r.label = r.pkg; }
                Long la = lastAct.get(uid);
                r.lastActive = la == null ? 0 : la;
                r.active = la != null && t - la < 45_000;
                out.add(r);
            }
            prev = copy(now);
            Collections.sort(out, (x, y) -> {
                if (x.active != y.active) return x.active ? -1 : 1;
                return Long.compare(y.rx + y.tx, x.rx + x.tx);
            });
            if (out.size() > 40) out = new ArrayList<>(out.subList(0, 40));
            rows = out;
            version++;
        } catch (Throwable ignored) {
        } finally { busy = false; }
    }

    static void reset() { startMs = 0; baseOk = false; base = new HashMap<>(); prev = new HashMap<>(); rows = new ArrayList<>(); lastAct.clear(); version++; }

    // ---------------- مسدود (تا پایان این اتصال) و مستقیم (دائمی) ----------------
    static final Set<String> blocked = Collections.synchronizedSet(new HashSet<String>());

    static Set<String> directSet() {
        Set<String> s = new HashSet<>();
        for (String x : Store.getS("directApps", "").split("\n")) if (!x.isEmpty()) s.add(x);
        return s;
    }
    static void saveDirect(Set<String> s) { Store.putS("directApps", android.text.TextUtils.join("\n", s)); }

    static Set<String> excluded() {
        Set<String> s = directSet();
        synchronized (blocked) { s.addAll(blocked); }
        return s;
    }
}
