"""The corrections made to the workbook as received. fix.py applies them; nothing else may edit the workbook.

Each fix names one sheet and the cells it rewrites: a string starting with '=' is a formula, any other string is
text, a number is a number, None empties the cell. `style` gives a new cell the look of an existing one. `also`
lists other sheets whose values are meant to move. `expect` holds values worked out by hand from the workbook's
saved inputs, written without reference to the new formula text: fix.py refuses to write the workbook when the
recalculated value differs.
"""

FIXES = []


def fix(id, sheet, why, cells, expect=None, also=(), style=None):
    FIXES.append({'id': id, 'sheet': sheet, 'why': why, 'cells': cells, 'expect': expect or {},
                  'also': list(also), 'style': style or {}})


# ---------------------------------------------------------------------------------------------- Ver KILL SHEET
OPEN_HOLE_BBL = [81.85685350689727, 20.789877598601166, 19.855118879929986, 17.462815110744057,
                 3.293561783563234, 16.955270667379036, 51.98282494657088]          # G34:G40 as saved
CASED_HOLE_BBL, STRING_BBL = 1498.2898515037884, 135.90328849999997                # G51, G32 as saved

fix('ver-open-hole-volume', 'Ver KILL SHEET',
    why='G42 (open hole volume) held a single space, so the lag and cycle volumes G52 and G53 were #VALUE!. '
        'The strokes beside it (I42) already sum rows 34 to 40; the volume now does the same.',
    cells={'G42': '=SUM(G34:G40)'},
    expect={'G42': sum(OPEN_HOLE_BBL),
            'G52': sum(OPEN_HOLE_BBL) + CASED_HOLE_BBL,
            'G53': sum(OPEN_HOLE_BBL) + CASED_HOLE_BBL + STRING_BBL})


# ---------------------------------------------------------------------------------------------- Kick Tolerance
# The sheet as received gave MAASP / (mud gradient - gas gradient) x annular capacity: a swabbed kick only, read at
# the shoe, with the smaller drill-collar case computed but not used. The method now is the usual one:
#   height at shoe  = (frac pressure - mud hydrostatic at shoe - kick intensity x 0.052 x hole TVD) / (mud - gas gradient),
#                     never more than the open hole;
#   volume at shoe  = that height along hole x capacity around drill pipe, corrected to bottom-hole pressure (Boyle);
#   volume at bottom = the same height around the drill collars, then drill pipe;
#   kick tolerance  = the smaller of the two.
GRADIENT = '(0.052*$C$5-$C$16)'


def kt_row(b):
    """Kick tolerance with the hole TVD in cell b, for the depth table."""
    height = f'MAX(0,MIN({b}-$C$9,($H$7-$H$8-$C$17*0.052*{b})/{GRADIENT}))'
    along = f'{height}*$H$19'
    at_bottom = f'IF({along}<=$C$15,{along}*$H$11,$C$15*$H$11+({along}-$C$15)*$H$10)'
    from_shoe = f'{along}*$H$10*$H$7/(($C$5+$C$17)*0.052*{b})'
    return f'=IF({GRADIENT}>0,MIN({at_bottom},{from_shoe}),0)'


def kt_by_hand(tvd, mw=15.5, lot=16.5, shoe_tvd=5778, shoe_md=5778, md=9036, hole=16, dp=5.5, dc=9.27,
               dc_len=1581, gas=0.1, intensity=0.5):
    """The same quantity from first principles, with the workbook's saved inputs as defaults."""
    spare = (lot - mw) * 0.052 * shoe_tvd - intensity * 0.052 * tvd          # psi left for the gas column
    height = max(0.0, min(tvd - shoe_tvd, spare / (0.052 * mw - gas)))
    along = height * max(1.0, (md - shoe_md) / (9036 - shoe_tvd))             # 9036: the hole TVD today
    around_dp, around_dc = (hole ** 2 - dp ** 2) / 1029.4, (hole ** 2 - dc ** 2) / 1029.4
    at_bottom = along * around_dc if along <= dc_len else dc_len * around_dc + (along - dc_len) * around_dp
    from_shoe = along * around_dp * (lot * 0.052 * shoe_tvd) / ((mw + intensity) * 0.052 * tvd)
    return height, along * around_dp, at_bottom, from_shoe, min(at_bottom, from_shoe)


KT = kt_by_hand(9036)
assert abs(KT[4] - 13.42) < 0.005 and abs(kt_by_hand(9036, intensity=0)[4] - 63.5) < 0.05, KT

