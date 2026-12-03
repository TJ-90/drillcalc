"""Shared helpers for validate.py, draft.py and preview.py: exported-workbook reader, A1 utilities,
formula reference extraction, and the openpyxl-derived style cache (hidden rows/cols, fills, validations)."""
import json, os, re, sys

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.normpath(os.path.join(HERE, '..', '..'))
RES = os.path.join(ROOT, 'core', 'src', 'main', 'resources', 'com', 'drillcalc', 'core')
WBDIR = os.path.join(RES, 'workbook')
SPECDIR = os.environ.get('SHEETSPEC_SPECS') or os.path.join(RES, 'specs')
EXPDIR = os.path.join(ROOT, 'core', 'src', 'test', 'resources', 'com', 'drillcalc', 'core', 'workbook-expected')
XLSX = os.path.join(ROOT, 'ALL_IN_1_KILL_SHEET.xlsx')
CACHE = os.path.join(HERE, '.cache')
WAIVERS = os.environ.get('SHEETSPEC_WAIVERS') or os.path.join(HERE, 'waivers')

GROUPS = ['Well control', 'Hydraulics & hole cleaning', 'Mud & losses', 'Cementing',
          'Casing & liner', 'Stuck pipe & fishing', 'Tools & reference']
TINTS = ['red', 'orange', 'yellow', 'green', 'mint', 'teal', 'cyan', 'blue', 'indigo', 'purple', 'pink', 'brown', 'gray']
KINDS = ['number', 'text', 'choice', 'datetime']
MAX_RANGE_AREA = 400       # ranges larger than this are lookup tables, not "direct" inputs
EXPAND_CAP = 4000          # ranges larger than this are expanded over known cells only

# ---------------------------------------------------------------- A1 helpers
ADDR = re.compile(r'^([A-Z]{1,3})([0-9]+)$')


def col_num(letters):
    n = 0
    for ch in letters:
        n = n * 26 + ord(ch) - 64
    return n


def col_letters(n):
    s = ''
    while n:
        n, r = divmod(n - 1, 26)
        s = chr(65 + r) + s
    return s


def split_addr(addr):
    """'C12' -> (3, 12); None when not a plain A1 address (no $, upper-case, col <= XFD, row >= 1)."""
    m = ADDR.match(addr or '')
    if not m:
        return None
    c, r = col_num(m.group(1)), int(m.group(2))
    if c > 16384 or r < 1 or r > 1048576:
        return None
    return c, r


def addr_of(c, r):
    return f'{col_letters(c)}{r}'


def split_range(text):
    """'B15:B45' -> (c1, r1, c2, r2) normalised; a single cell is a 1x1 range; None when invalid."""
    parts = (text or '').split(':')
    if len(parts) > 2:
        return None
    a = split_addr(parts[0])
    b = split_addr(parts[-1])
    if not a or not b:
        return None
    return min(a[0], b[0]), min(a[1], b[1]), max(a[0], b[0]), max(a[1], b[1])


def slug(name):
    return re.sub(r'[^a-z0-9]+', '-', name.lower()).strip('-')


# ---------------------------------------------------------------- workbook
class Sheet:
    def __init__(self, wb, name, slg, visible):
        self.wb, self.name, self.slug, self.visible = wb, name, slg, visible
        with open(os.path.join(WBDIR, slg + '.json'), encoding='utf-8') as fh:
            d = json.load(fh)
        self.v, self.f, self.arrays = d['v'], d['f'], d.get('a', {})
        self.exp, self.spill = {}, {}
        p = os.path.join(EXPDIR, slg + '.json')
        if os.path.exists(p):
            with open(p, encoding='utf-8') as fh:
                e = json.load(fh)
            self.exp, self.spill = e.get('formula', {}), e.get('spill', {})
        self._pos = None
        self._meta = False

    def kind(self, addr):
        """'formula' | 'const' | 'blank'. Spilled array results count as formula."""
        if addr in self.f or addr in self.spill:
            return 'formula'
        if addr in self.v:
            return 'const'
        return 'blank'

    def value(self, addr):
        """Constant, or the value Excel saved for a formula cell (None when blank)."""
        if addr in self.v:
            return self.v[addr]
        if addr in self.exp:
            return self.exp[addr]
        return self.spill.get(addr)

    def positions(self):
        if self._pos is None:
            self._pos = {}
            for d in (self.v, self.f, self.spill):
                for a in d:
                    self._pos[a] = split_addr(a)
        return self._pos

    def meta(self):
        if not self._meta:
            self._meta = load_meta(self)
        return self._meta

    def hidden(self, addr):
        m = self.meta()
        if not m:
            return False
        c, r = split_addr(addr)
        if r in m['hrows']:
            return True
        return any(lo <= c <= hi for lo, hi in m['hcols'])

    def style(self, addr):
        """(fill, bold, white_font, numfmt) or None."""
        m = self.meta()
        s = m['cells'].get(addr) if m else None
        return tuple(s) if s else None


