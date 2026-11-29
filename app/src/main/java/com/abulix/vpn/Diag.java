package com.abulix.vpn;

import android.app.AlertDialog;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** لاگ برنامه + پایگاه خطاها (هر خطا: کد، دلیل و راه‌حل) + پنجره‌ی نمایش */
final class Diag {
    private Diag() { }

    // ===================== لاگ برنامه =====================
    private static final List<String> APP = new ArrayList<>();
    private static final SimpleDateFormat TF = new SimpleDateFormat("HH:mm:ss", Locale.US);

    static void log(String level, String msg) {
        synchronized (APP) {
            APP.add(TF.format(new Date()) + " " + level + " " + msg);
            while (APP.size() > 400) APP.remove(0);
        }
    }
    static void i(String m) { log("I", m); }
    static void w(String m) { log("W", m); }
    static void e(String m) { log("E", m); }
    static String appLog() { synchronized (APP) { StringBuilder sb = new StringBuilder(); for (String s : APP) sb.append(s).append('\n'); return sb.toString().trim(); } }
    static void clearApp() { synchronized (APP) { APP.clear(); } }

    // ===================== پایگاه خطاها =====================
    static final class Info {
        final String code, title, fix;
        Info(String code, String title, String fix) { this.code = code; this.title = title; this.fix = fix; }
    }

    private static final List<Object[]> DB = new ArrayList<>();
    private static void add(String code, String regex, String title, String fix) {
        DB.add(new Object[]{code, Pattern.compile(regex, Pattern.CASE_INSENSITIVE | Pattern.DOTALL), title, fix});
    }

