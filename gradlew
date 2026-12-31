#!/usr/bin/env sh
# NOVA Aegis pinned Gradle bootstrap. Compatible with hosted Linux build runners.
set -eu
APP_HOME=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
GRADLE_VERSION="8.11.1"

# Prefer a Gradle installation supplied by the build host.
if command -v gradle >/dev/null 2>&1; then
  exec gradle -p "$APP_HOME" --no-daemon --max-workers=2 "$@"
fi

GRADLE_USER_HOME="${GRADLE_USER_HOME:-${HOME:-/tmp}/.gradle}"
DIST_DIR="$GRADLE_USER_HOME/nova-bootstrap/gradle-$GRADLE_VERSION"
GRADLE_BIN="$DIST_DIR/bin/gradle"
if [ ! -x "$GRADLE_BIN" ]; then
  mkdir -p "$GRADLE_USER_HOME/nova-bootstrap"
  ARCHIVE="$GRADLE_USER_HOME/nova-bootstrap/gradle-$GRADLE_VERSION-bin.zip.part"
  FINAL="$GRADLE_USER_HOME/nova-bootstrap/gradle-$GRADLE_VERSION-bin.zip"
  URL="https://downloads.gradle.org/distributions/gradle-$GRADLE_VERSION-bin.zip"
  rm -f "$ARCHIVE"
  if command -v curl >/dev/null 2>&1; then
    curl --fail --location --retry 4 --retry-delay 2 --retry-all-errors "$URL" -o "$ARCHIVE" || {
      URL="https://services.gradle.org/distributions/gradle-$GRADLE_VERSION-bin.zip"
      curl --fail --location --retry 4 --retry-delay 2 --retry-all-errors "$URL" -o "$ARCHIVE"
    }
  elif command -v wget >/dev/null 2>&1; then
    wget -O "$ARCHIVE" "$URL" || exit 1
  else
    echo "NOVA BUILD ERROR: This runner has neither Gradle, curl nor wget." >&2
    exit 2
  fi
  if ! command -v unzip >/dev/null 2>&1; then
    echo "NOVA BUILD ERROR: unzip is required to unpack the Gradle distribution." >&2
    exit 2
  fi
  if ! unzip -tq "$ARCHIVE" >/dev/null; then
    echo "NOVA BUILD ERROR: Gradle download is incomplete or not a valid ZIP." >&2
    rm -f "$ARCHIVE"
    exit 3
  fi
  mv "$ARCHIVE" "$FINAL"
  mkdir -p "$DIST_DIR"
  unzip -q -o "$FINAL" -d "$GRADLE_USER_HOME/nova-bootstrap"
  rm -f "$FINAL"
fi
if [ ! -x "$GRADLE_BIN" ]; then
  echo "NOVA BUILD ERROR: Gradle $GRADLE_VERSION did not unpack correctly." >&2
  exit 4
fi
exec "$GRADLE_BIN" -p "$APP_HOME" --no-daemon --max-workers=2 "$@"
