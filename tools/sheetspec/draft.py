#!/usr/bin/env python
"""Heuristic first draft of a sheet spec. Always edit the result; it only saves typing.

  draft.py "Sheet Name" [--group "Well control"] > draft.json

Sections come from header-looking cells (merged, filled, or bold caps with no value beside them), labels from the
nearest text cell to the left (else above), units from the short text cell to the right or a "(unit)" in the label,
tables from runs of rows with the same formula shape, dropdowns from list validations, notes from bullet rows.
id is the sheet slug; group defaults to a placeholder that validate.py rejects until you set it.
"""
import json, os, re, sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from common import *  # noqa
from common import _REF

ACRONYMS = set('''MD TVD OD ID DP DC HWDP BHA ECD MW PV YP SPM GPM KRP ICP FCP SIDPP SICP MAASP LOT FIT TOC BOP OH CH PPF
TFA HSI WOB RPM ROP LCM OBM WBM EMW TD KT API BHP TDS SES FC WH RKB DF BOPE'''.split())
SMALL = set('at of the in to for per and vs on by from with or a an'.split())
UNIT_FIX = {'inch': 'in', 'inches': 'in', 'in.': 'in', 'bbls': 'bbl', 'feet': 'ft', 'ft.': 'ft', 'lbs': 'lb', 'stks': 'stk',
            'meters': 'm', 'metres': 'm', 'sq.in': 'sq in', 'sq.inch': 'sq in', 'sq. in': 'sq in'}
UNIT_WORDS |= set(UNIT_FIX) | {'sq in', 'm', 'ft.'}
MAX_COL_GAP = 8


def sentence(text):
    """Sentence case for ALL CAPS or Title Case text; mixed text is left alone. Known acronyms stay upper."""
    t = re.sub(r'\s+', ' ', str(text)).strip().rstrip(':').strip()
    t = re.sub(r'\s*\(\d\)\s*$', '', t)
    outside = re.sub(r'\([^)]*\)', ' ', t)
    words = re.findall(r'[A-Za-z]{2,}', outside)
    if not words:
        return t
    if any(w[0].islower() and w not in SMALL for w in words) and not t.isupper():
        return t
    out = re.sub(r'[A-Za-z]+', lambda m: m.group(0).upper() if m.group(0).upper() in ACRONYMS else m.group(0).lower(), t)
    m = re.search(r'[A-Za-z]+', out)
    if m and m.group(0).upper() not in ACRONYMS:
        out = out[:m.start()] + m.group(0).capitalize() + out[m.end():]
    return out


def norm_unit(u):
    u = u.strip().strip('()[]')
    return UNIT_FIX.get(u.lower(), u)


def split_unit(label):
    """'Hole TVD (ft)' -> ('Hole TVD', 'ft') when the parenthesis is a unit."""
    label = re.sub(r'\s*\(\d\)\s*$', '', label).strip()
    m = re.search(r'[:\s]*[\(\[]([^()\[\]]{1,8})[\)\]]\s*$', label)
    if m and (m.group(1).strip().lower() in UNIT_WORDS or '/' in m.group(1)):
        return label[:m.start()].strip(), norm_unit(m.group(1))
    return label.rstrip(': ').strip(), None


def shape(formula, row):
    """Formula with references made row-relative and numbers blanked, to compare rows."""
    text = re.sub(r'"(?:[^"]|"")*"', '"S"', formula)
    enc = str.maketrans('0123456789-', 'abcdefghijm')

    def ref(m):
        if m.group('a') and not m.group('sh'):
            c, r = re.match(r'\$?([A-Z]+)\$?([0-9]+)', m.group('a')).groups()
            dollar = bool(re.match(r'\$?[A-Z]+\$', m.group('a')))
            off = int(r) - row
            return '\x01' + c + ('A' + r if dollar or abs(off) > 2 else 'R' + str(off)).translate(enc) + '\x02'
        return '\x01' + re.sub(r'[0-9]', 'N', m.group(0)).translate(enc) + '\x02'
    text = _REF.sub(ref, text)
    text = re.sub(r'(?<![A-Za-z0-9_.\x01])[0-9]+(?:\.[0-9]+)?', 'N', text)
    return text


