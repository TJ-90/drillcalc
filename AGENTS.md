# DrillCalc

Android and iPhone app (Kotlin, Compose Multiplatform) that runs the drilling workbook `ALL_IN_1_KILL_SHEET.xlsx` on
a phone. The numbers come from the workbook's own formulas, evaluated by a formula engine in `core/`. Both phones run
the same engine and the same screens. A wrong number is the worst
possible bug: a drilling engineer acts on what the screen shows.

## Architecture

- `core/` — Kotlin Multiplatform (JVM for Android, and iOS). `src/main` and `src/test` are the common source sets;
  the few platform pieces (resource reading, the clock, a lock) are in `src/jvmMain` and `src/iosMain`. Numbers are
  written by the engine's own code (`Dec`, `NumberFormat`, `DoubleText`), never by the platform's `toString`, so both
  phones write the same text.
  - `sheet/` — the Excel-formula engine (`Workbook`, `Calc`, parser, evaluator, functions), `WellDataCells`
    (two-way map between `WellData` and INPUT DATA cells), `SheetInputs` (saved inputs).
  - `spec/` — `SheetSpec` model. One JSON spec per sheet in `core/src/main/resources/com/drillcalc/core/specs/`.
    `Picks` resolves a `pick` item to a table row. `Reports.build` turns a spec and its cells into a `Report`,
    the text a sheet screen shows in reading order. `ToneRule`, `Condition`, `PlugScene` and `BoreScene` decide a
    result's colour, whether a section applies, and what the plug and hole drawings show. `SheetSpec.keyResults`
    gives the rows a screen shows first; `WellFill` lists the inputs that differ from the well's own value.
  - `DrillCalc.kt`, `Model.kt` — hand-built engine and `WellData` model for the twelve "Essentials" screens.
  - `KillSheet.kt` — `KillSheet.pick` (which kill sheet a well needs), `Families` (sheets that share one home
    entry, and which of them opens) and `HomeEntries` (favourites, recents, the sheet each family was last open on).
  - `Wells.kt` holds the well model and the compatible `WellsJson` codec. Use `PhoneWells.kt` for device storage.
    `ScreenInputs.kt` defines which fields Reset affects and how `ScreenChecks` tracks the last check.
  - `NumberInput.kt` — how typed and pasted numbers are read. Every number field calls `NumberInput.edit`.
  - `core/src/main/resources/com/drillcalc/core/workbook/` — the exported workbook. Generated. Never edit by hand.
  - `core/src/main/resources/com/drillcalc/core/figures/` — drawings the workbook's author made on a sheet, exported
    by `tools/workbook/figures.py` (`Figure`, shown by a `figure` item). Generated. Never edit by hand.
