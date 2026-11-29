#!/usr/bin/env bash
# CI only: makes goodpuppy.app unreachable from this runner (Linux, macOS with its iOS simulator, or
# Windows), whatever a build or a test does. Everything runs against tools/mock-server. Fails if the block didn't take.
set -euo pipefail

if [ "${CI:-}" != "true" ]; then
  echo "Refusing to edit /etc/hosts outside CI." >&2
  exit 1
fi

# The leading newline: a hosts file need not end with one.
entries() {
  printf '\n127.0.0.1 goodpuppy.app www.goodpuppy.app\n::1 goodpuppy.app www.goodpuppy.app\n'
}
case "$(uname -s)" in
  # Git Bash: the runner is an administrator, there is no sudo, and /etc/hosts is not Windows' file.
  MINGW* | MSYS*)
    entries >>"$(cygpath -u "$SYSTEMROOT")/System32/drivers/etc/hosts"
    ipconfig //flushdns >/dev/null
    ;;
  *) entries | sudo tee -a /etc/hosts >/dev/null ;;
esac
if [ "$(uname)" = "Darwin" ]; then
  sudo dscacheutil -flushcache
  sudo killall -HUP mDNSResponder || true
fi

# Windows may only have it as "python".
python=python3
"$python" -c "" 2>/dev/null || python=python
"$python" -I - <<'PY'
import ipaddress
import socket
import sys

for name in ("goodpuppy.app", "www.goodpuppy.app"):
    addresses = {info[4][0] for info in socket.getaddrinfo(name, 443)}
    if not all(ipaddress.ip_address(a).is_loopback for a in addresses):
        sys.exit(f"{name} still resolves to {addresses}")
    print(f"{name} -> {sorted(addresses)}")
PY
