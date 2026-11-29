#!/usr/bin/env python3
"""Prints the UDID of an available iPhone simulator, preferring the given iOS version.

Usage: python3 -I pick_simulator.py 26.4
"""

import json
import re
import subprocess
import sys

PREFERRED_NAMES = ("iPhone 17 Pro", "iPhone 17", "iPhone 16 Pro", "iPhone 16")


def main():
    wanted = tuple(int(part) for part in sys.argv[1].split(".")[:2])
    listing = json.loads(subprocess.check_output(
        ["xcrun", "simctl", "list", "devices", "available", "--json"]))

    phones = []
    for runtime, devices in listing["devices"].items():
        match = re.search(r"SimRuntime\.iOS-(\d+)-(\d+)", runtime)
        if not match:
            continue
        version = (int(match[1]), int(match[2]))
        for device in devices:
            if device["name"].startswith("iPhone"):
                phones.append((version, device["name"], device["udid"]))
    if not phones:
        sys.exit("No available iPhone simulator.")

    def rank(phone):
        version, name, _ = phone
        known = PREFERRED_NAMES.index(name) if name in PREFERRED_NAMES else len(PREFERRED_NAMES)
        # The wanted version, else the newest older one, else whatever is closest above.
        if version == wanted:
            distance = (0, 0, 0)
        elif version < wanted:
            distance = (1, -version[0], -version[1])
        else:
            distance = (2, version[0], version[1])
        return distance, known, name

    version, name, udid = min(phones, key=rank)
    print(f"Using {name}, iOS {version[0]}.{version[1]}", file=sys.stderr)
    print(udid)


if __name__ == "__main__":
    main()
