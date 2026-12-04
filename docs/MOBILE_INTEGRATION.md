# ParkingManager — Mobile Integration Guide

Target audience: an engineer (human or AI) writing the Android/iOS client. Everything here is
the real wire contract against the ParkingManager backend as of this document's commit.

- **Base URL**: `https://{host}/parkingManager` (dev: `http://localhost:9099/parkingManager`)
- **All paths below are relative to the base URL.** `/api/v1` prefix is part of every path.
- **Content-Type**: `application/json` for all requests with a body.
- **Auth**: `Authorization: Bearer <jwt>` on every call that carries `@RequiresValidToken`.
- **Device header**: `X-Device-Id: <same id you sent in /authenticate.device.id>` — required on protected endpoints; the server checks that the device that holds the token is the one making the call.

---

## 0. Response envelope — every response looks like this

**Success**

```json
{
  "success": true,
  "data": { /* endpoint-specific payload */ },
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

HTTP status matches the semantic error (400/401/403/404/409/502/…). Treat `errors[0]` as the
machine-readable code for routing / i18n lookup. `message` is for logs / dev display.

**Common error codes you'll see across endpoints**

| Code | HTTP | Meaning | Client action |
|---|---:|---|---|
| `TOKEN_MISSING` | 401 | No `Authorization` header | re-login |
| `TOKEN_MALFORMED` | 401 | Token is not valid JWT | re-login |
| `TOKEN_EXPIRED` | 401 | Access token expired | call `/authentication/refresh` |
| `TOKEN_SIGNATURE_INVALID` | 401 | Signature mismatch | re-login |
| `SESSION_NOT_FOUND` | 401 | Session was killed/revoked | re-login |
| `SESSION_INACTIVE` | 401 | Session is marked inactive | re-login |
| `DEVICE_MISMATCH` | 401 | `X-Device-Id` differs from the session's device | re-login |
| `VALIDATION_FAILED` | 400 | Payload or query param rejected | show field errors in `errors[]` |
| `NOT_FOUND` | 404 | Resource id doesn't exist | show "not found" |
| `CONSTRAINT_VIOLATION` | 409 | Duplicate / concurrent edit | retry after reload |
| `INTERNAL_ERROR` | 500 | Unhandled server error | retry with backoff |

---

## 1. Authentication

### 1.1 `POST /api/v1/identityProvider/authentication/authenticate`

Logs in with phone + 4-digit PIN. Issues a session + JWT + refresh token. The FCM token on
`device.firebaseToken` is **persisted on the session** server-side (write-only on the wire; it
never comes back in a response). Rotating the FCM token later → use `PATCH /sessions/firebase-token`.

**Request**

```json
{
  "phoneNumber": "0785534672",
  "pin": "0000",
  "device": {
    "id": "andr_uid_abc123",
    "appVersion": "v29",
    "deviceOs": "Android 16",
    "firebaseToken": "fqcYKPFSTAiv1qKBrKFoxO:APA91bFmz..."
  }
}
```

Field notes:
- `phoneNumber` — leading `0` form, 10 digits (`07xxxxxxxx`)
- `pin` — 4 digits
- `device.id` — a stable identifier the mobile picks and keeps (never changes per install). The server pins every session + token to it; **this same value must land on `X-Device-Id` on every subsequent call**.
- `device.firebaseToken` — the current FCM registration token. Required on first login. Rotate via `/sessions/firebase-token` when Firebase rotates it.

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
    "profile": {
      "phoneNumber": "0785534672",
      "names": "Ishimwe Consolateur Aubain"
    },
    "role": { "id": 4, "name": "Parking conductor" },
    "deployment": {
      "zone":     { "id": 128,    "name": "Kicukiro Centre" },
      "location": { "id": "1030603", "name": "Kicukiro" }
    },
    "supervisor": {
      "id": 747,
      "msisdn": "0732767440",
      "names": "MUGIRAMPUHWE BARTHAZAR"
    }
  },
  "timestamp": "..."
}
```

