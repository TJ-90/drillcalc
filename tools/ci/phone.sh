#!/usr/bin/env bash
# Wait for the GitHub Actions build of HEAD, then install its APK on the phone attached to the build host.
#   tools/ci/phone.sh [ref]      wait + install (ref defaults to HEAD)
#   PHONE_HOST=user@host tools/ci/phone.sh
# On a failed build it prints the compiler / Gradle errors instead.
set -euo pipefail
. "$(dirname "$0")/host.sh"
SHA=$(git rev-parse "${1:-HEAD}")
RID=""
for _ in $(seq 1 30); do
  RID=$(gh run list --commit "$SHA" --workflow "Build APK" --json databaseId --jq '.[0].databaseId' 2>/dev/null || true)
  [ -n "$RID" ] && break
  sleep 5
done
[ -n "$RID" ] || { echo "no workflow run for $SHA"; exit 2; }
# `gh run watch` also fails when the connection drops, so the run's own verdict decides.
gh run watch "$RID" --exit-status --interval 15 >/dev/null 2>&1 || true
for _ in $(seq 1 120); do
  [ "$(gh run view "$RID" --json status --jq .status 2>/dev/null)" = "completed" ] && break
  sleep 15
done
if [ "$(gh run view "$RID" --json conclusion --jq .conclusion 2>/dev/null)" != "success" ]; then
  echo "BUILD FAILED  run $RID"
  gh run view "$RID" --log-failed 2>/dev/null | cut -f3- | cut -d' ' -f2- \
    | grep -E "^e: |FAILED|What went wrong|AssertionError|expected:" | sed -E "s#file:///home/runner/work/[^/]+/[^/]+/##" | head -60
  exit 1
fi
OUT=$(mktemp -d)
gh run download "$RID" --pattern 'DrillCalc-*' --dir "$OUT" >/dev/null       # not the unsigned hand-over
APK=$(find "$OUT" -name '*.apk' | head -1)
echo "BUILD OK  run $RID  $(basename "$APK")  $(du -h "$APK" | cut -f1)"
scp -q "$APK" "$HOST:/tmp/drillcalc-dev.apk"
ssh "$HOST" 'adb install -r /tmp/drillcalc-dev.apk 2>&1 | grep -E "Success|Failure" || echo "INSTALL: no result line"'
rm -rf "$OUT"
