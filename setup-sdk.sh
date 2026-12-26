#!/usr/bin/env bash
# Sourced by build.sh. Prefer a portable, project-local SDK; never replace existing tools.
# Official Android SDK Linux x86_64 archives pinned to verified SHA-256.
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
SDK="${EO_SDK_ROOT:-$ROOT/sdk}"
mkdir -p "$SDK"
SDK="$(cd "$SDK" && pwd)"
valid_bt() {
  local d="$1"
  [[ -x "$d/aapt2" && -x "$d/d8" && -x "$d/zipalign" && -x "$d/apksigner" && -f "$d/lib/d8.jar" && -f "$d/lib/apksigner.jar" ]]
}
find_bt() {
  local root="$1" f d rev
  [[ -d "$root" ]] || return 1
  for d in "$root/build-tools/35.0.1" "$root/build-tools/35.0.0" "$root/build-tools" "$root/android-15" "$root"; do
    if valid_bt "$d"; then printf '%s\n' "$d"; return 0; fi
  done
  while IFS= read -r -d '' f; do
    d="$(dirname "$f")"
    valid_bt "$d" || continue
    rev="$(sed -n 's/^Pkg.Revision=//p' "$d/source.properties" 2>/dev/null | head -1 || true)"
    if [[ "$rev" == 35.* || "$rev" == 36.* ]]; then printf '%s\n' "$d"; return 0; fi
  done < <(find "$root" -maxdepth 6 -type f -name aapt2 -print0)
  return 1
}
find_platform() {
  local root="$1" f d
  [[ -d "$root" ]] || return 1
  for d in "$root/platforms/android-35" "$root/android-35"; do
    if [[ -s "$d/android.jar" ]]; then printf '%s\n' "$d/android.jar"; return 0; fi
  done
  while IFS= read -r -d '' f; do
    d="$(dirname "$f")"
    if [[ "$(basename "$d")" == android-35 || -f "$d/source.properties" && "$(sed -n 's/^AndroidVersion.ApiLevel=//p' "$d/source.properties"|head -1)" == 35 ]]; then
      printf '%s\n' "$f"; return 0
    fi
  done < <(find "$root" -maxdepth 6 -type f -name android.jar -print0)
  return 1
}
fetch_sdk() {
  local url="$1" sha="$2" dest="$3" sub="$4" tmp
  [[ "$(uname -s)" == Linux && "$(uname -m)" == x86_64 ]] || { echo 'Automatic SDK download supports Linux x86_64; copy compatible SDK tools or specify paths.' >&2; return 1; }
  command -v curl >/dev/null && command -v unzip >/dev/null && command -v sha256sum >/dev/null || { echo 'Install curl unzip coreutils before downloading SDK.' >&2; return 1; }
  if [[ -e "$dest" || -L "$dest" ]]; then echo "Existing incomplete SDK path, not overwriting: $dest" >&2; return 1; fi
  tmp="$(mktemp -d "$SDK/.download.XXXXXX")"
  (
    trap 'rm -rf "$tmp"' EXIT
    echo "Downloading official SDK component: $url" >&2
    curl --fail --location --retry 2 --connect-timeout 20 "$url" -o "$tmp/archive.zip"
    echo "$sha  $tmp/archive.zip" | sha256sum -c >&2
    unzip -q "$tmp/archive.zip" -d "$tmp/extract"
    test -d "$tmp/extract/$sub"
    mkdir -p "$(dirname "$dest")"
    # No existing files overwritten if another builder races.
    mv -T -n "$tmp/extract/$sub" "$dest"
    test ! -d "$tmp/extract/$sub"
  )
}
BT="${ANDROID_BUILD_TOOLS:-}"
PLATFORM="${ANDROID_PLATFORM_JAR:-}"
if [[ -z "$BT" ]]; then BT="$(find_bt "$SDK" || true)"; fi
if [[ -z "$PLATFORM" ]]; then PLATFORM="$(find_platform "$SDK" || true)"; fi
FALLBACK="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-}}"
if [[ -z "$BT" && -n "$FALLBACK" ]]; then BT="$(find_bt "$FALLBACK" || true)"; fi
if [[ -z "$PLATFORM" && -n "$FALLBACK" ]]; then PLATFORM="$(find_platform "$FALLBACK" || true)"; fi
if [[ -z "$BT" ]]; then
  dest="$SDK/.eo-managed/build-tools/35.0.1"
  if ! valid_bt "$dest"; then
    fetch_sdk 'https://dl.google.com/android/repository/build-tools_r35.0.1_linux.zip' '5993499f3229a021b89f87088c57242aeefaa62316bf3d69da7de40bfd5350f1' "$dest" android-15
  fi
  BT="$dest"
fi
if [[ -z "$PLATFORM" ]]; then
  dest="$SDK/.eo-managed/platforms/android-35"
  if [[ ! -s "$dest/android.jar" ]]; then
    fetch_sdk 'https://dl.google.com/android/repository/platform-35_r02.zip' '0988cacad01b38a18a47bac14a0695f246bc76c1b06c0eeb8eb0dc825ab0c8e0' "$dest" android-35
  fi
  PLATFORM="$dest/android.jar"
fi
valid_bt "$BT" || { echo "Incomplete Build Tools: $BT" >&2; exit 1; }
test -s "$PLATFORM" || { echo "Missing platform: $PLATFORM" >&2; exit 1; }
printf 'Build Tools: %s\nAndroid platform: %s\n' "$BT" "$PLATFORM" >&2
