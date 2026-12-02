"""Turn work/expected.json into core/src/test/.../ExcelParityTest.kt.  Usage:  python3 tools/excel-parity/gen_kotlin.py"""
import json, os, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from scenarios import SCENARIOS
HERE = os.path.dirname(os.path.abspath(__file__))
E = json.load(open(os.path.join(os.environ.get('PARITY_WORK_DIR', os.path.join(HERE, 'work')), 'expected.json')))
F = 42 * 3.78 / 159.59          # workbook's 159.59/3.78 gal/bbl factor -> exact 42
M3 = 158.987294928 / 159.59      # workbook's 159.59 L/bbl -> exact

def kd(v): return repr(float(v))
def well_data(sc):
    p = []
    for k in ['holeSize','mudWeight','holeMd','holeTvd','casingOd','casingId','shoeMd','shoeTvd','sidpp','sicp','pitGain','lotEmw',
              'lotMudWeight','linerTopMd','linerTopTvd','parentId','parentTopMd','parentTopTvd','parentShoeMd','parentShoeTvd','outerId',
              'outerShoeMd','outerShoeTvd','desiredSpm','drillingSpm','requiredGpm','yieldPoint','lossRateBph','fann600','fann300','fann6',
              'fann3','blockWeight','bitFlowRate','pumpOpenArea','pickUpWeight','slackOffWeight','jarFriction','upLatch','downLatch','drag',
              'bsrLargeOd','bsrLargeId','bsrSmallOd','bsrSmallId','coriolisIn','coriolisOut','tvdSurveyMd','tvdSurveyInc','tvdSurveyTvd',
              'tvdTargetMd','mdSurveyMd','mdSurveyInc','mdSurveyTvd','mdTargetTvd']:
        p.append(f'{k} = {kd(sc[k])}')
    p.append(f'mudType = MudType.{sc["mudType"]}')
    p.append(f'config = WellboreConfig.{sc["config"]}')
    p.append('pumps = listOf(' + ', '.join(f'Pump({n}, PumpAction.{"DOUBLE" if a=="D" else "SINGLE"}, {kd(D)}, {kd(d)}, {kd(L)}, {kd(e)})' for n,a,D,d,L,e in sc['pumps']) + ')')
    p.append(f'killPump = {sc["killPump"]}')
    p.append('scrRows = listOf(' + ', '.join(f'ScrRow({kd(r[0])}, listOf({kd(r[1])}, {kd(r[2])}, {kd(r[3])}))' for r in sc['scr']) + ')')
    p.append(f'killScr = {sc["killScr"]}')
    p.append(f'desiredPump = {sc["desiredPump"]}')
    p.append('desiredBaseScr = 1')
    p.append('string = listOf(' + ', '.join(f'Tubular({i+1}, TubularType.{t}, {kd(od)}, {kd(ppf)}, {kd(ln)}, {kd(cap)}, {kd(ten)})' for i,(t,od,ppf,ln,cap,ten) in enumerate(sc['string'])) + ')')
    p.append('nozzles = listOf(' + ', '.join(f'NozzleGroup(1, {kd(n)})' for n in sc['nozzles']) + ')')
    p.append(f'jarWithCirculation = {"true" if sc["jarWithCirculation"] else "false"}')
    return 'WellData(\n            ' + ',\n            '.join(p) + ',\n        )'

