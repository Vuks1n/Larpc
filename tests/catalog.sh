#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
out=$(mktemp -d "$PWD/build-roblox-XXXXXXX")
if [ -z "${JSON_JAR:-}" ]; then
    JSON_JAR="$out/json.jar"
    curl -fsSL "https://repo.maven.apache.org/maven2/org/json/json/20250517/json-20250517.jar" -o "$JSON_JAR"
fi
javac -encoding UTF-8 -cp "$JSON_JAR" -d "$out" app/src/main/java/app/larp/rpc/{Rules,Roblox}.java tests/RobloxCatalog.java
java -cp "$JSON_JAR:$out" app.larp.rpc.RobloxCatalog
