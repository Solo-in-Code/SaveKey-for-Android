# SPDX-License-Identifier: AGPL-3.0-or-later
"""iPhone <-> Android check, fourth reader: KeePassXC (keepassxc-cli).

Usage: python3 keepassxc_verify.py DIR [DIR ...]
Exports each database with `keepassxc-cli export -f xml` and builds the same dump as
pykeepass_verify.py from it. The export has no cipher, KDF or version, so those are not compared.
"""
import base64
import gzip
import hashlib
import json
import os
import subprocess
import tempfile
import sys
import uuid
import xml.etree.ElementTree as ET

STANDARD = {"Title": "title", "UserName": "username", "Password": "password", "URL": "url", "Notes": "notes"}
NOT_IN_EXPORT = ("cipher", "kdf", "version")


class Database:
    def __init__(self, path, password, keyfile):
        self.path, self.password, self.keyfile = path, password, keyfile

    def cli(self, command, *args):
        cmd = ["keepassxc-cli", command, "-q"]
        if self.keyfile:
            cmd += ["-k", self.keyfile]
        if self.password is None:
            cmd.append("--no-password")
        cmd += [self.path, *args]
        stdin = "" if self.password is None else self.password + "\n"
        result = subprocess.run(cmd, input=stdin.encode("utf-8"), capture_output=True, timeout=120)
        if result.returncode != 0:
            raise RuntimeError(f"{command}: " + (result.stderr.decode("utf-8", "replace").strip() or f"exit {result.returncode}"))
        return result.stdout

    def export(self):
        return ET.fromstring(self.cli("export", "-f", "xml"))

    def attachment(self, entry_path, name):
        # Into a file: KeePassXC 2.7's --stdout writes the attachment twice.
        with tempfile.TemporaryDirectory() as tmp:
            out = os.path.join(tmp, "attachment")
            self.cli("attachment-export", entry_path, name, out)
            with open(out, "rb") as f:
                return f.read()


def dump(db):
    root = db.export()
    # KDBX 3 exports carry attachment contents in Meta; KDBX 4 exports don't, so those are fetched.
    binaries = {}
    for b in root.findall("./Meta/Binaries/Binary"):
        data = base64.b64decode(b.text or "")
        if b.get("Compressed") == "True":
            data = gzip.decompress(data)
        binaries[b.get("ID")] = data

    def content(entry_path, binary):
        ref = binary.find("Value").get("Ref")
        if ref in binaries:
            return binaries[ref]
        return db.attachment(entry_path, binary.findtext("Key"))

    entries, groups = [], []

    def walk(group, path):
        groups.append(path)
        for e in group.findall("Entry"):
            item = {"title": "", "username": "", "password": "", "url": "", "notes": "", "custom": {}}
            for s in e.findall("String"):
                key, value = s.findtext("Key"), s.findtext("Value") or ""
                if key in STANDARD:
                    item[STANDARD[key]] = value
                elif key != "otp":  # hidden by pykeepass and the engines' dumps
                    item["custom"][key] = value
            item["notes"] = item["notes"].replace("\r\n", "\n")
            tags = (e.findtext("Tags") or "").replace(",", ";").split(";")
            item["tags"] = sorted(t.strip() for t in tags if t.strip())
            entry_path = (path + "/" if path else "") + item["title"]
            item["attachments"] = sorted(
                [b.findtext("Key"), hashlib.sha256(content(entry_path, b)).hexdigest()]
                for b in e.findall("Binary")
            )
            item["history"] = len(e.findall("./History/Entry"))
            item["group"] = path
            item["uuid"] = str(uuid.UUID(bytes=base64.b64decode(e.findtext("UUID")))).upper()
            entries.append(item)
        for g in group.findall("Group"):
            name = g.findtext("Name") or ""
            walk(g, name if path == "" else path + "/" + name)

    walk(root.find("./Root/Group"), "")  # the root group's path is empty
    entries.sort(key=lambda x: x["uuid"])
    return {"name": root.findtext("./Meta/DatabaseName") or "", "entries": entries, "groups": sorted(groups)}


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
            mine = canonical(dump(Database(os.path.join(folder, name + ".kdbx"), item.get("password"), keyfile)))
        except Exception as e:  # noqa: BLE001 - report every failure, keep checking the rest
            problems.append(f"{name}: {type(e).__name__}: {e}")
            continue
        with open(os.path.join(folder, name + ".json"), encoding="utf-8") as f:
            expected = json.load(f)
        for key in NOT_IN_EXPORT:
            expected.pop(key, None)
        theirs = canonical(expected)
        if mine != theirs:
            problems.append(f"{name}: read differently\n--- written by {manifest['engine']}\n{theirs}\n--- read by KeePassXC\n{mine}")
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
