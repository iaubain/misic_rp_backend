# ParkingManager — mobile dev handoff

**Handoff ID:** `PM-MOBILE-20261207-1BE1D663`
**Issued:** 2026-12-07
**Audience:** Claude instance (or human) picking up the Android/iOS client work.

Paste this file into your new session's context as the first thing. Everything
you need to start writing the mobile client is either here or linked below.

---

## 1. Where to find the full wire contract

`docs/MOBILE_INTEGRATION.md` in the repo (1048 lines, exhaustive). That file is
the canonical source for:

- Every mobile-facing endpoint, request/response shape, error codes
- Auth flow (login, logout, re-auth), token semantics (access + refresh TTLs)
- Park-in / park-out / payment / dashboard / check-balance flows
- Field hiding rules (userId, sessionTokens, createdBy, etc.)
- Idempotency semantics (clientReference for payment, (plate, user, status) for park-in)

Read that **after** this handoff. This file is the index + the pins; that file
is the detail.

Companion reads in the same repo:

- `docs/ARCHITECTURE.md` — backend internals (only if you need to understand *why*)
- `docs/DEPLOYMENT.md`   — how the test server is wired (ops; skim §1 topology + §5 Kong)

---

## 2. The one URL you need right now

```
Base URL (test server):   https://api-misic.galaxygroup.biz/parkingManager
```

- Served by Kong, path-routed on host `api-misic.galaxygroup.biz`, backing
  parking-manager container on 9099.
- TLS valid (DigiCert, `*.galaxygroup.biz`).
- Both `http://` and `https://` work; use HTTPS.

Sanity check from anywhere:
```bash
curl -sS https://api-misic.galaxygroup.biz/parkingManager/api/v1/payment/config
# -> {"success":true,"data":{"prepaymentEnabled":false},...}
```

---

## 3. Test credentials (role-4, test server only)

```
phoneNumber: 0785534672
pin:         0000
userId:      551  (returned in JWT sub + /authenticate response)
```

Full auth payload:
```json
POST /api/v1/identityProvider/authentication/authenticate
{
  "phoneNumber": "0785534672",
  "pin": "0000",
  "device": {
    "id":            "<stable-device-id>",
    "firebaseToken": "<fcm-token-or-dummy>"
  }
}
```

Access token lives 30 minutes, refresh token 30 days. See MOBILE_INTEGRATION §2.

---

## 4. Invariants the backend enforces — design the client to match

| Invariant | What it means for the mobile |
|---|---|
| **Payment requires `clientReference`** — UUID per intent, enforced unique per (user, method, ref) | Generate a fresh UUID on the pay button tap; if the user retries after a crash, reuse the same UUID. 400 if missing, 409 if replayed. |
| **Park-in dedup on (plate, createdBy, ONGOING)** | Same user can't have two active parkings for the same plate. Second tap returns 409 `PARKING_LOG_ALREADY_ACTIVE`. Mobile should treat 409 as "already parked, fetch state" rather than show an error. |
| **`payableAmount` is server-computed** — never derive on the client | Read `payableAmount` from the park-out response. Never `parkingCharges - existingBalance` in-app. |
| **Prepayment flag is server-config** — `/payment/config` is public, no token | Call it once on app start to know whether to allow typing > dues in the amount field. |
| **No userId in responses** — ever | `scopedToUserId`, `initiatedByUserId`, `createdBy`, `updatedBy` are never serialized. If you see one, that's a backend bug — file it. |
| **Sessions die on logout** — bearer stops working | After `/sessions/{id}/kill`, any further call with that bearer returns 401 `TOKEN_MALFORMED`. Trigger re-auth. |
| **Vehicle balance is signed** — negative = debt, positive = credit, 0 = cleared | Show the sign to the user. Don't `Math.abs()` it. |

---

## 5. Common pitfalls that bit us already

- **Inline `#` in env files** — Docker's env-file parser treats everything after `=` as the value. If you ever dump debug env to disk, keep comments on their own line.
- **`openssl rand -base64` output has newlines in it** — if you ever generate tokens client-side for testing, strip them.
- **JQ escape in bash** — we've got `has(\"data\")` style bugs in a smoke script. If you test from shell, test from the browser or Postman first; fewer quoting layers.
- **Kong admin API** on the server lives at `http://localhost:20101`. Don't assume `/api/v1` prefix — Kong doesn't use one.

---

## 6. What's been verified end-to-end as of this handoff

Smoke run from a developer laptop, through DNS → Kong HTTPS → container → MariaDB → KVCS:

```
====   30 passed  /  1 failed   ====
```

The 1 failure is a jq-escape bug in the smoke's step-1 assertion, not a backend
bug. All business invariants (idempotency, scoping, field hiding, logout+re-auth)
are green.

---

## 7. Starter routes to hit from the mobile, in order

1. `GET  /api/v1/payment/config` — public, confirms reachability.
2. `POST /api/v1/identityProvider/authentication/authenticate` — get bearer.
3. `GET  /api/v1/payment/checkBalance?type=vehicle&account=RAA071W` — validates bearer + KVCS upstream.
4. `POST /api/v1/parkingManager/parking/park-in` — the first write flow.
5. `PATCH /api/v1/parkingManager/parking/{id}/park-out` — the first update flow.
6. `POST /api/v1/payment/transaction` — payment with `clientReference`.

Each has a worked example in `docs/MOBILE_INTEGRATION.md` §3-§7.

---

## 8. Open items (backend side, not blocking mobile)

- Identity module doesn't go through the integration-template flow like the rest
  of the system. Planned refactor; shape of the wire contract stays the same.
- `open-in-view` left at Spring default (on). A latent lazy-serialization bug on
  park-out responses would surface if that flag flips. Mobile won't see it.

---

## 9. How to reach the backend author

User's email is on record: `c.ishimwe@bk.rw`. Open a Github issue on
`iaubain/misic_rp_backend` for anything that looks like a backend bug.
