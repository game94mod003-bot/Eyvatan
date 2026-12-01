package com.abulix.vpn;

import android.content.Context;
import android.graphics.*;
import android.view.View;

final class Th {
    static final String[] NAMES = {"نئون", "ارغوانی", "جنگل", "آتش", "طلایی", "رنگارنگ", "اقیانوس", "صورتی", "یخی", "کهکشان", "لیمویی", "آمولد", "سرخ", "مرجانی", "نعنایی"};
    static final int[][] C = { // bg1, bg2, accent1, accent2
            {0xFF0B1020, 0xFF151B3A, 0xFF00E5FF, 0xFF7C4DFF},
            {0xFF140A24, 0xFF2A0F3D, 0xFFFF4DFF, 0xFF7C4DFF},
            {0xFF06140F, 0xFF0E2A1F, 0xFF00E676, 0xFF00B8D4},
            {0xFF1A0A08, 0xFF33140D, 0xFFFF9100, 0xFFFF1744},
            {0xFF121008, 0xFF2A2410, 0xFFFFD54F, 0xFFFF8F00},
            {0xFF0C0C14, 0xFF1A1030, 0xFF00E5FF, 0xFFFF4DFF},
            {0xFF04121C, 0xFF0A2638, 0xFF29B6F6, 0xFF00E5A8},
            {0xFF1C0A14, 0xFF3A1226, 0xFFFF6FA8, 0xFFFFB86B},
            {0xFF0A1418, 0xFF12303A, 0xFF80F0FF, 0xFFB388FF},
            {0xFF0A0618, 0xFF1B0F40, 0xFFB388FF, 0xFF40C4FF},
            {0xFF101404, 0xFF222E08, 0xFFC6FF00, 0xFF00E676},
            {0xFF000000, 0xFF0A0A0A, 0xFF00E5FF, 0xFFFFFFFF},
            {0xFF160608, 0xFF300C12, 0xFFFF5252, 0xFFFF8A80},
            {0xFF14090A, 0xFF2E1514, 0xFFFF8A65, 0xFFFFD180},
            {0xFF06141A, 0xFF0C2B30, 0xFF64FFDA, 0xFF18FFFF}};
    static int id() { return Math.max(0, Math.min(C.length - 1, Store.getI("theme", 0))); }
    static int bg1() { return C[id()][0]; }
    static int bg2() { return C[id()][1]; }
    static int a1() { return id() == 5 ? hue(0) : C[id()][2]; }
    static int a2() { return id() == 5 ? hue(120) : C[id()][3]; }
    static int hue(int off) {
        float h = ((System.currentTimeMillis() / 25) + off) % 360;
        return Color.HSVToColor(new float[]{h, 0.7f, 1f});
    }
    static boolean anim() { return Store.getB("anim", true); }
    /** حالت کم‌مصرف باتری: انیمیشن‌های دائمی (ذرات، پالس، عقربه) خاموش می‌شوند؛ فقط چرخش «در حال اتصال» می‌ماند */
    static boolean eco() { return Store.getB("eco", false); }
}

/** پس‌زمینه‌ی گرادیانی با ذرات شناور */
class FxView extends View {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float[] x = new float[14], y = new float[14], r = new float[14], s = new float[14];
    private final java.util.Random rnd = new java.util.Random(7);
    private Shader bg;

