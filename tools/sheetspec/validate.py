#!/usr/bin/env python
"""Strict checker for sheet specs (schema: core/.../spec/SheetSpec.kt).

  validate.py [--strict] [--all] [--write-index] [spec.json ...]

No spec args = every spec in core/src/main/resources/com/drillcalc/core/specs/.
Output: one line per finding `LEVEL spec-id CELL message`, then per spec
`spec-id: E errors, W warnings, inputs N, outputs N, coverage X% of terminal results (waived N)`.
Exit 1 on any ERROR. --strict promotes every WARN to ERROR (the bar for "done").
Coverage warnings are capped at 40 lines per kind unless --all; waive with tools/sheetspec/waivers/<id>.txt
(lines `ADDR reason`, ADDR may be a range). --write-index writes specs/index.json when there are no errors.
"""
from pathlib import Path
import glob, json, os, re, sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from common import *  # noqa

# schema mirror of SheetSpec.kt: field -> (python types, required)
SPEC_F = {'sheet': (str, 1), 'id': (str, 1), 'title': (str, 1), 'blurb': (str, 1), 'group': (str, 1),
          'icon': (str, 0), 'tint': (str, 0), 'hero': (dict, 0), 'key': (list, 0), 'sections': (list, 1), 'notes': (list, 0)}
SECTION_F = {'title': (str, 0), 'footer': (str, 0), 'items': (list, 1), 'when': (dict, 0), 'detail': (bool, 0)}
WHEN_F = {'cell': (str, 1), 'is': (list, 1)}
INPUT_F = {'type': (str, 0), 'cell': (str, 1), 'label': (str, 1), 'unit': (str, 0), 'kind': (str, 0),
           'choices': (list, 0), 'hint': (str, 0), 'detail': (bool, 0), 'well': (str, 0)}
OUTPUT_F = {'type': (str, 0), 'cell': (str, 1), 'label': (str, 1), 'unit': (str, 0), 'dp': (int, 0),
            'strong': (bool, 0), 'hint': (str, 0), 'tone': (dict, 0), 'detail': (bool, 0)}
TONE_F = {'cell': (str, 0), 'good': (list, 0), 'warn': (list, 0), 'bad': (list, 0)}
TONES = ('bad', 'warn', 'good')         # worst first: between equal fits the worse tone wins, as in ToneRule.of
LINK_F = {'type': (str, 0), 'cell': (str, 1), 'label': (str, 1), 'unit': (str, 0), 'dp': (int, 0), 'override': (bool, 0),
          'detail': (bool, 0)}
TABLE_F = {'type': (str, 0), 'columns': (list, 1), 'firstRow': (int, 1), 'lastRow': (int, 1), 'layout': (str, 0),
           'grow': (bool, 0), 'titleColumn': (str, 0), 'readOnly': (bool, 0), 'trim': (bool, 0)}
COLUMN_F = {'col': (str, 1), 'head': (str, 1), 'unit': (str, 0), 'dp': (int, 0), 'kind': (str, 0), 'choices': (list, 0)}
NOTE_F = {'type': (str, 0), 'text': (str, 1)}
CHART_F = {'type': (str, 0), 'x': (str, 1), 'series': (list, 1), 'xLabel': (str, 0), 'yLabel': (str, 0)}
SERIES_F = {'range': (str, 1), 'label': (str, 1)}
CHECK_F = {'type': (str, 0), 'cell': (str, 1), 'level': (str, 0)}
PICK_F = {'type': (str, 0), 'cell': (str, 1), 'label': (str, 1), 'value': (str, 1), 'by': (list, 1)}
BY_F = {'label': (str, 1), 'range': (str, 1), 'unit': (str, 0)}
PLUG_F = {'type': (str, 0), 'shoe': (str, 1), 'bottom': (str, 1), 'top': (str, 1), 'topPipeIn': (str, 1)}
BORE_F = {'type': (str, 0), 'bottom': (str, 1), 'shoe': (dict, 0), 'string': (dict, 0), 'fluids': (list, 1),
          'marks': (list, 0), 'unit': (str, 0), 'fromShoe': (bool, 0)}
MARK_F = {'label': (str, 1), 'depth': (str, 1)}
STRING_F = {'label': (str, 1), 'bottom': (str, 1), 'top': (str, 0)}
FLUID_F = {'label': (str, 1), 'kind': (str, 1), 'bottom': (str, 1), 'top': (str, 0), 'length': (str, 0),
           'where': (str, 0), 'callout': (bool, 0)}
FLUID_KINDS = ('lead', 'tail', 'cement', 'spacer', 'pill', 'influx')
FLUID_WHERE = ('annulus', 'string', 'hole')
FIGURE_F = {'type': (str, 0), 'name': (str, 1)}
ITEM_F = {'in': INPUT_F, 'out': OUTPUT_F, 'link': LINK_F, 'table': TABLE_F, 'note': NOTE_F, 'chart': CHART_F,
          'check': CHECK_F, 'pick': PICK_F, 'plug': PLUG_F, 'bore': BORE_F, 'figure': FIGURE_F}
FIGURES = Path(__file__).resolve().parents[2] / 'core/src/main/resources/com/drillcalc/core/figures'
WELL_SHEET = 'INPUT DATA'
# The INPUT DATA cells an input may name with "well", each with the unit it is entered in. Add a cell only after reading
# its label and unit on the sheet; an input must carry the same unit, so a value is never offered across units.
WELL_UNITS = {'D1': 'in', 'D3': 'ppg', 'D4': 'ft', 'D5': 'ft', 'D6': 'in', 'D8': 'in', 'D9': 'ft', 'D10': 'ft',
              'D14': 'ppg', 'T23': 'lb/100ft²'}
KEY_MAX = 6             # key results on screen at once: more than this is a second results section, not a summary