Field notes for client:
- The **JWT payload** (base64-decode `accessToken.split('.')[1]`) contains `sub` = userId. If you need the userId client-side without a server round-trip, pull it from there. Don't trust any userId that comes from the request body.
- `role.id == 4` means conductor — every payment/history/dashboard endpoint auto-scopes to this user. Other roles see broader data.
- `session.expiresInSec` → use to time the silent refresh.

**Errors**

| HTTP | code | meaning |
|---:|---|---|
| 400 | `VALIDATION_FAILED` | required field missing |
| 401 | `AUTH_FAILED` | wrong phone / pin |
| 502 | `INTEGRATIONS_MISICLEGACY_NOT_CONFIGURED` | server misconfigured — contact ops |
| 502 | `AUTH_UPSTREAM_ERROR` | upstream auth service down |

---

### 1.2 `POST /api/v1/identityProvider/authentication/refresh`

Trades a refresh token for a new access token. Doesn't need `Authorization` header.

**Request**

```json
{ "refreshToken": "0669e56e-9fdb-47db-8d7d-83a97877d3fb" }
```

**Success — 200** — same `data.session` block as `/authenticate`.

**Errors**

| HTTP | code | meaning |
|---:|---|---|
| 401 | `INVALID_REFRESH_TOKEN` | not recognised or already consumed |

---

### 1.3 `POST /api/v1/identityProvider/authentication/logout` (`@RequiresValidToken`)

Ends the current session. The JWT is instantly invalid.

**Request body**: empty.

**Success — 200** — `data: null`.

---

### 1.4 `GET /api/v1/identityProvider/authentication/validateToken` (`@RequiresValidToken`)

Health-check for the current token. Returns 200 with session info when valid; 401 otherwise.

---

### 1.5 `POST /api/v1/identityProvider/sessions/{sessionId}/kill` (`@RequiresValidToken`)

