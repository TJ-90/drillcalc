"""Size every sheet of the workbook: formula cells, input (green) cells, functions used, cross-sheet
references, validations, charts, array formulas.  Usage: python tools/workbook/inventory.py [--functions]"""
import re, sys, os, warnings, collections
warnings.filterwarnings('ignore')
import openpyxl

HERE = os.path.dirname(os.path.abspath(__file__))
XLSX = os.path.join(HERE, '..', '..', 'ALL_IN_1_KILL_SHEET.xlsx')
GREEN = {'FF8DDC7E', 'FF92D050'}
FUNC = re.compile(r"([A-Z][A-Z0-9\.]*)\(")
XREF = re.compile(r"(?:'([^']+)'|([A-Za-z0-9_]+))!")

def main():
    wb = openpyxl.load_workbook(XLSX)
    funcs = collections.Counter(); per_sheet_funcs = {}
    print(f"{'sheet':32} {'state':7} {'cells':>6} {'formula':>7} {'green':>5} {'valid':>5} {'chart':>5} {'array':>5}  refs-to")
    tot = collections.Counter()
    for ws in wb.worksheets:
        n = f = g = arr = 0; refs = collections.Counter(); sf = collections.Counter()
        for row in ws.iter_rows():
            for c in row:
                v = c.value
                if v is None: continue
                n += 1
                if hasattr(v, 'text'): arr += 1; v = v.text
                if isinstance(v, str) and v.startswith('='):
                    f += 1
                    body = re.sub(r'"[^"]*"', '""', v)
                    for m in FUNC.findall(body): funcs[m] += 1; sf[m] += 1
                    for a, b in XREF.findall(body): refs[a or b] += 1
                elif c.fill and c.fill.fill_type and str(c.fill.fgColor.rgb) in GREEN: g += 1
        per_sheet_funcs[ws.title] = sf
        dv = sum(1 for _ in ws.data_validations.dataValidation)
        tot.update(cells=n, formula=f, green=g)
        print(f"{ws.title:32} {ws.sheet_state:7} {n:6} {f:7} {g:5} {dv:5} {len(ws._charts):5} {arr:5}  " + ', '.join(f"{k}:{v}" for k, v in refs.most_common(5)))
    print('TOTAL', dict(tot))
    print('defined names:', list(wb.defined_names.keys()) if hasattr(wb.defined_names, 'keys') else wb.defined_names)
    print('\nFUNCTIONS', len(funcs)); print(', '.join(f"{k}:{v}" for k, v in funcs.most_common()))
    if '--functions' in sys.argv:
        for s, sf in per_sheet_funcs.items(): print(f"{s}: " + ', '.join(sorted(sf)))

main()