- `ui/` — the screens and their state, shared by both phones (`ui/src/commonMain`, packages `com.drillcalc.app.*`).
  `ui/screens/SheetScreen.kt` renders any sheet spec. `ui/screens/FamilyScreen.kt` wraps
  it for each of the five families of sheets in `Families` (the three kill sheets are one). `ui/screens/WellsSheet.kt`
  switches, adds, renames and deletes wells. `share/ReportPdf.kt` (androidMain) and `share/ReportPdf.ios.kt`
  (iosMain) each draw a `Report` as an A4 PDF; a change to the page layout is made in both.
  `ui/viz/PlugDiagram.kt` draws a `PlugScene`, `ui/viz/BoreDiagram.kt` a `BoreScene` and `ui/viz/FigureView.kt` a
  `Figure`.
  `ui/components/` holds shared rows and input fields. `data/AppViewModel.kt` owns live well data and saved
  preferences. `DrillCalcApp.kt` handles navigation and retains Home's search and filter when a calculator opens.
  `HomeSearch.kt` indexes calculator names, rig terms and workbook labels. `SheetSections.kt` locates visible
  headings on the current sheet. Its report shortcut scrolls to the report row without starting a share.
  What differs by phone is one seam each, with an Android and an iPhone side: `KeyValueStore` (SharedPreferences,
  NSUserDefaults), `rememberHaptics`, `rememberReportSharer`, `PlatformBackHandler`, and `NumberKeyBar` (minus,
  Next and Done on the iPhone's number pad).
- `app/` — Android packaging only: `MainActivity`, manifest, resources, signing and versioning.
- `iosApp/` — iPhone packaging only: `project.yml` (XcodeGen; the Xcode project is generated in CI, not committed),
  the Swift host that supplies the PDF share sheet to `MainViewController`, `Info.plist` and the icon (made by `tools/ios/icon.py` from the
  Android launcher icon).
- `tools/workbook/` — `fixes.py` (the corrections made to the workbook) and `fix.py` (applies them), plus the
  export, dump and scenario scripts. `original/` holds the workbook as received. `tools/sheetspec/` — spec
  validator, drafter, previewer. `tools/ci/` — wait for a CI build, drive a phone over adb, measure frame times.
- A sheet calculator is data, not code. To change what a sheet shows, edit its spec. Do not add per-sheet Kotlin.
- The *Loss monitoring* sheet is left out on purpose. Do not add a spec for it unless asked.

## Build & Run

- The APK and the iPhone app are built by GitHub Actions only (`.github/workflows/android.yml`). Do not install the
  Android SDK or Xcode, or try to build `:app`, `:ui` or the iOS targets locally.
- The iPhone app is built unsigned (job `ios-app`, artifact `ios-unsigned-ipa`) and carries the APK's version,
  `1.1.<run number>`. The owner installs it with their own Apple ID (Sideloadly or AltStore); there is no Apple
  developer account and no signing secret. Job `ios-engine` runs the engine's tests on an iPhone simulator.
- Check `app/build.gradle.kts` and the Actions ref before installing. The three Android apps have separate data.

  | Build | Android package |
  | --- | --- |
  | Release from `main` or a version tag | `com.drillcalc.app` |
  | Push to `ui-refresh` or Android debug build | `com.drillcalc.app.refresh` |
  | Other development builds, including pull request refs | `com.drillcalc.app.dev` |

  For refresh testing, install only the signed `DrillCalc-1.1.<run number>` artifact from the intended commit.
  Verify that the package check in CI passed for `com.drillcalc.app.refresh`. Never replace, uninstall or clear
  the release or development app during refresh testing. The iPhone `.ipa` is a separate Actions artifact.
- Do not push to `main` while a build of `main` is running: a newer push cancels the running build, and the Release
  it would have published is never made.
- Releases are signed with the permanent key in the `DRILLCALC_KEYSTORE_*` secrets, by a CI job that does nothing
  else. CI fails when that key or the finished APK does not match `app/release-cert.sha256`. Never change that file
  or those secrets unless the owner asks: a different key stops every installed copy from updating. 1.1.41 is the
  first release signed with it. Releases up to 1.1.25 used other keys and must be uninstalled once.
- Python tools run from the repo root with the project venv: `.venv/bin/python` (needs `openpyxl`, `pillow`).
- `tools/ci/phone.sh [ref]` waits for the build and installs its signed APK with `adb install -r`. It defaults
  to HEAD. Pass the tested commit explicitly if HEAD is a screenshot-only commit with `[skip ci]`.
  The helper does not check the package or select a device. Verify the ref and attached device first.
- `tour.sh`, `crawl.sh` and `frames.sh` default to the development app. For a refresh test session, run
  `export PKG=com.drillcalc.app.refresh` before using them. This variable does not change which APK
  `phone.sh` installs. With multiple devices, target the intended serial explicitly with `adb -s`.
- The tools in `tools/ci/` reach the phone over ssh on `$PHONE_HOST`, and the scenario tool reaches LibreOffice on
  `$LO_HOST`. Neither host is in the repository, which is public: set them, or put them in `tools/ci/local.env`
  (ignored by git).

## Testing

- Run after every change to `core/` or to a spec; do not ask for approval:
  `JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -PcoreOnly :core:test`
- `-PcoreOnly` skips `:app` and `:ui`, so the tests run without the Android SDK. `:core:test` runs the JVM tests and
  takes no filter; to run some, use `:core:jvmTest --tests '<class>'`.
- The same tests run on an iPhone simulator in CI (job `ios-engine`, `:core:iosSimulatorArm64Test`). Do not run the
  iOS targets locally: there is no Xcode here, and Kotlin/Native's toolchain needs several GB of disk.
- `WorkbookParityTest` — every formula cell must equal the value saved in the workbook (Excel's, or
  LibreOffice's for a cell a fix moved until the workbook is next saved from Excel).
- `WorkbookScenarioTest` — the engine against the workbook recalculated in LibreOffice with eleven sets of changed
  inputs.
- `GoldenReplayTest` (iPhone simulator, CI) — every report, number routine and saved well must give exactly what the
  JVM wrote for the same cases, and every formula cell what it gave within WorkbookParityTest's tolerance
  (`core/src/golden`; libm and raw-bit differences are reported, not failed); write the JVM's answers locally with
  `JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -PcoreOnly :core:writeGolden` (into `core/build/golden`).
- `DecMatchesBigDecimalTest`, `FormatMatchesJavaTest`, `DoubleTextMatchesJavaTest` (JVM only) — the engine's own
  number code against the Java it replaced (`BigDecimal`, `String.format`, `java.time`, `Double.toString`), over
  millions of fixed-seed values. The old code is kept verbatim in `core/src/jvmTest/.../oracle/Oracles.kt` as the
  reference; a mismatch is a bug in the engine's code, never in the reference.
- `SavedNumbersTest` (JVM only) — every double a well saves is written by `DoubleText`, and saved wells read back
  exactly.
- `WellDataCellsTest` — the Essentials engine and the workbook formulas must agree on INPUT DATA.
- `SheetSpecsTest` — every bundled spec loads and evaluates; the balanced plug shows only the case the workbook
  marks valid.
- `ToneTest`, `PlugSceneTest` — result colours, sections shown for one case, folded working, and what the plug
  drawing shows at each step.
- `KeyResultsTest`, `WellFillTest`, `BoreSceneTest` — the rows a screen shows first, the inputs offered the well's
  value, and what the hole drawing shows and names.
- `FigureTest` — a figure exported from the workbook carries every letter the sheet gives a value for.
- After the workbook's drawing on a sheet changes, or to add one: `.venv/bin/python tools/workbook/figures.py`
  (`--png <dir>` renders it to look at).
- `CheckTest`, `PicksTest`, `ReportTest` — the warnings a sheet raises, the row a `pick` writes, and the report
  a sheet prints.
- `KillSheetTest` — the kill sheet chosen for a well, the families of sheets, and favourites and recents.
  `WellsTest` — saved wells, their JSON, and saved text that cannot be read. `aWellIsSavedAsEarlierVersionsSavedIt`
  pins the exact text earlier versions saved; it runs on both phones.
- `NumberInputTest` — typed keys, pasted text and the grouped text a box shows at rest.
- `PhoneWellsTest` covers redaction, migration, invalid choices, failed reads, reset scope and check times.
  `AppViewModelTest` and `HomeSearchTest` run with the shared UI tests in the iPhone job.
- For UI changes, include `[screenshots]` in the head commit message on a push. The Android render job runs
  `:app:testDebugUnitTest --tests "*Screenshot*"`, including `NavigationScreenshotTest`, `KickEntryScreenshotTest`
  and `SheetSectionsScreenshotTest`. Check the job result even when the `screenshots` artifact exists.
  CI can upload partial renders after a failure. On `ui-refresh` it never commits the captures automatically.
  Inspect Day and Night, compare the Home flow frames, and update only reviewed baselines in `docs/screenshots`.
  Keep the original phone captures separate from Robolectric renders.
- On Android, double-tap the Kill sheet shortcut and check that no field gains focus. Verify that Back
  restores a search, Sections reaches the requested heading, and the PDF shortcut leaves sharing to the user.
  Enter all four kick readings with Next and Done, including zero pit gain. Verify results appear without
  reopening, disappear on clearing a reading and update on replacement. Restart and confirm the fields are blank.
- CI runs the core tests, `validate.py --strict` and the validator's own tests before it builds the APK. On a macOS
  runner it runs the engine tests and `GoldenReplayTest` on an iPhone simulator, then builds the iPhone app, renders
  three reports to PDF and screenshots the app (artifacts `ios-screenshots`, `ios-report-pages`).
- After editing or adding a spec: `.venv/bin/python tools/sheetspec/validate.py --strict --write-index`
- After editing the validator: `bash tools/sheetspec/tests/run.sh`
- After changing `tools/workbook/fixes.py`: `.venv/bin/python tools/workbook/fix.py` (it runs the export), then
  `.venv/bin/python tools/workbook/scenarios.py`, then the core tests. Both need `soffice` locally or on
  `$LO_HOST`, and must not run at the same time.
- To check a rebuilt workbook in Excel on a Mac: `open -a "Microsoft Excel" <a copy>`, then script it with
  `osascript` (Excel ignores scripts while only its start window is open). Compare, do not adopt: an Excel without
  LET saves `#NAME?` into `Ver KILL SHEET!P35:R35`.
- A change to a well control calculation (kick tolerance, kill sheets) needs a hand calculation in `fixes.py` and
  an independent review of the method before it reaches `main`. Kick tolerance took three review passes.
- After the owner saves the workbook from Excel: copy it to `tools/workbook/original/` only if they changed it on
  purpose; otherwise run `.venv/bin/python tools/workbook/export.py` to take Excel's recalculated values.
- After adding or editing a scenario in `tools/workbook/scenarios.py`: run it and commit the regenerated
  `workbook-scenarios/` files in the same commit. A scenario that is defined but not in `index.json` is not tested.
- `:app`, `:ui` and the iPhone app cannot be compiled locally. Push, then read compile errors with
  `tools/ci/phone.sh` or `gh run view <run-id> --log-failed`.
- Check UI changes on both phones. Android, on the owner's phone: `tools/ci/tour.sh <calculator-id> 3 out.png`, and
  `tools/ci/crawl.sh <out-dir>` to open every sheet calculator and report crashes. iPhone: download and look at the
  run's `ios-screenshots` (Home light and dark, dark by the app's own setting, three calculators, a saved well); to
  screenshot another calculator, add a `shot <name> <seconds> -open <calculator-id>` line to job `ios-app`. Haptics, the
  share sheet, the number key bar and saving on background need a real iPhone.
- After a change to a screen that scrolls, measure it before and after: `tools/ci/frames.sh home` and
  `tools/ci/frames.sh <calculator-id>`. The owner's phone runs at 120 Hz, so a frame has 8.3 ms.

## Conventions

- Write a spec by following `tools/sheetspec/AUTHORING.md`. Labels in sentence case, units in the `unit` field,
  oilfield acronyms in capitals.
- Use `Theme.kt` and the shared controls for Auto, Day and Night. Use Barlow Semi Condensed for titles,
  controls and tabular numbers, and system type for labels and prose. Reserve hi-vis yellow for fills and
  focus accents. Use the theme's readable action colour for text.
- Give editable fields at least 48 dp of height, a label above and units inside the box. Keep select-all on
  focus, decimal entry and keyboard visibility. Use highlighted tiles for key results and keep details readable.
  Use `Hint` for missing inputs and `WarningBox` for warnings and errors.
- Preserve existing motion, especially the moving mud in `WellboreSchematic`. Respect the system motion setting.
  Keep touches that start during the Home transition from focusing a field on the incoming calculator.
- A cell in error shows its Excel code (`#DIV/0!`), not a dash. Show a unit only beside a number.
- A `link` cell that the sheet means to be typed over takes `"override": true` in its spec.
- A warning is a workbook cell, not app logic: add a formula in column AA through `tools/workbook/fixes.py` that
  gives a sentence or `""`, and show it with a `check` item. Use `"level": "stop"` only for a well control hazard.
- An input that is a row of a table is a `pick` item (flange by size, then rating), not a typed row number.
- A result is coloured by a `tone`, which only maps a verdict the workbook gives (a formula's text, a rule from
  its conditional formatting, a `check` cell) to green, amber or red. Never put a threshold in a spec or in app code.
- Working (capacities, conversion constants) is marked `"detail": true` and folds behind "Show working". Never fold
  a value the engineer acts on, and never fold anything on a kill sheet except its intermediate tables. The buoyancy
  factor is not working: the owner reads it, so it shows wherever a sheet has one, and beside the mud weight on Home,
  Well & Hole and Mud Properties.
- A new well starts with workbook examples and blank kick readings. Confirm Reset using the concrete calculator
  ID and `ScreenInputs.description`. Reset only the fields that calculator owns, explain shared effects and
  preserve other wells. Confirm drill string removals. Keep Undo for taking a well's values on a sheet.
- A sheet's letters need its figure. Where the sheet's author drew one (the flange cross-section), show that drawing
  with a `figure` item, exported from the workbook, and name the rows by its letters. Never redraw it. The report
  prints it too: rows lettered A to K mean nothing without it.
- A sheet that works several cases side by side shows one: give each case's section a `when` on the cell the
  workbook marks `VALID`.
- Sheets that do one job for different cases are one home entry, a family in `Families` (`core/`). The kill sheet
  opens on the variant `KillSheet.pick` chooses from the well data; the others open on the variant last used.
- Rank search results separately from choosing a family variant. A named variant takes precedence.
  Shared terms such as SCR pressure follow the well's kill sheet. Prefer exact field labels in subtitles.
- A spec's `key` lists results shown under the headline. On kill sheets, keep kick entry first. Only offer
  sections that are currently visible and applicable. Recalculate jump positions after layout changes.
- Well data is entered once: an input that is also well data names its INPUT DATA cell with `well`, and the screen
  offers the well's value. Never write it without the user asking: a sheet filled in yesterday must read the same.
- A drawing (`plug`, `bore`) names only depths the sheet gives. It chooses the stretch of hole to draw, nothing else.
  Its title and footer say exactly what is drawn: a drawing of one limit is not "the kick tolerance".
- Scrolling must hold 120 Hz. Three rules, each from a measured fault:
  - Never read a scroll position while composing. Read it in a `graphicsLayer` or draw lambda, or through
    `derivedStateOf` when something appears or goes. Read in composition, every pixel scrolled recomposes the screen.
  - A list row is its own lazy item. A group of rows built as one item is composed whole in one frame.
  - A modifier or layer that only an animation needs exists only around that animation: one Home entry carries the
    shared-element modifiers (`LocalSharedEntry`), and a number's digits get their rolling layers only while it
    changes.
- The PDF report holds what the screen shows and nothing else. Change what it says in `Reports.build`, which is
  tested; `ReportPdf` only draws. The page layout is drawn twice, by `ReportPdf.kt` (Android) and `ReportPdf.ios.kt`
  (iPhone): change both, and look at the `ios-report-pages` the CI run renders.
- A screen change goes in `ui/src/commonMain` and reaches both phones. Something only one phone can do goes behind
  a seam (an `expect` with an Android and an iPhone side, or a composition local that only one phone provides, as
  `NumberKeyBar` does); never add `android.*` or `platform.*` imports to common code.
- Numbers become text only through the engine's code: `NumberFormat`, `generalText`, `fmt*` in
  `ui/components/Format.kt`, and `DoubleText` for anything saved. Never through `Double.toString`, `"$x"` or
  `JsonPrimitive(aDouble)`: Kotlin/Native's `toString` drops digits (2^64 is written `1.844674407370955E19`, which
  reads back as another number).
