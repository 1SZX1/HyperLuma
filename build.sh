#!/usr/bin/env bash
set -euo pipefail

PROJECT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

if [[ -z "${JAVA_HOME:-}" ]]; then
  if [[ -d "/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home" ]]; then
    JAVA_HOME="/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home"
  elif [[ -d "/usr/local/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home" ]]; then
    JAVA_HOME="/usr/local/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home"
  elif command -v /usr/libexec/java_home >/dev/null 2>&1; then
    JAVA_HOME="$(/usr/libexec/java_home -v 17 2>/dev/null || true)"
  fi
fi
[[ -n "${JAVA_HOME:-}" ]] && export PATH="$JAVA_HOME/bin:$PATH"

SDK_DIR="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [[ -z "$SDK_DIR" ]]; then
  if [[ -d "$HOME/Library/Android/sdk" ]]; then
    SDK_DIR="$HOME/Library/Android/sdk"
  elif [[ -d "$HOME/Android/Sdk" ]]; then
    SDK_DIR="$HOME/Android/Sdk"
  elif [[ -d "/usr/local/lib/android/sdk" ]]; then
    SDK_DIR="/usr/local/lib/android/sdk"
  fi
fi

if [[ -z "$SDK_DIR" || ! -d "$SDK_DIR" ]]; then
  echo "Error: Android SDK not found. Set ANDROID_HOME or ANDROID_SDK_ROOT." >&2
  exit 1
fi

BUILD_TOOLS="${ANDROID_BUILD_TOOLS:-$(ls -d "$SDK_DIR/build-tools/"* 2>/dev/null | sort -V | tail -n 1 || true)}"
ANDROID_JAR="${ANDROID_COMPILE_JAR:-$(ls -d "$SDK_DIR/platforms/android-"*/android.jar 2>/dev/null | sort -V | tail -n 1 || true)}"

if [[ -z "$BUILD_TOOLS" || ! -x "$BUILD_TOOLS/aapt2" ]]; then
  echo "Error: Android build-tools (aapt2/d8/zipalign/apksigner) not found under $SDK_DIR/build-tools." >&2
  exit 1
fi

if [[ -z "$ANDROID_JAR" || ! -f "$ANDROID_JAR" ]]; then
  echo "Error: android.jar not found under $SDK_DIR/platforms." >&2
  exit 1
fi

if [[ -z "${XPOSED_JAR:-}" ]]; then
  XPOSED_JAR="$(find "$HOME/.gradle" -name "api-82.jar" -type f 2>/dev/null | head -n 1 || true)"
fi
if [[ -z "${XPOSED_JAR:-}" || ! -f "$XPOSED_JAR" ]]; then
  mkdir -p "$PROJECT_DIR/libs"
  XPOSED_JAR="$PROJECT_DIR/libs/xposed-api-82.jar"
  if [[ ! -f "$XPOSED_JAR" ]]; then
    echo "Downloading xposed api-82.jar..."
    XPOSED_URLS=(
      "https://api.xposed.info/de/robv/android/xposed/api/82/api-82.jar"
      "https://maven.aliyun.com/repository/public/de/robv/android/xposed/api/82/api-82.jar"
    )
    downloaded=false
    for url in "${XPOSED_URLS[@]}"; do
      if curl -fsSL "$url" -o "$XPOSED_JAR.tmp"; then
        mv "$XPOSED_JAR.tmp" "$XPOSED_JAR"
        downloaded=true
        break
      fi
      rm -f "$XPOSED_JAR.tmp"
    done
    if [[ "$downloaded" != "true" ]]; then
      echo "Error: Failed to download xposed api-82.jar from all repositories." >&2
      exit 1
    fi
  fi
fi

BUILD_DIR="$PROJECT_DIR/build"
rm -rf "$BUILD_DIR"
mkdir -p "$BUILD_DIR/compiled_res" "$BUILD_DIR/gen" "$BUILD_DIR/classes" "$BUILD_DIR/dex" "$BUILD_DIR/out"

# 1. Compile Android resources
"$BUILD_TOOLS/aapt2" compile --dir "$PROJECT_DIR/app/src/main/res" -o "$BUILD_DIR/compiled_res/res.zip"

