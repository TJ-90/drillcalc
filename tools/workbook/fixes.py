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
# the shoe, with the smaller drill-collar case computed but not used. The method now is the single-bubble one.
#
# While the gas is below the shoe, the shoe pressure depends only on how tall the bubble is. The tallest it may be:
#   height = (frac pressure - mud hydrostatic at shoe - kick intensity x 0.052 x hole TVD) / (mud - gas gradient),
#            never more than the open hole.
# A bubble that tall holds a different volume at each point of its way up, and each volume is brought back to
# bottom-hole pressure (Boyle, with the pressure at the top of the bubble). The kick tolerance is the smallest:
#   at bottom           that height of annulus from bottom up (collars, then drill pipe);
#   top at collar top   that height around the collars, where the bubble is narrow and so tall for its volume
#                       (only when the collars are below the shoe and longer than the bubble);
#   top at the shoe     that height of annulus just below the shoe (around collars where they reach that high).
# The bottom limit is the influx itself, so nothing is corrected. The other two divide by the formation pressure,
# a little more than the pressure at the top of the bubble when it was at bottom, which keeps them on the low side.
# Counted the same way, no position between allows less than these: the hand calculation below scans them.
#
# Heights are vertical and are used as lengths, which is on the safe side while the hole keeps descending and the
# collars are no smaller than the pipe. An average MD/TVD ratio is not applied: it overstates the tolerance when
# the hole is vertical at the shoe. Once gas is inside the casing the sheet assumes the shoe pressure falls, which
# holds when the annulus in the casing is at least as wide as the open hole; the sheet has no casing ID to check.
GRADIENT = '(0.052*$C$5-$C$16)'


def kt_row(b):
    """Kick tolerance with the hole TVD in cell b, for the depth table."""
    height = f'MAX(0,MIN({b}-$C$9,($H$7-$H$8-$C$17*0.052*{b})/{GRADIENT}))'
    collars = f'MAX(0,MIN({height},{height}-({b}-$C$9-$C$15)))'              # collars inside the bubble at the shoe
    formation = f'(($C$5+$C$17)*0.052*{b})'
    at_shoe = f'(({height}-{collars})*$H$10+{collars}*$H$11)*$H$7/{formation}'
    at_bottom = f'IF({height}<=$C$15,{height}*$H$11,$C$15*$H$11+({height}-$C$15)*$H$10)'
    at_collar_top = (f'IF(AND({b}-$C$15>$C$9,{height}<=$C$15),'
                     f'{height}*$H$11*($H$7+0.052*$C$5*({b}-$C$15-$C$9))/{formation},{at_bottom})')
    return f'=IF({GRADIENT}>0,MIN({at_bottom},{at_shoe},{at_collar_top}),"ERR")'


def kt_by_hand(tvd, mw=15.5, lot=16.5, shoe=5778, hole=16, dp=5.5, dc=9.27, dc_len=1581, gas=0.1, intensity=0.5,
               scan=False):
    """Kick tolerance from the well's geometry, with the workbook's saved inputs as defaults. Written by depth
    (where the collars start, where the bubble sits) rather than by the lengths the sheet's formulas use.
    Returns (height, at shoe before correction, at bottom, from shoe, from collar top or None, kick tolerance).
    With scan=True it returns instead the smallest allowed volume over 20,001 positions of the bubble on its way
    up, and the smallest at the end points alone."""
    top_of_collars = tvd - dc_len
    mud = 0.052 * mw

    def annulus(top, bottom):                                      # bbl between two depths
        around_dp = max(0.0, min(bottom, top_of_collars) - top) * (hole ** 2 - dp ** 2) / 1029.4
        around_dc = max(0.0, bottom - max(top, top_of_collars)) * (hole ** 2 - dc ** 2) / 1029.4
        return around_dp + around_dc

    frac, formation = lot * 0.052 * shoe, (mw + intensity) * 0.052 * tvd
    spare = frac - mud * shoe - intensity * 0.052 * tvd              # psi the gas column may take from the shoe
    height = max(0.0, min(tvd - shoe, spare / (mud - gas)))

    def allowed(top):                                              # bbl at bottom for a bubble that tall, top here
        return annulus(top, top + height) * (frac + mud * (top - shoe)) / formation

    at_bottom = annulus(tvd - height, tvd)
    from_shoe = allowed(shoe)
    from_collar_top = allowed(top_of_collars) if top_of_collars > shoe and height <= dc_len else None
    if scan:                                                       # every position, all counted as `allowed`
        tops = [shoe + i * (tvd - height - shoe) / 20000 for i in range(20001)]
        ends = [from_shoe, allowed(tvd - height)] + ([from_collar_top] if from_collar_top is not None else [])
        return min(allowed(t) for t in tops), min(ends)
    limits = [at_bottom, from_shoe] + ([from_collar_top] if from_collar_top is not None else [])
    return height, annulus(shoe, shoe + height), at_bottom, from_shoe, from_collar_top, min(limits)