Kills a specific session (yours or another's if role allows). Use for "sign out from all devices".

**Success — 200** — `data: null`.

---

### 1.6 `PATCH /api/v1/identityProvider/sessions/firebase-token` (`@RequiresValidToken`)

Rotate the FCM registration token on the current session without re-authenticating.

**Request**

```json
{ "firebaseToken": "<new FCM token from the SDK>" }
```

**Success — 200** — `data: null`.

Call this whenever Firebase hands the client a new token (first app start, token refresh
callback, after reinstall).

---

## 2. Parking operations

### 2.1 `POST /api/v1/parkingManager/parking/park-in` (`@RequiresValidToken`)

Create a new parking record for a vehicle entering the lot. Fires async: upstream debt
lookup, upstream contact lookup, SMS owner-notify, inspection scheduling, tariff attachment.
The async side-effects never block the response.

**Request**

```json
{
  "vehicleNumberPlate": "RAA071W",
  "vehicleType": "class_2",
  "parkInSessionId": "95055905-5071-4d9a-8e74-cc18e28eb14b",
  "countryCode": "RW"
}
```

| Field | Required | Default / notes |
|---|:---:|---|
| `vehicleNumberPlate` | yes | will be sanitized (uppercase, spaces removed) |
| `vehicleType` | no | server fills in from `parking_defaults` (currently `class_1`) when omitted |
| `parkInSessionId` | yes | `session.sessionId` from the active session |
| `countryCode` | no | ISO-2. Pass `RW` to apply plate-pattern validation; `OTHER` or omit to skip |

**Success — 200**

```json
{
  "success": true,
  "data": {
    "id": "036afb52-5d44-4588-96a2-ea3435f7a8e8",
    "vehicleNumberPlate": "RAA071W",
    "vehicleType": "class_2",
    "status": "ONGOING",
    "parkInTime": "2026-12-04T09:15:33.000Z",
    "existingBalance": 0.00,
    "nextInspectionDue": "2026-12-04T09:45:33.000Z"
  }
}
```

Status values the client may see:
- `ONGOING` — happy path
- `VERIFICATION_REQUIRED` — the plate already has an active log by another user; inspection fired on the old session. Don't allow park-out from this device; wait for the inspection to resolve.
- `COMPLETED` — set after park-out (not relevant on park-in response)

**Errors**

| HTTP | code | meaning |
|---:|---|---|
| 400 | `PLATE_INVALID` | plate is empty after sanitisation |
| 400 | `PLATE_COUNTRY_UNKNOWN` | country code has no pattern catalog |
| 400 | `PLATE_PATTERN_MISMATCH` | plate doesn't match any known pattern for that country |
| 400 | `SESSION_NOT_FOUND` | `parkInSessionId` is invalid |

---

### 2.2 `POST /api/v1/parkingManager/parking/park-out` (`@RequiresValidToken`)

Close a parking log. Triggers charge calculation (synchronous: the response already carries
`parkingCharges`), billing load to upstream, SMS, and post-archive book-keeping.

**Request**

```json
{
  "parkingLogId": "036afb52-5d44-4588-96a2-ea3435f7a8e8",
  "parkOutSessionId": "95055905-5071-4d9a-8e74-cc18e28eb14b"
}
```

**Success — 200**

```json
{
  "success": true,
  "data": {
    "id": "036afb52-5d44-4588-96a2-ea3435f7a8e8",
    "vehicleNumberPlate": "RAA071W",
    "status": "COMPLETED",
    "parkInTime": "...",
    "parkOutTime": "...",
    "parkUnitSpent": 2,
    "parkingCharges": 400.00,
    "parkingChargeId": "<ticket uuid>"
  }
}
```

**Errors**

| HTTP | code | meaning |
|---:|---|---|
| 404 | `NOT_FOUND` | `parkingLogId` unknown |
| 409 | `PARKING_LOG_ALREADY_COMPLETED` | already parked out |
| 403 | `PARK_OUT_NOT_OWNER` | role 4: can only park-out vehicles you parked in |

---

### 2.3 `GET /api/v1/parkingManager/parking/{id}` (`@RequiresValidToken`)

Fetch a single parking log.

**Success — 200** — the same shape as park-in response plus billing fields if set.

---

### 2.4 `POST /api/v1/parkingManager/parking/filter` (`@RequiresValidToken`)

Filter + paginate parking logs. See [FilterRequest shape](#filter-shape).

Useful filters:
- `vehicleNumberPlate` EQ "RAA071W"
- `status` IN ["ONGOING","VERIFICATION_REQUIRED"]
- `createdDate` BETWEEN [startISO, endISO]

---

### 2.5 `POST /api/v1/parkingManager/inspection/{inspectionId}/still-in-parking` (`@RequiresValidToken`)

Operator confirms the vehicle is still parked in response to an inspection prompt. Resolves
the inspection row with `USER_COMPLETED`.

**Request body**: empty.

**Success — 200** — the inspection row.

---

### 2.6 `POST /api/v1/parkingManager/inspection/{inspectionId}/out-of-parking` (`@RequiresValidToken`)

Operator confirms the vehicle has left. Backend auto-closes the parking log.

**Request body**: empty.

**Success — 200** — the inspection row.

---

### 2.7 `GET /api/v1/parkingManager/inspection/{id}` + `POST /filter` — standard CRUD read endpoints.

---

## 3. Payments

### 3.1 `POST /api/v1/payment/transaction` (`@RequiresValidToken`)

Initiate a payment. The payload shape under `form` depends on the method's `form_config`
(each row in `payment_methods` carries one). The mobile should fetch the method list via
`/payment/method/filter` and render the form from the returned config — the backend validates
it the same way regardless of what the client sends.

**Request — generic shape**

```json
{
  "methodName": "CASH_FIELD" | "MOMO_MTN" | "MOMO_AIRTEL",
  "mode": "SYNC" | "ASYNC",
  "form": { /* per-method fields; see below */ }
}
```

- `mode`:
  - `SYNC` — response waits for the upstream call; use for CASH (fast) and for interactive MoMo UX if the user wants a result in-screen.
  - `ASYNC` (default) — response returns immediately with `status=PENDING`; the row flips later via callback / check-status.

**Form bodies by method**

#### `CASH_FIELD`

```json
{
  "methodName": "CASH_FIELD",
  "mode": "SYNC",
  "form": {
    "amount": "100",
    "dest_plate_num": "RAA071W",
    "paid_by": "Ishimwe Consolateur Aubain",
    "parkingLogId": "036afb52-5d44-4588-96a2-ea3435f7a8e8"
  }
}
```

- `amount`: string, digits with optional 2-dp decimal (regex `^\d+(\.\d{1,2})?$`)
- `dest_plate_num`: 1-16 chars
- `paid_by`: optional — who handed over the cash (operator name)
- `parkingLogId`: **optional** — send when the payment is tied to an ongoing parking log; omit for ad-hoc field collection. The server uses it as the upstream `paymentRef`; if absent, the transaction id is used instead.

#### `MOMO_MTN` / `MOMO_AIRTEL`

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

- `amount`: whole-number string (regex `^\d+$`) — MoMo doesn't allow decimals
- `paymentSPAccountId`: payer MSISDN in 12-digit international form (`^2507[2-9]\d{7}$`) — must be MTN for `MOMO_MTN`, Airtel for `MOMO_AIRTEL`; the upstream SP id is already baked into the method
- `destAccountId`: the plate being paid for
- `descr`: 1-60 chars, free text (shown to the payer on the MoMo prompt)
- `parkingLogId`: **optional** — same semantics as CASH; when present it becomes the upstream `destChargeId`; when absent the transaction id is used

**Success — 200** (shape identical for all methods)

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
    "errorMessage": null,
    "mappedResponse": { "upstreamRef": "...", "statusHint": "...", "...": "..." },
    "rawRequest": "{ ... }",
    "rawResponse": "{ ... }"
  }
}
```

Status reference:

| Status | Meaning | What mobile should do |
|---|---|---|
| `PENDING` | Submitted, dispatcher hasn't completed the upstream call | poll or wait for push |
| `PENDING_UPSTREAM` | MoMo accepted, waiting on subscriber PIN | poll `/payment/transaction/{id}` or wait for push |
| `SUCCESS` | Terminal — upstream confirmed | mark paid |
| `FAILED` | Terminal — failure classified in `errorCode`/`errorMessage` | show user-facing reason |

**Payment-specific error codes (MOMO)**

| `errorCode` | permanent | meaning |
|---|:---:|---|
| `MOMO_REJECTED` | yes | subscriber cancelled the PIN prompt |
| `MOMO_UNAUTHORISED` | yes | operator not permitted for that plate |
| `MOMO_INSUFFICIENT` | yes | insufficient balance |
| `MOMO_CAP_REACHED` | yes | daily/monthly MoMo cap hit |
| `MOMO_DEST_NOT_FOUND` | yes | destination not found |
| `MOMO_SP_MISMATCH` | yes | MSISDN not on the declared SP |
| `MOMO_PIN_TIMEOUT` | yes | subscriber never confirmed PIN |
| `MOMO_DUPLICATE` | yes | duplicate paymentRef — first call wins |
| `MOMO_UPSTREAM_ERROR` | no | gateway internal error (retried server-side) |
| `MOMO_UPSTREAM_OUTAGE` | no | partner outage (retried server-side) |

**Payment-specific error codes (CASH)**

| `errorCode` | permanent | meaning |
|---|:---:|---|
| `MANUAL_PAYMENT_BAD_REQUEST` | yes | upstream rejected shape (date format, missing field) |
| `MANUAL_PAYMENT_DUPLICATE_WINDOW` | yes | same user+amount+plate within 5 min — wait |

**Framework-level payment errors**

| HTTP | code | meaning |
|---:|---|---|
| 400 | `VALIDATION_FAILED` | `errors[]` lists the per-field failures |
| 400 | `PAYMENT_METHOD_UNKNOWN` | `methodName` not in `payment_methods` |
| 400 | `PAYMENT_METHOD_DISABLED` | method exists but was switched off |
| 401 | `PAYMENT_SESSION_REQUIRED` | missing token |
| 401 | `PAYMENT_SESSION_INVALID` | session not found |
| 401 | `PAYMENT_SESSION_INACTIVE` | session marked inactive |

---

### 3.2 `POST /api/v1/payment/callback/{reference}`

Upstream webhook — **mobile should never call this directly**. The reference is the PaymentTransaction.id.

Mentioned for completeness so mobile engineers understand how MoMo rows transition
from `PENDING_UPSTREAM` to terminal states server-side.

---

### 3.3 `GET /api/v1/payment/transaction/{id}` (`@RequiresValidToken`)

Fetch a single transaction. Role 4: 403 if it's not your row.

---

### 3.4 `POST /api/v1/payment/transaction/filter` (`@RequiresValidToken`)

Filter today's transactions. Role 4: auto-scoped to `userId = <self>`.

**Body**: optional `FilterRequest`. Any `createdDate >= start-of-today` is injected server-side.

**Success — 200** — paged list of transactions.

---

### 3.5 `POST /api/v1/payment/transaction/archive/filter` (`@RequiresValidToken`)

Same as `/filter` but for transactions older than today. Use for "history" screens.

---

### 3.6 `GET /api/v1/payment/dashboard` (`@RequiresValidToken`)

Today's at-a-glance counters + method/status breakdowns. Role 4: scoped to caller. Other
roles: system-wide.

**Success — 200**

```json
{
  "success": true,
  "data": {
    "scopedToUserId": "551",
    "windowStart": "2026-12-04T00:00:00.000Z",
    "total": 7,
    "success": 4,
    "pending": 2,
    "failed": 1,
    "totalAmount": 1700.0,
    "successAmount": 1000.0,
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

---

### 3.7 `GET /api/v1/payment/checkBalance` (`@RequiresValidToken`)

Sync balance lookup for field workers. Pluggable by `type`.

**Query parameters**

| name | required | notes |
|---|:---:|---|
| `type` | yes | `vehicle` (only type today) |
| `account` | yes | for `vehicle`: the plate number |

**Success — 200**

```json
{
  "success": true,
  "data": {
    "type": "VEHICLE",
    "account": "RAK433N",
    "balance": 1960.00,
    "checkedAt": "2026-12-04T09:15:33.000Z",
    "raw": "-1960.0"
  }
}
```

`balance` is always ≥ 0 (absolute amount owed); upstream signals debt with a negative number but we
flip the sign. `raw` is the raw upstream text for forensics.

**Errors**

| HTTP | code | meaning |
|---:|---|---|
| 400 | `CHECK_BALANCE_TYPE_UNKNOWN` | type isn't one of the supported kinds |
| 400 | `CHECK_BALANCE_ACCOUNT_REQUIRED` | `account` missing |
| 502 | `BALANCE_CHECK_UPSTREAM_ERROR` | upstream debt service failed (server retries 12×) |

---

### 3.8 `GET /api/v1/payment/chargeTransactions` (`@RequiresValidToken`)

Pass-through to the upstream confirmed-payments feed (CASH + MoMo combined). Use for
"today's payments" dashboards + reconciliation views. Date window defaults to
**start of yesterday → end of today** (upstream is date-paginated in 2-day windows).

**Query parameters**

| name | required | notes |
|---|:---:|---|
| `userId` | no | role 4: always forced to self; other roles: defaults to self, can target another user |
| `startDateTime` | no | `yyyy-MM-dd HH:mm:ss` local time |
| `endDateTime` | no | `yyyy-MM-dd HH:mm:ss` local time |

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
      "initiatedByUserId": "551",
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

**Classifying a row into a channel** (same rule the legacy app used):

```java
String channel =
  received.toLowerCase().contains("mtn")    ? "MTN"    :
  received.toLowerCase().contains("airtel") ? "Airtel" :
  received.toLowerCase().contains("tigo")   ? "Tigo"   :
  typeName != null && (typeName.toLowerCase().contains("cash")
                    || typeName.toLowerCase().contains("unknown")) ? "Cash" :
  "OTHER";
```

**Correlation back to our transactions**:
- CASH rows: `paymentRef` is our `PaymentTransaction.id` (parking flow) or our `ParkingLog.id` (when the mobile sent `parkingLogId`).
- MOMO rows: `paymentRef` is our `PaymentTransaction.id` (upstream team honours it per agreement).
- `destChargeId` is our `ParkingLog.id` when parking-driven; otherwise our `PaymentTransaction.id`.

Mobile uses `paymentRef` for 1-to-1 match against local `/payment/transaction/filter` rows.

---

### 3.9 `POST /api/v1/payment/method/filter` (`@RequiresValidToken`)

Returns the enabled payment methods with their full form configs. Use at app start to
render the payment picker + the method-specific form.

**Success — 200**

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
        "formConfig": [ /* array of form fields */ ],
        "responseMapping": { "upstreamRef": "upstreamRef", "message": "message" }
      },
      { /* MOMO_MTN */ },
      { /* MOMO_AIRTEL */ }
    ],
    "page": 0, "size": 20, "totalElements": 3, "totalPages": 1
  }
}
```

Each `formConfig` entry has the shape:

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
    "path": "parkingLogId",          // for TOKEN / FORM_OR_AUTO
    "value": "2484",                  // for STATIC
    "generator": "UUID" | "NOW_ISO" | "NOW_EPOCH_SECONDS" | "NOW_UPSTREAM_DATETIME" | "TXN_ID"
  },
  "isVisible": true
}
```

