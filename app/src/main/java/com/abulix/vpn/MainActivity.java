package com.abulix.vpn;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.VpnService;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.MotionEvent;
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
    private TextView tStatus, tNode, tPing, tIp, tSpd;
    private final TextView[] tSvc = new TextView[4];
    private static final String[] SVC_NAME = {"YouTube", "Telegram", "Discord", "Facebook"};
    private static final String[] SVC_URL = {"https://www.youtube.com/generate_204", "https://web.telegram.org/",
            "https://discord.com/api/v9/gateway", "https://www.facebook.com/"};
    private volatile long pingMs = -2;
    private volatile String[] ipi;
    private final long[] svc = {-2, -2, -2, -2};
    private volatile boolean testing;
    // stats
    private TextView tDn, tUp, tToday, tAll, tSess;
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
        final Thread.UncaughtExceptionHandler oldH = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
            if (t != Looper.getMainLooper().getThread()) { AbulixVpnService.log("bg error: " + e); return; }
            if (oldH != null) oldH.uncaughtException(t, e);
        });
        try { tf = Typeface.createFromAsset(getAssets(), "Vazirmatn.ttf"); } catch (Exception ignored) { }
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 2);
        buildUi();
        if (Store.getB("autoUpd", true) && Store.getA("subs").length() > 0) refreshSubs(false);
    }

    private final Runnable tickR = new Runnable() {
        @Override public void run() { tick(); h.postDelayed(this, 1000); }
    };
    @Override protected void onResume() { super.onResume(); usageVer = -1; h.post(tickR); }
    @Override protected void onPause() { super.onPause(); h.removeCallbacks(tickR); }

    @Override protected void onActivityResult(int req, int res, Intent d) {
        if (req == 1) { if (res == RESULT_OK) startVpn(); else toast("مجوز VPN داده نشد"); }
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
        c.setBackground(shape(0x2AFFFFFF, 0x26FFFFFF, 18));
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
        for (int i = 0; i < g.getChildCount() && i < 14; i++) {
            View c = g.getChildAt(i);
            c.setAlpha(0f); c.setTranslationY(dp(22));
            c.animate().alpha(1f).translationY(0).setStartDelay(i * 50L).setDuration(320).start();
        }
    }

    /** نمایش پینگ و ریل دیلی با رنگ */
    void styled(TextView t, long ping, long real) {
        SpannableStringBuilder sb = new SpannableStringBuilder();
        String a1 = ping == -2 ? "پینگ UDP" : ping < 0 ? "پینگ ✕" : "پینگ " + ping;
        String b1 = real < 0 ? "ریل ✕" : "ریل " + real + "ms";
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
        s.setOnCheckedChangeListener((v, on) -> { Store.putB(key, on); if (onCh != null) onCh.run(); });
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

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(18), dp(12), dp(18), dp(6));
        SpeedIcon spd = new SpeedIcon(this);
        spd.setOnClickListener(v -> SpeedUi.show(this, true));
        press(spd);
        top.addView(spd, new LinearLayout.LayoutParams(dp(40), dp(40)));
        TextView title = tv("ابولیکس", 24, Th.a1(), true);
        top.addView(title, lp(0, -2, 1, 0, 0, 10, 0));
        top.addView(tv("v" + ver(), 12, MUTED, false));
        col.addView(top, new LinearLayout.LayoutParams(-1, -2));

        content = new FrameLayout(this);
        col.addView(content, new LinearLayout.LayoutParams(-1, 0, 1f));

        tabbar = new LinearLayout(this);
        tabbar.setBackgroundColor(0x33000000);
        tabbar.setPadding(dp(6), dp(6), dp(6), dp(6));
        String[] nm = {"خانه", "اشتراک", "آمار", "برنامه‌ها", "تنظیمات"};
        for (int i = 0; i < 5; i++) {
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

        getWindow().setStatusBarColor(Th.bg1());
        getWindow().setNavigationBarColor(Th.bg2());
        setContentView(root);
        showTab(tab);
    }

    private String ver() {
        try { return getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (Exception e) { return "1.0"; }
    }

    void showTab(int i) {
        tab = i;
        for (int k = 0; k < tabbar.getChildCount(); k++) {
            LinearLayout t = (LinearLayout) tabbar.getChildAt(k);
            boolean on = k == i;
            ((TabIcon) t.getChildAt(0)).setOn(on);
            ((TextView) t.getChildAt(1)).setTextColor(on ? Th.a1() : MUTED);
            t.setBackground(on ? shape(0x22FFFFFF, 0, 14) : null);
        }
        content.removeAllViews();
        cb = null; tStatus = null; tDn = null; usageBox = null; tcpViews.clear();
        View page;
        switch (i) {
            case 1: page = subsPage(); break;
            case 2: page = statsPage(); break;
            case 3: page = appsPage(); break;
            case 4: page = settingsPage(); break;
            default: page = homePage();
        }
        if (Th.anim()) { page.setAlpha(0f); page.animate().alpha(1f).setDuration(220).start(); stagger(page); }
        content.addView(page, new FrameLayout.LayoutParams(-1, -1));
        tick();
    }

    // ===================== HOME =====================
    private View homePage() {
        LinearLayout in = new LinearLayout(this);
        in.setGravity(Gravity.CENTER_HORIZONTAL);
        cb = new ConnectButton(this);
        cb.setOnClickListener(v -> onConnectClick());
        in.addView(cb, new LinearLayout.LayoutParams(-2, -2));
        tStatus = tv("", 18, TXT, true); tStatus.setGravity(Gravity.CENTER);
        in.addView(tStatus, lp(-1, -2, 0, 0, 0, 0, 2));
        tNode = tv("", 13, MUTED, false); tNode.setGravity(Gravity.CENTER);
        tNode.setOnClickListener(v -> showTab(1));
        in.addView(tNode, lp(-1, -2, 0, 0, 0, 0, 14));

        LinearLayout c1 = card();
        c1.setOnClickListener(v -> { if (AbulixVpnService.state == 2) runTests(); });
        LinearLayout r1 = new LinearLayout(this); r1.setGravity(Gravity.CENTER_VERTICAL);
        r1.addView(tv("پینگ فیلترشکن", 14, MUTED, false), lp(0, -2, 1, 0, 0, 0, 0));
        tPing = tv("—", 22, Th.a1(), true);
        r1.addView(tPing);
        c1.addView(r1);
        c1.addView(tv("برای تست دوباره، روی همین کارت بزن", 11, MUTED, false));
        tIp = tv("", 14, TXT, false);
        c1.addView(tIp, lp(-1, -2, 0, 0, 10, 0, 6));
        for (int i = 0; i < 4; i++) {
            tSvc[i] = tv("", 13, TXT, false);
            c1.addView(tSvc[i], lp(-1, -2, 0, 0, 2, 0, 2));
        }
        in.addView(c1);

        LinearLayout c2 = card();
        c2.addView(tv("سرعت لحظه‌ای", 14, MUTED, false));
        tSpd = tv("", 18, TXT, true);
        c2.addView(tSpd, lp(-1, -2, 0, 0, 6, 0, 0));
        c2.setOnClickListener(v -> showTab(2));
        in.addView(c2);
        in.addView(quotaCard());
        return scroll(in);
    }

    private void onConnectClick() {
        int st = AbulixVpnService.state;
        if (st == 2) {
            // هر بار که کاربر قطع می‌کند یک تبلیغ ۵ ثانیه‌ای (رد کردن بعد از ۳ ثانیه)
            AdUi.show(this, () -> startService(new Intent(this, AbulixVpnService.class).setAction("STOP")));
            return;
        }
        if (st == 1) {
            startService(new Intent(this, AbulixVpnService.class).setAction("STOP"));
            return;
        }
        if (Store.getS("sel", "").isEmpty()) { toast("اول یک اشتراک یا کانفیگ اضافه کن"); showTab(1); return; }
        Intent p = VpnService.prepare(this);
        if (p != null) startActivityForResult(p, 1); else startVpn();
    }

    private void startVpn() {
        Intent i = new Intent(this, AbulixVpnService.class);
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(i); else startService(i);
    }

    private void runTests() {
        if (testing) return;
        testing = true; pingMs = -3; ipi = null; Arrays.fill(svc, -3);
        new Thread(() -> {
            try { Thread.sleep(700); } catch (InterruptedException ignored) { }
            pingMs = Net.ping();
            if (pingMs < 0) { try { Thread.sleep(1200); } catch (InterruptedException ignored) { } pingMs = Net.ping(); }
            ipi = Net.ipInfo();
            Thread[] ts = new Thread[4];
            for (int i = 0; i < 4; i++) {
                final int k = i;
                ts[i] = new Thread(() -> svc[k] = Net.delay(SVC_URL[k], true, 8000));
                ts[i].start();
            }
            for (Thread t : ts) { try { t.join(); } catch (InterruptedException ignored) { } }
            testing = false;
        }).start();
    }

    private String nodeName() {
        Cfg.Node n = Cfg.parse(Store.getS("sel", ""));
        return n == null ? "کانفیگی انتخاب نشده" : n.name + "  •  " + n.proto.toUpperCase();
    }

    // ===================== tick =====================
    private void tick() {
        int st = AbulixVpnService.state;
        if (st == 2 && lastState != 2) runTests();
        if (st != 2 && lastState == 2) { pingMs = -2; ipi = null; Arrays.fill(svc, -2); testing = false; }
        lastState = st;

        if (cb != null) {
            cb.state = st == 2 ? 2 : st == 1 ? 1 : 0; cb.invalidate();
            String[] names = {"خاموش — برای اتصال لمس کن", "در حال اتصال…", "متصل ✓", "خطا در اتصال"};
            tStatus.setText(names[st]);
            tStatus.setTextColor(st == 2 ? Th.a1() : st == 3 ? 0xFFFF6B6B : TXT);
            boolean allSvcFail = true;
            for (int i = 0; i < 4; i++) if (svc[i] >= 0 || svc[i] == -3 || svc[i] == -2) allSvcFail = false;
            boolean bad = st == 2 && !testing && pingMs == -1 && allSvcFail;
            tNode.setText(st == 3 && !AbulixVpnService.err.isEmpty() ? AbulixVpnService.err
                    : bad ? "به نظر می‌رسد اینترنت از این کانفیگ رد نمی‌شود؛ روی تست سرعت (بالا راست) بزن و کانفیگ دیگری انتخاب کن." : nodeName());
            tNode.setTextColor(st == 3 || bad ? 0xFFFF9B9B : MUTED);
            long p = pingMs;
            tPing.setText(st != 2 ? "—" : p == -3 ? "…" : p < 0 ? "ناموفق" : p + " ms");
            String[] ip = ipi;
            String ipt = st != 2 ? "IP خروجی: —" : ip != null ? "IP خروجی: " + ip[0] + "   " + Net.flag(ip[2]) + " " + ip[1]
                    : testing ? "IP خروجی: در حال دریافت…" : "IP خروجی: ناموفق";
            tIp.setText(ipt);
            for (int i = 0; i < 4; i++) {
                long v = svc[i];
                tSvc[i].setText(SVC_NAME[i] + "   " + (st != 2 || v == -2 ? "—" : v == -3 ? "…" : v < 0 ? "✕ در دسترس نیست" : v + " ms"));
                tSvc[i].setTextColor(v < 0 && v != -3 && v != -2 ? 0xFFFF9B9B : TXT);
            }
            tSpd.setText("↓ " + fmt(AbulixVpnService.dnSp) + "/s     ↑ " + fmt(AbulixVpnService.upSp) + "/s");
        }
        if (usageBox != null) {
            try {
                if (st == 2 && AppStats.granted(this) && System.currentTimeMillis() - AppStats.lastRefresh > 10000) {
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
            tToday.setText("امروز:  ↓ " + fmt(Store.getL("dayDn", 0)) + "   ↑ " + fmt(Store.getL("dayUp", 0)));
            tAll.setText("کل:  ↓ " + fmt(Store.getL("totDn", 0)) + "   ↑ " + fmt(Store.getL("totUp", 0)));
            tSess.setText("این اتصال:  ↓ " + fmt(AbulixVpnService.sDn) + "   ↑ " + fmt(AbulixVpnService.sUp));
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

    private void refreshSubs(final boolean loud) {
        new Thread(() -> {
            int ok = 0, fail = 0; String method = "", lastErr = "";
            JSONArray subs = Store.getA("subs");
            long nowT = System.currentTimeMillis();
            for (int i = 0; i < subs.length(); i++) {
                JSONObject s = subs.optJSONObject(i);
                if (s == null) continue;
                // بروزرسانی خودکار حداکثر هر ۳ ساعت (صرفه‌جویی در مصرف)
                if (!loud && s.optInt("n") > 0 && nowT - s.optLong("time") < 3 * 3600_000L) continue;
                try {
                    String url = s.getString("url");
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
        if (!url.startsWith("http")) { toast("لینک اشتراک باید با http شروع شود"); return; }
        synchronized (L) {
            JSONArray a = Store.getA("subs");
            for (int i = 0; i < a.length(); i++) if (a.optJSONObject(i).optString("url").equals(url)) { toast("این اشتراک قبلاً اضافه شده"); return; }
            try {
                String nm = name.isEmpty() ? new java.net.URL(url).getHost() : name;
                a.put(new JSONObject().put("name", nm).put("url", url).put("time", 0).put("n", 0));
            } catch (Exception e) { toast("لینک نامعتبر"); return; }
            Store.putA("subs", a);
        }
        toast("در حال دریافت اشتراک…");
        refreshSubs(true);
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

    private void deleteConfig(String link) {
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

    private void importClipboard() {
        ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        ClipData cd = cm.getPrimaryClip();
        String t = cd != null && cd.getItemCount() > 0 ? cd.getItemAt(0).coerceToText(this).toString().trim() : "";
        if (t.isEmpty()) { toast("کلیپ‌بورد خالی است"); return; }
        if (t.startsWith("http")) { addSub("", t.split("\\s")[0]); return; }
        List<String> l = extract(t);
        if (l.isEmpty()) { toast("کانفیگ معتبری پیدا نشد"); return; }
        putConfigs("", l, false);
        toast(l.size() + " کانفیگ اضافه شد");
        showTab(1);
    }

    private void testAll() { SpeedUi.show(this, true); }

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

    private void copyText(String t) {
        ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("abulix", t));
        toast("کپی شد");
    }

    private void shareText(String t) {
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

    private void confirmDeleteSub(final String url, String name) {
        new AlertDialog.Builder(this).setTitle("حذف اشتراک").setMessage("«" + name + "» و همه‌ی کانفیگ‌هایش حذف شود؟")
                .setPositiveButton("حذف", (d, w) -> deleteSub(url)).setNegativeButton("انصراف", null).show();
    }

    private View subsPage() {
        LinearLayout in = new LinearLayout(this);
        LinearLayout add = card();
        add.addView(tv("افزودن اشتراک", 15, Th.a1(), true));
        final EditText en = edit("نام (اختیاری)"), eu = edit("لینک اشتراک  https://…");
        eu.setInputType(InputType.TYPE_TEXT_VARIATION_URI);
        add.addView(en, lp(-1, -2, 0, 0, 8, 0, 0));
        add.addView(eu, lp(-1, -2, 0, 0, 6, 0, 8));
        LinearLayout br = new LinearLayout(this);
        br.addView(btn("افزودن", v -> { String u = eu.getText().toString().trim(); if (!u.isEmpty()) addSub(en.getText().toString().trim(), u); }), lp(0, -2, 1, 0, 0, 6, 0));
        br.addView(ghost("از کلیپ‌بورد", v -> importClipboard()), lp(-2, -2, 0, 6, 0, 0, 0));
        add.addView(br);
        in.addView(add);

        JSONArray subs = Store.getA("subs");
        SimpleDateFormat f = new SimpleDateFormat("MM/dd  HH:mm", Locale.US);
        for (int i = 0; i < subs.length(); i++) {
            final JSONObject s = subs.optJSONObject(i);
            LinearLayout c = card();
            LinearLayout sh = new LinearLayout(this); sh.setGravity(Gravity.CENTER_VERTICAL);
            sh.addView(tv(s.optString("name"), 15, TXT, true), lp(0, -2, 1, 0, 0, 6, 0));
            sh.addView(ghost("⚡ تست سرعت", v -> SpeedUi.show(this, true)));
            c.addView(sh);
            long tm = s.optLong("time");
            if (!s.optString("e").isEmpty()) c.addView(tv("⚠ " + s.optString("e"), 11, 0xFFFF9B9B, false));
            View qv = quotaView(s);
            if (qv != null) c.addView(qv, lp(-1, -2, 0, 0, 6, 0, 4));
            if (!s.optString("skip").isEmpty()) c.addView(tv("ℹ️ پشتیبانی‌نشده در این اشتراک: " + s.optString("skip"), 11, 0xFFFFD54F, false));
            c.addView(tv(s.optInt("n") + " کانفیگ  •  " + (tm == 0 ? "هنوز بروزرسانی نشده" : f.format(new Date(tm)) + (s.optString("m").isEmpty() ? "" : "  •  " + s.optString("m"))), 12, MUTED, false));
            LinearLayout r = new LinearLayout(this);
            r.addView(ghost("بروزرسانی", v -> { toast("در حال بروزرسانی…"); refreshSubs(true); }), lp(0, -2, 1, 0, 8, 4, 0));
            r.addView(ghost("کپی لینک", v -> copyText(s.optString("url"))), lp(0, -2, 1, 4, 8, 4, 0));
            r.addView(ghost("🗑 حذف", v -> confirmDeleteSub(s.optString("url"), s.optString("name"))), lp(0, -2, 1, 4, 8, 0, 0));
            c.addView(r);
            in.addView(c);
        }

        JSONArray cf = Store.getA("cfgs");
        LinearLayout hd = new LinearLayout(this); hd.setGravity(Gravity.CENTER_VERTICAL);
        hd.addView(tv("کانفیگ‌ها (" + cf.length() + ")", 15, Th.a1(), true), lp(0, -2, 1, 4, 0, 0, 0));
        in.addView(hd, lp(-1, -2, 0, 0, 2, 0, 8));
        LinearLayout hb = new LinearLayout(this);
        hb.addView(ghost("⚡ تست سرعت", v -> testAll()), lp(0, -2, 1, 0, 0, 4, 0));
        hb.addView(ghost("انتخاب سریع‌ترین", v -> selectFastest()), lp(0, -2, 1, 4, 0, 0, 0));
        in.addView(hb, lp(-1, -2, 0, 0, 0, 0, 8));
        String sel = Store.getS("sel", "");
        if (cf.length() == 0) in.addView(tv("هنوز کانفیگی نداری. یک لینک اشتراک اضافه کن.", 13, MUTED, false));
        for (int i = 0; i < cf.length(); i++) {
            JSONObject o = cf.optJSONObject(i);
            final String link = o.optString("link");
            boolean on = link.equals(sel);
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(14), dp(11), dp(14), dp(11));
            row.setBackground(shape(on ? ((Th.a1() & 0xFFFFFF) | 0x33000000) : 0x1AFFFFFF, on ? Th.a1() : 0x1FFFFFFF, 14));
            Cfg.Node n = Cfg.parse(link);
            final String cname = o.optString("name");
            TextView mn = tv("⋮", 20, MUTED, true);
            mn.setPadding(dp(4), 0, dp(14), 0);
            mn.setOnClickListener(v -> configMenu(link, cname));
            row.addView(mn);
            TextView nm = tv(o.optString("name"), 14, TXT, on);
            nm.setSingleLine(true); nm.setEllipsize(android.text.TextUtils.TruncateAt.END);
            row.addView(nm, lp(0, -2, 1, 0, 0, 8, 0));
            row.addView(tv(n == null ? "?" : n.proto.toUpperCase(), 10, MUTED, true), lp(-2, -2, 0, 0, 0, 8, 0));
            TextView pgv = tv("", 11, MUTED, true);
            pgv.setGravity(Gravity.CENTER);
            Long known, knownP; synchronized (tcp) { known = tcp.get(link); knownP = pg.get(link); }
            if (known != null) styled(pgv, knownP == null ? -1 : knownP, known);
            tcpViews.put(link, pgv);
            row.addView(pgv);
            press(row);
            row.setOnClickListener(v -> {
                Store.putS("sel", link);
                toast(AbulixVpnService.state == 2 ? "انتخاب شد — برای اعمال، قطع و دوباره وصل شو" : "انتخاب شد");
                showTab(1);
            });
            row.setOnLongClickListener(v -> { configMenu(link, cname); return true; });
            in.addView(row, lp(-1, -2, 0, 0, 0, 0, 6));
        }
        if (cf.length() > 0) in.addView(tv("روی ⋮ بزن: تست، کپی، اشتراک‌گذاری، حذف", 11, MUTED, false), lp(-1, -2, 0, 4, 6, 0, 0));
        return scroll(in);
    }

    private EditText edit(String hint) {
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
    private View quotaView(JSONObject s) {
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
        qh.addView(ghost("⚡ تست سرعت", v -> SpeedUi.show(this, true)));
        c.addView(qh);
        JSONObject sub = subOfSelected();
        View q = quotaView(sub);
        if (q != null) c.addView(q, lp(-1, -2, 0, 0, 6, 0, 0));
        else c.addView(tv(sub == null ? "کانفیگ انتخابی از اشتراک نیست (یا اشتراکی اضافه نشده)." : "این اشتراک اطلاعات حجم نمی‌دهد (پنل آن را ارسال نکرده).", 12, MUTED, false), lp(-1, -2, 0, 4, 0, 0, 0));
        c.setOnClickListener(v -> showTab(1));
        return c;
    }

    // ===================== STATS =====================
    private View statsPage() {
        LinearLayout in = new LinearLayout(this);
        LinearLayout c = card();
        c.addView(tv("نمودار زنده (۶۰ ثانیه‌ی اخیر)", 14, MUTED, false));
        GraphView g = new GraphView(this);
        c.addView(g, lp(-1, 170, 0, 0, 8, 0, 8));
        LinearLayout lg = new LinearLayout(this);
        tDn = tv("", 17, Th.a1(), true); tUp = tv("", 17, Th.a2(), true);
        tDn.setTag(g);
        lg.addView(tDn, lp(0, -2, 1, 0, 0, 0, 0)); lg.addView(tUp, lp(0, -2, 1, 0, 0, 0, 0));
        c.addView(lg);
        in.addView(c);
        LinearLayout uc = card();
        LinearLayout uh = new LinearLayout(this); uh.setGravity(Gravity.CENTER_VERTICAL);
        uh.addView(tv("برنامه‌های در حال استفاده از کانفیگ", 14, Th.a1(), true), lp(0, -2, 1, 0, 0, 0, 0));
        uh.addView(ghost("❓ راهنما", v -> new AlertDialog.Builder(this).setTitle("راهنمای مسدود و اتصال مستقیم").setMessage(AppsUi.HELP).setPositiveButton("باشه", null).show()));
        uc.addView(uh, lp(-1, -2, 0, 0, 0, 0, 8));
        usageBox = new LinearLayout(this);
        usageBox.setOrientation(LinearLayout.VERTICAL);
        uc.addView(usageBox);
        in.addView(uc);
        usageVer = -1;
        LinearLayout t = card();
        t.addView(tv("مصرف شما", 14, MUTED, false));
        tToday = tv("", 14, TXT, false); tAll = tv("", 14, TXT, false); tSess = tv("", 14, TXT, false);
        t.addView(tSess, lp(-1, -2, 0, 0, 8, 0, 0));
        t.addView(tToday, lp(-1, -2, 0, 0, 6, 0, 0));
        t.addView(tAll, lp(-1, -2, 0, 0, 6, 0, 8));
        t.addView(ghost("صفر کردن آمار کل", v -> { Store.putL("totUp", 0); Store.putL("totDn", 0); Store.putL("dayUp", 0); Store.putL("dayDn", 0); tick(); }));
        in.addView(t);
        LinearLayout tip = card();
        tip.addView(tv("این اعداد ترافیک واقعی برنامه‌های تونل‌شده است (دانلود ↓ و آپلود ↑).", 12, MUTED, false));
        in.addView(tip);
        return scroll(in);
    }

    // ===================== APPS =====================
    static final class AppInfo { String label, pkg; Drawable icon; ResolveInfo ri; }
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
        c.addView(sw("فقط برنامه‌های انتخابی تونل شوند", "", "perApp", false, () -> toast("با اتصال بعدی اعمال می‌شود")));
        c.addView(tv("مثلاً فقط اینستاگرام را تیک بزن؛ بقیه‌ی برنامه‌ها بدون فیلترشکن و بدون مصرف می‌مانند.", 12, MUTED, false));
        v.addView(c);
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
                if (a.icon == null) { try { a.icon = a.ri.loadIcon(getPackageManager()); } catch (Exception ignored) { } }
                iv.setImageDrawable(a.icon);
                t.setText(a.label);
                ck.setChecked(selApps.contains(a.pkg));
                final CheckBox fck = ck;
                row.setOnClickListener(x -> {
                    if (selApps.contains(a.pkg)) selApps.remove(a.pkg); else selApps.add(a.pkg);
                    fck.setChecked(selApps.contains(a.pkg));
                    Store.putS("apps", android.text.TextUtils.join("\n", selApps));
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
                Intent mi = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
                Map<String, AppInfo> m = new HashMap<>();
                for (ResolveInfo ri : pm.queryIntentActivities(mi, 0)) {
                    String pk = ri.activityInfo.packageName;
                    if (pk.equals(getPackageName()) || m.containsKey(pk)) continue;
                    AppInfo a = new AppInfo(); a.pkg = pk; a.ri = ri; a.label = ri.loadLabel(pm).toString();
                    m.put(pk, a);
                }
                final List<AppInfo> l = new ArrayList<>(m.values());
                Collections.sort(l, (x, y) -> x.label.compareToIgnoreCase(y.label));
                runOnUiThread(() -> { allApps.clear(); allApps.addAll(l); filterApps(se.getText().toString()); });
            }).start();
        } else filterApps("");
        return v;
    }

    private void filterApps(String q) {
        q = q.trim().toLowerCase();
        shown.clear();
        for (AppInfo a : allApps) if (q.isEmpty() || a.label.toLowerCase().contains(q) || a.pkg.contains(q)) shown.add(a);
        Collections.sort(shown, (x, y) -> {
            boolean sx = selApps.contains(x.pkg), sy = selApps.contains(y.pkg);
            if (sx != sy) return sx ? -1 : 1;
            return x.label.compareToIgnoreCase(y.label);
        });
        if (adapter != null) adapter.notifyDataSetChanged();
    }

    // ===================== SETTINGS =====================
    private View settingsPage() {
        LinearLayout in = new LinearLayout(this);
        LinearLayout c = card();
        c.addView(tv("عمومی", 15, Th.a1(), true));
        c.addView(sw("بروزرسانی خودکار اشتراک هنگام باز کردن برنامه", "", "autoUpd", true, null));
        c.addView(sw("انیمیشن‌ها", "", "anim", true, () -> { fx.invalidate(); }));
        c.addView(sw("حالت کم‌مصرف باتری (انیمیشن‌های دائمی خاموش)", "", "eco", true, () -> { fx.invalidate(); }));
        in.addView(c);

        LinearLayout d = card();
        d.addView(tv("کم‌مصرف کردن", 15, Th.a1(), true));
        d.addView(tv("با اتصال بعدی اعمال می‌شود", 11, MUTED, false));
        d.addView(sw("سایت‌های ایرانی (.ir و سرویس‌های داخلی) مستقیم باشند؛ اصلاً از فیلترشکن رد نشوند", "", "directIr", true, null));
        d.addView(sw("مسدود کردن تبلیغات و ردیاب‌ها", "", "blockAds", true, null));
        d.addView(sw("مسدود کردن QUIC (برنامه‌ها به TCP برمی‌گردند، پایدارتر و کم‌هزینه‌تر)", "", "blockQuic", true, null));
        d.addView(sw("Mux (کم کردن تعداد اتصال‌های جدید)", "", "mux", false, null));
        d.addView(sw("جلوگیری از آپدیت‌های بزرگ گوگل (گوگل‌پلی)", "", "blockGoogleUpd", false, null));
        d.addView(tv("«تونل فقط برای برنامه‌های انتخابی» را هم از تب برنامه‌ها روشن کن؛ بیشترین صرفه‌جویی همان است.", 12, MUTED, false));
        in.addView(d);

        LinearLayout e = card();
        e.addView(tv("هسته و DNS", 15, Th.a1(), true));
        final String[] cores = {"auto", "xray", "singbox"}, cn = {"خودکار (Xray، و sing-box برای Hysteria2)", "Xray", "sing-box"};
        final TextView cbtn = ghost("", null);
        cbtn.setText("هسته: " + cn[Math.max(0, Arrays.asList(cores).indexOf(Store.getS("core", "auto")))]);
        cbtn.setOnClickListener(v -> {
            int k = (Arrays.asList(cores).indexOf(Store.getS("core", "auto")) + 1) % 3;
            Store.putS("core", cores[k]); cbtn.setText("هسته: " + cn[k]);
        });
        e.addView(cbtn, lp(-1, -2, 0, 0, 8, 0, 0));
        final String[] dns = {"1.1.1.1", "8.8.8.8", "9.9.9.9", "94.140.14.14"};
        final TextView dbtn = ghost("", null);
        dbtn.setText("DNS: " + Store.getS("dns", "1.1.1.1"));
        dbtn.setOnClickListener(v -> {
            int k = (Arrays.asList(dns).indexOf(Store.getS("dns", "1.1.1.1")) + 1) % dns.length;
            Store.putS("dns", dns[k]); dbtn.setText("DNS: " + dns[k]);
        });
        e.addView(dbtn, lp(-1, -2, 0, 0, 8, 0, 0));
        in.addView(e);

        LinearLayout t = card();
        t.addView(tv("تم", 15, Th.a1(), true));
        LinearLayout row = new LinearLayout(this);
        for (int i = 0; i < Th.C.length; i++) {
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
            row.addView(cell, lp(0, -2, 1, 0, 0, 0, 0));
        }
        t.addView(row, lp(-1, -2, 0, 0, 10, 0, 0));
        in.addView(t);

        LinearLayout l = card();
        l.addView(tv(componentStatus(), 12, TXT, false), lp(-1, -2, 0, 0, 0, 0, 10));
        l.addView(ghost("نمایش لاگ هسته", v -> showLog()));
        l.addView(ghost("کانال تلگرام ابولیکس", v -> AdUi.openChannel(this)), lp(-1, -2, 0, 0, 8, 0, 0));
        l.addView(tv("ابولیکس v" + ver() + " — هسته‌ها: Xray + sing-box + hev-socks5-tunnel", 11, MUTED, false), lp(-1, -2, 0, 0, 10, 0, 0));
        in.addView(l);
        return scroll(in);
    }

    private String componentStatus() {
        String dir = getApplicationInfo().nativeLibraryDir;
        StringBuilder sb = new StringBuilder("اجزای داخل برنامه (همه داخل APK هستند؛ چیزی نیاز به دانلود ندارد):\n");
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
