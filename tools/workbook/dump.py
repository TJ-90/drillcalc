"""Print one sheet the way a person reads it: row by row, each cell tagged as label, input or formula.

  python tools/workbook/dump.py "Kick Tolerance"            whole sheet
  python tools/workbook/dump.py "HYDRAULICS" 1 80           rows 1-80
  python tools/workbook/dump.py --list

Tags:  "text"  label or text constant      #12.5  numeric constant (g = green input fill, y/other = fill colour)
       =formula => value Excel saved       Also lists merged ranges, drop-down validations, charts and hidden rows/columns.
"""
import os, sys, warnings
warnings.filterwarnings('ignore')
import openpyxl

HERE = os.path.dirname(os.path.abspath(__file__))
XLSX = os.path.join(HERE, '..', '..', 'ALL_IN_1_KILL_SHEET.xlsx')
GREEN = {'FF8DDC7E', 'FF92D050'}


def fill(c):
    f = c.fill
    if not (f and f.fill_type and f.fgColor is not None):
        return ''
    rgb = f.fgColor.rgb if isinstance(f.fgColor.rgb, str) else f'theme{f.fgColor.theme}'
    if rgb in ('00000000', 'FFFFFFFF'):
        return ''
    return 'g' if rgb in GREEN else rgb[-6:]


def main():
    wbf = openpyxl.load_workbook(XLSX)
    if sys.argv[1] == '--list':
        for ws in wbf.worksheets:
            print(f'{ws.title!r:36} {ws.dimensions:12} {ws.sheet_state}')
        return
    name = sys.argv[1]
    lo = int(sys.argv[2]) if len(sys.argv) > 2 else 1
    hi = int(sys.argv[3]) if len(sys.argv) > 3 else 10 ** 9
    wbv = openpyxl.load_workbook(XLSX, data_only=True)
    ws, vs = wbf[name], wbv[name]
    print(f'# {name}  {ws.dimensions}  {ws.sheet_state}')
    hidden_cols = [k for k, d in ws.column_dimensions.items() if d.hidden]
    hidden_rows = [k for k, d in ws.row_dimensions.items() if d.hidden]
    if hidden_cols: print('hidden columns:', hidden_cols)
    if hidden_rows: print('hidden rows:', hidden_rows[:40], '...' if len(hidden_rows) > 40 else '')
    for dv in ws.data_validations.dataValidation:
        print(f'validation {dv.sqref}: {dv.type} {dv.formula1}')
    for ch in ws._charts:
        series = [(getattr(s.xVal, 'numRef', None) and s.xVal.numRef.f, getattr(s.yVal, 'numRef', None) and s.yVal.numRef.f) if hasattr(s, 'xVal') else (getattr(s.cat, 'numRef', None) and s.cat.numRef.f, s.val.numRef.f) for s in ch.series]
        print(f'chart {type(ch).__name__}: {series}')
    if ws.merged_cells.ranges: print('merged:', ' '.join(sorted(str(r) for r in ws.merged_cells.ranges))[:1500])
    for row in ws.iter_rows(min_row=lo, max_row=min(hi, ws.max_row)):
        out = []
        for c in row:
            v = c.value
            if v is None:
                continue
            tag = fill(c)
            if hasattr(v, 'text'):
                out.append(f'{c.coordinate} ={{{v.text.lstrip("=")[:150]}}} => {vs[c.coordinate].value!r}')
            elif c.data_type == 'f':
                fmt = '' if c.number_format == 'General' else f' [{c.number_format}]'
                out.append(f'{c.coordinate} {v[:150]} => {vs[c.coordinate].value!r}{fmt}')
            elif isinstance(v, str):
                out.append(f'{c.coordinate}{("/" + tag) if tag else ""} "{v[:110]}"')
            else:
                out.append(f'{c.coordinate}{("/" + tag) if tag else ""} #{v}')
        if out:
            print(' | '.join(out))


main()
