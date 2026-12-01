package com.abulix.vpn;

import android.net.VpnService;
import android.net.ConnectivityManager;
import android.net.Network;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/** DNS catalog with a real UDP resolver probe. Probes bypass the VPN to avoid a routing loop. */
final class DnsManager {
    static final class Server {
        final String name, ip;
        Server(String name, String ip) { this.name = name; this.ip = ip; }
        @Override public String toString() { return name + "  ·  " + ip; }
    }

    // Exactly 50 numeric IPv4 resolvers. Provider labels describe the public resolver profile.
    static final Server[] SERVERS = {
            new Server("Cloudflare · سریع", "1.1.1.1"),
            new Server("Cloudflare · ثانویه", "1.0.0.1"),
            new Server("Cloudflare · ضدبدافزار", "1.1.1.2"),
            new Server("Cloudflare · خانواده", "1.1.1.3"),
            new Server("Google Public DNS", "8.8.8.8"),
            new Server("Google · ثانویه", "8.8.4.4"),
            new Server("Quad9 · ضدبدافزار", "9.9.9.9"),
            new Server("Quad9 · ثانویه", "149.112.112.112"),
            new Server("Quad9 · ECS", "9.9.9.11"),
            new Server("Quad9 · ECS ثانویه", "149.112.112.11"),
            new Server("AdGuard · تبلیغ‌گیر", "94.140.14.14"),
            new Server("AdGuard · ثانویه", "94.140.15.15"),
            new Server("AdGuard · خانواده", "94.140.14.15"),
            new Server("AdGuard · خانواده ثانویه", "94.140.15.16"),
            new Server("AdGuard · بدون فیلتر", "94.140.14.140"),
            new Server("AdGuard · بدون فیلتر ثانویه", "94.140.14.141"),
            new Server("OpenDNS", "208.67.222.222"),
            new Server("OpenDNS · ثانویه", "208.67.220.220"),
            new Server("OpenDNS · خانواده", "208.67.222.123"),
            new Server("OpenDNS · خانواده ثانویه", "208.67.220.123"),
            new Server("Control D · عمومی", "76.76.2.0"),
            new Server("Control D · عمومی ثانویه", "76.76.10.0"),
            new Server("Control D · ضدبدافزار", "76.76.2.1"),
            new Server("Control D · ضدبدافزار ثانویه", "76.76.10.1"),
            new Server("Control D · ضدتبلیغ", "76.76.2.2"),
            new Server("Control D · ضدتبلیغ ثانویه", "76.76.10.2"),
            new Server("Control D · خانواده", "76.76.2.3"),
            new Server("Control D · خانواده ثانویه", "76.76.10.3"),
            new Server("CleanBrowsing · امنیتی", "185.228.168.9"),
            new Server("CleanBrowsing · امنیتی ثانویه", "185.228.169.9"),
            new Server("CleanBrowsing · خانواده", "185.228.168.168"),
            new Server("CleanBrowsing · خانواده ثانویه", "185.228.169.168"),
            new Server("CleanBrowsing · بزرگسالان", "185.228.168.10"),
            new Server("CleanBrowsing · بزرگسالان ثانویه", "185.228.169.11"),
            new Server("Mullvad DNS", "194.242.2.2"),
            new Server("Mullvad · ضدتبلیغ", "194.242.2.3"),
            new Server("Mullvad · سخت‌گیرانه", "194.242.2.9"),
            new Server("Mullvad · خانواده", "194.242.2.10"),
            new Server("DNS.Watch", "84.200.69.80"),
            new Server("DNS.Watch · ثانویه", "84.200.70.40"),
            new Server("DNS.SB", "185.222.222.222"),
            new Server("DNS.SB · ثانویه", "185.184.222.222"),
            new Server("Shecan · شکن", "178.22.122.100"),
            new Server("Shecan · ثانویه", "185.51.200.2"),
            new Server("Begzar · بگذر", "185.55.226.26"),
            new Server("Begzar · ثانویه", "185.55.225.25"),
            new Server("Electro · الکترو", "78.157.42.100"),
            new Server("Electro · ثانویه", "78.157.42.101"),
            new Server("403 DNS", "10.202.10.202"),
            new Server("403 DNS · ثانویه", "10.202.10.102")
    };

