# DrillCalc

DrillCalc runs the workbook `ALL_IN_1_KILL_SHEET.xlsx` on Android and iPhone. Both phones use the same formulas.
Choose **Day** or **Night** on Home, or use **Auto** to follow the phone. Tap the yellow **Kill sheet** shortcut
to open the variant for the current well. You can still change the variant on the sheet.

* **Find a calculator.** Search for its name, a workbook field, or a rig term such as DD, KMW or TFA. Back
  returns you to the same search. The row under Kill sheet puts your favourites and recent tools first.
* **Move through a long sheet.** Tap **Sections** at the bottom to jump to a heading or return to the top.
  **Share as PDF** takes you to the report row. Tap **Report** there to choose a recipient.
* **Enter kick readings.** Use **Next** to move through SIDPP, SICP, pit gain and the selected SCR pressure.
  Tap **Done** to close the keyboard.

The screenshots below show the previous version. Refresh previews are in the Actions run for `ui-refresh`.

<p>
  <img src="docs/screenshots/50_phone_home.png" width="24%" alt="Home, with the well switcher, favourites and recents">
  <img src="docs/screenshots/51_phone_kill_sheet.png" width="24%" alt="Kill sheet with a warning">
  <img src="docs/screenshots/52_phone_kick_tolerance.png" width="24%" alt="Kick tolerance">
  <img src="docs/screenshots/53_phone_flange.png" width="24%" alt="Flange slide rule chosen by size and rating">
</p>

These four captures came from a phone. The refreshed Essentials renders in [`docs/screenshots`](docs/screenshots)
came from Robolectric. Include `[screenshots]` in a commit message to request new renders. On `ui-refresh`,
download the `screenshots` artifact to inspect them. CI leaves the tracked captures in place on this branch.

## Get the APK

GitHub Actions builds the app on every push (`.github/workflows/android.yml`).

* **Pushes to `main`** publish a GitHub **Release** with `DrillCalc-1.1.<build>.apk` attached. On your phone, open
  `https://github.com/TJ-90/drillcalc/releases/latest`, download the APK and allow "Install unknown apps" when asked.
* **Other branches and pull requests** attach the APK to the workflow run as an artifact (*Actions → run →
  Artifacts*). You need to be signed in to GitHub to download artifacts.

Minimum Android version: 8.0 (API 26).

## What's inside

**Essentials** are the twelve hand-built screens for the INPUT DATA sheet, with charts and animated schematics:
Well & Hole, Well Control, Drill String, Mud Pumps, Kill Rate, Lag & Cycle, Mud Properties, String Weight, Jarring,
Bending Stiffness, Loss Rate and TVD ⇄ MD.

The other sheets are listed by group on the home screen (search finds any of them):

| Group | Calculators |
|---|---|
| Well control | Kill Sheet (Vertical, Deviated, Liner), Kick Tolerance, Volumetric Method, Influx Analysis, FIT / LOT, Fasdrill, Step-down Fasdrill |
| Hydraulics & hole cleaning | Hydraulics, Hole Cleaning, Bits & LCM |
| Mud & losses | Mud Engineering, Gotnia Calc, Pill Spot Calc |
| Cementing | Balanced Cement Plug, Wiper Plug Cementation, Liner Cementation, Liner Cementation (Gotnia), Stab-in Float Collar Cementing |
| Casing & liner | Casing Landing, Casing Hydraulicing Force, Liner Hydraulicing Force |
| Stuck pipe & fishing | Pipe Stretch, String Shot & Back-off, Stuck Pipe Identification, Whipstock, Whipstock Fishing |
| Tools & reference | Directional Wells, TDS Stack Up, Flange Slide Rule, Mud Chemicals |

**Tap a box to edit it.** A link means the value belongs to the well. When you change mud weight, every
calculator that reads it updates. A new well starts with workbook examples except for the kick readings.

* **Kick readings.** Enter SIDPP, SICP, pit gain and SCR pressure for each kick. These values stay in memory
  for the current well. Changing the rate clears the pressures in that row. A shared report can contain the
  readings, and its recipient can save a copy.
* **Saved inputs.** After six hours or a backward clock change, check each value before using the results.
  **Keep values** records the time of that check. Typing in a box never renews an existing check.
  **Reset** explains which shared inputs will change and asks you to confirm.

* **One Kill sheet.** The home screen has a single Kill sheet entry. It opens the vertical, deviated or liner sheet
  that the well data calls for, says why, and lets you switch.
* **Favourites and recents.** The star in a calculator's navigation bar pins it to the top of the home screen; the
  last few you used are listed below.
* **Wells.** Tap the well name on the home screen to keep several wells. Each has its own inputs in every
  calculator.
