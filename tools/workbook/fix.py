#!/usr/bin/env python3
"""Build the workbook the app runs from the workbook as received plus the fixes declared in fixes.py.

    .venv/bin/python tools/workbook/fix.py

Reads  tools/workbook/original/ALL_IN_1_KILL_SHEET.xlsx   (never edited)
Writes ALL_IN_1_KILL_SHEET.xlsx, then runs export.py on it.

Only the cells a fix names are rewritten in the sheet XML; charts, drawings, styles and every other cell stay byte
for byte. LibreOffice (see scenarios.py) recalculates the original and the fixed file; each formula cell whose
value moved gets the new value stored as its saved value. The run fails when a value moves on a sheet no fix
declared, or when a fix's hand-calculated expectation is not met.

The saved values of moved cells therefore come from LibreOffice until the workbook is next saved from Excel
(Excel recalculates it on opening). Re-run export.py after such a save.
"""
import json, os, re, shutil, sys, zipfile
from xml.sax.saxutils import escape, unescape

import openpyxl
from openpyxl.formula.translate import Translator
from openpyxl.utils import column_index_from_string

import export, scenarios
from fixes import FIXES

ORIGINAL = os.path.join(export.HERE, 'original', 'ALL_IN_1_KILL_SHEET.xlsx')
CELL = r'<c r="%s"(?: [^>]*?)?(?:/>|>.*?</c>)'
F_TAG = re.compile(r'<f(?: [^>]*)?(?:/>|>.*?</f>)', re.S)


def sheet_parts(parts):
    """Sheet name -> path of its XML inside the workbook."""
    rels = parts['xl/_rels/workbook.xml.rels'].decode()
    target = {}
    for rel in re.findall(r'<Relationship [^>]*>', rels):
        target[re.search(r'Id="([^"]+)"', rel).group(1)] = re.search(r'Target="([^"]+)"', rel).group(1)
    book = parts['xl/workbook.xml'].decode()
    return {unescape(m.group(1), {'&quot;': '"'}): 'xl/' + target[m.group(2)]
            for m in re.finditer(r'<sheet name="([^"]+)"[^>]*? r:id="([^"]+)"', book)}


def split(addr):
    col, row = re.fullmatch(r'([A-Z]+)(\d+)', addr).groups()
    return column_index_from_string(col), int(row)


def attrs_of(cell_xml):
    """The attributes of a <c> element as a dict, in order."""
    head = re.match(r'<c((?: [^>]*?)?)/?>', cell_xml).group(1)
    return dict(re.findall(r' ([\w:]+)="([^"]*)"', head))


def element(attrs, body):
    head = '<c' + ''.join(f' {k}="{v}"' for k, v in attrs.items())
    return head + ('>' + body + '</c>' if body else '/>')


def content(value):
    """(type attribute, body) for a constant, or for a formula that has no saved value yet."""
    if value is None:
        return None, ''
    if isinstance(value, bool):
        return 'b', f'<v>{int(value)}</v>'
    if isinstance(value, (int, float)):
        return None, f'<v>{value!r}</v>'
    if value.startswith('='):
        return None, f'<f>{escape(value[1:])}</f>'
    return 'inlineStr', f'<is><t xml:space="preserve">{escape(value)}</t></is>'


def saved(value):
    """(type attribute, <v> element) for a formula's saved value as LibreOffice gave it."""
    if value is None:
        return 'str', '<v></v>'
    if isinstance(value, dict):
        return 'e', f'<v>{escape(value["e"])}</v>'
    if isinstance(value, bool):
        return 'b', f'<v>{int(value)}</v>'
    if isinstance(value, str):
        return 'str', f'<v>{escape(value)}</v>'
    return None, f'<v>{float(value)!r}</v>'


def unshare(xml, addr):
    """If addr belongs to a shared formula, write that formula out in full in every cell of its group."""
    m = re.search(CELL % addr, xml, re.S)
    f = m and F_TAG.search(m.group(0))
    if not f or 't="shared"' not in f.group(0):
        return xml
    si = re.search(r'si="(\d+)"', f.group(0)).group(1)
    master = re.search(r'<c r="([A-Z]+\d+)"[^>]*>\s*<f t="shared"[^>]*?si="%s"[^>]*>(.*?)</f>' % si, xml, re.S)
    if not master or ' ref="' not in xml[master.start():master.end()]:
        sys.exit(f'{addr}: shared formula {si} has no master cell')
    origin, text = master.group(1), '=' + unescape(master.group(2))

    def rewrite(cell):
        tag = F_TAG.search(cell.group(0))
        if not tag or f'si="{si}"' not in tag.group(0) or 't="shared"' not in tag.group(0):
            return cell.group(0)
        here = re.match(r'<c r="([A-Z]+\d+)"', cell.group(0)).group(1)
        full = Translator(text, origin=origin).translate_formula(here)
        return cell.group(0).replace(tag.group(0), f'<f>{escape(full[1:])}</f>')

    return re.sub(r'<c r="[A-Z]+\d+"(?: [^>]*?)?(?:/>|>.*?</c>)', rewrite, xml, flags=re.S)