    /** Iranian DNS providers for DNS-based service compatibility; not a full network-unblock guarantee. */
    private static final Server[] SANCTION_SERVERS = {
            new Server("Shecan", "178.22.122.100"),
            new Server("Shecan secondary", "185.51.200.2"),
            new Server("Begzar", "185.55.226.26"),
            new Server("Begzar secondary", "185.55.225.25"),
            new Server("Electro", "78.157.42.100"),
            new Server("Electro secondary", "78.157.42.101")
    };

    private static final long CACHE_MS = 4L * 60L * 60L * 1000L;
    private DnsManager() { }

    static String primary() {
        // Iranian compatibility DNS takes precedence when its dedicated mode is enabled.
        if (Store.getB("sanctionDns", false)) {
            String iran = Store.getS("sanctionDnsLast", "178.22.122.100");
            return isValidIpv4(iran) ? iran : "178.22.122.100";
        }
        // Quad9 malware-blocking profile is an explicit safety override.
        if (Store.getB("malwareDns", false)) return "9.9.9.9";
        if (Store.getB("dnsAuto", true)) {
            String best = Store.getS("dnsAutoLast", "");
            return isValidIpv4(best) ? best : "1.1.1.1";
        }
        String manual = Store.getS("dns", "1.1.1.1");
        return isValidIpv4(manual) ? manual : "1.1.1.1";
    }

