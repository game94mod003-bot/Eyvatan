package com.abulix.vpn;

import android.util.Base64;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.File;
import java.net.URLDecoder;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** پارس لینک‌های کانفیگ و ساخت JSON برای Xray و sing-box */
final class Cfg {
    static final int SOCKS = 10808;

    /** پوشه‌ی فایل‌های geoip/geosite (توسط سرویس تنظیم می‌شود) */
    static volatile File assetDir;
    /** اگر هسته به‌خاطر فایل geo بالا نیامد، یک بار بدون آن‌ها تلاش می‌کنیم */
    static volatile boolean noGeo = false;

    static final class Node {
        String link, proto, name = "", host = "", id = "", method = "";
        int port = 443, aid = 0;
        final Map<String, String> q = new HashMap<>();
        String addr = "";
        String g(String k) { String v = q.get(k); return v == null ? "" : v; }
        /** آدرس واقعی اتصال (IP حل‌شده)؛ نام اصلی سرور در SNI/Host می‌ماند */
        String a() { return addr == null || addr.isEmpty() ? host : addr; }
        /** Host برای ws/httpupgrade/xhttp */
        String hh() { return !g("hostH").isEmpty() ? g("hostH") : !g("sni").isEmpty() ? g("sni") : host; }
        /** پروتکل‌های مبتنی بر UDP (TCP-ping برایشان بی‌معنی است) */
        boolean udp() { return proto.equals("hysteria2") || proto.equals("hysteria") || proto.equals("tuic"); }
        /** پروتکل‌هایی که فقط sing-box بلدشان است */
        boolean singOnly() { return udp() || proto.equals("anytls"); }
    }

    static final class Built { String json, lib, core; }

    // ---------- helpers ----------
    static String dec(String s) {
        try { return URLDecoder.decode(s.replace("+", "%2B"), "UTF-8"); } catch (Exception e) { return s; }
    }
    /** مثل dec ولی + را فاصله می‌کند (برای نام‌ها و مقادیر query) */
    static String decQ(String s) { try { return URLDecoder.decode(s, "UTF-8"); } catch (Exception e) { return s; } }

    static String b64(String s) {
        s = s.trim().replace('-', '+').replace('_', '/').replaceAll("\\s", "");
        while (s.length() % 4 != 0) s += "=";
        return new String(Base64.decode(s, Base64.DEFAULT), java.nio.charset.StandardCharsets.UTF_8);
    }

    private static void hostPort(Node n, String hp) {
        hp = hp.trim();
        int sl = hp.indexOf('/');
        if (sl >= 0 && !hp.startsWith("[")) hp = hp.substring(0, sl);
        else if (sl >= 0) { int e0 = hp.indexOf(']'); if (sl > e0) hp = hp.substring(0, sl); }
        if (hp.startsWith("[")) {
            int e = hp.indexOf(']');
            n.host = hp.substring(1, e);
            if (hp.length() > e + 2) n.port = Integer.parseInt(hp.substring(e + 2).trim());
        } else {
            int c = hp.lastIndexOf(':');
            if (c > 0) { n.host = hp.substring(0, c); n.port = Integer.parseInt(hp.substring(c + 1).trim()); }
            else n.host = hp;
        }
    }

    private static void query(Node n, String qs) {
        if (qs == null || qs.isEmpty()) return;
        for (String kv : qs.split("&")) {
            int e = kv.indexOf('=');
            if (e > 0) n.q.put(kv.substring(0, e), decQ(kv.substring(e + 1)));
        }
    }

    private static void norm(Node n) {
        String t = n.g("type"); if (!t.isEmpty() && n.g("net").isEmpty()) n.q.put("net", t);
        if (n.g("net").isEmpty()) n.q.put("net", "tcp");
        String s = n.g("security"); if (!s.isEmpty()) n.q.put("sec", s);
        if (n.g("sec").isEmpty()) n.q.put("sec", n.proto.equals("trojan") || n.udp() || n.proto.equals("anytls") ? "tls" : "none");
        if (n.g("insecure").isEmpty()) {
            String a = n.g("allowInsecure");
            if (a.isEmpty()) a = n.g("allow_insecure");
            n.q.put("insecure", a);
        }
        if (n.g("svc").isEmpty()) n.q.put("svc", n.g("serviceName"));
        if (n.g("hostH").isEmpty()) n.q.put("hostH", n.g("host"));
        if (n.name.isEmpty()) n.name = n.host + ":" + n.port;
    }