class Workbook:
    def __init__(self):
        with open(os.path.join(WBDIR, 'index.json'), encoding='utf-8') as fh:
            idx = json.load(fh)
        self.names = idx['names']
        self.sheets = {}
        for s in idx['sheets']:
            self.sheets[s['name']] = Sheet(self, s['name'], s['slug'], s['visible'])
        self._refs = None

    def __getitem__(self, name):
        return self.sheets[name]

    def get(self, name):
        return self.sheets.get(name)

    # -- reference index ------------------------------------------------
    def refs(self):
        if self._refs is None:
            self._refs = RefIndex(self)
        return self._refs

    def name_boxes(self, name):
        text = self.names.get(name) or self.names.get(name.upper())
        if text is None:
            for k, v in self.names.items():
                if k.upper() == name.upper():
                    text = v
                    break
        return formula_boxes(text, None, None) if text else []


# ---------------------------------------------------------------- formula references
_SHEET = r"(?:'(?:[^']|'')+'|[A-Za-z0-9_.]+)"
_CELL = r"\$?[A-Z]{1,3}\$?[0-9]+"
_REF = re.compile(
    r"(?<![A-Za-z0-9_.$'])(?:(?P<sh>" + _SHEET + r")!)?(?:"
    r"(?P<a>" + _CELL + r")(?::(?P<b>" + _CELL + r"))?"
    r"|(?P<c1>\$?[A-Z]{1,3}):(?P<c2>\$?[A-Z]{1,3})"
    r"|(?P<r1>\$?[0-9]+):(?P<r2>\$?[0-9]+))(?![A-Za-z0-9_(.!])")
_NAME = re.compile(r"(?<![A-Za-z0-9_.$'!])([A-Za-z_][A-Za-z0-9_.]*)(?![A-Za-z0-9_.(!'])")
_STR = re.compile(r'"(?:[^"]|"")*"')


def _unq(sh):
    if sh is None:
        return None
    if sh.startswith("'"):
        return sh[1:-1].replace("''", "'")
    return sh


def _cn(tok):
    return col_num(tok.replace('$', ''))


def formula_boxes(formula, cur_sheet, wb, _depth=0):
    """References in a formula as boxes (sheet, c1, r1, c2, r2); None bounds = whole column/row.
    sheet is the explicit sheet name or cur_sheet. Defined names are resolved through wb.names."""
    text = _STR.sub('""', formula or '')
    out, spans = [], []
    for m in _REF.finditer(text):
        sh = _unq(m.group('sh')) or cur_sheet
        if m.group('a'):
            a = split_addr(m.group('a').replace('$', ''))
            b = split_addr(m.group('b').replace('$', '')) if m.group('b') else a
            if not a or not b:
                continue
            out.append((sh, min(a[0], b[0]), min(a[1], b[1]), max(a[0], b[0]), max(a[1], b[1])))
        elif m.group('c1'):
            c1, c2 = _cn(m.group('c1')), _cn(m.group('c2'))
            out.append((sh, min(c1, c2), 1, max(c1, c2), 1048576))
        else:
            if not (m.group('sh') or '$' in m.group(0)):
                continue
            r1, r2 = int(m.group('r1').replace('$', '')), int(m.group('r2').replace('$', ''))
            out.append((sh, 1, min(r1, r2), 16384, max(r1, r2)))
        spans.append(m.span())
    if wb is not None and wb.names and _depth < 3:
        rest = list(text)
        for s, e in spans:
            for i in range(s, e):
                rest[i] = ' '
        for m in _NAME.finditer(''.join(rest)):
            n = m.group(1)
            if n.upper() in ('TRUE', 'FALSE'):
                continue
            target = wb.names.get(n)
            if target is None:
                target = next((v for k, v in wb.names.items() if k.upper() == n.upper()), None)
            if target:
                out.extend(formula_boxes(target, cur_sheet, wb, _depth + 1))
    return out


def has_refs(formula, wb=None):
    return bool(formula_boxes(formula, 'x', wb))


PURE_LINK = re.compile(r"^\s*=?\s*(?:'((?:[^']|'')+)'|([A-Za-z0-9_.]+))!\$?([A-Z]{1,3})\$?([0-9]+)\s*$")


def pure_link(formula):
    """(sheet, addr) when the formula is exactly one single-cell reference to another sheet."""
    m = PURE_LINK.match(formula or '')
    if not m:
        return None
    return (m.group(1) or m.group(2)).replace("''", "'"), m.group(3) + m.group(4)


