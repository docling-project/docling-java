"""Write the Unicode tables used by ai.docling.core.WcWidth as JSON.

The Markdown export pads table cells the way tabulate does, and tabulate measures
cells with wcwidth.wcswidth(). This script dumps the code point sets that
wcswidth() consults: the per-character widths (computed by calling wcwidth() for
every code point) and the internal sets and tables. Gradle runs it at build time,
pinned to wcwidthVersion, and a buildSrc task renders the JSON as Java source.

Each table is a flat list of inclusive ranges: [lo0, hi0, lo1, hi1, ...].

Usage (Gradle runs this, with the pinned wcwidth installed):

    generate_wcwidth_tables.py --output <file.json>
"""
import argparse
import json
from importlib.metadata import version

import wcwidth
from wcwidth import _constants as c
from wcwidth.table_vs15 import VS15_WIDE_TO_NARROW
from wcwidth.table_vs16 import VS16_NARROW_TO_WIDE


def to_ranges(code_points):
    ranges = []
    for cp in sorted(code_points):
        if ranges and ranges[-1][1] == cp - 1:
            ranges[-1][1] = cp
        else:
            ranges.append([cp, cp])
    return ranges


def flatten(ranges):
    return [v for lo, hi in ranges for v in (lo, hi)]


def main():
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--output", required=True, help="the JSON file to write")
    args = parser.parse_args()

    widths = {-1: [], 0: [], 2: []}
    for cp in range(0x110000):
        w = wcwidth.wcwidth(chr(cp))
        if w != 1:
            widths[w].append(cp)

    lo, hi = min(c._REGIONAL_INDICATOR_SET), max(c._REGIONAL_INDICATOR_SET)

    if len(c._REGIONAL_INDICATOR_SET) != hi - lo + 1:
        raise SystemExit(f"wcwidth's regional indicators are no longer one contiguous range: {sorted(c._REGIONAL_INDICATOR_SET)}")

    data = {
        "wcwidthVersion": version("wcwidth"),
        "control": flatten(to_ranges(widths[-1])),
        "zeroWidth": flatten(to_ranges(widths[0])),
        "wide": flatten(to_ranges(widths[2])),
        "emojiZwj": flatten(to_ranges(c._EMOJI_ZWJ_SET)),
        "virama": flatten(to_ranges(c._ISC_VIRAMA_SET)),
        "spacingMark": flatten(list(r) for r in c._CATEGORY_MC_TABLE),
        "vs16NarrowToWide": flatten(list(r) for r in VS16_NARROW_TO_WIDE["9.0.0"]),
        "vs15WideToNarrow": flatten(list(r) for r in VS15_WIDE_TO_NARROW["9.0.0"]),
        "regionalIndicatorFirst": lo,
        "regionalIndicatorLast": hi,
        "fitzpatrickFirst": c._FITZPATRICK_RANGE[0],
        "fitzpatrickLast": c._FITZPATRICK_RANGE[1],
    }

    with open(args.output, "w", encoding="utf-8", newline="\n") as f:
        json.dump(data, f, indent=2)
        f.write("\n")


if __name__ == "__main__":
    main()