# 2. Link resources and generate R.java + base APK
AAPT2_LINK_ARGS=(
  -o "$BUILD_DIR/out/unsigned_no_dex.apk"
  -I "$ANDROID_JAR"
  --manifest "$PROJECT_DIR/app/src/main/AndroidManifest.xml"
  --java "$BUILD_DIR/gen"
  -A "$PROJECT_DIR/app/src/main/assets"
)
if [[ -n "${APP_VERSION_CODE:-}" ]]; then
  AAPT2_LINK_ARGS+=(--version-code "$APP_VERSION_CODE")
fi
if [[ -n "${APP_VERSION_NAME:-}" ]]; then
  AAPT2_LINK_ARGS+=(--version-name "$APP_VERSION_NAME")
fi
"$BUILD_TOOLS/aapt2" link "${AAPT2_LINK_ARGS[@]}" "$BUILD_DIR/compiled_res/res.zip"

# 3. Compile Java sources
JAVA_SRCS=()
while IFS= read -r src; do
  JAVA_SRCS+=("$src")
done < <(find "$BUILD_DIR/gen" "$PROJECT_DIR/app/src/main/java" -name "*.java" | sort)

javac \
  --release 11 \
  -classpath "$ANDROID_JAR:$XPOSED_JAR" \
  -d "$BUILD_DIR/classes" \
  "${JAVA_SRCS[@]}"

# 4. Convert .class to classes.dex (without bundling Xposed API jar, provided at runtime)
CLASS_FILES=()
while IFS= read -r cls; do
  CLASS_FILES+=("$cls")
done < <(find "$BUILD_DIR/classes" -name "*.class" | sort)

"$BUILD_TOOLS/d8" \
  --min-api 33 \
  --lib "$ANDROID_JAR" \
  --classpath "$XPOSED_JAR" \
  --output "$BUILD_DIR/dex" \
  "${CLASS_FILES[@]}"

# 5. Add classes.dex into APK
(cd "$BUILD_DIR/dex" && zip -q -u "$BUILD_DIR/out/unsigned_no_dex.apk" classes.dex)

# 6. Align APK
"$BUILD_TOOLS/zipalign" -f 4 \
  "$BUILD_DIR/out/unsigned_no_dex.apk" \
  "$BUILD_DIR/out/aligned.apk"

# 7. Sign APK (use provided keystore config, or generate debug keystore locally when allowed)
ALLOW_DEBUG_KEYSTORE="${ALLOW_DEBUG_KEYSTORE:-true}"
KEYSTORE="${KEYSTORE_PATH:-$PROJECT_DIR/debug.keystore}"
KEYSTORE_PASS="${KEYSTORE_PASS:-android}"
KEY_ALIAS="${KEY_ALIAS:-androiddebugkey}"
KEY_PASS="${KEY_PASS:-android}"
export KEYSTORE_PASS KEY_PASS

if [[ ! -f "$KEYSTORE" ]]; then
  if [[ "$ALLOW_DEBUG_KEYSTORE" != "true" || -n "${KEYSTORE_PATH:-}" ]]; then
    echo "Error: Signing keystore not found at $KEYSTORE." >&2
    exit 1
  fi
  keytool -genkeypair -v \
    -keystore "$KEYSTORE" \
    -storepass "$KEYSTORE_PASS" \
    -alias "$KEY_ALIAS" \
    -keypass "$KEY_PASS" \
    -keyalg RSA \
    -keysize 2048 \
    -validity 10000 \
    -dname "CN=Android Debug,O=Android,C=US" >/dev/null 2>&1
fi

DEFAULT_APK_NAME="hyperluma-v${APP_VERSION_NAME:-0.1}.apk"
OUT_APK="$BUILD_DIR/out/${OUT_APK_NAME:-$DEFAULT_APK_NAME}"

"$BUILD_TOOLS/apksigner" sign \
  --ks "$KEYSTORE" \
  --ks-pass "env:KEYSTORE_PASS" \
  --ks-key-alias "$KEY_ALIAS" \
  --key-pass "env:KEY_PASS" \
  --out "$OUT_APK" \
  "$BUILD_DIR/out/aligned.apk"

"$BUILD_TOOLS/apksigner" verify "$OUT_APK"
echo "APK built successfully: $OUT_APK"