fix('kick-tolerance-method', 'Kick Tolerance',
    why='Kick tolerance ignored kick intensity and hole depth, reported the volume at the shoe instead of at '
        'bottom, and took the larger of its two cases: 93.3 bbl where the usual method gives 13.4 bbl for a '
        '0.5 ppg kick. "Max kill MW" scaled the LOT by shoe depth over hole depth (10.55 ppg, below the mud '
        'weight in the hole). Every row of the depth table used the shoe depth.',
    cells={
        'B17': 'Kick Intensity (over current MW)',
        'G12': 'Formation Pressure at TD (MW + kick intensity)', 'H12': '=(C5+C17)*0.052*C8', 'I12': 'psi',
        'H14': f'=IF({GRADIENT}>0,MAX(0,MIN(C8-C9,(H7-H8-C17*0.052*C8)/{GRADIENT})),"ERR")',
        'G15': 'Volume at Shoe (around DP)', 'H15': '=IF(ISNUMBER(H14),H14*H19*H10,"ERR")',
        'G16': 'Volume at Bottom (around DC, then DP)',
        'H16': '=IF(ISNUMBER(H14),IF(H14*H19<=C15,H14*H19*H11,C15*H11+(H14*H19-C15)*H10),"ERR")',
        'G17': 'Shoe Volume Corrected to Bottom', 'H17': '=IF(ISNUMBER(H15),H15*H7/H12,"ERR")', 'I17': 'bbls',
        'H18': '=IF(ISNUMBER(H14),MIN(H16,H17),"ERR")',
        'G19': 'Open Hole Length per ft of TVD', 'H19': '=IF(C8>C9,MAX(1,(C11-C10)/(C8-C9)),1)', 'I19': 'ft/ft',
        'G20': 'Max Formation Pressure (no influx)', 'H20': '=C5+H5/(0.052*C8)',
        'G21': 'Max Kick Intensity (no influx)',
        **{f'C{r}': kt_row(f'B{r}') for r in range(22, 34)},
        'B37': '• Kick Tolerance = largest gas influx at bottom that can be shut in and circulated out '
               'without exceeding fracture pressure at the shoe.',
        'B38': '• Kick intensity = formation pressure above the current mud weight. Use 0 for a swabbed kick.',
        'B42': '• The volume at the shoe is corrected to bottom-hole pressure (Boyle). Temperature and gas '
               'compressibility are ignored.',
        'B43': '• Deviated wells: hole and shoe MD against TVD give the open hole length per ft of TVD.',
    },
    style={'G12': 'G11', 'H12': 'H9', 'I12': 'I11', 'G17': 'G16', 'H17': 'H16', 'I17': 'I16',
           'G19': 'G16', 'H19': 'H11', 'I19': 'I16', 'B42': 'B41', 'B43': 'B41'},
    expect={'H12': (15.5 + 0.5) * 0.052 * 9036, 'H14': KT[0], 'H15': KT[1], 'H16': KT[2], 'H17': KT[3],
            'H18': KT[4], 'H19': 1.0, 'H20': 15.5 + (16.5 - 15.5) * 0.052 * 5778 / (0.052 * 9036),
            'H21': (16.5 - 15.5) * 5778 / 9036,
            'C22': 0.0, 'C27': kt_by_hand(5778 + 1000)[4], 'C33': kt_by_hand(5778 + 2200)[4],
            'D27': kt_by_hand(5778 + 1000)[4] * 0.159})


# ------------------------------------------------------------------------------------- reading the original
import functools, os
import openpyxl

ORIGINAL = os.path.join(os.path.dirname(os.path.abspath(__file__)), 'original', 'ALL_IN_1_KILL_SHEET.xlsx')


@functools.lru_cache(maxsize=None)
def received():
    """The workbook as received, for fixes that rewrite a run of similar cells."""
    return openpyxl.load_workbook(ORIGINAL)


def rewritten(sheet, col, rows, old, new):
    """The formulas of col over rows as received, with one piece of text replaced in each."""
    out = {}
    for r in rows:
        text = received()[sheet][f'{col}{r}'].value
        assert isinstance(text, str) and text.count(old) == 1, (sheet, col, r, text)
        out[f'{col}{r}'] = text.replace(old, new)
    return out


