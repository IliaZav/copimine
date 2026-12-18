"""Reassemble the legacy production JS bundle in its shipped order."""
from argparse import ArgumentParser
from pathlib import Path
import re
import sys

parser = ArgumentParser(description=__doc__)
parser.add_argument("--check", action="store_true", help="fail if source does not match the shipped bundle")
options = parser.parse_args()
root = Path(__file__).resolve().parents[1] / "frontend"
bundle = root / "assets/js/app-bundle.js"
current = bundle.read_text(encoding="utf-8")
markers = list(re.finditer(r"^/\* (assets/js/[a-zA-Z0-9._-]+\.js) \*/", current, flags=re.MULTILINE))
if len(markers) < 40 or len({m[1] for m in markers}) != len(markers):
    raise SystemExit("Unexpected legacy bundle order: use the tracked release bundle as the base")
out = [current[:markers[0].start()]]
for match in markers:
    out.append(match[0] + (root / match[1]).read_text(encoding="utf-8").rstrip("\n") + "\n\n")
result = "".join(out)
if options.check and result != current:
    sys.exit("legacy bundle differs from its ordered source")
if not options.check:
    bundle.write_text(result, encoding="utf-8", newline="\n")