    FxView(Context c) {
        super(c);
        for (int i = 0; i < x.length; i++) { x[i] = rnd.nextFloat(); y[i] = rnd.nextFloat(); r[i] = 2 + rnd.nextFloat() * 5; s[i] = 0.0006f + rnd.nextFloat() * 0.0014f; }
    }
    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        bg = new LinearGradient(0, 0, 0, h, Th.bg1(), Th.bg2(), Shader.TileMode.CLAMP);
    }
    @Override protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        if (bg == null) bg = new LinearGradient(0, 0, 0, h, Th.bg1(), Th.bg2(), Shader.TileMode.CLAMP);
        p.setShader(bg); c.drawRect(0, 0, w, h, p); p.setShader(null);
        int col = Th.a1();
        // لکه‌های نورانی (شفق)؛ در حالت کم‌مصرف ثابت‌اند
        float tt = Th.anim() && !Th.eco() ? (System.currentTimeMillis() % 120000) / 120000f * 6.2832f : 0f;
        int[] bc = {Th.a1(), Th.a2(), Th.a1()};
        for (int k = 0; k < 3; k++) {
            float bx = w * (0.2f + 0.3f * k + 0.12f * (float) Math.sin(tt * (k + 1) + k)), by = h * (0.18f + 0.3f * k + 0.08f * (float) Math.cos(tt * (k + 2)));
            float pulse = (tt != 0f && AbulixVpnService.state == 2) ? 1f + Math.min(0.3f, AbulixVpnService.dnSp / 6_000_000f) : 1f;   // با سرعت دانلود می‌تپد
            float br = Math.max(w, h) * 0.42f * pulse;
            p.setShader(new RadialGradient(bx, by, br, (bc[k] & 0xFFFFFF) | 0x2E000000, 0x00000000, Shader.TileMode.CLAMP));
            c.drawCircle(bx, by, br, p);
        }
        p.setShader(null);
        for (int i = 0; i < x.length; i++) {
            if (Th.anim() && !Th.eco()) { y[i] -= s[i]; if (y[i] < -0.02f) { y[i] = 1.02f; x[i] = rnd.nextFloat(); } }
            p.setColor(col); p.setAlpha(i % 3 == 0 ? 70 : 38);
            c.drawCircle(x[i] * w, y[i] * h, r[i] * 2.2f, p);
        }
        if (Th.anim() && !Th.eco() && isShown()) postInvalidateDelayed(80);   // حدود ۱۲ فریم؛ انیمیشن نرم با فشار کمتر روی باتری
    }
}

