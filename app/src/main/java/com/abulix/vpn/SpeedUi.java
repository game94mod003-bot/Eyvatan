package com.abulix.vpn;

import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/** تست سرعت: برای هر کانفیگ «پینگ» و «ریل دیلی» از داخل خود کانفیگ؛ برای کانفیگ وصل‌شده سرعت دانلود هم */
final class SpeedUi {
    private static volatile boolean running = false;
    static final String[] SORTS = {"ریل دیلی", "پینگ", "نام", "پروتکل"};

    static final class Item { String link, name, proto; TextView res; View row; }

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

    static void show(final MainActivity a, boolean autoStart) {
        final Dialog d;
        try { d = new Dialog(a); d.requestWindowFeature(Window.FEATURE_NO_TITLE); } catch (Throwable t) { return; }

        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        box.setPadding(a.dp(16), a.dp(16), a.dp(16), a.dp(12));
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{Th.bg2(), Th.bg1()});
        bg.setCornerRadius(a.dp(22)); bg.setStroke(a.dp(1), Th.a1());
        box.setBackground(bg);

        box.addView(a.tv("⚡ تست سرعت", 19, Th.a1(), true));
        box.addView(a.tv("ریل دیلی = زمان واقعی باز شدن یک سایت از داخل کانفیگ (عدد اصلی)  •  پینگ = یک رفت‌وبرگشت ساده از داخل کانفیگ", 11, MainActivity.MUTED, false), a.lp(-1, -2, 0, 0, 4, 0, 8));

        final TextView cur = a.tv("", 13, MainActivity.TXT, false);
        cur.setLineSpacing(a.dp(2), 1f);
        box.addView(cur, a.lp(-1, -2, 0, 0, 0, 0, 6));
        final TextView prog = a.tv("", 12, Th.a1(), true);
        box.addView(prog, a.lp(-1, -2, 0, 0, 0, 0, 4));
        final QuotaBar bar = new QuotaBar(a);
        box.addView(bar, a.lp(-1, -2, 0, 0, 0, 0, 8));

        // ۴ نوع مرتب‌سازی
        final List<Item> items = new ArrayList<>();
        final LinearLayout list = new LinearLayout(a);
        list.setOrientation(LinearLayout.VERTICAL);
        final LinearLayout chips = new LinearLayout(a);
        final TextView[] ch = new TextView[4];
        for (int i = 0; i < 4; i++) {
            final int k = i;
            ch[i] = a.ghost(SORTS[i], null);
            ch[i].setTextSize(12);
            ch[i].setPadding(a.dp(8), a.dp(6), a.dp(8), a.dp(6));
            ch[i].setOnClickListener(v -> { Store.putI("sort", k); paintChips(a, ch); sortRows(a, list, items); });
            chips.addView(ch[i], a.lp(0, -2, 1, i == 0 ? 0 : 3, 0, i == 3 ? 0 : 3, 0));
        }
        paintChips(a, ch);
        box.addView(a.tv("مرتب‌سازی", 11, MainActivity.MUTED, false), a.lp(-1, -2, 0, 0, 0, 0, 3));
        box.addView(chips, a.lp(-1, -2, 0, 0, 0, 0, 8));

        ScrollView sv = new ScrollView(a);
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(list);
        box.addView(sv, new LinearLayout.LayoutParams(-1, a.dp(300)));

        LinearLayout btns = new LinearLayout(a);
        final TextView again = a.btn("شروع دوباره", null);
        final TextView best = a.ghost("انتخاب سریع‌ترین", null);
        TextView close = a.ghost("بستن", v -> d.dismiss());
        btns.addView(again, a.lp(0, -2, 1, 0, 0, 4, 0));
        btns.addView(best, a.lp(0, -2, 1, 4, 0, 4, 0));
        btns.addView(close, a.lp(-2, -2, 0, 4, 0, 0, 0));
        box.addView(btns, a.lp(-1, -2, 0, 8, 0, 0, 0));

