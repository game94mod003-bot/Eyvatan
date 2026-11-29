#!/usr/bin/env bash
# ساخت پل TUN→SOCKS5 (hev-socks5-tunnel) با NDK و تنظیم نام کلاس JNI برای برنامه‌ی ما
set -euo pipefail
ROOT="$(pwd)"
NDK="${ANDROID_NDK_LATEST_HOME:-${ANDROID_NDK_HOME:-${ANDROID_NDK_ROOT:-}}}"
if [ -z "$NDK" ] || [ ! -d "$NDK" ]; then
  SDK="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-/usr/local/lib/android/sdk}}"
  NDK="$(ls -d "$SDK"/ndk/* 2>/dev/null | sort -V | tail -1)"
fi
if [ -z "$NDK" ] || [ ! -x "$NDK/ndk-build" ]; then echo "::error::NDK not found"; exit 1; fi
echo "NDK: $NDK"

rm -rf /tmp/hev
git clone --recursive --depth 1 https://github.com/heiher/hev-socks5-tunnel /tmp/hev
cd /tmp/hev

echo "---- JNI source (for debugging) ----"
grep -rn "PKGNAME\|CLSNAME\|TProxyService" Android.mk src/hev-jni.c 2>/dev/null | head -20 || true

# فایل JNI خود hev را با نسخه‌ی خودمان عوض می‌کنیم (بدون JNI_OnLoad، با نام‌گذاری استاندارد)
JNI="$(find . -name hev-jni.c | head -1)"
HDR="$(find . -name hev-main.h | head -1)"
if [ -z "$JNI" ] || [ -z "$HDR" ]; then echo "::error::hev-jni.c or hev-main.h not found"; find . -maxdepth 3 -name '*.c' | head -30; exit 1; fi
echo "---- hev-main.h API ----"; grep -n "hev_socks5_tunnel" "$HDR" || true
if grep -q "hev_socks5_tunnel_main_from_file" "$HDR"; then MAINFN=hev_socks5_tunnel_main_from_file
elif grep -Eq "hev_socks5_tunnel_main[[:space:]]*\(" "$HDR"; then MAINFN=hev_socks5_tunnel_main
else echo "::error::no hev_socks5_tunnel_main* in header"; exit 1; fi
REL="$(realpath --relative-to="$(dirname "$JNI")" "$HDR")"
{
  echo "#define MAINFN $MAINFN"
  if grep -q "hev_socks5_tunnel_stats" "$HDR"; then echo "#define HAVE_STATS 1"; fi
  echo "#include \"$REL\""
  cat "$ROOT/tools/abulix-jni.c"
} > "$JNI"
echo "JNI replaced: $JNI (main=$MAINFN)"

APPMK=()
if [ -f Application.mk ]; then APPMK=(NDK_APPLICATION_MK="$PWD/Application.mk"); fi
"$NDK/ndk-build" NDK_PROJECT_PATH="$PWD" APP_BUILD_SCRIPT="$PWD/Android.mk" "${APPMK[@]}" \
  APP_ABI=arm64-v8a APP_PLATFORM=android-24 \
  APP_LDFLAGS="-Wl,-z,max-page-size=16384 -Wl,-z,common-page-size=16384" APP_SUPPORT_FLEXIBLE_PAGE_SIZES=true \
  NDK_LIBS_OUT=/tmp/hev-libs NDK_OUT=/tmp/hev-obj -j"$(nproc)"

BUILT="$(find /tmp/hev-libs -name libhev-socks5-tunnel.so | grep arm64-v8a | head -1)"
if [ -z "$BUILT" ]; then echo "::error::libhev-socks5-tunnel.so was not built"; exit 1; fi
mkdir -p "$ROOT/app/src/main/jniLibs/arm64-v8a"
cp "$BUILT" "$ROOT/app/src/main/jniLibs/arm64-v8a/libhev-socks5-tunnel.so"
LIB="$ROOT/app/src/main/jniLibs/arm64-v8a/libhev-socks5-tunnel.so"
if ! grep -aq "Java_com_abulix_vpn_TProxyService_TProxyStartService" "$LIB"; then
  echo "::error::JNI symbols missing in libhev-socks5-tunnel.so"
  exit 1
fi
echo "hev OK"

# بررسی هم‌ترازی ۱۶ کیلوبایتی (اندروید ۱۶+ اگر نباشد هر بار هشدار «سازگار نیست» نشان می‌دهد)
echo "---- 16KB alignment check ----"
for f in "$LIB" "$ROOT"/app/src/main/jniLibs/arm64-v8a/*.so; do
  [ -f "$f" ] || continue
  A="$(readelf -lW "$f" 2>/dev/null | awk '$1=="LOAD"{print $NF}' | sort -u | tr '\n' ' ')"
  echo "$(basename "$f"): LOAD align = $A"
  case " $A " in *" 0x1000 "*) echo "::warning::$(basename "$f") is only 4KB aligned";; esac
done
