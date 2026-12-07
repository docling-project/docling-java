"""Print the Unicode tables used by ai.docling.core.WcWidth.

The Markdown export pads table cells the way tabulate does, and tabulate measures
cells with wcwidth.wcswidth(). This script dumps the per-character widths and the
code point sets that wcswidth() consults, so that WcWidth.java can be regenerated
when the pinned wcwidth version changes.

Usage (from the root of this repository):

    python docling-core/src/test/python/generate_wcwidth_tables.py > tables.txt
"""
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


def emit(name, ranges):
    values = [f"0x{v:X}" for lo, hi in ranges for v in (lo, hi)]
    print(f"  private static final int[] {name} = {{")
    for i in range(0, len(values), 8):
        print("      " + ", ".join(values[i : i + 8]) + ",")
    print("  };")
    print()


widths = {-1: [], 0: [], 2: []}
for cp in range(0x110000):
    w = wcwidth.wcwidth(chr(cp))
    if w != 1:
        widths[w].append(cp)

print(f"  // Generated from wcwidth {version('wcwidth')} by generate_wcwidth_tables.py")
emit("CONTROL", to_ranges(widths[-1]))
emit("ZERO_WIDTH", to_ranges(widths[0]))
emit("WIDE", to_ranges(widths[2]))
emit("EMOJI_ZWJ", to_ranges(c._EMOJI_ZWJ_SET))
emit("VIRAMA", to_ranges(c._ISC_VIRAMA_SET))
emit("SPACING_MARK", [list(r) for r in c._CATEGORY_MC_TABLE])
emit("VS16_NARROW_TO_WIDE", [list(r) for r in VS16_NARROW_TO_WIDE["9.0.0"]])
emit("VS15_WIDE_TO_NARROW", [list(r) for r in VS15_WIDE_TO_NARROW["9.0.0"]])
lo, hi = min(c._REGIONAL_INDICATOR_SET), max(c._REGIONAL_INDICATOR_SET)
assert len(c._REGIONAL_INDICATOR_SET) == hi - lo + 1
print(f"  private static final int REGIONAL_INDICATOR_FIRST = 0x{lo:X};")
print(f"  private static final int REGIONAL_INDICATOR_LAST = 0x{hi:X};")
print(f"  private static final int FITZPATRICK_FIRST = 0x{c._FITZPATRICK_RANGE[0]:X};")
print(f"  private static final int FITZPATRICK_LAST = 0x{c._FITZPATRICK_RANGE[1]:X};")
