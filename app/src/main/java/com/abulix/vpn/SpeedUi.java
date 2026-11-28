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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/** تست سرعت: برای هر کانفیگ هم «پینگ» (TCP تا سرور) و هم «ریل دیلی» (درخواست واقعی از داخل کانفیگ)؛ برای کانفیگ وصل‌شده سرعت دانلود هم */
final class SpeedUi {
    private static volatile boolean running = false;

    static final class Item { String link, name; Cfg.Node node; TextView res; }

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
        box.addView(a.tv("ریل دیلی = زمان واقعی یک درخواست از داخل کانفیگ (عدد اصلی، معمولاً ۲۰۰ تا ۸۰۰ در ایران)  •  پینگ = فقط تا اولین نقطه‌ی مسیر (مثلاً سرور کلودفلر) و همیشه کمتر است", 11, MainActivity.MUTED, false), a.lp(-1, -2, 0, 0, 4, 0, 8));

        final TextView cur = a.tv("", 13, MainActivity.TXT, false);
        cur.setLineSpacing(a.dp(2), 1f);
        box.addView(cur, a.lp(-1, -2, 0, 0, 0, 0, 6));
        final TextView prog = a.tv("", 12, Th.a1(), true);
        box.addView(prog, a.lp(-1, -2, 0, 0, 0, 0, 4));
        final QuotaBar bar = new QuotaBar(a);
        box.addView(bar, a.lp(-1, -2, 0, 0, 0, 0, 8));

        final LinearLayout list = new LinearLayout(a);
        list.setOrientation(LinearLayout.VERTICAL);
        ScrollView sv = new ScrollView(a);
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(list);
        box.addView(sv, new LinearLayout.LayoutParams(-1, a.dp(330)));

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

        final List<Item> items = new ArrayList<>();
        final Runnable[] start = new Runnable[1];
        start[0] = () -> run(a, d, cur, prog, bar, list, items);
        again.setOnClickListener(v -> start[0].run());
        best.setOnClickListener(v -> { a.selectFastest(); });
        try { d.show(); } catch (Throwable t) { return; }
        if (autoStart) start[0].run();
    }

    private static void run(final MainActivity a, final Dialog d, final TextView cur, final TextView prog, final QuotaBar bar,
                            final LinearLayout list, final List<Item> items) {
        if (running) { a.toast("تست در حال انجام است…"); return; }
        running = true;
        final JSONArray cf = Store.getA("cfgs");
        items.clear();
        list.removeAllViews();
        for (int i = 0; i < cf.length(); i++) {
            JSONObject o = cf.optJSONObject(i);
            if (o == null) continue;
            Item it = new Item();
            it.link = o.optString("link"); it.name = o.optString("name"); it.node = Cfg.parse(it.link);
            if (it.node == null) continue;
            LinearLayout row = new LinearLayout(a);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(a.dp(10), a.dp(8), a.dp(10), a.dp(8));
            row.setBackground(a.shape(0x1AFFFFFF, 0x1FFFFFFF, 12));
            TextView nm = a.tv(it.name, 13, MainActivity.TXT, false);
            nm.setSingleLine(true); nm.setEllipsize(android.text.TextUtils.TruncateAt.END);
            row.addView(nm, a.lp(0, -2, 1, 0, 0, 8, 0));
            it.res = a.tv("…", 11, MainActivity.MUTED, true);
            row.addView(it.res);
            final String link = it.link;
            row.setOnClickListener(v -> { Store.putS("sel", link); a.toast("انتخاب شد" + (AbulixVpnService.state == 2 ? " — برای اعمال، قطع و دوباره وصل شو" : "")); });
            list.addView(row, a.lp(-1, -2, 0, 0, 0, 0, 5));
            items.add(it);
        }
        final int total = items.size();
        final boolean connected = AbulixVpnService.state == 2;
        cur.setText(connected ? "کانفیگ فعلی: در حال تست…" : "برای تست سرعت دانلود، اول به یک کانفیگ وصل شو.");
        prog.setText(total == 0 ? "کانفیگی برای تست وجود ندارد." : "0 / " + total);
        bar.set(0f);

        new Thread(() -> {
            try {
                if (connected) {
                    final long real = Net.ping();
                    a.runOnUiThread(() -> cur.setText("کانفیگ فعلی\nریل دیلی: " + (real < 0 ? "ناموفق" : real + " ms") + "\nسرعت دانلود: در حال اندازه‌گیری…"));
                    final double mbps = Net.speedMbps(Net.socks(), 1_500_000, 8000);
                    a.runOnUiThread(() -> cur.setText("کانفیگ فعلی\nریل دیلی: " + (real < 0 ? "ناموفق" : real + " ms")
                            + "\nسرعت دانلود: " + (mbps < 0 ? "ناموفق" : String.format(java.util.Locale.US, "%.1f Mbps", mbps))));
                }
                final AtomicInteger done = new AtomicInteger(0);
                final BlockingQueue<Integer> ports = new LinkedBlockingQueue<>();
                for (int p = 10821; p <= 10826; p++) ports.add(p);
                ExecutorService ex = Executors.newFixedThreadPool(6);
                for (final Item it : items) {
                    ex.execute(() -> {
                        Integer port = null;
                        try {
                            port = ports.take();
                            final long pg = it.node.udp() ? -2 : Net.tcpPing(it.node.host, it.node.port);
                            final long real = Tester.real(a, it.link, port);
                            synchronized (a.tcp) { a.tcp.put(it.link, real); a.pg.put(it.link, pg); }
                            final int n = done.incrementAndGet();
                            a.runOnUiThread(() -> {
                                a.styled(it.res, pg, real);
                                prog.setText(n + " / " + total);
                                bar.set(n / (float) Math.max(1, total));
                                TextView t = a.tcpViews.get(it.link);
                                if (t != null) a.styled(t, pg, real);
                            });
                        } catch (InterruptedException ignored) {
                        } catch (Throwable t) {
                            done.incrementAndGet();
                        } finally { if (port != null) ports.offer(port); }
                    });
                }
                ex.shutdown();
                try { ex.awaitTermination(15, TimeUnit.MINUTES); } catch (InterruptedException ignored) { }
                a.runOnUiThread(() -> {
                    prog.setText("تمام شد ✓  (" + total + " کانفیگ)  — روی هر کدام بزنی انتخاب می‌شود");
                    bar.set(1f);
                    sortRows(a, list, items);
                });
            } catch (Throwable t) {
                a.runOnUiThread(() -> prog.setText("خطا در تست"));
            } finally { running = false; }
        }, "abulix-speed").start();
    }

    /** مرتب‌سازی نتیجه‌ها: بهترین ریل دیلی اول، ناموفق‌ها آخر */
    private static void sortRows(final MainActivity a, LinearLayout list, List<Item> items) {
        final Map<Item, Long> key = new HashMap<>();
        for (Item it : items) { Long r; synchronized (a.tcp) { r = a.tcp.get(it.link); } key.put(it, r == null || r < 0 ? Long.MAX_VALUE : r); }
        List<Item> sorted = new ArrayList<>(items);
        Collections.sort(sorted, (x, y) -> Long.compare(key.get(x), key.get(y)));
        List<View> rows = new ArrayList<>();
        for (Item it : sorted) rows.add((View) it.res.getParent());
        list.removeAllViews();
        for (View r : rows) list.addView(r, a.lp(-1, -2, 0, 0, 0, 0, 5));
    }
}
