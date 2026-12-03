# SPDX-License-Identifier: AGPL-3.0-or-later
"""iPhone <-> Android check, merge step: both engines merged the same two databases both ways;
their results (dump, content fingerprint, counts) must be identical.

Usage: python3 compare_merges.py ANDROID.json IPHONE.json
"""
import difflib
import json
import sys


def canonical(obj):
    return json.dumps(obj, indent=1, sort_keys=True, ensure_ascii=False)


with open(sys.argv[1], encoding="utf-8") as f:
    android = json.load(f)
with open(sys.argv[2], encoding="utf-8") as f:
    iphone = json.load(f)

failed = False
for case in sorted(set(android) | set(iphone)):
    a, i = canonical(android.get(case)), canonical(iphone.get(case))
    if a == i:
        counts = android[case]["summary"]
        print(f"ok  {case}: {len(android[case]['dump']['entries'])} entries, changes {counts}")
    else:
        failed = True
        print(f"FAIL {case}: the engines merged differently", file=sys.stderr)
        for line in difflib.unified_diff(a.splitlines(), i.splitlines(), "android", "iphone", lineterm="", n=2):
            print(line, file=sys.stderr)
sys.exit(1 if failed else 0)
