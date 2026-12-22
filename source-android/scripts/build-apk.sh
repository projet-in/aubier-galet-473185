#!/usr/bin/env bash
# Build APK release signé de Donbonbon TV, sans Gradle.
#
# Pourquoi sans Gradle ? Dans l'environnement de construction initial,
# les connexions TCP directes depuis Java étaient bloquées par la politique
# réseau (seuls curl/Python passaient par le proxy), donc Gradle ne pouvait
# pas télécharger ses dépendances. Ce script télécharge les mêmes
# dépendances AndroidX/Media3 avec curl, puis enchaîne les outils officiels
# du SDK : aapt2 (ressources), javac, d8 (dex), zipalign, apksigner.
# Le projet reste aussi buildable avec Gradle/Android Studio
# (voir README) dans un environnement réseau normal.
#
# Prérequis (versions utilisées, voir README) :
#   JDK 17, Android SDK platform 35, build-tools 35.0.0
# Variables : JAVA_HOME, ANDROID_HOME (ou ANDROID_SDK_ROOT)
set -euo pipefail
cd "$(dirname "$0")/.."
PROJECT="$PWD"
JAVA_HOME="${JAVA_HOME:-$HOME/workspace/tools/jdk-17.0.21.1+2}"
ANDROID_HOME="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/workspace/tools/android-sdk}}"
BUILD_TOOLS="$ANDROID_HOME/build-tools/35.0.0"
export PATH="$JAVA_HOME/bin:$PATH"
ANDROID_JAR="$ANDROID_HOME/platforms/android-35/android.jar"
BUILD="$PROJECT/build/manual"
DEPS="$BUILD/deps"
GOOGLE_MAVEN="https://dl.google.com/dl/android/maven2"
CENTRAL="https://repo.maven.apache.org/maven2"

mkdir -p "$DEPS" "$BUILD"

# --- Dépendances (versions épinglées) -------------------------------------
# format : dépôt|groupe|artefact|version|extension
DEPENDENCIES=(
  "google|androidx.media3|media3-exoplayer|1.5.1|aar"
  "google|androidx.media3|media3-exoplayer-hls|1.5.1|aar"
  "google|androidx.media3|media3-ui|1.5.1|aar"
  "google|androidx.media3|media3-common|1.5.1|aar"
  "google|androidx.media3|media3-container|1.5.1|aar"
  "google|androidx.media3|media3-datasource|1.5.1|aar"
  "google|androidx.media3|media3-decoder|1.5.1|aar"
  "google|androidx.media3|media3-extractor|1.5.1|aar"
  "google|androidx.media3|media3-database|1.5.1|aar"
  "google|androidx.annotation|annotation|1.6.0|jar"
  "google|androidx.annotation|annotation-experimental|1.3.1|aar"
  "google|androidx.collection|collection|1.2.0|jar"
  "google|androidx.core|core|1.8.0|aar"
  "google|androidx.exifinterface|exifinterface|1.3.6|aar"
  "google|androidx.media|media|1.7.0|aar"
  "google|androidx.recyclerview|recyclerview|1.3.0|aar"
  "google|androidx.customview|customview|1.0.0|aar"
  "google|androidx.customview|customview-poolingcontainer|1.0.0|aar"
  "google|androidx.concurrent|concurrent-futures|1.0.0|jar"
  "google|androidx.lifecycle|lifecycle-runtime|2.3.1|aar"
  "google|androidx.lifecycle|lifecycle-common|2.3.1|jar"
  "google|androidx.arch.core|core-common|2.1.0|jar"
  "google|androidx.arch.core|core-runtime|2.1.0|aar"
  "google|androidx.versionedparcelable|versionedparcelable|1.1.1|aar"
  "central|org.jellyfin.media3|media3-ffmpeg-decoder|1.5.0+1|aar"
  "central|com.google.guava|guava|33.3.1-android|jar"
  "central|com.google.guava|failureaccess|1.0.2|jar"
  "central|com.google.code.findbugs|jsr305|3.0.2|jar"
  "central|org.checkerframework|checker-qual|3.43.0|jar"
  "central|com.google.errorprone|error_prone_annotations|2.28.0|jar"
  "central|com.google.j2objc|j2objc-annotations|3.0.0|jar"
  "central|org.jetbrains|annotations|13.0|jar"
  "central|org.jetbrains.kotlin|kotlin-stdlib|1.8.22|jar"
)

