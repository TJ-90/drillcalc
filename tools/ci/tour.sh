#!/usr/bin/env bash
# Open one calculator on the attached phone by searching for it, and save a strip of N screenfuls.
#   tools/ci/tour.sh "vertical" 4 out.png [skip]   (search text must not contain spaces; skip = screenfuls to scroll past first)
set -euo pipefail
HOST="${PHONE_HOST:-100.126.128.15}"; PKG="${PKG:-com.drillcalc.app.dev}"
Q="$1"; N="${2:-3}"; OUT="$3"; SKIP="${4:-0}"; TMP=$(mktemp -d)
ssh "$HOST" "adb shell input keyevent KEYCODE_WAKEUP; adb shell am force-stop $PKG; adb logcat -c; adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1; sleep 2.5; adb shell input tap 540 400; sleep 0.8; adb shell input text '$Q'; sleep 1.2; adb shell input tap 540 560; sleep 2.5"
for _ in $(seq 1 "$SKIP"); do ssh "$HOST" 'adb shell input swipe 540 2050 540 420 300; sleep 0.5'; done
for i in $(seq 1 "$N"); do
  ssh "$HOST" 'adb exec-out screencap -p' > "$TMP/$i.png"
  ssh "$HOST" 'adb shell input swipe 540 2050 540 420 500; sleep 1.1'
done
ssh "$HOST" 'adb logcat -d | grep -E "FATAL EXCEPTION" -A 6 | head -8' || true
"$(dirname "$0")/../../.venv/bin/python" - "$OUT" "$TMP" "$N" <<'PY'
import sys
from PIL import Image
out, tmp, n = sys.argv[1], sys.argv[2], int(sys.argv[3])
pages = [Image.open(f"{tmp}/{i}.png").convert("RGB") for i in range(1, n + 1)]
w, h = pages[0].size
scale = 0.5
strip = Image.new("RGB", (int(w * scale) * n, int(h * scale)))
for i, p in enumerate(pages):
    strip.paste(p.resize((int(w * scale), int(h * scale))), (int(w * scale) * i, 0))
strip.save(out)
PY
rm -rf "$TMP"
