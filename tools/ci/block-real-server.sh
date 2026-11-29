#!/usr/bin/env bash
# CI only: makes goodpuppy.app unreachable from this runner (and so from its iOS simulator), whatever
# a build or a test does. Everything runs against tools/mock-server. Fails if the block didn't take.
set -euo pipefail

if [ "${CI:-}" != "true" ]; then
  echo "Refusing to edit /etc/hosts outside CI." >&2
  exit 1
fi

printf '127.0.0.1 goodpuppy.app www.goodpuppy.app\n::1 goodpuppy.app www.goodpuppy.app\n' |
  sudo tee -a /etc/hosts >/dev/null
if [ "$(uname)" = "Darwin" ]; then
  sudo dscacheutil -flushcache
  sudo killall -HUP mDNSResponder || true
fi

python3 -I - <<'PY'
import ipaddress
import socket
import sys

for name in ("goodpuppy.app", "www.goodpuppy.app"):
    addresses = {info[4][0] for info in socket.getaddrinfo(name, 443)}
    if not all(ipaddress.ip_address(a).is_loopback for a in addresses):
        sys.exit(f"{name} still resolves to {addresses}")
    print(f"{name} -> {sorted(addresses)}")
PY