**Client-side rendering rule**: only render a field when `isVisible == true`. Everything else
(TOKEN/STATIC/AUTO/FORM_OR_AUTO) is backend-filled. The client submits ONLY the visible-FORM
field values plus (optionally) `parkingLogId`.

---

## 4. Tariffs + Vehicle Types

### 4.1 `POST /api/v1/tariff/vehicleType/filter` (`@RequiresValidToken`)

Returns all vehicle types with their icons (base64 SVG under `config.icon`). Use for the
park-in type picker.

```json
{
  "success": true,
  "data": {
    "content": [
      {
        "id": "...",
        "name": "class_1",
        "alias": "Imodoka nto",
        "description": "compact SUV, mini van, small pickup track",
        "config": { "icon": "data:image/svg+xml;base64,..." }
      }
    ]
  }
}
```

The 9 canonical types are seeded on boot: `moto_bicycle`, `moto_tricle`, `class_1` through `class_7`.
Full CRUD is available (`POST`, `GET /{id}`, `PUT`, `PATCH`, `DELETE`) but mobile should treat the list
as read-only.

### 4.2 `POST /api/v1/tariff/tariffs/filter` (`@RequiresValidToken`)

Returns tariff rows (one per vehicle type) with `tariffConfig` (charge model) + `chargeCapConfig`.

