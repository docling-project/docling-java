"""Runs a generator script after checking that every pinned package is installed at exactly the pinned version.

Usage: bootstrap.py <pins.json> <script> [script arguments...]
"""
import json
import os
import runpy
import sys
from importlib.metadata import PackageNotFoundError, version


def main():
    pins_file, script = sys.argv[1], sys.argv[2]

    with open(pins_file, encoding="utf-8") as f:
        pins = json.load(f)

    mismatches = []

    for name, expected in sorted(pins.items()):
        try:
            found = version(name)
        except PackageNotFoundError:
            found = "not installed"

        if found != expected:
            mismatches.append(f"{name}: expected {expected}, found {found}")

    if mismatches:
        sys.exit("Pinned package version mismatch:\n  " + "\n  ".join(mismatches))

    sys.argv = [script] + sys.argv[3:]
    sys.path.insert(0, os.path.dirname(os.path.abspath(script)))
    runpy.run_path(script, run_name="__main__")


main()