/** دکمه‌ی بزرگ اتصال با انیمیشن */
class ConnectButton extends View {
    int state = 0; // 0 off 1 connecting 2 on
    private long burstAt = 0;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    ConnectButton(Context c) { super(c); }
    /** موج انفجاری لحظه‌ی اتصال (یک‌بار؛ حتی در حالت کم‌مصرف) */
    void burst() { burstAt = System.currentTimeMillis(); invalidate(); }
    @Override protected void onMeasure(int w, int h) {
        int s = (int) (getResources().getDisplayMetrics().density * 210);
        setMeasuredDimension(s, s);
    }
    @Override protected void onDraw(Canvas c) {
        float cx = getWidth() / 2f, cy = getHeight() / 2f, R = getWidth() * 0.30f;
        long t = System.currentTimeMillis();
        int a1 = Th.a1(), a2 = Th.a2();
        float ph = (t % 2400) / 2400f;
        float st = getResources().getDisplayMetrics().density;
        // حلقه‌های پالس
        if (state == 2 || (state == 0 && Th.anim())) {
            for (int k = 0; k < 2; k++) {
                float q = (ph + k * 0.5f) % 1f;
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2 * st);
                p.setColor(state == 2 ? a1 : 0xFFFFFFFF);
                p.setAlpha((int) ((state == 2 ? 120 : 28) * (1 - q)));
                c.drawCircle(cx, cy, R * (1.05f + q * 0.55f), p);
            }
        }
        long be = t - burstAt;
        if (burstAt > 0 && be < 900) {
            float q = be / 900f;
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth((5 - 3 * q) * st); p.setColor(a1); p.setAlpha((int) (200 * (1 - q)));
            c.drawCircle(cx, cy, R * (1.1f + q * 0.9f), p);
            p.setColor(a2); p.setAlpha((int) (140 * (1 - q)));
            c.drawCircle(cx, cy, R * (1.1f + q * 0.55f), p);
            p.setStyle(Paint.Style.FILL);
            for (int k = 0; k < 16; k++) {   // ذره‌های پرتاب‌شده
                double ang = k * Math.PI * 2 / 16 + 0.25;
                float rr = R * (1.05f + q * (1.0f + (k % 3) * 0.25f));
                p.setColor(k % 2 == 0 ? a1 : a2); p.setAlpha((int) (230 * (1 - q)));
                c.drawCircle(cx + (float) Math.cos(ang) * rr, cy + (float) Math.sin(ang) * rr, (4.5f - 3.5f * q) * st, p);
            }
        }
        // حلقه‌ی اصلی
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(6 * st); p.setAlpha(255);
        RectF rf = new RectF(cx - R * 1.12f, cy - R * 1.12f, cx + R * 1.12f, cy + R * 1.12f);
        if (state == 1) {
            p.setShader(new SweepGradient(cx, cy, new int[]{0x00000000, a1, a2, 0x00000000}, null));
            c.save(); c.rotate((t % 1000) / 1000f * 360f, cx, cy);
            p.setStrokeCap(Paint.Cap.ROUND); c.drawArc(rf, 0, 300, false, p); c.restore();
            p.setShader(null);
        } else {
            p.setColor(state == 2 ? a1 : 0x44FFFFFF); c.drawOval(rf, p);
        }
        // دایره‌ی مرکزی
        p.setStyle(Paint.Style.FILL);
        p.setShader(new LinearGradient(cx, cy - R, cx, cy + R, state == 2 ? a1 : 0xFF2A3350, state == 2 ? a2 : 0xFF1A2038, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, R, p); p.setShader(null);
        // آیکون پاور
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(5 * st); p.setStrokeCap(Paint.Cap.ROUND);
        p.setColor(state == 2 ? 0xFF001018 : 0xFFE8ECFF);
        RectF ic = new RectF(cx - R * 0.42f, cy - R * 0.38f, cx + R * 0.42f, cy + R * 0.46f);
        c.drawArc(ic, -50, 280, false, p);
        c.drawLine(cx, cy - R * 0.55f, cx, cy - R * 0.05f, p);
        if (isShown()) {
            if (burstAt > 0 && System.currentTimeMillis() - burstAt < 900) postInvalidateOnAnimation();
            else if (state == 1) postInvalidateDelayed(33);
            else if (Th.anim() && !Th.eco()) postInvalidateDelayed(80);
        }
    }
}

/** نمودار زنده‌ی سرعت دانلود و آپلود */
class GraphView extends View {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    GraphView(Context c) { super(c); }
    @Override protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        float max = 1024;
        for (int i = 0; i < 60; i++) max = Math.max(max, Math.max(AbulixVpnService.hDn[i], AbulixVpnService.hUp[i]));
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1); p.setColor(0x22FFFFFF);
        for (int i = 1; i < 4; i++) c.drawLine(0, h * i / 4f, w, h * i / 4f, p);
        draw(c, AbulixVpnService.hDn, max, Th.a1(), w, h);
        draw(c, AbulixVpnService.hUp, max, Th.a2(), w, h);
    }
    private void draw(Canvas c, float[] d, float max, int col, int w, int h) {
        Path line = new Path(), fill = new Path();
        float pad = 6;
        for (int i = 0; i < 60; i++) {
            float x = i * (w / 59f), y = h - pad - (d[i] / max) * (h - 2 * pad);
            if (i == 0) { line.moveTo(x, y); fill.moveTo(x, h); fill.lineTo(x, y); } else { line.lineTo(x, y); fill.lineTo(x, y); }
        }
        fill.lineTo(w, h); fill.close();
        p.setStyle(Paint.Style.FILL); p.setShader(new LinearGradient(0, 0, 0, h, (col & 0x00FFFFFF) | 0x66000000, 0x00000000, Shader.TileMode.CLAMP));
        c.drawPath(fill, p); p.setShader(null);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(3); p.setColor(col); p.setStrokeJoin(Paint.Join.ROUND);
        c.drawPath(line, p);
    }
}

