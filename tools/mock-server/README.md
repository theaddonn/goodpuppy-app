# GoodPuppy mock server

In-memory stand-in for the GoodPuppy backend (PocketBase plus `/api/gp/*`), so
nothing has to touch the real server. Python 3 standard library only.

```sh
python3 -I tools/mock-server/server.py --port 8090
```

Options: `--host` (default `127.0.0.1`), `--web-root DIR` (also serve a copy of
the web client, with SPA fallback), `--scenario default|empty|trio`, `--quiet`.

From an Android emulator the host is `http://10.0.2.2:8090`. On a USB device run
`adb reverse tcp:8090 tcp:8090` and use `http://127.0.0.1:8090`. Either way the
app has to allow cleartext HTTP for that address in debug builds.

## Accounts

Password for all: `password123`.

| Email | Name | State in `default` |
|---|---|---|
| `owner@test.local` | Alex (p2) | owner of the main group |
| `puppy@test.local` | Luna (p1) | puppy in the main group, 105 points |
| `lone@test.local` | Robin (p4) | no group |
| `host@test.local` | Sam (p3) | owner of a pending group, invite code `TESTCODE` |
| `puppy2@test.local` | Milo (p3) | `trio` only: second puppy |

`default` has ledger history, four rewards (one inactive) and one pending
redemption. `trio` adds Milo. `empty` has the same group without history,
rewards or redemptions. `TESTCODE` expires 48 h after the last reset.

## Control (no auth)

```sh
curl -X POST http://127.0.0.1:8090/_mock/reset -d '{"scenario":"trio"}'
```

Reset discards all changes and closes realtime connections (clients reconnect).
Tokens of seeded users stay valid across resets and restarts. Anyone who can
reach the port can reset it, so keep it on loopback.

## Assumed behavior

The web client does not reveal these server rules, so do not treat them as facts
about the real service:

- Points are deducted on approval, not reserved on request. Neither an
  adjustment nor an approval can take a balance below zero.
- Invite codes are single use. A group that drops to one member becomes
  `pending` with a new code.
- A sole owner must promote someone before leaving a group of three or more.
- A paused group blocks adding points, requesting and approving. Rejecting,
  cancelling and editing rewards still work.
- Every member sees the whole group's ledger, rewards and redemptions, and
  `pending` counts all open redemptions.
- `filter` supports only `=` / `!=` comparisons joined by `&&`.
