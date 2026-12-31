#!/bin/bash
# Offline build for cn.local.skybook. Only the sibling .skybook-build directory holds signing material.
set +x
set -euo pipefail
umask 077
project="$(cd "$(dirname "$0")" && pwd -P)"
root="$(cd "$project/../.skybook-build" && pwd -P)"
output="$root/天气.apk"
case "${1:-}" in
  "") ;;
  --smoke) project="$root/smoke"; output="$project/Smoke.apk" ;;
  --init-key) ;;
  *) echo "Usage: $0 [--smoke | --init-key]" >&2; exit 2 ;;
esac
die() { echo "$*" >&2; exit 1; }
tools="$root/tools"
jdk="$tools/jdk/Contents/Home"
bt="$tools/android-37.0"
platform="$tools/android.jar"
keydir="$root/keys"
keystore="$keydir/skybook.p12"
passfile="$keydir/store.pass"
pin="$keydir/certificate.sha256"
[[ -x "$jdk/bin/keytool" && -x "$jdk/bin/javac" && -x "$bt/aapt2" ]] || die "Local JDK or Android build tools missing"
[[ -d "$keydir" && ! -L "$keydir" ]] || die "Missing private signing directory"
chmod 700 "$keydir"
stage="$(mktemp -d "$root/build.XXXXXXXX")"
cleanup() {
  case "$stage" in "$root"/build.????????) find "$stage" -depth -delete ;; esac
}
trap cleanup EXIT
unset JAVA_TOOL_OPTIONS _JAVA_OPTIONS JDK_JAVA_OPTIONS CLASSPATH
export TZ=UTC JAVA_HOME="$jdk" HOME="$stage" TMPDIR="$stage"
jvm=(-XX:-UsePerfData "-Duser.home=$stage" "-Djava.io.tmpdir=$stage" -Dfile.encoding=UTF-8)
flags=(-J-XX:-UsePerfData "-J-Duser.home=$stage" "-J-Djava.io.tmpdir=$stage" -J-Dfile.encoding=UTF-8)
run_java() { "$jdk/bin/java" "${jvm[@]}" -Xmx1g "$@"; }
if [[ "${1:-}" == --init-key ]]; then
  for item in "$keystore" "$passfile" "$pin" "$output"; do
    [[ ! -e "$item" && ! -L "$item" ]] || die "Refusing to replace existing SkyBook identity or APK"
  done
  # Exclusive creation protects against concurrent initialization. Never pass a secret on the CLI.
  (set -C; /usr/bin/openssl rand -hex 32 > "$passfile")
  "$jdk/bin/keytool" "${flags[@]}" -genkeypair -noprompt -alias skybook \
    -storetype PKCS12 -keystore "$keystore" -storepass:file "$passfile" -keypass:file "$passfile" \
    -keyalg RSA -keysize 3072 -sigalg SHA256withRSA -validity 12000 -dname "CN=SkyBook"
  "$jdk/bin/keytool" "${flags[@]}" -exportcert -alias skybook -keystore "$keystore" \
    -storetype PKCS12 -storepass:file "$passfile" | shasum -a 256 | awk '{print $1}' > "$pin"
  chmod 600 "$keystore" "$passfile" "$pin"
  echo "SkyBook local signing identity initialized."
  exit 0
fi
for item in "$keystore" "$passfile" "$pin"; do
  [[ -s "$item" && ! -L "$item" ]] || die "Missing signing material. Restore the original keys directory for upgrades."
  chmod 600 "$item"
done
[[ -s "$platform" && -f "$project/AndroidManifest.xml" ]] || die "Android platform or manifest missing"
src="$project/src/cn/local/skybook"
mkdir "$stage/gen" "$stage/classes" "$stage/dex"
"$bt/aapt2" compile --dir "$project/res" -o "$stage/resources.zip"
mkdir "$stage/assets"
if [[ -d "$project/assets" ]]; then cp -R "$project/assets/." "$stage/assets/"; fi
if [[ "${1:-}" != --smoke ]]; then cp "$project/LICENSE" "$stage/assets/LICENSE"; fi
"$bt/aapt2" link -o "$stage/package.apk" -I "$platform" --manifest "$project/AndroidManifest.xml" \
  --java "$stage/gen" --min-sdk-version 28 --target-sdk-version 35 \
  -A "$stage/assets" "$stage/resources.zip"
"$bt/aapt2" dump badging "$stage/package.apk" > "$stage/info.txt"
grep -q "^package: name='cn.local.skybook'" "$stage/info.txt" || die "Unexpected package"
grep -q "^minSdkVersion:'28'" "$stage/info.txt" || die "Expected minSdk 28"
grep -q "^targetSdkVersion:'35'" "$stage/info.txt" || die "Expected targetSdk 35"
"$jdk/bin/javac" "${flags[@]}" -encoding UTF-8 -source 8 -target 8 -proc:none -g:none \
  -bootclasspath "$platform:$bt/core-lambda-stubs.jar" -classpath "$stage/classes" -d "$stage/classes" \
  "$stage/gen/cn/local/skybook/R.java" "$src/"*.java
run_java -cp "$bt/lib/d8.jar" com.android.tools.r8.D8 --release --min-api 28 --lib "$platform" \
  --output "$stage/dex" "$stage/classes/cn/local/skybook/"*.class
(cd "$stage/dex" && touch -t 200001010000.00 classes*.dex && /usr/bin/zip -X -0 -q "$stage/package.apk" classes*.dex)
"$bt/zipalign" -P 16 4 "$stage/package.apk" "$stage/aligned.apk"
run_java -jar "$bt/lib/apksigner.jar" sign --ks "$keystore" --ks-type PKCS12 --ks-key-alias skybook \
  --ks-pass "file:$passfile" --v4-signing-enabled false \
  --out "$stage/signed.apk" "$stage/aligned.apk"
"$bt/zipalign" -c -P 16 4 "$stage/signed.apk"
run_java -jar "$bt/lib/apksigner.jar" verify --verbose --print-certs "$stage/signed.apk" > "$stage/signature.txt"
grep -Fq "certificate SHA-256 digest: $(cat "$pin")" "$stage/signature.txt" || die "Unexpected signing certificate"
mv "$stage/signed.apk" "$output"
grep -E "^(package:|minSdkVersion:|targetSdkVersion:)" "$stage/info.txt"
grep -E '^(Verifies|Verified using v[23] scheme|Number of signers:)' "$stage/signature.txt"
shasum -a 256 "$output"