/** نوار حجم باقی‌مانده با انیمیشن پر شدن */
class QuotaBar extends View {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float target = 0, shown = 0;
    private int col = 0;
    QuotaBar(Context c) { super(c); }
    /** used: بین ۰ تا ۱ (سهم مصرف‌شده) */
    void set(float used) {
        target = Math.max(0f, Math.min(1f, used));
        col = target > 0.9f ? 0xFFFF5252 : target > 0.7f ? 0xFFFFB74D : 0;
        invalidate();
    }
    @Override protected void onMeasure(int w, int h) {
        setMeasuredDimension(MeasureSpec.getSize(w), (int) (getResources().getDisplayMetrics().density * 10));
    }
    @Override protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        p.setStyle(Paint.Style.FILL); p.setShader(null); p.setColor(0x33FFFFFF);
        c.drawRoundRect(new RectF(0, 0, w, h), h / 2f, h / 2f, p);
        shown += (target - shown) * 0.12f;
        boolean going = Math.abs(target - shown) > 0.002f;
        if (!going) shown = target;
        float fw = Math.max(h, w * shown);
        if (shown > 0) {
            if (col != 0) p.setColor(col);
            else p.setShader(new LinearGradient(0, 0, w, 0, Th.a1(), Th.a2(), Shader.TileMode.CLAMP));
            c.drawRoundRect(new RectF(0, 0, fw, h), h / 2f, h / 2f, p);
            p.setShader(null);
        }
        if (going && isShown()) postInvalidateOnAnimation();
    }
}

/** آیکن‌های نوار پایین (با کشیدن مستقیم؛ بدون فایل تصویر) و پرش انیمیشنی هنگام انتخاب */
class TabIcon extends View {
    private final int type;
    private boolean on;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    TabIcon(Context c, int type) { super(c); this.type = type; }
    void setOn(boolean v) {
        if (v == on) return;
        on = v; invalidate();
        if (v && Th.anim()) {
            animate().cancel(); setScaleX(0.75f); setScaleY(0.75f);
            animate().scaleX(1f).scaleY(1f).setDuration(380).setInterpolator(new android.view.animation.OvershootInterpolator(3f)).start();
        }
    }
    @Override protected void onMeasure(int w, int h) {
        int s = (int) (getResources().getDisplayMetrics().density * 26);
        setMeasuredDimension(s, s);
    }
    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), d = getResources().getDisplayMetrics().density;
        int col = on ? Th.a1() : 0xFF9AA6C8;
        p.setColor(col); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2f * d);
        p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeJoin(Paint.Join.ROUND);
        float u = w / 24f;
        switch (type) {
            case 0: { // خانه
                Path h = new Path();
                h.moveTo(3 * u, 11.5f * u); h.lineTo(12 * u, 3.5f * u); h.lineTo(21 * u, 11.5f * u);
                h.moveTo(5.5f * u, 10 * u); h.lineTo(5.5f * u, 20 * u); h.lineTo(18.5f * u, 20 * u); h.lineTo(18.5f * u, 10 * u);
                c.drawPath(h, p);
                c.drawRect(10 * u, 14 * u, 14 * u, 20 * u, p);
                break;
            }
            case 1: { // زنجیر (اشتراک)
                c.save(); c.rotate(-45, 12 * u, 12 * u);
                c.drawRoundRect(new RectF(1.5f * u, 8.5f * u, 12.5f * u, 15.5f * u), 3.5f * u, 3.5f * u, p);
                c.drawRoundRect(new RectF(11.5f * u, 8.5f * u, 22.5f * u, 15.5f * u), 3.5f * u, 3.5f * u, p);
                c.restore();
                break;
            }
            case 2: { // نمودار
                c.drawLine(5 * u, 20 * u, 5 * u, 13 * u, p);
                c.drawLine(12 * u, 20 * u, 12 * u, 5 * u, p);
                c.drawLine(19 * u, 20 * u, 19 * u, 9 * u, p);
                break;
            }
            case 3: { // برنامه‌ها
                float s = 7 * u, g = 3 * u, o = 3.5f * u;
                for (int i = 0; i < 2; i++) for (int j = 0; j < 2; j++) {
                    float x = o + i * (s + g), y = o + j * (s + g);
                    c.drawRoundRect(new RectF(x, y, x + s, y + s), 2 * u, 2 * u, p);
                }
                break;
            }
            case 4: { // پروکسی (اشتراک‌گذاری)
                c.drawCircle(6 * u, 12 * u, 2.8f * u, p);
                c.drawCircle(18 * u, 5.5f * u, 2.8f * u, p);
                c.drawCircle(18 * u, 18.5f * u, 2.8f * u, p);
                c.drawLine(8.5f * u, 10.8f * u, 15.5f * u, 6.7f * u, p);
                c.drawLine(8.5f * u, 13.2f * u, 15.5f * u, 17.3f * u, p);
                break;
            }
            case 5: { // تنظیمات
                c.drawCircle(12 * u, 12 * u, 3.4f * u, p);
                for (int k = 0; k < 8; k++) {
                    double a = Math.PI * k / 4;
                    c.drawLine((float) (12 * u + Math.cos(a) * 6.8f * u), (float) (12 * u + Math.sin(a) * 6.8f * u),
                            (float) (12 * u + Math.cos(a) * 9.5f * u), (float) (12 * u + Math.sin(a) * 9.5f * u), p);
                }
                c.drawCircle(12 * u, 12 * u, 6.8f * u, p); break;
            }
            default: { // گیم‌پد
                c.drawRoundRect(new RectF(2.5f * u, 7 * u, 21.5f * u, 18.5f * u), 5 * u, 5 * u, p);
                c.drawLine(7 * u, 10 * u, 7 * u, 15 * u, p); c.drawLine(4.5f * u, 12.5f * u, 9.5f * u, 12.5f * u, p);
                c.drawCircle(16 * u, 11 * u, 1.1f * u, p); c.drawCircle(19 * u, 14 * u, 1.1f * u, p);
            }
        }
    }
}

