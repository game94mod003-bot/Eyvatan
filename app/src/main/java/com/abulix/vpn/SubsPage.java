package com.abulix.vpn;

import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.EditText;
import android.widget.Spinner;
import android.widget.ArrayAdapter;
import android.widget.TextView;
import android.widget.ScrollView;
import android.widget.LinearLayout;
import com.google.zxing.integration.android.IntentIntegrator;
import org.json.JSONArray;
import org.json.JSONObject;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicBoolean;

/** تب اشتراک‌ها: هر اشتراک یک بخش جداست (مثل NPV Tunnel)؛ لمس = باز/بسته شدن کانفیگ‌های همان اشتراک */
final class SubsPage {
    private SubsPage() { }

    static final int REQ_GALLERY = 7711;
    static final int REQ_CAMERA = 7712;
    private static final Set<String> OPEN = new HashSet<>();
    private static final Map<String, LinearLayout> CONT = new HashMap<>();
    private static volatile boolean running;
    private static final AtomicBoolean QR_IN_PROGRESS = new AtomicBoolean(false);
    private static View progBox;
    private static TextView progTxt;
    private static QuotaBar progBar;

    // ---------------- داده ----------------
    /** کانفیگ‌ها بدون تکراری (در هر اشتراک)، فقط آن‌هایی که قابل‌خواندن‌اند */
    static List<JSONObject> cfgs(String subUrl) {
        List<JSONObject> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        JSONArray cf = Store.getA("cfgs");
        for (int i = 0; i < cf.length(); i++) {
            JSONObject o = cf.optJSONObject(i);
            if (o == null) continue;
            if (subUrl != null && !subUrl.equals(o.optString("sub"))) continue;
            Cfg.Node n = Cfg.parse(o.optString("link"));
            if (n == null) continue;
            if (!seen.add(o.optString("sub") + "|" + Cfg.key(n))) continue;
            out.add(o);
        }
        return out;
    }

    private static boolean isKnownSub(JSONArray subs, String url) {
        for (int i = 0; i < subs.length(); i++) if (subs.optJSONObject(i) != null && subs.optJSONObject(i).optString("url").equals(url)) return true;
        return false;
    }

    /** کانفیگ‌های بدون اشتراک (دستی/QR/کلیپ‌بورد) */
    static List<JSONObject> manual() {
        List<JSONObject> out = new ArrayList<>();
        JSONArray subs = Store.getA("subs");
        Set<String> seen = new HashSet<>();
        JSONArray cf = Store.getA("cfgs");
        for (int i = 0; i < cf.length(); i++) {
            JSONObject o = cf.optJSONObject(i);
            if (o == null) continue;
            String su = o.optString("sub");
            if (!su.isEmpty() && isKnownSub(subs, su)) continue;
            Cfg.Node n = Cfg.parse(o.optString("link"));
            if (n == null || !seen.add(Cfg.key(n))) continue;
            out.add(o);
        }
        return out;
    }

    static List<String> allLinks() {
        List<String> r = new ArrayList<>();
        Set<String> s = new HashSet<>();
        JSONArray subs = Store.getA("subs");
        for (int i = 0; i < subs.length(); i++) for (JSONObject o : cfgs(subs.optJSONObject(i).optString("url"))) if (s.add(o.optString("link"))) r.add(o.optString("link"));
        for (JSONObject o : manual()) if (s.add(o.optString("link"))) r.add(o.optString("link"));
        return r;
    }

    static List<String> links(List<JSONObject> l) { List<String> r = new ArrayList<>(); for (JSONObject o : l) r.add(o.optString("link")); return r; }

