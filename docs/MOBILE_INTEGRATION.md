# ParkingManager — Mobile Integration Guide

Target audience: an engineer (human or AI) writing the Android/iOS client. Everything here
is the wire contract against the ParkingManager backend. Backend-internal / operator-only
endpoints (callbacks, template CRUD, provider CRUD, etc.) are **not listed here** — they're
documented in `ARCHITECTURE.md` instead.

- **Base URL**: `https://{host}/parkingManager` (dev: `http://localhost:9099/parkingManager`)
- **All paths below are relative to the base URL** and start with `/api/v1`.
- **Content-Type**: `application/json` for every request with a body.
- **Auth**: `Authorization: Bearer <jwt>` on every call marked **🔒** below.
- **Device header**: `X-Device-Id: <same device.id you sent to /authenticate>` is **mandatory** on every 🔒 call. The server verifies the token was issued to this device — mismatch → 401.

---

## 0. Response envelope (every response)

**Success**

```json
{
  "success": true,
  "data": { /* endpoint-specific */ },
  "timestamp": "2026-12-04T09:15:33.000Z"
}
```

**Error**

```json
{
  "success": false,
  "message": "human-readable explanation",
  "errors": ["ERROR_CODE"],
  "timestamp": "2026-12-04T09:15:33.000Z"
}
```

HTTP status matches the semantic. `errors[0]` is the machine-readable code; use it for i18n
and branching. `message` is for logs / dev tooltips.

**Framework-level error codes (any endpoint)**

| HTTP | code | meaning | client action |
|---:|---|---|---|
| 401 | `TOKEN_MISSING` | no `Authorization` header | re-login |
| 401 | `TOKEN_MALFORMED` | not valid JWT | re-login |
| 401 | `TOKEN_EXPIRED` | access token expired | call `/authentication/refresh` |
| 401 | `TOKEN_SIGNATURE_INVALID` | signature mismatch | re-login |
| 401 | `SESSION_NOT_FOUND` | session revoked | re-login |
| 401 | `SESSION_INACTIVE` | marked inactive | re-login |
| 401 | `DEVICE_MISMATCH` | `X-Device-Id` differs from the session's | re-login |
| 400 | `VALIDATION_FAILED` | payload/query rejected — read `errors[]` | fix fields |
| 400 | `MISSING_PARAMETER` | required query param absent | fix caller |
| 404 | `NOT_FOUND` | resource id unknown | show "not found" |
| 409 | `CONSTRAINT_VIOLATION` | duplicate / concurrent edit | reload + retry |
| 500 | `INTERNAL_ERROR` | unhandled server error | retry with backoff |

---

## 1. Authentication

### 1.1 `POST /api/v1/identityProvider/authentication/authenticate`

Logs in with phone + 4-digit PIN. Issues a JWT + refresh token. The FCM token on
`device.firebaseToken` is **persisted on the session** server-side; it's write-only on the
wire (never returned). To rotate later use §1.6.

**Request**

```json
{
  "phoneNumber": "0785534672",
  "pin": "0000",
  "device": {
    "id": "andr_uid_abc123",
    "appVersion": "v29",
    "deviceOs": "Android 16",
    "firebaseToken": "fqcYKPFSTAiv1qKBrKFoxO:APA91bFmz...",
    "appName": "MISIC_CONDUCTOR",
    "packageName": "com.misic.conductor",
    "countryCode": "rw",
    "versionCode": 29
  }
}
```

| field | notes |
|---|---|
| `phoneNumber` | 10 digits, leading `0` (`07xxxxxxxx`) |
| `pin` | 4 digits |
| `device.id` | **stable per install**; the server pins every session + token to it. This same value goes on `X-Device-Id` on every protected call afterwards. |
| `device.firebaseToken` | current FCM registration token; rotate later via §1.6 |
| `device.appStatus` | optional. `ACTIVE` / `PAUSED` / `DESTROYED` / `CRASHED`. Only meaningful on `POST /api/v1/location` (§10); auth ignores it. |
| `device.sessionStatus` | optional. `ACTIVE` / `EXPIRED`. Same story — location-only. |
| `device.appName` / `packageName` / `countryCode` / `versionCode` | optional, send **all four** or skip. When present, the response adds an `appUpdate` block pointing at the latest release (saves a round-trip to §12.2). If any of the four is missing the server skips the lookup and you fall back to `GET /application/checkUpdate`. |

**Success — 200**

```json
{
  "success": true,
  "data": {
    "status": { "code": 100, "desc": "Success" },
    "session": {
      "sessionId": "95055905-5071-4d9a-8e74-cc18e28eb14b",
      "type": "Bearer",
      "accessToken": "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9...",
      "refreshToken": "0669e56e-9fdb-47db-8d7d-83a97877d3fb",
      "expiresInSec": 1800
    },
    "profile":    { "phoneNumber": "0785534672", "names": "Ishimwe Consolateur Aubain" },
    "role":       { "id": 4, "name": "Parking conductor" },
    "deployment": { "zone": { "id": 128, "name": "Kicukiro Centre" },
                    "location": { "id": "1030603", "name": "Kicukiro" } },
    "supervisor": { "id": 747, "msisdn": "0732767440", "names": "MUGIRAMPUHWE BARTHAZAR" },
    "appUpdate": {
      "requireUpdate":     true,
      "isBehind":          true,
      "forceUpdate":       true,
      "downloadUrl":       "https://misic-downloads.galaxygroup.biz/conductor/1.35.0.apk",
      "latestVersionCode": 35,
      "appName":           "MISIC_CONDUCTOR",
      "packageName":       "com.misic.conductor",
      "countryCode":       "rw"
    }
  }
}
```

Client notes:
- **`sub` claim is a one-way pseudonym of the userId**, shape `u_<base64url-22>`. Same userId always maps to the same hash (per server key), but the raw id is not recoverable from it. Use `sub` as a stable per-user cache key; **do not try to parse a numeric userId out of it**. Server-side authz works via `sid` (session id), not `sub`.
- The real userId never leaves the backend via responses — if a UI needs to display "it's you", use the login response's `profile.names` / role; otherwise rely on `sub` for identity continuity between sessions.
- `role.id == 4` = conductor (payment/history/dashboard auto-scoped server-side).
- Schedule silent refresh at ~`expiresInSec * 0.8`.
- **`appUpdate` block** (present only when the four `device.appName/packageName/countryCode/versionCode` fields were on the request AND a release matches). Treat it as the same data §12.2 returns:
  - `requireUpdate == true` → kick off the background APK download now; when it finishes, pop the update screen (same page the "Rebimpinduka" menu opens).
  - `isBehind == true` + `requireUpdate == false` → optional upgrade; show a dismissible prompt.
  - Field absent / `null` → no new release; nothing to do.

**Errors**

| HTTP | code | meaning |
|---:|---|---|
| 401 | `AUTH_FAILED` | wrong phone / pin |
| 502 | `AUTH_UPSTREAM_ERROR` | upstream auth service down |

### 1.2 `POST /api/v1/identityProvider/authentication/refresh`

Trades a refresh token for a new access token. Doesn't need `Authorization` header.

**Request**

```json
{ "refreshToken": "0669e56e-9fdb-47db-8d7d-83a97877d3fb" }
```

**Success** — same `data.session` block as `/authenticate`.

**Errors**

| HTTP | code | meaning |
|---:|---|---|
| 401 | `INVALID_REFRESH_TOKEN` | not recognised / already consumed |

### 1.3 `POST /api/v1/identityProvider/authentication/logout` 🔒

Ends the current session. Body empty. `data: null` on 200.

### 1.4 `GET /api/v1/identityProvider/authentication/validateToken` 🔒

Returns 200 if the token is valid; 401 otherwise. Use at app start.

### 1.5 `POST /api/v1/identityProvider/sessions/{sessionId}/kill` 🔒

