"""A second oracle for the formula engine: the workbook recalculated by LibreOffice with changed inputs.

The parity test holds the engine to the values Excel saved, but those come from one set of inputs, so branches
those inputs never take (deviated-well break-points, nested liners, multi-component pills) go unchecked. This
writes realistic changed inputs into the workbook, has LibreOffice recalculate it, and records the results.

  BASE      the unmodified workbook through the same openpyxl save + LibreOffice recalculation. A formula cell is
            LO-trusted only when LibreOffice's base value equals the value Excel saved, compared as
            WorkbookParityTest compares. Untrusted cells are never used as an oracle.
  SCENARIOS each writes core/src/test/resources/com/drillcalc/core/workbook-scenarios/<name>.json:
            {"inputs": {"Sheet!A1": value or null}, "expected": {"Sheet": {"A1": value}}}
            for LO-trusted cells (null = the formula returned ""; {"e": "#N/A"} = an error).

  python tools/workbook/scenarios.py              recalculate the base and every scenario, write the test resources
  python tools/workbook/scenarios.py edge spread  recalculate only these (the rest reuse build/workbook-scenarios/out)
  python tools/workbook/scenarios.py --reuse      recalculate nothing; rewrite the resources from the saved results

LibreOffice runs locally when `soffice` is on PATH, otherwise over ssh on $LO_HOST (user@host, from the environment
or from tools/ci/local.env, which git ignores) in /tmp/drillcalc-lo, with profiles of its own there so the host's LibreOffice settings stay untouched. The
profiles force a full recalculation on load (OOXMLRecalcMode = always). A full run takes about 20 minutes.
"""
import json, os, shutil, subprocess, sys, warnings
warnings.filterwarnings('ignore')
import openpyxl
import export                                   # same Serial patch, slugs and value conversion as the parity export

ROOT = os.path.normpath(os.path.join(export.HERE, '..', '..'))
WORK = os.path.join(ROOT, 'build', 'workbook-scenarios')
OUT = os.path.join(ROOT, 'core', 'src', 'test', 'resources', 'com', 'drillcalc', 'core', 'workbook-scenarios')


def lo_host():
    """Where LibreOffice runs when it is not installed here. Not kept in the repository, which is public."""
    host = os.environ.get('LO_HOST')
    local = os.path.join(ROOT, 'tools', 'ci', 'local.env')
    if not host and os.path.isfile(local):
        for line in open(local):
            key, _, value = line.strip().removeprefix('export ').partition('=')
            if key.strip() == 'LO_HOST':
                host = value.strip().strip('"').strip("'")
    return host or sys.exit('soffice is not on PATH: set LO_HOST=user@host, or put it in tools/ci/local.env')


LO_DIR = '/tmp/drillcalc-lo'
PROFILE_XCU = '''<?xml version="1.0" encoding="UTF-8"?>
<oor:items xmlns:oor="http://openoffice.org/2001/registry" xmlns:xs="http://www.w3.org/2001/XMLSchema" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance">
<item oor:path="/org.openoffice.Office.Calc/Formula/Load"><prop oor:name="OOXMLRecalcMode" oor:op="fuse"><value>0</value></prop></item>
<item oor:path="/org.openoffice.Office.Calc/Formula/Load"><prop oor:name="ODFRecalcMode" oor:op="fuse"><value>0</value></prop></item>
</oor:items>
'''


# ---- scenarios: what a user would type, cell by cell (None clears a cell) ----

I, BITS, PILL, HYD = 'INPUT DATA', 'Bits & LCM', 'Pill Spot Calc', 'HYDRAULICS'


def at(sheet, **cells):
    return {f'{sheet}!{a}': v for a, v in cells.items()}


def well(hole, mw, md, tvd, csg_od, csg_id, shoe_md, shoe_tvd, sidpp, sicp, pit_gain, lot_emw, lot_mw, mud='OBM'):
    return at(I, D1=hole, D3=mw, D4=md, D5=tvd, D6=csg_od, D8=csg_id, D9=shoe_md, D10=shoe_tvd, D11=sidpp, D12=sicp,
              D13=pit_gain, D14=lot_emw, D15=lot_mw, D18=mud)


