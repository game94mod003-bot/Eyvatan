package com.abulix.vpn;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/** تب «پروکسی»: اشتراک‌گذاری VPN گوشی با کامپیوتر/گوشی دیگر + لاگ زنده و آمار ۶۰ ثانیه‌ی اخیر */
final class ProxyUi {
    /** نمودار دو خطه‌ی ۶۰ ثانیه‌ی اخیر */
    static final class Graph extends View {
        final float[] up = new float[60], dn = new float[60];
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Graph(Context c) { super(c); }
        @Override protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            float max = 1024;
            for (int i = 0; i < 60; i++) max = Math.max(max, Math.max(up[i], dn[i]));
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1); p.setColor(0x22FFFFFF);
            for (int i = 1; i < 4; i++) c.drawLine(0, h * i / 4f, w, h * i / 4f, p);
            line(c, dn, max, Th.a1(), w, h);
            line(c, up, max, Th.a2(), w, h);
        }
        private void line(Canvas c, float[] d, float max, int col, int w, int h) {
            Path l = new Path(), f = new Path();
            for (int i = 0; i < 60; i++) {
                float x = i * (w / 59f), y = h - 6 - (d[i] / max) * (h - 12);
                if (i == 0) { l.moveTo(x, y); f.moveTo(x, h); f.lineTo(x, y); } else { l.lineTo(x, y); f.lineTo(x, y); }
            }
            f.lineTo(w, h); f.close();
            p.setStyle(Paint.Style.FILL); p.setShader(new LinearGradient(0, 0, 0, h, (col & 0xFFFFFF) | 0x66000000, 0, Shader.TileMode.CLAMP));
            c.drawPath(f, p); p.setShader(null);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(3); p.setColor(col);
            c.drawPath(l, p);
        }
    }

    static final int[] PORTS = {8888, 8080, 1080, 3128, 9090};

    /** کارت‌ها را به `in` اضافه می‌کند و تابع بروزرسانی زنده را برمی‌گرداند */
    static Runnable build(final MainActivity a, LinearLayout in) {
        // ---------- کارت اصلی ----------
        LinearLayout c = a.card();
        c.addView(a.tv("📡 پروکسی — اشتراک‌گذاری VPN", 15, Th.a1(), true));
        c.addView(a.tv("با روشن کردن این گزینه، کامپیوتر یا گوشی دیگری که به همین وای‌فای/هات‌اسپات وصل است می‌تواند بدون هیچ فیلترشکنی، از VPN این گوشی استفاده کند.", 12, MainActivity.MUTED, false), a.lp(-1, -2, 0, 4, 0, 0, 6));
        final Switch[] swr = new Switch[1];
        swr[0] = a.sw("روشن کردن پروکسی اشتراکی", "", "share", false, () -> {
            boolean on = Store.getB("share", false);
            if (on) {
                if (AbulixVpnService.state != 2) { a.toast("اول به VPN وصل شو؛ بعد پروکسی روشن می‌شود"); Store.putB("share", false); swr[0].setChecked(false); return; }
                String e = start(a);
                if (e != null) { a.toast(e); Store.putB("share", false); swr[0].setChecked(false); }
            } else ShareProxy.stop();
        });
        c.addView(swr[0]);

        LinearLayout opts = new LinearLayout(a);
        final TextView portBtn = a.ghost("", null);
        portBtn.setText("پورت: " + Store.getI("sharePort", 8888));
        portBtn.setOnClickListener(v -> {
            int cur = Store.getI("sharePort", 8888), k = 0;
            for (int i = 0; i < PORTS.length; i++) if (PORTS[i] == cur) k = i;
            int nx = PORTS[(k + 1) % PORTS.length];
            Store.putI("sharePort", nx);
            portBtn.setText("پورت: " + nx);
            if (Store.getB("share", false) && AbulixVpnService.state == 2) { String e = start(a); if (e != null) a.toast(e); }
        });
        opts.addView(portBtn, a.lp(0, -2, 1, 0, 0, 4, 0));
        final TextView authBtn = a.ghost("", null);
        authBtn.setOnClickListener(v -> {
            boolean on = !Store.getB("shareAuth", false);
            Store.putB("shareAuth", on);
            if (on && Store.getS("sharePass", "").isEmpty()) Store.putS("sharePass", randomPass());
            authBtn.setText(on ? "رمز: روشن" : "رمز: خاموش");
            if (Store.getB("share", false) && AbulixVpnService.state == 2) { String e = start(a); if (e != null) a.toast(e); }
        });
        authBtn.setText(Store.getB("shareAuth", false) ? "رمز: روشن" : "رمز: خاموش");
        opts.addView(authBtn, a.lp(0, -2, 1, 4, 0, 0, 0));
        c.addView(opts, a.lp(-1, -2, 0, 4, 0, 0, 6));

        final TextView status = a.tv("", 13, MainActivity.TXT, true);
        c.addView(status, a.lp(-1, -2, 0, 4, 0, 0, 4));
        final LinearLayout addrBox = new LinearLayout(a);
        addrBox.setOrientation(LinearLayout.VERTICAL);
        c.addView(addrBox);
        final TextView authInfo = a.tv("", 12, 0xFFFFD54F, false);
        c.addView(authInfo, a.lp(-1, -2, 0, 4, 0, 0, 0));
        in.addView(c);

        // ---------- راهنما ----------
        LinearLayout hc = a.card();
        hc.addView(a.tv("چطور در کامپیوتر استفاده کنم؟", 14, Th.a1(), true));
        hc.addView(a.tv("۱) گوشی و کامپیوتر به یک وای‌فای (یا هات‌اسپات گوشی) وصل باشند.\n"
                + "۲) اول در ابولیکس به VPN وصل شو، بعد «پروکسی اشتراکی» را روشن کن.\n"
                + "۳) ویندوز: Settings ← Network ← Proxy ← Manual proxy setup ← آدرس IP و پورت بالا را بزن.\n"
                + "    مک: System Settings ← Network ← Details ← Proxies ← Web Proxy (HTTP) و SOCKS.\n"
                + "    مرورگر: افزونه‌ی SwitchyOmega با SOCKS5 یا HTTP؛ ترمینال: curl -x http://IP:PORT https://example.com\n"
                + "۴) کار تمام است؛ کامپیوتر از VPN گوشی استفاده می‌کند و لازم نیست چیزی نصب کنی.\n\n"
                + "⚠️ تا وقتی روشن است باتری و اینترنت گوشی مصرف می‌شود. برای شبکه‌ی عمومی حتماً «رمز» را روشن کن.", 12, MainActivity.TXT, false), a.lp(-1, -2, 0, 6, 0, 0, 0));
        in.addView(hc);

        // ---------- آمار زنده ----------
        LinearLayout lc = a.card();
        lc.addView(a.tv("ترافیک ۶۰ ثانیه‌ی اخیر", 14, MainActivity.MUTED, false));
        final Graph g = new Graph(a);
        lc.addView(g, a.lp(-1, 150, 0, 0, 8, 0, 8));
        final TextView l60 = a.tv("", 14, MainActivity.TXT, true);
        lc.addView(l60);
        final TextView tot = a.tv("", 12, MainActivity.MUTED, false);
        lc.addView(tot, a.lp(-1, -2, 0, 4, 0, 0, 0));
        in.addView(lc);

        // ---------- کلاینت‌ها ----------
        LinearLayout cc = a.card();
        cc.addView(a.tv("دستگاه‌های وصل‌شده", 14, Th.a1(), true));
        final LinearLayout clientBox = new LinearLayout(a);
        clientBox.setOrientation(LinearLayout.VERTICAL);
        cc.addView(clientBox, a.lp(-1, -2, 0, 4, 0, 0, 0));
        in.addView(cc);

        // ---------- لاگ ----------
        LinearLayout gc = a.card();
        gc.addView(a.tv("لاگ زنده (چه چیزی به پروکسی وصل شد)", 14, Th.a1(), true));
        final TextView log = a.tv("", 11, MainActivity.TXT, false);
        log.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        log.setTextIsSelectable(true);
        gc.addView(log, a.lp(-1, -2, 0, 6, 0, 0, 0));
        in.addView(gc);

        final String[] lastAddr = {""};
        final SimpleDateFormat tf = new SimpleDateFormat("HH:mm:ss", Locale.US);
        return () -> {
            boolean run = ShareProxy.running;
            List<String> ips = ShareProxy.localIps();
            String key = run + "|" + ShareProxy.port + "|" + ips + "|" + ShareProxy.user + ShareProxy.pass;
            if (!key.equals(lastAddr[0])) {
                lastAddr[0] = key;
                addrBox.removeAllViews();
                if (run) {
                    if (ips.isEmpty()) addrBox.addView(a.tv("آدرس IP گوشی پیدا نشد؛ به وای‌فای یا هات‌اسپات وصل باش.", 12, 0xFFFF9B9B, false));
                    for (final String ip : ips) {
                        LinearLayout r = new LinearLayout(a);
                        r.setGravity(Gravity.CENTER_VERTICAL);
                        TextView t = a.tv(ip + ":" + ShareProxy.port, 18, Th.a1(), true);
                        t.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
                        r.addView(t, a.lp(0, -2, 1, 0, 0, 6, 0));
                        r.addView(a.ghost("کپی", v -> { a.copyText(ip + ":" + ShareProxy.port); a.toast("کپی شد"); }));
                        addrBox.addView(r, a.lp(-1, -2, 0, 2, 0, 0, 2));
                    }
                }
                authInfo.setText(run && !ShareProxy.user.isEmpty() ? "نام کاربری: " + ShareProxy.user + "     رمز: " + ShareProxy.pass : "");
            }
            status.setText(run ? "● روشن است (HTTP و SOCKS5 روی یک پورت)" : AbulixVpnService.state == 2 ? "○ خاموش" : "○ خاموش — اول به VPN وصل شو");
            status.setTextColor(run ? Th.a1() : MainActivity.MUTED);

            ShareProxy.last60(g.up, g.dn);
            g.invalidate();
            double su = 0, sd = 0;
            for (int i = 0; i < 60; i++) { su += g.up[i]; sd += g.dn[i]; }
            l60.setText("↓ " + MainActivity.fmt(sd) + "     ↑ " + MainActivity.fmt(su));
            tot.setText("از شروع: ↓ " + MainActivity.fmt(ShareProxy.totDn.get()) + "   ↑ " + MainActivity.fmt(ShareProxy.totUp.get())
                    + "   •   اتصال فعال: " + ShareProxy.active.get() + "   •   کل اتصال‌ها: " + ShareProxy.totConns.get());

            clientBox.removeAllViews();
            List<ShareProxy.Client> cl = new ArrayList<>(ShareProxy.CLIENTS.values());
            Collections.sort(cl, (x, y) -> Long.compare(y.last, x.last));
            if (cl.isEmpty()) clientBox.addView(a.tv(run ? "هنوز دستگاهی وصل نشده." : "—", 12, MainActivity.MUTED, false));
            long now = System.currentTimeMillis();
            for (ShareProxy.Client k : cl) {
                boolean live = now - k.last < 15000;
                TextView t = a.tv((live ? "● " : "○ ") + k.ip + "    ↓ " + MainActivity.fmt(k.dn.get()) + "  ↑ " + MainActivity.fmt(k.up.get()) + "   (" + k.conns.get() + " اتصال)", 12, live ? Th.a1() : MainActivity.MUTED, false);
                clientBox.addView(t, a.lp(-1, -2, 0, 2, 0, 0, 2));
            }

            StringBuilder sb = new StringBuilder();
            synchronized (ShareProxy.EV) {
                int from = Math.max(0, ShareProxy.EV.size() - 40);
                for (int i = ShareProxy.EV.size() - 1; i >= from; i--) {
                    ShareProxy.Ev e = ShareProxy.EV.get(i);
                    sb.append(tf.format(new Date(e.t))).append("  ").append(e.client).append(" → ").append(e.target).append("   ").append(e.status).append('\n');
                }
            }
            log.setText(sb.length() == 0 ? "هنوز چیزی ثبت نشده." : sb.toString().trim());
        };
    }

    static String start(Context ctx) {
        boolean auth = Store.getB("shareAuth", false);
        if (auth && Store.getS("sharePass", "").isEmpty()) Store.putS("sharePass", randomPass());
        return ShareProxy.start(ctx, Store.getI("sharePort", 8888), auth ? Store.getS("shareUser", "abulix") : "", auth ? Store.getS("sharePass", "") : "");
    }

    static String randomPass() {
        String al = "abcdefghjkmnpqrstuvwxyz23456789";
        Random r = new Random(); StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 8; i++) sb.append(al.charAt(r.nextInt(al.length())));
        return sb.toString();
    }
}
