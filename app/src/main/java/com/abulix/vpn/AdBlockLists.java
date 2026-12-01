package com.abulix.vpn;

import android.content.Context;
import android.util.Log;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Cached, DNS-compatible block domains. No polling and no network work on the UI thread. */
final class AdBlockLists {
    private static final String TAG = "AbulixAdBlock";
    private static final long UPDATE_INTERVAL_MS = 7L * 24L * 60L * 60L * 1000L;
    private static final int MAX_DOMAINS = 240_000;
    private static final String[] SOURCES = {
            "https://cdn.jsdelivr.net/gh/hagezi/dns-blocklists@latest/dnsmasq/pro.plus.mini.txt",
            "https://cdn.jsdelivr.net/gh/hagezi/dns-blocklists@latest/dnsmasq/tif.mini.txt"
    };
    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "abulix-adblock-update");
        t.setDaemon(true);
        return t;
    });
    private static volatile String[] cached = new String[0];
    private static volatile boolean initialized;
    private static final Object LOCK = new Object();

    private AdBlockLists() { }

    static void initialize(Context context) {
        Context app = context.getApplicationContext();
        synchronized (LOCK) {
            if (!initialized) {
                cached = readCache(app);
                initialized = true;
            }
        }
        long now = System.currentTimeMillis();
        long last = Store.getL("adblockListUpdatedAt", 0L);
        long retryAfter = Store.getL("adblockListRetryAt", 0L);
        if (now - last >= UPDATE_INTERVAL_MS && now >= retryAfter) refreshAsync(app);
    }

    static void refreshAsync(Context context) {
        final Context app = context.getApplicationContext();
        EXECUTOR.execute(() -> refresh(app));
    }

    static String[] domains() {
        String[] now = cached;
        return now == null ? new String[0] : now;
    }

    private static void refresh(Context context) {
        synchronized (LOCK) {
            Set<String> fresh = new LinkedHashSet<>();
            String[] previous = readCache(context);
            int validLines = 0;
            int successfulSources = 0;
            for (String source : SOURCES) {
                HttpURLConnection connection = null;
                try {
                    connection = (HttpURLConnection) new URL(source).openConnection();
                    connection.setConnectTimeout(7000);
                    connection.setReadTimeout(12000);
                    connection.setUseCaches(false);
                    connection.setRequestProperty("User-Agent", "Abulix-Android/1.0 (DNS-filter updater)");
                    connection.setRequestProperty("Accept", "text/plain,*/*;q=0.8");
                    int code = connection.getResponseCode();
                    if (code != HttpURLConnection.HTTP_OK) throw new IllegalStateException("HTTP " + code);
                    try (InputStream input = connection.getInputStream();
                         BufferedReader reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8), 32768)) {
                        String line;
                        while ((line = reader.readLine()) != null && fresh.size() < MAX_DOMAINS) {
                            String domain = parseLine(line);
                            if (domain != null) {
                                validLines++;
                                fresh.add(domain);
                            }
                        }
                    }
                    successfulSources++;
                } catch (Throwable error) {
                    Log.w(TAG, "List unavailable: " + source, error);
                    AbulixVpnService.log("AdBlock source skipped: " + error.getClass().getSimpleName());
                } finally {
                    if (connection != null) connection.disconnect();
                }
                if (fresh.size() >= MAX_DOMAINS) break;
            }
            // Keep the previous working list if every remote source failed or returned unusable data.
            // Count valid entries, not only new unique entries, so an unchanged weekly list is still cached as fresh.
            if (successfulSources > 0 && validLines >= 1000 && fresh.size() >= 1000 && writeCache(context, fresh)) {
                List<String> sorted = new ArrayList<>(fresh);
                Collections.sort(sorted);
                cached = sorted.toArray(new String[0]);
                Store.putL("adblockListUpdatedAt", System.currentTimeMillis());
                Store.putL("adblockListRetryAt", 0L);
                AbulixVpnService.log("AdBlock lists updated: " + cached.length + " domains");
            } else {
                Store.putL("adblockListRetryAt", System.currentTimeMillis() + 12L * 60L * 60L * 1000L);
                if (previous.length > 0) {
                    cached = previous;
                    AbulixVpnService.log("AdBlock update unavailable; retained " + previous.length + " cached domains");
                } else {
                    AbulixVpnService.log("AdBlock lists unavailable; built-in rules remain active");
                }
            }
        }
    }

    /** Supports dnsmasq address=/domain/, server=/domain/, hosts-file and plain-domain formats. */
    private static String parseLine(String raw) {
        if (raw == null) return null;
        String line = raw.trim();
        if (line.isEmpty() || line.startsWith("#") || line.startsWith("!") || line.startsWith(";")
                || line.startsWith("[") || line.startsWith("@")) return null;
        int comment = line.indexOf('#');
        if (comment >= 0) line = line.substring(0, comment).trim();
        String domain = line;
        int eq = line.indexOf('=');
        if (eq >= 0) {
            String key = line.substring(0, eq).trim().toLowerCase(Locale.ROOT);
            if (!(key.equals("address") || key.equals("server") || key.equals("local"))) return null;
            String value = line.substring(eq + 1).trim();
            if (!value.startsWith("/")) return null;
            int end = value.indexOf('/', 1);
            if (end < 2) return null;
            domain = value.substring(1, end);
        } else {
            String[] parts = line.split("\\s+");
            if (parts.length >= 2 && (parts[0].matches("[0-9.]+") || parts[0].contains(":"))) {
                domain = parts[1];
            } else if (parts.length != 1) return null;
        }
        domain = domain.trim().toLowerCase(Locale.ROOT);
        if (domain.startsWith("*.")) domain = domain.substring(2);
        if (domain.startsWith("||")) domain = domain.substring(2);
        while (domain.endsWith("^") || domain.endsWith("/")) domain = domain.substring(0, domain.length() - 1);
        if (domain.startsWith("www.")) domain = domain.substring(4);
        if (domain.length() < 4 || domain.length() > 253 || domain.indexOf('.') < 1) return null;
        if (domain.equals("localhost") || domain.endsWith(".localhost") || domain.endsWith(".local")
                || domain.endsWith(".lan") || domain.equals("localdomain") || domain.equals("home.arpa")) return null;
        if (domain.matches("[0-9.]+")) return null;
        String[] labels = domain.split("\\.");
        for (String label : labels) {
            if (label.isEmpty() || label.length() > 63 || !label.matches("[a-z0-9](?:[a-z0-9-]*[a-z0-9])?")) return null;
        }
        return domain;
    }

    private static String[] readCache(Context context) {
        File file = new File(context.getFilesDir(), "adblock-domains.txt");
        if (!file.isFile() || file.length() < 100) return new String[0];
        Set<String> domains = new LinkedHashSet<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8), 32768)) {
            String line;
            while ((line = reader.readLine()) != null && domains.size() < MAX_DOMAINS) {
                String domain = parseLine(line);
                if (domain != null) domains.add(domain);
            }
        } catch (Throwable e) {
            Log.w(TAG, "Cache read failed", e);
            return new String[0];
        }
        List<String> sorted = new ArrayList<>(domains);
        Collections.sort(sorted);
        return sorted.toArray(new String[0]);
    }

    private static boolean writeCache(Context context, Set<String> domains) {
        File target = new File(context.getFilesDir(), "adblock-domains.txt");
        File temp = new File(context.getFilesDir(), "adblock-domains.tmp");
        List<String> sorted = new ArrayList<>(domains);
        Collections.sort(sorted);
        try (BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(new FileOutputStream(temp), StandardCharsets.UTF_8), 32768)) {
            for (String domain : sorted) {
                writer.write(domain);
                writer.newLine();
            }
            writer.flush();
        } catch (Throwable e) {
            Log.w(TAG, "Cache write failed", e);
            temp.delete();
            return false;
        }
        try {
            java.nio.file.Files.move(temp.toPath(), target.toPath(),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            return true;
        } catch (Throwable e) {
            Log.w(TAG, "Cache replace failed", e);
            temp.delete();
            return false;
        }
    }
}