/** آیکن سرعت‌سنج (دکمه‌ی تست سرعت بالا راست) با عقربه‌ی زنده */
class SpeedIcon extends View {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    SpeedIcon(Context c) {
        super(c);
        setBackground(null);
    }
    @Override protected void onMeasure(int w, int h) {
        int s = (int) (getResources().getDisplayMetrics().density * 40);
        setMeasuredDimension(s, s);
    }
    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), d = getResources().getDisplayMetrics().density, cx = w / 2, cy = w / 2 + 3 * d, R = w * 0.36f;
        p.setStyle(Paint.Style.FILL); p.setColor(0x26FFFFFF);
        c.drawCircle(w / 2, w / 2, w / 2 - 1 * d, p);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2.4f * d); p.setStrokeCap(Paint.Cap.ROUND);
        p.setShader(new LinearGradient(0, 0, w, 0, Th.a1(), Th.a2(), Shader.TileMode.CLAMP));
        c.drawArc(new RectF(cx - R, cy - R, cx + R, cy + R), 165, 210, false, p);
        p.setShader(null);
        p.setColor(0x88FFFFFF); p.setStrokeWidth(1.6f * d);
        for (int k = 0; k <= 4; k++) {
            double a = Math.toRadians(165 + 52.5 * k);
            c.drawLine((float) (cx + Math.cos(a) * (R - 5 * d)), (float) (cy + Math.sin(a) * (R - 5 * d)),
                    (float) (cx + Math.cos(a) * (R - 2 * d)), (float) (cy + Math.sin(a) * (R - 2 * d)), p);
        }
        long t = System.currentTimeMillis();
        double sw = Th.anim() && !Th.eco() ? Math.sin(t / 700.0) * 0.5 + 0.5 : 0.7;
        double a = Math.toRadians(165 + 210 * (0.25 + 0.6 * sw));
        p.setColor(Th.a1()); p.setStrokeWidth(2.6f * d);
        c.drawLine(cx, cy, (float) (cx + Math.cos(a) * (R - 6 * d)), (float) (cy + Math.sin(a) * (R - 6 * d)), p);
        p.setStyle(Paint.Style.FILL); c.drawCircle(cx, cy, 3 * d, p);
        if (Th.anim() && !Th.eco() && isShown()) postInvalidateDelayed(90);
    }
}