    static String choose(VpnService vpn) {
        if (Store.getB("sanctionDns", false)) return chooseSanction(vpn);
        if (Store.getB("malwareDns", false)) return "9.9.9.9";
        if (!Store.getB("dnsAuto", true)) return primary();
        long now = System.currentTimeMillis();
        String cached = Store.getS("dnsAutoLast", "");
        String networkKey = networkKey(vpn);
        boolean sameNetwork = networkKey.equals(Store.getS("dnsAutoNetwork", ""));
        if (sameNetwork && isValidIpv4(cached) && now - Store.getL("dnsAutoAt", 0) < CACHE_MS) return cached;

        // محدودکردن هم‌زمانی، فشار CPU/رادیوی گوشی را هنگام اتصال کم می‌کند.
        ExecutorService pool = Executors.newFixedThreadPool(12);
        List<Callable<Result>> jobs = new ArrayList<>();
        for (Server s : SERVERS) jobs.add(() -> probe(vpn, s.ip));
        Result best = null;
        try {
            List<Future<Result>> results = pool.invokeAll(jobs, 2600, TimeUnit.MILLISECONDS);
            for (Future<Result> f : results) {
                if (f.isCancelled()) continue;
                try {
                    Result r = f.get();
                    if (r != null && (best == null || r.ms < best.ms)) best = r;
                } catch (Throwable ignored) { }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            pool.shutdownNow();
        }
        if (best != null) {
            Store.putS("dnsAutoLast", best.ip);
            Store.putS("dnsAutoNetwork", networkKey);
            Store.putI("dnsAutoMs", best.ms);
            Store.putL("dnsAutoAt", now);
            AbulixVpnService.log("DNS auto: " + best.ip + " · " + best.ms + " ms");
            return best.ip;
        }
        String fallback = sameNetwork && isValidIpv4(cached) ? cached : "1.1.1.1";
        // primary() هم باید همین fallback را ببیند؛ اما زمان را صفر می‌گذاریم تا اتصال بعدی دوباره اسکن کند.
        Store.putS("dnsAutoLast", fallback);
        Store.putS("dnsAutoNetwork", networkKey);
        Store.putI("dnsAutoMs", -1);
        Store.putL("dnsAutoAt", 0L);
        AbulixVpnService.log("DNS probe: no response; fallback=" + fallback);
        return fallback;
    }

    private static String chooseSanction(VpnService vpn) {
        long now = System.currentTimeMillis();
        String key = networkKey(vpn);
        String cached = Store.getS("sanctionDnsLast", "");
        boolean same = key.equals(Store.getS("sanctionDnsNetwork", ""));
        if (same && isValidIpv4(cached) && now - Store.getL("sanctionDnsAt", 0L) < CACHE_MS) return cached;
        ExecutorService pool = Executors.newFixedThreadPool(SANCTION_SERVERS.length);
        List<Callable<Result>> jobs = new ArrayList<>();
        for (Server server : SANCTION_SERVERS) jobs.add(() -> probe(vpn, server.ip));
        Result best = null;
        try {
            List<Future<Result>> results = pool.invokeAll(jobs, 1800, TimeUnit.MILLISECONDS);
            for (Future<Result> future : results) {
                if (future.isCancelled()) continue;
                try {
                    Result result = future.get();
                    if (result != null && (best == null || result.ms < best.ms)) best = result;
                } catch (Throwable ignored) { }
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } finally {
            pool.shutdownNow();
        }
        String selected = best == null ? (same && isValidIpv4(cached) ? cached : "178.22.122.100") : best.ip;
        Store.putS("sanctionDnsLast", selected);
        Store.putS("sanctionDnsNetwork", key);
        Store.putI("sanctionDnsMs", best == null ? -1 : best.ms);
        Store.putL("sanctionDnsAt", best == null ? 0L : now);
        AbulixVpnService.log("DNS mode: Iranian compatibility resolver " + selected + (best == null ? " (fallback)" : " · " + best.ms + " ms"));
        return selected;
    }

    private static String networkKey(VpnService vpn) {
        try {
            ConnectivityManager cm = (ConnectivityManager) vpn.getSystemService(VpnService.CONNECTIVITY_SERVICE);
            Network active = cm == null ? null : cm.getActiveNetwork();
            return active == null ? "none" : Long.toString(active.getNetworkHandle());
        } catch (Throwable ignored) { return "unknown"; }
    }

    static boolean isValidIpv4(String value) {
        if (value == null || !value.matches("(?:[0-9]{1,3}\\.){3}[0-9]{1,3}")) return false;
        String[] parts = value.split("\\.");
        for (String p : parts) {
            try { int n = Integer.parseInt(p); if (n < 0 || n > 255) return false; }
            catch (NumberFormatException e) { return false; }
        }
        return true;
    }

    private static final class Result {
        final String ip; final int ms;
        Result(String ip, int ms) { this.ip = ip; this.ms = ms; }
    }

    private static Result probe(VpnService vpn, String ip) {
        int id = new Random().nextInt(65536);
        byte[] q = query(id);
        long start = System.nanoTime();
        try (DatagramSocket socket = new DatagramSocket()) {
            if (!vpn.protect(socket)) return null;
            socket.setSoTimeout(650);
            InetAddress dst = InetAddress.getByName(ip);
            socket.send(new DatagramPacket(q, q.length, dst, 53));
            byte[] b = new byte[512];
            DatagramPacket p = new DatagramPacket(b, b.length);
            socket.receive(p);
            if (p.getLength() < 12) return null;
            int rid = ((b[0] & 255) << 8) | (b[1] & 255);
            int flags = ((b[2] & 255) << 8) | (b[3] & 255);
            int answers = ((b[6] & 255) << 8) | (b[7] & 255);
            if (rid != id || (flags & 0x8000) == 0 || (flags & 0x000F) != 0 || answers < 1) return null;
            int ms = (int) Math.max(1, TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start));
            return new Result(ip, ms);
        } catch (Throwable ignored) { return null; }
    }

    private static byte[] query(int id) {
        byte[] name = "example.com".getBytes(StandardCharsets.US_ASCII);
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream(32);
        out.write((id >>> 8) & 255); out.write(id & 255);
        out.write(1); out.write(0); // RD
        out.write(0); out.write(1); // QDCOUNT
        out.write(0); out.write(0); out.write(0); out.write(0);
        out.write(0); out.write(0);
        int start = 0;
        while (start < name.length) {
            int end = start;
            while (end < name.length && name[end] != '.') end++;
            out.write(end - start);
            out.write(name, start, end - start);
            start = end + 1;
        }
        out.write(0); out.write(0); out.write(1); out.write(0); out.write(1); // A / IN
        return out.toByteArray();
    }
}
