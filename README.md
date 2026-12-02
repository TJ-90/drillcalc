# DrillCalc

An Android app built from the **INPUT DATA** sheet of `ALL_IN_1_KILL_SHEET.xlsx`. It covers the same calculators,
runs the same formulas and updates every result live as you type. The design follows Apple's Human Interface
Guidelines: inset-grouped lists, large titles that collapse into the navigation bar, a sliding segmented control,
springy feedback and system colours in light and dark mode.

<p>
  <img src="docs/screenshots/00_home.png" width="24%" alt="Home">
  <img src="docs/screenshots/01_well.png" width="24%" alt="Well &amp; Hole">
  <img src="docs/screenshots/09_jarring.png" width="24%" alt="Jarring">
  <img src="docs/screenshots/20_home_dark.png" width="24%" alt="Home in dark mode">
</p>

All screens: [`docs/screenshots`](docs/screenshots). They are rendered in CI with Robolectric
(`app/src/test/.../ScreenshotTest.kt`). Put `[screenshots]` in a commit message to refresh them; the workflow
commits the new images to the same branch.

## Get the APK

GitHub Actions builds the app on every push (`.github/workflows/android.yml`).

* **Pushes to `main`** publish a GitHub **Release** with `DrillCalc-1.0.<build>.apk` attached. On your phone, open
  `https://github.com/TJ-90/drillcalc/releases/latest`, download the APK and allow "Install unknown apps" when asked.
* **Other branches and pull requests** attach the APK to the workflow run as an artifact (*Actions → run →
  Artifacts*). You need to be signed in to GitHub to download artifacts.

Minimum Android version: 8.0 (API 26).

## What's inside

| Calculator | From the sheet |
|---|---|
| **Well & Hole** | Hole size, MD/TVD, mud weight and type, current string OD/ID/grade/shoe, wellbore configuration (casing to surface, liner in casing, liner in liner), hole and casing capacity, present BHP, annulus zones and volumes, geometry checks. Animated well schematic. |
| **Well Control** | SIDPP, SICP, pit gain, LOT/FIT: kill mud weight, ICP, FCP, MAASP, test pressure, formation pressure and the vertical-well step-down (formulas from *Ver KILL SHEET*). |
| **Drill String** | Component table (DP auto-length, HWDP, DC, jar, …), weights, capacities, tensile, cumulative depth, internal and annular volumes. Pipe catalogue from the *STRING DATA* sheet. |
| **Mud Pumps** | MP-1…MP-3 displacement (pistons, single or double acting, liner, rod, stroke, efficiency) in bbl/stk and gal/stk, with an animated fluid end. |
| **Kill Rate** | KRP chart, KRP for the selected pump and SCR, and KRP at any other SPM by the square law, with a chart. |
| **Lag & Cycle** | Lag, cycle and string strokes, volumes and times, SPM↔GPM, annular velocities in open and cased hole. |
| **Mud Properties** | Thumb-rule solids, PV, FV, APL, ECD, returns and LSYP, plus Fann-based PV, YP, LSYP and a YP/PV gauge. |
| **String Weight** | Air and buoyed weight, buoyancy factor, hook load, max WOB (80 % SF), max pull, BHA and above/below-jar weights. |
| **Jarring** | Bit pressure drop from the nozzles (*Bits & LCM*), pump-open force, and hook loads for up-jarring, down-jarring and cocking, on a weight-indicator dial. |
| **Bending Stiffness** | BSR calculator with a gauge (≤ 3.5 / ≤ 5.5), plus the BSR at every OD change in your drill string. |
| **Loss Rate** | Coriolis flow in vs out → bph and m³/h. |
| **TVD ⇄ MD** | Tangent projection from the closest previous survey. |

Every input is shared, as in the workbook: change the mud weight in one place and every calculator updates.
Inputs are saved on the device. *Home → ⋯ → Reset to workbook values* restores the numbers saved in the Excel file.
Tap **ⓘ** on any calculator to see the formulas it uses.