/** دکمه‌ی آیکونی گرد؛ نوع‌ها در ثابت‌های T_* */
class IconBtn extends View {
    static final int T_REFRESH = 0, T_SPEED = 1, T_SORT = 2, T_COPY = 3, T_SHARE = 4, T_TRASH = 5, T_MORE = 6, T_PLUS = 7,
            T_QR = 8, T_CAMERA = 9, T_CLIP = 10, T_PEN = 11, T_SHIELD = 12, T_BOLT = 13, T_IMAGE = 14, T_LOG = 15, T_CHECK = 16, T_UP = 17;
    private final int type, sizeDp;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    IconBtn(Context c, int type) { this(c, type, 44); }
    IconBtn(Context c, int type, int sizeDp) { super(c); this.type = type; this.sizeDp = sizeDp; setClickable(true); }
    /** یک چرخش کامل (نشانه‌ی در حال انجام) */
    void spin() { animate().cancel(); setRotation(0f); animate().rotation(360f).setDuration(900).withEndAction(() -> setRotation(0f)).start(); }
    @Override protected void onMeasure(int w, int h) {
        int s = (int) (getResources().getDisplayMetrics().density * sizeDp);
        setMeasuredDimension(s, s);
    }
    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), d = getResources().getDisplayMetrics().density, u = w / 44f;
        p.setStyle(Paint.Style.FILL); p.setShader(null); p.setColor(0x26FFFFFF);
        c.drawCircle(w / 2, w / 2, w / 2 - d, p);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2.3f * d * (sizeDp / 44f > 0.8f ? 1f : 0.85f)); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeJoin(Paint.Join.ROUND);
        p.setShader(new LinearGradient(0, 0, w, w, Th.a1(), Th.a2(), Shader.TileMode.CLAMP));
        float cx = w / 2, cy = w / 2;
        switch (type) {
            case T_REFRESH: {
                RectF r = new RectF(cx - 9 * u, cy - 9 * u, cx + 9 * u, cy + 9 * u);
                c.drawArc(r, -40, 280, false, p);
                Path a = new Path();
                float ax = (float) (cx + 9 * u * Math.cos(Math.toRadians(-40))), ay = (float) (cy + 9 * u * Math.sin(Math.toRadians(-40)));
                a.moveTo(ax - 1 * u, ay - 6 * u); a.lineTo(ax, ay); a.lineTo(ax + 6 * u, ay - 2 * u);
                c.drawPath(a, p);
                break;
            }
            case T_SPEED: {
                c.drawArc(new RectF(cx - 11 * u, cy - 9 * u, cx + 11 * u, cy + 13 * u), 165, 210, false, p);
                c.drawLine(cx, cy + 2 * u, cx + 6 * u, cy - 5 * u, p);
                p.setStyle(Paint.Style.FILL); c.drawCircle(cx, cy + 2 * u, 2 * u, p);
                break;
            }
            case T_SORT: {
                c.drawLine(cx - 8 * u, cy - 6 * u, cx + 8 * u, cy - 6 * u, p);
                c.drawLine(cx - 5 * u, cy, cx + 5 * u, cy, p);
                c.drawLine(cx - 2 * u, cy + 6 * u, cx + 2 * u, cy + 6 * u, p);
                break;
            }
            case T_COPY: {
                c.drawRoundRect(new RectF(cx - 8 * u, cy - 6 * u, cx + 3 * u, cy + 8 * u), 2 * u, 2 * u, p);
                c.drawRoundRect(new RectF(cx - 3 * u, cy - 9 * u, cx + 8 * u, cy + 5 * u), 2 * u, 2 * u, p);
                break;
            }
            case T_SHARE: {
                p.setStyle(Paint.Style.STROKE);
                c.drawCircle(cx - 7 * u, cy, 3 * u, p);
                c.drawCircle(cx + 7 * u, cy - 7 * u, 3 * u, p);
                c.drawCircle(cx + 7 * u, cy + 7 * u, 3 * u, p);
                c.drawLine(cx - 4.3f * u, cy - 1.5f * u, cx + 4.5f * u, cy - 5.5f * u, p);
                c.drawLine(cx - 4.3f * u, cy + 1.5f * u, cx + 4.5f * u, cy + 5.5f * u, p);
                break;
            }
            case T_TRASH: {
                c.drawLine(cx - 8 * u, cy - 5 * u, cx + 8 * u, cy - 5 * u, p);
                c.drawLine(cx - 3 * u, cy - 8 * u, cx + 3 * u, cy - 8 * u, p);
                Path t = new Path();
                t.moveTo(cx - 6 * u, cy - 5 * u); t.lineTo(cx - 5 * u, cy + 8 * u); t.lineTo(cx + 5 * u, cy + 8 * u); t.lineTo(cx + 6 * u, cy - 5 * u);
                c.drawPath(t, p);
                c.drawLine(cx - 2 * u, cy - 2 * u, cx - 2 * u, cy + 5 * u, p);
                c.drawLine(cx + 2 * u, cy - 2 * u, cx + 2 * u, cy + 5 * u, p);
                break;
            }
            case T_MORE: {
                p.setStyle(Paint.Style.FILL);
                c.drawCircle(cx, cy - 7 * u, 2 * u, p); c.drawCircle(cx, cy, 2 * u, p); c.drawCircle(cx, cy + 7 * u, 2 * u, p);
                break;
            }
            case T_PLUS: {
                c.drawLine(cx - 8 * u, cy, cx + 8 * u, cy, p);
                c.drawLine(cx, cy - 8 * u, cx, cy + 8 * u, p);
                break;
            }
            case T_QR: {
                float s = 6 * u;
                c.drawRect(cx - 9 * u, cy - 9 * u, cx - 9 * u + s, cy - 9 * u + s, p);
                c.drawRect(cx + 3 * u, cy - 9 * u, cx + 3 * u + s, cy - 9 * u + s, p);
                c.drawRect(cx - 9 * u, cy + 3 * u, cx - 9 * u + s, cy + 3 * u + s, p);
                p.setStyle(Paint.Style.FILL);
                c.drawRect(cx + 3 * u, cy + 3 * u, cx + 6 * u, cy + 6 * u, p);
                c.drawRect(cx + 7 * u, cy + 7 * u, cx + 9.5f * u, cy + 9.5f * u, p);
                break;
            }
            case T_CAMERA: {
                c.drawRoundRect(new RectF(cx - 10 * u, cy - 6 * u, cx + 10 * u, cy + 8 * u), 3 * u, 3 * u, p);
                c.drawLine(cx - 4 * u, cy - 6 * u, cx - 2 * u, cy - 9 * u, p);
                c.drawLine(cx - 2 * u, cy - 9 * u, cx + 2 * u, cy - 9 * u, p);
                c.drawLine(cx + 2 * u, cy - 9 * u, cx + 4 * u, cy - 6 * u, p);
                c.drawCircle(cx, cy + 1 * u, 3.5f * u, p);
                break;
            }
            case T_CLIP: {
                c.drawRoundRect(new RectF(cx - 8 * u, cy - 8 * u, cx + 8 * u, cy + 10 * u), 3 * u, 3 * u, p);
                c.drawRoundRect(new RectF(cx - 4 * u, cy - 11 * u, cx + 4 * u, cy - 6 * u), 2 * u, 2 * u, p);
                c.drawLine(cx - 4 * u, cy, cx + 4 * u, cy, p);
                c.drawLine(cx - 4 * u, cy + 4 * u, cx + 2 * u, cy + 4 * u, p);
                break;
            }
            case T_PEN: {
                c.drawLine(cx - 8 * u, cy + 8 * u, cx - 6 * u, cy + 3 * u, p);
                c.drawLine(cx - 6 * u, cy + 3 * u, cx + 4 * u, cy - 7 * u, p);
                c.drawLine(cx + 4 * u, cy - 7 * u, cx + 8 * u, cy - 3 * u, p);
                c.drawLine(cx + 8 * u, cy - 3 * u, cx - 2 * u, cy + 7 * u, p);
                c.drawLine(cx - 2 * u, cy + 7 * u, cx - 8 * u, cy + 8 * u, p);
                break;
            }
            case T_SHIELD: {
                Path sh = new Path();
                sh.moveTo(cx, cy - 10 * u); sh.lineTo(cx + 8 * u, cy - 6 * u); sh.lineTo(cx + 8 * u, cy + 1 * u);
                sh.quadTo(cx + 7 * u, cy + 8 * u, cx, cy + 11 * u); sh.quadTo(cx - 7 * u, cy + 8 * u, cx - 8 * u, cy + 1 * u);
                sh.lineTo(cx - 8 * u, cy - 6 * u); sh.close();
                c.drawPath(sh, p);
                c.drawLine(cx - 3.5f * u, cy, cx - 1 * u, cy + 3 * u, p);
                c.drawLine(cx - 1 * u, cy + 3 * u, cx + 4 * u, cy - 3 * u, p);
                break;
            }
            case T_BOLT: {
                Path b = new Path();
                b.moveTo(cx + 3 * u, cy - 10 * u); b.lineTo(cx - 6 * u, cy + 2 * u); b.lineTo(cx, cy + 2 * u);
                b.lineTo(cx - 3 * u, cy + 10 * u); b.lineTo(cx + 6 * u, cy - 2 * u); b.lineTo(cx, cy - 2 * u); b.close();
                c.drawPath(b, p);
                break;
            }
            case T_IMAGE: {
                c.drawRoundRect(new RectF(cx - 10 * u, cy - 8 * u, cx + 10 * u, cy + 8 * u), 3 * u, 3 * u, p);
                c.drawCircle(cx - 4 * u, cy - 3 * u, 2 * u, p);
                c.drawLine(cx - 10 * u, cy + 6 * u, cx - 3 * u, cy, p);
                c.drawLine(cx - 3 * u, cy, cx + 2 * u, cy + 4 * u, p);
                c.drawLine(cx + 2 * u, cy + 4 * u, cx + 5 * u, cy + 1 * u, p);
                c.drawLine(cx + 5 * u, cy + 1 * u, cx + 10 * u, cy + 6 * u, p);
                break;
            }
            case T_LOG: {
                c.drawLine(cx - 8 * u, cy - 7 * u, cx + 8 * u, cy - 7 * u, p);
                c.drawLine(cx - 8 * u, cy - 2 * u, cx + 4 * u, cy - 2 * u, p);
                c.drawLine(cx - 8 * u, cy + 3 * u, cx + 8 * u, cy + 3 * u, p);
                c.drawLine(cx - 8 * u, cy + 8 * u, cx + 2 * u, cy + 8 * u, p);
                break;
            }
            case T_CHECK: {
                c.drawLine(cx - 8 * u, cy, cx - 3 * u, cy + 6 * u, p);
                c.drawLine(cx - 3 * u, cy + 6 * u, cx + 8 * u, cy - 6 * u, p);
                break;
            }
            default: {
                c.drawLine(cx, cy + 8 * u, cx, cy - 8 * u, p);
                c.drawLine(cx - 6 * u, cy - 2 * u, cx, cy - 8 * u, p);
                c.drawLine(cx + 6 * u, cy - 2 * u, cx, cy - 8 * u, p);
            }
        }
        p.setShader(null);
    }
}
