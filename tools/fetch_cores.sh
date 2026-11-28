#!/usr/bin/env bash
# دانلود هسته‌های Xray و sing-box (نسخه‌ی اندروید arm64) و گذاشتن‌شان کنار کتابخانه‌های برنامه
set -euo pipefail
OUT="app/src/main/jniLibs/arm64-v8a"
mkdir -p "$OUT"
T="$(mktemp -d)"
AUTH=()
if [ -n "${GITHUB_TOKEN:-}" ]; then AUTH=(-H "Authorization: Bearer ${GITHUB_TOKEN}"); fi
latest() { curl -fsSL "${AUTH[@]}" "https://api.github.com/repos/$1/releases/latest"; }

echo "== Xray-core =="
XURL="$(latest XTLS/Xray-core | jq -r '.assets[] | select(.name=="Xray-android-arm64-v8a.zip") | .browser_download_url' | head -1)"
if [ -z "$XURL" ]; then echo "::error::Xray android asset not found"; exit 1; fi
curl -fsSL "$XURL" -o "$T/xray.zip"
unzip -o -q "$T/xray.zip" -d "$T/xray"
cp "$T/xray/xray" "$OUT/libxray.so"
chmod +x "$OUT/libxray.so"
echo "Xray OK: $XURL"

echo "== sing-box =="
SURL="$(latest SagerNet/sing-box | jq -r '.assets[] | select(.name|test("android-arm64\\.tar\\.gz$")) | .browser_download_url' | head -1 || true)"
if [ -n "$SURL" ]; then
  curl -fsSL "$SURL" -o "$T/sb.tgz"
  mkdir -p "$T/sb" && tar -xzf "$T/sb.tgz" -C "$T/sb"
  SB="$(find "$T/sb" -type f -name sing-box | head -1)"
  if [ -n "$SB" ]; then cp "$SB" "$OUT/libsingbox.so"; chmod +x "$OUT/libsingbox.so"; echo "sing-box OK: $SURL"; fi
fi
if [ ! -f "$OUT/libsingbox.so" ]; then
  echo "::warning::sing-box android build not found; app will run with Xray only"
fi
ls -la "$OUT"

# فایل‌های geoip/geosite برای مستقیم‌کردن ایران (اختیاری؛ اگر دانلود نشد برنامه فقط با لیست دامنه‌ها کار می‌کند)
echo "== geo files (Iran rules) =="
ASSETS="app/src/main/assets"
mkdir -p "$ASSETS"
GBASE="https://github.com/chocolate4u/Iran-v2ray-rules/releases/latest/download"
for f in geoip.dat geosite.dat; do
  if curl -fsSL --retry 3 --max-time 120 "$GBASE/$f" -o "$ASSETS/$f" && [ "$(stat -c%s "$ASSETS/$f")" -gt 10000 ]; then
    echo "$f OK ($(stat -c%s "$ASSETS/$f") bytes)"
  else
    rm -f "$ASSETS/$f"
    echo "::warning::$f could not be downloaded; Iran direct-routing will use the domain list only"
  fi
done
ls -la "$ASSETS" || true
