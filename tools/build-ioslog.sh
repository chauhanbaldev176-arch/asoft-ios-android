#!/bin/bash
# The reader of iOS 27's log (Share iOS's log) for the app: OneiOS's ioslog tool built for arm64 Android, into
# app/src/oneios/jniLibs/arm64-v8a/libioslog.so (git-ignored, like libxnuhost.so: every build carries it, no commit does).
#   bash tools/build-ioslog.sh            (in WSL; the Rust toolchain with the aarch64-linux-android target and an Android NDK)
# ONEIOS: the OneiOS checkout (default /root/work/oneios); NDK: the NDK folder (default /root/android-build/ndk, r29);
# WORK: where the copy of oneios-tool is built (default /root/android-build/ioslog-build, kept, so that a second build is fast).
# Nothing is downloaded when the cargo caches hold the crates (macos-unifiedlogs is a git dependency, pinned by Cargo.lock).
set -eu
HERE=$(cd "$(dirname "$0")/.." && pwd)
ONEIOS=${ONEIOS:-/root/work/oneios}
NDK=${NDK:-/root/android-build/ndk}
WORK=${WORK:-/root/android-build/ioslog-build}
API=${API:-24}
export PATH="$HOME/.cargo/bin:$PATH"
TOOL=$ONEIOS/tools/oneios-tool
BIN=$(echo "$NDK"/toolchains/llvm/prebuilt/*/bin)
[ -x "$BIN/aarch64-linux-android$API-clang" ] || { echo "build-ioslog: no aarch64-linux-android$API-clang in $BIN" >&2; exit 1; }
[ -f "$TOOL/Cargo.toml" ] || { echo "build-ioslog: no oneios-tool in $ONEIOS" >&2; exit 1; }
mkdir -p "$WORK"
# a copy of the workspace (the checkout stays as it is), our crate added as a member
rsync -a --delete --exclude target --exclude tests "$TOOL/" "$WORK/"
rm -rf "$WORK/crates/asoft-ioslog"
mkdir -p "$WORK/crates/asoft-ioslog"
cp -r "$HERE/tools/ioslog-android/Cargo.toml" "$HERE/tools/ioslog-android/src" "$WORK/crates/asoft-ioslog/"
cd "$WORK"
# the libc crate has no copy_file_range for Android (the seed writer uses it; ioslog never does): the system call instead
sed -i 's/libc::copy_file_range(/libc::syscall(libc::SYS_copy_file_range as libc::c_long, /' crates/oneios-image/src/seed.rs
export CC_aarch64_linux_android=$BIN/aarch64-linux-android$API-clang
export AR_aarch64_linux_android=$BIN/llvm-ar
export CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER=$BIN/aarch64-linux-android$API-clang
export CARGO_PROFILE_RELEASE_STRIP=true
cargo build --release --offline --target aarch64-linux-android -p asoft-ioslog
OUT=$HERE/app/src/oneios/jniLibs/arm64-v8a
mkdir -p "$OUT"
cp target/aarch64-linux-android/release/asoft-ioslog "$OUT/libioslog.so"
ls -l "$OUT/libioslog.so"
sha256sum "$OUT/libioslog.so"
echo "built from OneiOS $(git -C "$ONEIOS" rev-parse --short HEAD) (its working tree may hold other changes)"
want=$(python3 -I -c 'import json,sys; print(json.load(open(sys.argv[1]))["ioslog"]["sha256"])' "$HERE/app/src/main/assets/hosted/runtime.json")
got=$(sha256sum "$OUT/libioslog.so" | cut -d' ' -f1)
if [ "$got" != "$want" ]; then
    echo "build-ioslog: libioslog.so is $got, runtime.json (ioslog) records $want" >&2
    exit 1
fi
echo "build-ioslog: the hash runtime.json records"
