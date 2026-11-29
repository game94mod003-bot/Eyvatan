package com.abulix.vpn;

import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import org.json.JSONArray;
import org.json.JSONObject;
import java.net.Proxy;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * بررسی نسخه‌ی جدید از Releases همین مخزن گیت‌هاب.
 * قانون بروزرسانی روی نسخه‌ی قبلی (بدون حذف): applicationId ثابت + همان کلید امضا + versionCode بزرگ‌تر
 * (versionCode = شماره‌ی اجرای CI و همیشه بالا می‌رود).
 */
final class UpdateCheck {
    private UpdateCheck() { }

    static void run(final MainActivity a, final boolean loud) {
        new Thread(() -> {
            try {
                String repo = BuildConfig.REPO;
                if (repo == null || repo.isEmpty()) { if (loud) a.runOnUiThread(() -> a.toast("این نسخه با CI ساخته نشده؛ مخزن مشخص نیست")); return; }
                String url = "https://api.github.com/repos/" + repo + "/releases/latest", js;
                try { js = Net.httpGet(url, Proxy.NO_PROXY, 10000); }
                catch (Exception e) { js = Net.httpGet(url, Net.socks(), 12000); }
                JSONObject j = new JSONObject(js);
                String tag = j.optString("tag_name");
                Matcher m = Pattern.compile("(\\d+)\\D*$").matcher(tag);
                int remote = m.find() ? Integer.parseInt(m.group(1)) : 0;
                String apk = "", page = j.optString("html_url");
                JSONArray as = j.optJSONArray("assets");
                if (as != null) for (int i = 0; i < as.length(); i++) {
                    String u = as.getJSONObject(i).optString("browser_download_url");
                    if (u.endsWith(".apk")) { apk = u; break; }
                }
                final String go = apk.isEmpty() ? page : apk;
                Store.putL("updChecked", System.currentTimeMillis());
                if (remote > BuildConfig.VERSION_CODE && !go.isEmpty()) {
                    final String t = tag;
                    a.runOnUiThread(() -> new AlertDialog.Builder(a).setTitle("🆕 " + t)
                            .setMessage("نسخه‌ی جدید آماده است. روی نسخه‌ی فعلی نصب می‌شود و اشتراک‌ها و تنظیماتت می‌ماند.")
                            .setPositiveButton("⬇", (d, w) -> { try { a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(go))); } catch (Throwable ignored) { } })
                            .setNegativeButton("✕", null).show());
                } else if (loud) a.runOnUiThread(() -> a.toast("✓ v" + BuildConfig.VERSION_NAME));
            } catch (Throwable e) {
                Diag.w("update check: " + e);
                if (loud) a.runOnUiThread(() -> Diag.showError(a, String.valueOf(e)));
            }
        }, "abulix-update").start();
    }
}