for dep in "${DEPENDENCIES[@]}"; do
  IFS='|' read -r repo group artifact version ext <<< "$dep"
  base="$GOOGLE_MAVEN"; [ "$repo" = "central" ] && base="$CENTRAL"
  path="${group//.//}/$artifact/$version/$artifact-$version.$ext"
  file="$DEPS/$artifact-$version.$ext"
  if [ ! -s "$file" ]; then
    echo "Téléchargement $artifact-$version.$ext"
    curl -sfL -o "$file" "$base/$path"
  fi
done

# --- Extraction des AAR ----------------------------------------------------
rm -rf "$BUILD/aar" "$BUILD/compiled" "$BUILD/gen" "$BUILD/classes" "$BUILD/dex"
mkdir -p "$BUILD/aar" "$BUILD/compiled" "$BUILD/gen" "$BUILD/classes" "$BUILD/dex"
CLASSPATH="$ANDROID_JAR"
EXTRA_PACKAGES=""
for aar in "$DEPS"/*.aar; do
  name="$(basename "$aar" .aar)"
  mkdir -p "$BUILD/aar/$name"
  unzip -qo "$aar" -d "$BUILD/aar/$name"
  CLASSPATH="$CLASSPATH:$BUILD/aar/$name/classes.jar"
  pkg="$(grep -o 'package="[^"]*"' "$BUILD/aar/$name/AndroidManifest.xml" | head -1 | cut -d'"' -f2 || true)"
  if [ -n "$pkg" ]; then
    EXTRA_PACKAGES="${EXTRA_PACKAGES:+$EXTRA_PACKAGES:}$pkg"
  fi
done
for jar in "$DEPS"/*.jar; do
  CLASSPATH="$CLASSPATH:$jar"
done

# --- Ressources : compilation aapt2 ---------------------------------------
"$BUILD_TOOLS/aapt2" compile --dir app/src/main/res -o "$BUILD/compiled/app.zip"
COMPILED_RES=("$BUILD/compiled/app.zip")
for dir in "$BUILD"/aar/*/res; do
  [ -d "$dir" ] || continue
  name="$(basename "$(dirname "$dir")")"
  if [ -n "$(find "$dir" -type f | head -1)" ]; then
    "$BUILD_TOOLS/aapt2" compile --dir "$dir" -o "$BUILD/compiled/$name.zip"
    COMPILED_RES+=("$BUILD/compiled/$name.zip")
  fi
done

# Manifeste avec package (requis par aapt2 ; le namespace Gradle reste la référence)
sed 's/<manifest /<manifest package="be.donbonbon.tv" /' \
  app/src/main/AndroidManifest.xml > "$BUILD/AndroidManifest.xml"

RES_ARGS=()
for zip in "${COMPILED_RES[@]}"; do RES_ARGS+=(-R "$zip"); done

"$BUILD_TOOLS/aapt2" link \
  -o "$BUILD/unsigned.apk" \
  --manifest "$BUILD/AndroidManifest.xml" \
  -I "$ANDROID_JAR" \
  "${RES_ARGS[@]}" \
  --java "$BUILD/gen" \
  --extra-packages "$EXTRA_PACKAGES" \
  --auto-add-overlay \
  --min-sdk-version 24 \
  --target-sdk-version 35 \
  --version-code 29 \
  --version-name 1.6.21

# --- Compilation Java ------------------------------------------------------
find app/src/main/java "$BUILD/gen" -name '*.java' > "$BUILD/sources.txt"
"$JAVA_HOME/bin/javac" -encoding UTF-8 \
  --release 11 \
  -cp "$CLASSPATH" \
  -d "$BUILD/classes" \
  @"$BUILD/sources.txt"

