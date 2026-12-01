package com.abulix.vpn;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ApplicationInfo;
import android.content.pm.ResolveInfo;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.net.VpnService;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.MotionEvent;
import android.view.HapticFeedbackConstants;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import org.json.JSONArray;
import org.json.JSONObject;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

public class MainActivity extends Activity {
    static final int TXT = 0xFFEAF0FF, MUTED = 0xFF9AA6C8;
    static final Object L = new Object();

    private final Handler h = new Handler(Looper.getMainLooper());
    private Typeface tf;
    private int tab = 0, lastState = 0;
    private FrameLayout content;
    private LinearLayout tabbar;
    private FxView fx;

    // home
    private ConnectButton cb;
    private TextView tStatus, tNode, tPing, tPingT, tIp, tSpd, tMult, tAdCount;
    private long lastMult = 0;
    private volatile long pingMs = -2, pingT = -2;
    private volatile String[] ipi;
    private volatile boolean testing;
    static volatile long lastTestAt = 0;
    private volatile boolean smartBusy;
    private static boolean launchAdShown = false;
    private Runnable proxyRefresh;
    private long lastAutoChk = 0;
    private Switch perAppSw;
    private TextView appsInfo;
    // stats
    private TextView tDn, tUp, tToday, tAll, tSess, tTodayB, tAllB, tSessB;
    // subs
    final Map<String, Long> tcp = new HashMap<>();   // ریل دیلی
    final Map<String, Long> pg = new HashMap<>();    // پینگ TCP
    final Map<String, TextView> tcpViews = new HashMap<>();
    private LinearLayout usageBox;
    private int usageVer = -1, lastUsageState = -1;

