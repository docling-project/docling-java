"""Runs a generator script after checking that every pinned package is installed at exactly the pinned version.

Versions are compared after PEP 440 normalization, so a pin of 1.0.0b1 matches an installed 1.0.0-beta1
and a pin of 1.0+build.01 matches an installed 1.0+build.1.

Usage: bootstrap.py <pins.json> <script> [script arguments...]
"""
import json
import os
import re
import runpy
import sys
from importlib.metadata import PackageNotFoundError, version

# The version pattern of PEP 440 (as in the packaging library), which isn't in the standard library.
_VERSION = re.compile(
    r"""
    ^\s*v?
    (?:(?P<epoch>[0-9]+)!)?
    (?P<release>[0-9]+(?:\.[0-9]+)*)
    (?:[-_.]?(?P<pre_l>alpha|a|beta|b|preview|pre|c|rc)[-_.]?(?P<pre_n>[0-9]+)?)?
    (?:-(?P<post_n1>[0-9]+)|[-_.]?(?P<post_l>post|rev|r)[-_.]?(?P<post_n2>[0-9]+)?)?
    (?:[-_.]?(?P<dev_l>dev)[-_.]?(?P<dev_n>[0-9]+)?)?
    (?:\+(?P<local>[a-z0-9]+(?:[-_.][a-z0-9]+)*))?
    \s*$
    """,
    re.VERBOSE | re.IGNORECASE,
)

_PRE_RELEASE_LABELS = {"alpha": "a", "a": "a", "beta": "b", "b": "b", "c": "rc", "pre": "rc", "preview": "rc", "rc": "rc"}


def normalize(text):
    """The comparison key of a version: equal for versions that PEP 440 considers equal, such as 1.0 and 1.0.0."""
    match = _VERSION.match(text)

    if not match:
        return text.strip().lower()

    release = [int(part) for part in match["release"].split(".")]

    while len(release) > 1 and release[-1] == 0:
        release.pop()

    pre = (_PRE_RELEASE_LABELS[match["pre_l"].lower()], int(match["pre_n"] or 0)) if match["pre_l"] else None
    post = int(match["post_n1"] or match["post_n2"] or 0) if (match["post_n1"] or match["post_l"]) else None
    dev = int(match["dev_n"] or 0) if match["dev_l"] else None
    # PEP 440 compares numeric local segments as integers, so +build.01 equals +build.1.
    local = (
        tuple(int(part) if part.isdigit() else part for part in re.split(r"[-_.]", match["local"].lower()))
        if match["local"]
        else None
    )

    return (int(match["epoch"] or 0), tuple(release), pre, post, dev, local)


def main():
    pins_file, script = sys.argv[1], sys.argv[2]

    with open(pins_file, encoding="utf-8") as f:
        pins = json.load(f)

    mismatches = []

    for name, expected in sorted(pins.items()):
        try:
            found = version(name)
        except PackageNotFoundError:
            found = None

        if found is None or normalize(found) != normalize(expected):
            mismatches.append(f"{name}: expected {expected}, found {found or 'not installed'}")

    if mismatches:
        sys.exit("Pinned package version mismatch:\n  " + "\n  ".join(mismatches))

    sys.argv = [script] + sys.argv[3:]
    sys.path.insert(0, os.path.dirname(os.path.abspath(script)))
    runpy.run_path(script, run_name="__main__")


if __name__ == "__main__":
    main()