    static {
        // --- شبکه ---
        add("NET-101", "SocketTimeout|timed out|i/o timeout|deadline exceeded|timeout", "پاسخ سرور دیر رسید (Timeout)", "اینترنت را چک کن، به وای‌فای/دیتای دیگر برو؛ اگر باز هم شد کانفیگ دیگری انتخاب کن (تب اشتراک ← آیکن سرعت).");
        add("NET-102", "UnknownHost|Unable to resolve host|no such host|آدرس سرور پیدا نشد|nodename nor servname", "آدرس سرور پیدا نشد (DNS)", "اینترنت قطع است یا DNS خراب است. در تنظیمات DNS را عوض کن (مثلاً Google) یا یک کانفیگ دیگر امتحان کن.");
        add("NET-103", "ENETUNREACH|Network is unreachable", "شبکه در دسترس نیست", "به وای‌فای یا دیتا وصل شو و دوباره تلاش کن.");
        add("NET-104", "ECONNREFUSED|Connection refused", "سرور اتصال را رد کرد", "پورت یا سرور از کار افتاده. کانفیگ دیگری انتخاب کن یا اشتراک را بروزرسانی کن.");
        add("NET-105", "ECONNRESET|Connection reset|reset by peer", "اتصال از طرف سرور/فایروال قطع شد", "احتمالاً فیلترینگ است. کانفیگ با پروتکل/پورت دیگری (Reality یا ws+tls) انتخاب کن.");
        add("NET-106", "Software caused connection abort|Broken pipe|EPIPE|unexpected end of stream|unexpected EOF|EOF", "اتصال وسط کار قطع شد", "یک بار دوباره وصل شو. تکرار شد: کانفیگ دیگر یا شبکه‌ی دیگر.");
        add("NET-107", "No route to host|EHOSTUNREACH", "مسیری به سرور نیست", "شبکه یا سرور مشکل دارد؛ کانفیگ دیگر را امتحان کن.");
        add("NET-108", "Address already in use|EADDRINUSE|bind: |BindException", "پورت اشغال است", "برنامه را کامل ببند و دوباره باز کن؛ در تب پروکسی پورت را عوض کن.");
        add("NET-109", "failed to dial|dial tcp|dial udp|connect: ", "هسته نتوانست به سرور وصل شود", "کانفیگ بسته/فیلتر است. کانفیگ دیگر را امتحان کن.");
        add("NET-110", "ETIMEDOUT|Connection timed out", "زمان اتصال به سرور تمام شد", "سرور در دسترس نیست؛ کانفیگ دیگر را امتحان کن.");
        add("NET-111", "Cleartext HTTP|CLEARTEXT", "اتصال HTTP ساده مسدود است", "لینک را با https امتحان کن.");
        add("NET-112", "اینترنت از این کانفیگ رد نمی‌شود", "این کانفیگ اینترنت ندارد", "کانفیگ دیگری انتخاب کن (تب اشتراک ← آیکن سرعت ← بهترین ریل دیلی).");
        // --- TLS / گواهی ---
        add("TLS-201", "SSLHandshake|handshake|tls: |remote error: tls", "دست‌دادن TLS ناموفق", "ساعت گوشی را چک کن (تاریخ و زمان خودکار). اگر درست بود، SNI/Host کانفیگ یا خود کانفیگ مشکل دارد.");
        add("TLS-202", "CertPathValidator|Trust anchor|x509:|certificate|CertificateException", "گواهی TLS معتبر نیست", "تاریخ گوشی را درست کن. اگر لینک اشتراک گواهی خودامضا دارد، برنامه خودش با هشدار می‌پذیرد.");
        add("TLS-203", "hostname verification|Hostname .* not verified|not verified", "نام گواهی با آدرس نمی‌خواند", "لینک را با دامنه‌ی درست باز کن یا مدیر اشتراک را در جریان بگذار.");
        add("TLS-204", "REALITY|processed invalid connection|reality", "خطای Reality", "کلید عمومی (pbk) یا shortId یا SNI کانفیگ اشتباه است؛ اشتراک را بروزرسانی کن.");
        add("TLS-205", "bad certificate|unknown authority|certificate signed by unknown", "گواهی سرور ناشناخته است", "کانفیگ را از مدیر دوباره بگیر.");
        // --- هسته و فایل‌ها ---
        add("CORE-301", "UnsatisfiedLinkError|dlopen failed|library .* not found|لود نشد", "کتابخانه‌ی tun2socks لود نشد", "گوشی باید ۶۴ بیتی (arm64) باشد. برنامه را حذف و نسخه‌ی تازه را نصب کن.");
        add("CORE-302", "هسته Xray در برنامه نیست|libxray|Cannot run program|error=2|No such file", "فایل هسته پیدا نشد", "نسخه‌ی کامل APK را نصب کن (نه نسخه‌ی کم‌حجم/تکه‌تکه) و روی گوشی ۶۴ بیتی.");
        add("CORE-303", "error=13|Permission denied|EACCES", "اجازه‌ی اجرای هسته داده نشد", "برنامه را حذف و از روی همان APK رسمی دوباره نصب کن؛ نصب با «Split APK» یا Work profile مشکل می‌دهد.");
        add("CORE-304", "هسته بسته شد|هسته راه نیفتاد|failed to start|Failed to start", "هسته بالا نیامد", "لاگ هسته را از تنظیمات ببین؛ معمولاً کانفیگ ناقص است. کانفیگ دیگر یا بروزرسانی اشتراک.");
        add("CORE-305", "geoip|geosite|geo.dat", "فایل geo خراب است", "برنامه خودکار بدون آن تلاش می‌کند؛ تنظیمات ← «سایت‌های ایرانی مستقیم» را خاموش کن.");
        add("CORE-306", "invalid UUID|uuid|invalid user id", "UUID کانفیگ نامعتبر است", "کانفیگ ناقص است؛ از مدیر دوباره بگیر.");
        add("CORE-307", "unknown cipher|unsupported cipher|invalid method", "روش رمزنگاری پشتیبانی نمی‌شود", "کانفیگ دیگری با روش استاندارد (aes-128-gcm یا chacha20) انتخاب کن.");
        add("CORE-308", "failed to parse|json: |invalid character|unmarshal|JSONException", "فایل/کانفیگ خراب است", "اشتراک را بروزرسانی کن؛ اگر ماند، کانفیگ را حذف و دوباره اضافه کن.");
        add("CORE-309", "websocket: bad handshake|bad handshake", "ws به سرور نرسید", "مسیر (path) یا Host کانفیگ اشتباه است؛ کانفیگ دیگر را امتحان کن.");
        add("CORE-310", "grpc|rpc error", "خطای gRPC", "serviceName یا پورت اشتباه است؛ کانفیگ دیگر را امتحان کن.");
        add("CORE-311", "xhttp|splithttp", "خطای xhttp", "سرور نسخه‌ی جدید Xray لازم دارد؛ کانفیگ دیگر را امتحان کن.");
        add("CORE-312", "هسته‌ی جایگزین ندارد|برای این کانفیگ", "هسته‌ی جایگزین نیست", "پروتکل این کانفیگ فقط یک هسته دارد؛ کانفیگ دیگر را امتحان کن.");
        add("CORE-313", "libsingbox|sing-box", "خطای sing-box", "لاگ هسته را ببین؛ کانفیگ Hysteria/TUIC ممکن است پارامتر ناقص داشته باشد.");
        // --- VPN و سیستم ---
        add("VPN-401", "مجوز VPN داده نشد|establish|VpnService.prepare|prepare", "مجوز VPN داده نشد", "وقتی پنجره‌ی «درخواست اتصال» آمد «تأیید» را بزن. اگر نیامد، VPN دیگری را قطع کن.");
        add("VPN-402", "Another VPN|always-on|lockdown", "VPN دیگری فعال است", "تنظیمات گوشی ← VPN: VPN قبلی را قطع یا «Always-on» آن را خاموش کن.");
        add("VPN-403", "ForegroundServiceStartNotAllowed|BackgroundServiceStartNotAllowed|startForegroundService", "اندروید اجازه‌ی شروع سرویس نداد", "برنامه را باز کن و از داخل خود برنامه وصل شو؛ باتری برنامه را روی «بدون محدودیت» بگذار.");
        add("VPN-404", "MissingForegroundServiceType|SecurityException.*FOREGROUND", "نوع سرویس پیش‌زمینه رد شد", "برنامه را آپدیت کن؛ مشکل با نسخه‌ی جدید رفع شده است.");
        add("SYS-501", "OutOfMemoryError|OOM|Cannot allocate memory|ENOMEM", "حافظه‌ی گوشی پر است", "برنامه‌های پس‌زمینه را ببند؛ در تنظیمات «Mux» را خاموش و «حالت کم‌مصرف» را روشن کن.");
        add("SYS-502", "ENOSPC|No space left", "فضای گوشی پر است", "کمی فضا آزاد کن و دوباره تلاش کن.");
        add("SYS-503", "Too many open files|EMFILE", "تعداد اتصال‌ها زیاد است", "برنامه را ببند و باز کن؛ پروکسی اشتراکی را خاموش کن.");
        add("SYS-504", "SecurityException", "اندروید دسترسی را نداد", "مجوز اعلان و VPN را بررسی کن (تنظیمات گوشی ← برنامه‌ها ← ابولیکس).");
        add("SYS-505", "BadTokenException|WindowManager", "پنجره بعد از بسته شدن صفحه باز شد", "مشکل جزئی است؛ دوباره امتحان کن.");
        add("SYS-506", "ActivityNotFoundException|No Activity found", "برنامه‌ی لازم روی گوشی نیست", "مرورگر یا تلگرام را نصب کن یا لینک را دستی کپی کن.");
        add("SYS-507", "NullPointerException", "خطای داخلی (NPE)", "برنامه را ببند و باز کن؛ تکرار شد «کپی گزارش» را برای سازنده بفرست.");
        add("SYS-508", "IndexOutOfBounds|ArrayIndexOutOfBounds", "خطای داخلی (لیست)", "برنامه را ببند و باز کن؛ تکرار شد گزارش را بفرست.");
        add("SYS-509", "ClassCastException|IllegalStateException|IllegalArgumentException", "خطای داخلی", "برنامه را ببند و باز کن؛ تکرار شد گزارش را بفرست.");
        add("SYS-510", "NumberFormatException", "عدد نامعتبر در کانفیگ", "کانفیگ ناقص است؛ از مدیر دوباره بگیر.");
        add("SYS-511", "Resources\\$NotFound|NotFoundException", "منبع پیدا نشد", "برنامه را دوباره نصب کن.");
        add("SYS-512", "StackOverflow", "خطای داخلی (بازگشت بی‌پایان)", "گزارش را برای سازنده بفرست.");
        add("SYS-513", "DeadObjectException|TransactionTooLarge|RemoteException", "ارتباط با سیستم قطع شد", "برنامه را ببند و باز کن.");
        // --- اشتراک ---
        add("SUB-601", "کانفیگ قابل‌استفاده‌ای پیدا نشد|no usable|HTML|<html", "اشتراک کانفیگی ندارد", "لینک را با برنامه‌ی دیگر یا مرورگر باز کن؛ اگر صفحه‌ی وب آمد، لینک مخصوص اپلیکیشن را از مدیر بگیر.");
        add("SUB-602", "کانفیگ معتبری انتخاب نشده|کانفیگی انتخاب نشده", "کانفیگی انتخاب نشده", "در تب اشتراک یک کانفیگ را لمس کن تا انتخاب شود.");
        add("SUB-603", "لینک نامعتبر|MalformedURL|no protocol", "لینک اشتراک نامعتبر است", "لینک باید با http:// یا https:// شروع شود.");
        add("SUB-604", "پورت .* در دسترس نیست", "پورت پروکسی اشتراکی اشغال است", "در تب پروکسی پورت دیگری انتخاب کن.");
        // کدهای HTTP
        int[] codes = {400, 401, 403, 404, 405, 408, 410, 429, 500, 502, 503, 504, 520, 521, 522, 523, 524, 525, 526};
        String[] ttl = {"درخواست نامعتبر", "نیاز به ورود/توکن", "دسترسی ممنوع", "لینک پیدا نشد", "روش مجاز نیست", "زمان درخواست تمام شد", "لینک حذف شده", "درخواست‌ها زیاد است", "خطای سرور", "دروازه‌ی بد", "سرور در دسترس نیست", "زمان دروازه تمام شد",
                "خطای ناشناخته‌ی Cloudflare", "سرور مبدأ خاموش است", "اتصال به سرور مبدأ زمان‌بر شد", "سرور مبدأ در دسترس نیست", "زمان سرور مبدأ تمام شد", "دست‌دادن SSL با سرور مبدأ ناموفق", "گواهی سرور مبدأ نامعتبر"};
        String[] fx = {"لینک را دوباره از مدیر بگیر.", "توکن لینک اشتباه یا منقضی است؛ لینک جدید بگیر.", "سرور دسترسی را بسته؛ با فیلترشکن دیگر یا شبکه‌ی دیگر امتحان کن.", "لینک اشتباه یا اشتراک حذف شده؛ از مدیر بپرس.", "لینک اشتباه است.", "چند دقیقه بعد دوباره بزن.", "اشتراک حذف شده؛ لینک جدید بگیر.", "چند دقیقه صبر کن و دوباره بزن.", "مشکل از پنل است؛ بعداً دوباره امتحان کن.", "مشکل از پنل است؛ بعداً دوباره امتحان کن.", "پنل موقتاً خاموش است؛ بعداً دوباره امتحان کن.", "پنل کند است؛ بعداً دوباره امتحان کن.",
                "پنل مشکل دارد؛ بعداً امتحان کن.", "پنل خاموش است؛ به مدیر خبر بده.", "پنل کند است؛ بعداً امتحان کن.", "پنل خاموش است؛ به مدیر خبر بده.", "پنل کند است؛ بعداً امتحان کن.", "گواهی پنل مشکل دارد؛ به مدیر خبر بده.", "گواهی پنل مشکل دارد؛ به مدیر خبر بده."};
        for (int k = 0; k < codes.length; k++) add("HTTP-" + codes[k], "HTTP " + codes[k] + "\\b", "پنل اشتراک: " + ttl[k] + " (" + codes[k] + ")", fx[k]);
        add("HTTP-000", "HTTP [0-9]{3}", "پنل اشتراک پاسخ نامعتبر داد", "لینک را بررسی و بعداً دوباره امتحان کن.");
    }