    static Node parse(String link) {
        try {
            link = link.trim();
            int h = link.indexOf("://");
            if (h < 0) return null;
            String sch = link.substring(0, h).toLowerCase(Locale.ROOT);
            String rest = link.substring(h + 3);
            Node n = new Node(); n.link = link;
            int f = rest.indexOf('#');
            if (f >= 0) { n.name = decQ(rest.substring(f + 1)).trim(); rest = rest.substring(0, f); }

            if (sch.equals("vmess")) {
                JSONObject j = new JSONObject(b64(rest));
                n.proto = "vmess"; n.host = j.optString("add").trim(); n.port = Integer.parseInt(j.optString("port", "443").trim());
                n.id = j.optString("id"); String aid = j.optString("aid", "0"); n.aid = aid.isEmpty() ? 0 : Integer.parseInt(aid.trim());
                n.method = j.optString("scy", "auto");
                if (n.name.isEmpty()) n.name = j.optString("ps");
                String net = j.optString("net", "tcp");
                n.q.put("net", net.isEmpty() ? "tcp" : net);
                n.q.put("sec", j.optString("tls").equals("tls") ? "tls" : "none");
                n.q.put("sni", j.optString("sni"));
                n.q.put("host", j.optString("host"));
                n.q.put("path", j.optString("path"));
                if (net.equals("grpc")) n.q.put("svc", j.optString("path"));
                if (net.equals("kcp") || net.equals("mkcp")) n.q.put("seed", j.optString("path"));
                n.q.put("alpn", j.optString("alpn"));
                n.q.put("fp", j.optString("fp"));
                n.q.put("headerType", j.optString("type"));
                n.q.put("allowInsecure", j.optString("allowInsecure", "0"));
                norm(n);
                return n.host.isEmpty() ? null : n;
            }

            String qs = "";
            int qi = rest.indexOf('?');
            if (qi >= 0) { qs = rest.substring(qi + 1); rest = rest.substring(0, qi); }
            if (rest.endsWith("/")) rest = rest.substring(0, rest.length() - 1);
            query(n, qs);

            if (sch.equals("hysteria")) {
                n.proto = "hysteria";
                hostPort(n, rest);
                n.id = n.g("auth");
                if (n.g("sni").isEmpty()) n.q.put("sni", n.g("peer"));
                n.q.put("sec", "tls");
                norm(n);
                return n.host.isEmpty() ? null : n;
            }

            if (sch.equals("ss")) {
                n.proto = "ss";
                String ui, hp;
                int at = rest.lastIndexOf('@');
                if (at >= 0) {
                    ui = rest.substring(0, at); hp = rest.substring(at + 1);
                    if (!ui.contains(":")) ui = b64(dec(ui)); else ui = dec(ui);
                } else {
                    String all = b64(rest);
                    at = all.lastIndexOf('@');
                    ui = all.substring(0, at); hp = all.substring(at + 1);
                }
                int c = ui.indexOf(':');
                n.method = ui.substring(0, c); n.id = ui.substring(c + 1);
                hostPort(n, hp);
                norm(n);
                return n.host.isEmpty() ? null : n;
            }

            if (sch.equals("socks") || sch.equals("socks5")) {
                n.proto = "socks";
                String ui = "", hp = rest;
                int a0 = rest.lastIndexOf('@');
                if (a0 >= 0) {
                    ui = rest.substring(0, a0); hp = rest.substring(a0 + 1);
                    if (!ui.contains(":")) { try { ui = b64(dec(ui)); } catch (Exception e) { ui = dec(ui); } }
                }
                int c0 = ui.indexOf(':');
                if (c0 >= 0) { n.id = dec(ui.substring(0, c0)); n.q.put("pw", dec(ui.substring(c0 + 1))); }
                else n.id = dec(ui);
                hostPort(n, hp);
                norm(n);
                return n.host.isEmpty() ? null : n;
            }

            if (sch.equals("http")) {
                n.proto = "http"; n.port = 8080;
                String ui = "", hp = rest;
                int a0 = rest.lastIndexOf('@');
                if (a0 >= 0) {
                    ui = rest.substring(0, a0); hp = rest.substring(a0 + 1);
                    int c0 = ui.indexOf(':');
                    if (c0 >= 0) { n.id = dec(ui.substring(0, c0)); n.q.put("pw", dec(ui.substring(c0 + 1))); }
                    else n.id = dec(ui);
                }
                hostPort(n, hp);
                norm(n);
                return n.host.isEmpty() || n.port < 1 || n.port > 65535 ? null : n;
            }
            int at = rest.lastIndexOf('@');
            if (at < 0) return null;
            String user = dec(rest.substring(0, at));
            n.id = user;
            hostPort(n, rest.substring(at + 1));
            switch (sch) {
                case "vless": n.proto = "vless"; break;
                case "trojan": n.proto = "trojan"; break;
                case "hysteria2": case "hy2": n.proto = "hysteria2"; n.q.put("sec", "tls"); break;
                case "anytls": n.proto = "anytls"; break;
                case "tuic": {
                    n.proto = "tuic"; n.q.put("sec", "tls");
                    int c = user.indexOf(':');
                    if (c >= 0) { n.id = user.substring(0, c); n.q.put("pw", user.substring(c + 1)); }
                    break;
                }
                default: return null;
            }
            norm(n);
            return n.host.isEmpty() ? null : n;
        } catch (Exception e) {
            return null;
        }
    }

    static boolean supported(String line) {
        String l = line.toLowerCase(Locale.ROOT);
        return l.startsWith("vless://") || l.startsWith("vmess://") || l.startsWith("trojan://")
                || l.startsWith("ss://") || l.startsWith("hysteria2://") || l.startsWith("hy2://")
                || l.startsWith("hysteria://") || l.startsWith("tuic://") || l.startsWith("anytls://")
                || l.startsWith("socks://") || l.startsWith("socks5://");
    }

    /** کلید یکتا برای حذف کانفیگ‌های تکراری */
    static String key(Node n) {
        return n.proto + "|" + n.host.toLowerCase(Locale.ROOT) + "|" + n.port + "|" + n.id + "|" + n.g("net") + "|"
                + n.g("path") + "|" + n.g("svc") + "|" + n.g("sni") + "|" + n.g("pbk") + "|" + n.g("pw");
    }

    // ---------- JSON utils ----------
    static JSONArray arr(Object... o) { JSONArray a = new JSONArray(); for (Object x : o) a.put(x); return a; }
    static JSONArray split(String s) {
        JSONArray a = new JSONArray();
        for (String x : s.split(",")) if (!x.trim().isEmpty()) a.put(x.trim());
        return a;
    }
    static String sniOf(Node n) {
        String s = n.g("sni"); if (!s.isEmpty()) return s;
        s = n.g("hostH"); return s.isEmpty() ? n.host : s;
    }
    static boolean truthy(String s) { return s.equals("1") || s.equalsIgnoreCase("true"); }
    static int toInt(String s, int d) { try { return Integer.parseInt(s.trim()); } catch (Exception e) { return d; } }

