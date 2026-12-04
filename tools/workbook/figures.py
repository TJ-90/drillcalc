"""Export a sheet's own drawing (lines, boxes and letters drawn in Excel) as a figure the app can draw.

    .venv/bin/python tools/workbook/figures.py            write every figure in FIGURES
    .venv/bin/python tools/workbook/figures.py --png DIR  also render each to DIR/<id>.png, to look at

A figure is the workbook's, not ours: nothing is added, moved or renamed. Shapes are kept if they lie in the stretch of
the sheet the figure occupies (FIGURES gives it in EMU, read off the drawing), so labels that belong to cells beside
the figure are left to the spec. Output: core/src/main/resources/com/drillcalc/core/figures/<id>.json, generated; never
edit it by hand.
"""
import json, posixpath, re, sys, zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
XLSX = ROOT / 'ALL_IN_1_KILL_SHEET.xlsx'
OUT = ROOT / 'core/src/main/resources/com/drillcalc/core/figures'
EMU = 9525.0            # EMU per pixel at 96 dpi; a figure's unit is that pixel

# id (the spec's id) -> sheet and the box of the sheet, in EMU, that holds the figure: (left, top, right, bottom)
FIGURES = {
    'flange-slide-rule': dict(sheet='Flange-Slide rule', box=(2900000, 150000, 6650000, 3150000)),
}


def drawing_xml(z, sheet):
    wb = z.read('xl/workbook.xml').decode()
    rels = {re.search(r'Id="([^"]+)"', t).group(1): re.search(r'Target="([^"]+)"', t).group(1)
            for t in re.findall(r'<Relationship [^>]*>', z.read('xl/_rels/workbook.xml.rels').decode())}
    rid = dict(re.findall(r'<sheet [^>]*name="([^"]+)"[^>]*r:id="(rId\d+)"', wb))[sheet.replace('&', '&amp;')]
    part = posixpath.normpath('xl/' + rels[rid])
    srels = z.read(posixpath.dirname(part) + '/_rels/' + posixpath.basename(part) + '.rels').decode()
    target = re.search(r'Target="([^"]*drawing\d+\.xml)"', srels).group(1)
    return z.read(posixpath.normpath(posixpath.dirname(part) + '/' + target)).decode()


def shapes(xml):
    """Every shape with a place: where it is, how it is drawn, and the sheet row its anchor starts on."""
    for anchor in re.findall(r'<xdr:(?:twoCellAnchor|oneCellAnchor)[^>]*>(.*?)</xdr:(?:twoCellAnchor|oneCellAnchor)>', xml, re.S):
        found = re.search(r'<xdr:sp [^>]*>(.*?)</xdr:sp>', anchor, re.S)
        if not found:
            continue
        body = found.group(1)
        row = int(re.search(r'<xdr:from>.*?<xdr:row>(\d+)</xdr:row>', anchor, re.S).group(1)) + 1      # 1-based, as Excel shows it
        sp = re.search(r'<xdr:spPr>(.*?)</xdr:spPr>', body, re.S)
        xf = sp and re.search(r'<a:xfrm([^>]*)><a:off x="(-?\d+)" y="(-?\d+)"/><a:ext cx="(\d+)" cy="(\d+)"/>', sp.group(1))
        if not xf:
            continue
        flips, x, y, w, h = xf.group(1), *map(int, xf.groups()[1:])
        geom = re.search(r'prstGeom prst="([^"]+)"', sp.group(1)).group(1)
        ln = re.search(r'<a:ln[^>]*>(.*?)</a:ln>', sp.group(1), re.S)
        stroke = ln and re.search(r'<a:solidFill><a:srgbClr val="([0-9A-Fa-f]{6})"', ln.group(1))
        fill = re.search(r'<a:solidFill><a:srgbClr val="([0-9A-Fa-f]{6})"', re.sub(r'<a:ln[^>]*>.*?</a:ln>', '', sp.group(1), flags=re.S))
        # One box holds one label; a letter typed over itself ("B", then "B" again) is still that letter.
        text = ' '.join(dict.fromkeys(w for t in re.findall(r'<a:t>([^<]*)</a:t>', body) for w in t.split()))
        yield dict(geom=geom, x=x, y=y, w=w, h=h, flipH='flipH="1"' in flips, flipV='flipV="1"' in flips,
                   stroke=stroke.group(1).upper() if stroke else None, fill=fill.group(1).upper() if fill else None,
                   dash=bool(ln and re.search(r'<a:prstDash val="(?!solid")', ln.group(1))),
                   head=bool(ln and re.search(r'<a:headEnd type="(?!none")', ln.group(1))),
                   tail=bool(ln and re.search(r'<a:tailEnd type="(?!none")', ln.group(1))),
                   text=text, row=row)


