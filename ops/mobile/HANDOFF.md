# ParkingManager — mobile dev handoff

**Handoff ID:** `PM-MOBILE-20261209-0f6d8e1c`
**Issued:** 2026-12-09 (updated — supersedes `PM-MOBILE-20261207-1BE1D663`)
**Audience:** Claude instance (or human) picking up the Android/iOS client work.

Paste this file into your new session's context as the first thing. Everything
you need to start writing the mobile client is either here or linked below.

---

## 1. Where to find the full wire contract

`docs/MOBILE_INTEGRATION.md` in the repo (~1350 lines, exhaustive). That file is
the canonical source for:

- Every mobile-facing endpoint, request/response shape, error codes
- Auth flow (login, logout, re-auth), token semantics (access + refresh TTLs)
- Park-in / park-out / payment / dashboard / check-balance flows
- Field hiding rules (userId, sessionTokens, createdBy, etc.)
- Idempotency semantics (clientReference for payment, (plate, user, status) for park-in)
- Location capture + server-initiated LOCATION_PROBE FCM
- Form-config rules — `order`, `isEditable`, `prefix`, `postfix`
- Plate-pattern catalog (6 countries, emoji flags)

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
- Use HTTPS. HTTP works too but there's no reason to prefer it.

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
```

Full auth payload — the two new `device.*` fields (`appStatus`,
`sessionStatus`) are optional here but **required habit for the
location flow**, so start sending them from day one:

```json
POST /api/v1/identityProvider/authentication/authenticate
{
  "phoneNumber": "0785534672",
  "pin":         "0000",
  "device": {
    "id":            "<stable-device-id>",
    "appVersion":    "Horizon 0.29",
    "deviceOs":      "Android 16",
    "firebaseToken": "<fcm-token>",
    "appStatus":     "ACTIVE",
    "sessionStatus": "ACTIVE"
  }
}
```

Access token lives 30 minutes, refresh token 30 days. See MOBILE_INTEGRATION §1.

---

## 4. Invariants the backend enforces — design the client to match

| Invariant | What it means for the mobile |
|---|---|
| **JWT `sub` is a pseudonym, not a userId.** Shape `u_<base64url-22>`. | Stable per user across sessions. Fine as a cache key. **Do not parse a numeric userId out of it** — raw userId never leaves the backend. |
| **Payment requires `clientReference`** — UUID per intent, enforced unique per (user, method, ref). | Generate a fresh UUID on the pay button tap; if the user retries after a crash, reuse the same UUID. 400 if missing, 409 if replayed. |
| **Park-in dedup on (plate, createdBy, ONGOING).** | Same user can't have two active parkings for the same plate. Second tap returns 409 `PARKING_LOG_ALREADY_ACTIVE`. Mobile treats 409 as "already parked, fetch state" rather than an error. |
| **`payableAmount` is server-computed** — never derive on the client. | Read `payableAmount` from the park-out / dashboard response. Never `parkingCharges - existingBalance` in-app. |
| **Prepayment flag is server-config** — `/payment/config` is public, no token. | Call it once on app start to know whether the amount field accepts > dues. |
| **No userId / createdBy / updatedBy / sessionTokens in responses** — ever. | If you see one, that's a backend bug — file it. |
| **Parking responses are a flat DTO**, no `parkInSession` / `parkOutSession` objects. | Only `parkInSessionId` + `parkOutSessionId` (UUIDs, for traceability). No profile / role / device / deployment of the conductor leaks through. |
| **Form fields are ordered + partly read-only + may have prefixes**. | Sort by `order` (0..10 primary, 90..99 low-priority visible, 100+ hidden). `isEditable:false` → render disabled. `prefix:"250"` on MoMo MSISDN is **server-side** — mobile submits raw user input, server normalises. |
| **MoMo MSISDN accepts both `07…` (10d) and `2507…` (12d).** | Type `NUMBER` → numeric keypad. Don't pre-format. |
| **MoMo `descr` is optional.** `required:false`, `min:0`. | Submit empty or omit; gateway falls back. |
| **Sessions die on logout** — bearer stops working. | After `/sessions/{id}/kill`, any further call with that bearer returns 401 `TOKEN_MALFORMED`. Trigger re-auth. |
| **Vehicle balance is signed.** Negative = debt, positive = credit, 0 = cleared. | Show the sign to the user. Don't `Math.abs()` it. |
| **Dashboard window is in Kigali tz, `+02:00` offset.** | `windowStart`/`windowEnd` carry the offset; read as local time directly, no UTC conversion. |
| **Plate patterns come from the server catalog.** 6 countries, emoji flags. | Call `/pattern/filter` once on app start. `flagLocal` is the **emoji glyph itself** — render as text, not drawable. |
| **Backend sends `LOCATION_PROBE` silent FCM pushes**. | Respond by posting a fresh fix to `/api/v1/location`. See §5 below. |

---

## 5. Location — mobile responsibilities

New module since the last handoff. See `docs/MOBILE_INTEGRATION.md §10` for the
full endpoint spec and §7.5 for the FCM push.

**Cadence to implement:**

| Trigger | Action |
|---|---|
| App resume → user signed in | One fix with `appStatus:"ACTIVE"` + fresh GPS |
| Foreground, active | One fix every 30–60s |
| Backgrounded (significant-location-change / activity transition) | One fix with `appStatus:"PAUSED"` |
| `LOCATION_PROBE` push received | **One** fix within ~30s (don't batch; don't cache) |
| Logout / session kill | Optional best-effort fix with `sessionStatus:"EXPIRED"` |
| Offline → online | Flush buffered fixes one-by-one (not batch — endpoint takes single fix) |

**The `LOCATION_PROBE` FCM is silent** — data-only, no title/body, no tray
notification. Handle it in the FCM data callback and immediately shoot one
`POST /api/v1/location`. If the user denied location permission, drop the
probe silently; next cycle will try again.

**Server keeps only the last 5 fixes per device** live — don't worry about
flooding during offline-flush, the archive sweep handles it.

**`POST /api/v1/location/filter`** returns 403 for role-4 users. Dispatchers
(other roles) can query. Don't surface that endpoint on the conductor app.

---

## 6. Common pitfalls that bit us already

- **Inline `#` in env files** — Docker's env-file parser treats everything
  after `=` as the value. Keep comments on their own line.
