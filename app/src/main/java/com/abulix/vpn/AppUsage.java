package com.abulix.vpn;

import android.app.AppOpsManager;
import android.app.usage.NetworkStats;
import android.app.usage.NetworkStatsManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.ConnectivityManager;
import android.net.TrafficStats;
import android.os.Process;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** مصرف هر برنامه در این اتصال (TrafficStats، و در صورت دسترسی «آمار مصرف» با NetworkStatsManager) */
final class AppUsage {
    static final class Row { String pkg, label; long used, rate; }

    static volatile List<Row> rows = new ArrayList<>();
    static volatile boolean tsWorks = true;
    static final List<String> pkgs = Collections.synchronizedList(new ArrayList<>());
    static final List<String> labels = Collections.synchronizedList(new ArrayList<>());

    private static int[] uids = new int[0];
    private static long[] bRx = new long[0], bTx = new long[0], lastTot = new long[0];
    private static long t0, tInit, lastNs;
    private static final Map<Integer, Long> ns = new HashMap<>();

    static boolean granted(Context c) {
        try {
            AppOpsManager a = (AppOpsManager) c.getSystemService(Context.APP_OPS_SERVICE);
            return a.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.getPackageName()) == AppOpsManager.MODE_ALLOWED;
        } catch (Throwable e) { return false; }
    }

    static synchronized void init(Context c) {
        PackageManager pm = c.getPackageManager();
        Intent mi = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        Set<String> seen = new HashSet<>();
        List<Integer> u = new ArrayList<>();
        pkgs.clear(); labels.clear();
        for (ResolveInfo ri : pm.queryIntentActivities(mi, 0)) {
            String pk = ri.activityInfo.packageName;
            if (pk.equals(c.getPackageName()) || !seen.add(pk)) continue;
            pkgs.add(pk); labels.add(ri.loadLabel(pm).toString());
            u.add(ri.activityInfo.applicationInfo.uid);
        }
        uids = new int[u.size()]; bRx = new long[u.size()]; bTx = new long[u.size()]; lastTot = new long[u.size()];
        for (int i = 0; i < uids.length; i++) {
            uids[i] = u.get(i);
            bRx[i] = Math.max(0, TrafficStats.getUidRxBytes(uids[i]));
            bTx[i] = Math.max(0, TrafficStats.getUidTxBytes(uids[i]));
            lastTot[i] = 0;
        }
        t0 = System.currentTimeMillis(); tInit = System.currentTimeMillis(); lastNs = 0;
        ns.clear(); tsWorks = true; rows = new ArrayList<>();
    }

    private static void queryNs(Context c) {
        try {
            NetworkStatsManager nm = (NetworkStatsManager) c.getSystemService(Context.NETWORK_STATS_SERVICE);
            Map<Integer, Long> tmp = new HashMap<>();
            for (int type : new int[]{ConnectivityManager.TYPE_WIFI, ConnectivityManager.TYPE_MOBILE}) {
                try {
                    NetworkStats st = nm.querySummary(type, null, t0, System.currentTimeMillis() + 3600000L);
                    NetworkStats.Bucket b = new NetworkStats.Bucket();
                    while (st.hasNextBucket()) {
                        st.getNextBucket(b);
                        Long old = tmp.get(b.getUid());
                        tmp.put(b.getUid(), (old == null ? 0 : old) + b.getRxBytes() + b.getTxBytes());
                    }
                    st.close();
                } catch (Throwable ignored) { }
            }
            ns.clear(); ns.putAll(tmp);
        } catch (Throwable ignored) { }
    }

    /** هر ~۲ ثانیه صدا زده می‌شود. hevTotal = کل ترافیک تونل تا الان */
    static synchronized void sample(Context c, long hevTotal) {
        boolean useNs = granted(c);
        if (useNs && System.currentTimeMillis() - lastNs > 8000) { queryNs(c); lastNs = System.currentTimeMillis(); }
        List<Row> out = new ArrayList<>();
        long sumTs = 0;
        for (int i = 0; i < uids.length; i++) {
            long rx = TrafficStats.getUidRxBytes(uids[i]), tx = TrafficStats.getUidTxBytes(uids[i]);
            long tsUsed = (rx < 0 || tx < 0) ? 0 : Math.max(0, rx - bRx[i]) + Math.max(0, tx - bTx[i]);
            sumTs += tsUsed;
            Long n = ns.get(uids[i]);
            long used = Math.max(tsUsed, n == null ? 0 : n);
            long rate = Math.max(0, tsUsed - lastTot[i]) / 2;
            lastTot[i] = tsUsed;
            if (used > 0) {
                Row r = new Row();
                r.pkg = pkgs.get(i); r.label = labels.get(i); r.used = used; r.rate = rate;
                out.add(r);
            }
        }
        if (System.currentTimeMillis() - tInit > 12000 && hevTotal > 300_000 && sumTs == 0) tsWorks = false;
        Collections.sort(out, (a, b) -> Long.compare(b.used, a.used));
        rows = out;
    }
}
