#!/usr/bin/env bash
# Raise the fork's version numbers in gradle.properties before a build, then print the new
# versionName (via tools/fork-version.sh), e.g. 4.1.1+2026-11-03.19-47.gdc4154f4+143.
#
#   FORK_VERSION_CODE  +1 on every build, never reset — it is the versionCode.
#   customBuildNumber  the +NNN counter: restarts at 0 when the upstream base changed (the pin,
#                      git merge-base HEAD master, differs from customBuildPin), else +1.
#   customBuildPin     the 8-char sha of the base the counter belongs to.
#
# Every build raises the numbers, an aborted one included: a gap is fine, a reuse is not.
# Commit gradle.properties with the next commit.

set -euo pipefail

die() { printf 'error: %s\n' "$*" >&2; exit 1; }

SCRIPT_DIR=$(cd "$(dirname "$0")" && pwd)
REPO_ROOT=$(cd "$SCRIPT_DIR/.." && pwd)
GP="$REPO_ROOT/gradle.properties"

[[ -f "$GP" ]] || die "gradle.properties not found: $GP"

counter=$(grep -oP '^customBuildNumber=\K\d+' "$GP" || true)
[[ -n "$counter" ]] || die "customBuildNumber=<int> line not found in $GP"
code=$(grep -oP '^FORK_VERSION_CODE=\K\d+' "$GP" || true)
[[ -n "$code" ]] || die "FORK_VERSION_CODE=<int> line not found in $GP"
old_pin=$(grep -oP '^customBuildPin=\K\S*' "$GP" || true)

pin=$(git -C "$REPO_ROOT" merge-base HEAD master 2>/dev/null | cut -c1-8 || true)

if [[ ${#pin} -eq 8 && -n "$old_pin" && "$pin" != "$old_pin" ]]; then
    new_counter=0          # a new upstream base: the counter starts again at +000
else
    new_counter=$((counter + 1))
fi
new_code=$((code + 1))

sed -i "s/^customBuildNumber=.*/customBuildNumber=${new_counter}/" "$GP"
sed -i "s/^FORK_VERSION_CODE=.*/FORK_VERSION_CODE=${new_code}/" "$GP"
if [[ ${#pin} -eq 8 ]]; then
    if grep -q '^customBuildPin=' "$GP"; then
        sed -i "s/^customBuildPin=.*/customBuildPin=${pin}/" "$GP"
    else
        printf 'customBuildPin=%s\n' "$pin" >> "$GP"
    fi
fi

# One place renders the versionName (tools/fork-version.sh), so the bump line, the APK file
# name and the manifest can never disagree.
"$SCRIPT_DIR/fork-version.sh"
