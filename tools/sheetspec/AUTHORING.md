# Authoring a sheet spec

A spec turns one workbook sheet into one calculator screen. The numbers come from the workbook's own formulas.
You only choose which cells to show, in what order, and what to call them. Gold example:
`core/src/main/resources/com/drillcalc/core/specs/kick-tolerance.json`. Schema (source of truth):
`core/src/main/kotlin/com/drillcalc/core/spec/SheetSpec.kt`.

Use `.venv/bin/python` from the repo root. Specs live in `core/src/main/resources/com/drillcalc/core/specs/<id>.json`.
Write only your own spec (and optional waiver file). Never edit `index.json`, the workbook exports, or other specs.

## Workflow

1. `python tools/workbook/dump.py "Sheet Name"` : read the sheet row by row. Tags: `"text"` label, `#12.5` constant,
   `=formula => value`. Note the layout, hidden rows/columns, merged headers, dropdowns.
2. `python tools/sheetspec/draft.py "Sheet Name" --group "Well control" > <id>.json` : heuristic first draft.
   Treat it as typing help only. Expect wrong sections, `Cell X9` labels, and stray helper cells.
3. Edit the draft into the final spec. Set `id` = file name stem (kebab-case), `title`, `blurb`, `group`, `icon`, `tint`.
4. `python tools/sheetspec/validate.py --strict <path>` : fix every line until exit 0.
5. `python tools/sheetspec/preview.py <path>` : read the screen as the user will. Fix anything an engineer would
   find odd (order, names, units, rounding, a value that is obviously wrong).

Done = `validate.py --strict <spec>` exits 0 AND the preview reads right. Do not report done on a draft.

## Schema in brief

Item `type` is the discriminator: `in`, `out`, `link`, `table`, `note`, `chart`, `check`, `pick`, `plug`, `bore`, `figure`.
Unknown keys are errors.
- `in` {cell, label, unit?, kind?, choices?, hint?, well?} : user-typed. The cell must be a constant, blank, or a formula
  with no cell references (`=(10*93)+(7*93)`). kind: number (default) | text | choice | datetime.
  `choice` needs `choices`, and a text value in the workbook must be one of them. Use it where the sheet has a dropdown.
  `well` names the INPUT DATA cell that holds the same quantity for the whole well, in the same unit (`"well": "D9"`
  on a casing shoe MD). The screen then offers the well's value; it is written only when the user takes it. Use it
  only where the meaning is the same beyond doubt: the hole size, the current mud weight, hole MD and TVD, the
  LOT / FIT value, the YP, and the innermost string's OD, ID and shoe where the sheet's "previous casing" can only be
  that string. Never across units (the validator's `WELL_UNITS` table holds each cell's), and never for a string the
  well does not hold (the liner about to be run). When in doubt, leave it out: FIT Calc's mud weight has no `well`
  because the well holds two mud weights.
- `out` {cell, label, unit?, dp?, strong?, hint?} : a formula cell.
- `link` {cell, label, unit?, dp?, override?} : a cell that is exactly `='Other Sheet'!D15`. Anything else is `out`.
  `override: true` when the sheet means the cell to be typed over (a measured value replacing the nominal one).
- `table` {columns[{col, head, unit?, dp?, kind?, choices?}], firstRow, lastRow, layout?, grow?, titleColumn?, readOnly?}
  Column `kind: "label"` = that column's constants are row names (step numbers, item names): shown as text, not editable.
  `trim: true` = hide trailing rows whose cells are all empty (schedules whose formulas run out before the last row).
  `readOnly: true` = a reference table (constants shown as plain text, nothing editable). Column `kind: "text"` for text columns.
- `note` {text}, `chart` {x, series[{range, label}], xLabel?, yLabel?} (x and series ranges the same length).
- `check` {cell, level?} : a warning. The cell is a formula that gives a sentence when the inputs do not make sense
  and `""` otherwise; the row shows only then. `level` is `warn` (default) or `stop`. Warning formulas live in the
  workbook (column AA, added through `tools/workbook/fixes.py`), so Excel shows them too.
- `pick` {cell, label, value, by[{label, range, unit?}]} : an input chosen from a table instead of typed. `value` is
  the column whose entry goes in the cell; each `by` column is one picker, narrowing the rows left by the ones
  before it. All ranges the same length; `Sheet!A2:A66` names another sheet.
- `tone` on an `out` or the hero {cell?, good?, warn?, bad?} : colours the result green, amber or red by a verdict the
  workbook already gives. Each list holds what the judged cell reads as: the start of its text (`"POOR"` fits
  `POOR - INCREASE GPM`), a comparison for a number (`">0"`, `"<=1.2"`), or `"*"` for any other text. `cell` names
  the cell judged when it is not the result's own (a ratio coloured by the status cell beside it). Never invent a
  threshold: use a verdict formula, a rule from the sheet's conditional formatting, or a `check` cell. Green means
  the workbook says good, not that nothing was flagged.
- `detail: true` on an `in`, `out` or `link` : working (a capacity, a buoyancy factor, a conversion constant). It
  folds behind "Show working" at the foot of its card. On a section, the whole section folds to a row with its
  title (a table of capacities, a reference table). Keep what the engineer acts on or checks against the rig:
  volumes to pump, strokes, pressures, depths, times, verdicts. A `detail` section needs a title and holds no `check`.
- `when` on a section {cell, is[]} : the section shows only while the cell reads as one of the entries (written as
  tone entries are). For a sheet that works several cases side by side and marks one `VALID`.
- `plug` {shoe, bottom, top, topPipeIn} : a drawing of a balanced cement plug from four depth cells: the casing
  shoe, the plug's base, its top with the pipe out and its top with the pipe in.
