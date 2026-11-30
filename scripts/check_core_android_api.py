#!/usr/bin/env python3
"""Check direct platform API references in the JVM core outside Android lint's module."""

import argparse
import re
import subprocess
import zipfile
from pathlib import Path
from xml.etree import ElementTree


def check(core_jar, api_file, minimum):
    levels = {}
    for cls in ElementTree.parse(api_file).getroot().findall("class"):
        owner = cls.get("name")
        since = int(cls.get("since", "1"))
        for member in cls:
            if member.tag in ("method", "field"):
                levels[owner, member.get("name")] = int(member.get("since", str(since)))

    with zipfile.ZipFile(core_jar) as archive:
        classes = [name[:-6].replace("/", ".") for name in archive.namelist()
                   if name.startswith("com/saldovault/core/") and name.endswith(".class")]
    if not classes:
        raise SystemExit("No SaldoVault core classes to check")
    references = subprocess.check_output(["javap", "-verbose", "-cp", str(core_jar), *classes], text=True)
    pattern = r'(?:Methodref|InterfaceMethodref|Fieldref)\s+#\d+\.#\d+\s+//\s+((?:java|javax|android)/[^.\n]+)\.([^:\n]+):(\S+)'
    violations = set()
    for owner, name, descriptor in re.findall(pattern, references):
        member = name.strip('"')
        if descriptor.startswith("("):
            member += descriptor
        since = levels.get((owner, member), 1)
        if since > minimum:
            violations.add(f"{owner}.{member} requires Android API {since}")
    if violations:
        raise SystemExit("\n".join(sorted(violations)))
    print(f"Checked direct platform references in {len(classes)} core classes against API {minimum}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("core_jar", type=Path)
    parser.add_argument("api_versions", type=Path)
    parser.add_argument("minimum", type=int)
    args = parser.parse_args()
    check(args.core_jar, args.api_versions, args.minimum)