## Accuracy

The calculations live in a plain-Kotlin module (`core/`) with no Android code, so they can be tested on any JVM.
`core/src/test/.../ExcelParityTest.kt` holds **592 assertions** generated from the workbook itself:
`tools/excel-parity/` writes four scenarios into a copy of the xlsx, lets LibreOffice recalculate it and records
every output cell. The scenarios are the saved defaults, a liner inside casing, a nested liner (liner in liner) and
a string with no jar whose BHA is longer than the hole. The engine matches every cell to within 1 part in 10⁹.
CI runs these tests before building the APK.

To regenerate them after changing the workbook (needs Python with `openpyxl`, and LibreOffice):

```bash
python3 tools/excel-parity/recalc.py
```

```bash
python3 tools/excel-parity/gen_kotlin.py
```

```bash
./gradlew :core:test
```

### Where the app deliberately differs from the workbook

| Cell(s) | Workbook | App | Effect |
|---|---|---|---|
| `U32`, `R36`, `U36`, `R25`, `I44:J50` | gal/bbl taken as 159.59 ÷ 3.78 ≈ 42.22 | exact **42** gal/bbl | Current GPM and annular velocities read 0.52 % lower; SPM for a target GPM reads 0.52 % higher. |
| `F12` | 159.59 L/bbl | exact **158.987** L/bbl | Pit gain in m³ reads 0.38 % lower. |
| `I44:J50` | negative AV when a pipe OD is larger than the hole / casing ID | shown as "—" | Avoids meaningless negative velocities. |
| `R44`, `B55`, `B62`, `R45` | jar presence is a YES/NO cell; "below the jar" is hard-wired to rows 49–50 | derived from where the **Jar** component sits in the string | Works for any number of components above and below the jar. |
| `B53`, `B54` | BHA = rows 45–50 | BHA = every component that isn't drill pipe | Same result for the sheet's layout; handles tapered drill pipe. |
| `B65` | air weight of rows 47–50 | air weight from the first drill collar to the bit | Same result for the sheet's layout. |
| `H34` | always scales from the 30 spm row | scales from the SCR you choose (30 spm by default) | Same result by default. |

Not carried over: the hidden helper rows and columns (`F:G`, `W:Y`, rows 56–61 and 67–68), the side-force
columns `L46:N50`, and the directional break-points (`J11:K16`), which only drive the separate *Dev KILL SHEET*.

## Stable signing (optional)

Android only installs an update over an existing app if both are signed with the same key. Without any setup,
CI signs with a debug key that it caches between runs. That keeps updates installable, but GitHub evicts a cache
after 7 days without use, and the next build then gets a new key, so you have to uninstall the old app before
installing it.

For a permanent key, create one once and add it as repository secrets (*Settings → Secrets and variables →
Actions*):

```bash
keytool -genkeypair -v -keystore drillcalc.jks -alias drillcalc -keyalg RSA -keysize 2048 -validity 10000
```

```bash
base64 -w0 drillcalc.jks
```

| Secret | Value |
|---|---|
| `DRILLCALC_KEYSTORE_BASE64` | output of the `base64` command |
| `DRILLCALC_KEYSTORE_PASSWORD` | keystore password |
| `DRILLCALC_KEY_ALIAS` | `drillcalc` |
| `DRILLCALC_KEY_PASSWORD` | key password |

Keep `drillcalc.jks` private and out of the repository.

## Project layout

```
core/            calculation engine + workbook-parity tests (pure Kotlin)
app/             Android app (Jetpack Compose)
  ui/theme       iOS system colours, Dynamic-Type-style type scale
  ui/components  inset groups, number rows, segmented control, switch, stepper, rolling numbers
  ui/viz         well schematic, gauges, KRP chart, weight dial, pump animation
  ui/screens     one file per group of calculators
tools/           scripts that regenerate the parity tests from the xlsx
```

Build locally with JDK 17 and the Android SDK:

```bash
./gradlew :core:test :app:assembleRelease
```