* **Warnings.** A sheet shows a warning row when its inputs do not make sense: SICP above MAASP, mud weight at the
  LOT value, a kick tolerance under 20 bbl, densities that do not fit the unit chosen. The sentences come from
  cells in the workbook, so Excel shows them too.
* **Pick, don't type.** The flange slide rule is chosen by flange size and then pressure rating.
* **Share as PDF.** *Report* at the bottom of a sheet calculator opens the share sheet with a PDF of its inputs,
  warnings and results, the well name and the time.

Not included: the *Loss monitoring* sheet (left out on purpose) and the well schematic drawing on the stab-in
cementing sheet.

## How the numbers are produced

The app does not re-implement the sheets. `tools/workbook/export.py` exports every sheet's constants and formulas,
and a small Excel-formula engine in `core/` (parser, evaluator, the 55 functions the workbook uses) evaluates them
on the phone. A calculator screen is described by a JSON spec (`core/src/main/resources/.../specs/<id>.json`) that
only says which cells to show and what to call them.

Checks, all run by CI before the APK is built:

* **Every formula cell against the workbook.** `WorkbookParityTest` evaluates all 12,911 formula cells with the
  workbook's saved inputs and compares each with the value stored in the file (relative tolerance 1e-9). Two cells
  are excused because they are `=NOW()`. The stored values are Excel's, except for the cells a workbook fix moved
  (see below): those hold LibreOffice's recalculation until the workbook is next saved from Excel.
* **Formula cells with changed inputs.** `WorkbookScenarioTest` runs eleven sets of changed inputs (S-shaped,
  build-hold and deep horizontal wells, liner in casing, liner in liner, pills with several and with eight string
  components, water-based-mud hydraulics, guard edge cases, fields left blank mid-edit, and a few inputs on every
  other calculator) and compares 2,007 to 4,007 formula cells per set with the workbook recalculated by LibreOffice.
  Across the sets that is 5,318 distinct formula cells on the sheets the app uses. A cell counts only
  where LibreOffice reproduces the value Excel saved with the saved inputs (all but 10 of the workbook's 12,889 formula cells); where LibreOffice and Excel are known to differ, `workbook-scenarios/exceptions.json` says why (it is
  empty today). The sets do not reach every branch of every formula: FIT pumping-record entries, for example, stay
  at their saved values. `python tools/workbook/scenarios.py` regenerates the values (it needs `soffice` locally or
  on `$LO_HOST`).
* **Behaviour once inputs change.** `WorkbookEngineTest` covers edits flowing across sheets, `#DIV/0!` propagation,
  `IFERROR`, text typed into a number cell, blanks, and circular references.
* **Hand-built screens vs the workbook.** `WellDataCellsTest` feeds changed inputs to both the Essentials engine
  and the workbook formulas and requires the same INPUT DATA results. `ExcelParityTest` holds 592 values from the
  workbook recalculated in four scenarios (casing, liner in casing, nested liner, no jar).
* **Every spec.** `tools/sheetspec/validate.py --strict` checks each spec against the sheet: cell types, and that
  the inputs and labelled results it can recognise are either shown or listed in `tools/sheetspec/waivers/` with a
  reason. Recognition is a heuristic (cell fills, a label beside a result, hidden rows and columns skipped), so a
  clean run does not prove that nothing on a sheet was missed. `SheetSpecsTest` loads and evaluates every spec the
  way the app does.

```bash
./gradlew -PcoreOnly :core:test
```

`-PcoreOnly` runs these on a machine without the Android SDK.

### Where the app differs from the workbook

The numbers are the workbook's. The differences are in what is shown and how:

| Workbook | App |
|---|---|
| Negative annular velocity when a pipe OD exceeds the hole or casing ID (`INPUT DATA!I44:J50`) | shown as "—" on the Lag & Cycle screen |
| Jar presence is a YES/NO cell and "below the jar" is rows 49–50 | the Essentials screens take it from where the **Jar** component sits in the drill string; sheets that read INPUT DATA still see the workbook's seven-row table |
| Drill string table has seven rows | the app allows at most seven components |
| Hole Cleaning caliper size holds a link to the bit size and is meant to be typed over | follows the bit size until a caliper size is typed; clearing the box follows it again |
| A cell in error shows `#DIV/0!`, `#VALUE!`, `#N/A` | sheet calculators show the same code in place of the number; the Essentials screens show "—". A circular reference, which Excel reports with a warning, shows `#CIRC!` |
| A result that cannot fill in the workbook itself: the Gotnia base row | not shown; listed with its reason in `tools/sheetspec/waivers/` |
| Duplicates, unlabelled side calculations and schematic drawings | not shown; listed in `tools/sheetspec/waivers/` |
| Unit labels that switch with a setting (Mud Engineering) | rows carry no unit |

### Corrections made to the workbook