- Commit one sheet spec per commit so a single sheet can be reverted.
- Commit subject in the imperative, describing what changed for the user. No type prefixes.

## Guardrails

- The app shows what the workbook's formulas give. Never correct a number in app code or in a spec. A mistake in
  the workbook is fixed in the workbook: add an entry to `tools/workbook/fixes.py` with a hand calculation in
  `expect`, then run `.venv/bin/python tools/workbook/fix.py`. It rebuilds `ALL_IN_1_KILL_SHEET.xlsx` from
  `tools/workbook/original/` (the workbook as received; never edit it) and refuses to write when a value moves
  on a sheet no fix declares or an expectation is missed.
- Never edit `ALL_IN_1_KILL_SHEET.xlsx` by hand or with openpyxl (it drops the charts). Use only functions the
  engine has in a fix; `WorkbookParityTest` fails on any other.
- Do not fix what the owner has not agreed to. Still as received by choice: the 42.22 gal/bbl factor in
  `INPUT DATA!U32`, the fixed factors in the FIT expected-pressure curve, the Gotnia rows that compare MD with TVD.
- An input the owner typed as arithmetic (the stab-in top of cement) stays an input. Making it a formula would
  stop the app from letting the user type over it.
- Two results rest on assumptions the owner has not yet confirmed. Kick tolerance uses a single gas bubble,
  vertical heights and a casing annulus at least as wide as the open hole (notes B37 to B44 on the sheet). The
  flange part-number columns were matched to their captions from the table itself, not from a Cameron catalogue.
  Do not describe either as verified.
