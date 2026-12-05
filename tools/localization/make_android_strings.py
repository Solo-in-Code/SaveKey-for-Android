#!/usr/bin/env python3
# SPDX-License-Identifier: AGPL-3.0-or-later
"""Builds SaveKey for Android's translations from the iPhone app's tables.

For each text in app/src/main/res/values/strings.xml (English):
1. android_strings.py, by resource name (texts only in the Android app, or worded differently);
2. otherwise the iPhone app's translation of the same English text (tables/strings_*.py, copied
   from SaveKey-for-Iphone Tools/Localization), so both apps use the same words.

Norwegian (values-nb Bokmål, values-nn Nynorsk) comes from android_nordic.py for every text.

Writes values-de, values-es, values-fr, values-it, values-nb, values-nn, values-pt-rBR (Brazil)
and values-pt (Portugal, and any other Portuguese). Fails if a text has no translation or its placeholders differ.

    python3 tools/localization/make_android_strings.py          # write
    python3 tools/localization/make_android_strings.py --check  # only check (CI)
"""
import pathlib
import re
import sys
import xml.etree.ElementTree as ET

HERE = pathlib.Path(__file__).resolve().parent
RES = HERE.parent.parent / "app" / "src" / "main" / "res"
LANGS = {"de": "values-de", "es": "values-es", "fr": "values-fr", "it": "values-it", "br": "values-pt-rBR", "pt": "values-pt",
         "nb": "values-nb", "nn": "values-nn"}
# Languages the iPhone app doesn't have yet: translated only in android_nordic.py.
NORDIC_LANGS = ("nb", "nn")

IOS: dict[str, dict[str, str]] = {}
ANDROID: dict[str, dict[str, str]] = {}
NORDIC: dict[str, dict[str, str]] = {}


def _langs(de, es, fr, it, br, pt):
    return {"de": de, "es": es, "fr": fr, "it": it, "br": br, "pt": br if pt is None else pt}


def K(key, de, es, fr, it, br, pt=None):
    IOS[key] = _langs(de, es, fr, it, br, pt)


def INFO(*_args, **_kwargs):
    pass


def A(name, de, es, fr, it, br, pt=None):
    if name in ANDROID:
        sys.exit(f"duplicate name in android_strings.py: {name}")
    ANDROID[name] = _langs(de, es, fr, it, br, pt)


def N(name, nb, nn):
    if name in NORDIC:
        sys.exit(f"duplicate name in android_nordic.py: {name}")
    NORDIC[name] = {"nb": nb, "nn": nn}


def load():
    for table in sorted((HERE / "tables").glob("strings_*.py")):
        exec(compile(table.read_text(), str(table), "exec"), {"K": K, "INFO": INFO})
    exec(compile((HERE / "android_strings.py").read_text(), "android_strings.py", "exec"), {"A": A})
    exec(compile((HERE / "android_nordic.py").read_text(), "android_nordic.py", "exec"), {"N": N})


def unescape(s):
    """Android resource text → plain text."""
    out, i = [], 0
    while i < len(s):
        if s[i] == "\\" and i + 1 < len(s):
            nxt = s[i + 1]
            out.append({"n": "\n", "t": "\t", "'": "'", '"': '"', "\\": "\\", "@": "@", "?": "?"}.get(nxt, nxt))
            i += 2
        else:
            out.append(s[i])
            i += 1
    return "".join(out)


def escape(s):
    """Plain text → Android resource text (XML escaping is done by ElementTree)."""
    s = s.replace("\\", "\\\\").replace("'", "\\'").replace('"', '\\"').replace("\n", "\\n").replace("\t", "\\t")
    if s.startswith("@") or s.startswith("?"):
        s = "\\" + s
    return s


ANDROID_PH = re.compile(r"%(\d+)\$([sd])")
IOS_PH = re.compile(r"%(?:(\d+)\$)?(@|lld|d)")