def trajectory(kind, *points):
    """J11 well type and the break-points J13:K16 as (MD, TVD); unused rows are cleared."""
    out = at(I, J11=kind)
    for i in range(4):
        md, tvd = points[i] if i < len(points) else (None, None)
        out.update(at(I, **{f'J{13 + i}': md, f'K{13 + i}': tvd}))
    return out


def string(*rows):
    """INPUT DATA rows 44-50, top-down: (type, OD, ppf, length, capacity, tensile). D44 is a formula (hole MD less
    the rest) and is never written; unused rows are cleared, as the app does."""
    out = {}
    for i in range(7):
        r = 44 + i
        kind, od, ppf, length, cap, tensile = rows[i] if i < len(rows) else (None,) * 6
        out.update(at(I, **{f'A{r}': kind, f'B{r}': od, f'C{r}': ppf, f'E{r}': cap, f'K{r}': tensile}))
        if i:
            out[f'{I}!D{r}'] = length
    out[f'{I}!R44'] = 'YES' if any(r[0] == 'JAR' for r in rows) else 'NO'
    return out


def pumps(*specs):
    """R9:T14 per pump: (pistons, S/D action, liner, rod, stroke, efficiency)."""
    out = {}
    for col, (n, action, liner, rod, stroke, eff) in zip('RST', specs):
        out.update(at(I, **{f'{col}9': n, f'{col}10': action, f'{col}11': liner, f'{col}12': rod, f'{col}13': stroke,
                            f'{col}14': eff}))
    return out


def scr(*rows):
    """KRP chart A21:D23: (spm, MP-1 psi, MP-2 psi, MP-3 psi)."""
    out = {}
    for i, (spm, p1, p2, p3) in enumerate(rows):
        out.update(at(I, **{f'A{21 + i}': spm, f'B{21 + i}': p1, f'C{21 + i}': p2, f'D{21 + i}': p3}))
    return out


def nozzles(flow, *sizes):
    """Bits & LCM A2:L2 (32nds; None = no nozzle) and the flow rate M2."""
    out = at(BITS, M2=flow)
    for i, col in enumerate('ABCDEFGHIJKL'):
        out[f'{BITS}!{col}2'] = sizes[i] if i < len(sizes) else None
    return out


def pill_string(*rows):
    """Pill Spot Calc rows 22-36: (tubular, OD, ppf, length, capacity, metal disp or None, L = Y/N). D22 is a formula."""
    out = {}
    for i in range(15):
        r = 22 + i
        kind, od, ppf, length, cap, disp, pull = rows[i] if i < len(rows) else (None,) * 6 + ('N',)
        out.update(at(PILL, **{f'A{r}': kind, f'B{r}': od, f'C{r}': ppf, f'E{r}': cap, f'K{r}': disp, f'L{r}': pull}))
        if i:
            out[f'{PILL}!D{r}'] = length
    return out


def pill_hole(*rows):
    """Pill Spot Calc hole / casing rows 22-29: (section, ID, bottom MD, Cased / Open Hole)."""
    out = {}
    for i in range(8):
        name, id_, bottom, kind = rows[i] if i < len(rows) else (None,) * 4
        out.update(at(PILL, **{f'M{22 + i}': name, f'N{22 + i}': id_, f'O{22 + i}': bottom, f'P{22 + i}': kind}))
    return out


