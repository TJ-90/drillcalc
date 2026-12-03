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