out = []
for name, sc in SCENARIOS.items():
    e = E[name]; has_jar = any(s[0]=='JAR' for s in sc['string'])
    A = []
    def eq(expr, cell, val):
        if val is None or isinstance(val, str): return
        A.append(f'        eq("{cell}", {kd(val)}, {expr})')
    g = lambda c: e['INPUT!'+c]
    eq('r.well.holeCapacity','D2',g('D2')); eq('r.well.mudSg','F3',g('F3')); eq('r.well.presentBhp','R4',g('R4'))
    eq('r.well.casingCapacity','D16',g('D16')); eq('r.wellControl.pitGainM3','F12 (exact m3/bbl)',g('F12')*M3)
    eq('r.well.lotSg','F15',g('F15')); eq('r.well.lotMudSg','F19',g('F19'))
    for i,c in enumerate('RST'):
        eq(f'r.pumps[{i}].bblPerStroke',f'{c}15',g(f'{c}15')); eq(f'r.pumps[{i}].galPerStroke',f'{c}16',g(f'{c}16'))
    eq('r.killRate.pumpInUseBblPerStroke','R18',g('R18')); eq('r.killRate.killKrp','D39',g('D39')); eq('r.killRate.customKrp','H34',g('H34'))
    for expr,c in [('r.mud.solidsFraction','R21'),('r.mud.optimumSolidsPct','R22'),('r.mud.approxPv','T21'),('r.mud.approxFv','T22'),
                   ('r.mud.apl','R23'),('r.mud.ecd','R24'),('r.mud.approxLsyp','T25'),('r.mud.fannPv','V23'),('r.mud.fannYp','V24'),
                   ('r.mud.fannLsyp','V27'),('r.mud.ypPvRatio','V28'),
                   ('r.circulation.lagStrokes','R33'),('r.circulation.cycleStrokes','S33'),('r.circulation.stringStrokes','T33'),
                   ('r.circulation.lagVolume','R34'),('r.circulation.cycleVolume','S34'),('r.circulation.stringVolume','T34'),
                   ('r.circulation.lagMinutes','R35'),('r.circulation.cycleMinutes','S35'),('r.circulation.stringMinutes','T35'),
                   ('r.string.airWeight','R39'),('r.string.buoyancyFactor','R40'),('r.string.buoyedWeight','R41'),('r.string.hookLoad','R43'),
                   ('r.string.maxWob80','R46'),('r.string.maxWob','R47'),('r.string.maxPull80','R48'),
                   ('r.string.bhaLength','B53'),('r.string.bhaAirWeight','B54'),('r.string.bhaBuoyedWeight','C54'),
                   ('r.bsr.bsr','R55'),('r.bsr.zLarge','Q56'),('r.bsr.zSmall','Q57'),('r.lossRateBph','H62'),
                   ('r.survey.tvdProjected','B83'),('r.survey.tvdAdditional','B82'),('r.survey.mdProjected','I83'),('r.survey.mdAdditional','I82'),
                   ('r.string.rows[0].length','D44'),('r.survey.tvdCos','B77'),('r.survey.mdCos','I77'),
                   ('r.survey.tvdAdditionalMd','B81'),('r.survey.mdAdditionalTvd','I81')]:
        eq(expr, c, g(c))
    if name == 'workbookDefaults':  # B65 is hard-wired to rows 47-50, which is "first DC to bit" only in this layout
        eq('r.string.fromFirstDcAirWeight', 'B65', g('B65'))
    # GPM-based cells: convert the workbook's 42.22 gal/bbl to the exact 42
    eq('r.circulation.galPerStroke','U32 (exact gal/bbl)',g('U32')*F); eq('r.circulation.currentGpm','R36 (exact gal/bbl)',g('R36')*F)
    eq('r.circulation.spmForRequiredGpm','U36 (exact gal/bbl)',g('U36')/F)
    G = g('R36')*F; L = sc['lossRateBph']/60*42
    eq('r.mud.returnsFraction','R25 (exact gal/bbl)',(G-L)/G)
    if has_jar:
        for expr,c in [('r.string.jarDepthFromBit','R45'),('r.string.belowJarAirWeight','B55'),('r.string.aboveJarAirWeight','B62'),
                       ('r.string.aboveJarBuoyedWeight','B63'),('r.string.belowJarBuoyedWeight','B64'),('r.jar.bitPressureDrop','V39'),
                       ('r.jar.pumpOpenForce','V42'),('r.jar.upJarHookLoad','V48'),('r.jar.cockUpHookLoad','V49'),
                       ('r.jar.downJarHookLoad','V50'),('r.jar.cockDownHookLoad','V51')]:
            eq(expr, c, g(c))
    else:
        A.append('        assertNull(r.string.jarIndex)')
    for i in range(7):
        eq(f'r.string.rows[{i}].cumulativeLength', f'H{44+i}', g(f'H{44+i}'))
        for col, fld in (('I','avOpenHole'),('J','avCasing')):
            v = g(f'{col}{44+i}')
            if v <= 0: A.append(f'        assertNull(r.string.rows[{i}].{fld})')
            else: eq(f'r.string.rows[{i}].{fld}', f'{col}{44+i} (exact gal/bbl)', v*F)
        eq(f'r.string.rows[{i}].annulusVolume', f'Liner!M{49+i}', e[f'LINER!M{49+i}'])
        eq(f'r.string.rows[{i}].topMd', f'Liner!B{26+i}', e[f'LINER!B{26+i}'])
        eq(f'r.string.rows[{i}].bottomMd', f'Liner!C{26+i}', e[f'LINER!C{26+i}'])
    for z in range(4):
        eq(f'r.annulus.zones[{z}].fromMd', f'L{80+z}', g(f'L{80+z}')); eq(f'r.annulus.zones[{z}].toMd', f'M{80+z}', g(f'M{80+z}'))
        eq(f'r.annulus.zones[{z}].outerId', f'N{80+z}', g(f'N{80+z}'))
        A.append(f'        assertEquals("O{80+z}", {"true" if g(f"O{80+z}") else "false"}, r.annulus.zones[{z}].active)')
        eq(f'r.annulus.zoneVolumes[{z}]', f'Liner!{"IJKL"[z]}56', e[f'LINER!{"IJKL"[z]}56'])
    eq('r.annulus.totalVolume','Liner!M56',e['LINER!M56']); eq('r.string.stringVolume','Liner!C60',e['LINER!C60'])
    A.append(f'        assertEquals("Q29", {"true" if g("Q29")=="ANNULUS GEOMETRY OK" else "false"}, r.annulus.geometryOk)')
    A.append(f'        assertEquals("N85", {"true" if str(g("N85")).startswith("OK") else "false"}, r.annulus.configOk)')
    for expr,c in [('r.wellControl.kmw','B61'),('r.wellControl.kmwSg','C61'),('r.wellControl.icp','G61'),('r.wellControl.fcp','K61'),
                   ('r.wellControl.testPressure','C6'),('r.wellControl.maasp','C7'),('r.wellControl.stepDownPer100','H65'),('r.wellControl.stringStrokes','I32')]:
        eq(expr, 'Ver!'+c, e['VER!'+c])
    eq('r.jar.tfa','Bits!A7',e['BITS!A7'])
    out.append(f'''
    @Test
    fun {name}() {{
        val r = DrillCalc.compute(
        {well_data(sc)}
        )
{chr(10).join(A)}
    }}
''')

src = '''package com.drillcalc.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.math.abs
import kotlin.math.max

/**
 * GENERATED by tools/excel-parity/gen_kotlin.py (see README): every expected value below was produced by writing the
 * scenario's inputs into ALL_IN_1_KILL_SHEET.xlsx and letting a spreadsheet engine recalculate the workbook.
 * Cells that depend on the gallons-per-barrel or m³-per-barrel constant are converted from the workbook's
 * 159.59/3.78 (≈42.22 gal/bbl) and 159.59 L/bbl to the exact 42 gal/bbl and 158.987 L/bbl that the app uses.
 */
class ExcelParityTest {

    private fun eq(cell: String, expected: Double, actual: Double?) {
        assertNotNull("$cell is null, expected $expected", actual)
        val tol = max(1e-9, abs(expected) * 1e-9)
        assertEquals(cell, expected, actual!!, tol)
    }
''' + ''.join(out) + '}\n'
open(os.path.join(HERE, '..', '..', 'core', 'src', 'test', 'kotlin', 'com', 'drillcalc', 'core', 'ExcelParityTest.kt'),'w').write(src)
print('assertions:', src.count('eq("') + src.count('assert'))
