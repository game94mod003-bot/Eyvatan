package com.abulix.vpn;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * ضریب مصرف کانفیگ. پروتکل اشتراک ضریب را جایی اعلام نمی‌کند، پس دو منبع داریم:
 * ۱) نام کانفیگ (مثل «x2»، «×1.5»، «ضریب ۰.۵»، «2 برابر»)  ۲) اندازه‌گیری واقعی: مصرف محلی ÷ مصرفی که پنل ثبت کرده.
 */
final class Mult {
    private Mult() { }

    private static final Pattern[] P = {
            Pattern.compile("(?:ضریب|ضريب|rate|ratio|multiplier|coefficient)\\s*[:=：]?\\s*(\\d+(?:\\.\\d+)?)", Pattern.CASE_INSENSITIVE),
            Pattern.compile("(?<![\\p{L}\\d.])(\\d+(?:\\.\\d+)?)\\s*(?:[x×]|برابر|倍)(?![\\p{L}\\d])", Pattern.CASE_INSENSITIVE),
            Pattern.compile("(?<![\\p{L}\\d])[x×]\\s*(\\d+(?:\\.\\d+)?)(?![\\p{L}\\d])", Pattern.CASE_INSENSITIVE),
    };

    private static String digits(String s) {
        StringBuilder sb = new StringBuilder();
        for (char c : s.toCharArray()) {
            if (c >= '۰' && c <= '۹') sb.append((char) ('0' + (c - '۰')));
            else if (c >= '٠' && c <= '٩') sb.append((char) ('0' + (c - '٠')));
            else if (c == '٫' || c == '،' || c == '/') sb.append('.');
            else sb.append(c);
        }
        return sb.toString();
    }

    /** ضریب نوشته‌شده در نام کانفیگ، یا null اگر چیزی نوشته نشده */
    static Double fromName(String name) {
        if (name == null || name.isEmpty()) return null;
        String s = digits(name);
        for (Pattern p : P) {
            Matcher m = p.matcher(s);
            while (m.find()) {
                try {
                    double v = Double.parseDouble(m.group(1));
                    if (v >= 0 && v <= 100) return v;
                } catch (Exception ignored) { }
            }
        }
        return null;
    }

    static String fmt(double v) {
        if (Math.abs(v - Math.round(v)) < 0.005) return String.valueOf(Math.round(v));
        String s = String.format(Locale.US, "%.2f", v);
        if (s.endsWith("0")) s = s.substring(0, s.length() - 1);
        return s;
    }
}