def box_cells(sheet, box):
    """Addresses of known (non-blank) cells of `sheet` inside the box."""
    _, c1, r1, c2, r2 = box
    area = (c2 - c1 + 1) * (r2 - r1 + 1)
    if area <= EXPAND_CAP:
        for r in range(r1, r2 + 1):
            for c in range(c1, c2 + 1):
                yield addr_of(c, r)
    else:
        for a, (c, r) in sheet.positions().items():
            if c1 <= c <= c2 and r1 <= r <= r2:
                yield a


class RefIndex:
    """Who references which cell, over every formula in the workbook."""

    def __init__(self, wb):
        self.any = {}       # (sheet, addr) -> up to 2 source (sheet, addr)
        self.direct = {}    # same, but only references to ranges up to MAX_RANGE_AREA
        for s in wb.sheets.values():
            for addr, f in s.f.items():
                src = (s.name, addr)
                for box in formula_boxes(f, s.name, wb):
                    t = wb.get(box[0])
                    if t is None:
                        continue
                    area = (box[3] - box[1] + 1) * (box[4] - box[2] + 1)
                    small = area <= MAX_RANGE_AREA
                    for a in box_cells(t, box):
                        key = (t.name, a)
                        lst = self.any.setdefault(key, [])
                        if src not in lst and len(lst) < 2:
                            lst.append(src)
                        if small:
                            lst = self.direct.setdefault(key, [])
                            if src not in lst and len(lst) < 2:
                                lst.append(src)

    def referenced(self, sheet, addr, direct=False):
        lst = (self.direct if direct else self.any).get((sheet, addr), [])
        return any(s != (sheet, addr) for s in lst)


# ---------------------------------------------------------------- style cache (openpyxl)
_GREEN_BLANK = None


def _cache_path(slg):
    return os.path.join(CACHE, slg + '.json')


def _xlsx_key():
    try:
        st = os.stat(XLSX)
        return [st.st_size, int(st.st_mtime)]
    except OSError:
        return None


def build_cache(verbose=True):
    """Read the xlsx once with openpyxl and write one small json per sheet under .cache/."""
    import warnings
    warnings.filterwarnings('ignore')
    try:
        import openpyxl
    except ImportError:
        return False
    key = _xlsx_key()
    if key is None:
        return False
    if verbose:
        print('building style cache (first run, ~20 s)...', file=sys.stderr)
    wb = openpyxl.load_workbook(XLSX)
    os.makedirs(CACHE, exist_ok=True)
    for ws in wb.worksheets:
        hrows = sorted(k for k, d in ws.row_dimensions.items() if d.hidden)
        hcols = []
        for k, d in ws.column_dimensions.items():
            if d.hidden:
                lo = d.min or col_num(k)
                hcols.append([lo, d.max or lo])
        cells = {}
        for c in ws._cells.values():
            fill = ''
            f = c.fill
            if f and f.fill_type and f.fgColor is not None:
                rgb = f.fgColor.rgb
                fill = rgb[-6:] if isinstance(rgb, str) else f't{f.fgColor.theme}'
                if isinstance(rgb, str) and rgb in ('00000000',):
                    fill = ''
            if c.value is None and not fill:
                continue
            col = c.font.color if c.font else None
            white = 0
            if col is not None:
                if isinstance(col.rgb, str) and col.rgb[-6:] == 'FFFFFF':
                    white = 1
                elif col.theme == 0 and not isinstance(col.rgb, str):
                    white = 1
            cells[c.coordinate] = [fill, 1 if (c.font and c.font.b) else 0, white,
                                   c.number_format if c.value is not None else '']
        vals = []
        for dv in ws.data_validations.dataValidation:
            vals.append({'sqref': str(dv.sqref), 'type': dv.type, 'f1': dv.formula1})
        data = {'xlsx': key, 'hrows': hrows, 'hcols': hcols, 'cells': cells, 'validations': vals,
                'merged': sorted(str(r) for r in ws.merged_cells.ranges), 'visible': ws.sheet_state == 'visible'}
        tmp = _cache_path(slug(ws.title)) + f'.{os.getpid()}.tmp'
        with open(tmp, 'w', encoding='utf-8') as fh:
            json.dump(data, fh, separators=(',', ':'))
        os.replace(tmp, _cache_path(slug(ws.title)))
    return True


