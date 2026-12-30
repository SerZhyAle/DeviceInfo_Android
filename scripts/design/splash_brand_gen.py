"""Generate the phone splash brand drawable (mark + wordmark + slogan) for every locale.

Modeled on FastMediaSorter's splash_brand_gen.py (S1706, S4784): the Android 12+ splash icon
slot is a 288dp asset whose visible area is a 192dp circle, so all outlines must fit inside that
circle. Driven by generate-splash-brand.ps1.
"""
import argparse
import json
import os
import sys
import xml.etree.ElementTree as ET

from fontTools.ttLib import TTFont
from fontTools.pens.boundsPen import BoundsPen
from fontTools.pens.svgPathPen import SVGPathPen
from fontTools.pens.transformPen import TransformPen

VIEWPORT = 288.0
CIRCLE_R = 96.0
CENTRE = VIEWPORT / 2.0
FIT_MARGIN = 0.96

REPO_ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
SLOGAN_FONT = os.path.join(REPO_ROOT, "assets", "identity", "font", "NotoSerif-Italic.ttf")
SLOGAN_BASELINE = 197.0
SLOGAN_SIZES = [18, 17, 16, 15, 14, 13, 12, 11]

MARK_PIVOT_Y = 98.0
MARK_PLATE_R = 44.0
MARK_SCALE = 0.88
MARK_TRANS_X = CENTRE - 50.0 * MARK_SCALE
MARK_TRANS_Y = MARK_PIVOT_Y - 50.0 * MARK_SCALE
WORDMARK_TEXT = "DeviceInfo"
WORDMARK_BASELINE = 188.0
WORDMARK_SIZES = [22, 21, 20, 19, 18, 17, 16]
WORDMARK_TRANSLATE_Y = -12.0

STRING_KEY = "splash_slogan"
MAX_PATH_BYTES = 32000


def render_line(font_path, text, size, baseline_y):
    """Render one centred line; return (path data, bounds, width) or None."""
    font = TTFont(font_path)
    upm = font["head"].unitsPerEm
    cmap = font.getBestCmap()
    glyphs = font.getGlyphSet()
    hmtx = font["hmtx"]
    scale = size / upm

    missing = [ch for ch in text if cmap.get(ord(ch)) is None]
    if missing:
        joined = ", ".join(repr(ch) for ch in dict.fromkeys(missing))
        raise ValueError(f"no glyph for {joined} in {os.path.basename(font_path)}")

    width = 0.0
    for ch in text:
        gname = cmap[ord(ch)]
        width += hmtx[gname][0] * scale

    pen_x = CENTRE - width / 2.0
    parts = []
    box = [float("inf"), float("inf"), float("-inf"), float("-inf")]
    for ch in text:
        gname = cmap[ord(ch)]
        transform = (scale, 0, 0, -scale, pen_x, baseline_y)
        svg = SVGPathPen(glyphs, ntos=lambda v: f"{v:.1f}")
        glyphs[gname].draw(TransformPen(svg, transform))
        drawn = svg.getCommands()
        if drawn.strip():
            parts.append(drawn)
            bounds = BoundsPen(glyphs)
            glyphs[gname].draw(TransformPen(bounds, transform))
            if bounds.bounds:
                x0, y0, x1, y1 = bounds.bounds
                box = [min(box[0], x0), min(box[1], y0), max(box[2], x1), max(box[3], y1)]
        pen_x += hmtx[gname][0] * scale

    if not parts:
        return None
    return " ".join(parts), tuple(box), width


def inside_circle(bounds, dy=0.0):
    """A rectangle lies inside the 192dp mask circle when all four corners do."""
    x0, y0, x1, y1 = bounds
    y0, y1 = y0 + dy, y1 + dy
    limit = CIRCLE_R * FIT_MARGIN
    for x in (x0, x1):
        for y in (y0, y1):
            if ((x - CENTRE) ** 2 + (y - CENTRE) ** 2) ** 0.5 > limit:
                return False
    return True


