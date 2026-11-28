package com.abulix.vpn;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** استخراج هوشمند لینک‌ها از هر محتوایی: base64، متن ساده، چسبیده به هم، JSON، دو بار base64 و … */
final class Importer {
    static final class Result {
        final List<String> links = new ArrayList<>();
        final Map<String, Integer> skipped = new LinkedHashMap<>();
        int bad;
        String skippedText() {
            StringBuilder sb = new StringBuilder();
            for (Map.Entry<String, Integer> e : skipped.entrySet()) { if (sb.length() > 0) sb.append("، "); sb.append(e.getKey()).append(" ×").append(e.getValue()); }
            if (bad > 0) { if (sb.length() > 0) sb.append("، "); sb.append("نامعتبر ×").append(bad); }
            return sb.toString();
        }
    }

    private static final Pattern SCHEME = Pattern.compile(
            "(?i)(?<![a-z0-9])(vless|vmess|trojan|ssr|ss|hysteria2|hy2|hysteria|tuic|socks5|socks|wireguard|wg|ssh|npvt-ssh|npv|slowdns|anytls|mieru|naive)://");

    private static String tryB64(String x) {
        String s = x.trim().replaceAll("\\s", "");
        if (s.length() < 8 || !s.matches("[A-Za-z0-9+/=_-]+")) return null;
        try { return Cfg.b64(s); } catch (Exception e) { return null; }
    }

    static Result extract(String body) {
        Result r = new Result();
        String t = body.replace("\uFEFF", "").replace("\\/", "/").trim();
        List<String> texts = new ArrayList<>();
        texts.add(t);
        if (!t.contains("://")) {
            String d = tryB64(t);
            if (d != null) {
                texts.add(d);
                if (!d.contains("://")) { String d2 = tryB64(d); if (d2 != null) texts.add(d2); }
            }
        }
        for (String line : t.split("\\r?\\n")) {
            line = line.trim();
            if (line.length() > 30 && !line.contains("://")) {
                String d = tryB64(line);
                if (d != null && d.contains("://")) texts.add(d);
            }
        }
        Set<String> seen = new LinkedHashSet<>();
        for (String text : texts) {
            for (String line : text.split("\\r?\\n")) {
                Matcher m = SCHEME.matcher(line);
                List<Integer> starts = new ArrayList<>();
                while (m.find()) starts.add(m.start());
                for (int i = 0; i < starts.size(); i++) {
                    int s = starts.get(i), e = i + 1 < starts.size() ? starts.get(i + 1) : line.length();
                    String link = line.substring(s, e).trim().replaceAll("[\"',;<>\\\\]+$", "");
                    String sch = link.substring(0, link.indexOf("://")).toLowerCase();
                    if (!Cfg.supported(link)) { r.skipped.merge(sch, 1, Integer::sum); continue; }
                    if (!seen.add(link)) continue;
                    if (Cfg.parse(link) == null) { r.bad++; continue; }
                    r.links.add(link);
                }
            }
        }
        return r;
    }
}