The app never corrects a number itself. Mistakes found in the workbook are fixed in the workbook, so Excel and the
phone keep agreeing. `tools/workbook/original/` holds the file as received. `tools/workbook/fixes.py` lists every
correction with the reason and a hand calculation, and `tools/workbook/fix.py` rebuilds `ALL_IN_1_KILL_SHEET.xlsx`
from the two, rewriting only the cells a fix names. It refuses to write when a value moves on a sheet no fix
declared, or when the recalculated value differs from the hand calculation.

| Sheet | Was | Now |
|---|---|---|
| Kick Tolerance | swabbed kick only, read at the shoe, larger of two cases (93.3 bbl with the saved inputs); a depth table that did not vary; a "max kill mud weight" below the mud weight in the hole | kick intensity is an input and the influx height is limited by the open hole. The smallest of three limits is reported, each corrected to bottom-hole pressure: the influx at bottom, with its top at the top of the collars, and with its top at the shoe (12.9 bbl at 0.5 ppg, 60.9 bbl swabbed). Heights are vertical, which is on the safe side while the hole keeps descending |
| Ver KILL SHEET | open hole volume held a space, so two totals were `#VALUE!` | summed like the strokes beside it |
| Ver, Dev and Liner KILL SHEET | step-down schedule stopped before the bit on a long string | the step grows from 100 strokes when the rows would run out |
| FIT CALC | hole volume used a fixed 12.375 in | the size is an input |
| Mud Engg Calc | SG-scale example densities under a ppg unit | the same muds in ppg |
| Liner and Wiper plug cementation | tail slurry in cubic feet typed as 516.53 | follows the tail volume |
| Flange-Slide rule | five part rows read the flange table three columns too far left; ratings mixed `5000` and `"10M"`; the 21 1/4 in 5,000 psi bolt circle read 37 7/8 in beside 885.8 mm | rows match their captions; ratings are psi numbers; the bolt circle is 34 7/8 in |
| Several sheets | no warning for inputs that cannot be right | a cell in column AA holds a sentence when they are not |

Left as received because they may be deliberate: the SPM→GPM factor of 159.59 ÷ 3.78 ≈ 42.22 gal/bbl (the exact
figure is 42, so GPM reads about 0.5 % high), the fixed factors in the FIT expected-pressure curve, and the Gotnia
rows that compare MD with TVD.

### Adding or changing a sheet

```bash
python tools/workbook/export.py
```

```bash
python tools/sheetspec/validate.py --strict --write-index
```

`tools/sheetspec/AUTHORING.md` is the recipe for writing a spec; `tools/workbook/dump.py "Sheet Name"` prints a sheet
row by row.

## Release signing

Android only installs an update over an existing app if both are signed with the same key. Releases are signed
with one permanent key. CI builds the APK unsigned, then a job that does nothing else reads the key from four
repository secrets and signs it. That job refuses to sign when the key it finds is not the one whose fingerprint is
recorded in `app/release-cert.sha256`, and it checks that the finished APK carries that certificate. The job that
builds and tests never sees the key.

| Secret | Value |
|---|---|
| `DRILLCALC_KEYSTORE_BASE64` | the keystore file, base64-encoded |
| `DRILLCALC_KEYSTORE_PASSWORD` | keystore password |
| `DRILLCALC_KEY_ALIAS` | `drillcalc` |
| `DRILLCALC_KEY_PASSWORD` | key password |

The keystore file and its password are kept outside the repository by the owner. GitHub cannot show a secret
again, so that copy is the only one that can be recovered: if it is lost, later versions cannot install over
earlier ones.

Releases up to 1.1.25 were signed with a different key for each build. Uninstall them once before installing a
later version.

Replacing the key breaks updates for everyone who has the app. To do it anyway, create a keystore, set the four
secrets from it, and put the SHA-256 fingerprint that `keytool -list` prints in `app/release-cert.sha256`:

```bash
keytool -genkeypair -keystore drillcalc.jks -storetype PKCS12 -alias drillcalc -keyalg RSA -keysize 4096 -validity 18250
```

## Project layout

```
core/            formula engine, Essentials engine, sheet specs, exported workbook, tests (pure Kotlin)
app/             Android app (Jetpack Compose)
  ui/theme       colours, type scale, theme switch
  ui/components  inset groups, input and result rows, segmented control, switch, stepper, rolling numbers
  ui/viz         well schematic, gauges, charts, weight dial, pump animation
  ui/screens     Essentials screens, and SheetScreen, which renders any sheet spec
tools/workbook   export and inspect the workbook
tools/sheetspec  validate, draft and preview sheet specs
tools/ci         wait for a CI build and install it on a phone over adb
```

The `ui-refresh` build uses `com.drillcalc.app.refresh` and the label **DrillCalc Refresh**. It installs alongside
the release and the usual branch build, **DrillCalc β**. Each app keeps its own wells.