Kills a specific session (yours or someone else's if your role allows). Useful for
"sign out on all devices".

### 1.6 `PATCH /api/v1/identityProvider/sessions/firebase-token` 🔒

Rotate the FCM registration token without re-authenticating.

```json
{ "firebaseToken": "<new FCM token from the SDK>" }
```

Call on every app start after login + in the Firebase `onTokenRefresh` callback.

---

## 2. Parking operations

### 2.1 `POST /api/v1/parkingManager/parking/park-in` 🔒

Create a parking record for a vehicle entering. Fires async side-effects: upstream debt
lookup, upstream contact lookup, SMS to owner, inspection scheduling, tariff attachment —
none of them block the response.

**Request**

```json
{
  "vehicleNumberPlate": "RAA071W",
  "vehicleType": "class_2",
  "countryCode": "RW"
}
```

| field | required | notes |
|---|:---:|---|
| `vehicleNumberPlate` | ✓ | will be uppercased + space-stripped server-side |
| `vehicleType` | — | **honoured only when the server is in `UI_PROVIDED` mode**. Under `BACKEND_PROVIDED` (future upstream lookup) the server ignores this field and resolves its own type. |
| `countryCode` | — | ISO-2. Pass `RW` to apply plate-pattern validation; `OTHER` or omit → skip validation |

**Note**: no `parkInSessionId` — the server resolves the session from the bearer token.

**Success — 200** — returns a flat `ParkingLogDto` projection (no sessions, no billing internals).

```json
{
  "success": true,
  "data": {
    "id": "036afb52-5d44-4588-96a2-ea3435f7a8e8",
    "vehicleNumberPlate": "RAA071W",
    "vehicleType": "class_2",
    "vehicleTariffType": "ab12cd34-9f5e-4e3c-8a0d-5b7c2e9f3a11",
    "status": "ONGOING",
    "parkInTime": "2026-12-04T09:15:33.000Z",
    "parkOutTime": null,
    "parkInSessionId": "95055905-5071-4d9a-8e74-cc18e28eb14b",
    "parkOutSessionId": null,
    "parkUnitSpent": null,
    "parkingCharges": null,
    "existingBalance": 0.00,
    "payableAmount": 0.00,
    "parkingChargeId": null,
    "balanceFetchedAt": null,
    "nextInspectionDue": "2026-12-04T09:45:33.000Z",
    "subscription": null,
    "subscriptionFetchedAt": null,
    "hasActiveSubscription": false,
    "parkInLocationId": 128,
    "parkOutLocationId": null,
    "createdDate": "2026-12-04 11:15:33",
    "updatedDate": "2026-12-04 11:15:33"
  }
}
```

`parkInLocationId` / `parkOutLocationId` are snapshots of the conductor's deployment zone id (same value as `/authenticate → data.deployment.zone.id`) at park-in / park-out. Stays stable even if the conductor is re-deployed later.

**`subscription` shape** (when the inquiry landed; `null` otherwise):

```json
{
  "plateNum":       "RAK561I",
  "status":         "ACTIVE",
  "subscriptionId": "12080366-RAK561I",
  "creationTime":   "2026-12-15T16:46:15Z",
  "expirationTime": "2027-01-15T21:59:59Z",
  "locationId":     "102"
}
```

| field | type | notes |
|---|---|---|
| `plateNum` | string | Echo of the plate the server queried. Compared against `parkingLog.vehicleNumberPlate` (case-insensitive) when computing `hasActiveSubscription`. |
| `status` | string | Observed values: `ACTIVE`, `INACTIVE`, `EXPIRED`, `CANCELLED`. Only `ACTIVE` contributes to `hasActiveSubscription`. Treat as free-form string on the mobile side — don't block on an unknown value. |
| `subscriptionId` | string | Upstream primary key. Useful for the "subscription active — valid until X" display line. |
| `creationTime` | string (ISO-8601 UTC) | When the subscription was created upstream. |
| `expirationTime` | string (ISO-8601 UTC) | Compared against server `now()` at every read to drive `hasActiveSubscription`. |
| `locationId` | string | Zone id the subscription is valid at (upstream's own id space — not necessarily the same as `parkInLocationId`). Today we don't enforce a match; ops decided a subscription is honoured across zones. |

The backend stores whatever upstream returned (including any new fields upstream may add later) on the row's `subscription` JSON column. Mobile only sees the fields above. If you need to display a new field upstream adds, ask backend to surface it — don't parse the raw column.

**Subscription + balance async landing.** Both `existingBalance` + `subscription` get populated by async upstream calls fired on park-in. For a few seconds after the response:
- `balanceFetchedAt` / `subscriptionFetchedAt` are both `null` → neither has landed yet. Treat the row as "waiting"; refetch after a couple of seconds for the real values.
- `subscription` carries the raw upstream payload once the inquiry lands; `hasActiveSubscription` is a server-computed convenience boolean (`plateNum` matches + `status == "ACTIVE"` + `expirationTime >= now()`).
- `hasActiveSubscription: true` → `payableAmount` is `0`. The mobile should either skip the payment screen or show "no payment required — subscription active".

Status values you'll see:
- `ONGOING` — happy path
- `VERIFICATION_REQUIRED` — the plate has an active log by another user; inspection fired on the old session. Hold off on park-out until it resolves.

Field notes:
- `vehicleTariffType` is the tariff row id; use `/api/v1/tariff/tariffs/filter` to fetch the config if you need it. On park-in the server resolves the tariff for `vehicleType` and stamps it on the log — if the mapped type has no tariff configured, the server falls back to the default vehicle type's tariff so `parkingCharges` won't silently resolve to zero.
- `parkInSessionId` / `parkOutSessionId` are the session UUIDs (traceability); no profile, no device, no deployment leak through.
- Sessions, billing internals (`billingLastError`, `billingRecorded*`, `billingRetryCount`, `billingUpstreamRef`), and `deletedAt` are intentionally **not** in this response — they're backend-only concerns.

**Errors**

| HTTP | code | meaning |
|---:|---|---|
| 400 | `PLATE_INVALID` | plate is empty after sanitisation |
| 400 | `PLATE_COUNTRY_UNKNOWN` | country code has no pattern catalog |
| 400 | `PLATE_PATTERN_MISMATCH` | plate doesn't match any regex for that country |
| 409 | `PARKING_LOG_ALREADY_ACTIVE` | **the same conductor already has an ONGOING log for this plate** — double-tap guard. Message carries the existing log id; mobile should load that row, not retry. |

### 2.2 `PATCH /api/v1/parkingManager/parking/{parkingLogId}/park-out` 🔒

Close a parking log. Charges are calculated synchronously and already present in the response.

- **No body.**
- The parking log id is in the path.
- Session comes from the token.

**Success — 200** — same flat `ParkingLogDto` as park-in, with the final values filled in:

```json
{
  "success": true,
  "data": {
    "id": "036afb52-5d44-4588-96a2-ea3435f7a8e8",
    "vehicleNumberPlate": "RAA071W",
    "vehicleType": "class_2",
    "vehicleTariffType": "ab12cd34-...",
    "status": "COMPLETED",
    "parkInTime":  "2026-12-04T09:15:33.000Z",
    "parkOutTime": "2026-12-04T11:12:08.000Z",
    "parkInSessionId":  "95055905-...",
    "parkOutSessionId": "95055905-...",
    "parkUnitSpent": 2,
    "parkingCharges": 400.00,
    "existingBalance": -1560.00,
    "payableAmount": 1960.00,
    "parkingChargeId": "<ticket uuid>",
    "balanceFetchedAt": "2026-12-04T09:15:35.112Z",
    "nextInspectionDue": "...",
    "subscription": null,
    "subscriptionFetchedAt": "2026-12-04T09:15:35.308Z",
    "hasActiveSubscription": false,
    "parkInLocationId": 128,
    "parkOutLocationId": 128,
    "createdDate": "2026-12-04 11:15:33",
    "updatedDate": "2026-12-04 13:12:08"
  }
}
```

**Important fields**:
- `existingBalance` — **signed**. Negative means the vehicle owes that amount from prior
  stays; positive means it has credit / savings with the parking system; zero / null means
  nothing on record.
- `payableAmount` — server-computed total the customer should pay to settle the current
  stay. `payableAmount = max(0, parkingCharges - existingBalance)`. Both signs of
  `existingBalance` fold naturally: for debt (negative) the subtraction becomes addition
  of the absolute debt; for credit (positive) the amount is reduced and clamps at zero.
  Always a non-negative number. **Use this as the default amount to display on the
  "pay now" screen.** Never derive it client-side.
- `parkUnitSpent` — ceiling of (`parkOutTime − parkInTime`) in hours, floor 1. Even 1 second of parking = 1 unit; 2h00m = 2 units; 2h01m = 3 units.
- `parkingCharges` — `tariff.fixedCharge × parkUnitSpent` (HOURLY config). If 0 unexpectedly, check that `vehicleTariffType` is non-null — it should always be stamped at park-in.

Sensitive/internal fields are **not** serialised on the parking DTO: no `parkInSession`/`parkOutSession` objects (only their ids), no `userId`, `createdBy`, `updatedBy`, no billing columns, no `deletedAt`. If you need the current user's identity, use the pseudonymised `sub` claim from the JWT.

**Errors**

| HTTP | code | meaning |
|---:|---|---|
| 404 | `NOT_FOUND` | parking log id unknown |
| 409 | `PARKING_LOG_ALREADY_COMPLETED` | already parked out |
| 403 | `PARK_OUT_NOT_OWNER` | role 4: can only park-out vehicles you parked in |

### 2.3 `GET /api/v1/parkingManager/parking/{id}` 🔒 / `POST /filter` 🔒

Standard fetch + filter. Filter payload shape → §6.

### 2.4 `PATCH /api/v1/parkingManager/inspection?id={inspectionId}&isInParking=true|false` 🔒

Respond to an inspection prompt. **One endpoint, two query params, no body.**

- `isInParking=true` → confirms the vehicle is still parked (clears the inspection).
- `isInParking=false` → confirms the vehicle has left; the backend auto-closes the underlying parking log (synthetic park-out).

**Success — 200** — the resolved `ParkingInspectionCall` row.

### 2.5 `GET /api/v1/parkingManager/inspection/{id}` 🔒 / `POST /filter` 🔒

Standard fetch + filter.

---

## 3. Payments

### 3.0 `GET /api/v1/payment/config`

**Public — no token required.** Mobile reads this at app start to shape its UI.

**Success — 200**

```json
{
  "success": true,
  "data": { "prepaymentEnabled": false }
}
```

Use `prepaymentEnabled` to decide whether to let the user type an amount above the
computed `payableAmount` / shown dues — when `false` the backend will reject anything over
the cap with `PAYMENT_OVERPAYMENT_NOT_ALLOWED`.

### 3.1 `POST /api/v1/payment/transaction` 🔒

Initiate a payment. The form body shape depends on the method's `form_config` (fetched at
app start via §3.8). **The backend decides SYNC vs ASYNC based on the method's kind** —
CASH is sync (response carries the terminal state), MOMO is async (response is PENDING,
the row flips later via webhook / check-status / recon).

**Request — generic**

```json
{
  "methodName": "CASH_FIELD" | "MOMO_MTN" | "MOMO_AIRTEL",
  "clientReference": "5f9d4b2e-9a3c-4ab0-bc87-18e1cfb93d46",
  "form": { /* per-method fields; see below */ }
}
```

`clientReference` is **required** on every payment. Generate a UUID once **per intent**
on the mobile and **reuse it on every retry** of the same intent. The server dedupes on
`(userId, methodName, clientReference)`:

- First call with a given tuple → creates the payment as normal.
- Any subsequent call with the same tuple → **409 `PAYMENT_DUPLICATE_REQUEST`** with the
  original transaction id in the message. The mobile should re-fetch it via
  `GET /payment/transaction/{id}` and show that row, not retry.

This protects against button mashing AND against network-retry double-charges. A new
intent (e.g. user cancels and starts over, or pays again with a different amount) means
a new UUID.

#### CASH — `methodName: "CASH_FIELD"`

```json
{
  "methodName": "CASH_FIELD",
  "form": {
    "amount": "100",
    "dest_plate_num": "RAA071W",
    "paid_by": "Ishimwe Consolateur Aubain",
    "parkingLogId": "036afb52-5d44-4588-96a2-ea3435f7a8e8"
  }
}
```

| field | required | notes |
|---|:---:|---|
| `amount` | ✓ | digits + optional 2-dp decimal (`^\d+(\.\d{1,2})?$`) |
| `dest_plate_num` | ✓ | 1–16 chars. Pre-filled from the preceding dues-check screen and rendered **read-only** on the payment form (`isEditable: false` in the form config). |
| `paid_by` | — | who handed over cash (operator name) |
| `parkingLogId` | ★ | **required when paying for an existing parking log** — i.e. park-out receipt, history screen, customer returning to clear dues. **Omit for casual/ad-hoc field collection** (customer walks up, wants to clear plate dues without a current parking session). |

#### MOMO — `methodName: "MOMO_MTN"` or `"MOMO_AIRTEL"`

```json
{
  "methodName": "MOMO_MTN",
  "form": {
    "amount": "400",
    "paymentSPAccountId": "250785534672",
    "destAccountId": "RAA071W",
    "descr": "Parking RAA071W",
    "parkingLogId": "036afb52-5d44-4588-96a2-ea3435f7a8e8"
  }
}
```

| field | required | notes |
|---|:---:|---|
| `amount` | ✓ | whole number only (`^\d+$`) — MoMo doesn't do decimals |
| `paymentSPAccountId` | ✓ | payer MSISDN. **Accepts either local or international form**: `07xxxxxxxx` (10 digits) **or** `2507xxxxxxxx` (12 digits). Regex: `^(?:2507[2-9]\d{7}\|07[2-9]\d{7})$`. UI type is `NUMBER` — render a numeric keypad. **Server normalises to the `2507…` form** via the field's `prefix: "250"` (leading `0` stripped, `250` prepended if not already present) — send the raw input, don't prefix client-side. Must be MTN for `MOMO_MTN`, Airtel for `MOMO_AIRTEL`. |
| `destAccountId` | ✓ | plate being paid for. Pre-filled from the preceding dues-check screen and rendered **read-only** on the payment form (`isEditable: false` in the form config). |
| `descr` | — | **optional**, 0–60 chars, shown on the MoMo PIN prompt. Omit or send empty when the user doesn't want to add one; backend tolerates and the gateway falls back to the method's default descr. |
| `parkingLogId` | ★ | same rule as CASH — required for parking-tied, omit for casual |

**Success — 200** (same shape regardless of method)

```json
{
  "success": true,
  "data": {
    "id": "d9d5c498-a32e-44e9-8f3b-1ea00b71865c",
    "methodName": "MOMO_MTN",
    "kind": "MOMO",
    "amount": 400.00,
    "destinationRef": "RAA071W",
    "userId": "551",
    "status": "PENDING" | "PENDING_UPSTREAM" | "SUCCESS" | "FAILED",
    "requestedAt": "...",
    "respondedAt": "...",
    "upstreamRef": "32370238533",
    "errorCode": null,
    "errorMessage": null
  }
}
```

**Status progression**

| status | meaning | mobile action |
|---|---|---|
| `PENDING` | submitted, upstream call in flight (MOMO only; CASH goes straight to terminal) | poll or wait for push |
| `PENDING_UPSTREAM` | MoMo accepted, waiting on subscriber PIN | poll `/payment/transaction/{id}` or wait for push |
| `SUCCESS` | terminal — paid | show receipt |
| `FAILED` | terminal — `errorCode`/`errorMessage` tell you why | show user-facing reason |

**MOMO error codes** (on terminal `FAILED`)

| `errorCode` | permanent | meaning |
|---|:---:|---|
| `MOMO_UNKNOWN_SP_REQUEST` | yes | upstream returned `REQUESTSTATUS=307` ("unknown/new SP request") — treated as failure per the MoMo team |
| `MOMO_REJECTED` | yes | subscriber cancelled PIN |
| `MOMO_UNAUTHORISED` | yes | operator not permitted for that plate |
| `MOMO_INSUFFICIENT` | yes | insufficient balance |
| `MOMO_CAP_REACHED` | yes | daily/monthly cap |
| `MOMO_DEST_NOT_FOUND` | yes | destination not found |
| `MOMO_SP_MISMATCH` | yes | MSISDN not on the declared SP |
| `MOMO_PIN_TIMEOUT` | yes | subscriber never confirmed |
| `MOMO_DUPLICATE` | yes | duplicate paymentRef |
| `MOMO_UPSTREAM_ERROR` / `MOMO_UPSTREAM_OUTAGE` | no | transient; retried server-side |

**CASH error codes**

| `errorCode` | permanent | meaning |
|---|:---:|---|
| `MANUAL_PAYMENT_BAD_REQUEST` | yes | upstream rejected shape |
| `MANUAL_PAYMENT_DUPLICATE_WINDOW` | yes | same user+amount+plate within 5 min — wait |

**Framework-level**

| HTTP | code | meaning |
|---:|---|---|
| 400 | `VALIDATION_FAILED` | per-field errors in `errors[]` (incl. missing `clientReference`) |
| 400 | `PAYMENT_METHOD_UNKNOWN` | `methodName` not in catalog |
| 400 | `PAYMENT_METHOD_DISABLED` | method exists but disabled |
| 400 | `PAYMENT_AMOUNT_INVALID` | `amount` missing or ≤ 0 |
| 400 | `PAYMENT_CLIENT_REFERENCE_REQUIRED` | `clientReference` missing / blank |
| 409 | `PAYMENT_DUPLICATE_REQUEST` | **same `(userId, methodName, clientReference)` tuple already exists**. Message carries the existing `payment.id`. Mobile: `GET /payment/transaction/{id}` to recover state, don't retry. |
| 401 | `PAYMENT_SESSION_REQUIRED` / `_INVALID` / `_INACTIVE` | session problem |

**Payment-cap errors** (only when the ops config has `prepayment-enabled=false` — the current default)

| HTTP | code | meaning | mobile action |
|---:|---|---|---|
| 400 | `PAYMENT_OVERPAYMENT_NOT_ALLOWED` | amount exceeds the computed cap. Two shapes:<br>• **parking-log flow** → amount > `parkingLog.payableAmount`<br>• **casual flow** → amount > vehicle's outstanding debt, OR vehicle has credit/clean account | re-prompt with the capped amount or display the `message` verbatim |
| 400 | `PAYMENT_SUBSCRIPTION_ACTIVE` | the vehicle has an active subscription (`parkingLog.hasActiveSubscription == true`). Nothing is payable against this log. | hide the payment screen or show "no payment required — subscription active" |
| 400 | `PAYMENT_PARKING_LOG_UNKNOWN` | sent `parkingLogId` doesn't match a row | re-select the parking log or reload |
| 409 | `PAYMENT_DUES_UNAVAILABLE` | can't reach the upstream debt service right now (casual flow only) | tell the user to retry in a moment |

> The server-side flag is `payment.prepayment-enabled` (env: `PAYMENT_PREPAYMENT_ENABLED`).
> When `true`, the cap check is bypassed entirely and any positive amount is accepted.

### 3.2 `GET /api/v1/payment/transaction/{id}` 🔒

Fetch a single transaction. Role 4: 403 if it's not your row.

Response is the `PaymentTransaction` row minus three forensic columns — `rawRequest`, `rawResponse`, `requestContext` are **write-only** on the API (kept in the DB for debugging but never serialised). What the mobile sees:

```json
{
  "success": true,
  "data": {
    "id": "...",
    "methodName": "MOMO_MTN",
    "kind": "MOMO",
    "amount": 400.00,
    "currency": "RWF",
    "clientReference": "...",
    "destinationRef": "RAA071W",
    "status": "FAILED",
    "errorCode": "MOMO_UNKNOWN_SP_REQUEST",
    "errorMessage": "Unknown/new SP request — treated as failure per upstream",
    "mappedResponse": {
      "upstreamRef":   "...",
      "statusHint":    "307",
      "statusDesc":    "...",
      "responderCode": 100
    },
    "upstreamRef": null,
    "nextCheckStatusAt": null,
    "lastCheckStatusAt": null,
    "checkRetryCount": 0,
    "requestedAt":  "...",
    "respondedAt":  "...",
    "createdDate":  "...",
    "updatedDate":  "..."
  }
}
```

### 3.3 `POST /api/v1/payment/transaction/filter` 🔒 — TODAY's transactions

Role 4: auto-scoped to `userId = <self>`. Body is an optional [FilterRequest](#6-filter-shape-every-filter-endpoint).
Any filter you pass is AND-ed with the server-injected `createdDate >= start-of-today`.

### 3.4 `POST /api/v1/payment/transaction/archive/filter` 🔒 — OLDER transactions

Same shape, but server injects `createdDate < start-of-today`.

> **UX guideline**: "Today" and "History / Archive" should live on **different tabs or at
> least a clearly labelled toggle**. Users shouldn't think the archive is their current
> list — a conductor's muscle memory is "today's work screen"; archive is a separate
> deliberate action.

### 3.5 `GET /api/v1/payment/dashboard` 🔒

At-a-glance counters + breakdowns over a window. Role 4 is auto-scoped to the caller
server-side; the response doesn't echo the scope target.

**Query parameters** — both optional, ISO dates (`YYYY-MM-DD`), interpreted in
`Africa/Kigali`:

| name | notes |
|---|---|
| `from` | inclusive lower bound. Defaults to start-of-today. |
| `to` | exclusive upper bound. Omit for "up to now". |

A few common call shapes:

```
GET /payment/dashboard                              # today (default)
GET /payment/dashboard?from=2026-12-01              # since Dec 1, up to now
GET /payment/dashboard?from=2026-12-01&to=2026-12-08 # Dec 1..Dec 7 inclusive
GET /payment/dashboard?from=2026-12-05&to=2026-12-06 # one specific day
```

`to <= from` → **400 `DASHBOARD_RANGE_INVALID`**.

**Response**

```json
{
  "success": true,
  "data": {
    "windowStart": "2026-12-01T00:00:00+02:00",
    "windowEnd":   "2026-12-08T00:00:00+02:00",
    "total": 7, "success": 4, "pending": 2, "failed": 1,
    "totalAmount": 1700.0, "successAmount": 1000.0,
    "byMethod": [
      { "methodName": "MOMO_MTN", "count": 4, "amount": 1100.0 },
      { "methodName": "CASH_FIELD", "count": 3, "amount": 600.0 }
    ],
    "byStatus": [
      { "status": "SUCCESS", "count": 4, "amount": 900.0 },
      { "status": "PENDING", "count": 2, "amount": 400.0 },
      { "status": "FAILED",  "count": 1, "amount": 400.0 }
    ]
  }
}
```

- Both window bounds carry the server's **Kigali offset (`+02:00`)** — read them as local
  time, no UTC-to-local conversion needed.
- `windowEnd` is `null` on the default (today, open-ended) call.
- `byMethod` / `byStatus` are unsorted; sort client-side if you want a fixed UI order.
- Empty bucket means zero rows — a method/status with no activity simply won't appear.

### 3.6 `GET /api/v1/payment/checkBalance?type=vehicle&account={numberPlate}` 🔒

Sync balance lookup. Any authenticated user; no role filter.

**Query parameters**

| name | required | notes |
|---|:---:|---|
| `type` | ✓ | lowercase; only `vehicle` today |
| `account` | ✓ | for `vehicle`: the plate (uppercased server-side) |

**Success — 200**

```json
{
  "success": true,
  "data": {
    "type": "VEHICLE",
    "account": "RAK433N",
    "balance": 1960.00,
    "checkedAt": "2026-12-04T09:15:33.000Z"
  }
}
```

`balance` is **signed**:
- **Negative** → the vehicle owes that amount (e.g. `-1960.00` means "owes 1,960 RWF"). Display in red / "amount due".
- **Positive** → the vehicle has credit / savings with the parking system. Display in green / "available credit".
- **Zero** → nothing on record.

Server retries upstream 12× before giving up on an outage.

**Errors**

| HTTP | code | meaning |
|---:|---|---|
| 400 | `CHECK_BALANCE_TYPE_UNKNOWN` | type isn't one of the supported kinds |
| 400 | `CHECK_BALANCE_ACCOUNT_REQUIRED` | `account` missing |
| 502 | `BALANCE_CHECK_UPSTREAM_ERROR` | upstream debt service failed after retries |

### 3.7 `GET /api/v1/payment/chargeTransactions` 🔒 — upstream confirmed-payments passthrough

Returns the system-of-record view (CASH + MoMo combined) from upstream. Default date
window: **start of yesterday → end of today** (upstream is date-paginated in 2-day slices).

**Query parameters**

| name | required | notes |
|---|:---:|---|
| `userId` | — | role 4: forced to self. Other roles: defaults to self; can target another userId. |
| `startDateTime` | — | `yyyy-MM-dd HH:mm:ss` |
| `endDateTime` | — | `yyyy-MM-dd HH:mm:ss` |

**Success — 200**

```json
{
  "success": true,
  "data": [
    {
      "amount": 100.0,
      "confirmationTime": "2026-12-03 19:59:51",
      "destChargeId": "156001",
      "id": "120261203195913843555",
      "initiatedBy": "0785534672",
      "numberPlate": "RAK433N",
      "paidBy": "250785534672",
      "paymentRef": "11af0bd0-2521-4261-85e8-5513155b94d9",
      "paymentTime": "2026-12-03 19:59:51",
      "receivedBy": "MTN Rwanda",
      "typeName": null
    }
  ]
}
```

`initiatedByUserId` from upstream is stripped server-side to keep user ids out of response bodies.

**Channel classification (same logic the legacy app uses)**:

```java
String channel =
  received.toLowerCase().contains("mtn")    ? "MTN"    :
  received.toLowerCase().contains("airtel") ? "Airtel" :
  received.toLowerCase().contains("tigo")   ? "Tigo"   :
  (typeName != null &&
     (typeName.toLowerCase().contains("cash") ||
      typeName.toLowerCase().contains("unknown"))) ? "Cash" :
  "OTHER";
```

**Correlation back to our rows**: upstream's `paymentRef` is:
- our `PaymentTransaction.id` for MOMO
- our `PaymentTransaction.id` for ad-hoc CASH
- our `ParkingLog.id` for parking-log-driven CASH

Use `paymentRef` to 1-to-1 match against `/payment/transaction/filter` rows.

### 3.8 `POST /api/v1/payment/method/filter` 🔒 — methods + form configs

Returns the enabled payment methods + their form configs. Call at app start, cache in
memory, invalidate on first `PAYMENT_METHOD_UNKNOWN`/`DISABLED` error.

```json
{
  "success": true,
  "data": {
    "content": [
      {
        "id": "...",
        "name": "CASH_FIELD",
        "alias": "Cash",
        "icon": "data:image/svg+xml;base64,...",
        "kind": "CASH",
        "enabled": true,
        "priority": 1,
        "formConfig": [ /* field definitions — see §5 */ ],
        "responseMapping": { "upstreamRef": "upstreamRef", "message": "message" }
      }
    ],
    "page": 0, "size": 20, "totalElements": 3, "totalPages": 1
  }
}
```

---

## 4. Tariffs + Vehicle Types + Plate patterns

All three are read-only from the mobile's perspective. Call `/filter` at app start to
populate pickers + offline validation caches.

### 4.1 `POST /api/v1/tariff/vehicleType/filter` 🔒

Returns vehicle types with SVG icons under `config.icon`.

```json
{
  "id": "...",
  "name": "class_1",
  "alias": "Imodoka nto",
  "description": "compact SUV, mini van, small pickup track",
  "config": { "icon": "data:image/svg+xml;base64,..." }
}
```

The 9 canonical names are seeded on boot: `moto_bicycle`, `moto_tricle`, `class_1` through `class_7`.

### 4.2 `POST /api/v1/tariff/tariffs/filter` 🔒

Tariff rows (one per vehicle type) with `tariffConfig` + `chargeCapConfig`. Optional for
mobile — charges are computed server-side. Useful if you want to show a rate card.

### 4.3 `POST /api/v1/parkingManager/pattern/filter` 🔒

Returns the plate-pattern catalog for client-side validation.

```json
{
  "success": true,
  "data": {
    "content": [
      { "id": "...", "country": "Rwanda",      "countryCode": "RW",    "flagLocal": "🇷🇼", "sortOrder": 1,
        "patterns": [
          "^R[A-C][A-Z][0-9]{3}[A-Z]$",
          "^R[A-Z][0-9]{3}[A-Z]$",
          "^RNP[0-9]{3}[A-Z]$",
          "^RDF[0-9]{3}[A-Z]$",
          "^GOV[0-9]{3}[A-Z]{2}$",
          "^GR[0-9]{3}[A-Z]$",
          "^IT[0-9]{3}[A-Z]{1,2}$"
        ] },
      { "id": "...", "country": "Burundi",     "countryCode": "BI",    "flagLocal": "🇧🇮", "sortOrder": 2,
        "patterns": ["^BU[A-Z][0-9]{4}[A-Z]$", "^BU[A-Z]{2}[0-9]{4}$"] },
      { "id": "...", "country": "Uganda",      "countryCode": "UG",    "flagLocal": "🇺🇬", "sortOrder": 3,
        "patterns": ["^U[A-Z][0-9]{3}[A-Z]$", "^U[A-Z]{2}[0-9]{3}[A-Z]$"] },
      { "id": "...", "country": "Tanzania",    "countryCode": "TZ",    "flagLocal": "🇹🇿", "sortOrder": 4,
        "patterns": [
          "^[A-Z]{3}[0-9]{4}$", "^T[0-9]{3}[A-Z]{3}$", "^[A-Z][0-9]{3}[A-Z]{3}$",
          "^T[A-Z]{2}[0-9]{3}$", "^[A-Z]{2}[A-Z]{5}$", "^T[0-9]{4}[A-Z]{3}$"
        ] },
      { "id": "...", "country": "South Sudan", "countryCode": "SS",    "flagLocal": "🇸🇸", "sortOrder": 5,
        "patterns": ["^SSD[0-9]{3}[A-Z]{1,2}$", "^SSC[0-9]{3}[A-Z]$", "^CE[0-9]{3}[A-Z]{1,2}$"] },
      { "id": "...", "country": "Others",      "countryCode": "OTHER", "flagLocal": "🌐", "sortOrder": 6,
        "patterns": [] }
    ]
  }
}
```

- Six countries seeded by default: RW, BI, UG, TZ, SS, OTHER. Patterns are Java-flavour regex.
- `flagLocal` is the **country-flag emoji** (`🇷🇼`, `🇧🇮`, …). Render it as text (TextView / `Text` in Compose) — don't try to resolve it to a drawable.
- OR-join the patterns client-side for lightweight validation; **always still post to `/park-in` with the `countryCode`** so the server runs its authoritative check.
- **Sentinel**: `OTHER` = "pass-through" — the server skips regex validation when `countryCode=OTHER` is sent on park-in.

---

## 5. Form-config rendering rules (payment forms + any `form_config`-driven surface)

Each entry in `formConfig` has this shape:

```json
{
  "fieldName": "amount",
  "alias": "Amount",
  "typeConfiguration": {
    "type": "NUMBER" | "TEXT",
    "validation": {
      "regex": "^\\d+(\\.\\d{1,2})?$",
      "min": 1,
      "max": 10,
      "required": true
    }
  },
  "value": {
    "source": "FORM" | "TOKEN" | "STATIC" | "AUTO" | "FORM_OR_AUTO",
    "path": "parkingLogId",
    "value": "2484",
    "generator": "UUID" | "NOW_ISO" | "NOW_EPOCH_SECONDS" | "NOW_UPSTREAM_DATETIME" | "TXN_ID"
  },
  "isVisible": true,
  "order": 0,
  "isEditable": true,
  "prefix":  "250",
  "postfix": null
}
```

**New keys** (added 2026-12-08):

- `order` — ascending display order, ties broken by array position. The server uses `0..10` for visible primary inputs, `90..99` for low-priority visible inputs (description-style), `100+` for hidden server-sourced fields. **Sort the list by `order` before rendering.** A `null` or missing value should be treated as "last".
- `isEditable` — whether the UI should allow the user to change the value. `false` ⇒ render as read-only (grey out, disable keyboard). Today's usage:
  - Plate number (`dest_plate_num` on CASH, `destAccountId` on MoMo) is `isVisible: true` + `isEditable: false` — shown pre-filled from the dues-check screen, locked.
  - Every server-sourced field (`TOKEN` / `STATIC` / `AUTO` / `FORM_OR_AUTO`) is `isEditable: false`.
- `prefix` — optional string the **server prepends** to the submitted value when the value doesn't already start with it. The server strips leading zeroes first, so a phone number entered as `0785534672` or `785534672` comes out as `250785534672` when `prefix: "250"`. Only applied to `FORM` / `FORM_OR_AUTO`-sourced values. Null / absent = no normalisation.
- `postfix` — optional string the server appends when the submitted value doesn't already end with it. Same source gating as `prefix`. Null / absent = no-op.

> The mobile does **not** need to apply prefix/postfix locally — it's a server-side normalisation. Mobile shows the raw input to the user and submits it as-is; the server rewrites before the upstream call.

**Rendering rules the mobile MUST follow**:

| Condition | What the mobile does |
|---|---|
| `isVisible == true` **AND** `source == FORM` **AND** `isEditable == true` | Render a normal input. Required if `validation.required` is missing or true. Enforce `type`, `regex`, `min`, `max` client-side. Submit as `form[fieldName]`. |
| `isVisible == true` **AND** `source == FORM` **AND** `isEditable == false` | Render a read-only field pre-filled from upstream context (the mobile already knows the value — plate from the dues-check screen, for instance). Still submit it in `form[fieldName]`. |
| `isVisible == true` **AND** `source != FORM` | **Do not render — do not submit.** These are server-provided values that happen to be flagged visible for operator inspection; the server rejects attempts to override them. (Current catalog has none; included for completeness.) |
| `isVisible == false` **AND** `source == FORM` | Don't render. **Also don't submit automatically** — this is a server-recognised FORM field with a special purpose (today: `parkingLogId`). Submit only when the business flow calls for it (see "parkingLogId rule" below). |
| `isVisible == false` **AND** `source == TOKEN` | Backend resolves from the session. Mobile ignores entirely. |
| `isVisible == false` **AND** `source == STATIC` | Backend plugs in a literal. Mobile ignores entirely. |
| `isVisible == false` **AND** `source == AUTO` | Backend generates per call (UUID, date, transaction id). Mobile ignores entirely. |
| `isVisible == false` **AND** `source == FORM_OR_AUTO` | Backend reads the form field named by `value.path`; if absent/blank falls back to `value.generator`. Mobile ignores this entry but **may submit `form[path]`** when the business requires it. |

**parkingLogId rule**:
- Payment flow driven by a parking log (park-out receipt, history top-up, customer settling an old debt) → **submit `form.parkingLogId = <log.id>`**.
- Payment flow with no parking log (casual customer clearing dues) → **omit `form.parkingLogId`** entirely.

The server reads `parkingLogId` from the form when it's present and uses it as the upstream
correlation id (CASH `paymentRef` or MOMO `destChargeId`); when it's absent the server uses
the generated transaction id. Either path works; the correlation convention in the recon
feed (§3.7) reflects which one happened.

**Validation severity**: client-side validation is **advisory** — the server re-validates and
rejects with `VALIDATION_FAILED` + per-field messages in `errors[]`. If `errors[]` returns a
field name you don't render, there's a form_config drift; invalidate your cached methods and
refetch `/payment/method/filter`.

---

## 6. Filter shape (every `/filter` endpoint)

```json
{
  "filters": [
    { "field": "status", "operator": "EQ", "value": "ONGOING" },
    { "field": "createdDate", "operator": "BETWEEN", "value": ["2026-12-01T00:00:00Z", "2026-12-04T23:59:59Z"] },
    { "field": "vehicleNumberPlate", "operator": "LIKE", "value": "RAA%" }
  ],
  "sort": [{ "field": "createdDate", "direction": "DESC" }],
  "page": 0,
  "size": 20,
  "orMode": false
}
```

**Response**

```json
{
  "success": true,
  "data": {
    "content": [ /* array of entities */ ],
    "page": 0,
    "size": 20,
    "totalElements": 42,
    "totalPages": 3
  }
}
```

### 6.1 `GET /api/v1/utilities/filterOperators`

Returns the catalog of supported operators + the UI shape of their right-hand-side input.
**No auth required** — pure framework reference.

```json
{
  "success": true,
  "data": [
    { "name": "EQ",          "label": "Equals",            "valueShape": "SCALAR", "fieldShape": "PLAIN" },
    { "name": "NEQ",         "label": "Not equal",         "valueShape": "SCALAR", "fieldShape": "PLAIN" },
    { "name": "GT",          "label": "Greater than",      "valueShape": "SCALAR", "fieldShape": "PLAIN" },
    { "name": "GTE",         "label": "Greater than or equal", "valueShape": "SCALAR", "fieldShape": "PLAIN" },
    { "name": "LT",          "label": "Less than",         "valueShape": "SCALAR", "fieldShape": "PLAIN" },
    { "name": "LTE",         "label": "Less than or equal","valueShape": "SCALAR", "fieldShape": "PLAIN" },
    { "name": "LIKE",        "label": "Matches pattern",   "valueShape": "SCALAR", "fieldShape": "PLAIN" },
    { "name": "NOT_LIKE",    "label": "Does not match",    "valueShape": "SCALAR", "fieldShape": "PLAIN" },
    { "name": "STARTS_WITH", "label": "Starts with",       "valueShape": "SCALAR", "fieldShape": "PLAIN" },
    { "name": "ENDS_WITH",   "label": "Ends with",         "valueShape": "SCALAR", "fieldShape": "PLAIN" },
    { "name": "CONTAINS",    "label": "Contains",          "valueShape": "SCALAR", "fieldShape": "PLAIN" },
    { "name": "IN",          "label": "In list",           "valueShape": "LIST",   "fieldShape": "PLAIN" },
    { "name": "NOT_IN",      "label": "Not in list",       "valueShape": "LIST",   "fieldShape": "PLAIN" },
    { "name": "BETWEEN",     "label": "Between (inclusive)","valueShape": "PAIR",  "fieldShape": "PLAIN" },
    { "name": "IS_NULL",     "label": "Is empty",          "valueShape": "NONE",   "fieldShape": "PLAIN" },
    { "name": "IS_NOT_NULL", "label": "Has a value",       "valueShape": "NONE",   "fieldShape": "PLAIN" },
    { "name": "JSON_EQ",     "label": "JSON equals",       "valueShape": "SCALAR", "fieldShape": "JSON_PATH" },
    { "name": "JSON_NEQ",    "label": "JSON not equal",    "valueShape": "SCALAR", "fieldShape": "JSON_PATH" },
    { "name": "JSON_LIKE",   "label": "JSON matches",      "valueShape": "SCALAR", "fieldShape": "JSON_PATH" },
    { "name": "JSON_CONTAINS", "label": "JSON contains",   "valueShape": "SCALAR", "fieldShape": "JSON_PATH" }
  ]
}
```

**valueShape** tells the mobile how to render the right-hand-side input:
- `NONE` — no input (hide the value field)
- `SCALAR` — single value input
- `LIST` — multi-value input (chip / tag / comma-separated)
- `PAIR` — exactly two values (for BETWEEN; render two inputs)

**fieldShape** tells the mobile what to accept as the `field` on the left-hand-side:
- `PLAIN` — dotted entity path (`status`, `vehicleTariffType.name`)
- `JSON_PATH` — `columnName.dot.path.inside.the.json` (for JSON_* operators)

**Field path with dots** — the server supports relation traversal (`vehicleTariffType.vehicleType.name`); surface this in the UI if the user needs to filter on a nested field.

---

## 7. Firebase push messages (what the mobile will receive)

Every FCM template the backend dispatches carries a **`data.type`** field that the mobile
routes on. Build one FCM `onMessage` handler that switches on `data.type` and dispatches to a
per-type executor / navigator.

### 7.1 `INSPECTION_CALL`

Fires on every inspection prompt — 30 min after park-in and every 30 min after that (configurable), plus on duplicate-park verification.

**notification block** — `title = "Inspection required"`, `body = "Please confirm vehicle {plate} is still in parking"`.

**data block**

| key | value | mobile uses |
|---|---|---|
| `type` | `"INSPECTION_CALL"` | router key |
| `event_id` | inspection id | → `PATCH /inspection?id=<event_id>&isInParking=true\|false` |
| `parking_log_id` | the parking log | deep-link context |
| `vehicle_plate` | the plate | display |

**Expected mobile behaviour**: foreground → modal with Yes/No; background → notification with two action buttons that fire the PATCH directly without opening the app; after response, dismiss.

### 7.2 `PARK_IN_CONFIRMATION`

Fires right after a successful park-in.

**notification** — `title = "Vehicle parked in"`, `body = "Vehicle {plate} parked in at {time}. Tariff: {tariff}"`.

**data block**

| key | value |
|---|---|
| `type` | `"PARK_IN_CONFIRMATION"` |
| `event_id` | inspection id or N/A |
| `parking_log_id` | the parking log |
| `vehicle_plate` | the plate |

**Mobile**: informational only; refresh any "currently parked" list; deep-link on tap to the parking log detail.

### 7.3 `PARK_OUT_COMPLETED`

Fires after park-out + charge calc.

**notification** — `title = "Parking receipt"`, `body = "Vehicle {plate} parked out at {time}. Total charge: {amount} RWF"`.

**data block**

| key | value |
|---|---|
| `type` | `"PARK_OUT_COMPLETED"` |
| `event_id` | — |
| `parking_log_id` | the parking log |
| `vehicle_plate` | the plate |
| `amount` | total charge, string |

**Mobile**: refresh dashboard; offer "pay now" shortcut that pre-fills the payment form with the parking log id.

### 7.4 `SESSION_LOGGED_OUT`

Fires when a session is killed by another device or forcibly ended.

**notification** — `title = "Signed out"`, `body = "Your session was ended. Sign in again if this wasn't you."`.

**data block**

| key | value |
|---|---|
| `type` | `"SESSION_LOGGED_OUT"` |
| `event_id` | — |
| `session_id` | the killed session id |

**Mobile**: if `session_id` matches the device's current session → wipe local state and navigate to login.

### 7.5 `LOCATION_PROBE` — silent GPS nudge

Fires when the server hasn't seen a location fix for this device in the last
`LOCATION_PROBE_STALE_MINUTES` minutes (default 60). Sent every
`IDENTITY_AUTH_LOCATION_PROBE_CRON` tick (default every 2h) to **stale** devices only.

**notification** — none. This is a **data-only** FCM — no title, no body, no sound, no
tray entry on Android. The mobile wakes up, reads the data payload, and replies with a
fresh `POST /api/v1/location` (§10.1).

**data block**

| key | value |
|---|---|
| `type` | `"LOCATION_PROBE"` |
| `event_id` | — (one per dispatch, useful for log correlation) |
| `session_id` | your current session id |
| `device_serial_number` | your `X-Device-Id` — handy when a device has multiple accounts |

**Delivery properties** — `priority: HIGH`, `ttl: 600s` (10 min). After 10 min the
probe is dropped by FCM — the next probe cycle will try again anyway, no point
delivering stale ones.

**Mobile reaction**:

1. Receive `LOCATION_PROBE` (no visible notification — handle in the data callback).
2. Request a one-shot location fix. Android: `FusedLocationProviderClient.getCurrentLocation(PRIORITY_BALANCED_POWER_ACCURACY, …)`.
   `BALANCED` gives ~50-100m accuracy — sufficient for the "device is alive and
   reporting" question the probe is asking. Use `HIGH_ACCURACY` only when you
   genuinely need sub-10m precision (cost: ~5× more battery per fix).
3. Call `POST /api/v1/location` with the fix. Set `device.appStatus` to whatever
   matches now (foreground / background), `device.sessionStatus = "ACTIVE"` since
   the probe proves the session is valid, and `device.powerMode`/`batteryLevel`/
   `networkStatus` from current state.
4. Done — the server stamps `location_update_timestamp` on your session, which keeps
   you out of the next probe cycle for another `LOCATION_PROBE_STALE_MINUTES`.

**Power-save interaction**: if your last fix carried `device.powerMode: "SAVER"`
the server will skip probing you this cycle. You will NOT receive the FCM while
in SAVER mode. When the device exits SAVER, send one voluntary fix with
`powerMode: "NORMAL"` so the server can resume probing.

**What if the user denied location permission?** — ignore the probe silently. The backend
will keep sending them (every 2h by default); if operator tooling cares, it'll see
"device has firebase token but never sends fixes" and follow up operationally.

**What if we can't get a fix within a reasonable window?** — don't call `/location` with
stale cached data. Just drop the probe; the next cycle will retry. Operator-side
dashboards will surface "quiet device" via `locationUpdateTimestamp` null / old.

**Idempotency** — probes aren't deduplicated. If you receive two in quick succession
(rare, but possible on a dodgy mobile network), respond to one and discard the other —
the server is fine with any response, not expecting one per probe.

### 7.6 `APP_UPDATE_AVAILABLE` — silent update nudge

Fires when ops want to force an out-of-band version check without waiting for the next app
launch. Data-only (no visible banner); the mobile reads the payload, decides what to do, and
opens the "Rebimpinduka" update screen when a download completes.

Shape:

```json
{
  "data": {
    "type":          "APP_UPDATE_AVAILABLE",
    "app_name":      "MISIC_CONDUCTOR",
    "package_name":  "com.misic.conductor",
    "country_code":  "rw",
    "version_code":  "35",
    "force_update":  "true",
    "download_url":  "https://misic-downloads.galaxygroup.biz/conductor/1.35.0.apk"
  }
}
```

`force_update` is a **string** `"true"` / `"false"` (FCM data values are strings — matches §12.3).

Mobile reaction:
- `force_update == "true"` → start background APK download. When it finishes, open the update
  screen so the user installs it before continuing.
- `force_update == "false"` → either show a dismissible banner or just route to the update
  screen on the next launch — product call.
- Always honour the `version_code` on the push; if the installed version already matches or
  exceeds it, treat as a no-op (handles racing with a prior update that already landed).

TTL is **24h** — FCM retains it long enough for a phone that was off / out of coverage to still
receive the nudge when it comes back online.

### 7.7 Mobile router skeleton

```js
function onFcmMessage(remoteMessage) {
  const type = remoteMessage.data?.type;
  switch (type) {
    case "INSPECTION_CALL":        return handleInspection(remoteMessage.data);
    case "PARK_IN_CONFIRMATION":   return handleParkInConfirmation(remoteMessage.data);
    case "PARK_OUT_COMPLETED":     return handleParkOutReceipt(remoteMessage.data);
    case "SESSION_LOGGED_OUT":     return handleSessionTerminated(remoteMessage.data);
    case "LOCATION_PROBE":         return handleLocationProbe(remoteMessage.data);   // silent
    case "APP_UPDATE_AVAILABLE":   return handleAppUpdate(remoteMessage.data);       // silent
    default:
      console.warn("unknown FCM type", type, remoteMessage);
  }
}
```

The backend never sends another `type` to mobile. SMS templates (`FR_CAR_IN_ACTION`,
`RW_CAR_OUT_ACTION`, etc.) go to the vehicle owner's MSISDN, not to the conductor's device.

---

## 8. Business flows (step-by-step)

### 8.1 App start / resume

1. Load tokens from secure storage.
2. `GET /authentication/validateToken` — on 401 → navigate to login.
3. `PATCH /sessions/firebase-token` with the current FCM token (idempotent — backend only writes when it changed).
4. In parallel — `POST /payment/method/filter`, `POST /tariff/vehicleType/filter`, `POST /parkingManager/pattern/filter`, `GET /utilities/filterOperators` — populate local caches.
5. Navigate to home.

### 8.2 Login

1. Collect phone + PIN.
2. Collect `device.id` (stable per install) + `device.firebaseToken`.
3. `POST /authenticate` → persist tokens + userId (from JWT `sub`) + role.id.
4. Schedule silent refresh at `expiresInSec * 0.8`.

### 8.3 Silent refresh

1. `POST /authentication/refresh`.
2. 200 → replace tokens; 401 `INVALID_REFRESH_TOKEN` → force logout.

### 8.4 Park-in happy path

1. User enters plate + (optional) vehicle type.
2. `POST /parking/park-in` — body is just `{vehicleNumberPlate, vehicleType?, countryCode?}`.
3. Response `status=ONGOING` → navigate to the parked screen.
4. Response `status=VERIFICATION_REQUIRED` → explain "another conductor has this plate open; waiting for verification"; disable park-out until it resolves.
5. (optional) `GET /payment/checkBalance?type=vehicle&account={plate}` to show existing dues.

### 8.5 Park-out → payment

1. `PATCH /parking/{parkingLogId}/park-out` — no body, server returns `parkingCharges`.
2. Show the amount; ask for payment method.
3. If CASH:
   - `POST /payment/transaction` with `{methodName: "CASH_FIELD", form: {amount, dest_plate_num, paid_by?, parkingLogId}}` — backend dispatches sync; response carries terminal state immediately.
4. If MOMO:
   - `POST /payment/transaction` with `{methodName: "MOMO_MTN"|"MOMO_AIRTEL", form: {amount, paymentSPAccountId, destAccountId, descr, parkingLogId}}` — response is `PENDING`.
   - Poll `GET /payment/transaction/{id}` every 5–10 s **or** wait for FCM (`PARK_OUT_COMPLETED` arrives only after terminal success).
   - Transitions: `PENDING` → `PENDING_UPSTREAM` → `SUCCESS` / `FAILED`.
   - Terminal `FAILED` → display `message` localised by `errorCode`.

### 8.6 Field-worker ad-hoc payment collection (no parking log)

Same as 8.5 but **omit `parkingLogId`** from the form entirely. The server generates one and
uses it as the upstream correlation id.

### 8.7 Dashboard / history

- **Today tab** — `GET /payment/dashboard` for counters; `POST /payment/transaction/filter` with your UI's filters for the list.
- **History / Archive tab** — must be clearly separate from "Today". `POST /payment/transaction/archive/filter`.
- **Upstream confirmed** screen (ground truth) — `GET /payment/chargeTransactions`.

### 8.8 Vehicle balance lookup

`GET /payment/checkBalance?type=vehicle&account={plate}` — from the park-in form (soft nudge: "owes RWF 1,960") + from a standalone "check balance" tool.

### 8.9 Inspection response

1. FCM push lands with `data.type = "INSPECTION_CALL"`.
2. Foreground: open modal; background: notification actions.
3. Button "Still in parking" → `PATCH /inspection?id={event_id}&isInParking=true`.
4. Button "Out" → `PATCH /inspection?id={event_id}&isInParking=false`.
5. Dismiss on 200.
6. If user ignores for 5 min, server times out → `PARK_OUT_COMPLETED` (synthetic park-out) may land instead.

### 8.10 Session killed from elsewhere

1. FCM `data.type == "SESSION_LOGGED_OUT"` lands.
2. If `data.session_id == localSessionId` → wipe + navigate to login.

### 8.11 Logout

1. `POST /authentication/logout`.
2. Clear local tokens + caches.
3. Navigate to login.

---

## 9. Change log vs the legacy backend

| Area | Legacy | New |
|---|---|---|
| Base path | multiple services | single `/parkingManager/api/v1` |
| Auth | opaque session id | JWT + refresh token |
| Device id | header `X-Device` | header `X-Device-Id`, pinned per session, mandatory everywhere |
| FCM token | registered at login | also rotatable via `PATCH /sessions/firebase-token` |
| Park-in | sessionId in body | **sessionId from token**; only plate/vehicleType/countryCode in body |
| Park-out | POST with body | **PATCH `/{id}/park-out`, no body** |
| Inspection | two POST endpoints | **one PATCH with `?id=&isInParking=`** |
| Payment mode | client decides SYNC/ASYNC | **backend picks** (CASH → sync, MOMO → async) |
| Payment ref | client-generated | server-generated; mobile sends `parkingLogId` when parking-driven |
| Dashboard | aggregated client-side | `/payment/dashboard` returns counters directly |
| Vehicle debt | `/accounts` | `/payment/checkBalance?type=vehicle&account=…` |
| Filter operators | hardcoded in app | `GET /utilities/filterOperators` returns the catalog |
| FCM routing | string-matching on title | **`data.type` discriminator** |
| Plate patterns | hardcoded in app | `/parkingManager/pattern/filter` catalog (seeded RW + OTHER) |
| Error envelope | mixed shapes | always `{success, message, errors[], timestamp}` |

### Since 0.0.2 (deltas worth re-reading for the client)

- **JWT `sub` is now a pseudonym**, not the raw userId. Shape `u_<base64url-22>`.
  Stable per user across sessions, opaque to peers. See §1.1. The real userId
  does not appear in any response body.
- **Parking responses are a flat DTO** (§2.1 / §2.2). No more `parkInSession` /
  `parkOutSession` objects — only `parkInSessionId` / `parkOutSessionId`. No
  billing internals. Plate / tariff / payable info all present. `payableAmount`
  is server-computed; never derive it client-side.
- **Payment transaction GET** hides `rawRequest`, `rawResponse`, `requestContext`
  (§3.2). The parsed `mappedResponse` is still returned.
- **MoMo `REQUESTSTATUS=307`** is now a terminal failure with
  `errorCode: "MOMO_UNKNOWN_SP_REQUEST"` instead of the generic `UPSTREAM_200`.
- **Payment form fields now carry `order` + `isEditable`** (§5). Sort by
  `order` before rendering; treat `isEditable: false` as read-only. The plate
  on both CASH and MoMo forms is now `isEditable: false` (pre-filled + locked).
- **MoMo MSISDN accepts both local (`07…`, 10 digits) and international
  (`2507…`, 12 digits) forms.** Field type is `NUMBER`.
- **MoMo `descr` is now optional** — `required:false`, `min:0`. Can be omitted
  or submitted empty.
- **Form fields can carry `prefix` / `postfix`** for server-side normalisation
  (§5). MoMo `paymentSPAccountId` now has `prefix:"250"` — mobile submits the
  phone as the user typed it (`0785534672`, `785534972`, or `250785534672`)
  and the server rewrites to the canonical `250785534672` before the upstream
  call. Don't pre-format client-side.
- **Location updates (§10)** — new `POST /api/v1/location` to record a GPS
  fix per device + session; new `POST /api/v1/location/filter` (role-gated,
  conductors denied by default). The `DeviceInfo` block gains optional
  `appStatus` and `sessionStatus` — used by the location flow, ignored by
  auth. Server keeps the 5 most recent fixes per device live; older rows
  are archived every 30 min.
- **`LOCATION_PROBE` silent FCM (§7.5)** — server pings any device that
  hasn't posted a fix in the last 60 min (configurable), every 2h
  (configurable). Mobile reacts by sending one fresh `/location` POST.
  Data-only push — no visible notification. Required handling in the
  FCM message router.
- **Location battery pass**: default cadence raised from 30-60s to
  **2.5 min** with distance gating. New `POST /api/v1/location/batch`
  for offline-buffer flush (up to 50 fixes per call). Every response
  carries a `cadence` block the mobile uses to schedule its next post —
  three profiles (`SHIFT_BACKGROUND` default, `DISPATCH_ACTIVE` for
  live-map, `SUSPENDED` to silence a device). `DeviceInfo` gains
  `powerMode` / `batteryLevel` / `networkStatus`; `location.capturedAt`
  separates mobile's capture time from server persist time. Probe skips
  devices in `powerMode:"SAVER"`. See §10 for the full spec.
- **Dashboard supports `from` / `to` date range** (§3.5) and emits window
  bounds in Kigali local offset (`+02:00`) rather than UTC.
- **Plate patterns catalog has 6 countries now** (RW, BI, UG, TZ, SS, OTHER)
  with country-flag emojis in `flagLocal` (§4.3).
- **Tariff config carries `currency`** (default `"RWF"`) so the client can
  format amounts without a separate lookup.
- **Marketplace / mobile version control (§12)** — new
  `GET /application/checkUpdate` replaces the legacy upstream MarketPlace API.
  Same request query params (`appName`, `packageName`, `countryCode`,
  `versionCode`, optional `versionName` + `SERIAL_NUMBER`); response shape
  unchanged — booleans still JSON strings (`"true"` / `"false"`) for
  client-compat. `forceUpdate=true` is a modal; `isBehind=true` with
  `forceUpdate=false` is dismissible. `downloadUrl=null` means "no catalog
  entry for this app/country yet".
- **Authenticate response carries `appUpdate`** (§1.1) when the request's
  `device` block includes `appName`, `packageName`, `countryCode`,
  `versionCode`. Shape mirrors `AppUpdateInfo`
  (`requireUpdate`, `isBehind`, `forceUpdate`, `downloadUrl`,
  `latestVersionCode`, …). Mobile uses `requireUpdate == true` to
  auto-start a background APK download without an extra round trip.
- **`APP_UPDATE_AVAILABLE` FCM template** (§7.6) — data-only push the
  server fires when ops want to nudge devices to re-check out of band
  (pre-launch, between authenticate cycles). Carries `app_name`,
  `package_name`, `country_code`, `version_code`, `force_update` (string
  `"true"`/`"false"`), `download_url`. Mobile reacts by downloading in
  the background and opening the update screen on completion. See §12.8
  for the unified mobile update manager pattern.
- **Filemanager (§13)** — generic file upload / download with sha256
  dedup, Tika MIME sniff, Range-aware download, soft-delete + daily GC,
  per-user concurrency gate (4 max), plug-and-play ClamAV. First real
  consumer is APK hosting for marketplace — upload once, drop the
  returned `downloadUrl` into the release row. Max 100MB per file.
- **Mobile settings (§14)** — new
  `GET /api/v1/utilities/mobileSettings` returns the subset of server
  config the mobile needs to coordinate: access/refresh TTLs,
  inspection auto-close interval, location probe staleness + cadence
  defaults, payment poll cadence, filemanager upload limits + allowed
  MIMEs. Fetch on launch, cache for the session.
- **Vehicle subscription on park-in (§2.1)** — park-in now fans out
  **two** async upstream calls: debt (existing) and
  `misic-subscription-inquiry`. ParkingLogDto gains `subscription`
  (raw upstream body), `subscriptionFetchedAt`, and the computed
  `hasActiveSubscription` boolean. When `hasActiveSubscription` is
  true, `payableAmount` short-circuits to `0` — new payment-cap error
  code `PAYMENT_SUBSCRIPTION_ACTIVE` refuses attempts explicitly so
  the UI can route to "no payment required".
- **Post-settle dues refresh** — on every payment SUCCESS tied to a
  parking log, the server queues a one-shot debt re-fetch 40-60s
  later so `parkingLog.existingBalance` stays fresh while the car is
  still ONGOING. Fire-and-forget; mobile just re-reads the log to
  see the updated balance. Casual payments (no `parkingLogId`) are
  skipped. Env-gated. `mobileSettings.payment.postSettleRecheck{Min,Max}DelayMs`
  surfaces the window so clients can schedule an auto-refresh on
  the receipt screen.
- **ParkingLog zone snapshot** — `parkInLocationId` /
  `parkOutLocationId` on `ParkingLogDto` carry the conductor's
  deployment zone id (same value as `authenticate.deployment.zone.id`)
  at park-in / park-out. Stays pinned on the log even if the
  conductor is later re-deployed — makes cross-zone reports stable.
- **App support (§12.9)** — new
  `GET /application/support/by-app/{appId}` (public) returns the
  rich-text help content. Blocks are typed (`email`, `phone`, `text`,
  `url`, `heading`, `button`, `image`, …) with a `contentVersion` for
  forward-compat — mobile must silently skip unknown types.
  `AppRelease.supportId` optionally pins a release to a specific
  support row.
- **Context-aware support (§12.9)** — new
  `GET /application/support/resolve?appName=&packageName=&countryCode=&versionCode=`
  (public) — one call, same tuple the mobile already has for
  `checkUpdate`. Returns the release-pinned support row when set,
  falls back to the newest enabled for `appName`. Preferred over
  `/by-app` going forward.
- **Back-office release helpers (§12.10)** —
  `GET /application/release/effective` dry-runs the checkUpdate
  resolver (which release would mobile see right now?).
  `POST /application/release/rollback` disables the current
  highest-enabled release so the next-highest becomes effective.
  Both token-gated. Publish still does not auto-disable previous —
  by design: resolver picks highest enabled `versionCode`.
- **Support block `order` + release attach/detach helper** — each
  block inside `AppSupport.content.content[]` carries an optional
  `order` int. Mobile **sorts by `order` ascending** before
  rendering (stable sort; blocks without `order` go to the end as
  a safety net). Ops should always set it — convention is to step
  by 10 so inserts don't force a renumber. New
  `PATCH /application/release/{id}/support?supportId=…` lets ops
  pin / unpin a support row on an existing release without re-
  publishing. FK is nullable, so a release can have no support
  attached at all.
- **Default support content seeded on first boot** (§12.9.7).
  Fresh environments get a pre-populated `MISIC_CONDUCTOR` row
  (12-block Kinyarwanda + English help card) so `/support/*`
  never returns `data: null` on the mobile's first call. Ops
  override via PATCH or by publishing a newer row; seeder is
  idempotent and never overwrites.

---

## 10. Location updates

GPS fix capture for on-shift conductors — tuned for battery. The server stores the five
most recent fixes per device live, sweeps older rows every 30 min, and echoes a
**cadence directive** on every response so the mobile knows when to post next.

### 10.1 `POST /api/v1/location` 🔒 — single fix

Record one fix for the current session + device.

**Headers**
```
Authorization: Bearer <access-token>
X-Device-Id:   <same device.id you used at authenticate>
Content-Type:  application/json
```

**Request**

```json
{
  "device": {
    "id":            "82e1fb0b367a2671",
    "appVersion":    "Horizon 0.29",
    "deviceOs":      "Android 16",
    "appStatus":     "ACTIVE",
    "sessionStatus": "ACTIVE",
    "powerMode":     "NORMAL",
    "batteryLevel":  68,
    "networkStatus": "CELLULAR_4G"
  },
  "location": {
    "longitude":  30.1086,
    "latitude":  -1.9538,
    "speed":     42,
    "capturedAt": "2026-12-09T10:45:12.034Z",
    "other":     { "accuracy": 8, "bearing": 275, "provider": "fused" }
  }
}
```

| field | required | notes |
|---|:---:|---|
| `device.id` | ✓ | stable per install (same as auth) |
| `device.appVersion` | — | free-text version label |
| `device.deviceOs` | — | OS + version string |
| `device.appStatus` | — | `ACTIVE` / `PAUSED` / `DESTROYED` / `CRASHED`. Android lifecycle hint — distinguishes backgrounded from dead. |
| `device.sessionStatus` | — | `ACTIVE` / `EXPIRED` — client's own view of session liveness |
| `device.powerMode` | — | `NORMAL` / `SAVER`. When `SAVER`, the server **skips the next LOCATION_PROBE** for this session. |
| `device.batteryLevel` | — | integer 0..100. Not enforced; stored as-is. Useful "device about to die" signal for ops. |
| `device.networkStatus` | — | free-form, suggested: `WIFI`, `CELLULAR_4G`, `CELLULAR_3G`, `CELLULAR_2G`, `ETHERNET`, `OFFLINE`, `UNKNOWN`. |
| `location.longitude` | ✓ | decimal degrees |
| `location.latitude` | ✓ | decimal degrees |
| `location.speed` | — | integer (unit of mobile's choice; stored as-is) |
| `location.capturedAt` | — | ISO-8601 — the mobile's own fix timestamp. Distinct from the server's `createdDate` (persist time). Matters when batch-uploading buffered fixes. |
| `location.other` | — | free-form map: `accuracy`, `bearing`, `altitude`, `provider`, `satellitesInView`, `timeToFirstFixMs`, anything else useful. No schema enforced. |

The server derives `deviceSerialNumber` from `X-Device-Id` and `sessionId` from the
bearer — **don't put them in the body**.

**Response — 200**

```json
{
  "success": true,
  "data": {
    "created": 1,
    "latest": {
      "id":                  "<uuid>",
      "deviceSerialNumber":  "82e1fb0b367a2671",
      "sessionId":           "<session uuid>",
      "device":              { ... echoes the device block you submitted ... },
      "location":            { ... echoes the location block ... },
      "capturedAt":          "2026-12-09T10:45:12.034Z",
      "createdDate":         "2026-12-09 10:45:13",
      "updatedDate":         "2026-12-09 10:45:13"
    },
    "cadence": {
      "profile":            "SHIFT_BACKGROUND",
      "nextFixAt":          "2026-12-09T10:47:43+02:00",
      "minMoveMeters":      20,
      "maxSilenceMinutes":  5
    }
  }
}
```

**`cadence` — the mobile MUST read this on every response and reconfigure accordingly.**
See §10.4 for profile semantics and §10.5 for mobile suppression rules.

### 10.2 `POST /api/v1/location/batch` 🔒 — bulk fixes (offline-buffer flush)

Up to **50** fixes in one call (configurable via `LOCATION_BATCH_MAX_FIXES`). The
mobile buffers fixes locally during offline / battery-saver windows and flushes in
one radio wake — one TCP+TLS handshake for 50 fixes instead of 50.

**Request**

```json
{
  "device": {
    "id":            "82e1fb0b367a2671",
    "appVersion":    "Horizon 0.29",
    "deviceOs":      "Android 16",
    "appStatus":     "ACTIVE",
    "sessionStatus": "ACTIVE",
    "powerMode":     "NORMAL",
    "batteryLevel":  42,
    "networkStatus": "CELLULAR_4G"
  },
  "fixes": [
    { "longitude": 30.1086, "latitude": -1.9538, "speed": 42,
      "capturedAt": "2026-12-09T10:45:12.034Z",
      "other": { "accuracy": 8, "provider": "fused" } },
    { "longitude": 30.1088, "latitude": -1.9540, "speed": 40,
      "capturedAt": "2026-12-09T10:46:12.102Z",
      "other": { "accuracy": 7, "provider": "fused" } }
  ]
}
```

Rules:
- `fixes` **1..50** inclusive. Over: 400 `LOCATION_BATCH_TOO_LARGE`.
- `device` is the snapshot at **flush time** (not per fix). The mobile's power
  mode / battery level should be from when the flush happens.
- Each fix MAY carry its own `capturedAt`. When absent, the server treats the
  persist time as the capture time.
- `location.other` is still free-form per fix.

**Response — 200** — same envelope as §10.1, with `created` = count of fixes
persisted and `latest` = the newest row from the batch.

```json
{
  "success": true,
  "data": {
    "created": 2,
    "latest":  { ... newest persisted row ... },
    "cadence": { ... same shape as §10.1 ... }
  }
}
```

### 10.3 `POST /api/v1/location/filter` 🔒 — **role-gated**

Standard [FilterRequest](#6-filter-shape-every-filter-endpoint) body. **403 `LOCATION_FILTER_FORBIDDEN`** for any caller whose `role.id` is in the server's deny-list (default `[4]` — conductors cannot query locations). Operations / supervisors / admins pass through.

```json
{
  "filters": [
    { "field": "deviceSerialNumber", "operator": "EQ", "value": "82e1fb0b367a2671" }
  ],
  "sort":  [{ "field": "createdDate", "direction": "DESC" }],
  "page":  0,
  "size":  20
}
```

Useful filter fields: `deviceSerialNumber`, `sessionId`, `createdDate`, `capturedAt`, `createdBy`.

### 10.4 Cadence profiles

The server picks one of three profiles per session and echoes the full cadence
block on every response. Mobile converges within one cadence window — no out-of-band
push needed for tuning.

| Profile | When set | Cadence | Distance gating | Mobile should post |
|---|---|---|---|---|
| **SHIFT_BACKGROUND** (default) | 90% case; most shifts | 2.5 min (`LOCATION_CADENCE_SHIFT_BACKGROUND_SECONDS=150`) | `minMoveMeters=20`, `maxSilenceMinutes=5` | At least once per 5 min; suppress if moved <20m since last post |
| **DISPATCH_ACTIVE** | Ops opened live-map view for this conductor | 60s | No gating (`minMoveMeters=0`), `maxSilenceMinutes=2` | Every 60s regardless of movement |
| **SUSPENDED** | Ops silenced this device (e.g. end-of-shift, test device) | `nextFixAt: null` | — | **Stop posting**. Server's probe cycle can still wake you via FCM `LOCATION_PROBE` if it needs you back. |

Mobile MUST:
1. Read `cadence.profile` + `cadence.nextFixAt` on every response.
2. Schedule next post at `nextFixAt`. If the clock drift is meaningful, prefer
   the local "time since response + (cadence seconds)" — the server computed
   `nextFixAt` from its own now.
3. Treat `profile: "SUSPENDED"` as "stop my periodic timer". Keep listening for
   `LOCATION_PROBE` FCM. The next profile change arrives on the next response —
   which won't happen until you post again — so SUSPENDED is sticky until the
   server pokes you via FCM.

Operator-side control (for Phase 1): direct SQL —
```sql
UPDATE user_sessions SET location_profile = 'DISPATCH_ACTIVE'
WHERE id = '<sessionId>';
```
A proper admin endpoint ships later.

### 10.5 Mobile cadence guidance (the actual recommendation)

Honour the server's `cadence` block as the source of truth. The following is what
the client SHOULD do on top of that:

- **Default cadence is ~2.5 min** (see profile table). Don't hammer every 30s —
  that's the single biggest battery sink.
- **Distance gating**: the mobile MAY suppress a scheduled fix if the device has
  moved less than `cadence.minMoveMeters` from the last posted fix, **up to a
  hard ceiling of `cadence.maxSilenceMinutes`**. At or past the ceiling, post
  regardless — otherwise the probe fires.
- **Accuracy profile**: use `PRIORITY_BALANCED_POWER_ACCURACY` for the periodic
  loop. `PRIORITY_HIGH_ACCURACY` (satellite GPS) is 5× costlier and overkill
  for the intended precision (~100-200m is sufficient for lane / shift tracking).
- **On app resume** send one fix with `appStatus:"ACTIVE"` + fresh GPS. Resets
  the mobile's local "last posted" state and gives dispatchers live data.
- **On going background** send one fix with `appStatus:"PAUSED"` so the probe
  cycle sees you're intentionally quiet.
- **On logout / session kill** send one best-effort fix with
  `sessionStatus:"EXPIRED"`. Nice-to-have, not required.
- **On uncaught crash → next launch** send one fix with `appStatus:"CRASHED"`
  using the last cached coords + the `capturedAt` of the crash. Keeps the gap
  from looking like a stale device.
- **Buffer offline**: FIFO queue capped at ~50 fixes; flush via `/batch` on
  reconnect.

### 10.6 Server-initiated probe

If the mobile goes completely quiet (crashed app, dropped connectivity, user
force-stopped), the server pings via FCM on a cron. See **§7.5 `LOCATION_PROBE`**.

Behaviour at a glance:
- Fires every **2h** (`IDENTITY_AUTH_LOCATION_PROBE_CRON`, configurable) over all active sessions in pages.
- For each session, if the last recorded fix is older than **60 min** (`LOCATION_PROBE_STALE_MINUTES`) or missing → sends FCM.
- Devices whose last fix carried `device.powerMode: "SAVER"` are **skipped** —
  OS battery saver is honoured.
- Devices with no `firebaseToken` on record are skipped (can't reach them).
- Mobile reacts by posting **one** fresh fix to §10.1 (or §10.2 if it was
  offline-buffering).

### 10.7 Archive behaviour

- The server keeps the **5 most recent fixes per device** in the live `user_locations` table. Everything else moves to `user_locations_arch` (not exposed on the API today).
- The sweep runs every 30 min by default. A batch of 10 fixes will land all 10 live first; the next sweep then keeps the latest 5 and archives the other 5.
- No current endpoint reads the archive — operator review for a whole shift is a Phase-2 add.

---

## 11. Dev / staging info

- Base URL (test server, through Kong): `https://api-misic.galaxygroup.biz/parkingManager`
- Base URL (dev, direct): `http://localhost:9099/parkingManager`
- Health: `GET /management/health`
- OpenAPI JSON: `GET /v3/api-docs` — importable into Postman / Insomnia
- Swagger UI: `GET /swagger-ui.html`
- Test credentials for staging: ask ops (phone `0785534672`, pin `0000` — role 4)

---

## 12. Marketplace — mobile version control

A thin "is there a newer build available?" surface, replacing the legacy
upstream MarketPlace API. One endpoint for the mobile; everything else
(release publishing, enable / disable) is an admin-only surface the mobile
never calls.

### 12.1 Why the response booleans are strings

The legacy MarketPlace API returned `"true"` / `"false"` as **JSON strings**,
and today's clients parse them that way. We kept that shape intentionally so
rolling this new backend in doesn't break clients already in the wild. On a
future mobile release we may flip to real JSON booleans; for now treat them
as strings.

### 12.2 `GET /application/checkUpdate`

Public — no auth header required. Call on launch and whenever the app comes
back to the foreground (see **§12.5 Cadence**).

**URL**

```
GET https://api-misic.galaxygroup.biz/parkingManager/application/checkUpdate
```

**Query parameters**

| name | required | type | notes |
|---|---|---|---|
| `appName` | yes | string | `MISIC_CONDUCTOR`, `MISIC_SUPERVISOR`, … — stable per build type. |
| `packageName` | yes | string | Android package id, e.g. `com.misic.conductor`. |
| `countryCode` | yes | string(2-8) | `rw`, `ke`, … lowercase. |
| `versionCode` | yes | int | The integer `versionCode` baked into the APK. |
| `versionName` | no | string | Human-readable, e.g. `"1.35.0"`. Logged for analytics; not used for the compare. |
| `SERIAL_NUMBER` | no | string | Device hardware serial (same you already send on `/location`). Logged for rollout analytics; the resolver doesn't use it today. |

**Example**

```
GET /application/checkUpdate
    ?appName=MISIC_CONDUCTOR
    &packageName=com.misic.conductor
    &countryCode=rw
    &versionCode=29
    &versionName=1.29.0
    &SERIAL_NUMBER=82e1fb0b367a2671
```

### 12.3 Response shape

```json
{
  "isBehind":    "true",
  "forceUpdate": "false",
  "downloadUrl": "https://misic-downloads.galaxygroup.biz/conductor/1.35.0.apk",
  "versionCode": 35,
  "packageName": "com.misic.conductor",
  "appName":     "MISIC_CONDUCTOR",
  "countryCode": "rw"
}
```

| field | type | semantics |
|---|---|---|
| `isBehind` | `"true"` / `"false"` | `true` when a newer build exists for the (appName, packageName, countryCode) tuple. `false` when the client is at or above the latest. Parse as string. |
| `forceUpdate` | `"true"` / `"false"` | `true` when the mobile MUST upgrade before continuing. See **§12.4** for the three ways this becomes true. |
| `downloadUrl` | string / null | Direct APK URL for the latest release. `null` when there's nothing published for this (appName, packageName, countryCode) at all. |
| `versionCode` | int | Latest available versionCode. When nothing is published, echoes the client's `versionCode` so UI logic can short-circuit. |
| `packageName` / `appName` / `countryCode` | string | Echoed from the request so the client can verify it hit the right catalog. |

**No separate error envelope** — this endpoint never wraps its body in the
standard `{success, message, data, …}` shape. Bad input (missing `appName`
etc.) returns the standard error envelope with code `MARKETPLACE_PARAM_REQUIRED`.

### 12.4 How the server decides `forceUpdate`

Always `false` when `isBehind` is `false`. When `isBehind` is `true`, it's
set when any of the following holds:

1. **The latest release row itself is flagged `forceUpdate=true`.** Ops set
   this on releases that contain a security fix or a breaking server-side
   change.
2. **`minSupportedVersionCode` floor.** A latest release can carry a hard
   floor — any client strictly below it is force-upgraded regardless of
   per-row flags. Lets ops set a single number to end-of-life the long tail.
3. **An intermediate release has `forceUpdate=true`.** Any enabled release
   in the range `(clientVersionCode, latest.versionCode]` with
   `forceUpdate=true` forces everyone below that point.

Clients should treat `forceUpdate=true` as a **modal** that doesn't let the
user continue until they've downloaded + installed the APK pointed to by
`downloadUrl`. `forceUpdate=false` with `isBehind=true` is a dismissible /
"later" prompt.

### 12.5 Cadence

- **On launch** — always.
- **On foreground return** — if the app was in background for longer than
  ~15 min. Skip if you just checked.
- **No periodic polling needed.** Backend doesn't push anything here; it's a
  pull-only surface.

Rate limiting: no hard cap at the moment, but keep it reasonable. The
server-side `app_check_logs` table records every hit (fire-and-forget) and
noisy clients will stand out there.

### 12.6 Example scenarios

**(a) Up to date.** Client is at the latest.

```
Request:  versionCode=35
Response: {"isBehind":"false", "forceUpdate":"false",
           "downloadUrl":"https://...1.35.0.apk", "versionCode":35, ...}
```

Client does nothing.

**(b) Behind, optional upgrade.** Newer build exists, not forced.

```
Request:  versionCode=29
Response: {"isBehind":"true", "forceUpdate":"false",
           "downloadUrl":"https://...1.35.0.apk", "versionCode":35, ...}
```

Client shows a dismissible "Update available" banner / toast.

**(c) Behind, forced upgrade.** Hard floor crossed or a critical mid release.

```
Request:  versionCode=28
Response: {"isBehind":"true", "forceUpdate":"true",
           "downloadUrl":"https://...1.35.0.apk", "versionCode":35, ...}
```

Client shows a modal that blocks the UI until the user downloads + installs.
Nothing else in the app should be callable.

**(d) No releases on file.** Catalog empty for this `(appName, package, country)`.

```
Request:  versionCode=29
Response: {"isBehind":"false", "forceUpdate":"false",
           "downloadUrl":null, "versionCode":29, ...}
```

Client does nothing. (Treat `downloadUrl == null` as "no catalog" even if
`isBehind` is `false`.)

### 12.7 Error cases

| HTTP | code | cause |
|---|---|---|
| 400 | `MARKETPLACE_PARAM_REQUIRED` | missing `appName`, `packageName`, or `countryCode` on the request. |
| 5xx | — | server unreachable / internal error. Treat as "no update" and move on — never block the app on a marketplace failure. |

### 12.8 Mobile UX flows (reference)

Three triggers end up at the same download-and-install logic. The server-side shapes
(`appUpdate` block, `/checkUpdate`, `APP_UPDATE_AVAILABLE` push) are designed so the mobile
can implement a single update manager that all three feed into.

**(a) "Rebimpinduka" menu — manual check**

A dedicated page that shows the current installed version + a button:
- Button pressed → `GET /application/checkUpdate` (§12.2).
- `isBehind == "true"` → download the APK from `downloadUrl`. Show progress.
- When download completes → swap the button to "Fungura" (Open), which opens the OS install
  prompt for the downloaded APK path.
- Already-downloaded APK detection → cache the last `(appName, versionCode, localPath)`
  tuple in the mobile DB; if the server returns the same `versionCode` and the file still
  exists, go straight to "Fungura".

**(b) Auto-check on authentication**

On `/authenticate` success (§1.1) inspect `data.appUpdate`:
- `requireUpdate == true` → kick off the background APK download immediately; once it
  finishes, open the "Rebimpinduka" page pointed at the downloaded file (equivalent to the
  "Fungura" state of flow (a)).
- `requireUpdate == false` with `isBehind == true` → show a dismissible update banner.
- Field null / missing → skip.

**(c) Launch heartbeat**

On app launch, after the splash screen finishes, call `GET /application/checkUpdate` once
(wait ~1-2s so you don't block the UI). Same reaction as flow (a) — download in the
background, surface the "Fungura" button when ready.

**(d) FCM push (§7.6)**

Receive `APP_UPDATE_AVAILABLE` → same path as flow (c): download in background, open the
update page when ready. `force_update == "true"` bumps to a modal that blocks the UI.

All four routes converge on **"download → open update page when APK is on disk"**. Don't
duplicate the logic per trigger; wire them all into one manager.

### 12.9 App support — versioned rich-text help content

Operators publish a JSON help/support blob per app. The mobile renders it as a
list of typed blocks. The server stores a *schema version* alongside the content so
future block types can land without breaking older clients: **unknown types must be
ignored on the mobile side** (don't crash, don't show "unknown block" — just skip).

#### 12.9.1 Endpoints (public — no auth)

**Recommended — context-aware**

```
GET /application/support/resolve
    ?appName=<MISIC_CONDUCTOR>
    &packageName=<com.misic.conductor>
    &countryCode=<rw>
    &versionCode=<35>
```

| param | required | notes |
|---|---|---|
| `appName` | yes | Same value you send to `/application/checkUpdate`. |
| `packageName` | no | Needed only so the server can resolve the exact release pin. Omit → falls back to the by-app lookup. |
| `countryCode` | no | Same — required for the release pin. |
| `versionCode` | no | Reserved — today unused in resolution (we resolve to the current latest enabled release for the tuple). Included so the API shape matches `/checkUpdate`. |

Resolution order server-side:
1. Find the current latest enabled release for `(appName, packageName, countryCode)`.
2. If it carries a `supportId` → return that row.
3. Otherwise → return the newest enabled `AppSupport` row where `appId == appName`.
4. Nothing matches → `data: null`.

**Simpler — by-app**

```
GET /application/support/by-app/<MISIC_CONDUCTOR>
```

Skips the release step entirely. Returns the newest enabled support row for the given
`appId`. Use when you don't care about release-specific pins (today most apps won't).

**Example — curl**

```bash
# Recommended path
curl --location 'https://api-misic.galaxygroup.biz/parkingManager/application/support/resolve?appName=MISIC_CONDUCTOR&packageName=com.misic.conductor&countryCode=rw&versionCode=35'

# Fallback path
curl --location 'https://api-misic.galaxygroup.biz/parkingManager/application/support/by-app/MISIC_CONDUCTOR'
```

#### 12.9.2 Response shape

Both endpoints return the same envelope. `data: null` when nothing matches.

```json
{
  "success": true,
  "message": "ok",
  "timestamp": "2026-12-19T15:30:00Z",
  "data": {
    "id": "abc123-…",
    "name": "misic-conductor-2026-H2",
    "appId": "MISIC_CONDUCTOR",
    "contentVersion": 1,
    "content": {
      "type": "rich_text",
      "version": 1,
      "content": [
        { "type": "heading",    "order": 10, "value": "MISIC Support",       "level": 1 },
        { "type": "text",       "order": 20, "value": "Email us" },
        { "type": "email",      "order": 30, "value": "iaubain@yahoo.fr",     "display": "iaubain@yahoo.fr" },
        { "type": "email",      "order": 40, "value": "support@misic.org.rw", "display": "support@misic.org.rw" },
        { "type": "line_break", "order": 50 },
        { "type": "bold",       "order": 60, "value": "Or call" },
        { "type": "phone",      "order": 70, "value": "+250788490104",        "display": "+250 788 490 104" },
        { "type": "line_break", "order": 80 },
        { "type": "text",       "order": 90,  "value": "More info on our site:" },
        { "type": "url",        "order": 100, "value": "https://misic.org.rw",  "display": "misic.org.rw" },
        { "type": "image",      "order": 110, "value": "https://cdn.misic.org.rw/help-map.png", "alt": "Office map" },
        { "type": "button",     "order": 120, "value": "https://wa.me/250788490104", "label": "Chat on WhatsApp" }
      ]
    },
    "enabled": true,
    "createdDate": "2026-12-15 10:00:00",
    "updatedDate": "2026-12-19 15:00:00"
  }
}
```

**Row-level fields**

| field | type | notes |
|---|---|---|
| `id` | string | Stable id. Cache key on the mobile side. |
| `name` | string | Ops-friendly label. Mobile should not surface it to users. |
| `appId` | string | Echoes `appName`. |
| `contentVersion` | int | Matches `content.version`. See rules below. |
| `content` | object | The payload. See §12.9.3. |
| `enabled` / `createdDate` / `updatedDate` | — | Audit. Mobile can use `updatedDate` to detect "has ops updated this since I cached it?". |

#### 12.9.3 `content` envelope

| field | type | rule |
|---|---|---|
| `type` | string | Today always `"rich_text"`. **Unknown envelope types must be ignored** — render a plain "see our website" fallback and move on. |
| `version` | int | Envelope schema version. Mobile picks its renderer on this; v1 is defined below. **Unknown versions must be ignored** — same fallback rule. |
| `content` | array | List of blocks. **Mobile sorts by `order` ascending** (see §12.9.4 + §12.9.5) before rendering. |

#### 12.9.4 v1 block types

Common fields on **every** block:

| field | type | required | notes |
|---|---|---|---|
| `type` | string | yes | Block kind — drives the renderer (`text`, `email`, …). |
| `order` | int | **recommended** | Ascending display order. Ops sets it so the mobile is never guessing. Blocks without `order` get a fallback (see §12.9.5 rule 1). Common practice: step by 10 (`10, 20, 30, …`) so inserts don't force a renumber. |
| `value` | string | depends on type | The data (email address, phone number, URL, text body). |
| `display` | string | no | Presentation-only string. Prefer `display ?: value` when rendering; always use `value` to build intents. |

Per-type extras:

| block `type` | fields | Android rendering | User interaction |
|---|---|---|---|
| `text` | `value` | `TextView` | none |
| `heading` | `value`, `level?` (1–4, default 2) | `TextView` larger / bold proportional to `level` | none |
| `bold` | `value` | `TextView` with bold span | none |
| `email` | `value`, `display?` | `TextView` with `ClickableSpan` on `display ?: value` | open email client with `mailto:value` |
| `phone` | `value`, `display?` | `TextView` with `ClickableSpan` on `display ?: value` | open dialer with `tel:value` |
| `url` | `value`, `display?` | `TextView` with `ClickableSpan` on `display ?: value` | open browser to `value` |
| `line_break` | — | 8–16dp vertical gap | none |
| `image` | `value` (image URL), `alt?` | `ImageView`; `contentDescription = alt`; `Picasso / Glide / Coil` fetches `value` | optional tap-to-zoom |
| `button` | `value` (URL / `tel:` / `mailto:`), `label` | material button with `label` text | open `value` via implicit intent |

**Field semantics**

- `value` — the data. Mobile **never parses or mutates it**; builds intents directly.
- `display` — the string to **render** when it differs from `value`. E.g. phone `value: "+250788490104"` but `display: "+250 788 490 104"`. Always use `display ?: value` for presentation; use `value` for the intent.
- `label` on buttons is user-visible; mandatory. If missing, skip the block.
- `alt` on images drives accessibility (`contentDescription`); optional.
- `order` on blocks — see rule 1 below.

#### 12.9.5 Rendering rules (hard contract)

1. **Sort `content.content[]` by `order` ascending, then render top-to-bottom.** Blocks with the same `order` keep their array order (stable sort). Blocks **missing** `order` are treated as "order = max(seen) + 1" — effectively pushed to the end — but ops should always set it; this is a safety net, not a design.
2. **Unknown block `type` → silently skip.** No crash, no error badge, no "unsupported" placeholder.
3. **Unknown envelope `type` or `version` → fall back to a plain "contact support on our website" screen.** Do not attempt to render.
4. **Missing required field on a known type → skip that block.** E.g. `email` with no `value`, `button` with no `label`.
5. **For clickable blocks (`email` / `phone` / `url` / `button`) build the intent from `value`, not `display`.** Example:
   - `email` → `Intent(ACTION_SENDTO, "mailto:<value>")`
   - `phone` → `Intent(ACTION_DIAL, "tel:<value>")`
   - `url` / `button` → `Intent(ACTION_VIEW, Uri.parse(value))`
6. **Images load async.** Use the app's standard image-loader (Coil / Glide / Picasso). On load failure, hide the block — don't show a broken placeholder.
7. **`contentVersion` on the row is authoritative over `content.version` if they disagree.** Report the mismatch in telemetry; render as if it's the row's version.

#### 12.9.6 Error cases

| HTTP | code | cause | mobile reaction |
|---:|---|---|---|
| 200 | — | success, body may have `data: null` | render cached copy if any, else show the "contact website" fallback |
| 400 | `MARKETPLACE_PARAM_REQUIRED` | `appName` missing on `/resolve` | fix the call site (bug) |
| 5xx | — | server unreachable | render cached copy; never block the UI |

**Never block app features on a support fetch failure.** The screen is informational.

#### 12.9.7 Mobile fetch + cache strategy

1. **On cold launch**, after `/mobileSettings`, call `/application/support/resolve` with the same tuple used for `/checkUpdate`.
2. **Cache** the whole `data` object keyed by `id` in SharedPreferences / Room. On subsequent launches:
   - Show the cached copy immediately (don't flash the fallback).
   - Re-fetch in the background. If the server returns a row with a different `id` **or** a newer `updatedDate`, replace the cache and re-render.
3. **No push.** Ops updates are picked up on the next launch.
4. **TTL**: no hard limit from backend. Clients can set their own (say 24h) — refresh on next launch after that regardless of other signals.

> **Fresh-deploy default.** The backend ships a seeded `MISIC_CONDUCTOR` support row on
> first boot (ops label `misic-conductor-default`) so a fresh environment never returns
> `data: null` on the mobile's first call. Ops override by PATCHing or publishing a newer
> row; the seeder never overwrites.

#### 12.9.8 Android renderer sketch

```kotlin
fun render(container: LinearLayout, support: SupportDto) {
    val envelope = support.content ?: return showFallback(container)
    if (envelope.type != "rich_text" || envelope.version != 1) return showFallback(container)

    envelope.content
        .sortedBy { it.order ?: Int.MAX_VALUE }
        .forEach { block ->
        when (block.type) {
            "heading" -> container.addView(headingView(block.value, block.level ?: 2))
            "text"    -> container.addView(textView(block.value))
            "bold"    -> container.addView(boldView(block.value))
            "email"   -> container.addView(linkView(block.display ?: block.value) {
                startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:${block.value}")))
            })
            "phone"   -> container.addView(linkView(block.display ?: block.value) {
                startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${block.value}")))
            })
            "url"     -> container.addView(linkView(block.display ?: block.value) {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(block.value)))
            })
            "image"   -> container.addView(imageView(block.value, block.alt))
            "button"  -> block.label?.let { container.addView(buttonView(it) {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(block.value)))
            }) }
            "line_break" -> container.addView(gapView())
            else      -> { /* unknown — silently skip */ }
        }
    }
}
```

### 12.10 Admin surface (not called from mobile)

Operators publish and toggle releases via:

- `POST /application/release` — publish a new release (token-gated). Optional `supportId` pins
  the release to a specific `AppSupport` row (overrides the `by-app` lookup for that version).
- `PATCH /application/release/{id}/enable` | `/disable` — toggle without deleting. `/disable`
  is the "unpublish" operation.
- `GET /application/release/{id}` — inspect.
- `GET /application/release/effective?appName&packageName&countryCode` — **dry-run of the
  checkUpdate resolver.** Returns the row mobile would currently see as "latest" for the
  tuple. Useful to confirm a rollback / unpublish actually landed without pushing a request
  from a device.
- `POST /application/release/rollback?appName&packageName&countryCode` — disables the current
  highest-enabled release so the next-highest-enabled becomes effective. Returns the new
  effective release (or null if nothing is enabled anymore). Walks back one step at a time.
- `PATCH /application/release/{id}/support?supportId=<id>` — **attach / detach a support row**
  on an existing release without re-publishing. Omit `supportId` (or pass empty) to clear.
  The FK is nullable: a release never needs a support row, and the link can be added or
  removed any time.
- `POST /application/release/filter` — list / page.

**Notes on publish semantics:**
- Publishing a new release does **not** auto-disable the previous one. It doesn't need to —
  the resolver picks the highest `versionCode` among enabled rows. Multiple enabled releases
  coexist with no harm; only the top wins.
- "Unpublish" = `/disable`. There's no separate soft-delete for releases.

For support content:

- `POST /application/support` — add a new row (token-gated).
- `DELETE /application/support/{id}` — soft-delete.
- `GET /application/support/{id}` — inspect.
- `GET /application/support?appId=…` — list rows for an app (newest first).
- `POST /application/support/filter` — standard filter envelope.

Mobile clients do **not** call these endpoints.

---

## 13. Filemanager — generic file store

Generic upload / download surface. First consumer is **APK hosting for marketplace**: ops
uploads the APK once, picks up the returned id, and the marketplace release row's
`downloadUrl` points at the content endpoint.

### 13.1 Semantics

- **id** — opaque UUID returned on upload. Stable; use it to GET metadata, PATCH metadata,
  or in the `downloadUrl` the backend hands you back.
- **visibility** — `PUBLIC` or `PRIVATE`. Default is `PRIVATE`.
- **access matrix** — configured server-side as a role → (public? own? any-private?) table.
  Today: unauthenticated callers may only read `PUBLIC`; role 4 (conductor) reads `PUBLIC`
  + files they uploaded; role 1 (admin, placeholder) reads everything.
- **sha256 dedup** — identical bytes reuse the same on-disk file; each upload still gets its
  own metadata row (own owner / visibility / labels). The response carries `sha256` so you
  can detect "I just re-uploaded the same thing".
- **async post-upload analysis** — the POST response returns as soon as the bytes are on
  disk + dedup + the metadata row is persisted. A background worker then runs Tika MIME
  sniff + allow-mime check + optional virus scan and flips `scanStatus`:
  - `PENDING` → `CLEAN` when all checks pass (readable).
  - `PENDING` → `REJECTED` when declared or detected MIME isn't in the server's allow-list.
    Bytes are dropped if no dedup reference remains.
  - `PENDING` → `INFECTED` on a positive virus-scan hit.
  - `PENDING` → `FAILED` on a scanner / parse error (treated as still-pending for downloads).

  Downloads return `423 Locked` while `PENDING`, `403` on `REJECTED` / `INFECTED`.
- **virus scan** — plug-and-play ClamAV (part of the pipeline above). Off by default; when on
  it slots in between allow-mime and the final verdict.

### 13.2 `POST /api/v1/files` — upload

Multipart. Requires a valid session.

```
POST /api/v1/files?visibility=PRIVATE
Authorization: Bearer <access>
X-Device-Id: <device>
Content-Type: multipart/form-data; boundary=...

file=<the-file-bytes>
```

Query params:

| name | required | notes |
|---|---|---|
| `visibility` | no | `PUBLIC` / `PRIVATE`. Default `PRIVATE`. |

Labels aren't set here — a JSON blob doesn't belong in a query string. After the upload lands,
call the PATCH endpoint (§13.4) with `{ "labels": { … } }`.

Multipart parts:

| name | required | notes |
|---|---|---|
| `file` | yes | the actual bytes. Max 100MB. |

**Response — 200**

```json
{
  "success": true,
  "message": "uploaded",
  "data": {
    "id":            "7d7a…",
    "originalName":  "misic_conductor-1.35.0.apk",
    "mimeDeclared":  "application/octet-stream",
    "mimeDetected":  "application/vnd.android.package-archive",
    "extension":     "apk",
    "sizeBytes":     42315212,
    "sha256":        "f1…9c",
    "ownerUserId":   "551",
    "visibility":    "PUBLIC",
    "labels":        { "appName":"MISIC_CONDUCTOR", "versionCode":35 },
    "scanStatus":    "PENDING",
    "downloadUrl":   "/api/v1/files/7d7a…/content",
    "createdDate":   "2026-12-14 10:12:11",
    "updatedDate":   "2026-12-14 10:12:11"
  }
}
```

**Errors**

| HTTP | code | cause |
|---:|---|---|
| 400 | `FILE_EMPTY` | missing or zero-byte part |
| 400 | `FILE_MIME_DECLARED_NOT_ALLOWED` / `FILE_MIME_DETECTED_NOT_ALLOWED` | declared or sniffed MIME not in the server's allow-list |
| 413 | `FILE_TOO_LARGE` | exceeds 100MB cap |
| 429 | `UPLOAD_CONCURRENCY_EXCEEDED` | this user already has the max 4 in-flight uploads; retry after a slot frees up |
| 500 | `FILE_SPOOL_FAILED` / `FILE_PERSIST_FAILED` | disk IO error on the server |

### 13.3 `GET /api/v1/files/{id}` — metadata

Returns the same shape as the upload response (no bytes). Public files can be read
unauthenticated; private files go through the access matrix.

### 13.4 `PATCH /api/v1/files/{id}` — edit metadata

Owner or admin. Body — all fields optional, null means "leave as is":

```json
{
  "originalName": "misic_conductor-1.35.0-prod.apk",
  "visibility":   "PUBLIC",
  "labels":       { "appName":"MISIC_CONDUCTOR", "versionCode":35, "channel":"prod" }
}
```

Other fields are read-only (immutable identity, hash, size, scan status).

### 13.5 `GET /api/v1/files/{id}/content` — download

Public files: no auth needed. Private files: access matrix.

Headers you can rely on:

| header | value |
|---|---|
| `Content-Type` | **detected** MIME, not the declared one |
| `Content-Disposition` | `attachment; filename="<id>.<ext>"` — always `attachment`, never `inline` |
| `Accept-Ranges` | `bytes` — resume supported |
| `ETag` | `"<sha256>"` — cache key |
| `X-Content-Type-Options` | `nosniff` |

**Resume / partial download — HTTP Range**

```
GET /api/v1/files/7d7a…/content
Range: bytes=10485760-
```

Response: `206 Partial Content` with `Content-Range: bytes 10485760-42315211/42315212`.

Mobile download managers use this automatically; pause/resume is "free" as long as the
client reuses the same URL and keeps the `ETag` to detect content changes.

**Blocked states**

| HTTP | code | when |
|---:|---|---|
| 403 | `FILE_READ_FORBIDDEN` | the access matrix denied the caller |
| 403 | `FILE_INFECTED` | `scanStatus == INFECTED` |
| 403 | `FILE_REJECTED` | `scanStatus == REJECTED` (allow-mime failed on the async check) |
| 404 | `NOT_FOUND` | not found or already soft-deleted |
| 423 | `FILE_ANALYSIS_IN_PROGRESS` | `scanStatus == PENDING` / `FAILED` — background analysis still running. Retry after a few seconds. |
| 416 | — | Range header malformed / out of bounds |

### 13.6 `POST /api/v1/files/filter`

Standard filter envelope (§6). Results are filtered post-query against the access
matrix — you only see rows you can read. Useful for an admin dashboard; mobile usually
doesn't need this.

### 13.7 `DELETE /api/v1/files/{id}`

Soft delete — owner or admin. The daily GC cron hard-removes the row + bytes after the
retention window (30 days by default, configurable). Dedup-safe: bytes stay on disk as
long as any non-deleted row references them.

### 13.8 Example — ops publishes a new APK

```
# 1) Upload (ops conductor / admin login)
curl -X POST 'https://api-misic.galaxygroup.biz/parkingManager/api/v1/files?visibility=PUBLIC' \
  -H "Authorization: Bearer $TOKEN" \
  -H "X-Device-Id: $DEVICE" \
  -F "file=@./misic_conductor-1.35.0.apk"
# → { "data": { "id": "7d7a…", "downloadUrl": "/api/v1/files/7d7a…/content" } }

# 2) (optional) Tag the file with labels for ops search
curl -X PATCH "https://api-misic.galaxygroup.biz/parkingManager/api/v1/files/7d7a…" \
  -H "Authorization: Bearer $TOKEN" \
  -H "X-Device-Id: $DEVICE" \
  -H "Content-Type: application/json" \
  -d '{"labels":{"appName":"MISIC_CONDUCTOR","versionCode":35,"channel":"prod"}}'

# 3) Wire the release to point at the file
INSERT INTO app_releases (id, app_name, package_name, country_code, version_code,
                          version_name, download_url, force_update, released_at,
                          enabled, created_by, created_date)
VALUES (UUID(), 'MISIC_CONDUCTOR', 'com.misic.conductor', 'rw', 35, '1.35.0',
        'https://api-misic.galaxygroup.biz/parkingManager/api/v1/files/7d7a…/content',
        FALSE, NOW(), TRUE, 'system', NOW());

# 4) Mobile sees the release via GET /application/checkUpdate (§12) and downloads
#    directly (no auth, Range-aware, resumable).
```

### 13.9 Limits + behaviour at a glance

| limit | value | how to change |
|---|---|---|
| Max single upload | **100MB** | `FILEMANAGER_MAX_SIZE_BYTES` |
| Concurrent uploads per user | **4** | `FILEMANAGER_UPLOAD_MAX_CONCURRENT_PER_USER` |
| Scan mode | always async when ClamAV is on | `FILEMANAGER_SCANNER_ENABLED` |
| Soft-delete retention | **30 days** | `FILEMANAGER_GC_RETENTION_MS` (ms) |
| GC cadence | daily 03:00 Kigali | `FILEMANAGER_GC_CRON` |
| Allow-list MIMEs | APK, PDF, common images, zip, octet-stream, text | `filemanager.allow-mimes` |

---

## 14. Mobile settings — coordination knobs

Server-side configuration that changes how the mobile should behave. Fetch on launch, cache
for the session. Public endpoint (no auth) — these are coordination hints, not secrets.

### 14.1 `GET /api/v1/utilities/mobileSettings`

Returns the current server-side knobs that matter to the client. Everything else (cron cadences,
scanner wiring, retry queues, DB tuning) stays internal — this endpoint intentionally skips
all of that.

**Response — 200**

```json
{
  "success": true,
  "data": {
    "auth": {
      "accessTokenTtlMinutes": 30,
      "refreshTokenTtlMinutes": 43200
    },
    "inspection": {
      "intervalMinutes": 30,
      "dueMinutes": 5,
      "verificationTimeoutMinutes": 1
    },
    "location": {
      "maxFixesPerBatch": 50,
      "probeStaleMinutes": 60,
      "shiftBackground": { "periodSeconds": 150, "minMoveMeters": 20, "maxSilenceMinutes": 5 },
      "dispatchActive":  { "periodSeconds": 60,  "minMoveMeters": 0,  "maxSilenceMinutes": 2 }
    },
    "payment": {
      "statusCheckEverySeconds": 30,
      "reconEveryMillis": 12000,
      "postSettleRecheckMinDelayMs": 40000,
      "postSettleRecheckMaxDelayMs": 60000
    },
    "filemanager": {
      "maxUploadBytes": 104857600,
      "maxConcurrentUploadsPerUser": 4,
      "allowMimes": [
        "application/vnd.android.package-archive",
        "application/pdf",
        "image/jpeg", "image/png", "image/webp", "image/gif",
        "text/plain", "application/zip", "application/octet-stream"
      ]
    },
    "generatedAt": "2026-12-14 17:30:00"
  }
}
```

### 14.2 What to do with each field

| block | field | mobile uses it for |
|---|---|---|
| **auth** | `accessTokenTtlMinutes` | Schedule a silent `/refresh` at ~`0.8 × ttl`. |
| **auth** | `refreshTokenTtlMinutes` | Max idle before the refresh token itself expires — plan the forced re-login prompt. |
| **inspection** | `intervalMinutes` | Window the conductor has to answer `/respond` before the server auto-closes the inspection. Show a visible countdown + a last-chance nudge ~30s before expiry. |
| **inspection** | `dueMinutes` | Lead time between park-in and the first inspection prompt. Lets the UI say "next check in N min" without a probe. |
| **inspection** | `verificationTimeoutMinutes` | How long a `VERIFICATION_REQUIRED` log stays in limbo before the server promotes/demotes. Drives the "pending verification" screen's timer. |
| **location** | `maxFixesPerBatch` | Cap for `/location/batch` flushes — split bigger offline buffers into multiple calls. |
| **location** | `probeStaleMinutes` | If the device goes silent this long, the server will send a `LOCATION_PROBE` push. Mobile can self-nudge just before this to avoid the FCM round-trip. |
| **location** | `shiftBackground.periodSeconds` | Default cadence when on-shift but not actively dispatched. The per-response `cadence` block overrides this on a per-session basis; use the settings value only before any `/location` call lands. |
| **location** | `shiftBackground.minMoveMeters` | Distance gate — skip a post if the device hasn't moved at least this far since the last fix. |
| **location** | `shiftBackground.maxSilenceMinutes` | Upper bound on no-post intervals even when distance gating keeps firing. Post once past this even without movement. |
| **location** | `dispatchActive.*` | Same three fields, tighter cadence for the "live map" mode. |
| **payment** | `statusCheckEverySeconds` | Expected poll cadence the server uses on `PENDING_UPSTREAM` rows — hint for "when to refresh a pending payment on screen". |
| **payment** | `reconEveryMillis` | Cadence of the bulk-recon loop that promotes MoMo pending → success. Set the client's auto-refresh of the receipt screen slightly looser than this. |
| **payment** | `postSettleRecheckMinDelayMs` / `postSettleRecheckMaxDelayMs` | Server queues a dues-refresh this many ms after a payment settles on a parking log. Mobile can schedule an auto-refresh of the log view at the upper bound + a couple of seconds to pick up the new `existingBalance` without the user having to tap refresh. |
| **filemanager** | `maxUploadBytes` | Pre-validate size before starting a multipart POST so the user sees "too large" without wasting bytes on the wire. |
| **filemanager** | `maxConcurrentUploadsPerUser` | Don't spawn more than this many parallel upload workers — the server will 429 on the extras. |
| **filemanager** | `allowMimes` | Pre-filter the file picker to allowed types so users can't pick a file that would be rejected server-side. |

### 14.3 Cadence — fetch + cache

- **When**: once on cold launch; refresh periodically (once per day is plenty).
- **Where to cache**: in-memory + persistent (SharedPreferences / DB) — a stale copy is strictly better than zero on a flaky network.
- **Staleness**: the response carries `generatedAt` so you can detect staleness vs expected age.
- **Fallback**: if the call fails on cold launch, use the last cached copy; if there's no cache, fall back to compile-time defaults baked into the app and keep trying in the background.

### 14.4 What this endpoint does NOT return

- Cron schedules / scheduler delays for server-only jobs (archive, GC, probe tick).
- Retry queue limits / batch sizes.
- Scanner wiring (ClamAV host, timeouts).
- Database / pool tuning.
- Admin-only matrix rules (filemanager access).
- Feature flags that operators toggle out-of-band.

If something you need is missing from here, it's on purpose — ask ops.
