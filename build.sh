#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$(realpath "$0")")"
ROOT="$PWD"
# Gradle and AGP require a JDK, not just a JRE. JDK 17 is recommended.
JAVA_BIN="${JAVA_HOME:+$JAVA_HOME/bin/}java"
JAVAC_BIN="${JAVA_HOME:+$JAVA_HOME/bin/}javac"
command -v "$JAVA_BIN" >/dev/null && command -v "$JAVAC_BIN" >/dev/null || { echo 'Install JDK 17 (not JRE) and set JAVA_HOME.' >&2; exit 1; }
# Refuse to generate a replacement for an explicitly supplied keystore.
KEY="${EO_KEYSTORE:-$ROOT/signing/local-build.p12}"
ALIAS="${EO_KEY_ALIAS:-local-build}"
if [[ -n "${EO_KEYSTORE:-}" && -z "${EO_KEY_ALIAS:-}" ]]; then
  echo 'Set EO_KEY_ALIAS when supplying EO_KEYSTORE.' >&2; exit 1
fi
if [[ -L "$KEY" && ! -f "$KEY" ]]; then
  echo "Signing key path is a broken symlink: $KEY" >&2; exit 1
fi
if [[ ! -f "$KEY" ]]; then
  if [[ -e "$KEY" || -n "${EO_KEYSTORE:-}" ]]; then
    echo "Specified signing key is missing or not a regular file: $KEY" >&2; exit 1
  fi
  if [[ "${EO_ALLOW_NEW_KEY:-0}" != 1 ]]; then
    echo 'No local signing key. First build: EO_ALLOW_NEW_KEY=1 ./build.sh' >&2; exit 1
  fi
fi
if [[ -z "${EO_KEYSTORE_PASS:-}" && ! -t 0 ]]; then
  echo 'Set EO_KEYSTORE_PASS securely for noninteractive signing.' >&2; exit 1
fi
source "$ROOT/setup-sdk.sh"
# Normalize copied/nonstandard SDK paths for AGP without modifying source SDK files.
REV="$(sed -n 's/^Pkg.Revision=//p' "$BT/source.properties" | head -1)"
[[ "$REV" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]] || { echo "Cannot determine build-tools revision: $BT" >&2; exit 1; }
NORMAL="$ROOT/.build/sdk"; mkdir -p "$NORMAL/platforms" "$NORMAL/build-tools"
ln -sfn "$(realpath "$(dirname "$PLATFORM")")" "$NORMAL/platforms/android-35"
ln -sfn "$(realpath "$BT")" "$NORMAL/build-tools/$REV"
export ANDROID_HOME="$NORMAL" ANDROID_SDK_ROOT="$NORMAL"
# Gradle SDK locator prioritizes local.properties; do not silently replace it.
if [[ -f local.properties ]] && grep -q '^sdk.dir=' local.properties; then echo 'Remove or rename local.properties before build.sh (it overrides the normalized SDK path).' >&2; exit 1; fi
VERSION=8.9
GRADLE="${EO_GRADLE_HOME:-$ROOT/.build/gradle-$VERSION}/bin/gradle"
if [[ ! -x "$GRADLE" ]]; then
  mkdir -p "$ROOT/.build"
  tmp="$(mktemp -d "$ROOT/.build/gradle-download.XXXXXX")"
  trap 'rm -rf "$tmp"' EXIT
  curl -fL --retry 2 --connect-timeout 20 "https://services.gradle.org/distributions/gradle-$VERSION-bin.zip" -o "$tmp/gradle.zip"
  echo "d725d707bfabd4dfdc958c624003b3c80accc03f7037b5122c4b1d0ef15cecab  $tmp/gradle.zip" | sha256sum -c
  unzip -q "$tmp/gradle.zip" -d "$tmp"
  mv -T -n "$tmp/gradle-$VERSION" "$ROOT/.build/gradle-$VERSION"
  GRADLE="$ROOT/.build/gradle-$VERSION/bin/gradle"; test -x "$GRADLE"
fi
"$GRADLE" --no-daemon -PfmBuildTools="$REV" :app:assembleRelease "$@"
OUT="${EO_OUTPUT_DIR:-$ROOT/dist}"; mkdir -p "$OUT"
# Signing material is private and is not shipped in the public repository.
# The default is an explicitly generated, local-only development key.
if [[ -z "${EO_KEYSTORE_PASS:-}" ]]; then
  if [[ ! -t 0 ]]; then
    echo 'Set EO_KEYSTORE_PASS securely for noninteractive signing.' >&2; exit 1
  fi
  read -r -s -p 'Signing keystore password: ' EO_KEYSTORE_PASS
  printf '\n'
fi
[[ -n "$EO_KEYSTORE_PASS" ]] || { echo 'A nonempty signing password is required.' >&2; exit 1; }
export EO_KEYSTORE_PASS
if [[ ! -f "$KEY" ]]; then
  (
    umask 077
    mkdir -p "$(dirname "$KEY")"
    "${JAVA_HOME:+$JAVA_HOME/bin/}keytool" -genkeypair -storetype PKCS12 \
      -keystore "$KEY" -storepass:env EO_KEYSTORE_PASS -alias "$ALIAS" \
      -keypass:env EO_KEYSTORE_PASS -keyalg RSA -keysize 2048 -validity 10000 \
      -dname 'CN=SEC USB-C FM Tuner Local Build'
  )
fi
APK="$OUT/Samsung-USB-C-FM-Radio-v0.5.2.apk"
"$BT/zipalign" -f -p 4 app/build/outputs/apk/release/app-release-unsigned.apk "$ROOT/.build/aligned.apk"
"$BT/apksigner" sign --ks "$KEY" --ks-key-alias "$ALIAS" --ks-pass env:EO_KEYSTORE_PASS --key-pass env:EO_KEYSTORE_PASS --out "$APK" "$ROOT/.build/aligned.apk"
"$BT/apksigner" verify --verbose --print-certs "$APK"
"$BT/zipalign" -c -p 4 "$APK"
rm -f "$APK.idsig"
if unzip -Z1 "$APK" | grep -E '^lib/.+\.so$'; then echo "Unexpected native libraries detected" >&2; exit 1; fi
sha256sum "$APK"
