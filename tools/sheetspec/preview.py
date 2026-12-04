#!/usr/bin/env python
"""Plain-text rendering of a spec screen using the values Excel saved.

  preview.py spec.json

  [in ] typed by the user   [out] calculated   [lnk] repeats a cell of another sheet
Tables show the first 12 rows. Run validate.py first; preview tolerates bad cells but prints `?`.
"""
import datetime, json, os, sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from common import *  # noqa

WIDTH = 46
TABLE_ROWS = 12


def num(v, dp):
    s = f'{v:,.{dp}f}'
    return s


def plain(v):
    if isinstance(v, bool):
        return 'TRUE' if v else 'FALSE'
    if isinstance(v, float):
        s = f'{v:.6f}'.rstrip('0').rstrip('.')
        return s or '0'
    return str(v)


def show(v, dp=None, kind='number', typed=False):
    if v is None or v == '':
        return '-'
    if isinstance(v, dict):
        return v.get('e', '#ERR')
    if isinstance(v, bool):
        return plain(v)
    if isinstance(v, (int, float)):
        if kind == 'datetime':
            d = datetime.datetime(1899, 12, 30) + datetime.timedelta(days=v)
            return d.strftime('%Y-%m-%d %H:%M')
        return plain(v) if typed else num(v, 2 if dp is None else dp)
    return str(v)


def resolve(wb, sheet, addr):
    if isinstance(addr, str) and '!' in addr:
        nm, a = addr.rsplit('!', 1)
        return wb.get(nm), a
    return sheet, addr


def line(tag, label, value, unit, hint=None):
    left = f'  [{tag}] {label} '
    right = f' {value}' + (f' {unit}' if unit else '')
    pad = max(2, WIDTH - len(left) - len(right) + 2)
    out = left + '.' * pad + right
    if hint:
        out += f'\n        ({hint})'
    return out


def extras(it):
    """What a preview cannot draw: a row that is folded as working, an input the well also holds, and what colours a result."""
    out = '   (working)' if it.get('detail') else ''
    if it.get('well'):
        out += f'   [well value: INPUT DATA!{it["well"]}]'
    tone = it.get('tone')
    if tone:
        lists = ' · '.join(f'{k} {"/".join(tone[k])}' for k in ('good', 'warn', 'bad') if tone.get(k))
        out += f'   [colour{" by " + tone["cell"] if tone.get("cell") else ""}: {lists}]'
    return out


def cell_text(sheet, a, col):
    if sheet is None or not split_addr(a or ''):
        return '?'
    v = sheet.value(a)
    if v is None:
        return ''
    if sheet.kind(a) == 'formula':
        return show(v, col.get('dp', 2), col.get('kind', 'number'))
    return show(v, None, col.get('kind', 'number'), typed=True)


def render_table(wb, sheet, it, out):
    cols = [c for c in it.get('columns', []) if isinstance(c, dict)]
    fr, lr = it.get('firstRow', 1), it.get('lastRow', 1)
    rows = list(range(fr, lr + 1))
    if it.get('grow'):
        last = fr - 1
        for r in rows:
            if any(sheet.kind(f'{c.get("col")}{r}') != 'blank' for c in cols):
                last = r
        rows = list(range(fr, min(lr, last + 1) + 1))
    heads = [c.get('head', '?') + (f' ({c["unit"]})' if c.get('unit') else '') for c in cols]
    data = [[cell_text(sheet, f'{c.get("col")}{r}', c) for c in cols] for r in rows[:TABLE_ROWS]]
    widths = [max([len(h)] + [len(row[i]) for row in data]) for i, h in enumerate(heads)]
    layout = it.get('layout', 'grid')
    if layout == 'cards':
        out.append(f'  [tbl] cards, {len(rows)} rows, title column {it.get("titleColumn")}')
        for r, row in zip(rows, data):
            ti = next((i for i, c in enumerate(cols) if c.get('col') == it.get('titleColumn')), 0)
            out.append(f'    +- {row[ti] if row else ""}')
            for i, c in enumerate(cols):
                if i != ti:
                    out.append(f'    |  {heads[i]}: {row[i] or "-"}')
    else:
        out.append('  [tbl] ' + ' | '.join(h.rjust(w) for h, w in zip(heads, widths)))
        out.append('        ' + '-+-'.join('-' * w for w in widths))
        for row in data:
            out.append('        ' + ' | '.join(v.rjust(w) for v, w in zip(row, widths)))
    if len(rows) > TABLE_ROWS:
        out.append(f'        ... {len(rows) - TABLE_ROWS} more')


def render_chart(wb, sheet, it, out):
    def vals(rng):
        sh, r = resolve(wb, sheet, rng)
        rg = split_range(r) if sh and isinstance(r, str) else None
        if not rg:
            return []
        c1, r1, c2, r2 = rg
        return [sh.value(addr_of(c, rr)) for rr in range(r1, r2 + 1) for c in range(c1, c2 + 1)]
    xs = vals(it.get('x'))
    out.append(f'  [cht] {", ".join(s.get("label", "?") for s in it.get("series", []))} vs {it.get("xLabel") or it.get("x")}'
               f'  ({len(xs)} points)')
    for s in it.get('series', []):
        ys = [v for v in vals(s.get('range')) if isinstance(v, (int, float))]
        if ys:
            out.append(f'        {s.get("label")}: {min(ys):,.2f} .. {max(ys):,.2f}')