    // ---------- rule lists ----------
    /** حالت سرعت: 0 متعادل، 1 سریع، 2 حداکثر (بافر بزرگ‌تر = توان بالاتر روی خطوط پرتأخیر؛ حافظه‌ی بیشتر فقط هنگام نیاز) */
    static int bufKb() { int m = Store.getI("speedMode", 1); return m <= 0 ? 512 : m == 1 ? 1024 : 2048; }

    /** پورت‌های بدون رمزنگاری: FTP، Telnet، SMTP، TFTP، HTTP، POP3، IMAP، SNMP، LDAP و پورت‌های جایگزین HTTP */
    static final String UNSAFE_PORTS = "21,23,25,69,80,110,143,161,389,8000,8008,8080";

    static boolean saver() { return Store.getB("dataSaver", false); }
    static String[] words(String s) { return s.trim().split("\\s+"); }

    /** تبلیغات: درجا بسته می‌شوند (blackhole) */
    static final String ADS_W = "doubleclick.net googlesyndication.com googleadservices.com adservice.google.com pagead2.googlesyndication.com tpc.googlesyndication.com "
            + "ads.youtube.com adnxs.com adcolony.com unityads.unity3d.com applovin.com applvn.com mopub.com chartboost.com vungle.com ads.tiktok.com supersonicads.com "
            + "inmobi.com startapp.com ironsrc.com ironsource.com outbrain.com taboola.com criteo.com criteo.net rubiconproject.com pubmatic.com openx.net adsrvr.org "
            + "advertising.com smaato.net tapjoy.com fyber.com digitalturbine.com liftoff.io moloco.com bidswitch.net casalemedia.com yieldmo.com 33across.com adform.net "
            + "adroll.com zedo.com revcontent.com mgid.com popads.net propellerads.com exoclick.com trafficjunky.com juicyads.com clickadu.com hilltopads.net adsterra.com "
            + "ad.xiaomi.com api.ad.xiaomi.com sdkconfig.ad.xiaomi.com adx.ads.oppomobile.com samsungads.com yektanet.com tapsell.ir adivery.com mediaad.org adad.ir "
            + "tapligh.com clickyab.com sabavision.com adro.co pushe.co monetag.com";
    /** مسدودسازی قوی: شبکه‌های تبلیغاتی بیشتر + الگوهای نام (مثل ads. و tracker.) */
    static final String PRO_W = "adsafeprotected.com moatads.com serving-sys.com adtechus.com adtech.de advertising.amazon amazon-adsystem.com a-ads.com ad-delivery.net adbrite.com adbureau.net "
            + "adcash.com adentifi.com adgrx.com adhigh.net admixer.net adscale.de adskeeper.com adspirit.de adtelligent.com adtng.com advertserve.com adzerk.net bidtheatre.com "
            + "bluekai.com bounceexchange.com brightcove-ads.com clickbooth.com cloudfront-labs.amazonaws.com contextweb.com conversantmedia.com cpmstar.com crwdcntrl.net "
            + "demdex.net districtm.io dotomi.com doubleverify.com eyeota.net getclicky.com gumgum.com imrworldwide.com indexww.com intentiq.com krxd.net lijit.com "
            + "lkqd.net mathtag.com media6degrees.com mediavine.com mookie1.com narrative.io nr-data.net onetag-sys.com openx.com optimizely.com pubmatic.com "
            + "quantcount.com revcontent.net rlcdn.com rfihub.com sharethrough.com simpli.fi smartadserver.com sovrn.com spotxchange.com stackadapt.com taboola.com "
            + "teads.tv tidaltv.com tribalfusion.com turn.com undertone.com yieldlab.net yieldmo.com zemanta.com adsymptotic.com 2mdn.net atdmt.com "
            + "ads.google.com adservice.google.ir pagead.l.google.com googleadapis.l.google.com partner.googleadservices.com ads-twitter.com ads.linkedin.com ads.pinterest.com "
            + "ads.reddit.com ads.snapchat.com ads.yahoo.com adtago.s3.amazonaws.com analyticsengine.s3.amazonaws.com advice-ads.s3.amazonaws.com "
            + "iads.apple.com metrics.apple.com notify.bugsnag.com sessions.bugsnag.com api.mixpanel.com decide.mixpanel.com cdn.mxpnl.com api.amplitude.com "
            + "events.appsflyer.com t.appsflyer.com impression.appsflyer.com app.adjust.com s.adjust.com gdpr.adjust.com ssrv.adjust.com wzrkt.com clevertap-prod.com "
            + "ads.mopub.com ads.inmobi.com ads.vungle.com ads.unity3d.com config.unityads.unity3d.com auth.unityads.unity3d.com adserver.unityads.unity3d.com "
            + "ads.applovin.com rt.applovin.com d.applovin.com a.applovin.com ms.applovin.com prod-a.applovin.com ads.admob.com googleads.g.doubleclick.net "
            + "securepubads.g.doubleclick.net static.doubleclick.net m.doubleclick.net mediavisor.doubleclick.net ad.doubleclick.net "
            + "yandexadexchange.net an.yandex.ru adfox.yandex.ru awaps.yandex.net bs.yandex.ru yabs.yandex.ru adfstat.yandex.ru "
            + "ads.bing.com a.ads.bing.com mobileads.google.com tpc.googlesyndication.com adclick.g.doubleclick.net "
            + "tapsell.ir adivery.com yektanet.com ads.yektanet.com cdn.yektanet.com adro.co mediaad.org chavoosh.ir clickyab.com tapligh.com adad.ir tagmanager.ir";
    static final String[] PRO_RX = {"regexp:^(ads?|adserv(er|ers|ice|ices)|adsystem|adtech|adx|adm|banners?|trackers?|tracking|telemetry|metrics|analytics?|pixels?|beacons?|stats?|smetrics|log|logs)[0-9-]*\\.[a-z0-9-]+\\.",
            "regexp:(^|\\.)(doubleclick|googlesyndication|googleadservices|adnxs|adsrvr|adform|criteo|taboola|outbrain|pubmatic|rubiconproject|openx)\\.",
            "regexp:^(pagead|googleads|partnerad|adsense)[0-9]*\\."};
    static boolean pro() { return Store.getB("adblockPro", true); }