def to_ios(text):
    """Android placeholders → the iPhone key's: %@/%lld when in order, positional otherwise."""
    found = ANDROID_PH.findall(text)
    in_order = [int(n) for n, _ in found] == list(range(1, len(found) + 1))
    def sub(m):
        kind = "@" if m.group(2) == "s" else "lld"
        return f"%{kind}" if in_order else f"%{m.group(1)}${kind}"
    return ANDROID_PH.sub(sub, text)


def from_ios(text, english):
    """iPhone placeholders → Android ones, numbered in the order the iPhone text gives them."""
    counter = 0
    def sub(m):
        nonlocal counter
        counter += 1
        n = m.group(1) or str(counter)
        return f"%{n}${'s' if m.group(2) == '@' else 'd'}"
    return IOS_PH.sub(sub, text)


def placeholders(text):
    return sorted(ANDROID_PH.findall(text))


def norm(s):
    return s.replace("’", "'").replace("“", '"').replace("”", '"').rstrip(".").strip()


def main():
    check_only = "--check" in sys.argv
    load()
    by_norm = {norm(k): k for k in IOS}
    source = ET.parse(RES / "values" / "strings.xml").getroot()
    problems, results = [], {lang: [] for lang in LANGS}
    used_android = set()
    for e in source.findall("string"):
        if e.get("translatable") == "false":
            continue
        name = e.get("name")
        english = unescape("".join(e.itertext()))
        if name in ANDROID:
            values = ANDROID[name]
            used_android.add(name)
        else:
            key = to_ios(english)
            key = key if key in IOS else by_norm.get(norm(key))
            if key is None:
                problems.append(f"no translation for {name}: {english!r}")
                continue
            values = {lang: from_ios(v, english) for lang, v in IOS[key].items()}
            # Same text up to a final full stop: follow the English.
            if english.endswith(".") and not key.endswith("."):
                values = {lang: v if v.endswith((".", "!", "?", "…")) else v + "." for lang, v in values.items()}
            elif key.endswith(".") and not english.endswith("."):
                values = {lang: v.rstrip(".") for lang, v in values.items()}
        if name in NORDIC:
            values = {**values, **NORDIC[name]}
        else:
            problems.append(f"android_nordic.py: no Norwegian for {name}: {english!r}")
        for lang, value in values.items():
            if placeholders(value) != placeholders(english):
                problems.append(f"{lang}: placeholders differ for {name}: {value!r}")
            if not value.strip():
                problems.append(f"{lang}: empty translation for {name}")
            results[lang].append((name, value, e.get("formatted")))
    names = {e.get("name") for e in source.findall("string")}
    for name in sorted(set(NORDIC) - names):
        problems.append(f"android_nordic.py: {name} is not in values/strings.xml")
    for name in sorted(set(ANDROID) - used_android):
        problems.append(f"android_strings.py: {name} is not in values/strings.xml")

    if problems:
        print("\n".join(problems), file=sys.stderr)
        sys.exit(1)
    count = len(results["de"])
    if check_only:
        print(f"ok: {count} texts in {len(LANGS)} languages")
        return
    for lang, folder in LANGS.items():
        root = ET.Element("resources")
        root.text = "\n    "
        for i, (name, value, formatted) in enumerate(results[lang]):
            el = ET.SubElement(root, "string", {"name": name})
            if formatted:
                el.set("formatted", formatted)
            el.text = escape(value)
            el.tail = "\n    " if i < len(results[lang]) - 1 else "\n"
        out = RES / folder
        out.mkdir(exist_ok=True)
        body = ET.tostring(root, encoding="unicode")
        (out / "strings.xml").write_text(
            '<?xml version="1.0" encoding="utf-8"?>\n'
            "<!-- Generated by tools/localization/make_android_strings.py; edit the tables there, not this file. -->\n"
            + body + "\n",
            encoding="utf-8",
        )
    print(f"wrote {count} texts in {len(LANGS)} languages")


if __name__ == "__main__":
    main()