def export(fid, cfg, z):
    left, top, right, bottom = cfg['box']
    every = list(shapes(drawing_xml(z, cfg['sheet'])))
    kept = [s for s in every if left <= s['x'] and s['x'] + s['w'] <= right and top <= s['y'] and s['y'] + s['h'] <= bottom]
    # Beside the figure the sheet repeats each letter next to the row that holds its value: letter -> that row.
    letters = {s['text'] for s in kept if s['text']}
    keys = {s['text']: s['row'] for s in every if s['x'] >= right and s['text'] in letters}
    lines, boxes = [], []
    for order, s in enumerate(kept):
        if s['geom'] == 'line':
            if (s['w'] == 0 and s['h'] == 0) or not s['stroke']:
                continue                                    # a collapsed leftover, or a line with no ink
            x1, x2 = (s['x'] + s['w'], s['x']) if s['flipH'] else (s['x'], s['x'] + s['w'])
            y1, y2 = (s['y'] + s['h'], s['y']) if s['flipV'] else (s['y'], s['y'] + s['h'])
            lines.append(dict(z=order, x1=x1, y1=y1, x2=x2, y2=y2, color=s['stroke'], dash=s['dash'], start=s['head'], end=s['tail']))
        elif s['w'] and s['h'] and (s['stroke'] or s['fill'] or s['text']):
            boxes.append(dict(z=order, x=s['x'], y=s['y'], w=s['w'], h=s['h'], fill=s['fill'], stroke=s['stroke'], text=s['text'] or None))
    xs = [v for l in lines for v in (l['x1'], l['x2'])] + [v for b in boxes for v in (b['x'], b['x'] + b['w'])]
    ys = [v for l in lines for v in (l['y1'], l['y2'])] + [v for b in boxes for v in (b['y'], b['y'] + b['h'])]
    pad = 6 * EMU
    x0, y0 = min(xs) - pad, min(ys) - pad

    def px(v, origin):
        return round((v - origin) / EMU, 1)
    fig = dict(
        width=px(max(xs) + pad, x0), height=px(max(ys) + pad, y0), keys=dict(sorted(keys.items())),
        lines=[{**{k: v for k, v in l.items() if v is not False and v is not None}, 'x1': px(l['x1'], x0), 'y1': px(l['y1'], y0), 'x2': px(l['x2'], x0), 'y2': px(l['y2'], y0)} for l in lines],
        boxes=[{**{k: v for k, v in b.items() if v is not None}, 'x': px(b['x'], x0), 'y': px(b['y'], y0), 'w': round(b['w'] / EMU, 1), 'h': round(b['h'] / EMU, 1)} for b in boxes],
    )
    OUT.mkdir(parents=True, exist_ok=True)
    (OUT / f'{fid}.json').write_text(json.dumps(fig, separators=(',', ':')) + '\n')
    return fig


def render(fig, path, scale=3):
    from PIL import Image, ImageDraw
    im = Image.new('RGB', (int(fig['width'] * scale), int(fig['height'] * scale)), 'white')
    d = ImageDraw.Draw(im)
    for b in fig['boxes']:
        box = [b['x'] * scale, b['y'] * scale, (b['x'] + b['w']) * scale, (b['y'] + b['h']) * scale]
        d.rectangle(box, fill='#' + b['fill'] if b.get('fill') else None, outline='#' + b['stroke'] if b.get('stroke') else None)
        if b.get('text'):
            d.text((box[0] + 4, box[1] + 2), b['text'], fill='black')
    for l in fig['lines']:
        d.line([l['x1'] * scale, l['y1'] * scale, l['x2'] * scale, l['y2'] * scale], fill='#' + l['color'], width=2)
        for end, on in ((('x1', 'y1'), l.get('start')), (('x2', 'y2'), l.get('end'))):
            if on:
                cx, cy = l[end[0]] * scale, l[end[1]] * scale
                d.ellipse([cx - 4, cy - 4, cx + 4, cy + 4], fill='#' + l['color'])
    im.save(path)


def main(argv):
    with zipfile.ZipFile(XLSX) as z:
        for fid, cfg in FIGURES.items():
            fig = export(fid, cfg, z)
            print(f"{fid}: {fig['width']} x {fig['height']} px, {len(fig['lines'])} lines, {len(fig['boxes'])} boxes, text: "
                  + ' '.join(b['text'] for b in fig['boxes'] if b.get('text')) + f"; rows {fig['keys']}")
            if '--png' in argv:
                render(fig, str(Path(argv[argv.index('--png') + 1]) / f'{fid}.png'))


if __name__ == '__main__':
    main(sys.argv[1:])
