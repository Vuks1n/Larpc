#!/usr/bin/env bash
# Optional network check of public preset artwork. No device or account needed.
set -euo pipefail
cd "$(dirname "$0")/.."
out=$(mktemp -d "$PWD/build-art-XXXXXXXX")
check_art() {
    local id="$1" path="$2" frames kind file
    if [[ -z "$path" ]]; then
        path="selfhst/icons@main/png/$id.png"
    fi
    file="$out/$id.${path##*.}"
    local url="https://cdn.jsdelivr.net/gh/$path"
    if [[ "$id" == wavelet ]]; then url="https://raw.githubusercontent.com/Vuks1n/Larpc/main/app/src/main/assets/icons/wavelet.png"; fi
    curl -fsSL --retry 2 --max-time 45 --proto '=https' --proto-redir '=https' \
        "$url" -o "$file"
    kind=$(ffprobe -v error -select_streams v:0 -show_entries stream=codec_name -of csv=p=0 "$file")
    [[ "$kind" == "${path##*.}" ]]
    frames=$(ffprobe -v error -select_streams v:0 -count_frames -show_entries stream=nb_read_frames -of csv=p=0 "$file")
    if [[ "$kind" == gif ]]; then
        ((frames > 1))
    else
        ((frames == 1))
    fi
    printf '%s %s %s frames\n' "$id" "$kind" "$frames"
}
while IFS='|' read -r id gif; do
    check_art "$id" ""
    if [[ -n "$gif" ]]; then check_art "$id" "$gif"; fi
done < app/src/main/assets/art.txt