# An entry of a tone or a "when": a comparison for a number, "*" for any text, else the start of the cell's text.
COMPARISON = re.compile(r'^(<=|>=|<>|<|>|=)\s*(-?\d+(?:\.\d+)?)$')
STRING = re.compile(r'"((?:[^"]|"")*)"')
OPS = {'<': lambda v, n: v < n, '<=': lambda v, n: v <= n, '>': lambda v, n: v > n, '>=': lambda v, n: v >= n,
       '=': lambda v, n: v == n, '<>': lambda v, n: v != n}


def entry_rank(entry, value):
    """Match.rank in SheetSpec.kt: None when the entry does not fit the value, else how closely it does."""
    e = entry.strip()
    m = COMPARISON.match(e)
    if isinstance(value, (int, float)) and not isinstance(value, bool):
        return 1 if m and OPS[m.group(1)](value, float(m.group(2))) else None
    if isinstance(value, str):
        text = value.strip()
        if not text or not e or m:
            return None
        if e == '*':
            return 0
        return len(e) if text.lower().startswith(e.lower()) else None
    return None

CAP = 40


class Report:
    def __init__(self, sid, strict):
        self.sid, self.strict = sid, strict
        self.lines, self.errors, self.warnings = [], 0, 0
        self.inputs = self.outputs = 0
        self.cov_total = self.cov_shown = self.waived = 0
        self._cap = {}

    def err(self, cell, msg):
        self.lines.append(('ERROR', cell, msg))
        self.errors += 1

    def warn(self, cell, msg, kind=None):
        if kind:
            self._cap[kind] = self._cap.get(kind, 0) + 1
        self.lines.append(('ERROR' if self.strict else 'WARN', cell, msg, kind))
        if self.strict:
            self.errors += 1
        else:
            self.warnings += 1

    def emit(self, show_all):
        seen = {}
        for ln in self.lines:
            level, cell, msg = ln[:3]
            kind = ln[3] if len(ln) > 3 else None
            if kind and not show_all:
                seen[kind] = seen.get(kind, 0) + 1
                if seen[kind] > CAP:
                    continue
            print(f'{level} {self.sid} {cell or "-"} {msg}')
        if not show_all:
            for kind, n in self._cap.items():
                if n > CAP:
                    print(f'{"ERROR" if self.strict else "WARN"} {self.sid} - ... {n - CAP} more "{kind}" findings hidden (--all shows them)')
        cov = 100 if self.cov_total == 0 else int(100 * self.cov_shown / self.cov_total)
        print(f'{self.sid}: {self.errors} errors, {self.warnings} warnings, inputs {self.inputs}, outputs {self.outputs}, '
              f'coverage {cov}% of terminal results (waived {self.waived})')


def check_fields(rep, where, obj, schema, cell=None):
    """Mirror kotlinx strictness: unknown key, missing required, wrong JSON type."""
    if not isinstance(obj, dict):
        rep.err(cell, f'{where}: must be an object')
        return False
    ok = True
    for k, v in obj.items():
        if k not in schema:
            rep.err(cell, f'{where}: unknown key "{k}" (allowed: {", ".join(sorted(schema))})')
            ok = False
            continue
        t = schema[k][0]
        good = isinstance(v, t) and not (t is int and isinstance(v, bool))
        if v is None and not schema[k][1]:
            good = True                       # explicit null is fine for optional fields
        if t is float and isinstance(v, int):
            good = True
        if not good:
            rep.err(cell, f'{where}: "{k}" must be {t.__name__}, got {type(v).__name__}')
            ok = False
    for k, (t, req) in schema.items():
        if req and k not in obj:
            rep.err(cell, f'{where}: missing required key "{k}"')
            ok = False
    if 'choices' in schema and isinstance(obj.get('choices'), list):
        if not all(isinstance(c, str) for c in obj['choices']):
            rep.err(cell, f'{where}: choices must be strings')
            ok = False
    return ok


class Ctx:
    def __init__(self, wb, sheet, rep):
        self.wb, self.sheet, self.rep = wb, sheet, rep

    def loc(self, addr, where):
        """'C5' or 'Other Sheet!C5' -> (Sheet, 'C5') or None (error reported)."""
        sh, a = self.sheet, addr
        if isinstance(addr, str) and '!' in addr:
            nm, a = addr.rsplit('!', 1)
            sh = self.wb.get(nm)
            if sh is None:
                self.rep.err(addr, f'{where}: sheet "{nm}" not in workbook')
                return None
        if not isinstance(a, str) or not split_addr(a):
            self.rep.err(addr, f'{where}: "{addr}" is not a valid A1 address (upper-case, no $)')
            return None
        return sh, a


def shown_key(sh, a, ctx):
    return (sh.name, a)