    /** نزدیک‌ترین خطای شناخته‌شده؛ همیشه یک جواب برمی‌گرداند */
    static Info find(String raw) {
        String s = raw == null ? "" : raw;
        for (Object[] r : DB) if (((Pattern) r[1]).matcher(s).find()) return new Info((String) r[0], (String) r[2], (String) r[3]);
        return new Info("ABX-000", "خطای ناشناخته", "برنامه را ببند و باز کن. اگر تکرار شد «کپی گزارش» را بزن و برای ادمین بفرست.");
    }
    static int knownCount() { return DB.size(); }

    static String report(String raw) {
        Info f = find(raw);
        return "ابولیکس v" + BuildConfig.VERSION_NAME + " | " + Build.MANUFACTURER + " " + Build.MODEL + " | Android " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ") | "
                + Arrays.toString(Build.SUPPORTED_ABIS) + "\n[" + f.code + "] " + f.title + "\n\n" + raw + "\n\n--- app log ---\n" + appLog()
                + "\n\n--- core log ---\n" + AbulixVpnService.tail(40);
    }

    // ===================== نمایش خطا =====================
    static void showError(final MainActivity a, final String raw) {
        try {
            final Info f = find(raw);
            LinearLayout box = new LinearLayout(a);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            box.setPadding(a.dp(18), a.dp(16), a.dp(18), a.dp(10));
            box.addView(a.tv(f.title, 17, 0xFFFF8A80, true));
            box.addView(a.tv("کد خطا: " + f.code, 11, MainActivity.MUTED, false), a.lp(-1, -2, 0, 2, 0, 0, 8));
            box.addView(a.tv("✅ راه‌حل", 13, Th.a1(), true));
            box.addView(a.tv(f.fix, 13, MainActivity.TXT, false), a.lp(-1, -2, 0, 2, 0, 0, 10));
            String shown = raw == null ? "" : raw.trim();
            if (shown.length() > 260) shown = shown.substring(0, 260) + "…";
            TextView det = a.tv(shown, 10, MainActivity.MUTED, false);
            det.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            box.addView(det);
            ScrollView sv = new ScrollView(a);
            sv.addView(box);
            new AlertDialog.Builder(a).setView(sv)
                    .setPositiveButton("کپی گزارش", (d, w) -> { a.copyText(report(raw)); })
                    .setNegativeButton("بستن", null).show();
        } catch (Throwable t) { a.toast(raw == null ? "خطا" : raw); }
    }