    /** دامنه‌های شناخته‌شده‌ی cryptojacking / browser miners (علاوه بر فهرست پویا). */
    static final String MINER_W = "coinhive.com coin-hive.com coinhiveproxy.com authedmine.com jsecoin.com cryptoloot.pro crypto-loot.com coinimp.com coinimp.net webminepool.com webminerpool.com minero.cc minr.pw monerominer.rocks cryptonoter.com cryptonoter.io coinpot.co coinblind.com coin-have.com webmine.pro miner.pr0gramm.com 2giga.link deepminer.io p.o0bc.com hashing.win webmining.co cryptonightminer.com browsermine.com coinminerz.com";
    static final String MINER_RX = "regexp:(^|\\.)(coinhive|coin-hive|authedmine|jsecoin|cryptoloot|crypto-loot|coinimp|webminepool|webminerpool|monerominer|cryptonoter|deepminer|minero|browsermine)[0-9-]*\\.";

    /** ردیاب‌ها و آمارگیرها */
    static final String TRACK_W = "google-analytics.com analytics.google.com googletagmanager.com googletagservices.com app-measurement.com stats.g.doubleclick.net "
            + "crashlytics.com firebase-settings.crashlytics.com bat.bing.com clarity.ms scorecardresearch.com quantserve.com hotjar.com hotjar.io amplitude.com mixpanel.com "
            + "segment.io segment.com flurry.com data.flurry.com adjust.com adjust.io appsflyer.com kochava.com singular.net tenjin.io mparticle.com branch.io umeng.com "
            + "sentry.io bugsnag.com newrelic.com nr-data.net tracking.miui.com data.mistat.xiaomi.com metrics.data.hicloud.com mc.yandex.ru appmetrica.yandex.com "
            + "vortex.data.microsoft.com telemetry.microsoft.com analytics.tiktok.com log.byteoversea.com mon.snssdk.com an.facebook.com pixel.facebook.com";
    /** آپدیت‌ها و دانلودهای سنگین پس‌زمینه (فقط در حالت صرفه‌جویی یا اگر روشن کنی) */
    static final String UPD_W = "dl.google.com gvt1.com gvt2.com play-fe.googleapis.com ota.googlezip.net fota-cloud-dn.ospserver.net update.googleapis.com "
            + "windowsupdate.com delivery.mp.microsoft.com swcdn.apple.com mesu.apple.com";
    static final String[] ADS = {"doubleclick.net", "googlesyndication.com", "googleadservices.com", "adservice.google.com",
            "ads.youtube.com", "adnxs.com", "adcolony.com", "unityads.unity3d.com", "applovin.com", "mopub.com",
            "chartboost.com", "vungle.com", "ads.tiktok.com", "analytics.google.com", "app-measurement.com",
            "supersonicads.com", "inmobi.com", "startapp.com"};
    static final String[] GOOGLE_UPD = {"dl.google.com", "gvt1.com", "gvt2.com", "play-fe.googleapis.com"};
    /** سایت‌ها و سرویس‌های ایرانی که پسوندشان .ir نیست (خود .ir جداگانه با «ir» پوشش داده می‌شود) */
    static final String[] IR = {"ir", "aparat.com", "digikala.com", "filimo.com", "telewebion.com", "bale.ai", "eitaa.com",
            "gap.im", "igap.net", "sapp.ir", "shaparak.ir", "snapp.ir", "snappfood.ir", "tapsi.ir", "flightio.com",
            "jabama.com", "torob.com", "sheypoor.com", "basalam.com", "zarinpal.com", "nobitex.ir", "wallex.ir",
            "ramzinex.com", "tgju.org", "varzesh3.com", "digiato.com", "virgool.io", "fidibo.com", "taaghche.com",
            "sibche.com", "namava.ir", "bama.ir", "divar.ir", "mci.ir", "irancell.ir", "rightel.ir", "sb24.com",
            "tejaratbank.ir", "bankmellat.ir", "bmi.ir", "parsian-bank.ir", "bsi.ir", "post.ir", "ikco.ir", "dkstatics.com"};
    static final String[] PRIVATE = {"10.0.0.0/8", "172.16.0.0/12", "192.168.0.0/16", "127.0.0.0/8", "169.254.0.0/16", "100.64.0.0/10", "fc00::/7"};

    static boolean geo() {
        File d = assetDir;
        return !noGeo && d != null && new File(d, "geoip.dat").length() > 10000 && new File(d, "geosite.dat").length() > 10000;
    }

    // ---------- core selection & build ----------
    /** هسته‌ی ترکیبی: برنامه خودش بهترین هسته را انتخاب می‌کند (Xray برای VLESS/VMess/Trojan/SS/Reality/xhttp، sing-box برای Hysteria/TUIC/AnyTLS) */
    static boolean canSing(Node n) {
        String net = n.g("net");
        return !net.equals("xhttp") && !net.equals("splithttp") && !net.equals("kcp") && !net.equals("mkcp");
    }
    /** آیا هسته‌ی دیگری هم می‌تواند این کانفیگ را اجرا کند (برای تلاش دوباره اگر هسته‌ی اول بالا نیامد)؟ */
    static boolean hasAlt(Node n, String nativeDir) {
        return !n.singOnly() && canSing(n) && new File(nativeDir, "libsingbox.so").exists();
    }

    static Built build(String nativeDir, Node n) throws Exception { return build(nativeDir, n, SOCKS, false, false); }
    static Built build(String nativeDir, Node n, int port, boolean test) throws Exception { return build(nativeDir, n, port, test, false); }

