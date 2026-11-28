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

# نام کلاس JNI باید com.abulix.vpn.TProxyService باشد
if [ -f src/hev-jni.c ]; then
  sed -i '1i #undef PKGNAME\n#undef CLSNAME\n#define PKGNAME com/abulix/vpn\n#define CLSNAME TProxyService' src/hev-jni.c
  sed -i 's#hev/[A-Za-z0-9_]*/TProxyService#com/abulix/vpn/TProxyService#g' src/hev-jni.c
fi
sed -i -E 's#-DPKGNAME=[^ )"]*#-DPKGNAME=com/abulix/vpn#; s#-DCLSNAME=[^ )"]*#-DCLSNAME=TProxyService#' Android.mk || true

APPMK=()
if [ -f Application.mk ]; then APPMK=(NDK_APPLICATION_MK="$PWD/Application.mk"); fi
"$NDK/ndk-build" NDK_PROJECT_PATH="$PWD" APP_BUILD_SCRIPT="$PWD/Android.mk" "${APPMK[@]}" \
  APP_ABI=arm64-v8a APP_PLATFORM=android-24 \
  NDK_LIBS_OUT=/tmp/hev-libs NDK_OUT=/tmp/hev-obj -j"$(nproc)"

BUILT="$(find /tmp/hev-libs -name libhev-socks5-tunnel.so | grep arm64-v8a | head -1)"
if [ -z "$BUILT" ]; then echo "::error::libhev-socks5-tunnel.so was not built"; exit 1; fi
mkdir -p "$ROOT/app/src/main/jniLibs/arm64-v8a"
cp "$BUILT" "$ROOT/app/src/main/jniLibs/arm64-v8a/libhev-socks5-tunnel.so"
LIB="$ROOT/app/src/main/jniLibs/arm64-v8a/libhev-socks5-tunnel.so"
if ! grep -aq "com/abulix/vpn/TProxyService" "$LIB"; then
  echo "::error::JNI class name patch failed. Paste the 'JNI source' lines above to the developer."
  exit 1
fi
echo "hev OK"