SCENARIOS = {
    # S-shaped well in 8-1/2" hole below 9-5/8" casing; shoe in the tangent between EOB and the drop.
    'deviated-s-shape': {
        **well(8.5, 11.8, 11000, 10400, 9.625, 8.681, 7000, 6585, 520, 780, 15, 15.2, 10.5),
        **at(I, D17=30, Q32=120, U34=550, T23=16, T24=5, V21=58, V22=36, V25=9, V26=8, H54=520, H55=512),
        **trajectory('S-SHAPED', (3000, 3000), (4500, 4420), (8000, 7450), (9500, 8900)),
        **pumps((3, 'S', 6, 0, 12, 0.95), (2, 'D', 6.5, 2.5, 16, 0.9), (3, 'S', 5.5, 0, 12, 0.97)),
        **scr((30, 380, 390, 385), (40, 610, 620, 600), (50, 930, 945, 920)),
        **at(I, D37='MP-1', D38=40, H32=35, H33='MP-2'),
        **string(('DP', 5, 19.5, None, 0.01776, 560), ('HWDP', 5, 49.3, 600, 0.0088, None),
                 ('JAR', 6.5, 92, 32, 0.00607, None), ('DC', 6.5, 91, 270, 0.00607, None),
                 ('DC', 6.75, 100, 60, 0.0061, None)),
        **nozzles(480, 13, 13, 13, 13, 13, 13),
        **at('Influx Analysis', C6=620),
    },
    # Build-and-hold in 12-1/4" hole; stale S-shape points left in J15:K16 must be ignored (2 active break-points).
    'build-hold': {
        **well(12.25, 10.4, 9800, 8340, 13.375, 12.415, 6500, 5812, 350, 540, 22, 14.8, 9.6, 'WBM'),
        **trajectory('BUILD-HOLD', (2500, 2500), (4200, 4050), (7000, 6200), (8000, 7000)),
        **at(I, D17=40, Q32=140, D37='MP-2', D38=30, H32=25, H33='MP-1'),
        **string(('DP', 5.5, 24.7, None, 0.0208, 703), ('HWDP', 5.5, 57, 280, 0.0111, None),
                 ('DC', 8, 150, 270, 0.00768, None), ('JAR', 8, 150, 32, 0.0077, 1100),
                 ('DC', 8, 150, 90, 0.00768, None), ('DC', 9.5, 217, 180, 0.00803, None)),
        **nozzles(850, 16, 16, 15, 15, 15),
        **at('Influx Analysis', C6=385),
    },
    # 7" liner hung in 9-5/8" casing, 6" hole, tapered string, build-hold well (after excel-parity linerInCasing).
    'liner-in-casing': {
        **well(6.0, 11.2, 12500, 11800, 7, 6.184, 11500, 10900, 420, 610, 18, 14.2, 10.4, 'WBM'),
        **trajectory('BUILD-HOLD', (5000, 5000), (6500, 6390)),
        **at(I, N70='Liner inside casing', N74=9000, O74=8644, M75=8.681, N75=0, O75=0, P75=9500, Q75=9095,
             M76=None, P76=None, Q76=None),
        **pumps((3, 'S', 6, 0, 12, 0.95), (2, 'D', 6.5, 2.5, 16, 0.9), (3, 'S', 6.5, 0, 11, 0.97)),
        **at(I, D37='MP-1', D38=40, H32=35, H33='MP-2', Q32=120, U34=650, T23=18, T24=12, V21=62, V22=40,
             V25=9, V26=8, V41='YES', V43=310, V44=255, V45=8, V46=85, V47=40, V52=15),
        **string(('DP', 5, 19.5, None, 0.01776, 560), ('DP', 3.5, 13.3, 3000, 0.0074, 285),
                 ('HWDP', 3.5, 26.81, 300, 0.0042, None), ('JAR', 4.75, 47, 32, 0.00389, None),
                 ('DC', 4.75, 47, 270, 0.00389, None)),
        **nozzles(260, 12, 12, 12, 11, 11),
    },
    # 5" liner inside a 7" liner inside 9-5/8" casing; build-hold-build well.
    'liner-in-liner': {
        **well(4.125, 14.6, 15800, 14200, 5, 4.276, 15100, 13650, 980, 1240, 9.5, 17.1, 12.0),
        **trajectory('BUILD-HOLD-BUILD', (4000, 4000), (5000, 4950), (9000, 8800), (10500, 10000)),
        **at(I, N70='Liner inside liner', N74=13900, O74=12686, M75=6.184, N75=10800, O75=10237, P75=14000,
             Q75=12765, M76=8.681, P76=11000, Q76=10395),
        **pumps((3, 'S', 5, 0, 12, 0.96), (3, 'S', 5, 0, 12, 0.96), (5, 'S', 5, 0, 11, 0.95)),
        **scr((25, 520, 515, 500), (35, 905, 900, 880), (45, 1400, 1390, 1370)),
        **at(I, D37='MP-2', D38=25, H32=26, H33='MP-1', Q32=95, U34=260, T23=14, T24=3, V21=70, V22=41, V25=8,
             V26=7, V41='NO', V52=22),
        **string(('DP', 3.5, 13.3, None, 0.0074, 285), ('HWDP', 3.5, 25.3, 300, 0.0042, None),
                 ('DP', 2.875, 10.4, 1500, 0.00449, None), ('HWDP', 2.875, 15, 200, 0.0029, None),
                 ('JAR', 3.125, 22, 31, 0.0031, None), ('DC', 3.125, 22, 180, 0.0031, None),
                 ('DC', 3.5, 26, 90, 0.0028, None)),
        **nozzles(200, 11, 11, 11),
    },
    # Pill spotted with four string components, two hole sections, pipe pulled wet.
    'pill-spot-multi': {
        **at(PILL, C5=9850, C6=20, C7=80, C8=25, C9=0.15, C10=6, C11=0.0997, C12='OUT', C13=12, C14=94, C17='WET'),
        **pill_string(('DP', 5, 19.5, None, 0.01776, None, 'Y'), ('HWDP', 5, 49.3, 450, 0.0088, None, 'N'),
                      ('JAR', 6.5, 92, 32, 0.00607, 0.0118, 'N'), ('DC', 6.75, 100, 240, 0.00607, None, 'N')),
        **pill_hole(('9-5/8" casing', 8.681, 7000, 'Cased'), ('8-1/2" open hole', 8.5, 9850, 'Open Hole')),
    },
    # Water-based mud, different rheology, flow and nozzles (with gaps), 12-1/4" string, surface case 2.
    'hydraulics-wbm': {
        **well(12.25, 10.2, 8200, 8200, 13.375, 12.415, 4500, 4500, 300, 450, 12, 14.0, 9.2, 'WBM'),
        **at(I, Q32=100, U34=700, T23=12, V21=48, V22=30, V25=6, V26=5),
        **string(('DP', 5.5, 21.9, None, 0.0222, 560), ('HWDP', 5.5, 57, 300, 0.0111, None),
                 ('DC', 8, 150, 180, 0.00768, None), ('JAR', 8, 150, 32, 0.0077, None),
                 ('DC', 8, 150, 90, 0.00768, None), ('DC', 9.5, 217, 60, 0.00803, None)),
        **nozzles(750, 14, 14, 14, 14, 14, 13, None, None, None, 12),
        **at('Influx Analysis', C6=344),
        **at(HYD, B24=0.97, B116=2, B106=12),
    },
    # Guards: shut in before drilling out (TD = shoe, no open hole), SICP below SIDPP, no loss, a zero-length
    # string row, jarring without circulation, pill spotted with the pipe IN.
    'edge': {
        **at(I, D4=5778, D5=5778, D11=600, D12=450, D13=0, T24=0, H54=900, H55=900, D46=0, V41='NO', V52=0,
             D37='MP-2', D38=20),
        **at(PILL, C12='IN', C9=0),
        **at('STAB-IN FC CMT', B78=120),
    },
    # Fields cleared mid-edit, as the app leaves them before a new value is typed: lookups on a blank, empty
    # divisors and guards such as "enter pump output" (error codes matter: IFERROR and ISNUMBER act on them).
    'cleared': {
        **at(I, D13=None, D38=None, H32=None, T24=None, V25=None, V26=None, D46=None),
        **nozzles(None),
        **at(PILL, C11=None, C8=None),
        **at('Kick Tolerance', C16=None),
        **at('FIT CALC', B8=None),
        **at(HYD, B24=None),
        **at('Mud Engg Calc', B7=None),
    },
    # Horizontal well with a long lateral below a 7" liner, small kill pump: the stroke schedules and pressure-chart
    # rows run their full length; heavy WBM and thick mud put HYDRAULICS sections in the transition regime.
    'horizontal-deep': {
        **well(6.125, 15.2, 21000, 10300, 7, 6.184, 11000, 10273, 650, 900, 12, 17.0, 14.0, 'WBM'),
        **trajectory('HORIZONTAL', (9000, 9000), (11000, 10273)),
        **at(I, N70='Liner inside casing', N74=8500, O74=8500, M75=8.681, N75=0, O75=0, P75=9000, Q75=9000,
             M76=None, P76=None, Q76=None),
        **pumps((3, 'S', 6, 0, 12, 0.95), (3, 'S', 6, 0, 12, 0.95), (3, 'S', 4.5, 0, 10, 0.95)),
        **scr((20, 480, 470, 520), (30, 760, 750, 820), (40, 1150, 1140, 1230)),
        **at(I, D17=90, D37='MP-3', D38=30, H32=25, H33='MP-3', Q32=90, U34=300, T23=26, T24=8, V21=110, V22=68,
             V25=12, V26=10, H54=300, H55=290, V41='YES', V52=40),
        **string(('DP', 5, 19.5, None, 0.01776, 560), ('DP', 4, 14, 11500, 0.0109, 285),
                 ('HWDP', 4, 29.7, 600, 0.0071, None), ('JAR', 4.75, 47, 32, 0.00389, None),
                 ('DC', 4.75, 47, 90, 0.00389, None), ('HWDP', 4, 29.7, 300, 0.0071, None),
                 ('DC', 4.75, 47, 60, 0.00389, None)),
        **nozzles(280, 12, 12, 12, 12, 12, 12),
        **at('Influx Analysis', C6=1100),
    },
    # Pill with eight string components (sizes typed as text, as pasted from a tally) below the reference depth,
    # four hole sections including a washout, pulled dry.
    'pill-spot-max': {
        **at(PILL, C5=12350, C6=30, C7=120, C8=40, C9=0.25, C10=10, C11=0.0835, C12='OUT', C13=25, C14=94, C17='DRY'),
        **pill_string(('DP', 5.5, 21.9, None, 0.0222, None, 'Y'), ('DP', '5"', 19.5, 3000, 0.01776, None, 'Y'),
                      ('HWDP', 5, 49.3, 600, 0.0088, None, 'N'), ('JAR', '6-1/2"', 92, 32, 0.00607, 0.0118, 'N'),
                      ('DC', '6 3/4', 100, 180, 0.00607, None, 'N'), ('DC', 6.75, 100, 90, 0.00607, None, 'N'),
                      ('HWDP', 5, 49.3, 300, 0.0088, None, 'N'), ('DC', 6.75, 100, 60, 0.00607, None, 'N')),
        **pill_hole(('9-5/8" casing', 8.681, 9800, 'Cased'), ('8-1/2" open hole', '8-1/2', 11200, 'Open Hole'),
                    ('washout', 9.5, 11600, 'Open Hole'), ('8-1/2" open hole', 8.5, 12500, 'Open Hole')),
    },
    # One or two representative inputs on every calculator the scenarios above leave at their saved values.
    'spread': {
        **at('Kick Tolerance', C5=14.8, C16=0.15, C17=0.3, C11=9500),
        **at('Influx Analysis', C6=6500),
        **at('FIT CALC', B6=9400, B8=16.2),
        **at('FASDRILL', B22=250, Q15=15.5),
        **at('STEP DOWN FASDRILL', B10=55),
        **at('Volumetric Method', C14=150, C15=80, H6='02:00', I6=950, J6=900, K6=1.2, H7='03:10', I7=1000, J7=950,
             K7=1.1, H8='04:30', I8=1200, J8=1150, K8=1.3),
        **at('Gotnia Calc', D16=10300, E16=10240),
        **at('Mud Engg Calc', B2='SG', B3='m3'),
        **at('Balanced Cement Plug', B9='Yes', B12=3.5, B13=2.764, B14=4500, B19='Length', B21=500),
        **at('Liner cementation', C11=0.3, Q23=18),
        **at('Liner Cementation Gotnia', C26=3, C30=3.5, D30=2.764, E30=500, I37='Volume requirement',
             I39='Exclude', I44='Yes'),
        **at('STAB-IN FC CMT', G6='SINGLE', C26='N'),
        **at('Wiper plug Cementation', C11=0.25, R16=60),
        **at('CSG HYDRAULICING FORCE', B1='YES', B21='YES'),
        **at('Casing landing calc', C21='Box intact'),
        **at('LINER HYDRAULICING FORCE', B1=3, B26='NO'),
        **at('Pipe Stretch calculator', Q28=3, Q7=11.2, K18=600, L18=150, M18=8.25, N18=2.8125, K15=600, L15=57,
             M15=5.5, N15=3.25, K12=8800, L12=24.7, M12=5.5, N12=4.778, K21=10000),
        **at('Fishing (Stringshot & backoff)', C4=14.2, C6=420, C11=390, C12=310, C13=350, C3=38, C34=30, C18=8),
        **at('STUCK PIPE IDENTIFICATION', B3='YES', B4='NO', B11='NO', B15='NO', B17='NO'),
        **at('Whipstock', L11=28, B25=13690),
        **at('Whipstock Fishing', O44=6600, K20=20),
        **at('Sheet1', B69=12),
        **at('TDS Stack Up', H7=150, H11=3),
        **at('Hole Cleaning', C9=25, H44=9),
        **at(HYD, B17='N', B20=0.62, B21=0.9),
        **at(BITS, C10=50, B19=2400),
    },
}