- Never loosen `WorkbookParityTest` or `WorkbookScenarioTest`: no tolerance changes, no skipped cells. A cell that
  cannot match needs an entry with a specific reason in the test's exceptions file.
- Never edit files under `workbook/`, `workbook-expected/` or `workbook-scenarios/` by hand. Regenerate them.
- Never drop an input or result from a spec to pass validation. Show it, or add a waiver with a real reason in
  `tools/sheetspec/waivers/<id>.txt`.
- A `hint`, `footer` or note in a spec is a claim about the workbook. Check it against the exported formulas in
  `workbook/<sheet>.json` before writing it. A false note misleads as much as a wrong number.
- Do not change `NumberInput` without a test for the new case. Two rules must keep holding: the grouped text a
  box shows at rest (`6,892`) reads back as the same number, and a key that cannot extend the number changes
  nothing (a comma typed after `10.5` leaves `10.5`).
- Do not add dependencies to `core/`. Common code (`core/src/main`, `ui/src/commonMain`) uses no Android, Java or
  Apple API; platform code lives in `jvmMain`, `androidMain` or `iosMain`, behind a seam.
- The iPhone and Android must show the same text for the same well. `GoldenReplayTest` holds that on every CI run;
  never loosen it. Apple's maths library differs from Java's in the last bits of `pow`, `sin`, `cos`, `tan` and
  `log`; the test reports those differences and fails only on what a user sees or saves. Engine-owned maths is the
  owner's decision, not yet taken.
