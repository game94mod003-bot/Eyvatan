package com.abulix.vpn;

/** ابزارهای مرتب‌سازی نتیجه‌ی تست سرعت (خود تست داخل تب اشتراک انجام می‌شود، نه در پنجره‌ی جدا) */
final class SpeedUi {
    private SpeedUi() { }
    static final String[] SORTS = {"کمترین ریل‌دیلی", "کمترین پینگ سرور", "نام", "پروتکل"};

    /** کلید مرتب‌سازی عددی (کمتر بهتر؛ نامشخص/ناموفق آخر) */
    static long num(MainActivity a, String link, int mode) {
        Long v;
        synchronized (a.tcp) { v = mode == 1 ? a.pg.get(link) : a.tcp.get(link); }
        return v == null || v < 0 ? Long.MAX_VALUE : v;
    }

    static int compare(MainActivity a, String l1, String n1, String l2, String n2, int mode) {
        if (mode == 0 || mode == 1) {
            int c = Long.compare(num(a, l1, mode), num(a, l2, mode));
            if (c != 0) return c;
            return Long.compare(num(a, l1, 1 - mode), num(a, l2, 1 - mode));
        }
        if (mode == 3) {
            Cfg.Node x = Cfg.parse(l1), y = Cfg.parse(l2);
            int c = (x == null ? "" : x.proto).compareTo(y == null ? "" : y.proto);
            if (c != 0) return c;
        }
        return n1.compareToIgnoreCase(n2);
    }
}