# --------------------------------------------------------------------------------- Kill sheet step-down schedules
# Every schedule stepped 100 strokes a row and had a fixed number of rows, so it stopped short of the bit on a long
# string (about 3,300 strokes on the vertical sheet). The step is now 100 strokes, or the next hundred that lets
# the rows reach the bit. The row budgets leave room for the extra rows the break-points add.
fix('ver-schedule-reaches-bit', 'Ver KILL SHEET',
    why='The step-down schedule stopped after 33 rows of 100 strokes, before the bit on strings over 3,300 strokes.',
    cells={'C67': 'STK / STEP', 'D67': '=MAX(100,ROUNDUP($I$32/3300,0)*100)',
           **rewritten('Ver KILL SHEET', 'A', range(69, 102), '+100,', '+$D$67,')},
    style={'C67': 'A67', 'D67': 'A68'},
    expect={'D67': 100.0, 'A69': 100.0, 'A78': 953.5709035849848})

fix('dev-schedule-reaches-bit', 'Dev KILL SHEET',
    why='The step-down schedule stopped after 34 rows, before the bit on long strings.',
    cells={'A66': 'STROKES PER STEP', 'B66': '=MAX(100,ROUNDUP($I$40/2900,0)*100)',
           **rewritten('Dev KILL SHEET', 'A', range(70, 104), '+100,', '+$B$66,')},
    style={'A66': 'A68', 'B66': 'A69'},
    expect={'B66': 100.0, 'A70': 100.0})

fix('liner-schedule-reaches-bit', 'Liner KILL SHEET',
    why='The step-down schedule stopped after 60 rows, before the bit on long strings.',
    cells={'C84': 'STROKES PER STEP', 'D84': '=MAX(100,ROUNDUP($I$35/5500,0)*100)',
           **rewritten('Liner KILL SHEET', 'A', range(86, 146), '+100,', '+$D$84,')},
    expect={'D84': 100.0, 'A86': 100.0})


# ------------------------------------------------------------------------------------------------- FIT CALC
fix('fit-hole-size', 'FIT CALC',
    why='The hole volume used a fixed 12.375 in inside the formula. It is now an input beside the depth.',
    cells={'A5': 'Casing / hole ID (in)', 'B5': 12.375, 'D6': '=B6*(B5^2)/1029.4'},
    style={'A5': 'A6', 'B5': 'B6'},
    expect={'D6': 8955 * 12.375 ** 2 / 1029.4})


# -------------------------------------------------------------------------------------------- Mud Engg Calc
# The density unit is ppg, as everywhere else in the workbook, but eleven calculators still held example
# densities on the SG scale (1.5, 1.7, 1.45), giving negative barite weights. The examples are now in ppg.
SG_PER_PPG = 1 / 8.345404452
LIGHT, HEAVY, CONTAMINATED = 12.5, 14.2, 12.1
fix('mud-example-densities', 'Mud Engg Calc',
    why='Example densities were SG-scale numbers under a ppg unit, so the saved results were nonsense '
        '(negative barite, a mud "weighing" 1.99). They are now ppg values of the same muds.',
    cells={**{c: LIGHT for c in ('B14', 'B22', 'B47', 'B62', 'B70', 'B78', 'B88', 'B96', 'B106', 'B112', 'B123')},
           **{c: HEAVY for c in ('B15', 'B23', 'B49', 'B124')}, 'B97': CONTAMINATED},
    expect={'F16': 100 + 100 * (HEAVY - LIGHT) * SG_PER_PPG / (4.2 - HEAVY * SG_PER_PPG),     # weight up 100 bbl
            'F123': 20 * (HEAVY - LIGHT) / LIGHT})                                           # slug flow back


# ------------------------------------------------------------------------------------------------ Cementing
fix('liner-cement-tail-cuft', 'Liner cementation',
    why='Tail slurry in cubic feet was a typed 516.53 beside formulas for lead and total. It now follows the '
        'tail volume like its neighbours.',
    cells={'E27': '=C27*5.6145'}, expect={'E27': 125.83396060229259 * 5.6145})

fix('wiper-cement-tail-cuft', 'Wiper plug Cementation',
    why='Tail slurry in cubic feet was a typed 516.53 beside formulas for lead and total.',
    cells={'E27': '=C27*5.6145'}, expect={'E27': 68.66209569215079 * 5.6145})