Mobile usually doesn't need this directly — charges are computed server-side on park-out — but
it's there if you want to show the rate to the user before they park in.

---

## 5. Filter shape (reused across every `/filter` endpoint)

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

Operators supported: `EQ, NEQ, GT, GTE, LT, LTE, LIKE, NOT_LIKE, STARTS_WITH, ENDS_WITH, CONTAINS, IN, NOT_IN, BETWEEN, IS_NULL, IS_NOT_NULL`, plus `JSON_EQ, JSON_NEQ, JSON_LIKE, JSON_CONTAINS` for fields that live inside a JSON column (use `column.dot.path` as `field`).

`field` supports dot notation to reach into relations:
- `vehicleTariffType.vehicleType.name EQ 'class_1'`
- `parkInSession.userId EQ '551'`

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

Role 4 scoping is automatic on payment filters; on other endpoints (parking logs, inspections) the server returns whatever the caller is allowed to see.

---

## 6. Push notifications (Firebase)

The server pushes FCM notifications for the following events — the mobile client just needs
to have a valid FCM token registered on the session (see §1.6).

### 6.1 Inspection prompt — template `INSPECTION_CALL`

Fires 30 min after park-in and every 30 min after (configurable). The message pushes to the
user who parked the vehicle in.

**Payload (`data` block)**

