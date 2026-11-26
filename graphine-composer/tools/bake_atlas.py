#!/usr/bin/env python3
"""Offline atlas baking for Graphine. Not used at runtime.

Composer UI icons use packaged SVG resources through DrawContext.image; the icon-atlas command
remains available for legacy IconSource clients.

  Fonts:  python bake_atlas.py font  --font Inter-Regular.ttf --out build/atlas
  Icons:  python bake_atlas.py icons --svg-dir assets/tidal-ui-pack --out build/atlas [--bitmap-dir pngs/]
          python bake_atlas.py icons --png-dir already_baked_msdf_pngs/ --out build/atlas   (pack only)

Requires: Pillow. For real baking also msdf-atlas-gen (fonts) and msdfgen (icons) on PATH.
The exact msdfgen / msdf-atlas-gen flags are passed through below; verify them with `--help` of the
version you installed. This script was exercised only in pack-only mode with synthetic PNGs.
"""
import argparse, json, math, shutil, subprocess, sys, tempfile
from pathlib import Path
from PIL import Image

DEFAULT_FONT_CHARSET = (
    "[32, 126], [160, 591], [8192, 8303], [8592, 8703], [8722, 8722], [8734, 8734]"
)


def run(cmd):
    print("+", " ".join(map(str, cmd)))
    subprocess.run(cmd, check=True)


def bake_font(a):
    out = Path(a.out); out.mkdir(parents=True, exist_ok=True)
    args = [a.msdf_atlas_gen, "-font", a.font, "-type", "msdf", "-format", "png",
            "-imageout", str(out / "font_atlas.png"), "-json", str(out / "font_atlas.json"),
            "-size", str(a.size), "-pxrange", str(a.pxrange), "-yorigin", "top"]
    args += ["-charset", a.charset] if a.charset else ["-chars", DEFAULT_FONT_CHARSET]
    run(args)
    print("wrote", out / "font_atlas.png", out / "font_atlas.json")


def shelf_pack(images, max_width, padding):
    """images: list of (id, PIL.Image, mode). Returns placements and atlas size (power-of-two height)."""
    order = sorted(images, key=lambda t: -t[1].height)
    x = y = row_h = 0
    placed = []
    used_w = 0
    for icon_id, img, mode in order:
        w, h = img.size
        if x + w + padding > max_width:
            x = 0; y += row_h + padding; row_h = 0
        placed.append((icon_id, img, mode, x, y))
        x += w + padding
        row_h = max(row_h, h)
        used_w = max(used_w, x)
    total_h = y + row_h + padding
    width = 1 << max(4, math.ceil(math.log2(max(used_w, 16))))
    height = 1 << max(4, math.ceil(math.log2(max(total_h, 16))))
    return placed, width, height


def bake_icons(a):
    out = Path(a.out); out.mkdir(parents=True, exist_ok=True)
    images = []
    tmp = Path(tempfile.mkdtemp(prefix="graphine_icons_"))
    try:
        if a.svg_dir:
            seen = {}
            for svg in sorted(Path(a.svg_dir).rglob("*.svg")):
                icon_id = svg.stem
                if icon_id in seen:
                    sys.exit(f"duplicate icon id '{icon_id}': {seen[icon_id]} and {svg}. Rename one; ids are never resolved silently.")
                seen[icon_id] = svg
                png = tmp / f"{icon_id}.png"
                run([a.msdfgen, "msdf", "-svg", str(svg), "-o", str(png), "-dimensions", str(a.cell), str(a.cell),
                     "-pxrange", str(a.pxrange), "-autoframe"])
                images.append((icon_id, Image.open(png).convert("RGBA"), "msdf"))
        if a.png_dir:
            for png in sorted(Path(a.png_dir).glob("*.png")):
                images.append((png.stem, Image.open(png).convert("RGBA"), "msdf"))
        if a.bitmap_dir:
            for png in sorted(Path(a.bitmap_dir).glob("*.png")):
                images.append((png.stem, Image.open(png).convert("RGBA"), "bitmap"))
        ids = [i[0] for i in images]
        dup = {i for i in ids if ids.count(i) > 1}
        if dup:
            sys.exit(f"duplicate icon ids across inputs: {sorted(dup)}")
        if not images:
            sys.exit("no icons found")
        placed, width, height = shelf_pack(images, a.max_width, a.padding)
        atlas = Image.new("RGBA", (width, height), (0, 0, 0, 0))
        meta = {}
        for icon_id, img, mode, x, y in placed:
            atlas.paste(img, (x, y))
            meta[icon_id] = {"x": x, "y": y, "w": img.width, "h": img.height, "mode": mode}
        atlas.save(out / "icons_atlas.png")
        (out / "icons_atlas.json").write_text(json.dumps(
            {"width": width, "height": height, "pxRange": a.pxrange, "icons": meta}, indent=2))
        print(f"packed {len(meta)} icons into {width}x{height}")
    finally:
        shutil.rmtree(tmp, ignore_errors=True)


def main():
    p = argparse.ArgumentParser()
    sub = p.add_subparsers(dest="cmd", required=True)
    f = sub.add_parser("font")
    f.add_argument("--font", required=True)
    f.add_argument("--out", required=True)
    f.add_argument("--size", type=int, default=48)
    f.add_argument("--pxrange", type=int, default=6)
    f.add_argument("--charset", default="")
    f.add_argument("--msdf-atlas-gen", default="msdf-atlas-gen")
    f.set_defaults(fn=bake_font)
    i = sub.add_parser("icons")
    i.add_argument("--svg-dir"); i.add_argument("--png-dir"); i.add_argument("--bitmap-dir")
    i.add_argument("--out", required=True)
    i.add_argument("--cell", type=int, default=64)
    i.add_argument("--pxrange", type=int, default=6)
    i.add_argument("--max-width", type=int, default=1024)
    i.add_argument("--padding", type=int, default=2)
    i.add_argument("--msdfgen", default="msdfgen")
    i.set_defaults(fn=bake_icons)
    a = p.parse_args()
    a.fn(a)


if __name__ == "__main__":
    main()
