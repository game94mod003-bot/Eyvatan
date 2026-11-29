package com.abulix.vpn;

import android.graphics.drawable.Drawable;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** کارت «برنامه‌های در حال استفاده از کانفیگ» در تب آمار + دکمه‌های مسدود / اتصال مستقیم */
final class AppsUi {
    private static final Map<String, Drawable> ICONS = new HashMap<>();

    static final String HELP =
            "⛔ مسدود (تا پایان این اتصال)\nبرنامه تا وقتی همین اتصال برقرار است از فیلترشکن استفاده نمی‌کند و ترافیکش دیگر از کانفیگ تو رد نمی‌شود. وقتی قطع کنی یا دوباره وصل شوی، دوباره به حالت عادی برمی‌گردد.\n\n"
                    + "↗ اتصال مستقیم (دائمی)\nبرنامه همیشه از اینترنت خودت (بدون فیلترشکن) رد می‌شود و اصلاً توسط این فیلترشکن تونل نمی‌شود، حتی بعد از اتصال‌های بعدی. برای برنامه‌ها و سایت‌های داخلی (بانک، دیجی‌کالا، اسنپ…) و برنامه‌هایی که حجم زیاد می‌خورند مناسب است. هر وقت خواستی با «بازگردانی» برش گردان.\n\n"
                    + "ℹ️ مصرف هر برنامه از آمار خود اندروید خوانده می‌شود (بدون نیاز به مجوز) و ممکن است چند ثانیه دیر بروز شود.";

    private static Drawable icon(MainActivity a, String pkg) {
        Drawable d = ICONS.get(pkg);
        if (d == null) {
            try { d = a.getPackageManager().getApplicationIcon(pkg); ICONS.put(pkg, d); } catch (Throwable ignored) { }
        }
        return d;
    }

    private static void apply(MainActivity a, String msg) {
        AbulixVpnService.reload(a);
        a.toast(msg);
        AppStats.version++;
    }

    static void block(MainActivity a, String pkg) { AppStats.blocked.add(pkg); apply(a, "مسدود شد؛ تا پایان این اتصال تونل نمی‌شود (چند ثانیه اتصال‌ها تازه می‌شوند)"); }

    static void direct(MainActivity a, String pkg) {
        Set<String> s = AppStats.directSet(); s.add(pkg); AppStats.saveDirect(s);
        apply(a, "اتصال مستقیم شد؛ از این به بعد از فیلترشکن رد نمی‌شود");
    }

    static void restore(MainActivity a, String pkg) {
        AppStats.blocked.remove(pkg);
        Set<String> s = AppStats.directSet(); s.remove(pkg); AppStats.saveDirect(s);
        apply(a, "بازگردانی شد");
    }

    private static String label(MainActivity a, String pkg) {
        try { return a.getPackageManager().getApplicationLabel(a.getPackageManager().getApplicationInfo(pkg, 0)).toString(); }
        catch (Throwable e) { return pkg; }
    }

    static void render(final MainActivity a, LinearLayout box) {
        box.removeAllViews();
        int st = AbulixVpnService.state;
        if (st != 2) { box.addView(a.tv("برای دیدن برنامه‌هایی که از کانفیگ استفاده می‌کنند، اول وصل شو.", 12, MainActivity.MUTED, false)); return; }
        if (!AppStats.available(a)) {
            box.addView(a.tv("این گوشی آمار مصرف برنامه‌ها را مستقیم نمی‌دهد. فقط روی همین گوشی، یک بار «دسترسی به آمار مصرف» را برای ابولیکس روشن کن (فقط خواندن آمار؛ چیزی ارسال نمی‌شود).\n\nاگر اندروید نوشت «برنامه امن نیست / تنظیمات محدودشده»: برو تنظیمات گوشی ← برنامه‌ها ← ابولیکس ← منوی ⋮ بالا ← «اجازه‌ی تنظیمات محدودشده» را بزن و دوباره امتحان کن.", 12, MainActivity.TXT, false), a.lp(-1, -2, 0, 0, 0, 0, 8));
            box.addView(a.btn("دادن دسترسی", v -> AppStats.openSettings(a)));
            return;
        }
        Set<String> ex = AppStats.excluded();
        Set<String> direct = AppStats.directSet();
        boolean per = Store.getB("perApp", false);
        Set<String> sel = new java.util.HashSet<>();
        for (String s : Store.getS("apps", "").split("\n")) if (!s.isEmpty()) sel.add(s);
        boolean perOn = per && !sel.isEmpty();

        List<AppStats.Row> rows = new ArrayList<>();
        for (AppStats.Row r : AppStats.rows) {
            if (ex.contains(r.pkg)) continue;
            if (perOn && !sel.contains(r.pkg)) continue;
            rows.add(r);
        }
        if (rows.isEmpty()) box.addView(a.tv("هنوز برنامه‌ای مصرفی نداشته (اگر چند لحظه پیش وصل شدی، کمی صبر کن).", 12, MainActivity.MUTED, false));
        for (final AppStats.Row r : rows) {
            LinearLayout row = new LinearLayout(a);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, a.dp(6), 0, a.dp(6));
            ImageView iv = new ImageView(a);
            Drawable ic = icon(a, r.pkg);
            if (ic != null) iv.setImageDrawable(ic);
            LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(a.dp(38), a.dp(38));
            ip.setMarginEnd(a.dp(10));
            row.addView(iv, ip);
            LinearLayout mid = new LinearLayout(a);
            mid.setOrientation(LinearLayout.VERTICAL);
            TextView nm = a.tv((r.active ? "● " : "") + r.label, 13, r.active ? Th.a1() : MainActivity.TXT, true);
            nm.setSingleLine(true); nm.setEllipsize(android.text.TextUtils.TruncateAt.END);
            mid.addView(nm);
            mid.addView(a.tv("↓ " + MainActivity.fmt(r.rx) + "   ↑ " + MainActivity.fmt(r.tx) + (r.active ? "   • در حال استفاده" : ""), 11, MainActivity.MUTED, false));
            row.addView(mid, a.lp(0, -2, 1, 0, 0, 6, 0));
            final String pkg = r.pkg;
            row.addView(a.ghost("⛔", v -> block(a, pkg)), a.lp(-2, -2, 0, 0, 0, 4, 0));
            row.addView(a.ghost("↗ مستقیم", v -> direct(a, pkg)));
            box.addView(row);
        }
        if (!ex.isEmpty()) {
            box.addView(a.tv("خارج از تونل", 13, Th.a1(), true), a.lp(-1, -2, 0, 12, 0, 0, 4));
            for (final String pkg : ex) {
                LinearLayout row = new LinearLayout(a);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(0, a.dp(4), 0, a.dp(4));
                TextView nm = a.tv(label(a, pkg) + (direct.contains(pkg) ? "  •  مستقیم (دائمی)" : "  •  مسدود تا پایان اتصال"), 12, MainActivity.TXT, false);
                row.addView(nm, a.lp(0, -2, 1, 0, 0, 6, 0));
                row.addView(a.ghost("بازگردانی", v -> restore(a, pkg)));
                box.addView(row);
            }
        }
    }
}