    static Built build(String nativeDir, Node n, int port, boolean test, boolean alt) throws Exception {
        boolean xhttp = n.g("net").equals("xhttp") || n.g("net").equals("splithttp");
        boolean sing = n.singOnly();
        if (alt) {
            if (n.singOnly() || !canSing(n)) throw new Exception("هسته‌ی جایگزین ندارد");
            sing = true;
        }
        String have = java.util.Arrays.toString(new File(nativeDir).list());
        File sb = new File(nativeDir, "libsingbox.so");
        File xr = new File(nativeDir, "libxray.so");
        if (sing && !sb.exists()) { if (n.singOnly()) throw new Exception("این نوع کانفیگ (" + n.proto + ") به هسته sing-box نیاز دارد و در این نسخه موجود نیست"); sing = false; }
        if (!sing && !xr.exists()) { if (sb.exists() && !xhttp && canSing(n)) sing = true; else throw new Exception("هسته Xray در برنامه نیست. فایل‌های موجود: " + have); }
        Built b = new Built();
        b.core = sing ? "sing-box" : "xray";
        b.lib = sing ? "libsingbox.so" : "libxray.so";
        b.json = (sing ? singbox(n, port, test) : xray(n, port, test)).toString();
        return b;
    }

    // ---------- Xray ----------
    static JSONObject xrayStream(Node n) throws Exception {
        JSONObject s = new JSONObject();
        String net = n.g("net");
        String xn;
        switch (net) {
            case "ws": case "grpc": case "httpupgrade": case "xhttp": xn = net; break;
            case "splithttp": xn = "xhttp"; break;
            case "h2": case "http": xn = "h2"; break;
            case "kcp": case "mkcp": xn = "kcp"; break;
            default: xn = "tcp";
        }
        s.put("network", xn);
        String path = n.g("path"), host = n.hh();
        switch (xn) {
            case "ws": {
                JSONObject w = new JSONObject().put("path", path.isEmpty() ? "/" : path);
                if (!host.isEmpty()) w.put("headers", new JSONObject().put("Host", host));
                s.put("wsSettings", w); break;
            }
            case "grpc": {
                JSONObject g = new JSONObject().put("serviceName", n.g("svc"));
                if (n.g("mode").equals("multi")) g.put("multiMode", true);
                if (!n.g("authority").isEmpty()) g.put("authority", n.g("authority"));
                s.put("grpcSettings", g); break;
            }
            case "httpupgrade": s.put("httpupgradeSettings", new JSONObject().put("path", path.isEmpty() ? "/" : path).put("host", host)); break;
            case "xhttp": {
                JSONObject x = new JSONObject().put("path", path.isEmpty() ? "/" : path).put("host", host);
                if (!n.g("mode").isEmpty()) x.put("mode", n.g("mode"));
                if (!n.g("extra").isEmpty()) { try { x.put("extra", new JSONObject(n.g("extra"))); } catch (Exception ignored) { } }
                s.put("xhttpSettings", x); break;
            }
            case "h2": s.put("httpSettings", new JSONObject().put("path", path.isEmpty() ? "/" : path).put("host", split(host))); break;
            case "kcp": {
                JSONObject k = new JSONObject().put("header", new JSONObject().put("type", n.g("headerType").isEmpty() ? "none" : n.g("headerType")));
                if (!n.g("seed").isEmpty()) k.put("seed", n.g("seed"));
                s.put("kcpSettings", k); break;
            }
            default:
                if (n.g("headerType").equals("http")) {
                    JSONObject req = new JSONObject().put("version", "1.1").put("method", "GET")
                            .put("path", split(path.isEmpty() ? "/" : path))
                            .put("headers", new JSONObject().put("Host", split(host)).put("User-Agent", arr("Mozilla/5.0 (Linux; Android 13)")).put("Connection", arr("keep-alive")));
                    s.put("tcpSettings", new JSONObject().put("header", new JSONObject().put("type", "http").put("request", req)));
                }
                break;
        }
        String sec = n.g("sec");
        String fp = n.g("fp").isEmpty() ? "chrome" : n.g("fp");
        if (sec.equals("tls")) {
            s.put("security", "tls");
            JSONObject t = new JSONObject().put("serverName", sniOf(n)).put("allowInsecure", truthy(n.g("insecure"))).put("fingerprint", fp);
            if (!n.g("alpn").isEmpty()) t.put("alpn", split(n.g("alpn")));
            s.put("tlsSettings", t);
        } else if (sec.equals("reality")) {
            s.put("security", "reality");
            s.put("realitySettings", new JSONObject().put("serverName", sniOf(n)).put("fingerprint", fp)
                    .put("publicKey", n.g("pbk")).put("shortId", n.g("sid")).put("spiderX", n.g("spx")));
        } else s.put("security", "none");
        return s;
    }

