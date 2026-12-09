# ParkingManager — mobile dev handoff

**Handoff ID:** `PM-MOBILE-20261209-8a2c50e4`
**Issued:** 2026-12-09 (updated — supersedes `PM-MOBILE-20261209-0f6d8e1c`)
**Image in flight:** `parking-manager:0.0.14-amd64`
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

Full auth payload — the five new `device.*` fields (`appStatus`,
`sessionStatus`, `powerMode`, `batteryLevel`, `networkStatus`) are
optional at auth but **required habit for the location flow**, so
start sending them from day one so the mobile has one serialiser
code path:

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
    "sessionStatus": "ACTIVE",
    "powerMode":     "NORMAL",
    "batteryLevel":  68,
    "networkStatus": "CELLULAR_4G"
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
| **Backend sends `LOCATION_PROBE` silent FCM pushes**. | Respond by posting **one** fresh fix to `/api/v1/location`. See §5 below. |
| **Location cadence is server-echoed** — every `/location` response carries a `cadence` block. | Read `cadence.profile`, `cadence.nextFixAt`, `cadence.minMoveMeters`, `cadence.maxSilenceMinutes` and schedule accordingly. `SUSPENDED` = stop posting; `DISPATCH_ACTIVE` = 60s; `SHIFT_BACKGROUND` = ~2.5 min default. |
| **`POST /api/v1/location/batch`** takes 1-50 fixes. | Use for offline-buffer flush. Single radio wake for the whole flush. |
| **`device.powerMode: "SAVER"` suppresses the probe cycle for that session.** | Only send SAVER when OS truly is in battery-saver. Otherwise the server can't tell "alive but quiet" from "device dead". |
| **`location.capturedAt` ≠ server `createdDate`.** | Fill `capturedAt` with the mobile's clock at fix time. Server stamps `createdDate` at persist time. |

---

## 5. Location — mobile responsibilities

See `docs/MOBILE_INTEGRATION.md §10` (fully reshuffled) for the endpoint spec,
§7.5 for the FCM probe. Highlights:

### 5.1 Three endpoints

| Endpoint | Use when |
|---|---|
| `POST /api/v1/location` | Normal foreground tick; single fix. |
| `POST /api/v1/location/batch` | Flushing an offline buffer; 1-50 fixes per call. **Single radio wake for the whole buffer — this is the big battery saver.** |
| `POST /api/v1/location/filter` | Dispatch UI only; **403** for role-4. Conductor app should not expose it. |

### 5.2 Cadence is server-driven — read the `cadence` block on every response

```json
"cadence": {
  "profile":           "SHIFT_BACKGROUND",
  "nextFixAt":         "2026-12-09T10:47:43+02:00",
  "minMoveMeters":     20,
  "maxSilenceMinutes": 5
}
```

Three profiles the server may hand you:

| Profile | Cadence | Distance gate | Mobile action |
|---|---|---|---|
| `SHIFT_BACKGROUND` (90% default) | ~2.5 min | suppress if moved <20m; hard ceiling 5 min | Schedule next post at `nextFixAt`. Skip if motion <`minMoveMeters` AND it's still before `now + maxSilenceMinutes`. |
| `DISPATCH_ACTIVE` (ops live-map) | 60s | none (0m) | Post every 60s regardless of movement. |
| `SUSPENDED` (silenced) | — | — | **Stop your periodic timer.** `nextFixAt` is `null`. Keep the FCM listener alive — server re-wakes via `LOCATION_PROBE`. |

The server decides the profile per session. Mobile just obeys the latest echo.
Switching DISPATCH_ACTIVE ↔ SHIFT_BACKGROUND converges within one cadence window.

### 5.3 Non-cadence lifecycle triggers (always fire one fix, cadence or not)