    // ===================== لاگ‌ها =====================
    static void showLogs(final MainActivity a) {
        final Dialog d;
        try { d = new Dialog(a); d.requestWindowFeature(Window.FEATURE_NO_TITLE); } catch (Throwable t) { return; }
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        box.setPadding(a.dp(14), a.dp(14), a.dp(14), a.dp(12));
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{Th.bg2(), Th.bg1()});
        bg.setCornerRadius(a.dp(22)); bg.setStroke(a.dp(1), Th.a1());
        box.setBackground(bg);
        LinearLayout top = new LinearLayout(a);
        top.setGravity(Gravity.CENTER_VERTICAL);
        final int[] mode = {0};
        final TextView body = a.tv("", 11, MainActivity.TXT, false);
        body.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        body.setTextIsSelectable(true);
        final TextView t1 = a.ghost("برنامه", null), t2 = a.ghost("هسته", null);
        final Runnable fill = () -> {
            String s = mode[0] == 0 ? appLog() : AbulixVpnService.tail(200);
            body.setText(s.isEmpty() ? "— خالی —" : s);
            t1.setTextColor(mode[0] == 0 ? Th.a1() : MainActivity.MUTED); t2.setTextColor(mode[0] == 1 ? Th.a1() : MainActivity.MUTED);
        };
        t1.setOnClickListener(v -> { mode[0] = 0; fill.run(); });
        t2.setOnClickListener(v -> { mode[0] = 1; fill.run(); });
        top.addView(t1, a.lp(0, -2, 1, 0, 0, 4, 0));
        top.addView(t2, a.lp(0, -2, 1, 4, 0, 4, 0));
        IconBtn cp = new IconBtn(a, IconBtn.T_COPY, 38);
        cp.setOnClickListener(v -> a.copyText(mode[0] == 0 ? appLog() : AbulixVpnService.tail(200)));
        IconBtn rf = new IconBtn(a, IconBtn.T_REFRESH, 38);
        rf.setOnClickListener(v -> fill.run());
        IconBtn tr = new IconBtn(a, IconBtn.T_TRASH, 38);
        tr.setOnClickListener(v -> { if (mode[0] == 0) clearApp(); else synchronized (AbulixVpnService.LOG) { AbulixVpnService.LOG.clear(); } fill.run(); });
        top.addView(rf, a.lp(-2, -2, 0, 4, 0, 0, 0)); top.addView(cp, a.lp(-2, -2, 0, 4, 0, 0, 0)); top.addView(tr, a.lp(-2, -2, 0, 4, 0, 0, 0));
        box.addView(top, a.lp(-1, -2, 0, 0, 0, 0, 8));
        ScrollView sv = new ScrollView(a);
        sv.addView(body);
        box.addView(sv, new LinearLayout.LayoutParams(-1, a.dp(380)));
        TextView close = a.ghost("✕", v -> d.dismiss());
        box.addView(close, a.lp(-1, -2, 0, 8, 0, 0, 0));
        fill.run();
        d.setContentView(box);
        if (d.getWindow() != null) {
            d.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            d.getWindow().setLayout((int) (a.getResources().getDisplayMetrics().widthPixels * 0.94f), -2);
        }
        try { d.show(); } catch (Throwable ignored) { }
    }
}
