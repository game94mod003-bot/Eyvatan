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
    }
}
