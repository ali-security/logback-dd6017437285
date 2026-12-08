#!/usr/bin/env python3
"""Print per-module surefire totals, one line per skipped test with its reason, and a TOTAL line."""
import glob
import os
import re
import sys
import xml.etree.ElementTree as ET

MODULES = sys.argv[1:] or ["logback-core", "logback-classic", "logback-access"]
TXT_RE = re.compile(r"Tests run: (\d+), Failures: (\d+), Errors: (\d+), Skipped: (\d+)")


def ignore_reason(module, classname, method):
    path = os.path.join(module, "src", "test", "java", *classname.split(".")) + ".java"
    if not os.path.exists(path):
        return ""
    with open(path, encoding="utf-8", errors="replace") as fh:
        lines = fh.readlines()
    for i, line in enumerate(lines):
        if re.search(r"\b%s\s*\(" % re.escape(method), line) and "void" in line:
            for back in range(max(0, i - 6), i):
                if "@Ignore" in lines[back]:
                    return " ".join(l.strip() for l in lines[back:i] if l.strip())
            for fwd in range(i + 1, min(len(lines), i + 15)):
                if "assume" in lines[fwd]:
                    return "JUnit assumption not met: " + lines[fwd].strip()
    for i, line in enumerate(lines):
        if "@Ignore" in line and any(" class " in l for l in lines[i:i + 3]):
            return line.strip() + " (class-level)"
    return ""


grand = [0, 0, 0, 0]
skips = []
for module in MODULES:
    totals = [0, 0, 0, 0]
    xmls = glob.glob(os.path.join(module, "target", "surefire-reports", "TEST-*.xml"))
    if xmls:
        for path in xmls:
            root = ET.parse(path).getroot()
            for case in root.iter("testcase"):
                totals[0] += 1
                if case.find("failure") is not None:
                    totals[1] += 1
                if case.find("error") is not None:
                    totals[2] += 1
                sk = case.find("skipped")
                if sk is not None:
                    totals[3] += 1
                    cls, name = case.get("classname", ""), case.get("name", "")
                    reason = (sk.get("message") or "").strip() or ignore_reason(module, cls, name)
                    skips.append("SKIPPED %s %s#%s: %s" % (module, cls, name, reason or "no reason recorded"))
    else:
        for path in glob.glob(os.path.join(module, "target", "surefire-reports", "*.txt")):
            with open(path, encoding="utf-8", errors="replace") as fh:
                m = TXT_RE.search(fh.read())
            if m:
                for k in range(4):
                    totals[k] += int(m.group(k + 1))
    passed = totals[0] - totals[1] - totals[2] - totals[3]
    print("MODULE %s: Tests run: %d, Passed: %d, Failures: %d, Errors: %d, Skipped: %d"
          % (module, totals[0], passed, totals[1], totals[2], totals[3]))
    for k in range(4):
        grand[k] += totals[k]

print("==== SKIPPED TESTS (%d) ====" % len(skips))
for line in skips:
    print(line)
passed = grand[0] - grand[1] - grand[2] - grand[3]
print("TOTAL: Tests run: %d, Passed: %d, Failures: %d, Errors: %d, Skipped: %d"
      % (grand[0], passed, grand[1], grand[2], grand[3]))
