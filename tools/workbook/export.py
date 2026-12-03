"""Export ALL_IN_1_KILL_SHEET.xlsx into the form the app's formula engine runs.

  core/src/main/resources/com/drillcalc/core/workbook/index.json     sheet list
  core/src/main/resources/com/drillcalc/core/workbook/<slug>.json    {"name", "v": constants, "f": formulas, "a": array refs}
  core/src/test/resources/com/drillcalc/core/workbook-expected/<slug>.json   the value Excel saved for every formula cell

Usage: python tools/workbook/export.py            (deterministic; rerun after the workbook changes)
"""
import datetime, json, os, re, warnings
warnings.filterwarnings('ignore')
import openpyxl
import openpyxl.worksheet._reader


class Serial(float):
    """A date/time cell's number exactly as stored. openpyxl would turn it into a datetime rounded to the
    millisecond, and converting that back gives a different double (A58 on Loss monitoring: stored
    46227.131944444453, round trip 46227.131944444445), enough to move dependent formulas past 1e-9."""


openpyxl.worksheet._reader.from_excel = lambda value, *args, **kwargs: Serial(value)

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.join(HERE, '..', '..')
XLSX = os.path.join(ROOT, 'ALL_IN_1_KILL_SHEET.xlsx')
MAIN = os.path.join(ROOT, 'core', 'src', 'main', 'resources', 'com', 'drillcalc', 'core', 'workbook')
TEST = os.path.join(ROOT, 'core', 'src', 'test', 'resources', 'com', 'drillcalc', 'core', 'workbook-expected')
EPOCH = datetime.datetime(1899, 12, 30)


def slug(name):
    return re.sub(r'[^a-z0-9]+', '-', name.lower()).strip('-')


def const(v):
    """A constant cell value as JSON: number, string or bool. Dates become Excel serial numbers."""
    if isinstance(v, bool) or isinstance(v, (int, float, str)):
        return v
    if isinstance(v, datetime.datetime):
        return (v - EPOCH).total_seconds() / 86400
    if isinstance(v, datetime.date):
        return (datetime.datetime(v.year, v.month, v.day) - EPOCH).days
    if isinstance(v, datetime.time):
        return (v.hour * 3600 + v.minute * 60 + v.second) / 86400
    if isinstance(v, datetime.timedelta):
        return v.total_seconds() / 86400
    raise TypeError(f'unsupported constant {v!r}')


PREFIX = re.compile(r'_xlfn\.|_xlws\.|_xlpm\.')
THIS_ROW = re.compile(r"(\w+)\[\[#This Row\],\[([^\]]+)\]\]")


def normalise(formula, cell, tables):
    """Rewrite what only Excel's file format needs: _xlfn./_xlpm. prefixes and Table[[#This Row],[col]] references."""
    def this_row(m):
        col = tables[m.group(1)][m.group(2)]
        return f'${col}{cell.row}'
    parts = formula.split('"')                       # even parts are outside string literals
    for i in range(0, len(parts), 2):
        parts[i] = THIS_ROW.sub(this_row, PREFIX.sub('', parts[i]))
        if '[' in parts[i]:
            raise ValueError(f'unsupported structured reference in {cell.coordinate}: {formula}')
    return '"'.join(parts)


def table_columns(wb):
    """Table name -> {column header: sheet column letter}."""
    out = {}
    for ws in wb.worksheets:
        for t in ws.tables.values():
            first = openpyxl.utils.cell.range_boundaries(t.ref)[0]
            out[t.name] = {c.name: openpyxl.utils.get_column_letter(first + i) for i, c in enumerate(t.tableColumns)}
    return out


def cached(cell):
    v = cell.value
    if cell.data_type == 'e':
        return {'e': str(v)}
    if v is None:
        return None
    return const(v)


def dump(path, obj):
    with open(path, 'w', encoding='utf-8') as fh:
        json.dump(obj, fh, ensure_ascii=False, separators=(',', ':'), sort_keys=True)
        fh.write('\n')


def main():
    os.makedirs(MAIN, exist_ok=True); os.makedirs(TEST, exist_ok=True)
    wbf = openpyxl.load_workbook(XLSX)
    wbv = openpyxl.load_workbook(XLSX, data_only=True)
    tables = table_columns(wbf)
    index, total_f = [], 0
    for ws in wbf.worksheets:
        vs = wbv[ws.title]
        v, f, a, exp = {}, {}, {}, {}
        for row in ws.iter_rows():
            for c in row:
                val = c.value
                if val is None:
                    continue
                if hasattr(val, 'text'):                       # array / dynamic-array formula anchor
                    f[c.coordinate] = normalise(val.text.lstrip('='), c, tables)
                    a[c.coordinate] = val.ref
                elif c.data_type == 'f':
                    f[c.coordinate] = normalise(val[1:], c, tables)
                elif c.data_type == 'e':
                    v[c.coordinate] = {'e': str(val)}
                else:
                    v[c.coordinate] = const(val)
                    continue
                exp[c.coordinate] = cached(vs[c.coordinate])
        # cells that only hold a spilled / array result (no formula of their own)
        spill = {}
        for anchor, ref in a.items():
            lo, _, hi = ref.partition(':')
            for r in ws[f'{lo}:{hi or lo}']:
                for c in r:
                    if c.coordinate != anchor and c.coordinate not in f:
                        spill[c.coordinate] = cached(vs[c.coordinate])
                        v.pop(c.coordinate, None)
        s = slug(ws.title)
        index.append({'name': ws.title, 'slug': s, 'visible': ws.sheet_state == 'visible'})
        dump(os.path.join(MAIN, s + '.json'), {'name': ws.title, 'v': v, 'f': f, 'a': a})
        dump(os.path.join(TEST, s + '.json'), {'name': ws.title, 'formula': exp, 'spill': spill})
        total_f += len(f)
    names = {}
    for n, d in wbf.defined_names.items():
        if d.attr_text and '#REF' not in d.attr_text and not n.startswith('_xl'):
            names[n] = d.attr_text
    dump(os.path.join(MAIN, 'index.json'), {'sheets': index, 'names': names})
    size = sum(os.path.getsize(os.path.join(MAIN, x)) for x in os.listdir(MAIN))
    print(f'{len(index)} sheets, {total_f} formula cells, {size/1024:.0f} KB of resources')


if __name__ == '__main__':
    main()
