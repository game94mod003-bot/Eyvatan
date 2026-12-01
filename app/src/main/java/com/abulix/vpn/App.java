package com.abulix.vpn;

import android.app.Application;
import android.os.Build;
import java.io.File;
import java.io.FileOutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.Arrays;

/** گزارش خودکار کرش: متن خطا ذخیره می‌شود و دفعه‌ی بعد که برنامه باز شد نشان داده می‌شود (برای رفع باگ) */
public class App extends Application {
    static File crashFile(android.content.Context c) { return new File(c.getFilesDir(), "crash.txt"); }

    @Override public void onCreate() {
        super.onCreate();
        Store.init(this);
        Store.migrate();
        AdBlockLists.initialize(this);
        final Thread.UncaughtExceptionHandler old = Thread.getDefaultUncaughtExceptionHandler();
        final android.content.Context ctx = getApplicationContext();
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
            try {
                StringWriter sw = new StringWriter();
                e.printStackTrace(new PrintWriter(sw));
                String info = "ابولیکس | " + Build.MANUFACTURER + " " + Build.MODEL + " | Android " + Build.VERSION.RELEASE
                        + " (API " + Build.VERSION.SDK_INT + ") | ABI " + Arrays.toString(Build.SUPPORTED_ABIS) + " | thread " + t.getName() + "\n\n";
                try (FileOutputStream o = new FileOutputStream(crashFile(ctx))) { o.write((info + sw).getBytes("UTF-8")); }
            } catch (Throwable ignored) { }
            // خطای ترد پس‌زمینه برنامه را نمی‌بندد
            if (t != android.os.Looper.getMainLooper().getThread()) { AbulixVpnService.log("bg error: " + e); return; }
            if (old != null) old.uncaughtException(t, e);
        });
        // خطای کوچک داخل یک کلیک/تایمر برنامه را نمی‌بندد (خطاهای ساخت صفحه/Activity همچنان گزارش می‌شوند)
        new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
            int swallowed = 0; long t0 = System.currentTimeMillis();
            while (true) {
                try { android.os.Looper.loop(); return; }
                catch (Throwable t) {
                    String st = android.util.Log.getStackTraceString(t);
                    boolean lifecycle = st.contains("performCreate") || st.contains("handleLaunchActivity") || st.contains("handleBindApplication")
                            || st.contains("ActivityThread.performResume") || st.contains("onCreate(") || st.contains("OutOfMemoryError");
                    if (System.currentTimeMillis() - t0 > 10_000) { swallowed = 0; t0 = System.currentTimeMillis(); }
                    if (lifecycle || ++swallowed > 8) { if (t instanceof RuntimeException) throw (RuntimeException) t; if (t instanceof Error) throw (Error) t; throw new RuntimeException(t); }
                    Diag.e("ignored: " + t);
                }
            }
        });
    }
}