def load_meta(sheet):
    """Style/hidden/validation data for a sheet, or None when openpyxl or the xlsx is unavailable."""
    p = _cache_path(sheet.slug)
    key = _xlsx_key()
    d = None
    if os.path.exists(p):
        try:
            with open(p, encoding='utf-8') as fh:
                d = json.load(fh)
        except (OSError, ValueError):
            d = None
        if d and key is not None and d.get('xlsx') != key:
            d = None
    if d is None:
        if not build_cache():
            return None
        try:
            with open(p, encoding='utf-8') as fh:
                d = json.load(fh)
        except OSError:
            return None
    d['hrows'] = set(d['hrows'])
    return d


def validation_cells(meta):
    """[(set of addrs, type, formula1)] for each data validation."""
    out = []
    for dv in meta['validations']:
        cells = set()
        for part in dv['sqref'].split():
            rng = split_range(part.replace('$', ''))
            if rng:
                c1, r1, c2, r2 = rng
                if (c2 - c1 + 1) * (r2 - r1 + 1) <= 20000:
                    cells.update(addr_of(c, r) for r in range(r1, r2 + 1) for c in range(c1, c2 + 1))
        out.append((cells, dv['type'], dv['f1']))
    return out


def list_choices(wb, sheet, f1):
    """Resolve a list validation's formula1 to a list of strings, or None if it cannot be resolved."""
    if f1 is None:
        return None
    f1 = f1.strip()
    if f1.startswith('"') and f1.endswith('"'):
        return [x.strip() for x in f1[1:-1].split(',') if x.strip()]
    boxes = formula_boxes(f1, sheet.name, wb)
    if not boxes:
        return None
    vals = []
    for box in boxes:
        t = wb.get(box[0])
        if t is None:
            return None
        for a in sorted(box_cells(t, box), key=lambda x: (split_addr(x)[0], split_addr(x)[1])):
            v = t.value(a)
            if v is None or v == '':
                continue
            if isinstance(v, dict):
                continue
            vals.append(fmt_plain(v))
    return vals or None


def fmt_plain(v):
    if isinstance(v, float) and v == int(v) and abs(v) < 1e15:
        return str(int(v))
    return str(v)


# ---------------------------------------------------------------- number formats
def dp_from_format(fmt, value=None):
    """Decimals implied by an Excel number format; General -> guess from the saved value."""
    if fmt and fmt != 'General':
        first = fmt.split(';')[0]
        first = re.sub(r'\[[^\]]*\]|"[^"]*"|_.|\\.|\*.', '', first)
        if re.search(r'[dmyhs]', first, re.I) and not re.search(r'0', first):
            return 2
        if '.' in first:
            tail = first.split('.', 1)[1]
            n = 0
            for ch in tail:
                if ch in '0#?':
                    n += 1
                else:
                    break
            return n
        if re.search(r'[0#]', first):
            return 0
    if isinstance(value, bool) or not isinstance(value, (int, float)):
        return 2
    a = abs(value)
    if a == int(a) or a >= 1000:
        return 0
    if a >= 100:
        return 1
    if a >= 1:
        return 2
    if a >= 0.1:
        return 3
    return 4


def is_date_format(fmt):
    if not fmt or fmt == 'General':
        return False
    first = re.sub(r'\[[^\]]*\]|"[^"]*"|_.|\\.|\*.', '', fmt.split(';')[0])
    return bool(re.search(r'(d|y|h|s)', first, re.I)) and not re.search(r'[0#]', first)


def load_json_strict(path):
    """json.load that rejects duplicate keys; raises ValueError on problems."""
    def pairs(items):
        d = {}
        for k, v in items:
            if k in d:
                raise ValueError(f'duplicate key "{k}"')
            d[k] = v
        return d
    with open(path, encoding='utf-8') as fh:
        return json.load(fh, object_pairs_hook=pairs)


def is_helper(sheet, addr):
    """Hidden row/column, or white text on no fill (an invisible helper cell)."""
    if sheet.hidden(addr):
        return True
    st = sheet.style(addr)
    return bool(st and st[2] and st[0] in ('', 't0', 'FFFFFF'))


INPUT_FILLS = {'8DDC7E', '92D050', '8ECE4F', '00B050', 'C6EFCE'}
UNIT_WORDS = {'ft', 'm', 'in', 'psi', 'ppg', 'bbl', 'bbls', 'gpm', 'spm', 'rpm', 'ppf', 'lb', 'lbs', 'klbs', 'kg', 'mm',
              'cm', 'sg', 'ppb', 'cp', 'min', 'hr', 'hrs', 'sec', 'deg', 'degf', 'api', 'ft/hr', 'bbl/ft', 'psi/ft',
              'bbl/min', 'ft/min', 'lb/ft', 'kpa', 'bar', 'm3', 'stks', 'stk', 'strokes', 'gal', 'inch', 'feet', '%'}