    // ---------------- منوی آیکونی ----------------
    static void iconMenu(final MainActivity a, String title, int[] icons, String[] labels, final Runnable[] acts) {
        try {
            final Dialog d = new Dialog(a);
            d.requestWindowFeature(Window.FEATURE_NO_TITLE);
            LinearLayout box = new LinearLayout(a);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            box.setPadding(a.dp(14), a.dp(14), a.dp(14), a.dp(10));
            GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{Th.bg2(), Th.bg1()});
            bg.setCornerRadius(a.dp(22)); bg.setStroke(a.dp(1), Th.a1());
            box.setBackground(bg);
            TextView t = a.tv(title, 15, Th.a1(), true);
            t.setSingleLine(true); t.setEllipsize(android.text.TextUtils.TruncateAt.END);
            box.addView(t, a.lp(-1, -2, 0, 0, 0, 0, 8));
            for (int i = 0; i < labels.length; i++) {
                final int k = i;
                LinearLayout row = new LinearLayout(a);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(a.dp(8), a.dp(6), a.dp(8), a.dp(6));
                row.setBackground(a.shape(0x14FFFFFF, 0x1FFFFFFF, 14));
                IconBtn ib = new IconBtn(a, icons[i], 38);
                ib.setClickable(false);
                row.addView(ib, a.lp(-2, -2, 0, 0, 0, 12, 0));
                row.addView(a.tv(labels[i], 14, MainActivity.TXT, false), a.lp(0, -2, 1, 0, 0, 0, 0));
                row.setOnClickListener(v -> { d.dismiss(); try { acts[k].run(); } catch (Throwable e) { Diag.e("menu: " + e); a.toast("خطا: " + e); } });
                a.press(row);
                box.addView(row, a.lp(-1, -2, 0, 0, 0, 0, 6));
            }
            d.setContentView(box);
            if (d.getWindow() != null) {
                d.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
                d.getWindow().setLayout((int) (a.getResources().getDisplayMetrics().widthPixels * 0.86f), -2);
            }
            box.setScaleX(0.92f); box.setScaleY(0.92f); box.setAlpha(0f);
            box.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(220).start();
            d.show();
        } catch (Throwable t) { Diag.e("iconMenu: " + t); }
    }

    static void addMenu(final MainActivity a) {
        iconMenu(a, "افزودن", new int[]{IconBtn.T_CAMERA, IconBtn.T_IMAGE, IconBtn.T_CLIP, IconBtn.T_PEN, IconBtn.T_BOLT, IconBtn.T_PLUS},
                new String[]{"اسکن QR با دوربین", "QR از گالری", "از کلیپ‌بورد", "افزودن دستی", "گرفتن از MahsaNG", "افزودن پروکسی با IP و پورت"},
                new Runnable[]{
                        () -> scanQr(a),
                        () -> { Intent i = new Intent(Intent.ACTION_GET_CONTENT).setType("image/*"); a.startActivityForResult(Intent.createChooser(i, "QR"), REQ_GALLERY); },
                        a::importClipboard,
                        () -> manualDialog(a),
                        () -> iconMenu(a, "MahsaNG (" + Mahsa.SOURCE + ")", new int[]{IconBtn.T_BOLT, IconBtn.T_BOLT, IconBtn.T_PLUS},
                                new String[]{"MCI (همراه اول)", "MTN (ایرانسل)", "هر دو"},
                                new Runnable[]{() -> a.addMahsa("mci"), () -> a.addMahsa("mtn"), () -> { a.addMahsa("mci"); a.addMahsa("mtn"); }}),
                        () -> proxyDialog(a)});
    }

    static void scanQr(MainActivity a) {
        if (a == null || a.isFinishing() || (Build.VERSION.SDK_INT >= 17 && a.isDestroyed())) return;
        if (!QR_IN_PROGRESS.compareAndSet(false, true)) return;
        if (Build.VERSION.SDK_INT >= 23 && a.checkSelfPermission(android.Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            try { a.requestPermissions(new String[]{android.Manifest.permission.CAMERA}, REQ_CAMERA); }
            catch (Throwable t) { QR_IN_PROGRESS.set(false); Diag.e("QR permission request: " + t); }
            return;
        }
        launchQrCamera(a);
    }

    static void onQrPermissionResult(MainActivity a, boolean granted) {
        if (!granted) { QR_IN_PROGRESS.set(false); a.toast("برای اسکن QR باید مجوز دوربین را بدهی."); return; }
        // Let Android finish the permission-result/lifecycle transaction before ZXing starts CaptureActivity.
        if (a == null || a.isFinishing() || (Build.VERSION.SDK_INT >= 17 && a.isDestroyed())) {
            QR_IN_PROGRESS.set(false); return;
        }
        a.getWindow().getDecorView().postDelayed(() -> launchQrCamera(a), 320L);
    }

    static void onQrActivityResult(int requestCode) {
        if (requestCode == 0x0000c0de) QR_IN_PROGRESS.set(false);
    }

    static void launchQrCamera(MainActivity a) {
        if (a == null || a.isFinishing() || (Build.VERSION.SDK_INT >= 17 && a.isDestroyed())) {
            QR_IN_PROGRESS.set(false); return;
        }
        if (Build.VERSION.SDK_INT >= 23 && a.checkSelfPermission(android.Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            QR_IN_PROGRESS.set(false); return;
        }
        try {
            IntentIntegrator integrator = new IntentIntegrator(a)
                    .setCaptureActivity(com.journeyapps.barcodescanner.CaptureActivity.class)
                    .setDesiredBarcodeFormats(IntentIntegrator.QR_CODE)
                    .setPrompt("دوربین را روی QR کانفیگ نگه دار")
                    .setBeepEnabled(false)
                    .setBarcodeImageEnabled(false)
                    .setOrientationLocked(false);
            integrator.initiateScan();
        } catch (Throwable t) {
            QR_IN_PROGRESS.set(false);
            Diag.e("QR camera launch: " + t);
            a.toast("باز کردن دوربین ممکن نشد؛ مجوز دوربین یا در دسترس بودن سخت‌افزار دوربین را بررسی کن.");
        }
    }

    private static void proxyDialog(final MainActivity a) {
        LinearLayout box = new LinearLayout(a); box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(a.dp(18), a.dp(12), a.dp(18), a.dp(4));
        Spinner kind = new Spinner(a);
        kind.setAdapter(new ArrayAdapter<>(a, android.R.layout.simple_spinner_dropdown_item, new String[]{"SOCKS5", "HTTP"}));
        EditText host = a.edit("IP یا دامنه سرور"), port = a.edit("پورت (مثلاً 1080)"), user = a.edit("نام کاربری (اختیاری)"), pass = a.edit("رمز عبور (اختیاری)"), name = a.edit("نام دلخواه (اختیاری)");
        host.setSingleLine(true); port.setSingleLine(true); user.setSingleLine(true); pass.setSingleLine(true); name.setSingleLine(true);
        port.setInputType(InputType.TYPE_CLASS_NUMBER);
        pass.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        box.addView(kind); box.addView(host); box.addView(port); box.addView(user); box.addView(pass); box.addView(name);
        new AlertDialog.Builder(a).setTitle("افزودن پروکسی مستقیم")
                .setMessage("آدرس، پورت و در صورت نیاز نام کاربری و رمز را وارد کن. این بخش پروکسی HTTP و SOCKS5 را پشتیبانی می‌کند.")
                .setView(box).setPositiveButton("افزودن و انتخاب", (d, w) -> {
                    String h = host.getText().toString().trim(), ps = port.getText().toString().trim();
                    int pn; try { pn = Integer.parseInt(ps); } catch (Exception e) { a.toast("پورت معتبر نیست"); return; }
                    if (h.isEmpty() || h.contains("/") || pn < 1 || pn > 65535 || h.contains("@") || h.contains(" ")) { a.toast("IP/دامنه یا پورت معتبر نیست"); return; }
                    String u = user.getText().toString(), pw = pass.getText().toString();
                    String auth = "";
                    if (!u.isEmpty()) auth = enc(u) + ":" + enc(pw) + "@";
                    String addr = h.contains(":") && !h.startsWith("[") ? "[" + h + "]" : h;
                    String scheme = kind.getSelectedItemPosition() == 0 ? "socks5" : "http";
                    String tag = name.getText().toString().trim();
                    String link = scheme + "://" + auth + addr + ":" + pn + (tag.isEmpty() ? "" : "#" + enc(tag));
                    a.addProxyConfig(link);
                }).setNegativeButton("لغو", null).show();
    }

    private static String enc(String value) {
        try { return java.net.URLEncoder.encode(value, "UTF-8").replace("+", "%20"); }
        catch (Exception e) { return value; }
    }

    private static void manualDialog(final MainActivity a) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(a.dp(18), a.dp(12), a.dp(18), a.dp(4));
        final EditText en = a.edit("نام (اختیاری)"), eu = a.edit("https://…  یا  vless://…");
        eu.setInputType(InputType.TYPE_TEXT_VARIATION_URI);
        box.addView(en, a.lp(-1, -2, 0, 0, 0, 0, 8));
        box.addView(eu);
        new AlertDialog.Builder(a).setTitle("افزودن دستی").setView(box)
                .setPositiveButton("✓", (d, w) -> {
                    String u = eu.getText().toString().trim();
                    if (!u.isEmpty()) a.handleText(u, en.getText().toString().trim());
                }).setNegativeButton("✕", null).show();
    }

    // ---------------- صفحه ----------------
    static View build(final MainActivity a) {
        CONT.clear();
        LinearLayout in = new LinearLayout(a);
        final JSONArray subs = Store.getA("subs");

        // نوار سربرگ با دکمه‌ی واضح و درشت افزودن در سمت راست (RTL).
        LinearLayout hd = new LinearLayout(a);
        hd.setGravity(Gravity.CENTER_VERTICAL);
        TextView add = a.tv("＋  افزودن", 14, 0xFF06111B, true);
        add.setGravity(Gravity.CENTER);
        add.setPadding(a.dp(16), a.dp(11), a.dp(16), a.dp(11));
        add.setMinHeight(a.dp(44));
        add.setBackground(a.shape(Th.a1(), 0, 15));
        add.setElevation(a.dp(3));
        add.setOnClickListener(v -> addMenu(a));
        a.press(add);
        hd.addView(add, a.lp(-2, -2, 0, 0, 0, 12, 0));
        int total = allLinks().size();
        hd.addView(a.tv("اشتراک‌ها", 19, Th.a1(), true), a.lp(0, -2, 1, 0, 0, 0, 0));
        hd.addView(a.tv(String.valueOf(total), 15, MainActivity.MUTED, true));
        in.addView(hd, a.lp(-1, -2, 0, 0, 0, 0, 10));

        // نوار ابزار + پیشرفت تست (همین‌جا، بدون پنجره‌ی جدا)
        LinearLayout tools = a.card();
        LinearLayout tr = new LinearLayout(a);
        tr.setGravity(Gravity.CENTER);
        IconBtn t1 = new IconBtn(a, IconBtn.T_SPEED), t2 = new IconBtn(a, IconBtn.T_SORT), t3 = new IconBtn(a, IconBtn.T_BOLT), t4 = new IconBtn(a, IconBtn.T_REFRESH);
        t1.setOnClickListener(v -> test(a, allLinks()));
        t2.setOnClickListener(v -> iconMenu(a, "↕", new int[]{IconBtn.T_SPEED, IconBtn.T_SHARE, IconBtn.T_PEN, IconBtn.T_LOG},
                new String[]{"کمترین ریل‌دیلی", "کمترین پینگ سرور", "نام", "پروتکل"},
                new Runnable[]{() -> sortBy(a, 0), () -> sortBy(a, 1), () -> sortBy(a, 2), () -> sortBy(a, 3)}));
        t3.setOnClickListener(v -> a.selectFastest());
        t4.setOnClickListener(v -> { t4.spin(); a.toast("…"); a.refreshSubs(true); });
        for (IconBtn b : new IconBtn[]{t1, t2, t3, t4}) { a.press(b); tr.addView(b, a.lp(-2, -2, 0, 10, 0, 10, 0)); }
        tools.addView(tr);
        progBox = new LinearLayout(a);
        ((LinearLayout) progBox).setOrientation(LinearLayout.VERTICAL);
        progTxt = a.tv("", 12, Th.a1(), true);
        progBar = new QuotaBar(a);
        ((LinearLayout) progBox).addView(progTxt, a.lp(-1, -2, 0, 8, 0, 0, 4));
        ((LinearLayout) progBox).addView(progBar);
        progBox.setVisibility(running ? View.VISIBLE : View.GONE);
        tools.addView(progBox);
        in.addView(tools);

        if (subs.length() == 0 && manual().isEmpty()) {
            LinearLayout e = a.card();
            e.setGravity(Gravity.CENTER_HORIZONTAL);
            IconBtn pl = new IconBtn(a, IconBtn.T_PLUS, 56);
            pl.setOnClickListener(v -> addMenu(a));
            e.addView(pl);
            in.addView(e);
        }

        SimpleDateFormat f = new SimpleDateFormat("MM/dd HH:mm", Locale.US);
        for (int i = 0; i < subs.length(); i++) {
            final JSONObject s = subs.optJSONObject(i);
            if (s != null) in.addView(subCard(a, s, f));
        }
        List<JSONObject> man = manual();
        if (!man.isEmpty()) in.addView(manualCard(a, man));
        return a.scroll(in);
    }

    static void sortBy(MainActivity a, int mode) { Store.putI("sort", mode); a.showTab(1); }

    private static View subCard(final MainActivity a, final JSONObject s, SimpleDateFormat f) {
        final String url = s.optString("url");
        final List<JSONObject> list = cfgs(url);
        final LinearLayout c = a.card();
        final boolean open = OPEN.contains(url);

        LinearLayout head = new LinearLayout(a);
        head.setGravity(Gravity.CENTER_VERTICAL);
        final TextView arrow = a.tv(open ? "▴" : "▾", 18, Th.a1(), true);
        head.addView(arrow, a.lp(-2, -2, 0, 0, 0, 10, 0));
        head.addView(a.tv(s.optString("name"), 16, MainActivity.TXT, true), a.lp(0, -2, 1, 0, 0, 6, 0));
        TextView badge = a.tv(String.valueOf(list.size()), 13, 0xFF001018, true);
        badge.setBackground(a.shape(Th.a1(), 0, 20));
        badge.setPadding(a.dp(10), a.dp(2), a.dp(10), a.dp(2));
        head.addView(badge);
        c.addView(head);

        View qv = a.quotaView(s);
        if (qv != null) c.addView(qv, a.lp(-1, -2, 0, 6, 0, 0, 2));
        long tm = s.optLong("time");
        String sub = tm == 0 ? "…" : f.format(new Date(tm));
        if (!s.optString("m").isEmpty()) sub += "  •  " + s.optString("m");
        if (url.toLowerCase(Locale.ROOT).startsWith("http://")) sub += "  •  HTTP ⚠";
        c.addView(a.tv(sub, 11, MainActivity.MUTED, false), a.lp(-1, -2, 0, 4, 0, 0, 0));
        if (!s.optString("e").isEmpty()) {
            TextView er = a.tv("⚠ " + s.optString("e"), 11, 0xFFFF9B9B, false);
            er.setOnClickListener(v -> Diag.showError(a, s.optString("e")));
            c.addView(er);
        }
        if (!s.optString("skip").isEmpty()) c.addView(a.tv("ℹ " + s.optString("skip"), 11, 0xFFFFD54F, false));

        LinearLayout acts = new LinearLayout(a);
        acts.setGravity(Gravity.CENTER);
        IconBtn b1 = new IconBtn(a, IconBtn.T_SPEED, 38), b2 = new IconBtn(a, IconBtn.T_REFRESH, 38), b3 = new IconBtn(a, IconBtn.T_QR, 38),
                b4 = new IconBtn(a, IconBtn.T_COPY, 38), b5 = new IconBtn(a, IconBtn.T_TRASH, 38);
        b1.setOnClickListener(v -> test(a, links(list)));
        b2.setOnClickListener(v -> { ((IconBtn) v).spin(); a.refreshSubs(true); });
        b3.setOnClickListener(v -> Qr.show(a, s.optString("name"), Mahsa.shareUrl(url)));
        b4.setOnClickListener(v -> a.copyText(Mahsa.shareUrl(url)));
        b5.setOnClickListener(v -> a.confirmDeleteSub(url, s.optString("name")));
        for (IconBtn b : new IconBtn[]{b1, b2, b3, b4, b5}) { a.press(b); acts.addView(b, a.lp(-2, -2, 0, 6, 0, 6, 0)); }
        c.addView(acts, a.lp(-1, -2, 0, 8, 0, 0, 0));

        final LinearLayout cont = new LinearLayout(a);
        cont.setOrientation(LinearLayout.VERTICAL);
        c.addView(cont, a.lp(-1, -2, 0, 8, 0, 0, 0));
        CONT.put(url, cont);
        if (open) fill(a, cont, list);

        head.setOnClickListener(v -> {
            if (OPEN.contains(url)) { OPEN.remove(url); cont.removeAllViews(); arrow.setText("▾"); }
            else { OPEN.add(url); arrow.setText("▴"); fill(a, cont, cfgs(url)); }
        });
        a.press(head);
        return c;
    }

    private static View manualCard(final MainActivity a, final List<JSONObject> list) {
        final LinearLayout c = a.card();
        final boolean open = OPEN.contains("");
        LinearLayout head = new LinearLayout(a);
        head.setGravity(Gravity.CENTER_VERTICAL);
        final TextView arrow = a.tv(open ? "▴" : "▾", 18, Th.a1(), true);
        head.addView(arrow, a.lp(-2, -2, 0, 0, 0, 10, 0));
        head.addView(a.tv("دستی", 16, MainActivity.TXT, true), a.lp(0, -2, 1, 0, 0, 6, 0));
        TextView badge = a.tv(String.valueOf(list.size()), 13, 0xFF001018, true);
        badge.setBackground(a.shape(Th.a1(), 0, 20));
        badge.setPadding(a.dp(10), a.dp(2), a.dp(10), a.dp(2));
        head.addView(badge);
        c.addView(head);
        LinearLayout acts = new LinearLayout(a);
        acts.setGravity(Gravity.CENTER);
        IconBtn b1 = new IconBtn(a, IconBtn.T_SPEED, 38);
        b1.setOnClickListener(v -> test(a, links(manual())));
        a.press(b1);
        acts.addView(b1);
        c.addView(acts, a.lp(-1, -2, 0, 8, 0, 0, 0));
        final LinearLayout cont = new LinearLayout(a);
        cont.setOrientation(LinearLayout.VERTICAL);
        c.addView(cont, a.lp(-1, -2, 0, 8, 0, 0, 0));
        CONT.put("", cont);
        if (open) fill(a, cont, list);
        head.setOnClickListener(v -> {
            if (OPEN.contains("")) { OPEN.remove(""); cont.removeAllViews(); arrow.setText("▾"); }
            else { OPEN.add(""); arrow.setText("▴"); fill(a, cont, manual()); }
        });
        a.press(head);
        return c;
    }

    /** ردیف‌های کانفیگ یک بخش (مرتب‌شده طبق انتخاب کاربر) */
    static void fill(final MainActivity a, LinearLayout cont, List<JSONObject> list) {
        final ScrollView ownerScroll = findScroll(cont);
        final int keepY = ownerScroll == null ? 0 : ownerScroll.getScrollY();
        final int keepX = ownerScroll == null ? 0 : ownerScroll.getScrollX();
        cont.removeAllViews();
        final int mode = Store.getI("sort", 0);
        List<JSONObject> sorted = new ArrayList<>(list);
        Collections.sort(sorted, (x, y) -> SpeedUi.compare(a, x.optString("link"), x.optString("name"), y.optString("link"), y.optString("name"), mode));
        String sel = Store.getS("sel", "");
        int idx = 0;
        for (JSONObject o : sorted) {
            final String link = o.optString("link"), name = o.optString("name");
            boolean on = link.equals(sel);
            LinearLayout row = new LinearLayout(a);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(a.dp(10), a.dp(8), a.dp(10), a.dp(8));
            row.setBackground(a.shape(on ? ((Th.a1() & 0xFFFFFF) | 0x33000000) : 0x1AFFFFFF, on ? Th.a1() : 0x1FFFFFFF, 14));
            IconBtn mb = new IconBtn(a, IconBtn.T_MORE, 34);
            mb.setOnClickListener(v -> configMenu(a, link, name));
            row.addView(mb, a.lp(-2, -2, 0, 0, 0, 8, 0));
            LinearLayout mid = new LinearLayout(a);
            mid.setOrientation(LinearLayout.VERTICAL);
            TextView nm = a.tv(name, 14, MainActivity.TXT, on);
            nm.setSingleLine(true); nm.setEllipsize(android.text.TextUtils.TruncateAt.END);
            mid.addView(nm);
            Cfg.Node n = Cfg.parse(link);
            mid.addView(a.tv(n == null ? "?" : n.proto.toUpperCase() + (n.g("net").isEmpty() || n.g("net").equals("tcp") ? "" : " · " + n.g("net")), 10, MainActivity.MUTED, false));
            row.addView(mid, a.lp(0, -2, 1, 0, 0, 8, 0));
            TextView pv = a.tv("", 11, MainActivity.MUTED, true);
            pv.setGravity(Gravity.CENTER);
            Long k1, k2;
            synchronized (a.tcp) { k1 = a.tcp.get(link); k2 = a.pg.get(link); }
            if (k1 != null) a.styled(pv, k2 == null ? -1 : k2, k1);
            a.tcpViews.put(link, pv);
            row.addView(pv);
            a.press(row);
            row.setOnClickListener(v -> {
                Store.putS("sel", link);
                a.toast(AbulixVpnService.state == 2 ? "✓ — برای اعمال، قطع و دوباره وصل شو" : "✓");
                a.showTab(1);
            });
            row.setOnLongClickListener(v -> { configMenu(a, link, name); return true; });
            cont.addView(row, a.lp(-1, -2, 0, 0, 0, 0, 6));
            if (Th.anim() && idx < 22) {
                row.setAlpha(0f);
                row.setTranslationY(a.dp(18));
                row.setScaleX(.97f);
                row.setScaleY(.97f);
                row.animate().alpha(1f).translationY(0).scaleX(1f).scaleY(1f)
                        .setStartDelay(Math.min(idx, 16) * 28L).setDuration(400)
                        .setInterpolator(new android.view.animation.OvershootInterpolator(1.05f)).start();
            }
            idx++;
        }
        if (ownerScroll != null) ownerScroll.post(() -> ownerScroll.scrollTo(keepX, keepY));
    }

    private static ScrollView findScroll(View view) {
        android.view.ViewParent parent = view.getParent();
        while (parent instanceof View) {
            if (parent instanceof ScrollView) return (ScrollView) parent;
            parent = parent.getParent();
        }
        return null;
    }

    static void configMenu(final MainActivity a, final String link, final String name) {
        iconMenu(a, name, new int[]{IconBtn.T_CHECK, IconBtn.T_SPEED, IconBtn.T_QR, IconBtn.T_COPY, IconBtn.T_TRASH},
                new String[]{"✓", "⚡", "QR", "⧉", "🗑"},
                new Runnable[]{
                        () -> { Store.putS("sel", link); a.showTab(1); },
                        () -> test(a, java.util.Collections.singletonList(link)),
                        () -> Qr.show(a, name, link),
                        () -> a.copyText(link),
                        () -> a.deleteConfig(link)});
    }

    // ---------------- تست سرعت داخل همین صفحه ----------------
    static void test(final MainActivity a, final List<String> list) {
        if (running) { a.toast("…"); return; }
        final List<String> links = new ArrayList<>(new java.util.LinkedHashSet<>(list));
        if (links.isEmpty()) { a.toast("کانفیگی برای تست نیست"); return; }
        running = true;
        final int total = links.size();
        a.runOnUiThread(() -> {
            if (progBox != null) progBox.setVisibility(View.VISIBLE);
            if (progTxt != null) progTxt.setText("0 / " + total);
            if (progBar != null) progBar.set(0f);
        });
        new Thread(() -> {
            final AtomicInteger done = new AtomicInteger(0), ok = new AtomicInteger(0);
            try {
                final BlockingQueue<Integer> ports = new LinkedBlockingQueue<>();
                for (int p = 10821; p <= 10826; p++) ports.add(p);
                int workers = Store.getB("batterySaver", true) ? 4 : 6;
                ExecutorService ex = Executors.newFixedThreadPool(workers);
                for (final String l : links) {
                    ex.execute(() -> {
                        Integer port = null;
                        long[] m = {-1, -1};
                        try {
                            port = ports.take();
                            m = Tester.measure(a, l, port);
                        } catch (InterruptedException ignored) {
                        } catch (Throwable t) { Diag.e("test: " + t); }
                        finally { if (port != null) ports.offer(port); }
                        synchronized (a.tcp) { a.pg.put(l, m[0]); a.tcp.put(l, m[1]); }
                        if (m[1] >= 0) ok.incrementAndGet();
                        final int n = done.incrementAndGet();
                        final long[] fm = m;
                        a.runOnUiThread(() -> {
                            TextView t = a.tcpViews.get(l);
                            if (t != null) a.styled(t, fm[0], fm[1]);
                            if (progTxt != null) progTxt.setText(n + " / " + total);
                            if (progBar != null) progBar.set(n / (float) total);
                        });
                    });
                }
                ex.shutdown();
                try {
                    if (!ex.awaitTermination(15, TimeUnit.MINUTES)) ex.shutdownNow();
                } catch (InterruptedException ignored) { ex.shutdownNow(); Thread.currentThread().interrupt(); }
            } catch (Throwable t) { Diag.e("test: " + t); }
            MainActivity.lastTestAt = System.currentTimeMillis();
            running = false;
            a.runOnUiThread(() -> {
                if (progTxt != null) progTxt.setText("✓ " + ok.get() + " / " + total);
                if (progBar != null) progBar.set(1f);
                for (Map.Entry<String, LinearLayout> e : new ArrayList<>(CONT.entrySet()))   // مرتب‌سازی دوباره‌ی بخش‌های باز
                    fill(a, e.getValue(), e.getKey().isEmpty() ? manual() : cfgs(e.getKey()));
            });
        }, "abulix-test").start();
    }
}