    static JSONObject xray(Node n, int port, boolean test) throws Exception {
        JSONObject o = new JSONObject().put("tag", "proxy");
        switch (n.proto) {
            case "vless": {
                JSONObject u = new JSONObject().put("id", n.id).put("encryption", n.g("encryption").isEmpty() ? "none" : n.g("encryption"));
                if (!n.g("flow").isEmpty()) u.put("flow", n.g("flow"));
                o.put("protocol", "vless").put("settings", new JSONObject().put("vnext", arr(new JSONObject()
                        .put("address", n.a()).put("port", n.port).put("users", arr(u)))));
                break;
            }
            case "vmess":
                o.put("protocol", "vmess").put("settings", new JSONObject().put("vnext", arr(new JSONObject()
                        .put("address", n.a()).put("port", n.port).put("users", arr(new JSONObject()
                                .put("id", n.id).put("alterId", n.aid).put("security", n.method.isEmpty() ? "auto" : n.method))))));
                break;
            case "trojan":
                o.put("protocol", "trojan").put("settings", new JSONObject().put("servers", arr(new JSONObject()
                        .put("address", n.a()).put("port", n.port).put("password", n.id))));
                break;
            case "ss":
                o.put("protocol", "shadowsocks").put("settings", new JSONObject().put("servers", arr(new JSONObject()
                        .put("address", n.a()).put("port", n.port).put("method", n.method).put("password", n.id))));
                break;
            case "socks": {
                JSONObject sv = new JSONObject().put("address", n.a()).put("port", n.port);
                if (!n.id.isEmpty()) sv.put("users", arr(new JSONObject().put("user", n.id).put("pass", n.g("pw"))));
                o.put("protocol", "socks").put("settings", new JSONObject().put("servers", arr(sv)));
                break;
            }
            case "http": {
                JSONObject sv = new JSONObject().put("address", n.a()).put("port", n.port);
                if (!n.id.isEmpty()) sv.put("users", arr(new JSONObject().put("user", n.id).put("pass", n.g("pw"))));
                o.put("protocol", "http").put("settings", new JSONObject().put("servers", arr(sv)));
                break;
            }
            default: throw new Exception("پروتکل " + n.proto + " با Xray پشتیبانی نمی‌شود");
        }
        if (!n.proto.equals("ss") && !n.proto.equals("socks") && !n.proto.equals("http")) o.put("streamSettings", xrayStream(n));
        if (!test && (Store.getB("mux", false) || saver()) && n.g("flow").isEmpty() && !n.g("net").equals("grpc") && !n.g("net").equals("xhttp") && !n.proto.equals("socks") && !n.proto.equals("http"))
            o.put("mux", new JSONObject().put("enabled", true).put("concurrency", 8));

        JSONArray rules = new JSONArray();
        if (!test) {
            rules.put(new JSONObject().put("type", "field").put("ip", split(String.join(",", PRIVATE))).put("outboundTag", "direct"));
            if (pro()) {
                rules.put(new JSONObject().put("type", "field").put("domain", prefix("domain:", words(PRO_W))).put("outboundTag", "block"));
                rules.put(new JSONObject().put("type", "field").put("domain", plain(PRO_RX)).put("outboundTag", "block"));
            }
            if (Store.getB("blockAds", true) || pro()) {
                rules.put(new JSONObject().put("type", "field").put("domain", prefix("domain:", words(ADS_W))).put("outboundTag", "block"));
                rules.put(new JSONObject().put("type", "field").put("domain", prefix("domain:", words(MINER_W))).put("outboundTag", "block"));
                rules.put(new JSONObject().put("type", "field").put("domain", arr(MINER_RX)).put("outboundTag", "block"));
                if (geo()) rules.put(new JSONObject().put("type", "field").put("domain", arr("geosite:category-ads-all")).put("outboundTag", "block"));
                addXrayBlockRules(rules, AdBlockLists.domains());
            }
            if (Store.getB("blockTrackers", true))
                rules.put(new JSONObject().put("type", "field").put("domain", prefix("domain:", words(TRACK_W))).put("outboundTag", "block"));
            if (saver() || Store.getB("blockUpdates", false))
                rules.put(new JSONObject().put("type", "field").put("domain", prefix("domain:", words(UPD_W))).put("outboundTag", "block"));
            if (Store.getB("directIr", true)) {
                rules.put(new JSONObject().put("type", "field").put("domain", prefix("domain:", IR)).put("outboundTag", "direct"));
                if (geo()) {
                    rules.put(new JSONObject().put("type", "field").put("domain", arr("geosite:category-ir")).put("outboundTag", "direct"));
                    rules.put(new JSONObject().put("type", "field").put("ip", arr("geoip:ir")).put("outboundTag", "direct"));
                }
            }
            if (Store.getB("blockQuic", true)) rules.put(new JSONObject().put("type", "field").put("network", "udp").put("port", "443").put("outboundTag", "block"));
        }

        // حالت «به کانفیگ اعتماد ندارم»: فقط ترافیک رمزنگاری‌شده رد شود؛ HTTP و پروتکل‌های بدون رمز بسته، DNS از طریق DoH
        final boolean untrusted = !test && Store.getB("untrusted", false);
        if (untrusted) {
            JSONArray pre = new JSONArray();
            pre.put(new JSONObject().put("type", "field").put("port", "53").put("outboundTag", "dns-out"));
            pre.put(new JSONObject().put("type", "field").put("network", "tcp").put("port", UNSAFE_PORTS).put("outboundTag", "block"));
            pre.put(new JSONObject().put("type", "field").put("protocol", arr("http")).put("outboundTag", "block"));
            for (int i = 0; i < rules.length(); i++) pre.put(rules.get(i));
            rules = pre;
        }
        JSONObject dnsObj = untrusted
                ? new JSONObject().put("servers", arr("https://1.1.1.1/dns-query", "https://8.8.8.8/dns-query")).put("queryStrategy", "UseIPv4")
                : new JSONObject().put("servers", arr(DnsManager.primary())).put("queryStrategy", "UseIPv4");
        JSONObject inbound = new JSONObject().put("tag", "socks").put("listen", "127.0.0.1").put("port", port)
                .put("protocol", "socks").put("settings", new JSONObject().put("udp", true).put("auth", "noauth"));
        boolean needSniff = untrusted || pro() || Store.getB("directIr", true) || Store.getB("blockAds", true) || Store.getB("blockTrackers", true) || saver() || Store.getB("blockUpdates", false);
        if (!test && needSniff) inbound.put("sniffing", new JSONObject().put("enabled", true).put("routeOnly", true).put("destOverride", arr("http", "tls")));

        // سیاست سرعت: بافر بزرگ‌تر (قبلاً ۴ کیلوبایت بود و سرعت را خفه می‌کرد) و صبر بیشتر برای شبکه‌های کند
        JSONObject lvl = new JSONObject().put("handshake", 8).put("connIdle", 120).put("uplinkOnly", 2).put("downlinkOnly", 2).put("bufferSize", bufKb());
        JSONArray obs = arr(o,
                new JSONObject().put("tag", "direct").put("protocol", "freedom").put("settings", new JSONObject().put("domainStrategy", "UseIPv4")),
                new JSONObject().put("tag", "block").put("protocol", "blackhole"));
        if (untrusted) obs.put(new JSONObject().put("tag", "dns-out").put("protocol", "dns"));
        // فرگمنت TLS (اختیاری): اولین بسته‌ی TLS تکه‌تکه می‌شود تا فیلتر/کندکننده نتواند تشخیص دهد
        if (Store.getB("fragment", false) && !n.proto.equals("ss") && !n.proto.equals("socks") && (n.g("sec").equals("tls") || n.g("sec").equals("reality"))) {
            o.getJSONObject("streamSettings").put("sockopt", new JSONObject().put("dialerProxy", "fragment"));
            obs.put(new JSONObject().put("tag", "fragment").put("protocol", "freedom")
                    .put("settings", new JSONObject().put("fragment", new JSONObject().put("packets", "tlshello").put("length", "10-30").put("interval", "10-20"))));
        }
        return new JSONObject()
                .put("log", new JSONObject().put("loglevel", "error"))
                .put("dns", dnsObj)
                .put("policy", new JSONObject().put("levels", new JSONObject().put("0", lvl)))
                .put("inbounds", arr(inbound))
                .put("outbounds", obs)
                .put("routing", new JSONObject().put("domainStrategy", "AsIs").put("rules", rules));
    }