def set_cell(xml, addr, value, style_from=None):
    """Put a constant or a formula in one cell, keeping its style. A missing cell is created in place."""
    xml = unshare(xml, addr)
    kind, body = content(value)
    m = re.search(CELL % addr, xml, re.S)
    if m:
        if 't="array"' in m.group(0):
            sys.exit(f'{addr}: array formulas are not handled by fix.py')
        attrs = attrs_of(m.group(0))
        attrs.pop('t', None)
        if kind:
            attrs['t'] = kind
        return xml[:m.start()] + element(attrs, body) + xml[m.end():]
    attrs = {'r': addr}
    if style_from:
        src = re.search(CELL % style_from, xml, re.S)
        if not src:
            sys.exit(f'{addr}: style source {style_from} does not exist')
        if 's' in attrs_of(src.group(0)):
            attrs['s'] = attrs_of(src.group(0))['s']
    if kind:
        attrs['t'] = kind
    new, (col, row) = element(attrs, body), split(addr)
    r = re.search(r'<row r="%d"(?: [^>]*?)?(?:/>|>(.*?)</row>)' % row, xml, re.S)
    if not r:
        later = next((x for x in re.finditer(r'<row r="(\d+)"', xml) if int(x.group(1)) > row), None)
        at = later.start() if later else xml.index('</sheetData>')
        return xml[:at] + f'<row r="{row}">{new}</row>' + xml[at:]
    if r.group(0).endswith('/>'):
        return xml[:r.start()] + r.group(0)[:-2] + '>' + new + '</row>' + xml[r.end():]
    after = next((c for c in re.finditer(r'<c r="([A-Z]+)\d+"', r.group(1)) if column_index_from_string(c.group(1)) > col), None)
    at = r.start(1) + after.start() if after else r.end(1)
    return xml[:at] + new + xml[at:]


def set_saved(xml, addr, value):
    """Store a formula cell's saved value."""
    m = re.search(CELL % addr, xml, re.S)
    f = F_TAG.search(m.group(0))
    kind, v = saved(value)
    attrs = attrs_of(m.group(0))
    attrs.pop('t', None)
    if kind:
        attrs['t'] = kind
    return xml[:m.start()] + element(attrs, f.group(0) + v) + xml[m.end():]


def formula_cells(path):
    wb = openpyxl.load_workbook(path)
    return {ws.title: [c.coordinate for row in ws.iter_rows() for c in row
                       if c.data_type == 'f' or hasattr(c.value, 'text')] for ws in wb.worksheets}


def write(path, parts, infos):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with zipfile.ZipFile(path, 'w') as z:
        for name, data in parts.items():
            z.writestr(infos[name], data, compress_type=zipfile.ZIP_DEFLATED)


