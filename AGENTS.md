# DrillCalc

Android app (Kotlin, Jetpack Compose) that runs the drilling workbook `ALL_IN_1_KILL_SHEET.xlsx` on a phone. The
numbers come from the workbook's own formulas, evaluated by a formula engine in `core/`. A wrong number is the worst
possible bug: a drilling engineer acts on what the screen shows.

## Architecture

- `core/` — pure Kotlin, no Android imports. Must run on the JVM and on Android.
  - `sheet/` — the Excel-formula engine (`Workbook`, `Calc`, parser, evaluator, functions), `WellDataCells`
    (two-way map between `WellData` and INPUT DATA cells), `SheetInputs` (saved inputs).
  - `spec/` — `SheetSpec` model. One JSON spec per sheet in `core/src/main/resources/com/drillcalc/core/specs/`.
  - `DrillCalc.kt`, `Model.kt` — hand-built engine and `WellData` model for the twelve "Essentials" screens.
  - `core/src/main/resources/com/drillcalc/core/workbook/` — the exported workbook. Generated. Never edit by hand.
- `app/` — Compose UI. `ui/screens/SheetScreen.kt` renders any sheet spec. `ui/components/` holds shared rows and
  input fields. `data/AppViewModel.kt` owns all state.
- `tools/workbook/` — export, dump and scenario scripts. `tools/sheetspec/` — spec validator, drafter, previewer.
  `tools/ci/` — wait for a CI build and drive a phone over adb.
- A sheet calculator is data, not code. To change what a sheet shows, edit its spec. Do not add per-sheet Kotlin.

## Build & Run

- The APK is built by GitHub Actions only (`.github/workflows/android.yml`). Do not install the Android SDK or try
  to build `:app` locally.
- Branch builds use the app id `com.drillcalc.app.dev` and `app/dev.keystore`. Pushes to `main` publish a Release.
- Python tools run from the repo root with the project venv: `.venv/bin/python` (needs `openpyxl`, `pillow`).
- Wait for the CI build of HEAD and install it on the attached phone: `tools/ci/phone.sh`

## Testing

- Run after every change to `core/` or to a spec; do not ask for approval:
  `JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -PcoreOnly :core:test`
- `-PcoreOnly` skips `:app`, so the tests run without the Android SDK.
- `WorkbookParityTest` — every formula cell must equal the value Excel saved in the workbook.
- `WorkbookScenarioTest` — the engine against the workbook recalculated in LibreOffice with changed inputs.
- `WellDataCellsTest` — the Essentials engine and the workbook formulas must agree on INPUT DATA.
- `SheetSpecsTest` — every bundled spec loads and evaluates.
- After editing or adding a spec: `.venv/bin/python tools/sheetspec/validate.py --strict --write-index`
- After editing the validator: `bash tools/sheetspec/tests/run.sh`
- After the workbook file changes: `.venv/bin/python tools/workbook/export.py`, then
  `.venv/bin/python tools/workbook/scenarios.py` (needs `soffice` locally or on `$LO_HOST`), then the core tests.
- `:app` cannot be compiled locally. Push, then read compile errors with `tools/ci/phone.sh`.
- Check UI changes on a real device: `tools/ci/tour.sh <calculator-id> 3 out.png`, and
  `tools/ci/crawl.sh <out-dir>` to open every sheet calculator and report crashes.

## Conventions

- Write a spec by following `tools/sheetspec/AUTHORING.md`. Labels in sentence case, units in the `unit` field,
  oilfield acronyms in capitals.
- Blue input boxes mean "editable". Results are plain text. Keep that distinction in any new component.
- Commit one sheet spec per commit so a single sheet can be reverted.
- Commit subject in the imperative, describing what changed for the user. No type prefixes.

## Guardrails

- Never change a formula's result to "fix" the workbook. The app reproduces the workbook exactly, including its
  quirks (for example the 42.22 gal/bbl factor in `INPUT DATA!U32`). Report workbook errors instead.
- Never loosen `WorkbookParityTest` or `WorkbookScenarioTest`: no tolerance changes, no skipped cells. A cell that
  cannot match needs an entry with a specific reason in the test's exceptions file.
- Never edit files under `workbook/`, `workbook-expected/` or `workbook-scenarios/` by hand. Regenerate them.
- Never drop an input or result from a spec to pass validation. Show it, or add a waiver with a real reason in
  `tools/sheetspec/waivers/<id>.txt`.
- Do not add dependencies to `core/`. Do not use Android APIs in `core/`.
- Engine changes need a test in `WorkbookEngineTest` that asserts the value Excel would give, derived from Excel's
  documented behaviour, not from the engine's own output.
- `WellData` is persisted as JSON on users' phones. New fields need defaults; do not rename or remove fields.
- Do not commit a release keystore or any secret. `app/dev.keystore` is the only key in the repository, and it only
  signs the `.dev` app id.
- Do not push to `main` unless asked. Every push to `main` publishes a public Release.
