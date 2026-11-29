#!/usr/bin/env bash
# Lint and format checks, the same for the commit hook and CI.
# Usage: tools/lint.sh [--fix]
set -euo pipefail
cd "$(dirname "$0")/.."

task=lintKotlin
if [ "${1:-}" = "--fix" ]; then
  task=formatKotlin
fi
./gradlew --quiet "$task"

if command -v shellcheck >/dev/null; then
  shellcheck tools/*.sh tools/ci/*.sh .githooks/*
else
  echo "shellcheck is not installed: shell scripts not checked." >&2
fi