def excel_saved():
    """Sheet -> {addr: value Excel saved} for every formula and spill cell, as the parity export wrote it."""
    out = {}
    for ws in openpyxl.load_workbook(export.XLSX, read_only=True).worksheets:
        with open(os.path.join(export.TEST, export.slug(ws.title) + '.json'), encoding='utf-8') as fh:
            e = json.load(fh)
        out[ws.title] = {**e['formula'], **e['spill']}
    return out


def same(want, got):
    """WorkbookParityTest's rule: errors by code, text exactly, numbers within 1e-9 relative; "" counts as empty."""
    if got == '':
        got = None
    if want is None or isinstance(want, (dict, str, bool)) or got is None or isinstance(got, (dict, str, bool)):
        return want == got and type(want) is type(got)
    return abs(got - want) <= max(1e-9, abs(want) * 1e-9)


def build(name, inputs):
    wb = openpyxl.load_workbook(export.XLSX)
    for ws in wb.worksheets:                    # date cells hold the exact serial (export.Serial): write it as a number
        for row in ws.iter_rows():
            for c in row:
                if c.data_type == 'd' and isinstance(c.value, export.Serial):
                    c.data_type = 'n'
    for key, v in inputs.items():
        sheet, addr = key.rsplit('!', 1)
        wb[sheet][addr] = v
    path = os.path.join(WORK, 'in', name + '.xlsx')
    wb.save(path)
    return path


