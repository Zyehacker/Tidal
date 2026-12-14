#!/usr/bin/env python3
"""Offline V6 contrast analyzer for Tidal UI test screenshots + validator JSONs."""

from __future__ import annotations

import argparse
import json
import statistics
from pathlib import Path
from PIL import Image


def srgb_to_linear(channel: float) -> float:
    c = channel / 255.0
    return c / 12.92 if c <= 0.04045 else ((c + 0.055) / 1.055) ** 2.4


def relative_luminance(rgb: tuple[int, int, int]) -> float:
    r, g, b = rgb
    return (
        0.2126 * srgb_to_linear(r)
        + 0.7152 * srgb_to_linear(g)
        + 0.0722 * srgb_to_linear(b)
    )


def contrast_ratio(c1: tuple[int, int, int], c2: tuple[int, int, int]) -> float:
    l1 = relative_luminance(c1)
    l2 = relative_luminance(c2)
    lighter, darker = max(l1, l2), min(l1, l2)
    return (lighter + 0.05) / (darker + 0.05)


def sample_region_median(pixels, w: int, h: int, x0: int, y0: int, x1: int, y1: int) -> tuple[int, int, int]:
    rs, gs, bs = [], [], []
    for y in range(max(0, y0), min(h, y1)):
        for x in range(max(0, x0), min(w, x1)):
            r, g, b = pixels[x, y][:3]
            rs.append(r)
            gs.append(g)
            bs.append(b)
    if not rs:
        return (0, 0, 0)
    return (
        int(statistics.median(rs)),
        int(statistics.median(gs)),
        int(statistics.median(bs)),
    )


def sample_background(pixels, w: int, h: int, x0: int, y0: int, x1: int, y1: int) -> tuple[int, int, int]:
    rs, gs, bs = [], [], []
    pad = 2
    for y in range(max(0, y0 - pad), min(h, y1 + pad)):
        for x in range(max(0, x0 - pad), min(w, x1 + pad)):
            if x0 <= x < x1 and y0 <= y < y1:
                continue
            r, g, b = pixels[x, y][:3]
            rs.append(r)
            gs.append(g)
            bs.append(b)
    if not rs:
        return sample_region_median(pixels, w, h, x0, y0, x1, y1)
    return (
        int(statistics.median(rs)),
        int(statistics.median(gs)),
        int(statistics.median(bs)),
    )


def sample_foreground(
    pixels, w: int, h: int, x0: int, y0: int, x1: int, y1: int, bg: tuple[int, int, int]
) -> tuple[int, int, int]:
    bg_lum = relative_luminance(bg)
    candidates = []
    for y in range(max(0, y0), min(h, y1)):
        for x in range(max(0, x0), min(w, x1)):
            rgb = pixels[x, y][:3]
            diff = abs(relative_luminance(rgb) - bg_lum)
            candidates.append((diff, rgb))
    if not candidates:
        return bg
    candidates.sort(key=lambda item: item[0], reverse=True)
    top_n = max(1, len(candidates) // 8)
    top_pixels = [c[1] for c in candidates[:top_n]]
    return (
        int(statistics.median([p[0] for p in top_pixels])),
        int(statistics.median([p[1] for p in top_pixels])),
        int(statistics.median([p[2] for p in top_pixels])),
    )


def analyze_case(json_path: Path, png_path: Path) -> dict:
    data = json.loads(json_path.read_text(encoding="utf-8"))
    img = Image.open(png_path).convert("RGB")
    pixels = img.load()
    pw, ph = img.size
    gui_w = max(1, int(data.get("guiWidth", pw)))
    gui_h = max(1, int(data.get("guiHeight", ph)))
    sx = pw / gui_w
    sy = ph / gui_h

    v6_violations = []
    min_ratio = 21.0
    checked = 0

    for idx, tr in enumerate(data.get("textRects", [])):
        x0 = int(round(tr["x"] * sx))
        y0 = int(round(tr["y"] * sy))
        x1 = max(x0 + 1, int(round((tr["x"] + tr["width"]) * sx)))
        y1 = max(y0 + 1, int(round((tr["y"] + tr["height"]) * sy)))
        if x1 <= 0 or y1 <= 0 or x0 >= pw or y0 >= ph:
            continue

        bg = sample_background(pixels, pw, ph, x0, y0, x1, y1)
        fg = sample_foreground(pixels, pw, ph, x0, y0, x1, y1, bg)
        ratio = contrast_ratio(fg, bg)

        scale = float(tr.get("scale", 1.0))
        phys_h = float(tr.get("physicalHeight", 12.0))
        is_large = scale >= 1.25 or phys_h >= 18.0
        threshold = 3.0 if is_large else 4.5

        checked += 1
        if ratio < min_ratio:
            min_ratio = ratio
        if ratio < threshold:
            v6_violations.append({
                "index": idx,
                "rect": {"x": tr["x"], "y": tr["y"], "width": tr["width"], "height": tr["height"]},
                "ratio": round(ratio, 2),
                "threshold": threshold,
                "fg": fg,
                "bg": bg,
                "owner": tr.get("owner", ""),
            })

    return {
        "case": json_path.stem,
        "checkedTexts": checked,
        "minRatio": round(min_ratio, 2) if checked > 0 else None,
        "v6Count": len(v6_violations),
        "violations": v6_violations[:25],
    }


def main() -> int:
    parser = argparse.ArgumentParser(description="Analyze V6 contrast for UI test outputs.")
    parser.add_argument(
        "--dir",
        type=Path,
        default=Path("fabric/26.2/run/ui-report"),
        help="Directory containing <case>.png and <case>.json",
    )
    args = parser.parse_args()
    report_dir: Path = args.dir
    if not report_dir.exists():
        print(f"Report directory does not exist: {report_dir}")
        return 1

    results = []
    total_v6 = 0
    cases_with_v6 = 0

    for json_path in sorted(report_dir.glob("*.json")):
        if json_path.name in ("summary.json", "contrast_summary.json"):
            continue
        png_path = json_path.with_suffix(".png")
        if not png_path.exists():
            continue
        res = analyze_case(json_path, png_path)
        results.append(res)
        total_v6 += res["v6Count"]
        if res["v6Count"] > 0:
            cases_with_v6 += 1

    out = {
        "totalCases": len(results),
        "casesWithV6": cases_with_v6,
        "totalV6Violations": total_v6,
        "cases": results,
    }
    out_path = report_dir / "contrast_summary.json"
    out_path.write_text(json.dumps(out, indent=2), encoding="utf-8")
    print(f"V6 contrast: {total_v6} violations across {cases_with_v6}/{len(results)} cases -> {out_path}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