| key | value |
|---|---|
| `event_id` | inspection id — POST to `/inspection/{event_id}/still-in-parking` OR `/out-of-parking` |
| `parking_log_id` | parking log id |
| `vehicle_plate` | the plate |

**Notification block**: title = `"Inspection required"`, body = `"Please confirm vehicle {plate} is still in parking"`.

### 6.2 Park-in confirmation — template `PARK_IN_CONFIRMATION`

Fires right after a successful park-in. Data payload: `event_id`, `parking_log_id`, `vehicle_plate`.

### 6.3 Park-out receipt — template `PARK_OUT_COMPLETED`

Fires right after park-out with charges computed. Data payload adds `amount`.

### 6.4 Session ended — template `SESSION_LOGGED_OUT`

Fires when a session is killed from another device or forcibly terminated. Mobile should
clear local state + navigate to login on receipt.

**Important**: SMS templates (`FR_CAR_IN_ACTION`, `RW_CAR_OUT_ACTION`, etc.) are dispatched to
the vehicle owner's MSISDN, NOT to the conductor's phone. Mobile shouldn't try to receive those.

---

## 7. Business flows (step-by-step)

### 7.1 App start / resume

1. Pull access token + refresh token from secure storage.
2. If missing or `/validateToken` returns 401 → navigate to login.
3. Otherwise:
   a. `PATCH /sessions/firebase-token` with the current FCM token (safe to call every start — the backend only writes when it changed).
   b. `GET /payment/method/filter` + `POST /tariff/vehicleType/filter` to populate pickers.
   c. Navigate to home.