def run(cmd, **kw):
    subprocess.run(cmd, check=True, **kw)


def recalculate(paths, jobs=3):
    """LibreOffice opens each file, recalculates every cell and saves it to WORK/out: `jobs` instances side by side,
    each with its own profile (one profile cannot be shared by two running instances)."""
    out = os.path.join(WORK, 'out')
    os.makedirs(out, exist_ok=True)
    names = [os.path.basename(p) for p in paths]
    for n in names:
        if os.path.exists(os.path.join(out, n)):
            os.remove(os.path.join(out, n))
    groups = [names[i::jobs] for i in range(min(jobs, len(names)))]
    xcu = os.path.join(WORK, 'registrymodifications.xcu')
    with open(xcu, 'w') as fh:
        fh.write(PROFILE_XCU)
    local = shutil.which('soffice')
    base = WORK if local else LO_DIR
    profiles = [f'{base}/profile{i}' for i in range(len(groups))]
    convert = [[local or '/usr/bin/soffice', f'-env:UserInstallation=file://{profiles[i]}', '--headless', '--calc',
                '--convert-to', 'xlsx', '--outdir', out if local else f'{LO_DIR}/out',
                *[f'{os.path.join(WORK, "in") if local else LO_DIR + "/in"}/{n}' for n in g]] for i, g in enumerate(groups)]
    if local:
        for p in profiles:
            os.makedirs(os.path.join(p, 'user'), exist_ok=True)
            shutil.copy(xcu, os.path.join(p, 'user', 'registrymodifications.xcu'))
        procs = [subprocess.Popen(c, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL) for c in convert]
        for p in procs:
            p.wait()
    else:
        LO_HOST = lo_host()
        setup = ' && '.join([f'rm -rf {LO_DIR}/in {LO_DIR}/out', f'mkdir -p {LO_DIR}/in {LO_DIR}/out'] +
                            [f'mkdir -p {p}/user' for p in profiles])
        run(['ssh', LO_HOST, setup])
        run(['scp', '-q', *paths, f'{LO_HOST}:{LO_DIR}/in/'])
        for p in profiles:
            run(['scp', '-q', xcu, f'{LO_HOST}:{p}/user/registrymodifications.xcu'])
        script = ' '.join(f'({" ".join(c)} >/dev/null 2>&1) &' for c in convert) + ' wait'
        run(['ssh', LO_HOST, f'cd {LO_DIR} && {script}'], timeout=3600)
        run(['scp', '-q', *[f'{LO_HOST}:{LO_DIR}/out/{n}' for n in names], out + '/'])
    missing = [n for n in names if not os.path.exists(os.path.join(out, n))]
    if missing:
        sys.exit(f'LibreOffice wrote no result for {missing}')
    return out