def validate_spec(path, wb, strict, refidx):
    stem = os.path.splitext(os.path.basename(path))[0]
    rep = Report(stem, strict)
    try:
        spec = load_json_strict(path)
    except (ValueError, OSError) as e:
        rep.err(None, f'JSON does not parse: {e}')
        return rep
    if not check_fields(rep, 'spec', spec, SPEC_F):
        # still try to continue when it is only an unknown key
        if not isinstance(spec, dict) or 'sections' not in spec or not isinstance(spec.get('sections'), list):
            return rep
    sid = spec.get('id')
    if sid != stem:
        rep.err(None, f'id "{sid}" must equal the file name stem "{stem}"')
    if isinstance(sid, str) and not re.match(r'^[a-z0-9]+(-[a-z0-9]+)*$', sid):
        rep.err(None, f'id "{sid}" must be kebab-case a-z0-9')
    if spec.get('group') not in GROUPS:
        rep.err(None, f'group "{spec.get("group")}" not in Groups: {GROUPS}')
    if 'tint' in spec and spec['tint'] not in TINTS:
        rep.err(None, f'tint "{spec["tint"]}" not allowed: {TINTS}')
    for k in ('title', 'blurb'):
        if isinstance(spec.get(k), str) and not spec[k].strip():
            rep.err(None, f'{k} is empty')
    if isinstance(spec.get('blurb'), str) and len(spec['blurb']) > 70:
        rep.warn(None, f'blurb is {len(spec["blurb"])} chars; keep one short line (<= 70)')
    if isinstance(spec.get('icon'), str) and not spec['icon'].strip():
        rep.err(None, 'icon is empty')
    for k in ('title', 'blurb'):
        if isinstance(spec.get(k), str) and 'TODO' in spec[k]:
            rep.warn(None, f'{k} is a draft placeholder')
    notes = spec.get('notes')
    if isinstance(notes, list):
        for i, n in enumerate(notes):
            if not isinstance(n, str) or not n.strip():
                rep.err(None, f'notes[{i}] must be a non-empty string')

    sheet = wb.get(spec.get('sheet')) if isinstance(spec.get('sheet'), str) else None
    if sheet is None:
        rep.err(None, f'sheet "{spec.get("sheet")}" not in workbook (names are exact, case-sensitive)')
        return rep
    if not sheet.visible:
        rep.err(None, f'sheet "{sheet.name}" is hidden in the workbook')
    ctx = Ctx(wb, sheet, rep)

    shown = {}            # (sheet, addr) -> how
    input_cells = {}      # (sheet, addr) -> where, for duplicate detection
    rep_shown_nonresult = set()

    def mark(sh, a, how):
        shown.setdefault((sh.name, a), how)

    def style_label(where_cell, label, what='label'):
        if not isinstance(label, str):
            return
        if not label.strip():
            rep.err(where_cell, f'{what} is empty')
            return
        if len(label) > 32:
            rep.warn(where_cell, f'{what} "{label}" is {len(label)} chars (style: <= 32)')
        letters = re.sub(r'[^A-Za-z]', '', label)
        if len(letters) >= 4 and label.upper() == label and (len(label.split()) > 1 or len(letters) > 6):
            rep.warn(where_cell, f'{what} "{label}" is ALL CAPS (style: sentence case, acronyms upper)')
        if 'TODO' in label or re.match(r'^Cell [A-Z]{1,3}[0-9]+$', label):
            rep.warn(where_cell, f'{what} "{label}" is a draft placeholder')
        if label.rstrip().endswith(':'):
            rep.warn(where_cell, f'{what} "{label}" ends with a colon')
        m = re.search(r'\(([^()]{1,8})\)\s*$', label)
        if m and m.group(1).strip().lower() in UNIT_WORDS:
            rep.warn(where_cell, f'{what} "{label}" carries its unit; move "{m.group(1)}" to the unit field')

    def style_unit(cell, unit):
        if isinstance(unit, str) and len(unit) > 12:
            rep.warn(cell, f'unit "{unit}" is long (style: short symbol)')

    def check_dp(cell, it):
        dp = it.get('dp')
        if isinstance(dp, int) and not isinstance(dp, bool) and not (0 <= dp <= 8):
            rep.err(cell, f'dp {dp} out of range 0..8')

    def hidden_warn(sh, a):
        if sh.hidden(a):
            rep.warn(a, 'cell is in a hidden row/column of the workbook; do not show hidden helper cells')

    def check_in(it, where):
        cell = it.get('cell')
        r = ctx.loc(cell, where)
        if not r:
            return
        sh, a = r
        rep.inputs += 1
        mark(sh, a, 'in')
        kind = it.get('kind', 'number')
        if kind not in KINDS:
            rep.err(cell, f'{where}: kind "{kind}" must be one of {KINDS}')
        k = sh.kind(a)
        if k == 'formula':
            f = sh.f.get(a)
            if f is None or has_refs(f, wb):
                hint = ' (a pure cross-sheet reference: use type "link")' if pure_link(f or '') else ''
                rep.err(cell, f'{where}: input cell holds formula "={f}" with cell references; inputs must be constants, blank, or reference-free formulas{hint}')
        key = (sh.name, a)
        if key in input_cells:
            rep.err(cell, f'{where}: cell already shown as input at {input_cells[key]}')
        input_cells[key] = where
        val = sh.value(a)
        if kind == 'number' and isinstance(val, str):
            rep.err(cell, f'{where}: kind number but the cell holds text "{val}"')
        if kind == 'datetime' and isinstance(val, str):
            rep.err(cell, f'{where}: kind datetime but the cell holds text "{val}"')
        if kind == 'text' and isinstance(val, (int, float)) and not isinstance(val, bool):
            rep.warn(cell, f'{where}: kind text but the cell holds the number {val}')
        choices = it.get('choices') or []
        if kind == 'choice':
            if not choices:
                rep.err(cell, f'{where}: kind choice needs a non-empty choices list')
            elif isinstance(val, str) and val.strip().lower() not in [c.strip().lower() for c in choices]:
                rep.err(cell, f'{where}: workbook value "{val}" is not one of choices {choices}')
        elif choices:
            rep.warn(cell, f'{where}: choices given but kind is "{kind}"')
        elif kind != 'choice' and dropdown_of(sh, a):
            rep.warn(cell, f'{where}: workbook cell has a dropdown; use kind choice')
        elif isinstance(val, bool):
            rep.warn(cell, f'{where}: boolean value')
        style_label(cell, it.get('label'))
        style_unit(cell, it.get('unit'))
        hidden_warn(sh, a)
        check_well(it, where, kind)

    def check_well(it, where, kind):
        """An input that names the well's cell for the same quantity: a number constant on INPUT DATA.

        That the cell is one the app shares between screens is checked by SheetSpecsTest, which knows WellDataCells."""
        well = it.get('well')
        if well is None:
            return
        cell = it.get('cell')
        src = wb.get(WELL_SHEET)
        if not split_addr(well) or '!' in well:
            rep.err(cell, f'{where}.well: "{well}" must be an A1 address on {WELL_SHEET} (no sheet name)')
            return
        if kind != 'number':
            rep.err(cell, f'{where}.well: only a number input can take a well value, kind is "{kind}"')
        if it.get('detail'):
            rep.err(cell, f'{where}.well: working is not well data; drop "detail" or "well"')
        val = src.value(well) if src is not None else None
        if well not in WELL_UNITS:
            rep.err(cell, f'{where}.well: {WELL_SHEET}!{well} is not a well input the validator knows; read its label and unit on the sheet, then add it to WELL_UNITS')
        elif it.get('unit') != WELL_UNITS[well]:
            rep.err(cell, f'{where}.well: unit "{it.get("unit")}" is not {WELL_SHEET}!{well}\'s "{WELL_UNITS[well]}"; a well value is never offered across units')
        elif src is None or src.kind(well) != 'const' or not isinstance(val, (int, float)) or isinstance(val, bool):
            rep.err(cell, f'{where}.well: {WELL_SHEET}!{well} is not a number the user enters (saved value {val!r})')

    _dd = {}

    def dropdown_of(sh, a):
        m = sh.meta()
        if not m:
            return None
        if sh.name not in _dd:
            _dd[sh.name] = validation_cells(m)
        for cells, typ, f1 in _dd[sh.name]:
            if typ == 'list' and a in cells:
                return f1
        return None

    def check_formula_cell(it, where, what):
        cell = it.get('cell')
        r = ctx.loc(cell, where)
        if not r:
            return None
        sh, a = r
        if sh.kind(a) != 'formula':
            rep.err(cell, f'{where}: {what} cell is a {"constant (" + repr(sh.v.get(a)) + ")" if sh.kind(a) == "const" else "blank cell"}, not a formula; use "in"')
            return None
        mark(sh, a, what)
        val = sh.value(a)
        if isinstance(val, dict):
            rep.warn(cell, f'{where}: Excel saved an error value {val.get("e")} here')
        hidden_warn(sh, a)
        return sh, a

    def check_out(it, where, hero=False):
        r = check_formula_cell(it, where, 'out')
        if not r:
            return
        sh, a = r
        rep.outputs += 1
        check_dp(it.get('cell'), it)
        style_label(it.get('cell'), it.get('label'))
        style_unit(it.get('cell'), it.get('unit'))
        if hero:
            v = sh.value(a)
            if not (isinstance(v, (int, float)) and not isinstance(v, bool)):
                rep.err(it.get('cell'), f'{where}: hero must have a numeric saved value, got {v!r}')
        else:
            key = (sh.name, a)
            if key in shown_out:
                rep.warn(it.get('cell'), f'{where}: cell already shown as result at {shown_out[key]}')
            shown_out[key] = where

    shown_out = {}

    def check_link(it, where):
        cell = it.get('cell')
        r = ctx.loc(cell, where)
        if not r:
            return
        sh, a = r
        rep.outputs += 1
        check_dp(cell, it)
        style_label(cell, it.get('label'))
        style_unit(cell, it.get('unit'))
        if sh.kind(a) != 'formula':
            rep.err(cell, f'{where}: link cell is not a formula')
            return
        mark(sh, a, 'link')
        f = sh.f.get(a)
        pl = pure_link(f or '')
        if not pl:
            rep.err(cell, f'{where}: link formula "={f}" is not a pure single-cell reference to another sheet (e.g. ='
                          f'\'INPUT DATA\'!D15); use "out"' if f else f'{where}: link cell has no formula text')
        elif pl[0] == sh.name:
            rep.err(cell, f'{where}: link target is on the same sheet')
        elif wb.get(pl[0]) is None:
            rep.err(cell, f'{where}: link target sheet "{pl[0]}" not in workbook')
        hidden_warn(sh, a)

    def check_table(it, where):
        cols = it.get('columns') if isinstance(it.get('columns'), list) else []
        fr, lr = it.get('firstRow'), it.get('lastRow')
        okrows = isinstance(fr, int) and isinstance(lr, int) and not isinstance(fr, bool) and not isinstance(lr, bool)
        if okrows:
            if fr < 1 or lr < 1:
                rep.err(None, f'{where}: rows must be >= 1')
                okrows = False
            elif fr > lr:
                rep.err(None, f'{where}: firstRow {fr} > lastRow {lr}')
                okrows = False
        if it.get('layout', 'grid') not in ('grid', 'cards'):
            rep.err(None, f'{where}: layout must be grid or cards')
        if not cols:
            rep.err(None, f'{where}: table has no columns')
        seen = set()
        letters = []
        for i, col in enumerate(cols):
            cw = f'{where}.columns[{i}]'
            if not check_fields(rep, cw, col, COLUMN_F):
                continue
            cl = col.get('col')
            if not isinstance(cl, str) or not re.match(r'^[A-Z]{1,3}$', cl) or col_num(cl) > 16384:
                rep.err(None, f'{cw}: col "{cl}" is not a column letter')
                continue
            if cl in seen:
                rep.err(None, f'{cw}: column {cl} listed twice')
            seen.add(cl)
            letters.append(cl)
            if col.get('kind', 'number') not in KINDS + type(KINDS)(['label']):
                rep.err(None, f'{cw}: kind must be one of {KINDS} or label')
            check_dp(None, col)
            style_label(None, col.get('head'), 'head')
            style_unit(None, col.get('unit'))
            if col.get('kind') == 'choice' and not col.get('choices'):
                rep.err(None, f'{cw}: kind choice needs choices')
        tc = it.get('titleColumn')
        if tc is not None and tc not in letters:
            rep.err(None, f'{where}: titleColumn "{tc}" is not one of the table columns')
        if tc is not None and it.get('layout') != 'cards':
            rep.warn(None, f'{where}: titleColumn only matters for layout cards')
        if not okrows:
            return
        if lr - fr + 1 > 500:
            rep.warn(None, f'{where}: table has {lr - fr + 1} rows')
        blank_cols = []
        for i, col in enumerate(cols):
            cl = col.get('col') if isinstance(col, dict) else None
            if cl not in letters:
                continue
            nonblank = 0
            bad_choice = None
            for r in range(fr, lr + 1):
                a = f'{cl}{r}'
                k = sheet.kind(a)
                mark(sheet, a, 'table')
                if k != 'blank':
                    nonblank += 1
                if k == 'formula':
                    rep.outputs += 1
                else:
                    rep.inputs += 1
                    key = (sheet.name, a)
                    if key in input_cells and 'table' not in input_cells[key]:
                        rep.err(a, f'{where}: cell already shown as input at {input_cells[key]}')
                    input_cells.setdefault(key, where)
                if k == 'formula' and col.get('kind') in ('text', 'choice', 'datetime') and False:
                    pass
                v = sheet.value(a) if k == 'const' else None
                if col.get('kind') == 'choice' and isinstance(v, str) and col.get('choices'):
                    if v.strip().lower() not in [c.strip().lower() for c in col['choices']] and bad_choice is None:
                        bad_choice = (a, v)
                if col.get('kind', 'number') == 'number' and isinstance(v, str) and k == 'const':
                    rep.err(a, f'{where}: column {cl} is kind number but {a} holds text "{v}"')
                    break
            blank_cols.append(cl) if nonblank == 0 else None
            if bad_choice:
                rep.err(bad_choice[0], f'{where}: workbook value "{bad_choice[1]}" not in column {cl} choices')
        # A blank column is an entry column (the user fills it in); a table with nothing in it at all is a mistake.
        if blank_cols and len(blank_cols) == len(cols):
            rep.err(f'{blank_cols[0]}{fr}:{blank_cols[-1]}{lr}', f'{where}: no column has a non-blank cell in rows {fr}-{lr}')

    def check_entries(entries, where, cell, sh, a):
        """Entries of a tone or a "when" against the formula of the cell they judge."""
        ok = True
        texts = [t.replace('""', '"').strip().lower() for t in STRING.findall(sh.f.get(a) or '')]
        for e in entries:
            if not isinstance(e, str) or not e.strip():
                rep.err(cell, f'{where}: entries must be non-empty strings, got {e!r}')
                ok = False
            elif e.strip() != '*' and not COMPARISON.match(e.strip()) and not any(t.startswith(e.strip().lower()) for t in texts):
                rep.err(cell, f'{where}: "{e}" does not start any text the formula of {a} can give '
                              f'({", ".join(sorted(set(repr(t) for t in texts if t))) or "it gives no text"})')
                ok = False
        return ok

    def check_tone(it, where):
        """A result coloured by a verdict the workbook gives: text it starts with, or a comparison for a number."""
        tone = it.get('tone')
        if tone is None or not check_fields(rep, where + '.tone', tone, TONE_F, it.get('cell')):
            return
        judged = tone.get('cell') or it.get('cell')
        r = ctx.loc(judged, where + '.tone')
        if not r:
            return
        sh, a = r
        if sh.kind(a) != 'formula':
            rep.err(judged, f'{where}.tone: {judged} is not a formula; a tone follows a verdict the workbook calculates')
            return
        mark(sh, a, 'tone')
        lists = {t: tone.get(t) or [] for t in TONES}
        if not any(lists.values()):
            rep.err(judged, f'{where}.tone: needs at least one of good, warn, bad')
            return
        seen = {}
        for t in TONES:
            if not check_entries(lists[t], f'{where}.tone.{t}', judged, sh, a):
                return
            for e in lists[t]:
                k = e.strip().lower()
                if k in seen:
                    rep.err(judged, f'{where}.tone: "{e}" is listed under both {seen[k]} and {t}')
                seen[k] = t
        val = sh.value(a)
        fits = [(entry_rank(e, val), t) for t in TONES for e in lists[t] if entry_rank(e, val) is not None]
        has_text = any(e.strip() != '*' and not COMPARISON.match(e.strip()) for t in TONES for e in lists[t])
        if isinstance(val, str) and val.strip() and has_text and not fits:
            rep.warn(judged, f'{where}.tone: the saved value "{val}" fits no entry, so the workbook\'s own example would be uncoloured')

    def check_when(sec, where):
        """A section for one case: on screen only while its cell reads as one of the entries."""
        cond = sec.get('when')
        if cond is None or not check_fields(rep, where + '.when', cond, WHEN_F, cond.get('cell') if isinstance(cond, dict) else None):
            return
        r = ctx.loc(cond['cell'], where + '.when')
        if not r:
            return
        sh, a = r
        if sh.kind(a) != 'formula':
            rep.err(cond['cell'], f'{where}.when: {cond["cell"]} is not a formula; a case is chosen by a cell the workbook calculates')
            return
        mark(sh, a, 'when')
        if not cond['is']:
            rep.err(cond['cell'], f'{where}.when: "is" needs at least one entry')
        check_entries(cond['is'], f'{where}.when.is', cond['cell'], sh, a)

    def check_plug(it, where):
        """A plug drawing: four cells that each hold a depth."""
        for k in ('shoe', 'bottom', 'top', 'topPipeIn'):
            r = ctx.loc(it.get(k), f'{where}.{k}')
            if not r:
                continue
            sh, a = r
            val = sh.value(a)
            if not isinstance(val, (int, float)) or isinstance(val, bool):
                rep.err(it.get(k), f'{where}.{k}: a plug depth must be a number, saved value is {val!r}')
            mark(sh, a, 'plug')

    def check_bore(it, where):
        """A drawing of the hole: every address is a cell holding a number, and each fluid has a top or a length."""
        def depth(addr, w):
            r = ctx.loc(addr, w)
            if not r:
                return
            sh, a = r
            val = sh.value(a)
            if not isinstance(val, (int, float)) or isinstance(val, bool):
                rep.err(addr, f'{w}: a bore depth must be a number, saved value is {val!r}')
            mark(sh, a, 'bore')

        depth(it.get('bottom'), f'{where}.bottom')
        if it.get('fromShoe') and not it.get('shoe'):
            rep.err(None, f'{where}: "fromShoe" needs a "shoe" to start the drawing at')
        for k, schema in (('shoe', MARK_F), ('string', STRING_F)):
            part = it.get(k)
            if part is None or not check_fields(rep, f'{where}.{k}', part, schema):
                continue
            style_label(None, part['label'])
            for d in ('depth', 'bottom', 'top'):
                if part.get(d) is not None:
                    depth(part[d], f'{where}.{k}.{d}')
        if not it['fluids']:
            rep.err(None, f'{where}: a bore needs at least one fluid; a hole with nothing in it explains nothing')
        for fi, f in enumerate(it['fluids']):
            w = f'{where}.fluids[{fi}]'
            if not check_fields(rep, w, f, FLUID_F):
                continue
            style_label(None, f['label'])
            if f['kind'] not in FLUID_KINDS:
                rep.err(None, f'{w}: kind "{f["kind"]}" must be one of {FLUID_KINDS}')
            if f.get('where', 'annulus') not in FLUID_WHERE:
                rep.err(None, f'{w}: where "{f.get("where")}" must be one of {FLUID_WHERE}')
            if (f.get('top') is None) == (f.get('length') is None):
                rep.err(None, f'{w}: give "top" or "length", one of them')
            for d in ('bottom', 'top', 'length'):
                if f.get(d) is not None:
                    depth(f[d], f'{w}.{d}')
        for mi, m in enumerate(it.get('marks') or []):
            w = f'{where}.marks[{mi}]'
            if check_fields(rep, w, m, MARK_F):
                style_label(None, m['label'])
                depth(m['depth'], f'{w}.depth')

    def check_detail(it, where):
        if it.get('detail') and it.get('strong'):
            rep.warn(it.get('cell'), f'{where}: a strong result is not working; drop "detail" or "strong"')

    def check_range(text, where):
        """'B15:B45' (optionally 'Sheet!B15:B45') -> (sheet, [addrs]) or None."""
        sh, t = sheet, text
        if isinstance(text, str) and '!' in text:
            nm, t = text.rsplit('!', 1)
            sh = wb.get(nm)
            if sh is None:
                rep.err(text, f'{where}: sheet "{nm}" not in workbook')
                return None
        rg = split_range(t) if isinstance(t, str) else None
        if not rg:
            rep.err(text, f'{where}: "{text}" is not a valid range like B15:B45')
            return None
        c1, r1, c2, r2 = rg
        if c1 != c2 and r1 != r2:
            rep.err(text, f'{where}: range must be a single column or single row')
            return None
        addrs = [addr_of(c, r) for r in range(r1, r2 + 1) for c in range(c1, c2 + 1)]
        return sh, addrs

    def check_check(it, where):
        """A warning: a formula that gives a sentence when something is wrong and nothing otherwise."""
        if it.get('level', 'warn') not in ('warn', 'stop'):
            rep.err(it.get('cell'), f'{where}: level "{it.get("level")}" must be "warn" or "stop"')
        r = check_formula_cell(it, where, 'check')
        if r and not isinstance(r[0].value(r[1]), (str, type(None))):
            rep.err(it.get('cell'), f'{where}: a check cell must give text or nothing, saved value is {r[0].value(r[1])!r}')

    def check_pick(it, where):
        """An input chosen from a table: `value` holds what goes in the cell, each `by` column narrows the rows."""
        cell = it.get('cell')
        r = ctx.loc(cell, where)
        if not r:
            return
        sh, a = r
        rep.inputs += 1
        mark(sh, a, 'in')
        if sh.kind(a) == 'formula':
            rep.err(cell, f'{where}: pick cell holds a formula; it must be a constant the choice can replace')
        style_label(cell, it.get('label'))
        values = check_range(it.get('value'), f'{where}.value')
        if not it['by']:
            rep.err(cell, f'{where}: "by" needs at least one column')
        for i, by in enumerate(it['by']):
            w = f'{where}.by[{i}]'
            if not isinstance(by, dict) or not check_fields(rep, w, by, BY_F, cell):
                continue
            style_label(cell, by.get('label'))
            style_unit(cell, by.get('unit'))
            col = check_range(by.get('range'), w)
            if col and values and len(col[1]) != len(values[1]):
                rep.err(cell, f'{w}: range has {len(col[1])} cells, "value" has {len(values[1])}')
        if values and sh.v.get(a) not in [values[0].v.get(x) for x in values[1]]:
            rep.err(cell, f'{where}: the saved value {sh.v.get(a)!r} is not in the "value" range')

    def check_chart(it, where):
        xs = check_range(it.get('x'), where + '.x')
        series = it.get('series') if isinstance(it.get('series'), list) else []
        if not series:
            rep.err(None, f'{where}: chart needs at least one series')
        rs = []
        for i, s in enumerate(series):
            sw = f'{where}.series[{i}]'
            if not check_fields(rep, sw, s, SERIES_F):
                continue
            style_label(None, s.get('label'))
            r = check_range(s.get('range'), sw + '.range')
            if r:
                rs.append((sw, s['range'], r))
        allr = ([(where + '.x', it.get('x'), xs)] if xs else []) + rs
        # A blank series is one the user fills in (e.g. actual readings); x, and at least one series, must hold data.
        blank = [(w, txt) for w, txt, (sh, addrs) in allr if not any(sh.kind(a) != 'blank' for a in addrs)]
        for w, txt in blank:
            if w.endswith('.x') or len(blank) >= len(rs):
                rep.err(txt, f'{w}: range has no non-blank cell')
        for w, txt, (sh, addrs) in allr:
            for a in addrs:
                mark(sh, a, 'chart')
        if xs:
            for sw, txt, (sh, addrs) in rs:
                if len(addrs) != len(xs[1]):
                    rep.err(txt, f'{sw}: series has {len(addrs)} points but x has {len(xs[1])}')

    # ---- hero
    hero = spec.get('hero')
    if hero is not None:
        if isinstance(hero, dict) and hero.get('type', 'out') != 'out':
            rep.err(hero.get('cell'), f'hero: type must be "out", got "{hero.get("type")}"')
        if check_fields(rep, 'hero', hero, OUTPUT_F):
            check_out(hero, 'hero', hero=True)
            check_tone(hero, 'hero')
            if hero.get('detail'):
                rep.err(hero.get('cell'), 'hero: the headline result cannot be "detail"')

    # ---- sections
    key_rows = {}         # cell as written -> whether its section is for one case, for every result that may be key
    secs = spec.get('sections') if isinstance(spec.get('sections'), list) else []
    if not secs:
        rep.err(None, 'sections: at least one section required')
    for si, sec in enumerate(secs):
        sw = f'sections[{si}]'
        if not check_fields(rep, sw, sec, SECTION_F):
            continue
        if not sec['items']:
            rep.err(None, f'{sw}: section has no items')
        check_when(sec, sw)
        if sec.get('detail') and not (sec.get('title') or '').strip():
            rep.err(None, f'{sw}: a "detail" section folds to its title, so it needs one')
        rows = [it for it in sec['items'] if isinstance(it, dict)]
        # A kill sheet is checked line by line against the rig: only a section of tables may fold. Whether a table is
        # intermediate (it feeds another table) is the author's call (AGENTS.md, Conventions).
        if stem.endswith('-kill-sheet'):
            if any(it.get('detail') for it in rows):
                rep.err(None, f'{sw}: nothing on a kill sheet is "detail" except a section of tables')
            if sec.get('detail') and any(it.get('type') != 'table' for it in rows):
                rep.err(None, f'{sw}: on a kill sheet a "detail" section may hold tables only')
        if rows and not sec.get('detail') and all(it.get('detail') is True for it in rows):
            rep.err(None, f'{sw}: every item is "detail"; mark the section "detail" instead, so it folds to its title')
        if sec.get('detail') and any(isinstance(it, dict) and it.get('type') == 'check' for it in sec['items']):
            rep.err(None, f'{sw}: a "detail" section cannot hold a check; a folded warning would not be seen')
        for ii, it in enumerate(sec['items']):
            w = f'{sw}.items[{ii}]'
            if not isinstance(it, dict):
                rep.err(None, f'{w}: must be an object')
                continue
            t = it.get('type')
            if t not in ITEM_F:
                rep.err(it.get('cell'), f'{w}: type "{t}" must be one of {sorted(ITEM_F)}')
                continue
            if not check_fields(rep, w, it, ITEM_F[t], it.get('cell')):
                continue
            if t == 'in':
                check_in(it, w)
            elif t == 'out':
                check_out(it, w)
                check_tone(it, w)
                check_detail(it, w)
                if not it.get('detail') and not sec.get('detail'):
                    key_rows.setdefault(it.get('cell'), sec.get('when') is not None)
            elif t == 'link':
                check_link(it, w)
            elif t == 'plug':
                check_plug(it, w)
            elif t == 'bore':
                check_bore(it, w)
            elif t == 'figure':
                if not (FIGURES / f'{it["name"]}.json').is_file():
                    rep.err(None, f'{w}: no figure "{it["name"]}"; export the sheet\'s drawing with tools/workbook/figures.py')
            elif t == 'table':
                check_table(it, w)
            elif t == 'chart':
                check_chart(it, w)
            elif t == 'check':
                check_check(it, w)
            elif t == 'pick':
                check_pick(it, w)
            elif t == 'note':
                if not it['text'].strip():
                    rep.err(None, f'{w}: note text is empty')

    # ---- key results: rows that are on the screen further down, a handful of them
    key = spec.get('key') if isinstance(spec.get('key'), list) else []
    for ki, cell in enumerate(key):
        kw = f'key[{ki}]'
        if not isinstance(cell, str):
            rep.err(None, f'{kw}: must be a cell address')
        elif cell in key[:ki]:
            rep.err(cell, f'{kw}: listed twice')
        elif isinstance(hero, dict) and cell == hero.get('cell'):
            rep.err(cell, f'{kw}: the headline result is already at the top')
        elif cell not in key_rows:
            rep.err(cell, f'{kw}: not the cell of an "out" item that is on screen (working cannot be a key result)')
    always = [c for c in key if isinstance(c, str) and key_rows.get(c) is False]
    if len(always) > KEY_MAX:
        rep.err(None, f'key: {len(always)} results are always shown, more than {KEY_MAX}; keep the ones the engineer acts on')

    coverage(rep, wb, sheet, shown, stem, refidx)
    return rep