def main(argv):
    if len(argv) != 1:
        print(__doc__)
        return 2
    spec = load_json_strict(argv[0])
    wb = Workbook()
    sheet = wb.get(spec.get('sheet'))
    if sheet is None:
        print(f'sheet "{spec.get("sheet")}" not found')
        return 1
    out = []
    out.append('=' * WIDTH)
    out.append(f'{spec.get("title")}   [{spec.get("group")} / {spec.get("tint", "blue")} / {spec.get("icon", "calculate")}]')
    out.append(spec.get('blurb', ''))
    out.append('=' * WIDTH)
    h = spec.get('hero')
    if h:
        sh, a = resolve(wb, sheet, h.get('cell'))
        v = sh.value(a) if sh else None
        out.append('')
        out.append(f'  {h.get("label")}')
        out.append(f'  >>> {show(v, h.get("dp", 2))} {h.get("unit") or ""} <<<')
    if spec.get('key'):
        # shown under the headline; each is the row with that cell further down
        labels = {it.get('cell'): it.get('label') for sec in spec.get('sections', []) for it in sec.get('items', []) if it.get('type') == 'out'}
        out.append('')
        out.append('KEY RESULTS   [shown first; the same rows as below]')
        for cell in spec['key']:
            out.append(f'  {labels.get(cell, "?? " + str(cell))}')
    for sec in spec.get('sections', []):
        out.append('')
        marks = []
        if sec.get('when'):
            marks.append(f'only while {sec["when"].get("cell")} reads {" / ".join(sec["when"].get("is", []))}')
        if sec.get('detail'):
            marks.append('working: folded to this title')
        if sec.get('title') or marks:
            out.append((sec.get('title') or '(no title)').upper() + (f'   [{"; ".join(marks)}]' if marks else ''))
        for it in sec.get('items', []):
            t = it.get('type')
            if t == 'plug':
                out.append(f'  drawing: plug, shoe {it.get("shoe")}, base {it.get("bottom")}, top {it.get("top")}, top with pipe in {it.get("topPipeIn")}')
            if t == 'figure':
                out.append(f'  figure: the sheet\'s own drawing "{it.get("name")}"')
            if t == 'bore':
                def at(cell):
                    sh, a = resolve(wb, sheet, cell)
                    return f'{cell} = {show(sh.value(a) if sh else None, 0)}'
                out.append(f'  drawing: hole to {at(it.get("bottom"))} {it.get("unit", "ft")}' + (', drawn from the shoe down' if it.get('fromShoe') else ''))
                if it.get('shoe'):
                    out.append(f'    {it["shoe"].get("label")}: {at(it["shoe"].get("depth"))}')
                if it.get('string'):
                    s = it['string']
                    out.append(f'    {s.get("label")}: {"from " + at(s["top"]) if s.get("top") else "from surface"} to {at(s.get("bottom"))}')
                for f in it.get('fluids', []):
                    span = f'top {at(f["top"])}' if f.get('top') else f'height {at(f.get("length"))}'
                    out.append(f'    {f.get("label")} ({f.get("kind")}, {f.get("where", "annulus")}): {span}, base {at(f.get("bottom"))}')
                for m in it.get('marks', []):
                    out.append(f'    mark {m.get("label")}: {at(m.get("depth"))}')
            if t in ('in', 'out', 'link'):
                sh, a = resolve(wb, sheet, it.get('cell'))
                if sh is None or not split_addr(a or ''):
                    out.append(line('??', it.get('label', '?'), '?', it.get('unit')))
                    continue
                v = sh.value(a)
                if t == 'in':
                    kind = it.get('kind', 'number')
                    s = show(v, None, kind, typed=True)
                    if kind == 'choice':
                        s += f'  (one of: {", ".join(it.get("choices", []))})'
                    out.append(line('in ', it.get('label'), s, it.get('unit'), it.get('hint')) + extras(it))
                else:
                    s = show(v, it.get('dp', 2))
                    if t == 'out' and it.get('strong'):
                        s = f'*{s}*'
                    out.append(line('out' if t == 'out' else 'lnk', it.get('label'), s, it.get('unit'), it.get('hint')) + extras(it))
            elif t == 'table':
                render_table(wb, sheet, it, out)
            elif t == 'note':
                out.append(f'  note: {it.get("text")}')
            elif t == 'chart':
                render_chart(wb, sheet, it, out)
        if sec.get('footer'):
            out.append(f'  ({sec["footer"]})')
    if spec.get('notes'):
        out.append('')
        out.append('NOTES (info button)')
        for n in spec['notes']:
            out.append(f'  - {n}')
    print('\n'.join(out))
    return 0


if __name__ == '__main__':
    sys.exit(main(sys.argv[1:]))