        d.setContentView(box);
        if (d.getWindow() != null) {
            d.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            d.getWindow().setLayout((int) (a.getResources().getDisplayMetrics().widthPixels * 0.94f), -2);
            d.getWindow().setGravity(Gravity.CENTER);
        }
        box.setScaleX(0.9f); box.setScaleY(0.9f); box.setAlpha(0f);
        box.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(260).start();

        final Runnable start = () -> run(a, d, cur, prog, bar, list, items);
        again.setOnClickListener(v -> start.run());
        best.setOnClickListener(v -> a.selectFastest());
        try { d.show(); } catch (Throwable t) { return; }
        if (autoStart) start.run();
    }

    private static void paintChips(MainActivity a, TextView[] ch) {
        int sel = Store.getI("sort", 0);
        for (int i = 0; i < ch.length; i++) {
            boolean on = i == sel;
            ch[i].setTextColor(on ? 0xFF001018 : Th.a1());
            ch[i].setBackground(on ? a.shape(Th.a1(), 0, 12) : a.shape(0x00000000, Th.a1(), 12));
        }
    }

    private static void run(final MainActivity a, final Dialog d, final TextView cur, final TextView prog, final QuotaBar bar,
                            final LinearLayout list, final List<Item> items) {
        if (running) { a.toast("تست در حال انجام است…"); return; }
        final JSONArray cf = Store.getA("cfgs");
        items.clear();
        list.removeAllViews();
        int bad = 0;
        for (int i = 0; i < cf.length(); i++) {
            JSONObject o = cf.optJSONObject(i);
            if (o == null) continue;
            Item it = new Item();
            it.link = o.optString("link"); it.name = o.optString("name"); Cfg.Node nd = Cfg.parse(it.link);
            if (nd == null) { bad++; continue; }
            it.proto = nd.proto;
            LinearLayout row = new LinearLayout(a);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(a.dp(10), a.dp(8), a.dp(10), a.dp(8));
            row.setBackground(a.shape(0x1AFFFFFF, 0x1FFFFFFF, 12));
            LinearLayout nmBox = new LinearLayout(a);
            nmBox.setOrientation(LinearLayout.VERTICAL);
            TextView nm = a.tv(it.name, 13, MainActivity.TXT, false);
            nm.setSingleLine(true); nm.setEllipsize(android.text.TextUtils.TruncateAt.END);
            nmBox.addView(nm);
            nmBox.addView(a.tv(it.proto.toUpperCase(), 10, MainActivity.MUTED, false));
            row.addView(nmBox, a.lp(0, -2, 1, 0, 0, 8, 0));
            it.res = a.tv("…", 11, MainActivity.MUTED, true);
            it.res.setGravity(Gravity.CENTER);
            row.addView(it.res);
            it.row = row;
            final String link = it.link;
            row.setOnClickListener(v -> { Store.putS("sel", link); a.toast("انتخاب شد" + (AbulixVpnService.state == 2 ? " — برای اعمال، قطع و دوباره وصل شو" : "")); });
            a.press(row);
            list.addView(row, a.lp(-1, -2, 0, 0, 0, 0, 5));
            items.add(it);
        }
        final int total = items.size();
        final int invalid = bad;
        if (total == 0) {
            cur.setText("");
            prog.setText(cf.length() == 0 ? "هنوز کانفیگی نداری. اول در تب «اشتراک» یک لینک اشتراک اضافه کن."
                    : "هیچ کانفیگ قابل‌تستی پیدا نشد (" + invalid + " کانفیگ نامعتبر). اشتراک را دوباره بروزرسانی کن.");
            bar.set(0f);
            return;
        }
        running = true;
        final boolean connected = AbulixVpnService.state == 2;
        cur.setText(connected ? "کانفیگ فعلی: در حال تست…" : "برای دیدن سرعت دانلود، به یک کانفیگ وصل شو.");
        prog.setText("0 / " + total);
        bar.set(0f);

        new Thread(() -> {
            try {
                if (connected) {
                    final long real = Net.ping(), pg = Net.tunnelPing(Net.socks(), 5000);
                    a.runOnUiThread(() -> cur.setText("کانفیگ فعلی\nپینگ: " + (pg < 0 ? "ناموفق" : pg + " ms") + "   •   ریل دیلی: " + (real < 0 ? "ناموفق" : real + " ms") + "\nسرعت دانلود: در حال اندازه‌گیری…"));
                    final double mbps = Net.speedMbps(Net.socks(), 1_500_000, 8000);
                    a.runOnUiThread(() -> cur.setText("کانفیگ فعلی\nپینگ: " + (pg < 0 ? "ناموفق" : pg + " ms") + "   •   ریل دیلی: " + (real < 0 ? "ناموفق" : real + " ms")
                            + "\nسرعت دانلود: " + (mbps < 0 ? "ناموفق" : String.format(java.util.Locale.US, "%.1f Mbps", mbps))));
                }
                final AtomicInteger done = new AtomicInteger(0), okc = new AtomicInteger(0);
                final BlockingQueue<Integer> ports = new LinkedBlockingQueue<>();
                for (int p = 10821; p <= 10826; p++) ports.add(p);
                ExecutorService ex = Executors.newFixedThreadPool(6);
                for (final Item it : items) {
                    ex.execute(() -> {
                        Integer port = null;
                        try {
                            port = ports.take();
                            final long[] m = Tester.measure(a, it.link, port);
                            synchronized (a.tcp) { a.pg.put(it.link, m[0]); a.tcp.put(it.link, m[1]); }
                            if (m[1] >= 0) okc.incrementAndGet();
                            final int n = done.incrementAndGet();
                            final String err = m[1] < 0 ? Tester.ERR.get(it.link) : null;
                            a.runOnUiThread(() -> {
                                a.styled(it.res, m[0], m[1]);
                                if (err != null) it.res.append("\n" + (err.length() > 22 ? err.substring(0, 22) + "…" : err));
                                prog.setText(n + " / " + total);
                                bar.set(n / (float) Math.max(1, total));
                                TextView t = a.tcpViews.get(it.link);
                                if (t != null) a.styled(t, m[0], m[1]);
                            });
                        } catch (InterruptedException ignored) {
                        } catch (Throwable t) {
                            done.incrementAndGet();
                        } finally { if (port != null) ports.offer(port); }
                    });
                }
                ex.shutdown();
                try { ex.awaitTermination(15, TimeUnit.MINUTES); } catch (InterruptedException ignored) { }
                MainActivity.lastTestAt = System.currentTimeMillis();
                a.runOnUiThread(() -> {
                    prog.setText("تمام شد ✓   " + okc.get() + " از " + total + " کانفیگ کار می‌کند" + (invalid > 0 ? "   (" + invalid + " نامعتبر)" : "") + " — روی هر کدام بزنی انتخاب می‌شود");
                    bar.set(1f);
                    sortRows(a, list, items);
                });
            } catch (Throwable t) {
                a.runOnUiThread(() -> prog.setText("خطا در تست: " + Net.why(new Exception(String.valueOf(t)))));
            } finally { running = false; }
        }, "abulix-speed").start();
    }

    /** مرتب‌سازی ردیف‌ها طبق انتخاب کاربر (۴ حالت) */
    private static void sortRows(final MainActivity a, LinearLayout list, List<Item> items) {
        final int mode = Store.getI("sort", 0);
        List<Item> sorted = new ArrayList<>(items);
        Collections.sort(sorted, (x, y) -> compare(a, x.link, x.name, y.link, y.name, mode));
        list.removeAllViews();
        for (Item it : sorted) {
            list.addView(it.row, a.lp(-1, -2, 0, 0, 0, 0, 5));
            if (Th.anim()) { it.row.setAlpha(0f); it.row.animate().alpha(1f).setDuration(220).start(); }
        }
    }
}
