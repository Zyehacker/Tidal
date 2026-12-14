#!/usr/bin/env python3
"""Print a per-screen summary table from ui-report/summary.json and contrast_summary.json."""

import json
from collections import defaultdict
from pathlib import Path
import argparse

parser = argparse.ArgumentParser()
parser.add_argument("--dir", type=Path, default=Path("fabric/26.2/run/ui-report"))
args = parser.parse_args()

s = json.loads((args.dir / "summary.json").read_text(encoding="utf-8"))
c_path = args.dir / "contrast_summary.json"
c = json.loads(c_path.read_text(encoding="utf-8")) if c_path.exists() else {"cases": [], "totalV6Violations": 0, "casesWithV6": 0}
v6_map = {x["case"]: x["v6Count"] for x in c["cases"]}

by_screen = defaultdict(lambda: defaultdict(int))
for case in s["cases"]:
    sc = case["screen"]
    by_screen[sc]["cases"] += 1
    v6 = v6_map.get(case["case"], 0)
    if case["violationCount"] > 0 or v6 > 0:
        by_screen[sc]["bad_cases"] += 1
    for r, n in case["violationsByRule"].items():
        by_screen[sc][r] += n
    by_screen[sc]["V6"] += v6

print(f"TOTALS: {s['totalCases']} cases | validator violations: {s['totalViolations']} ({s['casesWithViolations']} cases) | V6 contrast: {c['totalV6Violations']} ({c['casesWithV6']} cases)")
print(f"{'Screen':<24} {'Cases':>5} {'Bad':>4} {'V1':>5} {'V2':>5} {'V3':>5} {'V4':>5} {'V5':>5} {'V6':>5} {'V7':>5} {'V8':>5}")
for sc, d in by_screen.items():
    print(f"{sc:<24} {d['cases']:>5} {d['bad_cases']:>4} {d['V1']:>5} {d['V2']:>5} {d['V3']:>5} {d['V4']:>5} {d['V5']:>5} {d['V6']:>5} {d['V7']:>5} {d['V8']:>5}")