### 7.2 Login

1. User enters phone + PIN.
2. Collect `device.id` (stable Android ID / iOS identifier) + `device.firebaseToken` (`FirebaseMessaging.getToken()`).
3. `POST /authenticate`.
4. Store `sessionId`, `accessToken`, `refreshToken`, `expiresInSec`, `role.id`, `userId` (from JWT `sub`).
5. Schedule a silent refresh at `expiresInSec * 0.8` seconds.

### 7.3 Silent refresh

1. `POST /authentication/refresh` with the stored refresh token.
2. On 200 → replace access + refresh in storage.
3. On 401 `INVALID_REFRESH_TOKEN` → force logout + redirect to login.

### 7.4 Park-in happy path

1. User enters plate + (optional) selects a vehicleType from the local catalog.
2. `POST /parking/park-in`.
3. On `status=ONGOING` → navigate to the "parked" screen.
4. On `status=VERIFICATION_REQUIRED` → show "another conductor has this plate open; waiting for verification".
5. (optional) `GET /payment/checkBalance?type=vehicle&account={plate}` to show the owner's outstanding debt.

### 7.5 Park-out → payment

1. `POST /parking/park-out` — server returns `parkingCharges` immediately.
2. Show the amount to the user; ask for payment method.
3. If CASH:
   a. `POST /payment/transaction` with `methodName=CASH_FIELD, mode=SYNC, form={amount, dest_plate_num, paid_by?, parkingLogId=<log.id>}`.
   b. 200 + `status=SUCCESS` → receipt screen.