- **`openssl rand -base64` output has newlines in it** — if you generate
  tokens client-side for testing, strip them.
- **JQ escape in bash** — `has(\"data\")` style bugs in smoke scripts;
  test from Postman first.
- **Kong admin API** on the server lives at `http://localhost:20101`.
  Don't assume `/api/v1` prefix — Kong doesn't use one.
- **Invalid JSON escapes** — regex `\d` in a JSON string must be stored as
  `\\d` or `[0-9]`. Hand-editing config in SQL bit us here; mobile code
  that constructs JSON by string concat should watch for the same.
- **The backend ignores anything you send in the body that isn't a known
  field**. But `clientReference` missing on payment is a 400, not an
  ignore — know the required ones.

---

## 7. What's been verified end-to-end as of this handoff

Latest smoke (0.0.12) through DNS → Kong HTTPS → container → MariaDB → KVCS:

```
====   30 passed  /  1 failed   ====
```

The 1 failure is a jq-escape bug in the smoke's step-1 assertion, not a
backend bug. All business invariants (idempotency, scoping, field hiding,
logout+re-auth, payment cap, dedup) are green.

Image shipped to the server: `parking-manager:0.0.13-amd64` (adds the
location probe loop + silent FCM).

---

## 8. Starter routes to hit from the mobile, in order

1. `GET  /api/v1/payment/config` — public, confirms reachability.
2. `POST /api/v1/parkingManager/pattern/filter` — fetch plate-pattern catalog once; cache offline.
3. `POST /api/v1/payment/method/filter` — fetch form configs (CASH + MoMo); drives the payment UI.
4. `POST /api/v1/identityProvider/authentication/authenticate` — get bearer. Send the full `device` block.
5. `GET  /api/v1/payment/checkBalance?type=vehicle&account=RAA071W` — validates bearer + KVCS upstream.
6. `POST /api/v1/parkingManager/parking/park-in` — the first write flow.
7. `PATCH /api/v1/parkingManager/parking/{id}/park-out` — the first update flow.
8. `POST /api/v1/payment/transaction` — payment with `clientReference`.
9. `POST /api/v1/location` — start location reporting on a timer + on resume. Plug the FCM router for `LOCATION_PROBE`.

Each has a worked example in `docs/MOBILE_INTEGRATION.md` §1-§10.

---

## 9. FCM push types the mobile MUST route

```js
switch (remoteMessage.data?.type) {
  case "INSPECTION_CALL":      // show modal / notification
  case "PARK_IN_CONFIRMATION": // optional in-app toast
  case "PARK_OUT_COMPLETED":   // receipt screen
  case "SESSION_LOGGED_OUT":   // wipe local session, go to login
  case "LOCATION_PROBE":       // SILENT — fire one POST /api/v1/location
}
```

All five documented in `docs/MOBILE_INTEGRATION.md §7`.

---

## 10. Open items (backend side, not blocking mobile)

- Identity module doesn't go through the integration-template flow like the
  rest of the system. Planned refactor; the wire contract stays the same.
- `spring.jpa.open-in-view` left at Spring default (on). A latent
  lazy-serialization bug on park-out responses would surface if that flag
  flips. Mobile won't see it.
- Location archive is server-only. If you want historical fixes beyond the
  live 5 per device, we need a new endpoint — ask when you need it.

---

## 11. How to reach the backend author

User's email is on record: `c.ishimwe@bk.rw`. Open a GitHub issue on
`iaubain/misic_rp_backend` for anything that looks like a backend bug.
