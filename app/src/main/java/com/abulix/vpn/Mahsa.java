package com.abulix.vpn;

import java.util.ArrayList;
import java.util.List;

/**
 * کانفیگ‌های رایگان MahsaNet (همان خانواده‌ای که MahsaNG از آن استفاده می‌کند).
 * منبع عمومی: https://github.com/mahsanet/MahsaFreeConfig  (پوشه‌های mci و mtn؛ لیست لینک‌های Base64 برای استفاده در هر کلاینت)
 * فایل رمزشده‌ی app/sub.txt عمداً استفاده نمی‌شود (برای محافظت از کانفیگ‌های اهدایی بسته است).
 * آدرس داخلی اشتراک: «mahsa:mci» یا «mahsa:mtn» (هر کدام ۴ فایل را یکی می‌کند).
 */
final class Mahsa {
    private Mahsa() { }
    static final String BASE = "https://raw.githubusercontent.com/mahsanet/MahsaFreeConfig/refs/heads/main/";
    static final String SOURCE = "github.com/mahsanet/MahsaFreeConfig";

    static boolean is(String url) { return url != null && url.startsWith("mahsa:"); }

    static List<String> urls(String id) {
        List<String> r = new ArrayList<>();
        String dir = id.equals("mtn") ? "mtn" : "mci";
        for (int i = 1; i <= 4; i++) r.add(BASE + dir + "/sub_" + i + ".txt");
        return r;
    }

    /** آدرس قابل‌اشتراک (برای QR/کپی)؛ برای اشتراک‌های عادی همان آدرس خودش */
    static String shareUrl(String url) { return is(url) ? urls(url.substring(6)).get(0) : url; }

    static String title(String id) { return id.equals("mtn") ? "MahsaNG · MTN" : "MahsaNG · MCI"; }

    /** هر ۴ فایل را می‌گیرد و کانفیگ‌ها را یکی می‌کند */
    static Subs.Out fetch(String id, String[] methodOut) throws Exception {
        Subs.Out out = new Subs.Out();
        Exception last = null;
        for (String u : urls(id)) {
            try {
                Net.Res r = Net.fetchSub(u, Net.UAS, false);
                Subs.extractInto(r.body, out);
                methodOut[0] = r.method;
            } catch (Exception e) { last = e; Diag.w("mahsa " + u + ": " + e); }
        }
        if (out.links.isEmpty()) throw last != null ? last : new Exception("کانفیگ قابل‌استفاده‌ای پیدا نشد");
        return out;
    }
}