    // ===================== lifecycle =====================
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Store.init(this);
        tf = Typeface.create("sans-serif-rounded", Typeface.NORMAL);
        if (tf == null) tf = Typeface.create("sans-serif", Typeface.NORMAL);
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 2);
        buildUi();
        if (Store.getI("updHours", 3) > 0 && subsDue()) refreshSubs(false);
        boolean crashed = showLastCrash();
        final boolean firstSetup = !Store.getB("firstSetupDone", false);
        if (System.currentTimeMillis() - Store.getL("updChecked", 0) > 24L * 3600_000L)
            h.postDelayed(() -> { if (!isFinishing()) UpdateCheck.run(this, false); }, firstSetup ? 25_000 : 4000);
        final boolean showLaunchAd = !crashed && b == null && !launchAdShown;
        if (showLaunchAd) launchAdShown = true;
        if (firstSetup) h.postDelayed(() -> showFirstRunSetup(showLaunchAd), 350);
        else if (showLaunchAd) h.postDelayed(() -> { if (!isFinishing()) AdUi.show(this, AdUi.LAUNCH_MS, null); }, 400);
    }

    /** One-time 20-second first-run preparation screen with real local preflight checks. */
    private void showFirstRunSetup(final boolean showLaunchAd) {
        if (isFinishing() || isDestroyed()) return;
        final android.app.Dialog dialog = new android.app.Dialog(this);
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setGravity(Gravity.CENTER_HORIZONTAL);
        panel.setPadding(dp(22), dp(22), dp(22), dp(18));
        panel.setBackground(shape(Th.bg2(), Th.a1(), 22));
        TextView title = tv("به ابولیکس خوش آمدی", 21, Th.a1(), true);
        title.setGravity(Gravity.CENTER);
        panel.addView(title, lp(-1, -2, 0, 0, 0, 0, 8));
        TextView subtitle = tv("در حال بررسی و آماده‌سازی اولیه", 13, MUTED, false);
        subtitle.setGravity(Gravity.CENTER);
        panel.addView(subtitle, lp(-1, -2, 0, 0, 0, 0, 16));
        android.widget.ProgressBar progress = new android.widget.ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100); progress.setProgress(0);
        if (Build.VERSION.SDK_INT >= 21) progress.setProgressTintList(ColorStateList.valueOf(Th.a1()));
        panel.addView(progress, lp(-1, dp(9), 0, 0, 0, 0, 12));
        TextView percent = tv("۰٪", 14, TXT, true); percent.setGravity(Gravity.CENTER);
        panel.addView(percent, lp(-1, -2, 0, 0, 0, 0, 8));
        TextView status = tv("شروع بررسی اجزای برنامه…", 12, MUTED, false);
        status.setGravity(Gravity.CENTER); status.setMinHeight(dp(42));
        panel.addView(status, lp(-1, -2, 0, 0, 0, 0, 8));
        TextView detail = tv("این مرحله فقط یک‌بار اجرا می‌شود.", 11, MUTED, false);
        detail.setGravity(Gravity.CENTER);
        panel.addView(detail, lp(-1, -2, 0, 0, 0, 0, 0));
        dialog.setContentView(panel);
        dialog.setCancelable(false);
        dialog.setOnKeyListener((d, key, event) -> key == android.view.KeyEvent.KEYCODE_BACK);
        android.view.Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawableResource(android.R.color.transparent);
            window.setLayout((int)(getResources().getDisplayMetrics().widthPixels * .88f), -2);
            window.setGravity(Gravity.CENTER);
        }
        dialog.show();
        if (dialog.getWindow() != null) dialog.getWindow().setLayout((int)(getResources().getDisplayMetrics().widthPixels * .88f), -2);
        panel.setScaleX(.92f); panel.setScaleY(.92f); panel.setAlpha(0f);
        panel.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(420)
                .setInterpolator(new android.view.animation.OvershootInterpolator(1.25f)).start();

        final String[] stages = {
                "بررسی نسخه اندروید و سازگاری دستگاه…",
                "آماده‌سازی فهرست DNS و آزمایش شبکه…",
                "بررسی فایل‌های هسته Xray و sing-box…",
                "بررسی پل تونل و کتابخانه‌های شبکه…",
                "ساخت فهرست برنامه‌ها و آماده‌سازی انتخاب بازی…",
                "تنظیم بهینه‌سازی باتری و رابط کاربری…",
                "نهایی‌سازی تنظیمات اولیه ابولیکس…"
        };
        final String[] result = {"در حال اجرای بررسی‌های محلی…"};
        final boolean[] checked = {false};
        new Thread(() -> {
            try {
                int sdk = Build.VERSION.SDK_INT;
                int dnsCount = DnsManager.SERVERS.length;
                java.util.Set<String> dnsSeen = new java.util.HashSet<>();
                int validDns = 0;
                for (DnsManager.Server dns : DnsManager.SERVERS) {
                    if (DnsManager.isValidIpv4(dns.ip) && dnsSeen.add(dns.ip)) validDns++;
                }
                String nativeDir = getApplicationInfo().nativeLibraryDir;
                boolean xray = new java.io.File(nativeDir, "libxray.so").isFile();
                boolean sing = new java.io.File(nativeDir, "libsingbox.so").isFile();
                boolean hev = new java.io.File(nativeDir, "libhev-socks5-tunnel.so").isFile();
                int apps = getPackageManager().getInstalledApplications(0).size();
                boolean bridge;
                try { Class.forName("com.abulix.vpn.TProxyService"); bridge = true; }
                catch (Throwable e) { bridge = false; }
                result[0] = "Android " + sdk + "  •  " + validDns + "/" + dnsCount + " DNS معتبر و یکتا  •  " + apps + " برنامه\n"
                        + "ABI: " + android.os.Build.SUPPORTED_ABIS[0] + "\n"
                        + (xray ? "✓ Xray" : "✕ Xray") + "   " + (sing ? "✓ sing-box" : "اختیاری: sing-box")
                        + "   " + (hev && bridge ? "✓ تونل" : "✕ تونل");
            } catch (Throwable t) { result[0] = "بررسی اولیه انجام شد؛ برخی اطلاعات دستگاه در دسترس نبود."; }
            checked[0] = true;
        }, "abulix-first-check").start();

        final long started = SystemClock.elapsedRealtime();
        h.post(new Runnable() {
            @Override public void run() {
                if (isFinishing() || isDestroyed() || !dialog.isShowing()) return;
                long elapsed = SystemClock.elapsedRealtime() - started;
                int pct = (int)Math.min(100, elapsed * 100L / 20_000L);
                progress.setProgress(pct);
                percent.setText(pct + "٪");
                int stage = Math.min(stages.length - 1, (int)(elapsed / 2850L));
                status.setText(stages[stage]);
                if (checked[0] && elapsed >= 15_000) detail.setText(result[0]);
                else detail.setText("آماده‌سازی مرحله " + (stage + 1) + " از " + stages.length);
                if (elapsed >= 20_000) {
                    Store.putB("firstSetupDone", true);
                    try { dialog.dismiss(); } catch (Throwable ignored) { }
                    if (showLaunchAd && !isFinishing()) AdUi.show(MainActivity.this, AdUi.LAUNCH_MS, null);
                    return;
                }
                h.postDelayed(this, 250);
            }
        });
    }

    private static String readFile(java.io.File f) {
        try (java.io.FileInputStream in = new java.io.FileInputStream(f); java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream()) {
            byte[] buf = new byte[4096]; int r;
            while ((r = in.read(buf)) > 0) o.write(buf, 0, r);
            return o.toString("UTF-8");
        } catch (Exception e) { return ""; }
    }

    /** اگر دفعه‌ی قبل کرش کرده بود، متن خطا را نشان می‌دهد تا بشود رفعش کرد */
    private boolean showLastCrash() {
        try {
            java.io.File f = App.crashFile(this);
            if (!f.exists() || f.length() == 0) return false;
            final String txt = readFile(f);
            f.delete();
            if (txt.isEmpty()) return false;
            TextView t = tv(txt, 10, 0xFF222222, false);
            t.setTextIsSelectable(true); t.setPadding(dp(16), dp(10), dp(16), dp(10));
            t.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            ScrollView sv = new ScrollView(this); sv.addView(t);
            new AlertDialog.Builder(this).setTitle("دفعه‌ی قبل برنامه بسته شد 😕")
                    .setMessage("متن خطا را کپی کن و برای سازنده بفرست تا درست شود:").setView(sv)
                    .setPositiveButton("کپی", (d, w) -> { copyText(txt); toast("کپی شد"); })
                    .setNegativeButton("بستن", null).show();
            return true;
        } catch (Throwable e) { return false; }
    }

    private final Runnable tickR = new Runnable() {
        @Override public void run() {
            try { tick(); } catch (Throwable t) { Diag.e("tick: " + t); }
            h.postDelayed(this, Store.getB("batterySaver", true) ? 2000 : 1000);
        }
    };
    @Override protected void onResume() { super.onResume(); usageVer = -1; h.post(tickR); }
    @Override protected void onPause() { super.onPause(); h.removeCallbacks(tickR); }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == SubsPage.REQ_CAMERA) {
            SubsPage.onQrPermissionResult(this, grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED);
        }
    }

    @Override protected void onActivityResult(int req, int res, Intent d) {
        SubsPage.onQrActivityResult(req);
        if (req == 1) { if (res == RESULT_OK) startVpn(); else toast("مجوز VPN داده نشد"); return; }
        try {
            if (req == SubsPage.REQ_GALLERY && res == RESULT_OK && d != null && d.getData() != null) {
                final Uri u = d.getData();
                new Thread(() -> {
                    final String txt = Qr.decode(getApplicationContext(), u);
                    runOnUiThread(() -> { if (txt == null) toast("QR پیدا نشد"); else handleText(txt, ""); });
                }).start();
                return;
            }
            com.google.zxing.integration.android.IntentResult r = com.google.zxing.integration.android.IntentIntegrator.parseActivityResult(req, res, d);
            if (r != null && r.getContents() != null) handleText(r.getContents(), "");
        } catch (Throwable e) { Diag.e("onActivityResult: " + e); toast("خطا: " + e); }
    }

    // ===================== helpers =====================
    int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }
    void toast(String s) { Toast.makeText(this, s, s.length() > 40 ? Toast.LENGTH_LONG : Toast.LENGTH_SHORT).show(); }

    TextView tv(String s, int sp, int col, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(sp); t.setTextColor(col);
        if (tf != null) t.setTypeface(tf, bold ? Typeface.BOLD : Typeface.NORMAL);
        else if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    GradientDrawable shape(int fill, int stroke, int r) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill); g.setCornerRadius(dp(r));
        if (stroke != 0) g.setStroke(dp(1), stroke);
        return g;
    }

    LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(16), dp(14), dp(16), dp(14));
        int[] gl = {0x1A, 0x2A, 0x44};
        c.setBackground(shape((gl[Math.max(0, Math.min(2, Store.getI("glass", 1)))] << 24) | 0xFFFFFF, 0x26FFFFFF, 18));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, 0, 0, dp(12));
        c.setLayoutParams(lp);
        return c;
    }

    TextView btn(String s, View.OnClickListener l) {
        TextView t = tv(s, 14, 0xFF001018, true);
        t.setGravity(Gravity.CENTER); t.setPadding(dp(16), dp(11), dp(16), dp(11));
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{Th.a1(), Th.a2()});
        g.setCornerRadius(dp(14)); t.setBackground(g); t.setOnClickListener(l); press(t);
        return t;
    }

    TextView ghost(String s, View.OnClickListener l) {
        TextView t = tv(s, 13, Th.a1(), true);
        t.setGravity(Gravity.CENTER); t.setPadding(dp(14), dp(9), dp(14), dp(9));
        t.setBackground(shape(0x00000000, Th.a1(), 12)); t.setOnClickListener(l); press(t);
        return t;
    }

    void press(View v) {
        try {   // موج لمس (Ripple) روی هر چیزِ دارای پس‌زمینه
            android.graphics.drawable.Drawable bg = v.getBackground();
            if (bg != null && !(bg instanceof android.graphics.drawable.RippleDrawable))
                v.setBackground(new android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(0x55FFFFFF), bg, null));
        } catch (Throwable ignored) { }
        v.setOnTouchListener((x, e) -> {
            int ac = e.getActionMasked();
            if (ac == MotionEvent.ACTION_DOWN) x.animate().scaleX(0.95f).scaleY(0.95f).setDuration(90).start();
            else if (ac == MotionEvent.ACTION_UP || ac == MotionEvent.ACTION_CANCEL) x.animate().scaleX(1f).scaleY(1f).setDuration(160).start();
            return false;
        });
    }

    /** ورود آرام و پله‌ای کارت‌ها */
    private void stagger(View page) {
        if (!(page instanceof ScrollView)) return;
        View in = ((ScrollView) page).getChildAt(0);
        if (!(in instanceof ViewGroup)) return;
        ViewGroup g = (ViewGroup) in;
        for (int i = 0; i < g.getChildCount() && i < 24; i++) {
            View c = g.getChildAt(i);
            c.setAlpha(0f); c.setTranslationY(dp(34)); c.setScaleX(0.91f); c.setScaleY(0.91f);
            c.animate().alpha(1f).translationY(0).scaleX(1f).scaleY(1f)
                    .setStartDelay(Math.min(i, 14) * 52L).setDuration(520)
                    .setInterpolator(new android.view.animation.OvershootInterpolator(1.15f)).start();
        }
    }

    /** نمایش پینگ و ریل دیلی با رنگ */
    void styled(TextView t, long ping, long real) {
        SpannableStringBuilder sb = new SpannableStringBuilder();
        String a1 = ping == -2 ? "TCP ندارد" : ping < 0 ? "TCP سرور ✕" : "TCP سرور " + ping;
        String b1 = real < 0 ? "HTTP تاخیر ✕" : "HTTP تاخیر " + real + "ms";
        int c1 = ping == -2 ? MUTED : msColor(ping), c2 = msColor(real);
        sb.append(a1); sb.setSpan(new ForegroundColorSpan(c1), 0, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        int st = sb.length() + 1;
        sb.append("\n").append(b1); sb.setSpan(new ForegroundColorSpan(c2), st, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        t.setText(sb); t.setTextSize(11); t.setGravity(Gravity.CENTER);
    }

    static int msColor(long ms) { return ms < 0 ? 0xFFFF6B6B : ms < 300 ? 0xFF4CFF9A : ms < 800 ? 0xFFFFD54F : 0xFFFF9B54; }

    LinearLayout.LayoutParams lp(int w, int hh, float wt, int l, int t, int r, int b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, hh, wt);
        p.setMargins(dp(l), dp(t), dp(r), dp(b)); return p;
    }

    ScrollView scroll(LinearLayout inner) {
        ScrollView s = new ScrollView(this);
        s.setFillViewport(false); s.setVerticalScrollBarEnabled(false);
        inner.setOrientation(LinearLayout.VERTICAL);
        inner.setPadding(dp(14), dp(6), dp(14), dp(14));
        s.addView(inner, new ViewGroup.LayoutParams(-1, -2));
        return s;
    }

    Switch sw(String title, String sub, final String key, boolean def, final Runnable onCh) {
        Switch s = new Switch(this);
        s.setText(title); s.setTextColor(TXT); s.setTextSize(15);
        if (tf != null) s.setTypeface(tf);
        s.setChecked(Store.getB(key, def));
        int[][] st = {{android.R.attr.state_checked}, {}};
        s.setThumbTintList(new ColorStateList(st, new int[]{Th.a1(), 0xFFB0B8D0}));
        s.setTrackTintList(new ColorStateList(st, new int[]{(Th.a1() & 0xFFFFFF) | 0x66000000, 0x44FFFFFF}));
        s.setPadding(0, dp(8), 0, dp(8));
        s.setOnCheckedChangeListener((v, on) -> {
            Store.putB(key, on);
            if (Th.anim()) { v.setScaleX(0.96f); v.setScaleY(0.96f); v.animate().scaleX(1f).scaleY(1f).setDuration(260).setInterpolator(new android.view.animation.OvershootInterpolator(3f)).start(); }
            if (onCh != null) onCh.run();
        });
        return s;
    }

    static String fmt(double b) {
        if (b < 1024) return (long) b + " B";
        if (b < 1048576) return String.format(Locale.US, "%.1f KB", b / 1024);
        if (b < 1073741824) return String.format(Locale.US, "%.2f MB", b / 1048576);
        return String.format(Locale.US, "%.2f GB", b / 1073741824);
    }

    // ===================== UI shell =====================
    private void buildUi() {
        FrameLayout root = new FrameLayout(this);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        fx = new FxView(this);
        root.addView(fx, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        root.addView(col, new FrameLayout.LayoutParams(-1, -1));
        if (Build.VERSION.SDK_INT >= 35) {   // اندروید ۱۵+: برنامه زیر نوار وضعیت/ناوبری کشیده می‌شود؛ فاصله‌ی لازم را می‌دهیم
            col.setOnApplyWindowInsetsListener((v, in) -> {
                android.graphics.Insets i = in.getInsets(android.view.WindowInsets.Type.systemBars() | android.view.WindowInsets.Type.displayCutout() | android.view.WindowInsets.Type.ime());
                v.setPadding(i.left, i.top, i.right, i.bottom);
                return android.view.WindowInsets.CONSUMED;
            });
        }

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(18), dp(12), dp(18), dp(6));
        TextView title = tv("ابولیکس", 24, Th.a1(), true);
        top.addView(title, lp(0, -2, 1, 0, 0, 0, 0));
        top.addView(tv("v" + ver(), 12, MUTED, false), lp(-2, -2, 0, 0, 0, 8, 0));
        IconBtn logBtn = new IconBtn(this, IconBtn.T_LOG, 36);
        logBtn.setOnClickListener(v -> Diag.showLogs(this));
        press(logBtn);
        top.addView(logBtn);
        col.addView(top, new LinearLayout.LayoutParams(-1, -2));

        content = new FrameLayout(this);
        col.addView(content, new LinearLayout.LayoutParams(-1, 0, 1f));

        tabbar = new LinearLayout(this);
        tabbar.setBackgroundColor(0x33000000);
        tabbar.setPadding(dp(6), dp(6), dp(6), dp(6));
        String[] nm = {"خانه", "اشتراک", "آمار", "برنامه‌ها", "پروکسی", "تنظیمات", "بازی"};
        for (int i = 0; i < 7; i++) {
            final int idx = i;
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER_HORIZONTAL);
            item.setPadding(0, dp(6), 0, dp(6));
            item.addView(new TabIcon(this, i), new LinearLayout.LayoutParams(-2, -2));
            TextView t = tv(nm[i], 11, MUTED, true);
            t.setGravity(Gravity.CENTER);
            item.addView(t, new LinearLayout.LayoutParams(-2, -2));
            item.setOnClickListener(v -> showTab(idx));
            tabbar.addView(item, new LinearLayout.LayoutParams(0, -2, 1f));
        }
        col.addView(tabbar, new LinearLayout.LayoutParams(-1, -2));

        if (Store.getB("keepOn", false)) getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().setStatusBarColor(Th.bg1());
        getWindow().setNavigationBarColor(Th.bg2());
        setContentView(root);
        showTab(tab);
        if (Th.anim()) { root.setAlpha(0f); root.setScaleX(1.04f); root.setScaleY(1.04f); root.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(480).start(); }
    }

    private String ver() {
        try { return getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (Exception e) { return "1.0"; }
    }

    void showTab(int i) {
        int prevTab = tab;
        tab = i;
        for (int k = 0; k < tabbar.getChildCount(); k++) {
            LinearLayout t = (LinearLayout) tabbar.getChildAt(k);
            boolean on = k == i;
            ((TabIcon) t.getChildAt(0)).setOn(on);
            ((TextView) t.getChildAt(1)).setTextColor(on ? Th.a1() : MUTED);
            t.setBackground(on ? shape(0x22FFFFFF, 0, 14) : null);
        }
        content.removeAllViews();
        cb = null; tStatus = null; tMult = null; lastMult = 0; tDn = null; usageBox = null; proxyRefresh = null; perAppSw = null; tcpViews.clear(); lastNum.clear();
        View page;
        try {
            switch (i) {
                case 1: page = subsPage(); break;
                case 2: page = statsPage(); break;
                case 3: page = appsPage(); break;
                case 4: page = proxyPage(); break;
                case 5: page = settingsPage(); break;
                case 6: page = gamePage(); break;
                default: page = homePage();
            }
        } catch (Throwable t) {   // خطای ساخت صفحه برنامه را نمی‌بندد؛ متن خطا با راه‌حل نشان داده می‌شود
            Diag.e("page " + i + ": " + t);
            LinearLayout box = new LinearLayout(this);
            box.addView(tv("⚠ " + Diag.find(String.valueOf(t)).title + "\n" + Diag.find(String.valueOf(t)).code, 15, 0xFFFF9B9B, true), lp(-1, -2, 0, 20, 20, 20, 8));
            final String raw = String.valueOf(t);
            box.addView(btn("⧉", v -> Diag.showError(this, raw)), lp(-2, -2, 0, 20, 0, 0, 0));
            page = scroll(box);
        }
        if (Th.anim()) {
            page.setAlpha(0f); page.setTranslationX((i >= prevTab ? -1 : 1) * dp(44));
            page.setScaleX(.975f); page.setScaleY(.975f);
            page.animate().alpha(1f).translationX(0).scaleX(1f).scaleY(1f).setDuration(420)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator(1.5f)).start();
            stagger(page);
        }
        content.addView(page, new FrameLayout.LayoutParams(-1, -1));
        tick();
    }

    // ===================== HOME =====================
    private final Map<TextView, Long> lastNum = new HashMap<>();

    /** عدد میلی‌ثانیه با انیمیشن شمارش از صفر + ضربه‌ی کوچک */
    private void showMs(final TextView t, long v) {
        Long old = lastNum.get(t);
        if (old != null && old == v) return;
        lastNum.put(t, v);
        t.setTextColor(msColor(v));
        if (!Th.anim()) { t.setText(v + " ms"); return; }
        android.animation.ValueAnimator va = android.animation.ValueAnimator.ofInt(0, (int) v);
        va.setDuration(500);
        va.addUpdateListener(an -> t.setText(an.getAnimatedValue() + " ms"));
        va.start();
        t.setScaleX(1.3f); t.setScaleY(1.3f);
        t.animate().scaleX(1f).scaleY(1f).setDuration(420).setInterpolator(new android.view.animation.OvershootInterpolator(2.5f)).start();
    }

    private LinearLayout stat(String title, TextView val) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setGravity(Gravity.CENTER_HORIZONTAL);
        l.addView(tv(title, 12, MUTED, false));
        l.addView(val);
        return l;
    }

    private View homePage() {
        LinearLayout in = new LinearLayout(this);
        in.setGravity(Gravity.CENTER_HORIZONTAL);
        cb = new ConnectButton(this);
        cb.setOnClickListener(v -> {
            if (Store.getB("haptic", true)) v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            onConnectClick();
        });
        in.addView(cb, new LinearLayout.LayoutParams(-2, -2));
        if (Th.anim()) { cb.setScaleX(0.55f); cb.setScaleY(0.55f); cb.animate().scaleX(1f).scaleY(1f).setStartDelay(120).setDuration(650).setInterpolator(new android.view.animation.OvershootInterpolator(2.2f)).start(); }
        tStatus = tv("", 18, TXT, true); tStatus.setGravity(Gravity.CENTER);
        in.addView(tStatus, lp(-1, -2, 0, 0, 0, 0, 2));
        tNode = tv("", 13, MUTED, false); tNode.setGravity(Gravity.CENTER);
        // دکمه‌ی «به کانفیگ اعتماد ندارم» زیر دکمه‌ی اتصال
        LinearLayout ut = card();
        LinearLayout utr = new LinearLayout(this);
        utr.setGravity(Gravity.CENTER_VERTICAL);
        IconBtn utI = new IconBtn(this, IconBtn.T_SHIELD, 40);
        utI.setClickable(false);
        utr.addView(utI, lp(-2, -2, 0, 0, 0, 10, 0));
        final TextView utHint = tv("", 11, MUTED, false);
        Switch uts = sw("به کانفیگ اعتماد ندارم", "", "untrusted", false, () -> {
            boolean on = Store.getB("untrusted", false);
            utHint.setText(on ? "فقط ترافیک رمزنگاری‌شده (HTTPS) رد می‌شود • HTTP و پروتکل‌های بدون رمز بسته • DNS امن (DoH)" : "");
            if (AbulixVpnService.state == 2) { toast("در حال اعمال…"); stopVpn(); h.postDelayed(this::startVpn, 1600); }
            else toast(on ? "✓ از اتصال بعدی" : "✓");
        });
        utr.addView(uts, lp(0, -2, 1, 0, 0, 0, 0));
        ut.addView(utr);
        if (Store.getB("untrusted", false)) utHint.setText("فقط ترافیک رمزنگاری‌شده (HTTPS) رد می‌شود • HTTP و پروتکل‌های بدون رمز بسته • DNS امن (DoH)");
        ut.addView(utHint);
        in.addView(ut, lp(-1, -2, 0, 0, 0, 0, 4));
        tNode.setOnClickListener(v -> { if (AbulixVpnService.state == 3 && !AbulixVpnService.err.isEmpty()) Diag.showError(this, AbulixVpnService.err); else showTab(1); });
        in.addView(tNode, lp(-1, -2, 0, 0, 0, 0, 14));

        LinearLayout c1 = card();
        c1.setOnClickListener(v -> { if (AbulixVpnService.state == 2) runTests(); });
        LinearLayout r1 = new LinearLayout(this);
        tPingT = tv("—", 24, Th.a2(), true);
        tPing = tv("—", 24, Th.a1(), true);
        r1.addView(stat("TCP سرور (مستقیم)", tPingT), lp(0, -2, 1, 0, 0, 0, 0));
        r1.addView(stat("HTTP Delay تونل", tPing), lp(0, -2, 1, 0, 0, 0, 0));
        c1.addView(r1);
        tIp = tv("", 14, TXT, false);
        c1.addView(tIp, lp(-1, -2, 0, 0, 10, 0, 4));
        c1.addView(tv("TCP handshake برای TCP؛ در کانفیگ UDP این عدد موجود نیست. HTTP Delay زمان پاسخ HTTPS از داخل تونل است.", 10, MUTED, false));
        in.addView(c1);

        LinearLayout ab = card();
        LinearLayout abr = new LinearLayout(this);
        abr.setGravity(Gravity.CENTER_VERTICAL);
        IconBtn shield = new IconBtn(this, IconBtn.T_SHIELD);
        shield.setClickable(false);
        abr.addView(shield, lp(-2, -2, 0, 0, 0, 10, 0));
        Switch abs = sw("AdBlock قوی", "", "adblockPro", true, () -> toast(AbulixVpnService.state == 2 ? "فهرست مسدودسازی از اتصال بعدی اعمال می‌شود" : "✓ مسدودسازی فعال"));
        Switch sanction = sw("تحریم‌شکن DNS", "", "sanctionDns", false, () -> {
            if (Store.getB("sanctionDns", false)) Store.putB("malwareDns", false);
            restartVpnForSettings("DNS تحریم‌شکن");
            if (Store.getB("sanctionDns", false)) toast("DNS ایرانی از بین سرورهای پاسخ‌گو انتخاب می‌شود؛ محدودیت‌های IP را دور نمی‌زند");
        });
        abs.setTextSize(13);
        sanction.setTextSize(13);
        abr.addView(abs, lp(0, -2, 1, 0, 0, 4, 0));
        abr.addView(sanction, lp(0, -2, 1, 4, 0, 0, 0));
        ab.addView(abr);
        in.addView(ab);

        LinearLayout adsCard = card();
        LinearLayout adsHead = new LinearLayout(this);
        adsHead.setGravity(Gravity.CENTER_VERTICAL);
        IconBtn adsIcon = new IconBtn(this, IconBtn.T_SHIELD, 36);
        adsIcon.setClickable(false);
        adsHead.addView(adsIcon, lp(-2, -2, 0, 0, 0, 10, 0));
        adsHead.addView(tv("بانک فعال مسدودسازی", 13, MUTED, true), lp(0, -2, 1, 0, 0, 0, 0));
        tAdCount = tv("… دامنه", 22, Th.a1(), true);
        adsHead.addView(tAdCount);
        adsCard.addView(adsHead);
        adsCard.addView(tv("تبلیغات، ردیاب‌ها، دامنه‌های ماینر و تهدیدهای شناخته‌شده؛ شامل فهرست‌های ایرانی .ir نیز هست.", 10, MUTED, false));
        adsCard.addView(tv("این عدد تعداد دامنه‌های فیلترشده در بانک است، نه شمارندهٔ درخواست‌های شبکه‌ای مسدودشده.", 9, MUTED, false));
        in.addView(adsCard);

        LinearLayout c2 = card();
        c2.addView(tv("سرعت لحظه‌ای", 14, MUTED, false));
        tSpd = tv("", 18, TXT, true);
        LinearLayout spr = new LinearLayout(this);
        spr.setGravity(Gravity.CENTER_VERTICAL);
        tMult = tv("×؟", 15, MUTED, true);
        tMult.setPadding(dp(12), dp(4), dp(12), dp(4));
        tMult.setOnClickListener(v -> new AlertDialog.Builder(this).setTitle("ضریب مصرف: " + multInfo()[0]).setMessage((String) multInfo()[2]).setPositiveButton("باشه", null).show());
        press(tMult);
        spr.addView(tMult, lp(-2, -2, 0, 0, 0, 12, 0));
        spr.addView(tSpd, lp(0, -2, 1, 0, 0, 0, 0));
        c2.addView(spr, lp(-1, -2, 0, 0, 6, 0, 0));
        c2.setOnClickListener(v -> showTab(2));
        in.addView(c2);
        LinearLayout game = card();
        game.addView(tv("🎮 بوستینگ بازی", 16, Th.a1(), true));
        game.addView(tv("فقط بازی انتخابی از تونل عبور می‌کند؛ بقیه‌ی برنامه‌ها مستقیم می‌مانند.", 11, MUTED, false), lp(-1, -2, 0, 4, 0, 0, 8));
        game.addView(btn(Store.getB("gameMode", false) ? "مدیریت بازی فعال" : "انتخاب بازی و شروع", v -> showTab(6)));
        in.addView(game);
        in.addView(quotaCard());
        return scroll(in);
    }

    private void stopVpn() { startService(new Intent(this, AbulixVpnService.class).setAction("STOP")); }

    private void onConnectClick() {
        int st = AbulixVpnService.state;
        if (st == 2) {   // قطع: تبلیغ ۳ ثانیه‌ای؛ فقط با زدن «رد کردن» بسته می‌شود
            AdUi.show(this, AdUi.ACTION_MS, this::stopVpn);
            return;
        }
        if (st == 1) { stopVpn(); return; }
        if (smartBusy) return;
        if (Store.getS("sel", "").isEmpty()) { toast("اول یک اشتراک یا کانفیگ اضافه کن"); showTab(1); return; }
        final Runnable go = () -> smartThenConnect(() -> {
            Intent p = VpnService.prepare(this);
            if (p != null) startActivityForResult(p, 1); else startVpn();
        });
        String[] insec = insecureInfo(Store.getS("sel", ""));
        if (insec != null) confirmInsecure(insec, go); else go.run();   // اشتراک/کانفیگ ناامن: اول تأیید کاربر
    }

    /** دلیل ناامن بودن کانفیگ/اشتراک انتخابی (یا null)؛ {متن، کلید یادآوری} */
    private String[] insecureInfo(String link) {
        try {
            Cfg.Node n = Cfg.parse(link);
            if (n == null) return null;
            String subUrl = "";
            JSONArray cf = Store.getA("cfgs");
            for (int i = 0; i < cf.length(); i++) if (cf.getJSONObject(i).optString("link").equals(link)) { subUrl = cf.getJSONObject(i).optString("sub"); break; }
            String key = subUrl.isEmpty() ? "cfg:" + link : "sub:" + subUrl;
            if (Store.getB("trust:" + key, false)) return null;
            List<String> why = new ArrayList<>();
            if (subUrl.toLowerCase(Locale.ROOT).startsWith("http://")) why.add("لینک اشتراک با HTTP (بدون رمزنگاری) دریافت می‌شود");
            JSONArray subs = Store.getA("subs");
            for (int i = 0; i < subs.length(); i++) {
                JSONObject so = subs.getJSONObject(i);
                if (so.optString("url").equals(subUrl) && so.optString("m").contains("خودامضا")) why.add("گواهی سایت اشتراک خودامضا/نامعتبر است");
            }
            boolean tlsProto = n.proto.equals("vless") || n.proto.equals("vmess") || n.proto.equals("trojan");
            if (tlsProto && n.g("sec").equals("none")) why.add("اتصال به سرور بدون TLS (رمزنگاری) است");
            if (Cfg.truthy(n.g("insecure"))) why.add("بررسی گواهی TLS خاموش است (allowInsecure)");
            if (n.proto.equals("ss") && (n.method.equals("none") || n.method.equals("plain"))) why.add("Shadowsocks بدون رمزنگاری");
            if (n.proto.equals("socks")) why.add("پروکسی SOCKS رمزنگاری ندارد");
            if (why.isEmpty()) return null;
            return new String[]{"• " + android.text.TextUtils.join("\n• ", why), key};
        } catch (Exception e) { return null; }
    }

    private void confirmInsecure(final String[] info, final Runnable go) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        TextView msg = tv("این اشتراک یا کانفیگ به نظر ناامن می‌آید. لطفاً از صحت آن مطمئن شوید و اگر واقعاً می‌خواهید وصل شوید «تأیید» را بزنید.\n\n" + info[0], 13, 0xFF222222, false);
        box.addView(msg);
        final CheckBox remember = new CheckBox(this);
        remember.setText("یادم بماند؛ برای این اشتراک دیگر نپرس");
        remember.setTextColor(0xFF222222);
        box.addView(remember, lp(-1, -2, 0, 10, 0, 0, 0));
        new AlertDialog.Builder(this).setTitle("⚠ ناامن").setView(box)
                .setPositiveButton("تأیید و اتصال", (d, w) -> { if (remember.isChecked()) Store.putB("trust:" + info[1], true); go.run(); })
                .setNegativeButton("انصراف", null).show();
    }

    private void startVpn() {
        Intent i = new Intent(this, AbulixVpnService.class);
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(i); else startService(i);
    }

    /** اتصال هوشمند بدون مکث: فقط از نتیجه‌ی تازه‌ی تست قبلی استفاده می‌کند؛ هیچ اسکن سنگینی قبل از اتصال اجرا نمی‌شود. */
    private void smartThenConnect(final Runnable go) {
        if (!Store.getB("smart", false)) { go.run(); return; }
        final long age = System.currentTimeMillis() - lastTestAt;
        if (age < 0 || age > 20L * 60_000L) { go.run(); return; }

        final String selected = Store.getS("sel", "");
        final List<String> candidates = new ArrayList<>();
        try {
            JSONArray configs = Store.getA("cfgs");
            String selectedSubscription = "";
            for (int i = 0; i < configs.length(); i++) {
                JSONObject item = configs.optJSONObject(i);
                if (item != null && item.optString("link").equals(selected)) {
                    selectedSubscription = item.optString("sub");
                    break;
                }
            }
            for (int i = 0; i < configs.length(); i++) {
                JSONObject item = configs.optJSONObject(i);
                if (item == null) continue;
                if (selectedSubscription.isEmpty() || item.optString("sub").equals(selectedSubscription))
                    candidates.add(item.optString("link"));
            }
        } catch (Throwable error) { Diag.e("smart cached selection: " + error); }

        if (candidates.size() > 1) {
            String fastest = null;
            long lowestDelay = Long.MAX_VALUE;
            synchronized (tcp) {
                for (String link : candidates) {
                    Long measured = tcp.get(link); // tcp map stores HTTP response delay through the tunnel
                    if (measured != null && measured >= 0 && measured < lowestDelay) {
                        lowestDelay = measured;
                        fastest = link;
                    }
                }
            }
            if (fastest != null && !fastest.equals(selected)) Store.putS("sel", fastest);
        }
        go.run();
    }

    private void runTests() {
        if (testing) return;
        testing = true; pingMs = -3; pingT = -3; ipi = null;
        new Thread(() -> {
            try {
                Cfg.Node node = Cfg.parse(Store.getS("sel", ""));
                // Direct server TCP handshake is not defined for UDP-only transports.
                pingT = node == null ? -1 : node.udp() ? -2 : Net.tcpPing(node.host, node.port);
                // Real delay = HTTP response time measured through the live SOCKS tunnel.
                pingMs = Net.best(Net.socks(), 1100);
                ipi = Net.ipInfo();
            } catch (Throwable t) { Diag.e("home network test: " + t); }
            finally { testing = false; }
        }, "abulix-live-network-test").start();
    }

    private String nodeName() {
        Cfg.Node n = Cfg.parse(Store.getS("sel", ""));
        return n == null ? "کانفیگی انتخاب نشده" : n.name + "  •  " + n.proto.toUpperCase();
    }

    // ===================== tick =====================
    private void tick() {
        int st = AbulixVpnService.state;
        if (tAdCount != null) {
            int count = AdBlockLists.size();
            String text = String.format(Locale.US, "%,d دامنه", count);
            if (!text.contentEquals(tAdCount.getText())) tAdCount.setText(text);
        }
        if (st == 3 && lastState != 3 && !AbulixVpnService.err.isEmpty()) { Diag.e("connect failed: " + AbulixVpnService.err); Diag.showError(this, AbulixVpnService.err); }
        if (st == 2 && lastState != 2) { runTests(); if (cb != null) cb.burst(); }
        if (st != 2 && lastState == 2) { pingMs = -2; pingT = -2; ipi = null; testing = false; }
        lastState = st;

        long nowT = System.currentTimeMillis();
        if (Store.getI("updHours", 3) > 0 && nowT - lastAutoChk > 60_000L) {
            lastAutoChk = nowT;
            if (subsDue()) refreshSubs(false);
        }

        if (cb != null) {
            cb.state = st == 2 ? 2 : st == 1 ? 1 : 0; cb.invalidate();
            String[] names = {"خاموش — برای اتصال لمس کن", "در حال اتصال…", "متصل ✓", "خطا در اتصال"};
            tStatus.setText(smartBusy ? "در حال پیدا کردن سریع‌ترین کانفیگ…" : names[st]);
            tStatus.setTextColor(st == 2 ? Th.a1() : st == 3 ? 0xFFFF6B6B : TXT);
            boolean bad = st == 2 && !testing && pingMs == -1 && pingT == -1;
            tNode.setText(st == 3 && !AbulixVpnService.err.isEmpty() ? AbulixVpnService.err
                    : bad ? "به نظر می‌رسد اینترنت از این کانفیگ رد نمی‌شود؛ یک کانفیگ دیگر انتخاب کن (تب اشتراک ← ⚡)." : nodeName());
            tNode.setTextColor(st == 3 || bad ? 0xFFFF9B9B : MUTED);
            long p = pingMs, q = pingT;
            if (st == 2 && p >= 0) showMs(tPing, p);
            else { lastNum.remove(tPing); tPing.setText(st != 2 ? "—" : p == -1 ? "ناموفق" : "…"); tPing.setTextColor(Th.a1()); }
            if (st == 2 && q >= 0) showMs(tPingT, q);
            else { lastNum.remove(tPingT); tPingT.setText(st != 2 ? "—" : q == -2 ? "ندارد" : q == -1 ? "ناموفق" : "…"); tPingT.setTextColor(Th.a2()); }
            String[] ip = ipi;
            String ipt = st != 2 ? "IP خروجی: —" : ip != null ? "IP خروجی: " + ip[0] + "   " + Net.flag(ip[2]) + " " + ip[1]
                    : testing ? "IP خروجی: در حال دریافت…" : "IP خروجی: ناموفق";
            tIp.setText(ipt);
            tSpd.setText("↓ " + fmt(AbulixVpnService.dnSp) + "/s     ↑ " + fmt(AbulixVpnService.upSp) + "/s");
            if (tMult != null && nowT - lastMult > 4000) {
                lastMult = nowT;
                Object[] mi = multInfo();
                tMult.setText((String) mi[0]); tMult.setTextColor((Integer) mi[1]);
                tMult.setBackground(shape(((Integer) mi[1] & 0xFFFFFF) | 0x26000000, (Integer) mi[1], 14));
            }
        }
        if (proxyRefresh != null) { try { proxyRefresh.run(); } catch (Throwable ignored) { } }
        if (usageBox != null) {
            try {
                if (st == 2 && AppStats.available(this) && System.currentTimeMillis() - AppStats.lastRefresh > 6000) {
                    final android.content.Context ac = getApplicationContext();
                    new Thread(() -> AppStats.refresh(ac), "abulix-appstats").start();
                }
                if (AppStats.version != usageVer || lastUsageState != st) {
                    usageVer = AppStats.version; lastUsageState = st;
                    AppsUi.render(this, usageBox);
                }
            } catch (Throwable ignored) { }
        }
        if (tDn != null) {
            tDn.setText("↓ " + fmt(AbulixVpnService.dnSp) + "/s"); tUp.setText("↑ " + fmt(AbulixVpnService.upSp) + "/s");
            tSessB.setText(fmt(AbulixVpnService.sDn + AbulixVpnService.sUp));
            tSess.setText("دریافت ↓ " + fmt(AbulixVpnService.sDn) + "     ارسال ↑ " + fmt(AbulixVpnService.sUp));
            tTodayB.setText(fmt(Store.getL("dayDn", 0) + Store.getL("dayUp", 0)));
            tToday.setText("دریافت ↓ " + fmt(Store.getL("dayDn", 0)) + "     ارسال ↑ " + fmt(Store.getL("dayUp", 0)));
            tAllB.setText(fmt(Store.getL("totDn", 0) + Store.getL("totUp", 0)));
            tAll.setText("دریافت ↓ " + fmt(Store.getL("totDn", 0)) + "     ارسال ↑ " + fmt(Store.getL("totUp", 0)));
            View g = tDn.getTag() instanceof View ? (View) tDn.getTag() : null;
            if (g != null) g.invalidate();
        }
    }

    // ===================== SUBS =====================
    private List<String> extract(String body) { return Subs.extract(body).list(); }

    private void putConfigs(String subUrl, List<String> links, boolean replace) {
        synchronized (L) {
            try {
                JSONArray old = Store.getA("cfgs"), nw = new JSONArray();
                Set<String> have = new HashSet<>();
                for (int i = 0; i < old.length(); i++) {
                    JSONObject o = old.getJSONObject(i);
                    if (replace && subUrl.equals(o.optString("sub"))) continue;
                    nw.put(o); have.add(o.getString("link"));
                }
                for (String link : links) {
                    if (have.contains(link)) continue;
                    Cfg.Node n = Cfg.parse(link);
                    if (n == null) continue;
                    nw.put(new JSONObject().put("link", link).put("name", n.name).put("sub", subUrl));
                    have.add(link);
                }
                Store.putA("cfgs", nw);
                String sel = Store.getS("sel", "");
                if (nw.length() > 0 && (sel.isEmpty() || !have.contains(sel))) {
                    String keep = null;
                    Cfg.Node s = Cfg.parse(sel);
                    if (s != null) for (int i = 0; i < nw.length(); i++)
                        if (nw.getJSONObject(i).optString("name").equals(s.name)) { keep = nw.getJSONObject(i).getString("link"); break; }
                    if (keep == null && sel.isEmpty()) keep = nw.getJSONObject(0).getString("link");
                    if (keep != null) Store.putS("sel", keep);
                }
            } catch (Exception ignored) { }
        }
    }

    /**
     * ضریب واقعی: مصرفی که پنل ثبت می‌کند ÷ مصرفی که خود برنامه از همین اشتراک شمرده.
     * فقط وقتی حداقل ۳۰ مگابایت مصرف محلی جمع شده باشد (برای دقت) حساب می‌شود.
     */
    private static void trackRatio(JSONObject s) {
        try {
            if (!s.optBoolean("hasq", false)) return;
            long used = s.optLong("up") + s.optLong("dn");
            long loc = Store.getL("subLoc:" + s.optString("url"), 0);
            if (!s.has("bUsed") || used < s.optLong("bUsed") || loc < s.optLong("bLoc")) { s.put("bUsed", used).put("bLoc", loc); s.remove("ratio"); return; }
            long dUsed = used - s.optLong("bUsed"), dLoc = loc - s.optLong("bLoc");
            if (dLoc >= 30_000_000L) s.put("ratio", dUsed / (double) dLoc).put("ratioLoc", dLoc);
        } catch (Exception ignored) { }
    }

    /** {متن چیپ، رنگ، توضیح} ضریب کانفیگ فعلی */
    private Object[] multInfo() {
        Cfg.Node n = Cfg.parse(Store.getS("sel", ""));
        Double byName = Mult.fromName(n == null ? "" : n.name);
        JSONObject sub = subOfSelected();
        Double meas = null; long mloc = 0;
        if (sub != null && sub.optDouble("ratio", -1) >= 0 && sub.optLong("ratioLoc") >= 30_000_000L) { meas = sub.optDouble("ratio"); mloc = sub.optLong("ratioLoc"); }
        StringBuilder why = new StringBuilder();
        String txt; int col;
        if (byName != null) {
            txt = "×" + Mult.fmt(byName);
            col = byName <= 1.0 ? 0xFF4CFF9A : byName <= 2.0 ? 0xFFFFD54F : 0xFFFF6B6B;
            why.append("ضریب از نام کانفیگ خوانده شد: ×").append(Mult.fmt(byName)).append("\n(یعنی هر ۱ مگابایت مصرف واقعی، ").append(Mult.fmt(byName)).append(" مگابایت از حجم اشتراک کم می‌شود.)");
            if (meas != null) why.append("\n\nاندازه‌گیری واقعی (").append(fmt(mloc)).append(" مصرف): ×").append(Mult.fmt(meas));
        } else if (meas != null) {
            txt = "≈×" + Mult.fmt(meas);
            col = meas <= 1.15 ? 0xFF4CFF9A : meas <= 2.0 ? 0xFFFFD54F : 0xFFFF6B6B;
            why.append("در نام کانفیگ ضریبی نوشته نشده؛ ضریب اندازه‌گیری شد:\nمصرف ثبت‌شده‌ی پنل ÷ مصرف واقعی تو (").append(fmt(mloc)).append(") = ×").append(Mult.fmt(meas));
            why.append("\n\n⚠ اگر چند دستگاه با همین اشتراک وصل‌اند، عدد بزرگ‌تر از واقعیت نشان داده می‌شود. پنل‌ها چند دقیقه دیر بروز می‌شوند.");
        } else {
            txt = "×؟"; col = MUTED;
            why.append("ضریبی در نام این کانفیگ نیست و هنوز اندازه‌گیری نشده؛ برای همین عدد نمی‌دهم (حدس نمی‌زنم).\n\nاندازه‌گیری خودکار: بعد از حدود ۳۰ مگابایت مصرف با این اشتراک، یک بار «بروزرسانی اشتراک» را بزن تا ضریب واقعی محاسبه شود.");
            if (sub == null) why.append("\n\n(این کانفیگ از اشتراک نیست؛ پنلی برای مقایسه ندارد.)");
            else if (!sub.optBoolean("hasq", false)) why.append("\n\n(پنل این اشتراک حجم مصرفی را اعلام نمی‌کند؛ اندازه‌گیری ممکن نیست.)");
        }
        return new Object[]{txt, col, why.toString()};
    }

    /** هدر Subscription-Userinfo: upload=..; download=..; total=..; expire=.. */
    private static void applyInfo(JSONObject s, String info) {
        if (info == null || info.isEmpty()) return;
        try {
            long up = 0, dn = 0, tot = 0, exp = 0;
            for (String part : info.split(";")) {
                String[] kv = part.trim().split("=");
                if (kv.length < 2) continue;
                long v;
                try { v = (long) Double.parseDouble(kv[1].trim()); } catch (Exception e) { continue; }
                switch (kv[0].trim().toLowerCase(Locale.ROOT)) {
                    case "upload": up = v; break;
                    case "download": dn = v; break;
                    case "total": tot = v; break;
                    case "expire": exp = v; break;
                    default: break;
                }
            }
            s.put("up", up).put("dn", dn).put("tot", tot).put("exp", exp).put("hasq", true);
        } catch (Exception ignored) { }
    }

    /** آیا اشتراکی هست که طبق بازه‌ی انتخابی (تنظیمات) وقت بروزرسانی‌اش رسیده؟ */
    private boolean subsDue() {
        JSONArray subs = Store.getA("subs");
        long iv = Math.max(1, Store.getI("updHours", 3)) * 3600_000L, now = System.currentTimeMillis();
        for (int i = 0; i < subs.length(); i++) {
            JSONObject o = subs.optJSONObject(i);
            if (o != null && (o.optInt("n") == 0 || now - o.optLong("time") >= iv)) return true;
        }
        return false;
    }

    void refreshSubs(final boolean loud) {
        new Thread(() -> {
            int ok = 0, fail = 0; String method = "", lastErr = "";
            JSONArray subs = Store.getA("subs");
            long nowT = System.currentTimeMillis();
            for (int i = 0; i < subs.length(); i++) {
                JSONObject s = subs.optJSONObject(i);
                if (s == null) continue;
                // بروزرسانی خودکار حداکثر هر ۳ ساعت (صرفه‌جویی در مصرف)
                if (!loud && s.optInt("n") > 0 && nowT - s.optLong("time") < Math.max(1, Store.getI("updHours", 3)) * 3600_000L) continue;
                try {
                    String url = s.getString("url");
                    if (Mahsa.is(url)) {   // MahsaNG: ۴ فایل یکی می‌شود
                        String[] mm = {""};
                        Subs.Out mo = Mahsa.fetch(url.substring(6), mm);
                        List<String> ml = mo.list();
                        putConfigs(url, ml, true);
                        s.put("time", System.currentTimeMillis()).put("n", ml.size()).put("m", mm[0]).put("e", "").put("skip", mo.skippedText());
                        method = mm[0]; ok++;
                        continue;
                    }
                    Net.Res r = Net.fetchSub(url, Net.UAS, false);
                    Subs.Out out = Subs.extract(r.body);
                    // بعضی پنل‌ها با User-Agent دیگر (سینگ‌باکس/Clash) کانفیگ‌های بیشتری یا فرمت متفاوتی می‌دهند
                    String[] more = out.links.isEmpty() ? new String[]{Net.UA_SING, Net.UA_CLASH, Net.UA_HIDDIFY} : new String[]{Net.UA_SING};
                    for (String ua : more) {
                        try {
                            Net.Res r2 = Net.fetchSub(url, new String[]{ua}, true);
                            Subs.extractInto(r2.body, out);
                            if (r.info.isEmpty()) r.info = r2.info;
                        } catch (Exception ignored) { }
                    }
                    List<String> links = out.list();
                    if (links.isEmpty()) {
                        String sn = r.body.trim().replaceAll("\\s+", " ");
                        String sk = out.skippedText();
                        throw new Exception("کانفیگ قابل‌استفاده‌ای پیدا نشد" + (sk.isEmpty() ? "" : " (پشتیبانی‌نشده: " + sk + ")") + (sn.length() > 0 ? " — " + (sn.length() > 40 ? sn.substring(0, 40) : sn) : ""));
                    }
                    putConfigs(url, links, true);
                    s.put("time", System.currentTimeMillis()).put("n", links.size()).put("m", r.method).put("e", "").put("skip", out.skippedText());
                    applyInfo(s, r.info);
                    trackRatio(s);
                    method = r.method; ok++;
                } catch (Exception e) {
                    fail++;
                    lastErr = e.getMessage() == null ? "خطا" : e.getMessage();
                    try { s.put("e", lastErr); } catch (Exception ignored) { }
                }
            }
            synchronized (L) {
                JSONArray cur = Store.getA("subs");
                try {
                    for (int i = 0; i < cur.length(); i++) for (int j = 0; j < subs.length(); j++)
                        if (cur.getJSONObject(i).optString("url").equals(subs.getJSONObject(j).optString("url")))
                            cur.put(i, subs.getJSONObject(j));
                } catch (Exception ignored) { }
                Store.putA("subs", cur);
            }
            final String msg = (ok > 0 ? "اشتراک بروزرسانی شد (" + method + ")" : "") + (fail > 0 ? (ok > 0 ? " — " : "") + fail + " اشتراک ناموفق: " + lastErr : "");
            final boolean show = loud || fail > 0 || ok > 0;
            runOnUiThread(() -> { if (show && !msg.isEmpty()) toast(msg); if (tab == 1 || tab == 0) showTab(tab); });
        }).start();
    }

    private void addSub(String name, String url) {
        if (!url.toLowerCase(Locale.ROOT).startsWith("http")) { toast("لینک اشتراک باید با http یا https شروع شود"); return; }
        synchronized (L) {
            JSONArray a = Store.getA("subs");
            for (int i = 0; i < a.length(); i++) if (a.optJSONObject(i).optString("url").equals(url)) { toast("این اشتراک قبلاً اضافه شده"); return; }
            try {
                String nm = name;
                if (nm == null || nm.isEmpty()) {   // اسم خودکار: «اشتراک ۱»، «اشتراک ۲» …
                    int k = a.length() + 1;
                    while (true) {
                        String cand = "اشتراک " + k; boolean dup = false;
                        for (int i = 0; i < a.length(); i++) if (cand.equals(a.optJSONObject(i).optString("name"))) dup = true;
                        if (!dup) { nm = cand; break; }
                        k++;
                    }
                }
                a.put(new JSONObject().put("name", nm).put("url", url).put("time", 0).put("n", 0));
            } catch (Exception e) { toast("لینک نامعتبر"); return; }
            Store.putA("subs", a);
        }
        Diag.i("sub added: " + url);
        toast("…");
        refreshSubs(true);
        showTab(1);
    }

    /** MahsaNG: اشتراک داخلی «mahsa:mci» یا «mahsa:mtn» */
    void addMahsa(String id) {
        String url = "mahsa:" + id;
        synchronized (L) {
            JSONArray a = Store.getA("subs");
            for (int i = 0; i < a.length(); i++) if (a.optJSONObject(i).optString("url").equals(url)) { toast("قبلاً اضافه شده"); return; }
            try { a.put(new JSONObject().put("name", Mahsa.title(id)).put("url", url).put("time", 0).put("n", 0)); } catch (Exception e) { return; }
            Store.putA("subs", a);
        }
        Diag.i("mahsa added: " + id);
        toast("…");
        refreshSubs(true);
        showTab(1);
    }

    /** متن واردشده (کلیپ‌بورد، QR، دستی): لینک اشتراک → اشتراک جدید؛ کانفیگ‌ها → بخش «دستی» */
    void handleText(String text, String name) {
        String t = text == null ? "" : text.trim();
        if (t.isEmpty()) { toast("خالی است"); return; }
        String first = t.split("\\s")[0];
        String lo = first.toLowerCase(Locale.ROOT);
        if (lo.startsWith("http://") || lo.startsWith("https://")) { addSub(name, first); return; }
        List<String> l = extract(t);
        if (l.isEmpty()) { toast("کانفیگ معتبری پیدا نشد"); Diag.w("handleText: nothing found"); return; }
        putConfigs("", l, false);
        toast("✓ " + l.size());
        showTab(1);
    }

    private void deleteSub(String url) {
        synchronized (L) {
            try {
                JSONArray a = Store.getA("subs"), na = new JSONArray();
                for (int i = 0; i < a.length(); i++) if (!a.getJSONObject(i).optString("url").equals(url)) na.put(a.getJSONObject(i));
                Store.putA("subs", na);
                JSONArray c = Store.getA("cfgs"), nc = new JSONArray();
                for (int i = 0; i < c.length(); i++) if (!c.getJSONObject(i).optString("sub").equals(url)) nc.put(c.getJSONObject(i));
                Store.putA("cfgs", nc);
                boolean has = false;
                for (int i = 0; i < nc.length(); i++) if (nc.getJSONObject(i).optString("link").equals(Store.getS("sel", ""))) has = true;
                if (!has) Store.putS("sel", nc.length() > 0 ? nc.getJSONObject(0).getString("link") : "");
            } catch (Exception ignored) { }
        }
        showTab(1);
    }

    void deleteConfig(String link) {
        synchronized (L) {
            try {
                JSONArray c = Store.getA("cfgs"), nc = new JSONArray();
                for (int i = 0; i < c.length(); i++) if (!c.getJSONObject(i).optString("link").equals(link)) nc.put(c.getJSONObject(i));
                Store.putA("cfgs", nc);
                if (Store.getS("sel", "").equals(link)) Store.putS("sel", nc.length() > 0 ? nc.getJSONObject(0).getString("link") : "");
            } catch (Exception ignored) { }
        }
        showTab(1);
    }

    void importClipboard() {
        ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        ClipData cd = cm.getPrimaryClip();
        String t = cd != null && cd.getItemCount() > 0 ? cd.getItemAt(0).coerceToText(this).toString().trim() : "";
        if (t.isEmpty()) { toast("کلیپ‌بورد خالی است"); return; }
        handleText(t, "");
    }

    /** تست همه‌ی کانفیگ‌ها؛ نتیجه همین‌جا داخل تب اشتراک (نوار پیشرفت) نشان داده می‌شود */
    void testAll() { showTab(1); SubsPage.test(this, SubsPage.allLinks()); }

    void selectFastest() {
        JSONArray c = Store.getA("cfgs");
        String best = null, bn = ""; long bm = Long.MAX_VALUE;
        synchronized (tcp) {
            for (int i = 0; i < c.length(); i++) {
                String l = c.optJSONObject(i).optString("link");
                Long v = tcp.get(l);
                if (v != null && v > 0 && v < bm) { bm = v; best = l; bn = c.optJSONObject(i).optString("name"); }
            }
        }
        if (best == null) { toast("اول «تست پینگ واقعی» را بزن"); return; }
        Store.putS("sel", best);
        toast("سریع‌ترین انتخاب شد: " + bn + " (" + bm + "ms)");
        showTab(1);
    }

    void copyText(String t) {
        ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("abulix", t));
        toast("کپی شد");
    }

    void shareText(String t) {
        Intent i = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, t);
        startActivity(Intent.createChooser(i, "اشتراک‌گذاری"));
    }

    private void configMenu(final String link, final String name) {
        final String[] items = {"انتخاب این کانفیگ", "تست پینگ واقعی", "کپی لینک", "اشتراک‌گذاری", "حذف"};
        new AlertDialog.Builder(this).setTitle(name).setItems(items, (d, which) -> {
            switch (which) {
                case 0: Store.putS("sel", link); toast("انتخاب شد"); showTab(1); break;
                case 1:
                    toast("در حال تست…");
                    new Thread(() -> {
                        Cfg.Node nd = Cfg.parse(link);
                        final long pgv = nd == null ? -1 : nd.udp() ? -2 : Net.tcpPing(nd.host, nd.port);
                        final long ms = Tester.real(MainActivity.this, link, 10820);
                        synchronized (tcp) { tcp.put(link, ms); pg.put(link, pgv); }
                        runOnUiThread(() -> { TextView t = tcpViews.get(link); if (t != null) styled(t, pgv, ms); toast(ms < 0 ? "ناموفق" : "ریل دیلی " + ms + " ms"); });
                    }).start();
                    break;
                case 2: copyText(link); break;
                case 3: shareText(link); break;
                default: deleteConfig(link);
            }
        }).show();
    }

    void confirmDeleteSub(final String url, String name) {
        new AlertDialog.Builder(this).setTitle("حذف اشتراک").setMessage("«" + name + "» و همه‌ی کانفیگ‌هایش حذف شود؟")
                .setPositiveButton("حذف", (d, w) -> deleteSub(url)).setNegativeButton("انصراف", null).show();
    }

    private View subsPage() { return SubsPage.build(this); }

    EditText edit(String hint) {
        EditText e = new EditText(this);
        e.setHint(hint); e.setHintTextColor(0x669AA6C8); e.setTextColor(TXT); e.setTextSize(14);
        e.setSingleLine(true); e.setPadding(dp(12), dp(10), dp(12), dp(10));
        e.setBackground(shape(0x22000000, 0x33FFFFFF, 12));
        if (tf != null) e.setTypeface(tf);
        return e;
    }

    // ===================== حجم اشتراک =====================
    private JSONObject subOfSelected() {
        try {
            String sel = Store.getS("sel", "");
            JSONArray cf = Store.getA("cfgs");
            String url = null;
            for (int i = 0; i < cf.length(); i++) if (cf.getJSONObject(i).optString("link").equals(sel)) { url = cf.getJSONObject(i).optString("sub"); break; }
            if (url == null || url.isEmpty()) return null;
            JSONArray subs = Store.getA("subs");
            for (int i = 0; i < subs.length(); i++) if (subs.getJSONObject(i).optString("url").equals(url)) return subs.getJSONObject(i);
        } catch (Exception ignored) { }
        return null;
    }

    /** نوار و متن حجم باقی‌مانده و روزهای مانده؛ null اگر پنل اطلاعاتی نداده باشد */
    View quotaView(JSONObject s) {
        if (s == null || !s.optBoolean("hasq", false)) return null;
        long tot = s.optLong("tot"), used = s.optLong("up") + s.optLong("dn"), exp = s.optLong("exp");
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.VERTICAL);
        if (tot > 0) {
            QuotaBar bar = new QuotaBar(this);
            bar.set(used / (float) tot);
            b.addView(bar, lp(-1, -2, 0, 0, 2, 0, 6));
            long left = Math.max(0, tot - used);
            int pct = (int) Math.round(left * 100.0 / tot);
            b.addView(tv("باقی‌مانده: " + fmt(left) + "  از  " + fmt(tot) + "   (" + pct + "%)", 13, left * 10 < tot ? 0xFFFF9B9B : TXT, true));
            b.addView(tv("مصرف‌شده: " + fmt(used) + "   (↓ " + fmt(s.optLong("dn")) + "  ↑ " + fmt(s.optLong("up")) + ")", 11, MUTED, false));
        } else {
            b.addView(tv("حجم: نامحدود   •   مصرف‌شده: " + fmt(used), 13, TXT, true));
        }
        if (exp > 0) {
            long days = (long) Math.floor((exp * 1000.0 - System.currentTimeMillis()) / 86400000.0);
            String dt = new SimpleDateFormat("yyyy/MM/dd", Locale.US).format(new Date(exp * 1000));
            b.addView(tv(days < 0 ? "⏳ منقضی شده (" + dt + ")" : "⏳ " + days + " روز تا پایان   (" + dt + ")", 12, days < 3 ? 0xFFFF9B9B : MUTED, false));
        } else b.addView(tv("⏳ بدون تاریخ انقضا", 12, MUTED, false));
        return b;
    }

    private View quotaCard() {
        LinearLayout c = card();
        LinearLayout qh = new LinearLayout(this); qh.setGravity(Gravity.CENTER_VERTICAL);
        qh.addView(tv("حجم اشتراک", 14, MUTED, false), lp(0, -2, 1, 0, 0, 0, 0));
        final IconBtn ref = new IconBtn(this, 0);
        ref.setOnClickListener(v -> { ref.spin(); toast("در حال بروزرسانی اشتراک‌ها…"); refreshSubs(true); });
        qh.addView(ref, lp(-2, -2, 0, 0, 0, 8, 0));
        IconBtn spd = new IconBtn(this, 1);
        spd.setOnClickListener(v -> testAll());
        qh.addView(spd);
        c.addView(qh);
        JSONObject sub = subOfSelected();
        View q = quotaView(sub);
        if (q != null) c.addView(q, lp(-1, -2, 0, 0, 6, 0, 0));
        else c.addView(tv(sub == null ? "کانفیگ انتخابی از اشتراک نیست (یا اشتراکی اضافه نشده)." : "این اشتراک اطلاعات حجم نمی‌دهد (پنل آن را ارسال نکرده).", 12, MUTED, false), lp(-1, -2, 0, 4, 0, 0, 0));
        c.setOnClickListener(v -> showTab(1));
        return c;
    }

    // ===================== STATS =====================
    private View usageTile(String title, TextView big, TextView det) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(dp(14), dp(10), dp(14), dp(10));
        r.setBackground(shape(0x14FFFFFF, 0x1FFFFFFF, 14));
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.addView(tv(title, 13, TXT, true));
        l.addView(det);
        r.addView(l, lp(0, -2, 1, 0, 0, 8, 0));
        r.addView(big);
        return r;
    }

    private View statsPage() {
        LinearLayout in = new LinearLayout(this);
        LinearLayout c = card();
        c.addView(tv("سرعت لحظه‌ای", 14, MUTED, false));
        LinearLayout lg = new LinearLayout(this);
        tDn = tv("", 22, Th.a1(), true); tUp = tv("", 22, Th.a2(), true);
        lg.addView(tDn, lp(0, -2, 1, 0, 0, 0, 0)); lg.addView(tUp, lp(0, -2, 1, 0, 0, 0, 0));
        c.addView(lg, lp(-1, -2, 0, 0, 6, 0, 0));
        GraphView g = new GraphView(this);
        c.addView(g, lp(-1, 160, 0, 0, 8, 0, 0));
        tDn.setTag(g);
        c.addView(tv("نمودار ۶۰ ثانیه‌ی اخیر", 11, MUTED, false), lp(-1, -2, 0, 4, 0, 0, 0));
        in.addView(c);

        LinearLayout t = card();
        t.addView(tv("مصرف اینترنت شما", 15, Th.a1(), true));
        t.addView(tv("فقط ترافیکی که از این فیلترشکن رد شده.\nدریافت ↓ = هرچه از اینترنت گرفتی (ویدیو، عکس، دانلود)\nارسال ↑ = هرچه فرستادی (پیام، آپلود)", 11, MUTED, false), lp(-1, -2, 0, 2, 0, 0, 8));
        tSessB = tv("", 20, Th.a1(), true); tSess = tv("", 11, MUTED, false);
        tTodayB = tv("", 20, Th.a1(), true); tToday = tv("", 11, MUTED, false);
        tAllB = tv("", 20, Th.a1(), true); tAll = tv("", 11, MUTED, false);
        t.addView(usageTile("همین اتصال", tSessB, tSess), lp(-1, -2, 0, 0, 0, 0, 8));
        t.addView(usageTile("امروز", tTodayB, tToday), lp(-1, -2, 0, 0, 0, 0, 8));
        t.addView(usageTile("از اول تا حالا", tAllB, tAll), lp(-1, -2, 0, 0, 0, 0, 8));
        t.addView(ghost("صفر کردن آمار", v -> { Store.putL("totUp", 0); Store.putL("totDn", 0); Store.putL("dayUp", 0); Store.putL("dayDn", 0); tick(); }));
        in.addView(t);

        LinearLayout uc = card();
        LinearLayout uh = new LinearLayout(this); uh.setGravity(Gravity.CENTER_VERTICAL);
        uh.addView(tv("کدام برنامه‌ها از VPN استفاده می‌کنند", 14, Th.a1(), true), lp(0, -2, 1, 0, 0, 0, 0));
        uh.addView(ghost("❓ راهنما", v -> new AlertDialog.Builder(this).setTitle("راهنمای مسدود و اتصال مستقیم").setMessage(AppsUi.HELP).setPositiveButton("باشه", null).show()));
        uc.addView(uh, lp(-1, -2, 0, 0, 0, 0, 8));
        usageBox = new LinearLayout(this);
        usageBox.setOrientation(LinearLayout.VERTICAL);
        uc.addView(usageBox);
        in.addView(uc);
        usageVer = -1;
        return scroll(in);
    }

    // ===================== APPS =====================
    static final class AppInfo { String label, pkg; Drawable icon; ApplicationInfo ai; boolean system; }
    private final List<AppInfo> allApps = new ArrayList<>(), shown = new ArrayList<>();
    private final Set<String> selApps = new HashSet<>();
    private BaseAdapter adapter;

    private View appsPage() {
        selApps.clear();
        for (String s : Store.getS("apps", "").split("\n")) if (!s.isEmpty()) selApps.add(s);
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.VERTICAL);
        v.setPadding(dp(14), dp(6), dp(14), dp(6));
        LinearLayout c = card();
        perAppSw = sw("فقط برنامه‌های انتخابی تونل شوند", "", "perApp", false, () -> { updateAppsInfo(); scheduleReload(); });
        c.addView(perAppSw);
        c.addView(sw("نمایش برنامه‌های سیستمی اندروید", "", "showSystemApps", false, () -> filterApps("")));
        appsInfo = tv("", 12, MUTED, false);
        c.addView(appsInfo);
        v.addView(c);
        updateAppsInfo();
        final EditText se = edit("جستجوی برنامه…");
        v.addView(se, lp(-1, -2, 0, 0, 0, 0, 8));
        final ListView lv = new ListView(this);
        lv.setDivider(null); lv.setVerticalScrollBarEnabled(false);
        adapter = new BaseAdapter() {
            @Override public int getCount() { return shown.size(); }
            @Override public Object getItem(int i) { return shown.get(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i, View cv, ViewGroup p) {
                LinearLayout row; ImageView iv; TextView t; CheckBox ck;
                if (cv == null) {
                    row = new LinearLayout(MainActivity.this); row.setGravity(Gravity.CENTER_VERTICAL);
                    row.setPadding(dp(8), dp(7), dp(8), dp(7));
                    iv = new ImageView(MainActivity.this);
                    LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(dp(40), dp(40));
                    ip.setMarginEnd(dp(12));
                    row.addView(iv, ip);
                    t = tv("", 14, TXT, false); row.addView(t, lp(0, -2, 1, 0, 0, 0, 0));
                    ck = new CheckBox(MainActivity.this); ck.setClickable(false); ck.setFocusable(false);
                    ck.setButtonTintList(ColorStateList.valueOf(Th.a1()));
                    row.addView(ck);
                    row.setTag(new Object[]{iv, t, ck});
                } else row = (LinearLayout) cv;
                Object[] hv = (Object[]) row.getTag();
                iv = (ImageView) hv[0]; t = (TextView) hv[1]; ck = (CheckBox) hv[2];
                final AppInfo a = shown.get(i);
                if (a.icon == null) { try { a.icon = getPackageManager().getApplicationIcon(a.ai); } catch (Exception ignored) { a.icon = getPackageManager().getDefaultActivityIcon(); } }
                iv.setImageDrawable(a.icon);
                t.setText(a.label);
                ck.setChecked(selApps.contains(a.pkg));
                final CheckBox fck = ck;
                row.setOnClickListener(x -> {
                    if (selApps.contains(a.pkg)) selApps.remove(a.pkg); else selApps.add(a.pkg);
                    fck.setChecked(selApps.contains(a.pkg));
                    Store.putS("apps", android.text.TextUtils.join("\n", selApps));
                    boolean want = !selApps.isEmpty();
                    if (perAppSw != null && perAppSw.isChecked() != want) perAppSw.setChecked(want);   // با انتخاب اولین برنامه خودکار روشن می‌شود
                    else { updateAppsInfo(); scheduleReload(); }
                });
                return row;
            }
        };
        lv.setAdapter(adapter);
        v.addView(lv, new LinearLayout.LayoutParams(-1, 0, 1f));
        se.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable e) { filterApps(e.toString()); }
        });
        if (allApps.isEmpty()) {
            new Thread(() -> {
                PackageManager pm = getPackageManager();
                Map<String, AppInfo> m = new HashMap<>();
                try {
                    for (ApplicationInfo ai : pm.getInstalledApplications(0)) {
                        String pk = ai.packageName;
                        if (pk.equals(getPackageName()) || m.containsKey(pk)) continue;
                        AppInfo a = new AppInfo(); a.pkg = pk; a.ai = ai;
                        a.label = String.valueOf(pm.getApplicationLabel(ai));
                        a.system = (ai.flags & (ApplicationInfo.FLAG_SYSTEM | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0;
                        m.put(pk, a);
                    }
                } catch (Throwable e) { Diag.e("installed apps scan: " + e); }
                final List<AppInfo> l = new ArrayList<>(m.values());
                Collections.sort(l, (x, y) -> x.label.compareToIgnoreCase(y.label));
                runOnUiThread(() -> { allApps.clear(); allApps.addAll(l); filterApps(se.getText().toString()); });
            }).start();
        } else filterApps("");
        return v;
    }

    private final Runnable reloadR = () -> AbulixVpnService.reload(this);
    private void scheduleReload() { h.removeCallbacks(reloadR); h.postDelayed(reloadR, 900); }

    private void updateAppsInfo() {
        if (appsInfo == null) return;
        boolean on = Store.getB("perApp", false);
        int n = selApps.size();
        if (!on) appsInfo.setText("حالت فعلی: همه‌ی برنامه‌ها از فیلترشکن رد می‌شوند (به‌جز «مستقیم»ها). یک برنامه را تیک بزن تا فقط همان تونل شود.");
        else if (n == 0) appsInfo.setText("⚠️ هیچ برنامه‌ای انتخاب نشده؛ الان هیچ برنامه‌ای از فیلترشکن رد نمی‌شود.");
        else appsInfo.setText("✓ فقط " + n + " برنامه‌ی انتخابی تونل می‌شوند؛ هر برنامه‌ی دیگری مستقیم و بدون فیلترشکن می‌ماند. تغییر، فوراً اعمال می‌شود.");
        appsInfo.setTextColor(on && n == 0 ? 0xFFFFD54F : on ? Th.a1() : MUTED);
    }

    private void filterApps(String q) {
        q = q.trim().toLowerCase();
        shown.clear();
        boolean showSystem = Store.getB("showSystemApps", false);
        for (AppInfo a : allApps) if ((showSystem || !a.system) && (q.isEmpty() || a.label.toLowerCase(Locale.ROOT).contains(q) || a.pkg.toLowerCase(Locale.ROOT).contains(q))) shown.add(a);
        Collections.sort(shown, (x, y) -> {
            boolean sx = selApps.contains(x.pkg), sy = selApps.contains(y.pkg);
            if (sx != sy) return sx ? -1 : 1;
            return x.label.compareToIgnoreCase(y.label);
        });
        if (adapter != null) adapter.notifyDataSetChanged();
    }

    // ===================== PROXY =====================
    private View proxyPage() {
        LinearLayout in = new LinearLayout(this);
        proxyRefresh = ProxyUi.build(this, in);
        return scroll(in);
    }

    // ===================== DNS / GAME / PROXY HELPERS =====================
    private String dnsStatusText() {
        String ip = DnsManager.primary();
        if (Store.getB("dnsAuto", true)) {
            int ms = Store.getI("dnsAutoMs", -1);
            return "حالت: خودکار  •  DNS فعلی: " + ip + (ms > 0 ? "  •  " + ms + " ms" : "  •  پس از اتصال سنجیده می‌شود");
        }
        return "حالت: دستی  •  DNS انتخابی: " + ip;
    }

    private void restartVpnForSettings(String what) {
        if (AbulixVpnService.state == 2) {
            toast("اعمال " + what + "؛ اتصال دوباره ساخته می‌شود…");
            stopVpn();
            h.postDelayed(() -> { if (!isFinishing()) startVpn(); }, 2100);
        } else toast("تنظیم ذخیره شد؛ در اتصال بعدی اعمال می‌شود");
    }

    private void showDnsCatalog() {
        String[] rows = new String[DnsManager.SERVERS.length];
        for (int i = 0; i < rows.length; i++) rows[i] = DnsManager.SERVERS[i].toString();
        new AlertDialog.Builder(this).setTitle("انتخاب DNS دستی (فهرست سرورهای بررسی‌شده)")
                .setItems(rows, (d, which) -> {
                    DnsManager.Server s = DnsManager.SERVERS[which];
                    Store.putB("malwareDns", false);
                    Store.putB("dnsAuto", false); Store.putS("dns", s.ip);
                    toast("DNS انتخاب شد: " + s.ip);
                    restartVpnForSettings("DNS");
                    if (tab == 5) showTab(5);
                }).setNegativeButton("بستن", null).show();
    }

    private void addCustomDns() {
        EditText ip = edit("IPv4 مانند 1.1.1.1");
        ip.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        new AlertDialog.Builder(this).setTitle("DNS اختصاصی") .setMessage("آدرس IPv4 سرور DNS را وارد کن")
                .setView(ip).setPositiveButton("ذخیره", (d, w) -> {
                    String value = ip.getText().toString().trim();
                    if (!DnsManager.isValidIpv4(value)) { toast("آدرس IPv4 معتبر نیست"); return; }
                    Store.putB("malwareDns", false);
                    Store.putB("dnsAuto", false); Store.putS("dns", value);
                    toast("DNS سفارشی ذخیره شد: " + value);
                    restartVpnForSettings("DNS");
                    if (tab == 5) showTab(5);
                }).setNegativeButton("لغو", null).show();
    }

    private void startGameMode(String pkg, String label) {
        if (!Store.getB("gameBackupSaved", false)) {
            Store.putS("gameBackupApps", Store.getS("apps", ""));
            Store.putB("gameBackupPer", Store.getB("perApp", false));
            Store.putS("gameBackupDirect", Store.getS("directApps", ""));
            Store.putB("gameBackupSaved", true);
        }
        Store.putS("gamePkg", pkg); Store.putS("gameLabel", label);
        Store.putS("apps", pkg); Store.putB("perApp", true); Store.putB("gameMode", true);
        Set<String> direct = AppStats.directSet(); direct.remove(pkg); AppStats.saveDirect(direct);
        AppStats.blocked.remove(pkg);
        AbulixVpnService.reload(this);
        toast("حالت بازی فعال شد؛ فقط " + label + " از VPN عبور می‌کند");
        showTab(6);
    }

    private void stopGameMode() {
        if (Store.getB("gameBackupSaved", false)) {
            Store.putS("apps", Store.getS("gameBackupApps", ""));
            Store.putB("perApp", Store.getB("gameBackupPer", false));
            Store.putS("directApps", Store.getS("gameBackupDirect", ""));
        }
        Store.putB("gameMode", false); Store.putB("gameBackupSaved", false);
        AppStats.blocked.remove(Store.getS("gamePkg", ""));
        AbulixVpnService.reload(this);
        toast("حالت بازی خاموش شد؛ تنظیمات قبلی برنامه‌ها برگشت");
        showTab(6);
    }

    private View gamePage() {
        LinearLayout in = new LinearLayout(this); in.setOrientation(LinearLayout.VERTICAL);
        LinearLayout header = card();
        boolean active = Store.getB("gameMode", false);
        String selected = Store.getS("gameLabel", "بازی انتخاب نشده");
        header.addView(tv("🎮 بوستینگ بازی", 19, Th.a1(), true));
        header.addView(tv(active ? "فعال: " + selected : "یک بازی انتخاب کن تا فقط همان برنامه داخل تونل باشد", 12, active ? Th.a1() : MUTED, false), lp(-1, -2, 0, 5, 0, 0, 8));
        if (active) header.addView(btn("خاموش کردن بوستینگ و بازگرداندن تنظیمات قبلی", v -> stopGameMode()));
        header.addView(tv("این حالت از قابلیت Per-App VPN اندروید استفاده می‌کند. پینگ، مسیر و کیفیت همچنان به سرور، اپراتور و شبکه وابسته‌اند.", 11, MUTED, false), lp(-1, -2, 0, 8, 0, 0, 0));
        in.addView(header);
        EditText search = edit("جستجوی بازی یا نام برنامه…");
        in.addView(search, lp(-1, -2, 0, 0, 0, 0, 8));
        ListView list = new ListView(this); list.setDivider(null); list.setVerticalScrollBarEnabled(false);
        final List<AppInfo> games = new ArrayList<>(), display = new ArrayList<>();
        BaseAdapter gameAdapter = new BaseAdapter() {
            @Override public int getCount() { return display.size(); }
            @Override public Object getItem(int position) { return display.get(position); }
            @Override public long getItemId(int position) { return position; }
            @Override public View getView(int position, View cv, ViewGroup parent) {
                LinearLayout row; ImageView icon; TextView title, pkgView;
                if (cv == null) {
                    row = new LinearLayout(MainActivity.this); row.setGravity(Gravity.CENTER_VERTICAL); row.setPadding(dp(8), dp(7), dp(8), dp(7));
                    icon = new ImageView(MainActivity.this); row.addView(icon, lp(dp(42), dp(42), 0, 0, 0, 10, 0));
                    LinearLayout texts = new LinearLayout(MainActivity.this); texts.setOrientation(LinearLayout.VERTICAL);
                    title = tv("", 14, TXT, true); pkgView = tv("", 10, MUTED, false);
                    texts.addView(title); texts.addView(pkgView); row.addView(texts, lp(0, -2, 1, 0, 0, 4, 0));
                    row.addView(tv("انتخاب  ›", 11, Th.a1(), true)); row.setTag(new Object[]{icon, title, pkgView});
                } else row = (LinearLayout) cv;
                Object[] views = (Object[]) row.getTag(); icon = (ImageView) views[0]; title = (TextView) views[1]; pkgView = (TextView) views[2];
                AppInfo a = display.get(position);
                try { icon.setImageDrawable(getPackageManager().getApplicationIcon(a.ai)); } catch (Throwable ignored) { icon.setImageResource(android.R.drawable.sym_def_app_icon); }
                title.setText(a.label); pkgView.setText(a.pkg);
                row.setOnClickListener(v -> new AlertDialog.Builder(MainActivity.this).setTitle("فعال‌سازی تونل بازی")
                        .setMessage("فقط ترافیک «" + a.label + "» از VPN عبور کند؟ سایر برنامه‌ها از تونل خارج می‌شوند.")
                        .setPositiveButton("فعال کن", (d, w) -> startGameMode(a.pkg, a.label)).setNegativeButton("لغو", null).show());
                return row;
            }
        };
        list.setAdapter(gameAdapter); in.addView(list, new LinearLayout.LayoutParams(-1, 0, 1f));
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int st, int count, int after) { }
            public void onTextChanged(CharSequence s, int st, int before, int count) { }
            public void afterTextChanged(Editable e) {
                String q = e.toString().trim().toLowerCase(Locale.ROOT); display.clear();
                for (AppInfo a : games) if (q.isEmpty() || a.label.toLowerCase(Locale.ROOT).contains(q) || a.pkg.toLowerCase(Locale.ROOT).contains(q)) display.add(a);
                gameAdapter.notifyDataSetChanged();
            }
        });
        new Thread(() -> {
            List<AppInfo> found = new ArrayList<>();
            try {
                PackageManager pm = getPackageManager();
                for (ApplicationInfo ai : pm.getInstalledApplications(0)) {
                    if (ai.packageName.equals(getPackageName())) continue;
                    boolean sys = (ai.flags & (ApplicationInfo.FLAG_SYSTEM | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0;
                    if (sys) continue;
                    AppInfo a = new AppInfo(); a.ai = ai; a.pkg = ai.packageName; a.label = String.valueOf(pm.getApplicationLabel(ai));
                    found.add(a);
                }
                Collections.sort(found, (a, b) -> {
                    boolean ag = (a.ai.category == ApplicationInfo.CATEGORY_GAME), bg = (b.ai.category == ApplicationInfo.CATEGORY_GAME);
                    if (ag != bg) return ag ? -1 : 1;
                    return a.label.compareToIgnoreCase(b.label);
                });
            } catch (Throwable e) { Diag.e("game app scan: " + e); }
            runOnUiThread(() -> { games.clear(); games.addAll(found); display.clear(); display.addAll(found); gameAdapter.notifyDataSetChanged(); });
        }, "abulix-game-apps").start();
        return in;
    }

    void addProxyConfig(String link) {
        Cfg.Node node = Cfg.parse(link);
        if (node == null || (!node.proto.equals("socks") && !node.proto.equals("http"))) { toast("اطلاعات پروکسی معتبر نیست"); return; }
        putConfigs("", Collections.singletonList(link), false);
        Store.putS("sel", link);
        toast("پروکسی " + node.proto.toUpperCase(Locale.ROOT) + " اضافه و انتخاب شد");
        showTab(1);
    }

    // ===================== SETTINGS =====================
    private TextView choice(final String prefix, final String key, final String[] names, final int[] vals, final int def) {
        final TextView b = ghost("", null);
        int cur = Store.getI(key, def), idx = 0;
        for (int i = 0; i < vals.length; i++) if (vals[i] == cur) idx = i;
        final int[] k = {idx};
        b.setText(prefix + ": " + names[idx]);
        b.setOnClickListener(v -> { k[0] = (k[0] + 1) % vals.length; Store.putI(key, vals[k[0]]); b.setText(prefix + ": " + names[k[0]]); });
        return b;
    }

    private LinearLayout section(String title, String hint) {
        LinearLayout c = card();
        c.addView(tv(title, 15, Th.a1(), true));
        if (hint != null) c.addView(tv(hint, 11, MUTED, false), lp(-1, -2, 0, 2, 0, 0, 4));
        return c;
    }

    private View settingsPage() {
        LinearLayout in = new LinearLayout(this);

        // ---- ظاهر
        LinearLayout t = section("ظاهر و رنگ‌ها", "۱۵ تم رنگی؛ «رنگارنگ» خودش رنگ عوض می‌کند");
        int per = 5;
        for (int r0 = 0; r0 * per < Th.C.length; r0++) {
            LinearLayout row = new LinearLayout(this);
            for (int i = r0 * per; i < Math.min(Th.C.length, (r0 + 1) * per); i++) {
                final int idx = i;
                LinearLayout cell = new LinearLayout(this); cell.setOrientation(LinearLayout.VERTICAL); cell.setGravity(Gravity.CENTER_HORIZONTAL);
                View dot = new View(this);
                GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, i == 5
                        ? new int[]{0xFFFF1744, 0xFFFFEA00, 0xFF00E676, 0xFF00B0FF, 0xFFD500F9}
                        : new int[]{Th.C[i][2], Th.C[i][3]});
                g.setShape(GradientDrawable.OVAL);
                if (Th.id() == i) g.setStroke(dp(3), 0xFFFFFFFF);
                dot.setBackground(g);
                cell.addView(dot, new LinearLayout.LayoutParams(dp(40), dp(40)));
                cell.addView(tv(Th.NAMES[i], 10, MUTED, false));
                cell.setOnClickListener(v -> { Store.putI("theme", idx); buildUi(); });
                press(cell);
                row.addView(cell, lp(0, -2, 1, 0, 0, 0, 0));
            }
            t.addView(row, lp(-1, -2, 0, 0, 8, 0, 0));
        }
        t.addView(choice("شفافیت کارت‌ها", "glass", new String[]{"کم", "متوسط", "زیاد"}, new int[]{0, 1, 2}, 1), lp(-1, -2, 0, 0, 10, 0, 0));
        final String[] anNames = {"خاموش", "کم‌مصرف (ثابت + حرکت‌های لحظه‌ای)", "کامل (شفق و پالس زنده)"};
        final TextView anBtn = ghost("", null);
        final int[] anLv = {!Store.getB("anim", true) ? 0 : Store.getB("eco", false) ? 1 : 2};
        anBtn.setText("انیمیشن: " + anNames[anLv[0]]);
        anBtn.setOnClickListener(v -> {
            anLv[0] = (anLv[0] + 1) % 3;
            Store.putB("anim", anLv[0] > 0); Store.putB("eco", anLv[0] < 2);
            anBtn.setText("انیمیشن: " + anNames[anLv[0]]);
            fx.invalidate();
        });
        t.addView(anBtn, lp(-1, -2, 0, 0, 6, 0, 0));
        t.addView(sw("لرزش هنگام لمس دکمه‌ی اتصال", "", "haptic", true, null));
        t.addView(sw("روشن ماندن صفحه هنگام کار با برنامه", "", "keepOn", false, () -> buildUi()));
        in.addView(t);

        // ---- اتصال
        LinearLayout c = section("اتصال و سرعت", "با اتصال بعدی اعمال می‌شود");
        c.addView(sw("اتصال هوشمند (اختیاری): قبل از وصل شدن، به‌جای کانفیگ انتخابی من، سریع‌ترین کانفیگ همان اشتراک را بگذار", "", "smart", false, null));
        c.addView(tv("خاموش = همیشه به همان کانفیگی که خودت انتخاب کرده‌ای وصل می‌شود.", 11, MUTED, false));
        c.addView(choice("حالت سرعت", "speedMode", new String[]{"متعادل", "سریع", "حداکثر"}, new int[]{0, 1, 2}, 1), lp(-1, -2, 0, 6, 0, 0, 0));
        c.addView(sw("فرگمنت TLS (برای شبکه‌هایی که کانفیگ را کند یا قطع می‌کنند)", "", "fragment", false, null));
        c.addView(choice("MTU تونل (سازگار با شبکه موبایل)", "mtu", new String[]{"۱۲۸۰", "۱۴۰۰", "۱۵۰۰ (استاندارد)"}, new int[]{1280, 1400, 1500}, 1500), lp(-1, -2, 0, 6, 0, 0, 0));
        c.addView(sw("سایت‌های ایرانی (.ir و سرویس‌های داخلی) مستقیم باشند؛ اصلاً از فیلترشکن رد نشوند", "", "directIr", true, null));
        c.addView(choice("قطع خودکار وقتی صفحه خاموش و بی‌مصرف است", "idleMin", new String[]{"خاموش", "۵ دقیقه", "۱۵ دقیقه", "۳۰ دقیقه", "۶۰ دقیقه"}, new int[]{0, 5, 15, 30, 60}, 0), lp(-1, -2, 0, 6, 0, 0, 0));
        c.addView(sw("DNS خودکار؛ انتخاب سریع‌ترین پاسخ‌گوی قابل‌دسترسی از ۵۰ سرور", "در شروع اتصال، پاسخ واقعی DNS با UDP سنجیده می‌شود", "dnsAuto", true, () -> {
            if (Store.getB("dnsAuto", true)) Store.putB("malwareDns", false);
            restartVpnForSettings("DNS");
            if (tab == 5) showTab(5);
        }));
        TextView dnsCurrent = tv(dnsStatusText(), 11, MUTED, false);
        c.addView(dnsCurrent, lp(-1, -2, 0, 2, 0, 0, 0));
        c.addView(ghost("انتخاب دستی از فهرست ۵۰ DNS", v -> showDnsCatalog()), lp(-1, -2, 0, 6, 0, 0, 0));
        c.addView(ghost("افزودن DNS دلخواه خودم", v -> addCustomDns()), lp(-1, -2, 0, 6, 0, 0, 0));
        c.addView(tv("هسته به‌صورت ترکیبی کار می‌کند: برای هر کانفیگ خودکار بهترین هسته (Xray یا sing-box) انتخاب می‌شود و اگر یکی بالا نیامد، دیگری امتحان می‌شود.", 11, MUTED, false), lp(-1, -2, 0, 8, 0, 0, 0));
        in.addView(c);

        // ---- مسدودسازی
        LinearLayout d = section("مسدود کردن تبلیغات و ردیاب‌ها", "تبلیغ‌ها و ردیاب‌ها درجا بسته می‌شوند و اصلاً حجم مصرف نمی‌کنند");
        d.addView(sw("تبلیغات دامنه‌ای (شبکه‌های تبلیغاتی ایرانی و خارجی)", "مسدودسازی دامنه‌ای؛ حذف تبلیغ داخل ویدئوی YouTube تضمین‌شدنی نیست", "blockAds", true, null));
        d.addView(sw("ردیاب‌ها و آمارگیرها (Analytics، Crashlytics، AppsFlyer و …)", "", "blockTrackers", true, null));
        d.addView(sw("محافظت DNS از دامنه‌های مخرب (Quad9)", "DNS امنیتی 9.9.9.9؛ انتخاب خودکار/دستی موقتاً کنار می‌رود", "malwareDns", false, () -> {
            if (Store.getB("malwareDns", false)) {
                Store.putB("malwarePrevAuto", Store.getB("dnsAuto", true));
                Store.putS("malwarePrevDns", Store.getS("dns", "1.1.1.1"));
                Store.putB("dnsAuto", false); Store.putS("dns", "9.9.9.9");
            } else {
                Store.putB("dnsAuto", Store.getB("malwarePrevAuto", true));
                Store.putS("dns", Store.getS("malwarePrevDns", "1.1.1.1"));
            }
            restartVpnForSettings("DNS امنیتی");
            if (tab == 5) showTab(5);
        }));
        d.addView(sw("مسدود کردن QUIC (برنامه‌ها به TCP برمی‌گردند؛ پایدارتر و کم‌هزینه‌تر)", "", "blockQuic", true, null));
        d.addView(sw("آپدیت‌ها و دانلودهای سنگین پس‌زمینه (گوگل‌پلی، سیستم‌عامل)", "", "blockUpdates", false, null));
        in.addView(d);

        // ---- صرفه‌جویی
        LinearLayout e = section("صرفه‌جویی در حجم و باتری", "هدف: بهترین سرعت با کمترین مصرف");
        e.addView(sw("بهینه‌سازی باتری (کاهش دفعات بروزرسانی آمار)", "", "batterySaver", true, null));
        e.addView(sw("حالت صرفه‌جویی کامل (آپدیت‌ها بسته + Mux + همه‌ی مسدودسازی‌ها)", "", "dataSaver", false, null));
        e.addView(sw("Mux (چند اتصال روی یک اتصال؛ کم‌کردن بیدار شدن رادیو)", "", "mux", false, null));
        e.addView(choice("قطع خودکار با باتری کم", "lowBat", new String[]{"خاموش", "۱۰٪", "۱۵٪", "۲۰٪"}, new int[]{0, 10, 15, 20}, 0), lp(-1, -2, 0, 6, 0, 0, 0));
        e.addView(choice("سقف حجم هر اتصال", "capMB", new String[]{"بدون سقف", "۵۰۰ MB", "۱ GB", "۲ GB", "۵ GB"}, new int[]{0, 500, 1000, 2000, 5000}, 0), lp(-1, -2, 0, 6, 0, 0, 0));
        e.addView(tv("با روشن بودن بهینه‌سازی، وقتی صفحه روشن است هر ۲ ثانیه و در حالت خاموش هر ۱۵ ثانیه آمار به‌روزرسانی می‌شود؛ هسته‌ی تونل برای حفظ اتصال متوقف نمی‌شود.", 11, MUTED, false), lp(-1, -2, 0, 6, 0, 0, 0));
        in.addView(e);

        // ---- اشتراک
        LinearLayout u = section("اشتراک‌ها", null);
        u.addView(choice("بروزرسانی خودکار هر", "updHours", new String[]{"خاموش", "۱ ساعت", "۳ ساعت", "۶ ساعت", "۱۲ ساعت", "۲۴ ساعت"}, new int[]{0, 1, 3, 6, 12, 24}, 3), lp(-1, -2, 0, 4, 0, 0, 0));
        u.addView(tv("بروزرسانی خودکار وقتی انجام می‌شود که برنامه باز باشد (و موقع باز کردن برنامه).", 11, MUTED, false), lp(-1, -2, 0, 6, 0, 0, 0));
        in.addView(u);

        // ---- ابزار
        LinearLayout g = section("اندروید هشدار می‌دهد؟ (راهنمای نصب)", null);
        g.addView(tv("• پیام «Play Protect این برنامه را قبلاً ندیده / برای بررسی امنیتی بفرست» حکم ویروس نیست؛ یعنی برنامه تازه است و از گوگل‌پلی نصب نشده. «Scan app» یا «ارسال این بار» را بزن تا برود.\n"
                + "• ابولیکس مجوزهای حساس (پیامک، دسترسی‌پذیری، خواندن اعلان‌ها) ندارد؛ فقط اینترنت، VPN و اعلان.\n"
                + "• حداقل نسخه‌ی این بیلد اندروید ۱۰ است؛ روی اندروید ۹ نصب نمی‌شود.\n"
                + "• همیشه از یک لینک ثابت دانلود کن و برنامه را همیشه از روی نسخه‌ی قبلی آپدیت کن (پاک و نصب دوباره، امضا و شناخته‌شدن را بی‌اثر نمی‌کند ولی عوض کردن کلید می‌کند).", 12, TXT, false), lp(-1, -2, 0, 6, 0, 0, 0));
        in.addView(g);

        LinearLayout l = section("ابزار و اطلاعات", null);
        l.addView(tv(componentStatus(), 12, TXT, false), lp(-1, -2, 0, 4, 0, 0, 8));
        LinearLayout r1 = new LinearLayout(this);
        r1.addView(ghost("📜", v -> Diag.showLogs(this)), lp(0, -2, 1, 0, 0, 4, 0));
        r1.addView(ghost("آخرین کرش", v -> {
            java.io.File f = App.crashFile(this);
            String x = f.exists() ? readFile(f) : "";
            new AlertDialog.Builder(this).setTitle("آخرین کرش").setMessage(x.isEmpty() ? "کرشی ثبت نشده 👍" : x).setPositiveButton("بستن", null).show();
        }), lp(0, -2, 1, 4, 0, 4, 0));
        r1.addView(ghost("کپی اطلاعات", v -> {
            copyText("ابولیکس v" + ver() + " | " + Build.MANUFACTURER + " " + Build.MODEL + " | Android " + Build.VERSION.RELEASE + " | " + Arrays.toString(Build.SUPPORTED_ABIS) + "\n" + componentStatus());
            toast("کپی شد");
        }), lp(0, -2, 1, 4, 0, 0, 0));
        l.addView(r1);
        LinearLayout r2 = new LinearLayout(this);
        r2.addView(ghost("🆕 v" + ver(), v -> UpdateCheck.run(this, true)), lp(0, -2, 1, 0, 0, 4, 0));
        r2.addView(ghost("VPN ⚙", v -> { try { startActivity(new Intent(android.provider.Settings.ACTION_VPN_SETTINGS)); } catch (Throwable ex) { toast("✕"); } }), lp(0, -2, 1, 4, 0, 4, 0));
        r2.addView(ghost("📣", v -> AdUi.openChannel(this)), lp(0, -2, 1, 4, 0, 4, 0));
        r2.addView(ghost("بازنشانی تنظیمات", v -> new AlertDialog.Builder(this).setTitle("بازنشانی تنظیمات؟")
                .setMessage("همه‌ی تنظیمات به حالت اولیه برمی‌گردد. اشتراک‌ها، کانفیگ‌ها و آمار مصرف دست نمی‌خورند.")
                .setPositiveButton("بازنشانی", (dd, w) -> { Store.resetSettings(); buildUi(); toast("انجام شد"); })
                .setNegativeButton("نه", null).show()), lp(0, -2, 1, 4, 0, 0, 0));
        l.addView(r2, lp(-1, -2, 0, 8, 0, 0, 0));
        l.addView(tv("ابولیکس v" + ver() + " — هسته‌ی ترکیبی Xray + sing-box + hev-socks5-tunnel", 11, MUTED, false), lp(-1, -2, 0, 10, 0, 0, 0));
        in.addView(l);
        return scroll(in);
    }

    private String componentStatus() {
        String dir = getApplicationInfo().nativeLibraryDir;
        StringBuilder sb = new StringBuilder("اجزای داخل برنامه (همه داخل APK هستند):\n");
        sb.append(new java.io.File(dir, "libxray.so").exists() ? "✓ Xray" : "✗ Xray").append("\n");
        sb.append(new java.io.File(dir, "libsingbox.so").exists() ? "✓ sing-box" : "✗ sing-box (اختیاری)").append("\n");
        try { Class.forName("com.abulix.vpn.TProxyService"); sb.append("✓ tun2socks"); }
        catch (Throwable e) { sb.append("✗ tun2socks: ").append(e.getMessage()); }
        return sb.toString();
    }

    private void showLog() {
        StringBuilder sb = new StringBuilder();
        synchronized (AbulixVpnService.LOG) { for (String s : AbulixVpnService.LOG) sb.append(s).append('\n'); }
        if (sb.length() == 0) sb.append("لاگی وجود ندارد. اول یک بار وصل شو.");
        TextView t = tv(sb.toString(), 11, 0xFF222222, false);
        t.setTextIsSelectable(true); t.setPadding(dp(16), dp(12), dp(16), dp(12));
        t.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        ScrollView s = new ScrollView(this); s.addView(t);
        new AlertDialog.Builder(this).setTitle("لاگ").setView(s).setPositiveButton("بستن", null).show();
    }
}
