#!/bin/bash
# bash tests/follow.sh [--compile-only | --live]   (set ANDROID_SERIAL to choose a device)
set -euo pipefail
umask 077
case "$#:${1:-}" in
    0:) test_class=FollowTest ;;
    1:--compile-only) test_class="" ;;
    1:--live) test_class=LiveWarningsTest ;;
    *) echo "Usage: bash tests/follow.sh [--compile-only | --live]" >&2; exit 2 ;;
esac
cd "$(dirname "$0")/.."
tools=../.skybook-build/tools
jdk="$tools/jdk/Contents/Home/bin"
bt="$tools/android-37.0"
platform="$tools/android.jar"
work="$(mktemp -d "${TMPDIR:-/tmp}/skybook-tests.XXXXXXXX")"
remote=""
cleanup() {
    if [[ -n "$remote" ]]; then
        adb shell "rm -f '$remote/classes.dex' && rmdir '$remote'"
    fi
    rm -rf "$work"
}
trap cleanup EXIT
mkdir "$work"/{gen,classes,dex}
"$bt/aapt2" compile --dir res -o "$work/res.zip"
"$bt/aapt2" link -o "$work/res.apk" -I "$platform" --manifest AndroidManifest.xml \
    --java "$work/gen" "$work/res.zip"
"$jdk/javac" -encoding UTF-8 -source 8 -target 8 -proc:none -g:none \
    -bootclasspath "$platform:$bt/core-lambda-stubs.jar" -classpath "$work/classes" \
    -d "$work/classes" "$work/gen/cn/local/skybook/R.java" src/cn/local/skybook/*.java tests/*.java
"$jdk/java" -cp "$bt/lib/d8.jar" com.android.tools.r8.D8 --release --min-api 28 --lib "$platform" \
    --output "$work/dex" "$work/classes/cn/local/skybook/"*.class
if [[ -z "$test_class" ]]; then exit 0; fi
path="$(adb shell mktemp -d /data/local/tmp/skybook-tests.XXXXXXXX)"
[[ "$path" =~ ^/data/local/tmp/skybook-tests\.[a-zA-Z0-9]+$ ]]
remote="$path"
adb push "$work/dex/classes.dex" "$remote/classes.dex"
adb shell "chmod 400 '$remote/classes.dex' && CLASSPATH='$remote/classes.dex' app_process /system/bin cn.local.skybook.$test_class"