# ---------------------------------------------------------------- coverage
def parse_waivers(rep, sid, sheet):
    cells, ranges = {}, []
    p = os.path.join(WAIVERS, sid + '.txt')
    if not os.path.exists(p):
        return cells
    with open(p, encoding='utf-8') as fh:
        for n, line in enumerate(fh, 1):
            line = line.strip()
            if not line or line.startswith('#'):
                continue
            parts = line.split(None, 1)
            if len(parts) < 2 or not parts[1].strip():
                rep.err(f'waivers:{n}', 'waiver needs a reason: "ADDR reason"')
                continue
            rg = split_range(parts[0])
            if not rg:
                rep.err(f'waivers:{n}', f'bad waiver address "{parts[0]}"')
                continue
            c1, r1, c2, r2 = rg
            if (c2 - c1 + 1) * (r2 - r1 + 1) > 20000:
                rep.err(f'waivers:{n}', 'waiver range too large')
                continue
            for r in range(r1, r2 + 1):
                for c in range(c1, c2 + 1):
                    cells.setdefault(addr_of(c, r), [parts[1].strip(), 0])
    return cells


def label_left(sheet, addr):
    """Nearest non-blank cell to the left (<= 6 cols) if it is a text constant, else None."""
    c, r = split_addr(addr)
    for k in range(1, 7):
        if c - k < 1:
            return None
        a = addr_of(c - k, r)
        kd = sheet.kind(a)
        if kd == 'blank':
            continue
        v = sheet.v.get(a)
        return v if kd == 'const' and isinstance(v, str) and v.strip() else None
    return None