    static JSONArray prefix(String p, String[] a) { JSONArray r = new JSONArray(); for (String s : a) r.put(p + s); return r; }
    static JSONArray plain(String[] a) { JSONArray r = new JSONArray(); for (String s : a) r.put(s); return r; }

    /** Large DNS blocklists are split into moderate route rules to avoid giant single arrays. */
    private static void addXrayBlockRules(JSONArray rules, String[] domains) throws Exception {
        final int chunkSize = 8000;
        for (int start = 0; start < domains.length; start += chunkSize) {
            int end = Math.min(domains.length, start + chunkSize);
            String[] part = java.util.Arrays.copyOfRange(domains, start, end);
            rules.put(new JSONObject().put("type", "field").put("domain", prefix("domain:", part)).put("outboundTag", "block"));
        }
    }

    private static void addSingBoxBlockRules(JSONArray rules, String[] domains) throws Exception {
        final int chunkSize = 8000;
        for (int start = 0; start < domains.length; start += chunkSize) {
            int end = Math.min(domains.length, start + chunkSize);
            String[] part = java.util.Arrays.copyOfRange(domains, start, end);
            rules.put(new JSONObject().put("domain_suffix", plain(part)).put("action", "reject"));
        }
    }

    // ---------- sing-box ----------
    static JSONObject sbTls(Node n) throws Exception {
        JSONObject t = new JSONObject().put("enabled", true).put("server_name", sniOf(n)).put("insecure", truthy(n.g("insecure")));
        if (!n.g("alpn").isEmpty()) t.put("alpn", split(n.g("alpn")));
        else if (n.proto.equals("tuic") || n.proto.equals("hysteria2") || n.proto.equals("hysteria")) t.put("alpn", arr("h3"));
        if (!n.udp()) {
            t.put("utls", new JSONObject().put("enabled", true).put("fingerprint", n.g("fp").isEmpty() ? "chrome" : n.g("fp")));
            if (n.g("sec").equals("reality"))
                t.put("reality", new JSONObject().put("enabled", true).put("public_key", n.g("pbk")).put("short_id", n.g("sid")));
        }
        return t;
    }

