#!/usr/bin/env bash
# Puts a Java 17 runtime for each supported platform inside Tomcat, so the shipped zip needs no
# Java installed:  $CATALINA_BASE/jre/<platform>/bin/java  (bin/java-home.sh picks the right one).
# Azul Zulu 17 JRE (same build as ../jdk17), checksums pinned. Safe to re-run: skips what exists.
set -euo pipefail
source "$(dirname "$0")/../deployment/env.sh"
JRE_DIR="$CATALINA_BASE/jre"
CDN="https://cdn.azul.com/zulu/bin"
VERSION="zulu17.70.201-ca-jre17.0.21.1"

#        platform        archive suffix   sha256
RUNTIMES="linux-x64      linux_x64        1e4637d81dabcca728cf8a2dd94bd081eb232fe941b4773ddddea2893fbd163a
macos-aarch64  macosx_aarch64   3a5799daa25156dda8b20bea9b9a81da37a11e17b489f8e930fb7664d6e44c36
macos-x64      macosx_x64       1f2e2f727f11cdb226a530a3df9547242b8babda754829ee7ca177274d01a821"

TMP="$(mktemp -d)"; trap 'rm -rf "$TMP"' EXIT
mkdir -p "$JRE_DIR"
while read -r platform suffix sha; do
  if [ -x "$JRE_DIR/$platform/bin/java" ]; then echo "$platform: present"; continue; fi
  archive="$VERSION-$suffix.tar.gz"
  echo "$platform: downloading $archive"
  curl -fsSL -o "$TMP/$archive" "$CDN/$archive"
  echo "$sha  $TMP/$archive" | sha256sum -c --quiet - || { echo "Checksum mismatch for $archive" >&2; exit 1; }
  tar -xzf "$TMP/$archive" -C "$TMP"
  src="$TMP/$VERSION-$suffix"
  # macOS archives hold a bundle; the runtime itself is in Contents/Home
  for home in "$src/Contents/Home" "$src/zulu-17.jre/Contents/Home"; do
    [ -d "$home" ] && src="$home" && break
  done
  rm -rf "$JRE_DIR/$platform"; mv "$src" "$JRE_DIR/$platform"
done <<< "$RUNTIMES"
echo "Runtimes in $JRE_DIR:"; ls "$JRE_DIR"
