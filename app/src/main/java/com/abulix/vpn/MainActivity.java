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
import android.provider.Settings;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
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
    private final Map<String, Long> tcp = new HashMap<>();
    private final Map<String, TextView> tcpViews = new HashMap<>();
    private boolean sortPing;
    // stats apps box
    private LinearLayout appsBox;
    private String appsKey = "";
    private final Map<String, TextView> usageTv = new HashMap<>();
    // smart connect
    private int smartTries;
    private boolean switching;
    private final Set<String> tried = new HashSet<>();

    // ===================== lifecycle =====================
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Store.init(this);
        try { tf = Typeface.createFromAsset(getAssets(), "Vazirmatn.ttf"); } catch (Exception ignored) { }
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 2);
        buildUi();
        if (Store.getB("autoConn", false) && AbulixVpnService.state == 0 && !Store.getS("sel", "").isEmpty() && VpnService.prepare(this) == null) startVpn();
        if (Store.getB("autoUpd", true) && Store.getA("subs").length() > 0) refreshSubs(false);
    }

    private final Runnable tickR = new Runnable() {
        @Override public void run() { tick(); h.postDelayed(this, 1000); }
    };
    @Override protected void onResume() { super.onResume(); h.post(tickR); }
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
        g.setCornerRadius(dp(14)); t.setBackground(g); t.setOnClickListener(l);
        return t;
    }

    TextView ghost(String s, View.OnClickListener l) {
        TextView t = tv(s, 13, Th.a1(), true);
        t.setGravity(Gravity.CENTER); t.setPadding(dp(14), dp(9), dp(14), dp(9));
        t.setBackground(shape(0x00000000, Th.a1(), 12)); t.setOnClickListener(l);
        return t;
    }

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
        TextView title = tv("ابولیکس", 24, Th.a1(), true);
        top.addView(title, lp(0, -2, 1, 0, 0, 0, 0));
        top.addView(tv("v" + ver(), 12, MUTED, false));
        col.addView(top, new LinearLayout.LayoutParams(-1, -2));

        content = new FrameLayout(this);
        col.addView(content, new LinearLayout.LayoutParams(-1, 0, 1f));

        tabbar = new LinearLayout(this);
        tabbar.setBackgroundColor(0x33000000);
        tabbar.setPadding(dp(6), dp(6), dp(6), dp(6));
        String[] ic = {"🏠", "🔗", "📊", "📱", "⚙️"}, nm = {"خانه", "اشتراک", "آمار", "برنامه‌ها", "تنظیمات"};
        for (int i = 0; i < 5; i++) {
            final int idx = i;
            TextView t = tv(ic[i] + "\n" + nm[i], 11, MUTED, true);
            t.setGravity(Gravity.CENTER); t.setPadding(0, dp(6), 0, dp(6));
            t.setOnClickListener(v -> showTab(idx));
            tabbar.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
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
            TextView t = (TextView) tabbar.getChildAt(k);
            boolean on = k == i;
            t.setTextColor(on ? Th.a1() : MUTED);
            t.setBackground(on ? shape(0x22FFFFFF, 0, 14) : null);
        }
        content.removeAllViews();
        cb = null; tStatus = null; tDn = null; appsBox = null; tcpViews.clear();
        View page;
        switch (i) {
            case 1: page = subsPage(); break;
            case 2: page = statsPage(); break;
            case 3: page = appsPage(); break;
            case 4: page = settingsPage(); break;
            default: page = homePage();
        }
        if (Th.anim()) { page.setAlpha(0f); page.setTranslationY(dp(14)); page.animate().alpha(1f).translationY(0).setDuration(240).start(); }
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
        return scroll(in);
    }

    private void onConnectClick() {
        int st = AbulixVpnService.state;
        if (st == 1 || st == 2) {
            startService(new Intent(this, AbulixVpnService.class).setAction("STOP"));
            return;
        }
        if (Store.getS("sel", "").isEmpty()) { toast("اول یک اشتراک یا کانفیگ اضافه کن"); showTab(1); return; }
        smartTries = 0; tried.clear();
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
        if (st == 2 && !testing && pingMs >= 0) { smartTries = 0; tried.clear(); }
        if (st == 2 && !testing && pingMs == -1 && Store.getB("smart", false) && smartTries < 3 && !switching) smartSwitch();
        if (appsBox != null) updateAppsBox();

        if (cb != null) {
            cb.state = st == 2 ? 2 : st == 1 ? 1 : 0; cb.invalidate();
            String[] names = {"خاموش — برای اتصال لمس کن", "در حال اتصال…", "متصل ✓", "خطا در اتصال"};
            tStatus.setText(names[st]);
            if (st == 2) {
                long sec = (System.currentTimeMillis() - AbulixVpnService.since) / 1000;
                tStatus.setText(names[2] + "   " + String.format(Locale.US, "%02d:%02d:%02d", sec / 3600, (sec % 3600) / 60, sec % 60));
            }
            tStatus.setTextColor(st == 2 ? Th.a1() : st == 3 ? 0xFFFF6B6B : TXT);
            boolean bad = st == 2 && !testing && pingMs == -1;
            tNode.setText(st == 3 && !AbulixVpnService.err.isEmpty() ? AbulixVpnService.err
                    : bad ? "اینترنت از این کانفیگ رد نمی‌شود؛ کانفیگ دیگری انتخاب کن.\n" + AbulixVpnService.tail(2) : nodeName());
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
    private List<String> extract(String body) { return Importer.extract(body).links; }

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

    private void refreshSubs(final boolean loud) {
        new Thread(() -> {
            int ok = 0, fail = 0; String method = "", lastErr = "";
            JSONArray subs = Store.getA("subs");
            for (int i = 0; i < subs.length(); i++) {
                JSONObject s = subs.optJSONObject(i);
                try {
                    Net.Res r = Net.fetchSub(s.getString("url"));
                    Importer.Result ir = Importer.extract(r.body);
                    List<String> links = ir.links;
                    s.put("sk", ir.skippedText());
                    if (links.isEmpty()) {
                        String sn = r.body.trim().replaceAll("\\s+", " ");
                        throw new Exception("محتوای اشتراک قابل خواندن نیست: " + (sn.length() > 50 ? sn.substring(0, 50) : sn));
                    }
                    putConfigs(s.getString("url"), links, true);
                    s.put("time", System.currentTimeMillis()).put("n", links.size()).put("m", r.method).put("e", "");
                    method = r.method; ok++;
                } catch (Exception e) {
                    fail++;
                    lastErr = e.getMessage() == null ? "خطا" : e.getMessage();
                    try { if (s != null) s.put("e", lastErr); } catch (Exception ignored) { }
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
            final String errTxt = lastErr;
            final String msg = (ok > 0 ? "اشتراک بروزرسانی شد (" + method + ")" : "") + (fail > 0 ? (ok > 0 ? " — " : "") + fail + " اشتراک ناموفق: " + lastErr : "");
            final boolean show = loud || fail > 0 || ok > 0;
            runOnUiThread(() -> { if (show && !msg.isEmpty()) toast(msg); if (tab == 1) showTab(1); });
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
        Importer.Result ir = Importer.extract(t);
        List<String> l = ir.links;
        if (l.isEmpty()) { toast("کانفیگ معتبری پیدا نشد" + (ir.skippedText().isEmpty() ? "" : " (نادیده: " + ir.skippedText() + ")")); return; }
        putConfigs("", l, false);
        toast(l.size() + " کانفیگ اضافه شد");
        showTab(1);
    }

    private volatile boolean testingAll;

    private void testAll() {
        final JSONArray c = Store.getA("cfgs");
        if (c.length() == 0) return;
        if (testingAll) { toast("تست در حال انجام است…"); return; }
        testingAll = true;
        toast("در حال تست پینگ واقعی… (کمی طول می‌کشد)");
        final java.util.concurrent.BlockingQueue<Integer> ports = new java.util.concurrent.LinkedBlockingQueue<>(Arrays.asList(10821, 10822, 10823, 10824, 10825, 10826));
        new Thread(() -> {
            ExecutorService ex = Executors.newFixedThreadPool(6);
            for (int i = 0; i < c.length(); i++) {
                final String link = c.optJSONObject(i).optString("link");
                ex.execute(() -> {
                    Integer port = null;
                    try {
                        port = ports.take();
                        final long ms = Tester.real(MainActivity.this, link, port);
                        synchronized (tcp) { tcp.put(link, ms); }
                        runOnUiThread(() -> { TextView t = tcpViews.get(link); if (t != null) setPingText(t, ms); });
                    } catch (InterruptedException ignored) {
                    } finally { if (port != null) ports.offer(port); }
                });
            }
            ex.shutdown();
            try { ex.awaitTermination(15, TimeUnit.MINUTES); } catch (InterruptedException ignored) { }
            testingAll = false;
            runOnUiThread(() -> toast("تست تمام شد"));
        }).start();
    }

    private void selectFastest() {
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
        final String[] items = {"انتخاب این کانفیگ", "تست پینگ واقعی", "کپی لینک", "اشتراک‌گذاری", "علت خطای آخرین تست", "حذف"};
        new AlertDialog.Builder(this).setTitle(name).setItems(items, (d, which) -> {
            switch (which) {
                case 0: Store.putS("sel", link); toast("انتخاب شد"); showTab(1); break;
                case 1:
                    toast("در حال تست…");
                    new Thread(() -> {
                        final long ms = Tester.real(MainActivity.this, link, 10820);
                        synchronized (tcp) { tcp.put(link, ms); }
                        runOnUiThread(() -> { TextView t = tcpViews.get(link); if (t != null) setPingText(t, ms); toast(ms < 0 ? "ناموفق" : ms + " ms"); });
                    }).start();
                    break;
                case 2: copyText(link); break;
                case 3: shareText(link); break;
                case 4: {
                    String e = Tester.ERR.get(link);
                    TextView tvv = tv(e == null ? "هنوز تستی انجام نشده یا خطایی ثبت نشده." : e, 12, 0xFF222222, false);
                    tvv.setTextIsSelectable(true); tvv.setPadding(dp(16), dp(12), dp(16), dp(12));
                    ScrollView sv = new ScrollView(this); sv.addView(tvv);
                    new AlertDialog.Builder(this).setTitle("علت خطا").setView(sv).setPositiveButton("بستن", null).show();
                    break;
                }
                default: deleteConfig(link);
            }
        }).show();
    }

    private void confirmDeleteSub(final String url, String name) {
        new AlertDialog.Builder(this).setTitle("حذف اشتراک").setMessage("«" + name + "» و همه‌ی کانفیگ‌هایش حذف شود؟")
                .setPositiveButton("حذف", (d, w) -> deleteSub(url)).setNegativeButton("انصراف", null).show();
    }

    private long rank(String link) {
        Long v; synchronized (tcp) { v = tcp.get(link); }
        return v == null ? 1_000_000_000L : v < 0 ? 2_000_000_000L : v;
    }

    private void smartSwitch() {
        String cur = Store.getS("sel", "");
        tried.add(cur);
        JSONArray c = Store.getA("cfgs");
        String best = null; long bm = Long.MAX_VALUE;
        synchronized (tcp) {
            for (int i = 0; i < c.length(); i++) {
                String l = c.optJSONObject(i).optString("link");
                Long v = tcp.get(l);
                if (!tried.contains(l) && v != null && v > 0 && v < bm) { bm = v; best = l; }
            }
        }
        if (best == null) for (int i = 0; i < c.length(); i++) {
            String l = c.optJSONObject(i).optString("link");
            if (!tried.contains(l)) { best = l; break; }
        }
        if (best == null) { smartTries = 99; toast("کانفیگ دیگری برای امتحان نیست"); return; }
        switching = true; smartTries++;
        Store.putS("sel", best);
        toast("این کانفیگ اینترنت نداد؛ می‌روم سراغ بعدی…");
        startService(new Intent(this, AbulixVpnService.class).setAction("STOP"));
        h.postDelayed(() -> { if (AbulixVpnService.state != 1 && AbulixVpnService.state != 2) startVpn(); switching = false; }, 1800);
    }

    private void setPingText(TextView t, long ms) {
        t.setText(ms < 0 ? "✕" : ms + "ms");
        t.setTextColor(ms < 0 ? 0xFFFF6B6B : ms < 300 ? 0xFF4CFF9A : ms < 800 ? 0xFFFFD54F : 0xFFFF9B54);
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
            c.addView(tv(s.optString("name"), 15, TXT, true));
            long tm = s.optLong("time");
            if (!s.optString("sk").isEmpty()) c.addView(tv("نادیده (پشتیبانی نمی‌شود): " + s.optString("sk"), 11, 0xFFFFD54F, false));
            if (!s.optString("e").isEmpty()) c.addView(tv("⚠ " + s.optString("e"), 11, 0xFFFF9B9B, false));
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
        hb.addView(ghost("تست پینگ واقعی", v -> testAll()), lp(0, -2, 1, 0, 0, 4, 0));
        hb.addView(ghost("انتخاب سریع‌ترین", v -> selectFastest()), lp(0, -2, 1, 4, 0, 4, 0));
        hb.addView(ghost(sortPing ? "مرتب‌سازی ✓" : "مرتب‌سازی", v -> { sortPing = !sortPing; showTab(1); }), lp(0, -2, 1, 4, 0, 0, 0));
        in.addView(hb, lp(-1, -2, 0, 0, 0, 0, 8));
        final EditText fe = edit("جستجوی کانفیگ…");
        in.addView(fe, lp(-1, -2, 0, 0, 0, 0, 8));
        final List<View> rowViews = new ArrayList<>();
        final List<String> rowNames = new ArrayList<>();
        fe.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable e) {
                String q = e.toString().trim().toLowerCase();
                for (int k = 0; k < rowViews.size(); k++) rowViews.get(k).setVisibility(q.isEmpty() || rowNames.get(k).contains(q) ? View.VISIBLE : View.GONE);
            }
        });
        String sel = Store.getS("sel", "");
        if (cf.length() == 0) in.addView(tv("هنوز کانفیگی نداری. یک لینک اشتراک اضافه کن.", 13, MUTED, false));
        final Integer[] order = new Integer[cf.length()];
        for (int k = 0; k < order.length; k++) order[k] = k;
        if (sortPing) {
            final JSONArray cff = cf;
            Arrays.sort(order, (x, y) -> Long.compare(rank(cff.optJSONObject(x).optString("link")), rank(cff.optJSONObject(y).optString("link"))));
        }
        for (int oi = 0; oi < order.length; oi++) {
            int i = order[oi];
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
            TextView pg = tv("", 12, MUTED, true);
            Long known; synchronized (tcp) { known = tcp.get(link); }
            if (known != null) setPingText(pg, known);
            tcpViews.put(link, pg);
            row.addView(pg);
            row.setOnClickListener(v -> {
                Store.putS("sel", link);
                toast(AbulixVpnService.state == 2 ? "انتخاب شد — برای اعمال، قطع و دوباره وصل شو" : "انتخاب شد");
                showTab(1);
            });
            row.setOnLongClickListener(v -> { configMenu(link, cname); return true; });
            in.addView(row, lp(-1, -2, 0, 0, 0, 0, 6));
            rowViews.add(row); rowNames.add(cname.toLowerCase());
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
        LinearLayout t = card();
        t.addView(tv("مصرف شما", 14, MUTED, false));
        tToday = tv("", 14, TXT, false); tAll = tv("", 14, TXT, false); tSess = tv("", 14, TXT, false);
        t.addView(tSess, lp(-1, -2, 0, 0, 8, 0, 0));
        t.addView(tToday, lp(-1, -2, 0, 0, 6, 0, 0));
        t.addView(tAll, lp(-1, -2, 0, 0, 6, 0, 8));
        t.addView(ghost("صفر کردن آمار کل", v -> { Store.putL("totUp", 0); Store.putL("totDn", 0); Store.putL("dayUp", 0); Store.putL("dayDn", 0); tick(); }));
        in.addView(t);
        LinearLayout ac = card();
        ac.addView(tv("برنامه‌های در حال استفاده از اتصال", 15, Th.a1(), true));
        ac.addView(tv("روی «بستن» بزنی، آن برنامه تا پایان همین اتصال دیگر تونل نمی‌شود.", 11, MUTED, false));
        appsBox = new LinearLayout(this); appsBox.setOrientation(LinearLayout.VERTICAL); appsKey = ""; usageTv.clear();
        ac.addView(appsBox, lp(-1, -2, 0, 0, 8, 0, 0));
        in.addView(ac);
        LinearLayout tip = card();
        tip.addView(tv("این اعداد ترافیک واقعی برنامه‌های تونل‌شده است (دانلود ↓ و آپلود ↑).", 12, MUTED, false));
        in.addView(tip);
        return scroll(in);
    }

    private String usageText(AppUsage.Row r) {
        return fmt(r.used) + (r.rate > 0 ? "   ● فعال  " + fmt(r.rate) + "/s" : "");
    }

    private String labelOf(String pkg) {
        synchronized (AppUsage.pkgs) { int i = AppUsage.pkgs.indexOf(pkg); if (i >= 0) return AppUsage.labels.get(i); }
        return pkg;
    }

    private void blockApp(String pkg, boolean block) {
        if (block) AbulixVpnService.blocked.add(pkg); else AbulixVpnService.blocked.remove(pkg);
        startService(new Intent(this, AbulixVpnService.class).setAction(block ? "BLOCK" : "UNBLOCK").putExtra("pkg", pkg));
        toast(block ? "«" + labelOf(pkg) + "» از تونل بیرون رفت (چند ثانیه صبر کن)" : "دوباره تونل می‌شود");
        appsKey = "";
    }

    private void pickAppToBlock() {
        final List<String> ps, ls;
        synchronized (AppUsage.pkgs) { ps = new ArrayList<>(AppUsage.pkgs); ls = new ArrayList<>(AppUsage.labels); }
        if (ps.isEmpty()) { toast("اول وصل شو"); return; }
        new AlertDialog.Builder(this).setTitle("کدام برنامه بسته شود؟")
                .setItems(ls.toArray(new String[0]), (d, w) -> blockApp(ps.get(w), true)).show();
    }

    private void updateAppsBox() {
        if (appsBox == null) return;
        int st = AbulixVpnService.state;
        List<String> blk = AbulixVpnService.blockedList();
        List<AppUsage.Row> vis = new ArrayList<>();
        for (AppUsage.Row r : AppUsage.rows) if (!blk.contains(r.pkg) && vis.size() < 25) vis.add(r);
        boolean granted = AppUsage.granted(this);
        StringBuilder k = new StringBuilder();
        k.append(st).append(AppUsage.tsWorks).append(granted).append('|');
        for (AppUsage.Row r : vis) k.append(r.pkg).append(',');
        k.append('|');
        for (String b : blk) k.append(b).append(',');
        if (!k.toString().equals(appsKey)) {
            appsKey = k.toString();
            usageTv.clear();
            appsBox.removeAllViews();
            if (st != 2) { appsBox.addView(tv("برای دیدن برنامه‌ها اول وصل شو.", 13, MUTED, false)); return; }
            if (!AppUsage.tsWorks && !granted) {
                appsBox.addView(tv("اندروید این گوشی مصرف هر برنامه را مستقیم نمی‌دهد. برای دیدن مصرف، دسترسی «آمار مصرف» را روشن کن (بعد از روشن کردن، دوباره وصل شو).", 12, 0xFFFFD54F, false));
                appsBox.addView(ghost("فعال‌سازی دسترسی آمار مصرف", v -> startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))), lp(-1, -2, 0, 0, 8, 0, 8));
            }
            if (vis.isEmpty()) appsBox.addView(tv("هنوز برنامه‌ای مصرفی نداشته…", 13, MUTED, false));
            for (final AppUsage.Row r : vis) {
                LinearLayout row = new LinearLayout(this);
                row.setGravity(Gravity.CENTER_VERTICAL);
                LinearLayout col = new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL);
                col.addView(tv(r.label, 14, TXT, true));
                TextView u = tv(usageText(r), 12, MUTED, false);
                usageTv.put(r.pkg, u);
                col.addView(u);
                row.addView(col, lp(0, -2, 1, 0, 0, 8, 0));
                row.addView(ghost("🚫 بستن", v -> blockApp(r.pkg, true)));
                appsBox.addView(row, lp(-1, -2, 0, 0, 6, 0, 6));
            }
            appsBox.addView(ghost("＋ بستن یک برنامه‌ی دیگر", v -> pickAppToBlock()), lp(-1, -2, 0, 0, 8, 0, 0));
            if (!blk.isEmpty()) {
                appsBox.addView(tv("بسته‌شده (بدون تونل تا پایان این اتصال)", 13, Th.a1(), true), lp(-1, -2, 0, 0, 14, 0, 4));
                for (final String b : blk) {
                    LinearLayout row = new LinearLayout(this); row.setGravity(Gravity.CENTER_VERTICAL);
                    row.addView(tv(labelOf(b), 14, TXT, false), lp(0, -2, 1, 0, 0, 8, 0));
                    row.addView(ghost("آزاد کردن", v -> blockApp(b, false)));
                    appsBox.addView(row, lp(-1, -2, 0, 0, 4, 0, 4));
                }
            }
        } else {
            for (AppUsage.Row r : vis) { TextView t = usageTv.get(r.pkg); if (t != null) t.setText(usageText(r)); }
        }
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
        in.addView(c);

        LinearLayout d = card();
        d.addView(tv("کم‌مصرف کردن", 15, Th.a1(), true));
        d.addView(tv("با اتصال بعدی اعمال می‌شود", 11, MUTED, false));
        d.addView(sw("سایت‌های ایرانی (.ir و …) مستقیم، بدون عبور از فیلترشکن", "", "directIr", true, null));
        d.addView(sw("مسدود کردن تبلیغات و ردیاب‌ها", "", "blockAds", true, null));
        d.addView(sw("مسدود کردن QUIC (برنامه‌ها به TCP برمی‌گردند، پایدارتر و کم‌هزینه‌تر)", "", "blockQuic", true, null));
        d.addView(sw("Mux (کم کردن تعداد اتصال‌های جدید)", "", "mux", false, null));
        d.addView(sw("جلوگیری از آپدیت‌های بزرگ گوگل (گوگل‌پلی)", "", "blockGoogleUpd", false, null));
        d.addView(tv("«تونل فقط برای برنامه‌های انتخابی» را هم از تب برنامه‌ها روشن کن؛ بیشترین صرفه‌جویی همان است.", 12, MUTED, false));
        in.addView(d);

        LinearLayout adv = card();
        adv.addView(tv("پیشرفته", 15, Th.a1(), true));
        adv.addView(sw("اتصال هوشمند: اگر کانفیگ اینترنت نداد، خودکار برو سراغ بعدی", "", "smart", false, null));
        adv.addView(sw("Fragment: ضد فیلترینگ TLS (فقط کانفیگ‌های TLS/Reality)", "", "fragment", false, null));
        adv.addView(sw("اتصال خودکار هنگام باز کردن برنامه", "", "autoConn", false, null));
        adv.addView(ghost("قطع‌کن ایمن (Kill Switch) — تنظیمات VPN سیستم", v -> startActivity(new Intent(Settings.ACTION_VPN_SETTINGS))), lp(-1, -2, 0, 0, 10, 0, 0));
        adv.addView(ghost("اشتراک‌گذاری همه‌ی کانفیگ‌ها", v -> {
            JSONArray c0 = Store.getA("cfgs"); StringBuilder sb = new StringBuilder();
            for (int i = 0; i < c0.length(); i++) sb.append(c0.optJSONObject(i).optString("link")).append('\n');
            if (sb.length() == 0) toast("کانفیگی نیست"); else shareText(sb.toString().trim());
        }), lp(-1, -2, 0, 0, 8, 0, 0));
        in.addView(adv);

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
