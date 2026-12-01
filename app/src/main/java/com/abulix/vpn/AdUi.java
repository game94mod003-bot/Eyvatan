package com.abulix.vpn;

import android.app.Dialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.Random;
import java.util.concurrent.atomic.AtomicBoolean;

/** تبلیغ هنگام قطع اتصال؛ دکمه‌ی «رد کردن» بعد از ۳ ثانیه فعال می‌شود و تبلیغ فقط با زدن همین دکمه بسته می‌شود */
final class AdUi {
    static final String CHANNEL = "Abulixpanel";
    static final int LAUNCH_MS = 3000, ACTION_MS = 3000;

    /** {عنوان، متن، هشدار} — برای اضافه کردن تبلیغ جدید فقط یک ردیف اینجا اضافه کن */
    static final String[][] ADS = {
            {"کانفیگ برای این برنامه نداری؟",
                    "می‌خوای کانفیگ پرسرعت و همچنین ارزون‌تر داشته باشی؟ به کانال تلگرامی زیر مراجعه کن:\n@" + CHANNEL,
                    "⚠️ تلگرام در ایران فیلتره؛ حتماً با فیلترشکن وارد تلگرام شو."},
            {"حمایت از سازنده",
                    "این برنامه توسط کانال تلگرامی ابولیکس ساخته شده. حتماً برای حمایت از سازنده، در این کانال عضو شوید:\n@" + CHANNEL,
                    "⚠️ تلگرام در ایران فیلتره؛ حتماً با فیلترشکن وارد تلگرام شو."}
    };

    static void openChannel(android.app.Activity a) {
        try { a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("tg://resolve?domain=" + CHANNEL))); return; }
        catch (Throwable ignored) { }
        try { a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/" + CHANNEL))); }
        catch (Throwable ignored) { }
    }

    /** onDisconnect وقتی اجرا می‌شود که تبلیغ تمام شد یا رد شد */
    /** skipMs: بعد از این مدت دکمه‌ی «رد کردن» فعال می‌شود؛ تبلیغ فقط با زدن همان بسته می‌شود. onDisconnect می‌تواند null باشد */
    static void show(final MainActivity a, final int skipMs, final Runnable onDisconnect) {
        final AtomicBoolean done = new AtomicBoolean(false);
        final Dialog d;
        try {
            d = new Dialog(a);
            d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        } catch (Throwable t) { if (onDisconnect != null) onDisconnect.run(); return; }
        final String[] ad = ADS[new Random().nextInt(ADS.length)];

        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        box.setPadding(a.dp(20), a.dp(20), a.dp(20), a.dp(16));
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{Th.bg2(), Th.bg1()});
        bg.setCornerRadius(a.dp(22)); bg.setStroke(a.dp(1), Th.a1());
        box.setBackground(bg);

        TextView ttl = a.tv(ad[0], 18, Th.a1(), true);
        box.addView(ttl);
        TextView body = a.tv(ad[1], 14, MainActivity.TXT, false);
        body.setLineSpacing(a.dp(3), 1f);
        box.addView(body, a.lp(-1, -2, 0, 0, 10, 0, 0));
        box.addView(a.tv(ad[2], 12, 0xFFFFD54F, false), a.lp(-1, -2, 0, 0, 10, 0, 12));

        final QuotaBar bar = new QuotaBar(a);
        bar.set(0f);
        box.addView(bar, a.lp(-1, -2, 0, 0, 0, 0, 12));

        LinearLayout row = new LinearLayout(a);
        TextView join = a.btn("ورود به کانال", v -> {
            if (!done.compareAndSet(false, true)) return;
            try { d.dismiss(); } catch (Throwable ignored) { }
            openChannel(a);
            a.toast("تلگرام باز شد (در ایران برای تلگرام فیلترشکن لازم است)");
        });
        final TextView skip = a.ghost("رد کردن (3)", null);
        skip.setAlpha(0.45f);
        row.addView(join, a.lp(0, -2, 1, 0, 0, 6, 0));
        row.addView(skip, a.lp(-2, -2, 0, 6, 0, 0, 0));
        box.addView(row);

        d.setContentView(box);
        d.setCancelable(false);
        if (d.getWindow() != null) {
            d.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            d.getWindow().setLayout((int) (a.getResources().getDisplayMetrics().widthPixels * 0.9f), -2);
            d.getWindow().setGravity(Gravity.CENTER);
        }

        final Handler h = new Handler(Looper.getMainLooper());
        final long t0 = System.currentTimeMillis();
        final Runnable finish = () -> {
            if (!done.compareAndSet(false, true)) return;
            try { d.dismiss(); } catch (Throwable ignored) { }
            if (onDisconnect != null) onDisconnect.run();
        };
        skip.setOnClickListener(v -> { if (System.currentTimeMillis() - t0 >= skipMs) finish.run(); });
        d.setOnKeyListener((dd, key, ev) -> {
            return key == KeyEvent.KEYCODE_BACK;   // دکمه‌ی برگشت کاری نمی‌کند؛ کاربر باید خودش «رد کردن» را بزند
        });
        h.post(new Runnable() {
            @Override public void run() {
                if (done.get()) return;
                long e = System.currentTimeMillis() - t0;
                bar.set(Math.min(1f, e / (float) skipMs));
                if (e >= skipMs) { skip.setText("رد کردن ⏭"); skip.setAlpha(1f); return; }   // از اینجا به بعد منتظر دکمه می‌مانیم
                skip.setText("رد کردن (" + (int) Math.ceil((skipMs - e) / 1000.0) + ")");
                h.postDelayed(this, 100);
            }
        });
        box.setScaleX(0.86f); box.setScaleY(0.86f); box.setAlpha(0f);
        box.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(320).setInterpolator(new android.view.animation.OvershootInterpolator(1.6f)).start();
        try { d.show(); } catch (Throwable t) { finish.run(); }
    }
}