def coverage(rep, wb, sheet, shown, sid, refidx):
    waivers = parse_waivers(rep, sid, sheet)
    meta = sheet.meta()
    if not meta:
        rep.warn(None, 'no style cache (openpyxl/xlsx missing): hidden rows/columns not skipped in coverage')
    shown_here = {a for (s, a) in shown if s == sheet.name}
    green = INPUT_FILLS
    val_cells = set()
    if meta:
        for cells, typ, f1 in validation_cells(meta):
            if typ == 'list':
                val_cells |= cells

    helper = lambda a: is_helper(sheet, a)

    def waive(a):
        if a in waivers:
            waivers[a][1] += 1
            return True
        return False

    unl_in, unl_res = [], []
    term_total = term_shown = 0
    # (a) unlisted inputs
    for a, v in sheet.v.items():
        if a in shown_here or isinstance(v, dict) or isinstance(v, bool):
            continue
        if not refidx.referenced(sheet.name, a, direct=True):
            continue
        if helper(a):
            continue
        if isinstance(v, str):
            st = sheet.style(a)
            inputish = a in val_cells or (st and st[0] in green)
            if not inputish:
                continue                    # a label, not an input
        if waive(a):
            rep.waived += 1
            continue
        unl_in.append(a)
    # (b) unlisted terminal results
    for a, f in sheet.f.items():
        if helper(a):
            continue
        if refidx.referenced(sheet.name, a):
            continue
        if label_left(sheet, a) is None:
            continue
        term_total += 1
        if a in shown_here:
            term_shown += 1
        elif waive(a):
            term_shown += 1
            rep.waived += 1
        else:
            unl_res.append(a)
    rep.cov_total, rep.cov_shown = term_total, term_shown
    key = lambda a: (split_addr(a)[1], split_addr(a)[0])
    for a in sorted(unl_in, key=key):
        rep.warn(a, f'unlisted input: constant {sheet.v[a]!r} is used by formulas but not shown (label "{label_left(sheet, a) or ""}")', 'unlisted input')
    for a in sorted(unl_res, key=key):
        rep.warn(a, f'unlisted result: "{label_left(sheet, a)}" = {fmt_plain(sheet.value(a)) if not isinstance(sheet.value(a), dict) else "error"} is not shown', 'unlisted result')
    # waivers that waive nothing
    for a, (reason, used) in sorted(waivers.items(), key=lambda kv: key(kv[0])):
        pass
    unused = [a for a, (r, u) in waivers.items() if not u]
    if unused and len(unused) == len(waivers):
        rep.warn('waivers', f'waiver file silences nothing ({len(unused)} addresses are not unlisted inputs/results)')


