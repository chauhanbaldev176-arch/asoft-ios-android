#!/bin/bash
# iOS 27's engine (libxnuhost.so) from its public source and the patches in engine/, on Linux x86_64:
#   NDK=<sdk>/ndk/29.0.13846066 bash tools/build-engine.sh
# It needs git, curl, make, gcc, meson, ninja, pkg-config and python3. The result goes to app/src/oneios/jniLibs/arm64-v8a, and
# its size and SHA-256 into app/src/main/assets/hosted/runtime.json, which the app and tools/build-from-release.sh check.
# WORK (default ~/.cache/asoft-engine) keeps the sources and the static libraries for the next build. The hash depends on
# WORK (the libraries' prefix is in the file) and on the NDK.
set -euo pipefail
ROOT=$(cd "$(dirname "$0")/.." && pwd)
SOURCE=https://github.com/alpersamur3/asoft-hosted
COMMIT=1fdda34971a6e85e234e20c5048365165d9d9fed
VIRGL=https://github.com/Droid-VM/virglrenderer
VIRGL_COMMIT=7e17c8e814e963912fc1e4e737137a31b5efa027
: "${NDK:?set NDK to the folder of NDK r29 (29.0.13846066)}"
export NDK
WORK=${WORK:-$HOME/.cache/asoft-engine}
JOBS=${JOBS:-$(nproc)}
PREFIX=$WORK/slirp-deps/prefix
mkdir -p "$WORK"

# a checkout of our own at a commit, without the changes of an earlier build
checkout() {
    local dir=$1 url=$2 commit=$3
    [ -d "$dir/.git" ] || git init -q "$dir"
    git -C "$dir" cat-file -e "$commit^{commit}" 2>/dev/null || git -C "$dir" fetch -q --depth 1 "$url" "$commit"
    git -C "$dir" checkout -q --force --detach "$commit"
    git -C "$dir" clean -qfdx -e engine/external
}
checkout "$WORK/asoft-hosted" "$SOURCE" "$COMMIT"
checkout "$WORK/asoft-hosted/engine/external/virglrenderer" "$VIRGL" "$VIRGL_COMMIT"
for p in "$ROOT"/engine/*.patch; do git -C "$WORK/asoft-hosted" apply "$p"; done

RUNTIME=$WORK/asoft-hosted/engine/runtime
JOBS=$JOBS bash "$RUNTIME/bridges/user/deps/build-deps.sh" "$PREFIX" > "$WORK/deps.log" 2>&1 || { tail -20 "$WORK/deps.log" >&2; exit 1; }
make -C "$RUNTIME/xnuhost" -j"$JOBS" build/android/xnuhost NDK="$NDK" SLIRP="$PREFIX" > "$WORK/engine.log" 2>&1 || { tail -20 "$WORK/engine.log" >&2; exit 1; }

OUT=$ROOT/app/src/oneios/jniLibs/arm64-v8a/libxnuhost.so
mkdir -p "$(dirname "$OUT")"
"$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-strip" -o "$OUT" "$RUNTIME/xnuhost/build/android/xnuhost"
python3 -I - "$ROOT/app/src/main/assets/hosted/runtime.json" "$OUT" <<'PY'
import hashlib, re, sys
data = open(sys.argv[2], "rb").read()
sha = hashlib.sha256(data).hexdigest()
text = open(sys.argv[1], encoding="utf-8").read()
# the engine's own two lines, the rest of the file as it is
text, n = re.subn(r'("file": "libxnuhost\.so",\s*"size": )\d+(,\s*"sha256": ")[0-9a-f]{64}"', lambda m: "%s%d%s%s\"" % (m[1], len(data), m[2], sha), text)
assert n == 1, "runtime.json has no engine entry of the form this script knows"
open(sys.argv[1], "w", encoding="utf-8", newline="\n").write(text)
print("%s  libxnuhost.so (%d bytes), written to runtime.json" % (sha, len(data)))
PY
