package com.abulix.vpn;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;

final class Store {
    private static SharedPreferences p;

    static synchronized void init(Context c) {
        if (p == null) p = c.getApplicationContext().getSharedPreferences("abulix", 0);
    }
    static boolean getB(String k, boolean d) { return p.getBoolean(k, d); }
    static void putB(String k, boolean v) { p.edit().putBoolean(k, v).apply(); }
    static String getS(String k, String d) { return p.getString(k, d); }
    static void putS(String k, String v) { p.edit().putString(k, v).apply(); }
    static int getI(String k, int d) { return p.getInt(k, d); }
    static void putI(String k, int v) { p.edit().putInt(k, v).apply(); }
    static long getL(String k, long d) { return p.getLong(k, d); }
    static void putL(String k, long v) { p.edit().putLong(k, v).apply(); }
    /**
     * مهاجرت داده‌ها بین نسخه‌ها: هر نسخه‌ی جدید فقط «schema» را بالا می‌برد و کار لازم را اینجا اضافه می‌کند؛
     * اشتراک‌ها و تنظیمات کاربر هنگام آپدیت روی نسخه‌ی قبلی حفظ می‌شود.
     */
    static void migrate() {
        try {
            int v = getI("schema", 1);
            if (v < 2) {   // v2: حذف کانفیگ‌های تکراری (باگ «۱۰ تا کانفیگ، ۱۲ تا در تست»)
                JSONArray c = getA("cfgs"), out = new JSONArray();
                java.util.Set<String> seen = new java.util.HashSet<>();
                for (int i = 0; i < c.length(); i++) {
                    JSONObject o = c.optJSONObject(i);
                    if (o == null) continue;
                    Cfg.Node n = Cfg.parse(o.optString("link"));
                    if (n == null) continue;
                    if (seen.add(o.optString("sub") + "|" + Cfg.key(n))) out.put(o);
                }
                putA("cfgs", out);
            }
            if (v < 3) putB("smart", false);   // v3: اتصال هوشمند فقط اختیاری
            if (v < 4) {
                // v4: اگر کاربر قبلاً DNS را دستی انتخاب کرده بود، انتخابش حفظ شود؛ کاربران جدید روی خودکار باشند.
                if (!p.contains("dnsAuto")) putB("dnsAuto", !p.contains("dns"));
                if (!p.contains("mtu")) putI("mtu", 1500);
            }
            putI("schema", 4);
        } catch (Throwable ignored) { }
    }

    /** بازنشانی تنظیمات (اشتراک‌ها، کانفیگ‌ها و آمار مصرف دست نمی‌خورند) */
    static void resetSettings() {
        java.util.Set<String> keep = new java.util.HashSet<>(java.util.Arrays.asList("subs", "cfgs", "sel", "apps", "directApps", "totUp", "totDn", "dayUp", "dayDn", "day", "firstSetupDone"));
        SharedPreferences.Editor e = p.edit();
        for (String k : new java.util.ArrayList<>(p.getAll().keySet())) if (!keep.contains(k)) e.remove(k);
        e.apply();
    }
    static JSONArray getA(String k) {
        try { return new JSONArray(p.getString(k, "[]")); } catch (Exception e) { return new JSONArray(); }
    }
    static void putA(String k, JSONArray a) { p.edit().putString(k, a.toString()).apply(); }
}
