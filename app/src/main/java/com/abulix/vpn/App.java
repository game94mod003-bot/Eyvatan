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
                File target = crashFile(ctx);
                File temp = new File(ctx.getFilesDir(), "crash.tmp");
                try (FileOutputStream o = new FileOutputStream(temp)) {
                    o.write((info + sw).getBytes("UTF-8"));
                    o.getFD().sync();
                }
                if (!temp.renameTo(target)) {
                    try (FileOutputStream o = new FileOutputStream(target)) { o.write((info + sw).getBytes("UTF-8")); }
                    temp.delete();
                }
            } catch (Throwable ignored) { }
            // Never swallow VM/UI exceptions: continue with Android's original crash handler.
            if (old != null) old.uncaughtException(t, e);
            else {
                android.os.Process.killProcess(android.os.Process.myPid());
                System.exit(10);
            }
        });
    }
}
