#!/usr/bin/env bash
# Open every sheet calculator on the attached phone, edit nothing, and report crashes.
# Saves the first screenful of each to OUT_DIR.   tools/ci/crawl.sh OUT_DIR
set -uo pipefail
HOST="${PHONE_HOST:-100.126.128.15}"; PKG="${PKG:-com.drillcalc.app.dev}"; OUT="$1"; mkdir -p "$OUT"
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
"$ROOT/.venv/bin/python" - "$ROOT" <<'PY' > "$OUT/list.txt"
import json, sys, os
d = os.path.join(sys.argv[1], 'core/src/main/resources/com/drillcalc/core/specs')
for sid in json.load(open(os.path.join(d, 'index.json'))):
    j = json.load(open(os.path.join(d, sid + '.json')))
    print(sid + '\t' + j['title'])
PY
fail=0
while IFS=$'\t' read -r sid title; do
  ssh -n "$HOST" "adb shell am force-stop $PKG; adb logcat -c; adb shell am start -n $PKG/com.drillcalc.app.MainActivity --es open $sid >/dev/null 2>&1; sleep 3.2; adb shell input swipe 540 2000 540 600 300; sleep 0.6; adb shell input swipe 540 600 540 2000 300; sleep 0.9"
  ssh -n "$HOST" 'adb exec-out screencap -p' > "$OUT/$sid.png"
  crash=$(ssh -n "$HOST" 'adb logcat -d | grep -E "FATAL EXCEPTION" -A 5 | head -6' || true)
  focus=$(ssh -n "$HOST" "adb shell dumpsys window | grep -c 'mCurrentFocus.*$PKG'" || true)
  if [ -n "$crash" ] || [ "$focus" = "0" ]; then echo "CRASH $sid: $crash"; fail=$((fail+1)); else echo "ok    $sid"; fi
done < "$OUT/list.txt"
echo "$fail crashed"
