# SPDX-License-Identifier: AGPL-3.0-or-later
"""iPhone <-> Android check, third reader: pykeepass, an independent KeePass library.

Usage: python3 pykeepass_verify.py DIR [DIR ...]
Each DIR has manifest.json and, for each file, its .kdbx and the .json dump written by
the engine that saved it. The dump is the same as the iPhone app's
Packages/KeePassCore/Tests/kpdump.py, which made the reference dumps both engines are tested against.
"""
import hashlib
import json
import os
import sys

from pykeepass import PyKeePass
from pykeepass.kdbx_parsing.kdbx4 import kdf_uuids


def kdf_name(kp):
    """pykeepass names the KDF only for KDBX 4.0; SaveKey saves 4.1, so read the header as it does."""
    if kp.kdf_algorithm:
        return kp.kdf_algorithm
    uuid = kp.kdbx.header.value.dynamic_header.kdf_parameters.data.dict["$UUID"].value
    return next((name for name, u in kdf_uuids.items() if u == uuid), None)


def dump(path, password, keyfile):
    kp = PyKeePass(path, password=password, keyfile=keyfile)
    out = []
    for e in kp.entries:
        out.append({
            "uuid": str(e.uuid).upper(),
            "title": e.title or "", "username": e.username or "", "password": e.password or "",
            "url": e.url or "", "notes": (e.notes or "").replace("\r\n", "\n"),
            "tags": sorted(e.tags or []),
            "custom": {k: v or "" for k, v in sorted(e.custom_properties.items())},
            "attachments": sorted([[a.filename, hashlib.sha256(a.data).hexdigest()] for a in e.attachments]),
            "history": len(e.history),
            "group": "/".join((p or "") for p in (e.group.path or [])) if e.group else "",
        })
    out.sort(key=lambda x: x["uuid"])
    groups = sorted("/".join((p or "") for p in (g.path or [])) for g in kp.groups)
    return {"name": kp.database_name or "", "entries": out, "groups": groups,
            "version": list(kp.version), "cipher": kp.encryption_algorithm, "kdf": kdf_name(kp)}


def canonical(obj):
    return json.dumps(obj, indent=1, sort_keys=True, ensure_ascii=False)


def verify(folder):
    with open(os.path.join(folder, "manifest.json"), encoding="utf-8") as f:
        manifest = json.load(f)
    problems = []
    for item in manifest["files"]:
        name = item["file"]
        keyfile = os.path.join(folder, item["keyFile"]) if item.get("keyFile") else None
        try:
            mine = canonical(dump(os.path.join(folder, name + ".kdbx"), item.get("password"), keyfile))
        except Exception as e:  # noqa: BLE001 - report every failure, keep checking the rest
            problems.append(f"{name}: {type(e).__name__}: {e}")
            continue
        with open(os.path.join(folder, name + ".json"), encoding="utf-8") as f:
            theirs = canonical(json.load(f))
        if mine != theirs:
            problems.append(f"{name}: read differently\n--- written by {manifest['engine']}\n{theirs}\n--- read by pykeepass\n{mine}")
        else:
            print(f"ok  {manifest['engine']}/{name}")
    return problems


if __name__ == "__main__":
    all_problems = []
    for folder in sys.argv[1:]:
        all_problems += verify(folder)
    for p in all_problems:
        print("FAIL " + p, file=sys.stderr)
    sys.exit(1 if all_problems else 0)