# ---------------------------------------------------------------- main
def write_index(wb, paths):
    items = []
    for p in paths:
        d = load_json_strict(p)
        gi = GROUPS.index(d['group']) if d['group'] in GROUPS else 99
        items.append((gi, d['title'].lower(), d['id']))
    ids = [i for _, _, i in sorted(items)]
    with open(os.path.join(SPECDIR, 'index.json'), 'w', encoding='utf-8') as fh:
        json.dump(ids, fh, indent=2)
        fh.write('\n')
    return ids


def main(argv):
    args = [a for a in argv if not a.startswith('--')]
    flags = {a for a in argv if a.startswith('--')}
    unknown = flags - {'--strict', '--all', '--write-index'}
    if unknown:
        print(f'unknown flag {sorted(unknown)}', file=sys.stderr)
        return 2
    if '--write-index' in flags and args:
        print('--write-index works on the whole specs/ folder; give no spec paths', file=sys.stderr)
        return 2
    paths = args or sorted(p for p in glob.glob(os.path.join(SPECDIR, '*.json')) if os.path.basename(p) != 'index.json')
    wb = Workbook()
    refidx = wb.refs()
    reps = []
    for p in paths:
        rep = validate_spec(p, wb, '--strict' in flags, refidx)
        rep.emit('--all' in flags)
        reps.append(rep)
    errs = sum(r.errors for r in reps)
    # duplicate ids / sheets across specs
    if len(paths) > 1 or '--write-index' in flags:
        sheets = {}
        for p in paths:
            try:
                d = load_json_strict(p)
                sheets.setdefault(d.get('sheet'), []).append(os.path.basename(p))
            except (ValueError, OSError):
                pass
        for s, fl in sheets.items():
            if len(fl) > 1:
                print(f'ERROR - - sheet "{s}" has several specs: {fl}')
                errs += 1
    if '--write-index' in flags:
        if errs == 0:
            ids = write_index(wb, paths)
            print(f'wrote specs/index.json ({len(ids)} specs)')
        else:
            print('index.json not written: fix the errors first')
    return 1 if errs else 0


if __name__ == '__main__':
    sys.exit(main(sys.argv[1:]))
