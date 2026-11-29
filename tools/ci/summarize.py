#!/usr/bin/env python3
"""Prints a Markdown digest of one CI run's output directory: what failed, without downloading it.

Usage: python3 -I summarize.py ci-out
"""

import json
import re
import sys
from pathlib import Path
from xml.etree import ElementTree

ERROR_LINE = re.compile(r"(\berror:|^e: |^FAILURE:|What went wrong|\*\* [A-Z -]+FAILED \*\*|"
                        r"Fatal error|Uncaught Kotlin exception|Terminating app)")
LIMIT = 40


def block(title, lines):
    if not lines:
        return
    print(f"\n### {title}\n\n```")
    for line in lines[:LIMIT]:
        print(line[:400])
    if len(lines) > LIMIT:
        print(f"... and {len(lines) - LIMIT} more")
    print("```")


def ui_tests(out):
    path = out / "reports" / "ui-test-summary.json"
    try:
        summary = json.loads(path.read_text())
    except (OSError, ValueError):
        print("\nNo UI test result bundle.")
        return
    print(f"\nUI tests: {summary.get('result')} "
          f"(passed {summary.get('passedTests')}, failed {summary.get('failedTests')})")
    block("UI test failures", [f"{f.get('testName')}: {f.get('failureText')}"
                               for f in summary.get("testFailures", [])])


def kotlin_tests(out):
    total, failed, skipped = 0, [], 0
    for path in (out / "reports").rglob("TEST-*.xml"):
        root = ElementTree.parse(path).getroot()
        # What ServerTest prints when it never reached the mock (and still passes).
        skipped += sum((node.text or "").count("GP_MOCK_URL is not set") for node in root.iter("system-out"))
        for case in root.iter("testcase"):
            total += 1
            problem = case.find("failure")
            if problem is None:
                problem = case.find("error")
            if problem is not None:
                failed.append(f"{case.get('classname')}.{case.get('name')}: {problem.get('message')}")
    print(f"\nKotlin tests: {total} run, {len(failed)} failed")
    if skipped:
        print(f"\n**WARNING:** {skipped} integration tests did nothing: GP_MOCK_URL did not reach them.")
    block("Kotlin test failures", failed)


def main():
    out = Path(sys.argv[1])
    print("## Results")
    kotlin_tests(out)
    if (out / "logs" / "xcodebuild-ui-tests.log").exists():
        ui_tests(out)

    log = out / "logs" / "mock-server.log"
    if log.exists():
        lines = log.read_text(errors="replace").splitlines()
        requests = [line for line in lines if re.search(r'"(GET|POST|PATCH|DELETE) ', line)]
        print(f"\nMock server: {len(requests)} requests")
        block("Mock server errors", [line for line in lines if "Traceback" in line or '" 500 ' in line])

    for path in sorted((out / "logs").glob("*.log")):
        if path.name in ("mock-server.log", "simulator.log"):
            continue
        errors = [line for line in path.read_text(errors="replace").splitlines() if ERROR_LINE.search(line)]
        block(f"Errors in {path.name}", list(dict.fromkeys(errors)))

    block("Crash reports", sorted(p.name for p in (out / "crashes").glob("*")))
    block("Screenshots", sorted(p.name for p in (out / "screenshots").glob("*.png")))


if __name__ == "__main__":
    main()