def main():
    with zipfile.ZipFile(ORIGINAL) as z:
        infos = {i.filename: i for i in z.infolist()}
        parts = {name: z.read(name) for name in infos}
    where = sheet_parts(parts)

    for fix in FIXES:
        xml = parts[where[fix['sheet']]].decode()
        for addr, value in fix['cells'].items():
            xml = set_cell(xml, addr, value, fix.get('style', {}).get(addr))
        parts[where[fix['sheet']]] = xml.encode()

    # Excel rebuilds its calculation chain, and recalculates everything, when it next opens the file.
    if 'xl/calcChain.xml' in parts:
        del parts['xl/calcChain.xml']
        parts['[Content_Types].xml'] = re.sub(rb'<Override PartName="/xl/calcChain.xml"[^>]*/>', b'', parts['[Content_Types].xml'])
        parts['xl/_rels/workbook.xml.rels'] = re.sub(rb'<Relationship [^>]*calcChain[^>]*/>', b'', parts['xl/_rels/workbook.xml.rels'])
    book = parts['xl/workbook.xml'].decode()
    if 'fullCalcOnLoad' not in book:
        parts['xl/workbook.xml'] = re.sub(r'<calcPr ', '<calcPr fullCalcOnLoad="1" ', book, count=1).encode()

    stage = os.path.join(scenarios.WORK, 'in')
    before, after = os.path.join(stage, 'fix-original.xlsx'), os.path.join(stage, 'fix-fixed.xlsx')
    os.makedirs(stage, exist_ok=True)
    write(after, parts, infos)
    todo = [after]
    done = os.path.join(scenarios.WORK, 'out', 'fix-original.xlsx')
    if not os.path.exists(done) or os.path.getmtime(done) < os.path.getmtime(ORIGINAL):
        shutil.copy(ORIGINAL, before)                # the original's values never change: recalculated once
        todo.append(before)
    out = scenarios.recalculate(todo, jobs=2)

    old_cells, new_cells = formula_cells(ORIGINAL), formula_cells(after)
    excel = scenarios.values(ORIGINAL, old_cells)
    lo_old = scenarios.values(os.path.join(out, 'fix-original.xlsx'), old_cells)
    lo_new = scenarios.values(os.path.join(out, 'fix-fixed.xlsx'), new_cells)

    declared = {s for fix in FIXES for s in [fix['sheet'], *fix.get('also', [])]}
    with open(os.path.join(export.TEST, 'parity-exceptions.json'), encoding='utf-8') as fh:
        volatile = set(json.load(fh))                # =NOW() cells: a different value on every recalculation
    # Rewriting a formula drops its saved value, so these get one back even when the value did not move.
    rewritten = {(fix['sheet'], a) for fix in FIXES for a, v in fix['cells'].items() if isinstance(v, str) and v.startswith('=')}
    moved, stray, unsure = {}, [], []
    for sheet, addrs in new_cells.items():
        xml = parts[where[sheet]].decode()
        for a in addrs:
            new = lo_new[sheet][a]
            known = a in lo_old.get(sheet, {})
            if known and scenarios.same(lo_old[sheet][a], new):
                if (sheet, a) in rewritten:
                    xml = set_saved(xml, a, new)
                continue
            if f'{sheet}!{a}' in volatile:
                continue
            if known and (sheet, a) not in rewritten and not scenarios.same(excel[sheet][a], lo_old[sheet][a]):
                unsure.append(f'{sheet}!{a}')        # LibreOffice never reproduced Excel here, and now it moved
                continue
            moved.setdefault(sheet, {})[a] = (excel[sheet].get(a) if known else None, new)
            xml = set_saved(xml, a, new)
            if sheet not in declared:
                stray.append(f'{sheet}!{a}')
        parts[where[sheet]] = xml.encode()

    for sheet, cells in moved.items():
        print(f'{sheet}: {len(cells)} cells moved')
        for a, (old, new) in list(cells.items())[:int(os.environ.get('SHOW', 12))]:
            print(f'    {a:8} {old!r:>28} -> {new!r}')
    failed = [f'value moved on a sheet no fix declares: {", ".join(stray[:20])}'] if stray else []
    if unsure:
        failed.append('a fix moves cells whose value LibreOffice cannot be trusted for (it differs from Excel on '
                      f'them in the original): {", ".join(unsure[:20])}')
    for fix in FIXES:
        for ref, want in fix.get('expect', {}).items():
            sheet, addr = ref.rsplit('!', 1) if '!' in ref else (fix['sheet'], ref)
            got = lo_new[sheet].get(addr)
            if not scenarios.same(want, got):
                failed.append(f'{fix["id"]}: {sheet}!{addr} is {got!r}, the hand calculation says {want!r}')
    for sheet, a in sorted(rewritten):
        cell = re.search(CELL % a, parts[where[sheet]].decode(), re.S).group(0)
        if '<v>' not in cell:
            failed.append(f'{sheet}!{a} was rewritten and has no saved value')
    if failed:
        sys.exit('NOT WRITTEN\n  ' + '\n  '.join(failed))

    final = os.path.join(stage, 'fix-final.xlsx')
    write(final, parts, infos)
    wanted = {}
    for fix in FIXES:
        for ref, want in fix.get('expect', {}).items():
            sheet, addr = ref.rsplit('!', 1) if '!' in ref else (fix['sheet'], ref)
            wanted.setdefault(sheet, {})[addr] = (fix['id'], want)
    stored = scenarios.values(final, {s: list(c) for s, c in wanted.items()})
    stale = [f'{name}: {s}!{a} is stored as {stored[s][a]!r}, expected {want!r}'
             for s, c in wanted.items() for a, (name, want) in c.items() if not scenarios.same(want, stored[s][a])]
    if stale:
        sys.exit('NOT WRITTEN: a saved value in the finished file misses its expectation\n  ' + '\n  '.join(stale))
    shutil.copy(final, export.XLSX)
    export.main()
    print(f'{len(FIXES)} fixes applied, {sum(map(len, moved.values()))} saved values updated, expectations met')


if __name__ == '__main__':
    main()
