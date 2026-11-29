package com.abulix.vpn;

import android.app.Dialog;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.EncodeHintType;
import com.google.zxing.MultiFormatReader;
import com.google.zxing.RGBLuminanceSource;
import com.google.zxing.Result;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import java.io.InputStream;
import java.util.EnumMap;
import java.util.Map;

/** ساخت و خواندن QR + پنجره‌ی نمایش QR (برای اشتراک و کانفیگ) */
final class Qr {
    private Qr() { }

    static Bitmap make(String text, int size) {
        try {
            Map<EncodeHintType, Object> h = new EnumMap<>(EncodeHintType.class);
            h.put(EncodeHintType.MARGIN, 2);
            h.put(EncodeHintType.CHARACTER_SET, "UTF-8");
            h.put(EncodeHintType.ERROR_CORRECTION_LEVEL, text.length() > 400 ? ErrorCorrectionLevel.L : ErrorCorrectionLevel.M);
            BitMatrix m = new QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, h);
            int w = m.getWidth(), hh = m.getHeight();
            int[] px = new int[w * hh];
            for (int y = 0; y < hh; y++) for (int x = 0; x < w; x++) px[y * w + x] = m.get(x, y) ? 0xFF000000 : 0xFFFFFFFF;
            return Bitmap.createBitmap(px, w, hh, Bitmap.Config.ARGB_8888);
        } catch (Throwable e) { return null; }
    }

    /** خواندن QR از یک عکس (گالری)؛ null اگر QR پیدا نشد */
    static String decode(android.content.Context c, Uri uri) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            try (InputStream in = c.getContentResolver().openInputStream(uri)) { BitmapFactory.decodeStream(in, null, o); }
            int ss = 1;
            while (o.outWidth / ss > 1800 || o.outHeight / ss > 1800) ss *= 2;
            o = new BitmapFactory.Options();
            o.inSampleSize = ss;
            Bitmap b;
            try (InputStream in = c.getContentResolver().openInputStream(uri)) { b = BitmapFactory.decodeStream(in, null, o); }
            if (b == null) return null;
            int w = b.getWidth(), h = b.getHeight();
            int[] px = new int[w * h];
            b.getPixels(px, 0, w, 0, 0, w, h);
            Map<DecodeHintType, Object> hints = new EnumMap<>(DecodeHintType.class);
            hints.put(DecodeHintType.TRY_HARDER, Boolean.TRUE);
            hints.put(DecodeHintType.POSSIBLE_FORMATS, java.util.Collections.singletonList(BarcodeFormat.QR_CODE));
            RGBLuminanceSource src = new RGBLuminanceSource(w, h, px);
            try {
                Result r = new MultiFormatReader().decode(new BinaryBitmap(new HybridBinarizer(src)), hints);
                return r.getText();
            } catch (Exception e) {
                Result r = new MultiFormatReader().decode(new BinaryBitmap(new HybridBinarizer(src.invert())), hints);
                return r.getText();
            }
        } catch (Throwable e) { return null; }
    }

    /** پنجره‌ی QR + کپی + ارسال */
    static void show(final MainActivity a, String title, final String text) {
        try {
            final Dialog d = new Dialog(a);
            d.requestWindowFeature(Window.FEATURE_NO_TITLE);
            LinearLayout box = new LinearLayout(a);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setGravity(Gravity.CENTER_HORIZONTAL);
            box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            box.setPadding(a.dp(16), a.dp(16), a.dp(16), a.dp(14));
            GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{Th.bg2(), Th.bg1()});
            bg.setCornerRadius(a.dp(22)); bg.setStroke(a.dp(1), Th.a1());
            box.setBackground(bg);
            TextView ttl = a.tv(title, 15, Th.a1(), true);
            ttl.setSingleLine(true); ttl.setEllipsize(android.text.TextUtils.TruncateAt.END);
            box.addView(ttl, a.lp(-1, -2, 0, 0, 0, 0, 10));
            int px = (int) (a.getResources().getDisplayMetrics().widthPixels * 0.72f);
            Bitmap bm = make(text, 720);
            if (bm != null) {
                ImageView iv = new ImageView(a);
                iv.setImageBitmap(bm);
                iv.setBackgroundColor(Color.WHITE);
                iv.setPadding(a.dp(6), a.dp(6), a.dp(6), a.dp(6));
                box.addView(iv, new LinearLayout.LayoutParams(px, px));
            } else box.addView(a.tv("متن برای QR خیلی بلند است؛ از دکمه‌ی کپی استفاده کن.", 12, MainActivity.MUTED, false));
            LinearLayout row = new LinearLayout(a);
            row.setGravity(Gravity.CENTER);
            IconBtn cp = new IconBtn(a, IconBtn.T_COPY);
            cp.setOnClickListener(v -> a.copyText(text));
            IconBtn sh = new IconBtn(a, IconBtn.T_SHARE);
            sh.setOnClickListener(v -> a.shareText(text));
            IconBtn cl = new IconBtn(a, IconBtn.T_CHECK);
            cl.setOnClickListener(v -> d.dismiss());
            row.addView(cp, a.lp(-2, -2, 0, 6, 0, 6, 0)); row.addView(sh, a.lp(-2, -2, 0, 6, 0, 6, 0)); row.addView(cl, a.lp(-2, -2, 0, 6, 0, 6, 0));
            box.addView(row, a.lp(-2, -2, 0, 0, 12, 0, 0));
            d.setContentView(box);
            if (d.getWindow() != null) {
                d.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
                d.getWindow().setLayout((int) (a.getResources().getDisplayMetrics().widthPixels * 0.88f), -2);
            }
            box.setScaleX(0.88f); box.setScaleY(0.88f); box.setAlpha(0f);
            box.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(260).start();
            d.show();
        } catch (Throwable t) { a.toast("نمایش QR ممکن نشد"); }
    }
}
