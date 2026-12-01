#!/usr/bin/env bash
# Fetch Xray for ARM64, sing-box for ARM64 + ARMv7, plus Iranian route rule sets.
set -euo pipefail
T="$(mktemp -d)"
trap 'rm -rf "$T"' EXIT
AUTH=()
if [ -n "${GITHUB_TOKEN:-}" ]; then AUTH=(-H "Authorization: Bearer ${GITHUB_TOKEN}"); fi
latest() { curl -fsSL "${AUTH[@]}" "https://api.github.com/repos/$1/releases/latest"; }

echo "== Xray-core (arm64 only) =="
OUT64="app/src/main/jniLibs/arm64-v8a"
mkdir -p "$OUT64"
XURL="$(latest XTLS/Xray-core | jq -r '.assets[] | select(.name=="Xray-android-arm64-v8a.zip") | .browser_download_url' | head -1)"
if [ -z "$XURL" ]; then echo "::error::Xray android arm64 asset not found"; exit 1; fi
curl -fsSL "$XURL" -o "$T/xray.zip"
unzip -o -q "$T/xray.zip" -d "$T/xray"
cp "$T/xray/xray" "$OUT64/libxray.so"; chmod +x "$OUT64/libxray.so"
echo "Xray OK: $XURL"

echo "== sing-box (arm64 + armv7) =="
SB_RELEASE="$(latest SagerNet/sing-box)"
for entry in "arm64-v8a:android-arm64" "armeabi-v7a:android-arm"; do
  ABI="${entry%%:*}"; ASSET="${entry#*:}"
  OUT="app/src/main/jniLibs/$ABI"; mkdir -p "$OUT"
  SURL="$(printf '%s' "$SB_RELEASE" | jq -r --arg a "$ASSET" '.assets[] | select(.name|test($a + "\\.tar\\.gz$")) | .browser_download_url' | head -1 || true)"
  if [ -z "$SURL" ]; then
    echo "::warning::sing-box $ABI release asset not found"; continue
  fi
  curl -fsSL "$SURL" -o "$T/sb-$ABI.tgz"
  mkdir -p "$T/sb-$ABI"; tar -xzf "$T/sb-$ABI.tgz" -C "$T/sb-$ABI"
  SB="$(find "$T/sb-$ABI" -type f -name sing-box | head -1)"
  if [ -z "$SB" ]; then echo "::error::sing-box binary missing for $ABI"; exit 1; fi
  cp "$SB" "$OUT/libsingbox.so"; chmod +x "$OUT/libsingbox.so"
  echo "sing-box $ABI OK: $SURL"
done
[ -f "app/src/main/jniLibs/arm64-v8a/libsingbox.so" ] || { echo "::error::arm64 sing-box missing"; exit 1; }
[ -f "app/src/main/jniLibs/armeabi-v7a/libsingbox.so" ] || { echo "::error::armv7 sing-box missing"; exit 1; }

# Xray's legacy .dat files support Iranian direct routing in the Xray core.
echo "== Xray geo files =="
ASSETS="app/src/main/assets"; mkdir -p "$ASSETS"
GBASE="https://github.com/chocolate4u/Iran-v2ray-rules/releases/latest/download"
for f in geoip.dat geosite.dat; do
  if curl -fsSL --retry 3 --max-time 120 "$GBASE/$f" -o "$ASSETS/$f" && [ "$(stat -c%s "$ASSETS/$f")" -gt 10000 ]; then
    echo "$f OK ($(stat -c%s "$ASSETS/$f") bytes)"
  else rm -f "$ASSETS/$f"; echo "::warning::$f unavailable; domain fallback stays enabled"; fi
done

# sing-box 1.8+ binary route sets (the project documents these exact asset names/URLs).
IRBASE="https://raw.githubusercontent.com/Chocolate4U/Iran-sing-box-rules/rule-set"
for f in geoip-ir.srs geosite-ir.srs; do
  if curl -fsSL --retry 3 --max-time 120 "$IRBASE/$f" -o "$ASSETS/$f" && [ "$(stat -c%s "$ASSETS/$f")" -gt 100 ]; then
    echo "$f OK ($(stat -c%s "$ASSETS/$f") bytes)"
  else rm -f "$ASSETS/$f"; echo "::warning::$f unavailable; .ir domain fallback stays enabled"; fi
done
python3 tools/build_adblock.py
ls -la "$OUT64" app/src/main/jniLibs/armeabi-v7a "$ASSETS"