def fit_line(text, font_path=SLOGAN_FONT, baseline_y=SLOGAN_BASELINE):
    """Largest candidate size whose outline fits the mask circle."""
    widest = 0.0
    for size in SLOGAN_SIZES:
        rendered = render_line(font_path, text, size, baseline_y)
        if rendered is None:
            return None, None, 0.0
        path_d, bounds, width = rendered
        widest = width
        if inside_circle(bounds):
            return size, path_d, width
    return None, None, widest


def fit_wordmark(font_path):
    """The wordmark at the largest size that fits the mask circle."""
    for size in WORDMARK_SIZES:
        rendered = render_line(font_path, WORDMARK_TEXT, size, WORDMARK_BASELINE)
        if rendered and inside_circle(rendered[1], WORDMARK_TRANSLATE_Y):
            return rendered[0]
    return None


def read_slogan(values_dir):
    """Find splash_slogan across strings*.xml in a values directory."""
    for fname in sorted(os.listdir(values_dir)):
        if not (fname.startswith("strings") and fname.endswith(".xml")):
            continue
        path = os.path.join(values_dir, fname)
        try:
            root = ET.parse(path).getroot()
        except ET.ParseError as exc:
            print(f"  cannot parse {path}: {exc}", file=sys.stderr)
            continue
        for node in root.findall("string"):
            if node.get("name") == STRING_KEY:
                text = "".join(node.itertext()).strip()
                return text.strip('"').replace("\\'", "'")
    return None


def build_xml(slogan_path, wordmark_path, mark_layers):
    plate_top = MARK_PIVOT_Y - MARK_PLATE_R
    plate_bot = MARK_PIVOT_Y + MARK_PLATE_R
    plate_path = (
        f"M{CENTRE:g} {plate_top:.1f}"
        f"A{MARK_PLATE_R:g} {MARK_PLATE_R:g} 0 1 0 {CENTRE:g} {plate_bot:.1f}"
        f"A{MARK_PLATE_R:g} {MARK_PLATE_R:g} 0 1 0 {CENTRE:g} {plate_top:.1f}Z"
    )
    mark_path_elements = []
    for layer in mark_layers:
        alpha_attr = f'\n                    android:fillAlpha="{layer["opacity"]}"' if layer["opacity"] else ""
        fill_type_attr = '\n                    android:fillType="evenOdd"' if layer["fill_rule"] == "evenodd" else ""
        mark_path_elements.append(
            f'                <path\n'
            f'                    android:fillColor="{layer["fill"]}"{alpha_attr}{fill_type_attr}\n'
            f'                    android:pathData="{layer["d"]}" />'
        )
    mark_paths_xml = "\n".join(mark_path_elements)
    return f"""<?xml version="1.0" encoding="utf-8"?>
<!--
    GENERATED by tools/design/generate-splash-brand.ps1 (DEVINF-0061) - do not hand-edit.
    Regenerate after changing `{STRING_KEY}` or the identity master.
    Sized for the Android 12+ splash icon slot: 288dp canvas whose content fits inside the 192dp mask circle.
-->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="288dp"
    android:height="288dp"
    android:viewportWidth="288"
    android:viewportHeight="288">
    <group android:name="splash">
        <group
            android:name="mark"
            android:pivotX="{CENTRE:g}"
            android:pivotY="{MARK_PIVOT_Y:.1f}">
            <path
                android:name="markPlate"
                android:fillColor="@color/ic_launcher_background"
                android:pathData="{plate_path}" />
            <group
                android:scaleX="{MARK_SCALE:g}"
                android:scaleY="{MARK_SCALE:g}"
                android:translateX="{MARK_TRANS_X:.1f}"
                android:translateY="{MARK_TRANS_Y:.1f}">
{mark_paths_xml}
            </group>
        </group>
        <group android:name="wordmark" android:translateY="{WORDMARK_TRANSLATE_Y}">
            <path
                android:name="wordmarkPath"
                android:fillColor="@color/splash_content"
                android:fillAlpha="1"
                android:pathData="{wordmark_path}" />
        </group>
        <group android:name="slogan">
            <path
                android:name="sloganPath"
                android:fillColor="@color/splash_slogan"
                android:fillAlpha="1"
                android:pathData="{slogan_path}" />
        </group>
    </group>
</vector>
"""


