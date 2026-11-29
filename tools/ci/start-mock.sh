#!/usr/bin/env bash
# Starts tools/mock-server in the background and waits until it answers.
# Usage: start-mock.sh LOGFILE [PORT]
set -euo pipefail

log=$1
port=${2:-8090}
root=$(cd "$(dirname "$0")/../.." && pwd)
mkdir -p "$(dirname "$log")"

# Windows may only have it as "python".
python=python3
"$python" -c "" 2>/dev/null || python=python

# Append mode, so that later steps can add their own markers between the request lines.
nohup "$python" -I -X utf8 -u "$root/tools/mock-server/server.py" --port "$port" >>"$log" 2>&1 </dev/null &
pid=$!

for _ in $(seq 30); do
  # A server that died (port taken, syntax error) must not be mistaken for someone else's.
  kill -0 "$pid" 2>/dev/null || break
  if curl -fsS "http://127.0.0.1:$port/api/health" >/dev/null 2>&1 && kill -0 "$pid" 2>/dev/null; then
    echo "Mock server is up on port $port (pid $pid)."
    exit 0
  fi
  sleep 1
done

echo "Mock server did not start:" >&2
cat "$log" >&2
exit 1
