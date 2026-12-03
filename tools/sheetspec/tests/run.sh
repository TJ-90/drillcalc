#!/usr/bin/env bash
# Control for tools/sheetspec: seeded-bad specs must be caught, good ones must pass, drafter output must validate.
#   tools/sheetspec/tests/run.sh
# Each tests/fixtures/<name>.json has <name>.expect: `# args: ...`, `# exit: N`, then one extended regex per line that
# must match a line of validate.py output (a leading `! ` means it must NOT match).
set -u
HERE="$(cd "$(dirname "$0")" && pwd)"
TOOLS="$(dirname "$HERE")"
PY="${PY:-$TOOLS/../../.venv/bin/python}"
export SHEETSPEC_WAIVERS="$HERE/waivers"
fail=0; n=0
for spec in "$HERE"/fixtures/*.json; do
  name="$(basename "$spec" .json)"; exp="$HERE/fixtures/$name.expect"
  args="$(sed -n 's/^# args: //p' "$exp")"; want="$(sed -n 's/^# exit: //p' "$exp")"
  out="$("$PY" "$TOOLS/validate.py" $args "$spec" 2>&1)"; code=$?
  n=$((n+1)); bad=""
  [ "$code" = "$want" ] || bad="$bad exit $code (wanted $want);"
  while IFS= read -r pat; do
    case "$pat" in '#'*|'') continue ;; esac
    if [ "${pat#! }" != "$pat" ]; then
      echo "$out" | grep -Eq -- "${pat#! }" && bad="$bad unexpected /${pat#! }/;"
    else
      echo "$out" | grep -Eq -- "$pat" || bad="$bad missing /$pat/;"
    fi
  done < "$exp"
  if [ -n "$bad" ]; then echo "FAIL $name:$bad"; echo "$out" | sed 's/^/    /'; fail=$((fail+1)); else echo "ok   $name"; fi
done
# gold spec: no errors
"$PY" "$TOOLS/validate.py" --strict "$TOOLS/../../core/src/main/resources/com/drillcalc/core/specs/kick-tolerance.json" >/dev/null 2>&1
if [ $? -eq 0 ]; then echo "ok   gold kick-tolerance --strict"; else echo "FAIL gold kick-tolerance --strict"; fail=$((fail+1)); fi
# drafter: four sheets, 0 errors each
tmp="$(mktemp -d)"
for sheet in "Kick Tolerance" "CSG HYDRAULICING FORCE" "Casing landing calc" "TDS Stack Up"; do
  s="$(echo "$sheet" | tr 'A-Z ' 'a-z-')"
  "$PY" "$TOOLS/draft.py" "$sheet" --group "Well control" > "$tmp/$s.json" 2>"$tmp/err" || { echo "FAIL draft $sheet"; cat "$tmp/err"; fail=$((fail+1)); continue; }
  res="$("$PY" "$TOOLS/validate.py" "$tmp/$s.json" 2>&1)"; code=$?
  if [ $code -eq 0 ] && "$PY" "$TOOLS/preview.py" "$tmp/$s.json" >/dev/null 2>&1; then echo "ok   draft+validate+preview $sheet ($(echo "$res" | tail -1))"
  else echo "FAIL draft $sheet"; echo "$res" | grep ERROR | head; fail=$((fail+1)); fi
done
rm -rf "$tmp"
# index: ordered by group then title, only written when there are no errors
sp="$(mktemp -d)"; cp "$HERE/fixtures/ok-full.json" "$sp/ok-full.json"
"$PY" - "$sp" <<'PYEOF'
import json, sys
d = json.load(open(sys.argv[1] + '/ok-full.json'))
d.update(id='zz-casing', sheet='Casing landing calc', title='Aaa casing', group='Casing & liner', sections=[{'items': [{'type': 'in', 'cell': 'C10', 'label': 'x'}]}], hero=None)
del d['hero']
json.dump(d, open(sys.argv[1] + '/zz-casing.json', 'w'))
PYEOF
SHEETSPEC_SPECS="$sp" "$PY" "$TOOLS/validate.py" --write-index >/dev/null 2>&1
if [ "$(tr -d ' \n' < "$sp/index.json" 2>/dev/null)" = '["ok-full","zz-casing"]' ]; then echo "ok   write-index order (group, title)"; else echo "FAIL write-index: $(cat "$sp/index.json" 2>&1)"; fail=$((fail+1)); fi
cp "$HERE/fixtures/bad-link.json" "$sp/bad-link.json"; rm "$sp/index.json"
SHEETSPEC_SPECS="$sp" "$PY" "$TOOLS/validate.py" --write-index >/dev/null 2>&1
if [ ! -e "$sp/index.json" ]; then echo "ok   write-index refused on errors"; else echo "FAIL write-index wrote despite errors"; fail=$((fail+1)); fi
rm -rf "$sp"
echo "$n fixtures, $fail failed"
[ "$fail" = 0 ]
