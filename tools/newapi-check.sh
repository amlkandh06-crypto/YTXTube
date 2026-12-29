#!/usr/bin/env bash
# NewApi self-check for a commit or working-tree diff.
#
# Android calls that need a higher API level than minSdk (24) must sit behind a
# Build.VERSION.SDK_INT guard. Lint catches this, but only after a push and a full CI
# run, so this checks the diff first and prints one line per risky call.
#
# Usage: newapi-check.sh [rev]        (default: HEAD)
#        newapi-check.sh --worktree   (uncommitted changes)
set -uo pipefail
repo_dir="$(cd "$(dirname "$0")" && pwd)"

mode="${1:-HEAD}"
if [ "$mode" = "--worktree" ]; then
    diff_cmd=(git -C "$repo_dir" diff -U8)
else
    diff_cmd=(git -C "$repo_dir" diff -U8 "$mode~1" "$mode")
fi

# api level | regex of the call
cat > /tmp/newapi-table.$$ <<'TABLE'
26|setColorMode
26|\.colorMode[[:space:]]*=
26|PictureInPictureParams
26|enterPictureInPictureMode
26|isInPictureInPictureMode
26|parameterCount
26|getParameterCount
26|addOnPictureInPictureModeChangedListener
26|setPictureInPictureParams
28|getSerial
29|MediaStore\.Downloads
29|MediaStore\.Audio
29|RELATIVE_PATH
30|\.getDisplay\(
30|getDisplay\(
31|setAutoEnterEnabled
31|MediaStore\.createWriteRequest
33|RuntimeShader
33|MonetCompat
34|createDeleteRequest
TABLE

status=0
"${diff_cmd[@]}" | awk -v table="/tmp/newapi-table.$$" '
BEGIN {
    while ((getline line < table) > 0) {
        split(line, parts, "|")
        n++; api[n] = parts[1]; pat[n] = parts[2]
    }
    guard = 0
}
/^\+\+\+ / { file = $2; sub(/^b\//, "", file) }
/^@@/ { guard = 0 }
/^\+/ && !/^\+\+\+/ {
    line = substr($0, 2)
    if (line ~ /^[[:space:]]*(\/\/|\*|\/\*)/) next
    if (line ~ /SDK_INT[[:space:]]*(>=|>)[[:space:]]*(android\.os\.)?Build\.VERSION|SDK_INT >= [0-9]+|SDK_INT_INT/) guard = 1
    if (line ~ /SDK_INT[[:space:]]*(>=|>)[[:space:]]*[0-9]+/) guard = 1
    for (i = 1; i <= n; i++) {
        if (line ~ pat[i]) {
            if (guard) {
                printf "OK      %-9s %s: %s\n", "api" api[i], file, line
            } else {
                printf "REVIEW  %-9s %s: %s\n", "api" api[i], file, line
                bad++
            }
        }
    }
}
END {
    if (bad > 0) { printf "\n%d call(s) need a Build.VERSION guard or a note in the commit.\n", bad; exit 1 }
    printf "no unguarded API calls found in this diff\n"
}
'
status=$?
rm -f /tmp/newapi-table.$$
exit $status