4. If MOMO:
   a. `POST /payment/transaction` with `methodName=MOMO_MTN|MOMO_AIRTEL, form={..., parkingLogId=<log.id>}`.
   b. Response `status=PENDING` → show "waiting for PIN" screen.
   c. Poll `GET /payment/transaction/{id}` every 5-10 s, OR wait for the push notification from the backend. Transitions: `PENDING` → `PENDING_UPSTREAM` → `SUCCESS` / `FAILED`.
   d. On `FAILED` → display `message` (localised by `errorCode`).

### 7.6 Field-worker ad-hoc payment collection

Same as §7.5 but **omit `parkingLogId`** from the form. The server generates one.

### 7.7 Dashboard / history screens

- "Today" screen → `GET /payment/dashboard` + `POST /payment/transaction/filter` (default — today's rows).
- "History" screen → `POST /payment/transaction/archive/filter` (older than today).
- "Upstream confirmed" screen → `GET /payment/chargeTransactions` (what actually landed in the payments system of record).

### 7.8 Vehicle balance lookup

`GET /payment/checkBalance?type=vehicle&account={plate}` — call it from the park-in form as
a soft nudge ("owes RWF 1,960"), and from a standalone "check balance" screen in the field.

### 7.9 Inspection response

1. FCM push lands with `event_id` in `data`.
2. Deep-link into an "inspection" screen showing plate + two buttons.
3. User taps "Still in parking" → `POST /inspection/{event_id}/still-in-parking`.
4. User taps "Out" → `POST /inspection/{event_id}/out-of-parking`.
5. Either way, 200 closes the modal; the server resolves the parking log state.
6. If the user does nothing, the server times out the inspection after 5 min (config) and resolves it on their behalf (treated as "not in parking anymore").

### 7.10 Logout

1. `POST /authentication/logout`.
2. Clear local storage.
3. Unregister FCM token locally (optional — backend will mark it stale when the session is killed).
4. Navigate to login.

---

## 8. Change log vs the legacy backend

This backend is a drop-in replacement for the KVCS legacy stack for the mobile's use cases.
Key behavioural differences to keep in mind when porting:

| Area | Legacy | New |
|---|---|---|
| Base path | multiple services | single `/parkingManager/api/v1` |
| Auth | opaque session id | JWT + refresh token |
| Device id | header `X-Device` | header `X-Device-Id` + mandatory on every protected call |
| FCM token | registered on login only | also rotatable via `PATCH /sessions/firebase-token` |
| Parking types | strings matched loosely | enum of 9 canonical types; `class_1` default when omitted |
| Payment method pick | client hardcoded | server-driven form config under `/payment/method/filter` |
| Payment ref | client-generated | server-generated; mobile sends `parkingLogId` to override `paymentRef`/`destChargeId` |
| Dashboard | aggregated client-side from `/paymentTransactions` | `/payment/dashboard` returns the counters directly; `/chargeTransactions` is still there if you want the raw list |
| Inspection prompt | SMS or in-app poll | FCM push with deep-link payload |
| Vehicle debt check | separate `/accounts` endpoint | `/payment/checkBalance?type=vehicle` |
| Error envelope | mixed shapes | always `{success, message, errors[], timestamp}` |

---

## 9. Dev / staging info

- Base URL (dev): `http://localhost:9099/parkingManager`
- Base URL (staging): ask ops
- Health: `GET /management/health`
- OpenAPI JSON: `GET /v3/api-docs` — importable into Postman / Insomnia
- Swagger UI: `GET /swagger-ui.html`
- Test credentials for staging: ask ops (same conductor account + PIN model)

If you need to replay a MoMo payment during development without hitting MTN: start a payment
with `mode=SYNC`, let it return `PENDING_UPSTREAM`, then simulate the callback:

```bash
curl -X POST http://localhost:9099/parkingManager/api/v1/payment/callback/{txnId} \
  -H 'Content-Type: application/json' \
  -d '{"statusCode": 200, "message": "Payment confirmed"}'
```

The callback classifier on the method decides SUCCESS / FAILED from `statusCode` + `message`.