- Engine changes need a test in `WorkbookEngineTest` that asserts the value Excel would give, derived from Excel's
  documented behaviour, not from the engine's own output.
- Keep `wells_v1` compatible across SharedPreferences and NSUserDefaults. Give new fields defaults and preserve
  existing names. Read through `PhoneWells.read` and save through `PhoneWells.encode`. If loading fails, block
  well saves for that session. Never overwrite unreadable data with an empty or partial list. Validate saved
  choices before evaluation. The legacy keys supply Well 1 only when `wells_v1` is absent.
- SIDPP, SICP, pit gain and all SCR pressures stay in memory per well. Redact them from every saved well,
  including sheet aliases, readable legacy keys and `wells_v1_unreadable`. Never copy them to a new well.
  Keep SCR rates. A rate change invalidates all three pressures in that row. Production PDF sharing uses
  memory on both platforms. Do not cache a report containing kick readings on disk.
- Use `AppViewModel.reading` and `setReading` to distinguish an entered zero from a missing reading. Keep
  the entry order SIDPP, SICP, pit gain, then selected SCR pressure. Match live results against the current
  readings and pump selection. Withhold dependent pressures, schedules and PDF actions while incomplete.
- Track `checkedAt` by well and concrete calculator ID. Set it on entry creation or **Keep values** only.
  Edits never advance it. Flag undated saved values, future timestamps and ages over six hours. Recheck on
  entry, resume and every 60 seconds. Reset removes that calculator's check time.