class Drafter:
    def __init__(self, name):
        self.wb = Workbook()
        self.sh = self.wb[name]
        self.refs = self.wb.refs()
        m = self.sh.meta()
        self.have_meta = bool(m)
        self.merged = {}
        self.dv = []
        if m:
            for r in m['merged']:
                rg = split_range(r)
                if rg:
                    self.merged[addr_of(rg[0], rg[1])] = rg
            self.dv = validation_cells(m)
        self.consumed = set()
        class Pos(dict):
            def __missing__(self, a):
                return split_addr(a)
        self.pos = Pos(self.sh.positions())
        self.maxcol = max([c for c, r in self.pos.values()] or [1])

    # ---- cell facts --------------------------------------------------
    def text(self, a):
        v = self.sh.v.get(a)
        return v.strip() if isinstance(v, str) and v.strip() else None

    def helper(self, a):
        return is_helper(self.sh, a)

    def fill(self, a):
        st = self.sh.style(a)
        return st[0] if st else ''

    def bold(self, a):
        st = self.sh.style(a)
        return bool(st and st[1])

    def fmt(self, a):
        st = self.sh.style(a)
        return st[3] if st else ''

    def dropdown(self, a):
        for cells, typ, f1 in self.dv:
            if typ == 'list' and a in cells:
                return f1
        return None

    def is_value(self, a, row_c=None):
        """A cell that shows a number or result (not a label)."""
        k = self.sh.kind(a)
        if k == 'formula':
            return a in self.sh.f
        v = self.sh.v.get(a)
        return k == 'const' and isinstance(v, (int, float)) and not isinstance(v, bool)

    def input_blank(self, a):
        return self.sh.kind(a) == 'blank' and (self.dropdown(a) or self.fill(a) in INPUT_FILLS) and self.has_style(a)

    def has_style(self, a):
        return self.sh.style(a) is not None or self.dropdown(a) is not None

    # ---- layout ------------------------------------------------------
    def find_headers(self):
        sh = self.sh
        self.headers = {}      # addr -> (row, lo, hi, text)
        self.title = self.blurb = None
        cand = []
        for a, v in sh.v.items():
            t = self.text(a)
            if not t or len(t) > 80 or self.helper(a):
                continue
            c, r = self.pos[a]
            rg = self.merged.get(a)
            c2 = rg[2] if rg else c
            width = c2 - c + 1
            if any(self.is_value(addr_of(x, r)) for x in range(c2 + 1, c2 + 3)):
                continue
            if width == 1 and (self.is_value(addr_of(c, r + 1)) or (c > 1 and self.is_value(addr_of(c - 1, r)))):
                continue                          # a column head or a unit, not a section header
            fill = self.fill(a)
            colored = fill not in ('', 't0', 'FFFFFF') and fill not in INPUT_FILLS
            letters = re.sub(r'[^A-Za-z]', '', t)
            caps = len(letters) >= 3 and t.upper() == t
            if width >= 2 or colored or (self.bold(a) and caps):
                cand.append((a, r, c, c2, t, width))
        wide = [x for x in cand if x[1] <= 3 and x[5] >= max(4, int(self.maxcol * 0.6))]
        wide.sort(key=lambda x: x[1])
        if wide:
            self.title = wide[0]
            if len(wide) > 1:
                self.blurb = wide[1]
        for a, r, c, c2, t, w in cand:
            if (self.title and a == self.title[0]) or (self.blurb and a == self.blurb[0]):
                continue
            if re.match(r'^notes?\s*:?$', t, re.I):
                self.notes_hdr = (r, c)
                self.consumed.add(a)
                continue
            self.headers[a] = [r, c, c2 if (self.merged.get(a) and w >= 2) else None, t]
        # blurb fallback: a long text in rows 1-4, not a header
        if not self.blurb:
            for a, v in sorted(sh.v.items(), key=lambda kv: self.pos[kv[0]][::-1]):
                t = self.text(a)
                c, r = self.pos[a]
                if t and r <= 4 and len(t) > 20 and a not in self.headers and (not self.title or a != self.title[0]) \
                        and not any(self.is_value(addr_of(x, r)) for x in range(1, self.maxcol + 1)) and ' ' in t \
                        and not re.search(r'green|yellow|blue|colou?r', t, re.I):
                    self.blurb = (a, r, c, c, t, 1)
                    break
        # unmerged header band: to the next header on the same row
        for a, h in self.headers.items():
            if h[2] is None:
                nxt = [o[1] for b, o in self.headers.items() if o[0] == h[0] and o[1] > h[1]]
                h[2] = (min(nxt) - 1) if nxt else 16384
        for a in list(self.headers):
            self.consumed.add(a)
        if self.title:
            self.consumed.add(self.title[0])
        if self.blurb:
            self.consumed.add(self.blurb[0])

    def section_for(self, row, col):
        best = None
        for a, (r, lo, hi, t) in self.headers.items():
            if r <= row and lo <= col <= hi:
                if best is None or r > best[0] or (r == best[0] and lo > best[1]):
                    best = (r, lo, a)
        return best[2] if best else None

    # ---- table detection --------------------------------------------
    def find_tables(self):
        sh = self.sh
        rows = {}
        for a in list(sh.f) + [x for x in sh.v if self.is_value(x)]:
            if self.helper(a) or not self.is_value(a):
                continue
            c, r = self.pos[a]
            rows.setdefault(r, {})[c] = a
        sig = {}
        for r, cs in rows.items():
            if len(cs) < 2:
                continue
            sig[r] = tuple(sorted((c, ('F' + shape(sh.f[a], r)) if a in sh.f else 'I') for c, a in cs.items()))
        tables = []
        rs = sorted(sig)
        i = 0
        while i < len(rs):
            j = i
            while j + 1 < len(rs) and rs[j + 1] == rs[j] + 1 and sig[rs[j + 1]] == sig[rs[i]]:
                j += 1
            n = j - i + 1
            if n >= 3:
                r0, r1 = rs[i], rs[j]
                cols = [c for c, _ in sig[r0]]
                heads = self.table_heads(r0, cols)
                has_head = sum(1 for c in cols if heads[c][0]) * 2 >= len(cols)
                left = self.left_text_col(r0, r1, min(cols))
                if has_head or n >= 6:
                    if not (left and not has_head and n < 6):
                        tables.append((r0, r1, cols, heads, left))
            i = j + 1
        for r0, r1, cols, heads, left in tables:
            self.build_table(r0, r1, cols, heads, left)

    def table_heads(self, r0, cols):
        """{col: (head, unit)} from the row above the run (or two rows when the lower one holds units)."""
        def row_texts(r):
            return {c: self.text(addr_of(c, r)) for c in cols}
        up1 = row_texts(r0 - 1) if r0 > 1 else {}
        up2 = row_texts(r0 - 2) if r0 > 2 else {}
        t1 = [t for t in up1.values() if t]
        t2 = [t for t in up2.values() if t]
        out = {}
        unit_row = t1 and t2 and all(len(t) <= 8 and (t.lower() in UNIT_WORDS or '/' in t) for t in t1)
        for c in cols:
            h = up2.get(c) if unit_row else up1.get(c)
            u = norm_unit(up1[c]) if unit_row and up1.get(c) else None
            if h and not self.is_header_cell(addr_of(c, r0 - (2 if unit_row else 1))):
                label, u2 = split_unit(h)
                out[c] = (sentence(label), u or u2)
            else:
                out[c] = (None, None)
        return out

    def is_header_cell(self, a):
        return a in self.headers

    def left_text_col(self, r0, r1, cmin):
        for k in range(1, 4):
            c = cmin - k
            if c < 1:
                return None
            if all(self.sh.kind(addr_of(c, r)) == 'blank' for r in range(r0, r1 + 1)):
                continue
            if all(self.text(addr_of(c, r)) for r in range(r0, r1 + 1)):
                return c
            return None
        return None

    def build_table(self, r0, r1, cols, heads, left):
        sh = self.sh
        allcols = ([left] if left else []) + cols
        spec_cols = []
        nformula = 0
        for c in allcols:
            cells = [addr_of(c, r) for r in range(r0, r1 + 1)]
            if any(a in self.consumed for a in cells):
                continue
            kinds = [sh.kind(a) for a in cells]
            if all(k == 'blank' for k in kinds):
                continue
            head, unit = heads.get(c, (None, None)) if c != left else (None, None)
            if c == left:
                h = self.text(addr_of(c, r0 - 1)) if r0 > 1 else None
                head = sentence(h) if h and addr_of(c, r0 - 1) not in self.headers else None
            sample = next((sh.value(a) for a in cells if sh.kind(a) != 'blank'), None)
            col = {'col': col_letters(c), 'head': head or col_letters(c)}
            if unit:
                col['unit'] = unit
            first = next((a for a in cells if sh.kind(a) != 'blank'), cells[0])
            consts = [sh.v[a] for a in cells if a in sh.v]
            if all(isinstance(v, str) for v in consts) and consts and not any(k == 'formula' for k in kinds):
                col['kind'] = 'text'
            elif any(k == 'formula' and isinstance(sh.value(a), str) for a, k in zip(cells, kinds)):
                col['kind'] = 'text'
            else:
                if is_date_format(self.fmt(first)):
                    col['kind'] = 'datetime'
                col['dp'] = dp_from_format(self.fmt(first), sample) if 'kind' not in col else 2
                if col.get('kind') == 'datetime':
                    col.pop('dp')
            f1 = self.dropdown(cells[0])
            if f1 and all(self.dropdown(a) == f1 for a in cells):
                ch = list_choices(self.wb, sh, f1)
                if ch and all((not isinstance(sh.v.get(a), str)) or sh.v[a].lower() in [x.lower() for x in ch] for a in cells):
                    col['kind'], col['choices'] = 'choice', ch
                    col.pop('dp', None)
            if col.get('kind') in ('text', 'choice', 'datetime'):
                col.pop('dp', None)
            nformula += sum(1 for k in kinds if k == 'formula')
            spec_cols.append(col)
        if not spec_cols:
            return
        item = {'type': 'table', 'columns': spec_cols, 'firstRow': r0, 'lastRow': r1}
        if left and spec_cols and spec_cols[0]['col'] == col_letters(left):
            item['layout'] = 'cards'
            item['titleColumn'] = spec_cols[0]['col']
        elif len(spec_cols) > 5:
            item['layout'] = 'cards'
            item['titleColumn'] = spec_cols[0]['col']
        if nformula == 0 and r1 - r0 >= 4:
            item['grow'] = True
        for c in allcols:
            for r in range(r0, r1 + 1):
                self.consumed.add(addr_of(c, r))
        for c in cols:
            for r in (r0 - 1, r0 - 2):
                if r >= 1:
                    self.consumed.add(addr_of(c, r))
        anchor_c = min(allcols)
        self.tables.append((r0, anchor_c, item))

    # ---- items -------------------------------------------------------
    def label_for(self, a):
        c, r = self.pos[a]
        sh = self.sh
        for k in range(1, MAX_COL_GAP + 1):
            if c - k < 1:
                break
            x = addr_of(c - k, r)
            if sh.kind(x) == 'blank':
                continue
            if self.text(x):
                if k >= 1 and c - k - 1 >= 1 and self.is_value(addr_of(c - k - 1, r)) and len(self.text(x)) <= 10:
                    return None, None            # a unit of the value on its left
                return x, self.text(x)
            if self.is_value(x) and k == 1:       # several value columns share one row label
                for j in range(k + 1, MAX_COL_GAP + 1):
                    if c - j < 1:
                        break
                    y = addr_of(c - j, r)
                    if self.text(y):
                        head = self.col_head(c, r)
                        base = split_unit(sentence(self.text(y)))[0]
                        return y, base + (f' ({head})' if head else '')
            return None, None
        for k in range(1, 5):                    # above, same column
            if r - k < 1:
                break
            x = addr_of(c, r - k)
            if sh.kind(x) == 'blank':
                continue
            if self.text(x) and x not in self.headers:
                return x, self.text(x)
            break
        return None, None

    def col_head(self, c, r):
        """A unit-like word heading column c above row r (Feet, Inches, Meters, ...), else None."""
        for k in range(1, 15):
            if r - k < 1:
                return None
            t = self.text(addr_of(c, r - k))
            if t:
                u = norm_unit(t)
                return u if u.lower() in UNIT_WORDS and len(u) <= 8 else None
        return None

    def unit_for(self, a):
        c, r = self.pos[a]
        x = addr_of(c + 1, r)
        t = self.text(x)
        if t and len(t) <= 10 and not self.is_value(addr_of(c + 2, r)) and x not in self.headers \
                and not self.input_blank(addr_of(c + 2, r)):
            self.consumed.add(x)
            return norm_unit(t)
        return self.col_head(c, r)

    def make_items(self):
        sh = self.sh
        cells = {}
        for a in sh.f:
            cells[a] = 'F'
        for a, v in sh.v.items():
            if isinstance(v, bool) or isinstance(v, dict):
                continue
            if isinstance(v, (int, float)):
                cells[a] = 'N'
            elif isinstance(v, str) and v.strip() and (self.dropdown(a) or (self.fill(a) in INPUT_FILLS)):
                cells[a] = 'T'
        if self.have_meta:
            for a in list(self.sh.meta()['cells']):
                if a not in cells and sh.kind(a) == 'blank' and self.input_blank(a):
                    cells[a] = 'B'
            for dvc, typ, f1 in self.dv:
                if typ == 'list':
                    for a in dvc:
                        if sh.kind(a) == 'blank' and a not in cells and self.has_style(a) and len(dvc) < 200 \
                                and self.fill(a) in INPUT_FILLS:
                            cells[a] = 'B'
        order = sorted(cells, key=lambda a: (self.pos.get(a) or split_addr(a))[::-1])
        for a in order:
            if a in self.consumed or self.helper(a):
                continue
            kind = cells[a]
            c, r = split_addr(a)
            if kind == 'N' and not self.refs.referenced(sh.name, a, direct=True):
                continue
            if kind == 'T' and not (self.dropdown(a) or self.refs.referenced(sh.name, a, direct=True)):
                continue
            if kind == 'F':
                val = sh.value(a)
                if isinstance(val, str) and len(val) <= 8 and c > 1 and self.is_value(addr_of(c - 1, r)):
                    continue                    # a computed unit label
            la, label = self.label_for(a)
            if kind in ('T', 'B') and la is None:
                continue
            if label is None:
                label, lunit = f'Cell {a}', None
            else:
                label, lunit = split_unit(sentence(label))
            if la:
                self.consumed.add(la)
            unit = self.unit_for(a) or lunit
            item = self.make_item(a, kind, label, unit)
            if item:
                self.consumed.add(a)
                self.items.append((r, c, la and self.pos[la][0] or c, item))

    def make_item(self, a, kind, label, unit):
        sh = self.sh
        val = sh.value(a)
        fmt = self.fmt(a)
        base = {'cell': a, 'label': label}
        if unit:
            base['unit'] = unit
        if kind == 'F':
            f = sh.f[a]
            pl = pure_link(f)
            if pl and pl[0] != sh.name and self.wb.get(pl[0]):
                it = {'type': 'link', **base, 'dp': dp_from_format(fmt, val)}
                return it
            if not has_refs(f, self.wb):
                return self.input_item(a, base, val, fmt)
            it = {'type': 'out', **base, 'dp': dp_from_format(fmt, val)}
            if isinstance(val, str):
                it.pop('dp')
            if self.bold(a) and self.fill(a) not in ('', 't0', 'FFFFFF'):
                it['strong'] = True
            return it
        return self.input_item(a, base, val, fmt)

    def input_item(self, a, base, val, fmt):
        it = {'type': 'in', **base}
        f1 = self.dropdown(a)
        if f1:
            it.pop('unit', None)
        if f1:
            ch = list_choices(self.wb, self.sh, f1)
            if ch and (not isinstance(val, str) or val.strip().lower() in [x.lower() for x in ch]):
                it['kind'], it['choices'] = 'choice', ch
                return it
        if isinstance(val, str):
            it['kind'] = 'text'
        elif isinstance(val, (int, float)) and is_date_format(fmt):
            it['kind'] = 'datetime'
        return it

    # ---- notes -------------------------------------------------------
    def find_notes(self):
        notes = []
        hdr = getattr(self, 'notes_hdr', None)
        for a in self.sh.v:
            if self.text(a) and re.match(r'^notes?\s*:?$', self.text(a), re.I) and not self.helper(a):
                hdr = hdr or (self.pos[a][1], self.pos[a][0])
                self.consumed.add(a)
        for a, v in sorted(self.sh.v.items(), key=lambda kv: self.pos[kv[0]][::-1]):
            t = self.text(a)
            if not t or a in self.consumed or self.helper(a):
                continue
            c, r = self.pos[a]
            if any(self.is_value(addr_of(x, r)) for x in range(1, self.maxcol + 1)):
                continue
            bullet = re.match(r'^\s*[•*·\-–]\s*', t)
            under = hdr and r > hdr[0] and c >= hdr[1] and len(t) > 12
            longline = len(t) >= 60 and len(t.split()) >= 8
            if re.search(r'green|yellow|blue|bright|colou?r', t, re.I) and ('cells' in t.lower()):
                continue
            if bullet or under or longline:
                notes.append(re.sub(r'^\s*[•*·\-–]\s*', '', t).strip())
                self.consumed.add(a)
        return notes[:15]

    # ---- assemble ----------------------------------------------------
    def run(self, gid):
        sh = self.sh
        self.items, self.tables = [], []
        self.find_headers()
        self.find_tables()
        self.make_items()
        notes = self.find_notes()
        title = sentence(sh.name) if sh.name.isupper() else sh.name
        blurb = sentence(self.blurb[4]) if self.blurb else f'TODO one-line blurb for {title}'
        entries = []   # (section addr, row, col, item)
        for r, c, lc, it in self.items:
            entries.append((self.section_for(r, lc), r, c, it))
        for r, c, it in self.tables:
            entries.append((self.section_for(r, c), r, c, it))
        hero = self.pick_hero(entries, title)
        if hero:
            entries = [e for e in entries if e[3] is not hero[0]]
        groups = {}
        for s, r, c, it in entries:
            groups.setdefault(s, []).append((r, c, it))
        sections = []
        for s, its in groups.items():
            its.sort(key=lambda x: (x[0], x[1]))
            hdr = self.headers.get(s)
            only_tables = all(i[2]['type'] == 'table' for i in its)
            has_input = any(i[2]['type'] == 'in' for i in its)
            key = (only_tables, 0 if has_input else 1, hdr[1] if hdr else 0, hdr[0] if hdr else 0)
            sec = {'items': [i[2] for i in its]}
            if hdr:
                sec = {'title': sentence(hdr[3]), **sec}
            sections.append((key, sec))
        sections.sort(key=lambda x: x[0])
        spec = {'sheet': sh.name, 'id': slug(sh.name), 'title': title, 'blurb': blurb, 'group': gid,
                'icon': 'calculate', 'tint': 'blue'}
        if hero:
            h = dict(hero[0])
            h['type'] = 'out'
            spec['hero'] = h
        spec['sections'] = [s for _, s in sections]
        if not spec['sections']:
            spec['sections'] = [{'title': 'TODO', 'items': [{'type': 'note', 'text': 'Nothing detected; author by hand.'}]}]
        if notes:
            spec['notes'] = notes
        return spec

    def pick_hero(self, entries, title):
        tn = re.sub(r'[^a-z]', '', title.lower())
        best = None
        for s, r, c, it in entries:
            if it['type'] != 'out':
                continue
            val = self.sh.value(it['cell'])
            if not isinstance(val, (int, float)) or isinstance(val, bool):
                continue
            ln = re.sub(r'[^a-z]', '', it['label'].lower())
            fill = self.fill(it['cell'])
            if ln and (ln == tn or (ln in tn and len(ln) > 6)):
                return (it, r)
            if it.get('strong') and best is None and not self.refs.referenced(self.sh.name, it['cell']):
                best = (it, r)
        return best


def main(argv):
    args = [a for a in argv]
    gid = 'TODO'
    if '--group' in args:
        i = args.index('--group')
        gid = args[i + 1]
        del args[i:i + 2]
    if len(args) != 1:
        print(__doc__, file=sys.stderr)
        return 2
    wb = Workbook()
    if wb.get(args[0]) is None:
        print(f'no sheet "{args[0]}"; sheets: {", ".join(wb.sheets)}', file=sys.stderr)
        return 1
    d = Drafter(args[0])
    if not d.have_meta:
        print('warning: no style cache (openpyxl or xlsx missing); drafting without styles', file=sys.stderr)
    if not d.sh.visible:
        print('warning: sheet is hidden in the workbook', file=sys.stderr)
    spec = d.run(gid)
    print(json.dumps(spec, indent=2, ensure_ascii=False))
    return 0


if __name__ == '__main__':
    sys.exit(main(sys.argv[1:]))
