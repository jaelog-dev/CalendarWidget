#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"

JAVA_HOME="${JAVA_HOME:-/opt/homebrew/opt/openjdk@21}"
ANDROID_TOOLS="${ANDROID_TOOLS:-/opt/homebrew/share/android-commandlinetools/build-tools/35.0.0}"
ANDROID_JAR="${ANDROID_JAR:-/opt/homebrew/share/android-commandlinetools/platforms/android-35/android.jar}"

JAVAC="$JAVA_HOME/bin/javac"
KEYTOOL="$JAVA_HOME/bin/keytool"
export PATH="$JAVA_HOME/bin:$PATH"

# public  : what the repository contains (no TimeTree sync)
# personal: adds android/variants/personal, which is not in the repository
VARIANT="${VARIANT:-public}"
VARIANT_SRC="android/variants/$VARIANT"
[ -d "$VARIANT_SRC" ] || { echo "ERROR: unknown VARIANT: $VARIANT" >&2; exit 1; }

# Optional, untracked: per-machine signing and variant settings
[ ! -f build.local.sh ] || . ./build.local.sh

mkdir -p release
KEYSTORE_DIR="${MUSE_CALENDAR_KEYSTORE_DIR:-$HOME/.musecalendar-keys}"
KEY_FILE="$KEYSTORE_DIR/musecalendar-signing.p12"
PASS_FILE="$KEYSTORE_DIR/musecalendar-signing.pass"

if [ ! -f "$KEY_FILE" ] || [ ! -f "$PASS_FILE" ]; then
  if [ "${ALLOW_KEYGEN:-0}" != "1" ]; then
    echo "ERROR: 서명 키가 없습니다: $KEYSTORE_DIR" >&2
    echo "기존 키 유실/오생성을 막기 위해 중단합니다. (최초 1회 신규 생성 시 ALLOW_KEYGEN=1 지정)" >&2
    exit 1
  fi
  mkdir -p "$KEYSTORE_DIR"
  chmod 700 "$KEYSTORE_DIR"
  if [ ! -f "$PASS_FILE" ]; then
    openssl rand -hex 24 > "$PASS_FILE"
    chmod 600 "$PASS_FILE"
  fi
  if [ ! -f "$KEY_FILE" ]; then
    "$KEYTOOL" -genkeypair \
      -storetype PKCS12 \
      -keystore "$KEY_FILE" \
      -alias musecalendar \
      -keyalg RSA \
      -keysize 2048 \
      -validity 10000 \
      -dname "${KEY_DNAME:-CN=MuseCalendar}" \
      -storepass:file "$PASS_FILE" \
      -keypass:file "$PASS_FILE" \
      >/dev/null 2>&1
    chmod 600 "$KEY_FILE"
  fi
fi

o=$(mktemp -d)
trap 'rm -rf "$o"' EXIT
mkdir -p "$o/classes" "$o/dex" "$o/gen"

"$ANDROID_TOOLS/aapt2" compile --dir android/res -o "$o/resources.zip"
"$ANDROID_TOOLS/aapt2" link \
  -o "$o/unsigned.apk" \
  -I "$ANDROID_JAR" \
  --manifest android/AndroidManifest.xml \
  ${APP_ID:+--rename-manifest-package "$APP_ID"} \
  --java "$o/gen" \
  "$o/resources.zip"

java_sources=()
while IFS= read -r f; do java_sources+=("$f"); done < <(find android/src "$VARIANT_SRC" "$o/gen" -name '*.java' | sort)

"$JAVAC" -source 8 -target 8 -encoding UTF-8 -proc:none \
  -bootclasspath "$ANDROID_JAR" \
  -d "$o/classes" \
  "${java_sources[@]}"

class_files=()
while IFS= read -r f; do class_files+=("$f"); done < <(find "$o/classes" -name '*.class' | sort)

"$ANDROID_TOOLS/d8" --release --min-api 26 --lib "$ANDROID_JAR" --output "$o/dex" "${class_files[@]}"

(cd "$o/dex" && zip -q -0 "$o/unsigned.apk" ./*.dex)
"$ANDROID_TOOLS/zipalign" -f -p 4 "$o/unsigned.apk" "$o/aligned.apk"

VERSION_NAME=$(grep -oE 'android:versionName="[^"]+"' android/AndroidManifest.xml | head -n1 | cut -d'"' -f2)
SUFFIX=""
[ "$VARIANT" = public ] || SUFFIX="-$VARIANT"
OUT_APK="release/CalendarWidget-${VERSION_NAME}${SUFFIX}.apk"
"$ANDROID_TOOLS/apksigner" sign \
  --ks "$KEY_FILE" \
  --ks-key-alias musecalendar \
  --ks-pass "file:$PASS_FILE" \
  --out "$OUT_APK" \
  "$o/aligned.apk"

"$ANDROID_TOOLS/apksigner" verify --verbose "$OUT_APK"
"$ANDROID_TOOLS/aapt" dump badging "$OUT_APK" | grep -E 'package:|sdkVersion|targetSdkVersion|application-label|launchable-activity'
"$ANDROID_TOOLS/aapt" dump permissions "$OUT_APK"
ls -lh "$OUT_APK"