def values(path, cells):
    """Sheet -> {addr: value} as LibreOffice saved it, for the given cells ("" read back as empty)."""
    wb = openpyxl.load_workbook(path, data_only=True)
    out = {}
    for sheet, addrs in cells.items():
        ws = wb[sheet]
        out[sheet] = {a: (None if (v := export.cached(ws[a])) == '' else v) for a in addrs}
    return out


ALWAYS = ['INPUT DATA', 'Ver KILL SHEET', 'Dev KILL SHEET', 'Liner KILL SHEET', 'HYDRAULICS']
HIDDEN = {'Sheet3', 'Sheet4', 'STRING DATA'}


def write(path, inputs, expected):
    """One sheet per line, so a regenerated file diffs by sheet."""
    dumps = lambda o: json.dumps(o, ensure_ascii=False, separators=(',', ':'), sort_keys=True)
    lines = [f'{dumps(sheet)}:{dumps(cells)}' for sheet, cells in expected.items()]
    with open(path, 'w', encoding='utf-8') as fh:
        fh.write('{"inputs":' + dumps(inputs) + ',\n"expected":{\n' + ',\n'.join(lines) + '}}\n')


def main():
    os.makedirs(os.path.join(WORK, 'in'), exist_ok=True)
    os.makedirs(OUT, exist_ok=True)
    names = ['base', *SCENARIOS]
    asked = [a for a in sys.argv[1:] if not a.startswith('--')]
    unknown = set(asked) - set(names)
    if unknown:
        sys.exit(f'no scenario named {sorted(unknown)}; scenarios: {names[1:]}')
    if '--reuse' not in sys.argv:
        todo = [n for n in names if not asked or n in asked or not os.path.exists(os.path.join(WORK, 'out', n + '.xlsx'))]
        recalculate([build(n, SCENARIOS.get(n, {})) for n in todo])

    excel = excel_saved()
    base = values(os.path.join(WORK, 'out', 'base.xlsx'), excel)
    trusted = {sheet: [a for a, want in cells.items() if same(want, base[sheet][a])] for sheet, cells in excel.items()}
    print('BASE  LibreOffice against the values Excel saved')
    for sheet, cells in excel.items():
        bad = [a for a in cells if a not in set(trusted[sheet])]
        if bad:
            print(f'  {sheet:32} {len(cells):6} cells {len(bad):4} untrusted: ' +
                  ', '.join(f'{a} excel={cells[a]!r} lo={base[sheet][a]!r}' for a in bad[:4]))
    print(f'  {sum(map(len, trusted.values()))} of {sum(map(len, excel.values()))} formula cells LO-trusted')

    for name in names[1:]:
        lo = values(os.path.join(WORK, 'out', name + '.xlsx'), trusted)
        expected, changed, errors, cells, per_sheet = {}, 0, 0, 0, []
        for sheet, addrs in trusted.items():
            moved = sum(not same(base[sheet][a], lo[sheet][a]) for a in addrs)
            if sheet in HIDDEN or not addrs or (not moved and sheet not in ALWAYS):
                continue
            expected[sheet] = {a: lo[sheet][a] for a in addrs}
            per_sheet.append(f'{sheet}:{moved}')
            changed += moved
            cells += len(addrs)
            errors += sum(isinstance(lo[sheet][a], dict) for a in addrs)
        write(os.path.join(OUT, name + '.json'), SCENARIOS[name], expected)
        print(f'{name:18} {len(SCENARIOS[name]):4} inputs {cells:6} cells on {len(expected):2} sheets, '
              f'{changed:5} differ from base, {errors:4} errors\n    ' + ' '.join(per_sheet))
    with open(os.path.join(OUT, 'index.json'), 'w') as fh:
        fh.write(json.dumps(names[1:], indent=1) + '\n')


if __name__ == '__main__':
    main()
