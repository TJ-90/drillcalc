"""Write each scenario into a copy of the workbook, recalculate it with LibreOffice (headless) and save the
outputs to work/expected.json.  Usage:  python3 tools/excel-parity/recalc.py"""
import sys, os, json, shutil, subprocess, warnings
warnings.filterwarnings('ignore')
import openpyxl
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from scenarios import SCENARIOS

HERE = os.path.dirname(os.path.abspath(__file__))
SRC = os.path.join(HERE, '..', '..', 'ALL_IN_1_KILL_SHEET.xlsx')
OUT = os.environ.get('PARITY_WORK_DIR', os.path.join(HERE, 'work'))
os.makedirs(OUT, exist_ok=True)
PN = ["MP-1", "MP-2", "MP-3"]

def write(sc, path):
    wb = openpyxl.load_workbook(SRC)
    ws = wb['INPUT DATA']; bits = wb['Bits & LCM']
    put = lambda a, v: ws.__setitem__(a, v)
    for a, k in [('D1','holeSize'),('D3','mudWeight'),('D4','holeMd'),('D5','holeTvd'),('D6','casingOd'),('D8','casingId'),
                 ('D9','shoeMd'),('D10','shoeTvd'),('D11','sidpp'),('D12','sicp'),('D13','pitGain'),('D14','lotEmw'),('D15','lotMudWeight'),
                 ('Q32','drillingSpm'),('U34','requiredGpm'),('T23','yieldPoint'),('T24','lossRateBph'),('V21','fann600'),('V22','fann300'),
                 ('V25','fann6'),('V26','fann3'),('R42','blockWeight'),('V40','pumpOpenArea'),('V43','pickUpWeight'),('V44','slackOffWeight'),
                 ('V45','jarFriction'),('V46','upLatch'),('V47','downLatch'),('V52','drag'),('R51','bsrLargeOd'),('R52','bsrLargeId'),
                 ('R53','bsrSmallOd'),('R54','bsrSmallId'),('H54','coriolisIn'),('H55','coriolisOut'),('B74','tvdSurveyMd'),('B75','tvdSurveyInc'),
                 ('B76','tvdSurveyTvd'),('B80','tvdTargetMd'),('I74','mdSurveyMd'),('I75','mdSurveyInc'),('I76','mdSurveyTvd'),('I80','mdTargetTvd'),
                 ('H32','desiredSpm')]:
        put(a, sc[k])
    put('D18', sc['mudType'])
    put('N70', {"CASING_TO_SURFACE":"Casing to surface","LINER_IN_CASING":"Liner inside casing","LINER_IN_LINER":"Liner inside liner"}[sc['config']])
    for a, k in [('N74','linerTopMd'),('O74','linerTopTvd'),('M75','parentId'),('N75','parentTopMd'),('O75','parentTopTvd'),
                 ('P75','parentShoeMd'),('Q75','parentShoeTvd'),('M76','outerId'),('P76','outerShoeMd'),('Q76','outerShoeTvd')]:
        v = sc[k]
        put(a, v if v != 0 else (None if a in ('P75','Q75','P76','Q76') else 0))
    for i, col in enumerate('RST'):
        n, act, D, d, L, e = sc['pumps'][i]
        put(f'{col}9', n); put(f'{col}10', act); put(f'{col}11', D); put(f'{col}12', d); put(f'{col}13', L); put(f'{col}14', e)
    for r, row in enumerate(sc['scr']):
        put(f'A{21+r}', row[0]); put(f'B{21+r}', row[1]); put(f'C{21+r}', row[2]); put(f'D{21+r}', row[3])
    put('D37', PN[sc['killPump']]); put('D38', sc['scr'][sc['killScr']][0]); put('H33', PN[sc['desiredPump']])
    for r, (t, od, ppf, ln, cap, ten) in enumerate(sc['string']):
        row = 44 + r
        put(f'A{row}', t); put(f'B{row}', od); put(f'C{row}', ppf); put(f'E{row}', cap); put(f'K{row}', ten if ten else None)
        if r > 0: put(f'D{row}', ln)
    put('R44', 'YES' if any(s[0] == 'JAR' for s in sc['string']) else 'NO')
    put('V41', 'YES' if sc['jarWithCirculation'] else 'NO')
    for i, col in enumerate('ABCDEFGHIJKL'):
        bits[f'{col}2'] = sc['nozzles'][i] if i < len(sc['nozzles']) else None
    bits['M2'] = sc['bitFlowRate']
    wb.save(path)

CELLS_INPUT = ['D2','F3','R4','D16','F12','F15','F19','R15','S15','T15','R16','S16','T16','R18','D39','H34','R21','R22','T21','T22',
    'R23','R24','R25','T25','V23','V24','V27','V28','R33','S33','T33','R34','S34','T34','R35','S35','T35','U32','R36','U36',
    'R39','R40','R41','R43','R45','R46','R47','R48','B53','B54','C54','B55','B62','B63','B64','V39','V42','V48','V49','V50','V51',
    'R55','Q56','Q57','H62','B83','I83','B82','I82','Q29','N85','D44','B65','B77','I77','B81','I81'] + [f'{c}{r}' for c in 'HIJ' for r in range(44, 51)] + \
    [f'{c}{r}' for c in 'LMNO' for r in range(80, 84)]
CELLS_LINER = [f'M{r}' for r in range(49, 56)] + ['I56','J56','K56','L56','M56','C60'] + [f'B{r}' for r in range(26,33)] + [f'C{r}' for r in range(26,33)]
CELLS_VER = ['B61','C61','G61','K61','C6','C7','H65','I32']
CELLS_BITS = ['A7','B7']

results = {}
for name, sc in SCENARIOS.items():
    src = os.path.join(OUT, f'{name}.xlsx')
    write(sc, src)
    outdir = os.path.join(OUT, 'calc'); os.makedirs(outdir, exist_ok=True)
    subprocess.run(['soffice', '--headless', '--calc', '--convert-to', 'xlsx', '--outdir', outdir, src],
                   check=True, capture_output=True, timeout=300)
    wb = openpyxl.load_workbook(os.path.join(outdir, f'{name}.xlsx'), data_only=True)
    r = {}
    for a in CELLS_INPUT: r['INPUT!' + a] = wb['INPUT DATA'][a].value
    for a in CELLS_LINER: r['LINER!' + a] = wb['Liner KILL SHEET'][a].value
    for a in CELLS_VER: r['VER!' + a] = wb['Ver KILL SHEET'][a].value
    for a in CELLS_BITS: r['BITS!' + a] = wb['Bits & LCM'][a].value
    results[name] = r
    print(name, 'R33', r['INPUT!R33'], 'M56', r['LINER!M56'], 'N85', r['INPUT!N85'], 'Q29', r['INPUT!Q29'])
json.dump(results, open(os.path.join(OUT, 'expected.json'), 'w'), indent=1, default=str)