KT = kt_by_hand(9036)
# Reference values worked out separately by the reviewer of this fix (a different model, from the same inputs).
assert abs(KT[5] - 12.867054) < 1e-5 and abs(KT[3] - 13.420789) < 1e-5, KT
assert abs(kt_by_hand(7978)[5] - 17.895218) < 1e-5, kt_by_hand(7978)      # collar top governs
assert abs(kt_by_hand(6778)[5] - 25.555882) < 1e-5, kt_by_hand(6778)      # collars across the shoe
assert abs(kt_by_hand(7200)[5] - 21.933183) < 1e-5, kt_by_hand(7200)
# No position between the end points allows less than the end points do, tall bubbles included.
TALL = dict(tvd=10000, shoe=6000, dc_len=2500, hole=12.25, dp=5.5, dc=10, mw=8.5, lot=11.5, intensity=0, gas=0.15)
for case in (dict(tvd=9036), dict(tvd=9036, intensity=0), dict(tvd=6778), dict(tvd=7200), dict(tvd=7400),
             dict(tvd=7978), dict(tvd=6078, intensity=0), dict(tvd=9036, dc_len=50), dict(tvd=12000, lot=18),
             dict(tvd=9036, dc_len=0), TALL):
    everywhere, at_ends = kt_by_hand(scan=True, **case)
    assert at_ends * (1 - 1e-9) <= everywhere <= at_ends * (1 + 1e-3), (case, everywhere, at_ends)   # grid step
# The reviewer's tall-bubble case: 3,205 ft of gas. The sheet reports the influx at bottom, 203.69 bbl; counted as
# the other limits are, the same position gives 181.53.
assert abs(kt_by_hand(**TALL)[5] - 203.692935) < 1e-5 and abs(kt_by_hand(scan=True, **TALL)[0] - 181.534557) < 1e-5

