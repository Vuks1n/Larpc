#!/usr/bin/env bash
# Build the installable Android package using only the stock Android SDK and a JDK.
set -euo pipefail
cd "$(dirname "$0")"
: "${ANDROID_HOME:?Point ANDROID_HOME at the Android SDK}"
bt="$ANDROID_HOME/build-tools/${BUILD_TOOLS:-35.0.0}"
jar="$ANDROID_HOME/platforms/android-35/android.jar"
src=app/src/main
cmp LICENSE "$src/assets/licenses/larp-rpc.txt" || { echo "Keep the app and project license in sync." >&2; exit 1; }
out="$(mktemp -d "$PWD/build-XXXXXXXX")"
mkdir -p "$out"/{gen,classes,dex} dist
"$bt/aapt2" compile --dir "$src/res" -o "$out/resources.zip"
manifest="$src/AndroidManifest.xml"
rename=()
if [[ "${LARP_TEST_BUILD:-}" = yes ]]; then
    sed -e '/<\/application>/i\        <service android:name="app.larp.rpc.LocalService" android:exported="false" android:process=":probe"><intent-filter><action android:name="com.discord.socialsdk.rpc.IDiscordRpcService"/></intent-filter></service>' \
        -e '/<\/manifest>/i\    <instrumentation android:name="app.larp.rpc.DeviceChecks" android:targetPackage="app.larp.testrig"/>' \
        "$manifest" > "$out/AndroidManifest.xml"
    manifest="$out/AndroidManifest.xml"
    rename=(--rename-manifest-package app.larp.testrig)
fi
"$bt/aapt2" link -I "$jar" --manifest "$manifest" "${rename[@]}" --min-sdk-version 26 --target-sdk-version 35 --java "$out/gen" -A "$src/assets" -o "$out/raw.apk" "$out/resources.zip"
for i in "$src"/aidl/com/discord/socialsdk/rpc/*.aidl; do
    "$bt/aidl" --lang=java -I"$src/aidl" -o"$out/gen" "$i"
done
find "$src/java" "$out/gen" -name '*.java' > "$out/sources"
if [[ "${LARP_TEST_BUILD:-}" = yes ]]; then
    # In isolation tests only, bind a stub in a separate process on the emulator.
    sed -i '/\/Discord.java$/d' "$out/sources"
    sed 's/DISCORD_PACKAGE *= *"com[.]discord"/DISCORD_PACKAGE="app.larp.testrig"/' "$src/java/app/larp/rpc/Discord.java" > "$out/Discord.java"
    echo "$out/Discord.java" >> "$out/sources"
    # Let the isolated fixture simulate exactly one of the supported media players.
    sed -i '/\/MusicReader.java$/d' "$out/sources"
    if [[ "${LARP_TEST_PLAYER:-spotify}" == wavelet ]]; then
        sed 's/WAVELET *= *"dev[.]wavelet[.]app"/WAVELET="app.larp.testrig"/' "$src/java/app/larp/rpc/MusicReader.java" > "$out/MusicReader.java"
    else
        sed 's/APP *= *"com[.]spotify[.]music"/APP="app.larp.testrig"/' "$src/java/app/larp/rpc/MusicReader.java" > "$out/MusicReader.java"
    fi
    echo "$out/MusicReader.java" >> "$out/sources"
    echo tests/DeviceChecks.java >> "$out/sources"
    echo tests/LocalService.java >> "$out/sources"
    file="dist/fixture-client.apk"
else
    file="dist/LARP-RPC.apk"
fi
javac -encoding UTF-8 -source 8 -target 8 -Xlint:-options -bootclasspath "$jar:$bt/core-lambda-stubs.jar" -g:none -d "$out/classes" @"$out/sources"
jar cf "$out/input.jar" -C "$out/classes" .
"$bt/d8" --release --min-api 26 --lib "$jar" --output "$out/dex" "$out/input.jar"
zip -qj "$out/raw.apk" "$out/dex/classes.dex"
"$bt/zipalign" -f -p 4 "$out/raw.apk" "$out/aligned.apk"
: "${LARP_KEYSTORE:=${HOME}/.larp-rpc/signing.p12}"
mkdir -p "$(dirname "$LARP_KEYSTORE")"
if [[ ! -e "$LARP_KEYSTORE" ]]; then
    umask 077
    if [[ -z "${LARP_KEY_PASSWORD:-}" ]]; then
        openssl rand -hex 32 > "$LARP_KEYSTORE.pass"
        export LARP_KEY_PASSWORD="$(cat "$LARP_KEYSTORE.pass")"
    fi
    keytool -genkeypair -storetype PKCS12 -keystore "$LARP_KEYSTORE" -alias larp -storepass:env LARP_KEY_PASSWORD -keyalg RSA -keysize 3072 -validity 10000 -dname "CN=LARP RPC Android"
fi
if [[ -z "${LARP_KEY_PASSWORD:-}" ]]; then export LARP_KEY_PASSWORD="$(cat "$LARP_KEYSTORE.pass")"; fi
"$bt/apksigner" sign --ks "$LARP_KEYSTORE" --ks-pass env:LARP_KEY_PASSWORD --out "$file" "$out/aligned.apk"
"$bt/apksigner" verify --verbose --print-certs "$file"
"$bt/zipalign" -c -p 4 "$file"
echo "$out" > dist/build-directory
sha256sum "$file"
