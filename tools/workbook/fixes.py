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
