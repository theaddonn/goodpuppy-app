#!/usr/bin/env bash
# CI only: the desktop tests against the mock, on Linux, macOS or Windows.
# Usage: test-desktop.sh OUTDIR    (reports and logs go there)
set -euo pipefail

out=$1
cd "$(dirname "$0")/../.."
mkdir -p "$out/reports" "$out/logs"

# In this step, not one of its own: the server lives at least as long as the tests.
bash tools/ci/start-mock.sh "$out/logs/mock-server.log"
export GP_MOCK_URL=http://127.0.0.1:8090

# Two runs of Gradle: one would run both test sets side by side, and they reset the same mock.
# --rerun: a cached result must not stand in for tests that need a server Gradle doesn't know about.
status=0
for task in :shared:jvmTest :desktopApp:test; do
  ./gradlew "$task" --rerun --stacktrace 2>&1 | tee "$out/logs/gradle${task//:/-}.log" || status=1
done

cp -R src/shared/build/test-results "$out/reports/shared" 2>/dev/null || true
cp -R src/desktopApp/build/test-results "$out/reports/desktop" 2>/dev/null || true
python=python3
"$python" -c "" 2>/dev/null || python=python
"$python" -I -X utf8 tools/ci/summarize.py "$out" | tee -a "${GITHUB_STEP_SUMMARY:-/dev/null}"
exit "$status"