- `bore` {bottom, shoe?{label, depth}, string?{label, bottom, top?}, fluids[{label, kind, bottom, top|length, where?,
  callout?}], marks?[{label, depth}], unit?, fromShoe?} : a drawing of the hole and the fluids standing in it. Every address is a
  cell holding a depth, all MD or all TVD. `kind`: lead tail cement spacer pill influx. `where`: annulus (default),
  string, hole. Give a fluid its `top`, or its `length` where the sheet gives a height. `callout: false` leaves a fluid
  unnamed beside the drawing and out of its key (a shoe track whose top is already a mark): give it the `kind` of a
  fluid that is named, or its colour has no key. `fromShoe: true` draws from the casing shoe
  down however far above the fluids it is: use it when the point is how short a column is against the open hole (an
  influx). Put the drawing in a section of its own with a title that says exactly what is drawn, and say in the footer
  which depths it uses.
- `figure` {name} : the sheet's own drawing, where its author drew one out of lines and letters (a cross-section with a
  letter on each dimension). Export it with `.venv/bin/python tools/workbook/figures.py` after adding the sheet to its
  `FIGURES` table; `--png DIR` renders it to look at. Never redraw or relabel it. Put it first in the section whose
  rows it explains, and name those rows by the figure's letters ("Dimension A").
- `hero` is one `out` item, shown large at the top. It needs a numeric saved value. Omit `"type"` inside hero.
- `key` (top level): the results to read first, as a list of `out` cells from the sections below, in the order to
  show them. They appear under the hero before any input, and at the head of the report. At most 6 on screen at
  once; list a result once per case where the sheet has `when` sections. Choose what the engineer acts on: volumes to
  pump, strokes, pressures, sacks, times, verdicts. Not the hero, and not working.
- Cells are A1 addresses on `sheet`. `"Other Sheet!B7"` addresses another sheet.
- `dp` = decimals shown. Take it from the sheet's number format (`[0.00]` in the dump = 2). Default 2.
- `group` is one of: Well control, Hydraulics & hole cleaning, Mud & losses, Cementing, Casing & liner,
  Stuck pipe & fishing, Tools & reference. `tint`: red orange yellow green mint teal cyan blue indigo purple pink brown gray.
- `notes` (top level): guidance text from the sheet, shown behind the info button.

## Labels, units, names

- Sentence case: "Current mud weight", not "CURRENT MUD WT" or "Current Mud Weight".
- Oilfield acronyms stay upper: MD TVD OD ID DP DC HWDP BHA ECD MW PV YP SPM GPM KRP ICP FCP SIDPP SICP MAASP LOT FIT
  TOC BOP OH CH PPF TFA HSI WOB RPM ROP LCM OBM WBM.
- Units go in `unit`, never in the label: `{"label": "Hole TVD", "unit": "ft"}`, not "Hole TVD (ft)".
  Short symbols: ft, in, ppg, psi, bbl, bbl/ft, psi/ft, gpm, klbs.
- Labels at most 32 characters, plain words, no trailing colon, no abbreviations a rig hand would not use.
  Spell out "csg" -> "casing", "pr" -> "pressure", "ht" -> "height". Put detail in `hint` (short).
- The same quantity keeps the same name everywhere ("Mud weight", never "MW" on one screen and "Mud density" on another).
- `blurb`: one line, at most 70 characters, says what question the screen answers.

## Section design

- Order follows how an engineer fills the sheet: inputs first, grouped by meaning (well data, fluid, pumps...),
  then results, then tables and charts. Do not copy a sheet's side-by-side layout; read it left block, then right block.
- One section = one idea, 3 to 12 rows. Title in sentence case, no "(INPUT)" or "CALCULATED VALUES" boilerplate.
- The headline answer is the `hero` (not repeated as an `out`). Mark one or two key results `strong`.
- `link` values (repeated from another sheet) go with the inputs they relate to, usually first, with a `footer`
  saying where they come from.
- `table`: a block of rows with the same formulas or the same kind of entry. Use `grid` (columns side by side) for
  up to about 5 narrow columns, `cards` (one card per row, set `titleColumn`) for wide rows or rows with a name
  column. Use `grow: true` for entry lists the user extends (survey stations, tubular joints): shows data rows plus one empty.
  A table column with no non-blank cell in its row range is an error.
- `chart`: only when the sheet has a chart or a table whose shape matters (curve vs depth). Ranges must be equal length.
- Merge near-duplicate rows (same value in ft, in, m) into one row in the unit the engineer uses, unless the sheet
  exists to convert units.

## Coverage and waivers

`validate.py` warns about every user-changeable constant that formulas use but you did not show ("unlisted input")
and every labelled terminal result you did not show ("unlisted result"). `--strict` makes these errors.
Show them. Only when a cell truly should not appear (a legacy duplicate, an unused scratch value, a result that is
a pure intermediate) waive it: create `tools/sheetspec/waivers/<id>.txt`, lines `ADDR reason` (ADDR may be a range
like `B30:F60`). A waiver needs a real reason. Hidden rows/columns and white-on-white helper cells are skipped automatically.

## Do not

- Invent cells, labels with no basis in the sheet, or numbers. Every `cell` must exist; every label comes from the sheet.
- Show hidden helper columns, or cells the sheet marks as scratch.
- Drop an input because it is awkward. Show it or waive it with a reason.
- Change the workbook, other specs, `SheetSpec.kt`, `index.json`, or app code.
- Put a formula with references under `in`, a constant under `out`, or a non-reference under `link`.
- Write numbers into labels or hints that would go stale when inputs change.
- Leave `TODO`, `Cell X9`, or draft placeholders.

## Report back

Spec path, `validate.py --strict` last line, waiver count with reasons, and anything odd in the sheet (formula that
looks wrong, input no formula uses, saved value that looks off). Do not fix the workbook.