def locale_of(values_dir):
    name = os.path.basename(values_dir)
    return "" if name == "values" else name[len("values-"):]


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--res-root", required=True)
    ap.add_argument("--font", required=True)
    ap.add_argument("--slogan-font", default=SLOGAN_FONT)
    ap.add_argument("--mark-svg", required=True)
    ap.add_argument("--shaped-slogans", default=None)
    ap.add_argument("--check", action="store_true")
    args = ap.parse_args()

    shaped_slogans = {}
    if args.shaped_slogans:
        with open(args.shaped_slogans, encoding="utf-8") as fh:
            shaped_slogans = json.load(fh)

    master = ET.parse(args.mark_svg).getroot()
    paths = master.findall("{http://www.w3.org/2000/svg}path")
    if master.get("viewBox") != "0 0 100 100" or len(paths) < 1 or any(not p.get("d") or not p.get("fill") for p in paths):
        print("FAIL identity master must have path layers on the 100-unit grid", file=sys.stderr)
        return 1
    mark_layers = [
        {
            "d": p.attrib["d"],
            "fill": p.attrib["fill"],
            "opacity": p.attrib.get("fill-opacity", ""),
            "fill_rule": p.attrib.get("fill-rule", "nonzero"),
        }
        for p in paths
    ]

    wordmark_path = fit_wordmark(args.font)
    if wordmark_path is None:
        print(f"FAIL wordmark does not fit mask circle down to {WORDMARK_SIZES[-1]}", file=sys.stderr)
        return 1

    values_dirs = sorted(
        os.path.join(args.res_root, d)
        for d in os.listdir(args.res_root)
        if d == "values" or d.startswith("values-")
    )

    changed, failures = [], []
    for values_dir in values_dirs:
        slogan = read_slogan(values_dir)
        if slogan is None:
            continue
        locale = locale_of(values_dir)
        locale_key = locale or "default"
        if locale_key in shaped_slogans:
            entry = shaped_slogans[locale_key]
            if entry.get("text") != slogan:
                failures.append(f"{locale_key}: shaped slogan text mismatch against strings*.xml")
                continue
            slogan_path = entry.get("path") or ""
            bounds = entry.get("bounds")
            size = entry.get("size")
            if not slogan_path or not isinstance(bounds, list) or len(bounds) != 4 or not size:
                failures.append(f"{locale_key}: invalid shaped slogan entry")
                continue
            if not inside_circle(tuple(float(v) for v in bounds)):
                failures.append(f"{locale_key}: shaped slogan bounds exceed mask circle")
                continue
        else:
            try:
                size, slogan_path, width = fit_line(slogan, font_path=args.slogan_font)
            except ValueError as exc:
                failures.append(f"{locale_key}: {exc} (pass via generate-splash-brand.ps1)")
                continue
            if size is None:
                failures.append(
                    f"{locale_key}: {slogan!r} does not fit mask circle down to {SLOGAN_SIZES[-1]} "
                    f"(widest run {width:.0f} units)"
                )
                continue
        if len(slogan_path.encode("utf-8")) > MAX_PATH_BYTES:
            failures.append(
                f"{locale_key}: slogan pathData exceeds {MAX_PATH_BYTES} bytes "
                f"({len(slogan_path.encode('utf-8'))} bytes)"
            )
            continue
        target_dir = os.path.join(args.res_root, "drawable" if not locale else f"drawable-{locale}")
        target = os.path.join(target_dir, "ic_splash_app_brand.xml")
        xml = build_xml(slogan_path, wordmark_path, mark_layers)
        current = open(target, encoding="utf-8").read() if os.path.isfile(target) else None
        if current == xml:
            continue
        changed.append(f"{locale or 'default'} (slogan size {size})")
        if not args.check:
            os.makedirs(target_dir, exist_ok=True)
            with open(target, "w", encoding="utf-8", newline="\n") as fh:
                fh.write(xml)

    for line in failures:
        print(f"FAIL {line}", file=sys.stderr)
    for line in changed:
        print(f"{'would write' if args.check else 'wrote'} {line}")
    if failures or (args.check and changed):
        return 1
    if not changed:
        print("splash brand drawables are in sync")
    return 0


if __name__ == "__main__":
    sys.exit(main())
