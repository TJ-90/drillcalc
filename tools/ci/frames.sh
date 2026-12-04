#!/usr/bin/env bash
# Scroll one screen on the attached phone and say where the frame time goes.
#   tools/ci/frames.sh home                      the home screen
#   tools/ci/frames.sh ver-kill-sheet            a calculator, by id
# It flings up and down four times each and prints two lines:
#   frames  what Android counted over the whole run: frames drawn, how many missed their deadline ("janky"), and the
#           50th / 90th / 99th percentile frame time.
#   where   the last 120 frames split into UI-thread work (compose, layout, draw) and render-thread work, each as
#           p50 / p90 / p99 in ms. A 120 Hz display gives a frame 8.3 ms.
# Read the UI-thread numbers first: the totals also include time the display spent waiting when it ran below 120 Hz.
# Branch builds are release builds (minified, not debuggable), so what this measures is what a user gets.
set -euo pipefail
HOST="${PHONE_HOST:-100.126.128.15}"; PKG="${PKG:-com.drillcalc.app.dev}"
Q="${1:?usage: frames.sh home|<calculator-id>}"
OPEN=""; [ "$Q" != "home" ] && OPEN="--es open $Q"
UP='adb shell input swipe 540 1900 540 500 220; sleep 0.9;'; DOWN='adb shell input swipe 540 600 540 2000 220; sleep 0.9;'
ssh "$HOST" "adb shell input keyevent KEYCODE_WAKEUP; adb shell am force-stop $PKG; adb shell am start -n $PKG/com.drillcalc.app.MainActivity $OPEN >/dev/null 2>&1; sleep 4;
adb shell dumpsys gfxinfo $PKG reset >/dev/null; $UP $UP $UP $UP $DOWN $DOWN $DOWN $DOWN
adb shell dumpsys gfxinfo $PKG framestats" | "$(dirname "$0")/../../.venv/bin/python" -c '
import sys
label = sys.argv[1]; rows = []; head = None; total = {}
for line in sys.stdin:
    line = line.strip()
    for key in ("Total frames rendered", "Janky frames", "50th percentile", "90th percentile", "99th percentile"):
        if line.startswith(key + ":"): total[key] = line.split(":", 1)[1].strip()
    if line.startswith("Flags,"): head = line.rstrip(",").split(","); continue
    if head and line[:1].isdigit() and line.count(",") >= len(head) - 1:
        try: d = dict(zip(head, map(int, line.rstrip(",").split(","))))
        except ValueError: continue
        if d["Flags"] == 0: rows.append(d)
def pct(a, p): a = sorted(a); return a[min(len(a) - 1, int(len(a) * p))] if a else 0.0
def span(a, b): return [(d[b] - d[a]) / 1e6 for d in rows]
def f(a): return "%4.1f /%5.1f /%5.1f" % (pct(a, .5), pct(a, .9), pct(a, .99))
print("%-24s frames  %s drawn, janky %s, p50 %s p90 %s p99 %s" % (label, total.get("Total frames rendered"), total.get("Janky frames"), total.get("50th percentile"), total.get("90th percentile"), total.get("99th percentile")))
print("%-24s where   ui %s  = compose %s + layout %s + draw %s   render %s   (ms, p50 / p90 / p99, last %d frames)" % ("", f(span("Vsync", "SyncQueued")), f(span("AnimationStart", "PerformTraversalsStart")), f(span("PerformTraversalsStart", "DrawStart")), f(span("DrawStart", "SyncQueued")), f(span("SyncStart", "FrameCompleted")), len(rows)))
' "$Q"