    static JSONObject singbox(Node n, int port, boolean test) throws Exception {
        JSONObject o = new JSONObject().put("tag", "proxy").put("server", n.a()).put("server_port", n.port);
        switch (n.proto) {
            case "vless": o.put("type", "vless").put("uuid", n.id).put("packet_encoding", "xudp");
                if (!n.g("flow").isEmpty()) o.put("flow", n.g("flow")); break;
            case "vmess": o.put("type", "vmess").put("uuid", n.id).put("alter_id", n.aid).put("security", n.method.isEmpty() ? "auto" : n.method); break;
            case "trojan": o.put("type", "trojan").put("password", n.id); break;
            case "ss": o.put("type", "shadowsocks").put("method", n.method).put("password", n.id); break;
            case "hysteria2":
                o.put("type", "hysteria2").put("password", n.id);
                if (!n.g("obfs").isEmpty()) o.put("obfs", new JSONObject().put("type", n.g("obfs")).put("password", n.g("obfs-password")));
                if (!n.g("mport").isEmpty()) o.put("server_ports", split(n.g("mport").replace('-', ':')));
                break;
            case "hysteria":
                o.put("type", "hysteria").put("auth_str", n.id)
                        .put("up_mbps", toInt(n.g("upmbps"), 20)).put("down_mbps", toInt(n.g("downmbps"), 100));
                if (!n.g("obfsParam").isEmpty()) o.put("obfs", n.g("obfsParam"));
                break;
            case "tuic":
                o.put("type", "tuic").put("uuid", n.id).put("password", n.g("pw"))
                        .put("congestion_control", n.g("congestion_control").isEmpty() ? "bbr" : n.g("congestion_control"))
                        .put("udp_relay_mode", n.g("udp_relay_mode").isEmpty() ? "native" : n.g("udp_relay_mode"));
                break;
            case "anytls": o.put("type", "anytls").put("password", n.id); break;
            case "socks":
                o.put("type", "socks").put("version", "5");
                if (!n.id.isEmpty()) o.put("username", n.id).put("password", n.g("pw"));
                break;
            case "http":
                o.put("type", "http");
                if (!n.id.isEmpty()) o.put("username", n.id).put("password", n.g("pw"));
                break;
            default: throw new Exception("پروتکل پشتیبانی نمی‌شود");
        }
        if (!n.proto.equals("ss") && (n.g("sec").equals("tls") || n.g("sec").equals("reality") || n.udp() || n.proto.equals("anytls"))) o.put("tls", sbTls(n));
        if (n.proto.equals("vless") || n.proto.equals("vmess") || n.proto.equals("trojan")) {
            String net = n.g("net"), path = n.g("path").isEmpty() ? "/" : n.g("path"), host = n.hh();
            if (net.equals("ws")) {
                JSONObject t = new JSONObject().put("type", "ws").put("path", path);
                if (!host.isEmpty()) t.put("headers", new JSONObject().put("Host", host));
                o.put("transport", t);
            } else if (net.equals("grpc")) o.put("transport", new JSONObject().put("type", "grpc").put("service_name", n.g("svc")));
            else if (net.equals("httpupgrade")) o.put("transport", new JSONObject().put("type", "httpupgrade").put("path", path).put("host", host));
            else if (net.equals("h2") || net.equals("http")) o.put("transport", new JSONObject().put("type", "http").put("path", path).put("host", split(host)));
        }
        if (!test && (Store.getB("mux", false) || saver()) && n.g("flow").isEmpty() && (n.proto.equals("vless") || n.proto.equals("vmess") || n.proto.equals("trojan")))
            o.put("multiplex", new JSONObject().put("enabled", true).put("protocol", "h2mux").put("max_connections", 4));

        JSONArray rules = new JSONArray();
        if (!test) {
            rules.put(new JSONObject().put("action", "sniff"));
            if (Store.getB("untrusted", false)) {   // به کانفیگ اعتماد ندارم: بدون رمزنگاری رد نشود
                JSONArray pp = new JSONArray();
                for (String x : UNSAFE_PORTS.split(",")) pp.put(Integer.parseInt(x.trim()));
                rules.put(new JSONObject().put("network", "tcp").put("port", pp).put("action", "reject"));
                rules.put(new JSONObject().put("protocol", "http").put("action", "reject"));
            }
            rules.put(new JSONObject().put("ip_is_private", true).put("action", "route").put("outbound", "direct"));
            if (pro()) {
                rules.put(new JSONObject().put("domain_suffix", plain(words(PRO_W))).put("action", "reject"));
                rules.put(new JSONObject().put("domain_regex", arr("^(ads?|adserv(er|ers|ice|ices)|adsystem|adtech|adx|banners?|trackers?|tracking|telemetry|metrics|analytics?|pixels?|beacons?)[0-9-]*\\.[a-z0-9-]+\\.")).put("action", "reject"));
            }
            if (Store.getB("blockAds", true) || pro()) {
                rules.put(new JSONObject().put("domain_suffix", plain(words(ADS_W))).put("action", "reject"));
                rules.put(new JSONObject().put("domain_suffix", plain(words(MINER_W))).put("action", "reject"));
                rules.put(new JSONObject().put("domain_regex", arr("(^|\\.)(coinhive|coin-hive|authedmine|jsecoin|cryptoloot|crypto-loot|coinimp|webminepool|webminerpool|monerominer|cryptonoter|deepminer|minero|browsermine)[0-9-]*\\." )).put("action", "reject"));
                addSingBoxBlockRules(rules, AdBlockLists.domains());
            }
            if (Store.getB("blockTrackers", true)) rules.put(new JSONObject().put("domain_suffix", plain(words(TRACK_W))).put("action", "reject"));
            if (saver() || Store.getB("blockUpdates", false)) rules.put(new JSONObject().put("domain_suffix", plain(words(UPD_W))).put("action", "reject"));
            if (Store.getB("directIr", true)) rules.put(new JSONObject().put("domain_suffix", plain(IR)).put("action", "route").put("outbound", "direct"));
            if (Store.getB("blockQuic", true)) rules.put(new JSONObject().put("network", "udp").put("port", 443).put("action", "reject"));
        }

        // sing-box 1.12+ DNS schema: numeric resolver IP avoids bootstrap DNS recursion.
        // DNS is detoured through the selected proxy so app DNS queries do not leak directly.
        JSONObject dnsServer = new JSONObject()
                .put("type", "udp")
                .put("tag", "dns-main")
                .put("server", DnsManager.primary())
                .put("server_port", 53)
                .put("detour", "proxy");
        JSONObject dns = new JSONObject()
                .put("servers", arr(dnsServer))
                .put("final", "dns-main");

        JSONObject route = new JSONObject().put("rules", rules).put("final", "proxy");
        JSONArray localRuleSets = new JSONArray();
        JSONArray localRuleTags = new JSONArray();
        File ruleDir = assetDir;
        if (!test && Store.getB("directIr", true) && ruleDir != null) {
            for (String tag : new String[]{"geosite-ir", "geoip-ir"}) {
                File ruleFile = new File(ruleDir, tag + ".srs");
                if (ruleFile.isFile() && ruleFile.length() > 100) {
                    localRuleSets.put(new JSONObject().put("type", "local").put("tag", tag)
                            .put("format", "binary").put("path", ruleFile.getAbsolutePath()));
                    localRuleTags.put(tag);
                }
            }
            // Only reference rule-set tags that were actually copied into the app's files directory.
            if (localRuleSets.length() > 0) {
                rules.put(new JSONObject().put("rule_set", localRuleTags)
                        .put("action", "route").put("outbound", "direct"));
                route.put("rule_set", localRuleSets);
            }
        }
        return new JSONObject()
                .put("log", new JSONObject().put("level", "error"))
                .put("dns", dns)
                .put("inbounds", arr(new JSONObject().put("type", "socks").put("tag", "in").put("listen", "127.0.0.1").put("listen_port", port)))
                .put("outbounds", arr(o, new JSONObject().put("type", "direct").put("tag", "direct")))
                .put("route", route);
    }
}