| Trigger | Action |
|---|---|
| App resume → user signed in | One fix, `appStatus:"ACTIVE"` + current GPS |
| Backgrounded | One fix, `appStatus:"PAUSED"` |
| Uncaught crash → next launch | One fix, `appStatus:"CRASHED"`, last cached coords + `capturedAt` of the crash |
| `LOCATION_PROBE` FCM received | **One** fix within ~30s (don't batch; don't cache a stale one) |
| Logout / session kill | Optional best-effort fix with `sessionStatus:"EXPIRED"` |
| Device enters OS battery-saver | One fix with `device.powerMode:"SAVER"` — tells server "stop probing me" |
| Device leaves battery-saver | One fix with `device.powerMode:"NORMAL"` — tells server "probes are welcome again" |
| Offline → online | Flush buffered fixes via `/batch` (not `/`), one call |

### 5.4 Accuracy / provider choice

- Periodic loop + probe response: **`PRIORITY_BALANCED_POWER_ACCURACY`**
  (fused, ~50-100m). Sufficient for lane/shift tracking. ~5× cheaper than
  HIGH_ACCURACY.
- `PRIORITY_HIGH_ACCURACY` only if a specific business feature genuinely
  needs sub-10m (none today).

### 5.5 DeviceInfo payload — fill all five optional signals

On every location post:

```json
"device": {
  "id":            "<serial>",
  "appVersion":    "Horizon 0.29",
  "deviceOs":      "Android 16",
  "appStatus":     "ACTIVE" | "PAUSED" | "DESTROYED" | "CRASHED",
  "sessionStatus": "ACTIVE" | "EXPIRED",
  "powerMode":     "NORMAL" | "SAVER",
  "batteryLevel":   0..100,
  "networkStatus": "WIFI" | "CELLULAR_4G" | "CELLULAR_3G" | "CELLULAR_2G" | "ETHERNET" | "OFFLINE" | "UNKNOWN"
}
```

**`powerMode: "SAVER"` has a server-side effect** — the probe cycle skips you
that round. Don't send SAVER unless the OS truly is in battery-saver, or ops
won't be able to tell silent-but-alive from genuinely-dead devices.

### 5.6 LocationFix payload

```json
"location": {
  "longitude":  30.1086,
  "latitude":  -1.9538,
  "speed":     42,
  "capturedAt": "2026-12-09T10:45:12.034Z",
  "other":     { "accuracy": 8, "bearing": 275, "provider": "fused",
                 "altitude": 1480, "satellitesInView": 7, "timeToFirstFixMs": 820 }
}
```

- `capturedAt` is **the mobile's fix timestamp**, not the submit time. Matters
  when batch-flushing — the server stamps `createdDate` at persist time but
  dashboards show `capturedAt` as the "when was this taken".
- `other` is free-form. Send everything useful; no schema enforced.

### 5.7 Offline buffer

- FIFO, cap at ~50 (match `LOCATION_BATCH_MAX_FIXES`).
- Keep the most recent 50 if the cap would overflow (older fixes drop).
- On reconnect flush via `/batch`. If the batch 400s with
  `LOCATION_BATCH_TOO_LARGE`, split and retry — server caps at 50 per call,
  configurable.
- Live table only keeps the latest 5 per device. The archive sweep moves the
  rest. Mobile doesn't need to worry about this.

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

Latest smoke (0.0.13) through DNS → Kong HTTPS → container → MariaDB → KVCS:

```
====   30 passed  /  1 failed   ====
```

The 1 failure is a jq-escape bug in the smoke's step-1 assertion, not a
backend bug. All business invariants (idempotency, scoping, field hiding,
logout+re-auth, payment cap, dedup) are green.

Image to ship: **`parking-manager:0.0.14-amd64`** (batch endpoint + cadence
echo + device power/network signals + probe honours SAVER).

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
9. `POST /api/v1/location` — start location reporting on a timer + on resume. Plug the FCM router for `LOCATION_PROBE`. Wire the `cadence` echo into your posting loop. Use `/location/batch` for offline-buffer flush.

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