# --- Dex (d8) ---------------------------------------------------------------
"$JAVA_HOME/bin/jar" --create --file "$BUILD/app-classes.jar" -C "$BUILD/classes" .
DEX_INPUTS=("$BUILD/app-classes.jar")
for dir in "$BUILD"/aar/*/; do
  [ -f "$dir/classes.jar" ] && DEX_INPUTS+=("$dir/classes.jar")
done
for jar in "$DEPS"/*.jar; do DEX_INPUTS+=("$jar"); done

"$BUILD_TOOLS/d8" --release --min-api 24 \
  --lib "$ANDROID_JAR" \
  --output "$BUILD/dex" \
  "${DEX_INPUTS[@]}"

# --- Assemblage APK ----------------------------------------------------------
cp "$BUILD/unsigned.apk" "$BUILD/with-dex.apk"
(cd "$BUILD/dex" && zip -q "$BUILD/with-dex.apk" ./*.dex)
# Bibliothèques natives des AAR : dans un APK elles doivent être
# sous lib/<abi>/ (Android n'extrait que ce dossier). Les mettre
# sous jni/<abi>/ (structure des AAR) les rend invisibles :
# libffmpegJNI.so n'était jamais chargé, donc aucun décodage
# audio logiciel AC3/EAC3/DTS/MP2 sur boîtier (bug 1.6.5-1.6.16,
# corrigé en 1.6.17). extractNativeLibs="true" (manifeste)
# autorise les .so compressés.
rm -rf "$BUILD/native"
mkdir -p "$BUILD/native/lib"
for jni in "$BUILD"/aar/*/jni; do
  [ -d "$jni" ] || continue
  cp -r "$jni"/* "$BUILD/native/lib/"
done
if [ -n "$(find "$BUILD/native/lib" -name '*.so' -print -quit)" ]; then
  (cd "$BUILD/native" && zip -qr "$BUILD/with-dex.apk" lib)
fi
# Assets éventuels des AAR
for assets in "$BUILD"/aar/*/assets; do
  [ -d "$assets" ] || continue
  (cd "$(dirname "$assets")" && zip -qr "$BUILD/with-dex.apk" assets)
done

"$BUILD_TOOLS/zipalign" -f -p 4 "$BUILD/with-dex.apk" "$BUILD/aligned.apk"

# --- Signature release -------------------------------------------------------
# shellcheck disable=SC1091
STORE_FILE="$(grep '^storeFile=' signing/signing.properties | cut -d= -f2-)"
STORE_PASS="$(grep '^storePassword=' signing/signing.properties | cut -d= -f2-)"
KEY_ALIAS="$(grep '^keyAlias=' signing/signing.properties | cut -d= -f2-)"
KEY_PASS="$(grep '^keyPassword=' signing/signing.properties | cut -d= -f2-)"

"$BUILD_TOOLS/apksigner" sign \
  --ks "$PROJECT/$STORE_FILE" \
  --ks-pass "pass:$STORE_PASS" \
  --ks-key-alias "$KEY_ALIAS" \
  --key-pass "pass:$KEY_PASS" \
  --out "$BUILD/donbonbon-tv.apk" \
  "$BUILD/aligned.apk"

"$BUILD_TOOLS/apksigner" verify --verbose "$BUILD/donbonbon-tv.apk"

# Contrôle bloquant empaquetage natif (régression 1.6.5-1.6.16) :
# libffmpegJNI.so doit être sous lib/<abi>/, jamais sous jni/.
APK_LIST="$(unzip -l "$BUILD/donbonbon-tv.apk")"
for abi in arm64-v8a armeabi-v7a; do
  if ! printf '%s\n' "$APK_LIST" | grep -q "lib/$abi/libffmpegJNI.so"; then
    echo "ERREUR : lib/$abi/libffmpegJNI.so absent de l'APK" >&2
    exit 1
  fi
done
if printf '%s\n' "$APK_LIST" | grep -q ' jni/'; then
  echo "ERREUR : bibliothèques natives sous jni/ dans l'APK" >&2
  exit 1
fi
echo "Contrôle natif OK : lib/<abi>/libffmpegJNI.so présent, aucun jni/"
echo "APK signé : $BUILD/donbonbon-tv.apk"
ls -lh "$BUILD/donbonbon-tv.apk"