- Favourites and recents (`favourites_v1`, `recents_v1`) are saved as calculator ids. Do not rename a spec id or
  a home entry id: the saved star is dropped without a message.
- Do not commit a release keystore or any secret. `app/dev.keystore` is the only key in the repository.
- Do not push to `main` unless asked. Every push to `main` publishes a public Release.
- The repository and its build logs are public. `tools/ci/check-repo.py` runs in CI and holds these rules, each a
  fault found in a security audit: every action is pinned to a commit; the workflow's default token is read-only
  (a job that publishes or pushes asks for `contents: write` itself); a secret is named inside the one job that
  needs it, never workflow-wide; a job that names a secret or can write to the repository runs no code from the
  repository or its dependencies; no text from a push or pull request is written into a `run:` script; and no
  private host address is in a tracked file.
- CI keeps build code and anything worth stealing in separate jobs. `build` runs Gradle, pip and the tests with no
  secret and a read-only token, and produces an unsigned APK. `sign-release` (main and version tags only) is the one
  job that names the release key's secrets; besides pinned actions that fetch and upload files it runs only
  `keytool` and `apksigner` from the runner image. `release` holds the write token and only publishes. 1.1.63 was
  the first release built this way. GitHub gives a job every secret it names as the job starts, so a step's `if:`
  does not keep a secret from that job's other steps: never add a build step to `sign-release` or `release`, and
  never name a secret in `build`.
- What this does not close: the secrets belong to the repository, so a workflow file pushed to any branch by
  someone with write access can name them. Only a GitHub Environment with a branch rule, holding the secrets, would
  stop that; moving the secrets there is the owner's decision.
- `sign-dev` uses the public development key for both `.dev` and `.refresh` branch builds. Android updates
  an existing installation only when the package and signing identity match.
- Do not approve your own change to `core/` or to number entry. Have it reviewed independently before it reaches
  `main`.