fix('kick-tolerance-method', 'Kick Tolerance',
    why='Kick tolerance ignored kick intensity and hole depth, reported the volume at the shoe instead of at '
        'bottom, and took the larger of its two cases: 93.3 bbl where the single-bubble method gives 12.9 bbl '
        'for a 0.5 ppg kick. "Max kill MW" scaled the LOT by shoe depth over hole depth (10.55 ppg, below the '
        'mud weight in the hole). Every row of the depth table used the shoe depth.',
    cells={
        'B17': 'Kick Intensity (over current MW)',
        'G12': 'Formation Pressure at TD (MW + kick intensity)', 'H12': '=(C5+C17)*0.052*C8', 'I12': 'psi',
        'G14': 'Max Influx Height (below shoe)',
        'H14': f'=IF({GRADIENT}>0,MAX(0,MIN(C8-C9,(H7-H8-C17*0.052*C8)/{GRADIENT})),"ERR")',
        'G15': 'Volume at Shoe',
        'H15': '=IF(ISNUMBER(H14),(H14-MAX(0,MIN(H14,H14-(C8-C9-C15))))*H10+MAX(0,MIN(H14,H14-(C8-C9-C15)))*H11,"ERR")',
        'G16': 'Limit at Bottom (around DC, then DP)',
        'H16': '=IF(ISNUMBER(H14),IF(H14<=C15,H14*H11,C15*H11+(H14-C15)*H10),"ERR")',
        'G17': 'Limit with Influx Top at Shoe', 'H17': '=IF(ISNUMBER(H15),H15*H7/H12,"ERR")', 'I17': 'bbls',
        'H18': '=IF(ISNUMBER(H14),MIN(H16,H17,IF(ISNUMBER(H19),H19,H17)),"ERR")',
        'G19': 'Limit with Influx Top at Collar Top',
        'H19': '=IF(ISNUMBER(H14),IF(AND(C8-C15>C9,H14<=C15),H14*H11*(H7+0.052*C5*(C8-C15-C9))/H12,""),"ERR")',
        'I19': 'bbls',
        'G20': 'Max Formation Pressure (no influx)', 'H20': '=C5+H5/(0.052*C8)',
        'G21': 'Max Kick Intensity (no influx)',
        **{f'C{r}': kt_row(f'B{r}') for r in range(22, 34)},
        **{f'D{r}': f'=IF(ISNUMBER(C{r}),C{r}*0.159,"ERR")' for r in range(22, 34)},
        'B37': '• Kick Tolerance = largest gas influx at bottom that can be shut in and circulated out '
               'without exceeding fracture pressure at the shoe.',
        'B38': '• Kick intensity = formation pressure above the current mud weight. Use 0 for a swabbed kick.',
        'B40': '• KT changes with depth: the open hole drilled, the kick intensity and where the collars sit '
               'all move it. Recalculate as you drill.',
        'B42': '• The smallest of three limits is reported: influx at bottom, its top at the collar top, its top '
               'at the shoe. Volumes are corrected to bottom-hole pressure (Boyle); temperature and gas '
               'compressibility are ignored.',
        'B43': '• Heights are vertical and used as lengths: on the safe side while the hole keeps descending.',
        'B44': '• Assumes the annulus inside the casing is at least as wide as the open hole. An under-reamed '
               'hole below a smaller casing needs its own check.',
    },
    style={'G12': 'G11', 'H12': 'H9', 'I12': 'I11', 'G17': 'G16', 'H17': 'H16', 'I17': 'I16',
           'G19': 'G16', 'H19': 'H16', 'I19': 'I16', 'B42': 'B41', 'B43': 'B41', 'B44': 'B41'},
    expect={'H12': (15.5 + 0.5) * 0.052 * 9036, 'H14': KT[0], 'H15': KT[1], 'H16': KT[2], 'H17': KT[3],
            'H19': KT[4], 'H18': KT[5], 'H20': 15.5 + (16.5 - 15.5) * 0.052 * 5778 / (0.052 * 9036),
            'H21': (16.5 - 15.5) * 5778 / 9036,
            'C22': 0.0, 'C27': kt_by_hand(5778 + 1000)[5], 'C31': kt_by_hand(5778 + 1800)[5],
            'C33': kt_by_hand(5778 + 2200)[5], 'D27': kt_by_hand(5778 + 1000)[5] * 0.159})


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

fix('flange-21-5m-bolt-circle', 'Sheet1',
    why='The 21 1/4 in 5,000 psi flange had a bolt circle of 37.7/8 in beside 885.8 mm. 885.8 mm is 34 7/8 in, '
        'the API 6BX figure, so the inch value was a typing slip.',
    cells={'AO63': '34.7/8'})


# -------------------------------------------------------------------------------------------------- Warnings
# Cells that hold a sentence when the inputs do not make sense and nothing otherwise. Column AA is unused on these
# sheets. Excel shows them too.
fix('kick-tolerance-warnings', 'Kick Tolerance', why='Warnings for inputs that cannot be right.',
    cells={'AA1': '=IF(C5>=C6,"Mud weight is at or above the LOT / FIT value. There is no margin at the shoe.","")',
           'AA2': '=IF(C8<=C9,"Hole TVD is not below the casing shoe TVD.","")',
           'AA3': '=IF(OR(C13>=C12,C14>=C12),"A pipe OD is not smaller than the hole size.","")',
           'AA4': '=IF(C11-C10<C8-C9,"The open hole is shorter in MD than in TVD. Check the hole and shoe depths.","")',
           'AA5': '=IF(AND(ISNUMBER(H18),H18<20),"Kick tolerance is below 20 bbl. Consider setting casing before drilling ahead.","")',
           'AA6': '=IF((0.052*C5-C16)<=0,"The gas gradient is not below the mud gradient.","")'},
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
    # The third fluid of "mix two or three muds" (B51) counts only when it has a volume (B52).
    cells={'AA1': f'=IF(AND($B$2="ppg",MIN({DENSITIES},IF($B$52>0,$B$51,99))<3),"A density is below 3 with the unit on ppg. Check for SG values.",'
                  f'IF(AND($B$2="SG",MAX({DENSITIES},IF($B$52>0,$B$51,0))>3),"A density is above 3 with the unit on SG. Check for ppg values.",""))'})