# ------------------------------------------------------------------------------------------ Flange slide rule
# Five part rows read three columns to the left of where their data sits in the flange table: the "dash #" rows
# showed dimensions (79.4 mm, 3/8, 9.5) and the part number sat a row low. Shifting them three columns right makes
# every row agree with its caption: ring dash numbers (-23-02), ring part number (702002 / 702003), nut and
# wrench dash numbers. Inferred from the table's own contents; not checked against a Cameron catalogue.
fix('flange-part-columns', 'Flange-Slide rule',
    why='Rows 14 to 18 read the flange table three columns too far left, so values did not match their captions.',
    cells={'D14': '=Sheet1!AE69', 'D15': '=Sheet1!AF69&""', 'D16': '=Sheet1!AG69', 'D17': '=Sheet1!AH69',
           'D18': '=Sheet1!AI69', 'D19': '=Sheet1!AJ69&""',          # part numbers are names, not quantities
           'G17': 'No. of bolts', 'G18': 'Bolt size (in)', 'G19': 'Bolt circle (in)', 'G20': 'Bolt circle (mm)'},
    style={g: 'E17' for g in ('G17', 'G18', 'G19', 'G20')},
    expect={'D14': 'N.A', 'D15': '702003', 'D16': '-16-92', 'D17': '-11-01', 'D18': '06', 'D19': '5914'})

# Ratings were 2000 / 3000 / 5000 as numbers but "10M" / "15M" / "20M" as text. All psi numbers now, so a flange
# can be found by size and rating.
RATING_PSI = {'10M': 10000, '15M': 15000, '20M': 20000}
fix('flange-ratings-in-psi', 'Sheet1',
    why='Pressure ratings mixed numbers (2000) and text ("10M") in one column.',
    cells={f'D{r}': RATING_PSI[v] for r in range(2, 67)
           if (v := received()['Sheet1'][f'D{r}'].value) in RATING_PSI},
    expect={'D69': 10000})


# -------------------------------------------------------------------------------------------------- Warnings
# Cells that hold a sentence when the inputs do not make sense and nothing otherwise. Column AA is unused on these
# sheets. Excel shows them too.
fix('kick-tolerance-warnings', 'Kick Tolerance', why='Warnings for inputs that cannot be right.',
    cells={'AA1': '=IF(C5>=C6,"Mud weight is at or above the LOT / FIT value. There is no margin at the shoe.","")',
           'AA2': '=IF(C8<=C9,"Hole TVD is not below the casing shoe TVD.","")',
           'AA3': '=IF(OR(C13>=C12,C14>=C12),"A pipe OD is not smaller than the hole size.","")',
           'AA4': '=IF(C11-C10<C8-C9,"The open hole is shorter in MD than in TVD. Check the hole and shoe depths.","")',
           'AA5': '=IF(AND(ISNUMBER(H18),H18<20),"Kick tolerance is below 20 bbl. Consider setting casing before drilling ahead.","")'},
    expect={'AA5': 'Kick tolerance is below 20 bbl. Consider setting casing before drilling ahead.'})

for sheet, sidpp, sicp in (('Ver KILL SHEET', 'C57', 'G57'), ('Dev KILL SHEET', 'B52', 'F52'), ('Liner KILL SHEET', 'C69', 'H69')):
    fix(f'{sheet.split()[0].lower()}-kill-warnings', sheet, why='Warnings for shut-in readings that need attention.',
        cells={'AA1': f'=IF({sicp}>C7,"SICP is above MAASP.","")',
               'AA2': f'=IF({sicp}<{sidpp},"SICP is below SIDPP. Check the readings.","")'},
        expect={'AA1': 'SICP is above MAASP.'})

fix('hole-cleaning-warning', 'Hole Cleaning', why='Warning when the pump rate cannot clean the hole.',
    cells={'AA1': '=IF(AND(ISNUMBER(H19),ISNUMBER(C13),C13<H19),"Flow rate is below the critical flow rate.","")'})

DENSITIES = 'B14,B15,B22,B23,B31,B32,B34,B39,B40,B42,B47,B49,B62,B70,B78,B88,B96,B97,B106,B112,B123,B124'
fix('mud-unit-warning', 'Mud Engg Calc', why='Warning when the densities typed do not fit the unit chosen.',
    cells={'AA1': f'=IF(AND($B$2="ppg",MIN({DENSITIES})<3),"A density is below 3 with the unit on ppg. Check for SG values.",'
                  f'IF(AND($B$2="SG",MAX({DENSITIES})>3),"A density is above 3 with the unit on SG. Check for ppg values.",""))'})
