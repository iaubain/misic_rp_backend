# ParkingManager — Architecture & Design

A reference document for the backend as it stands at this commit. Written for engineers (human
or AI) who need to work on the codebase, understand why things are shaped the way they are,
and figure out where to make a change without breaking the pipelines.

If you're writing a mobile client, read `MOBILE_INTEGRATION.md` instead — it covers the wire
contract. This doc covers the inside.

---

## 1. Shape of the system

ParkingManager is a **single-process multi-module Spring Boot 4.2 / Java 25** monolith. Every
module is a Maven sub-project under one parent. At startup Spring wires all modules into one
`ApplicationContext`; there is no gRPC / HTTP between them — module boundaries are enforced
by package dependencies, not transport.

```
parking_manager/ (parent)
│
├── application/              → main class + global config (exception handler, ...)
├── utilities/                → shared primitives: ApiResponse, DomainEvent envelope, IdGen, serializer
├── database/                 → multi-datasource JPA scaffolding (read + write EntityManagerFactory)
├── cache/                    → optional Redis / Caffeine (not heavily used yet)
├── messagebroker/            → optional Kafka scaffolding (not heavily used yet)
│
├── identity-util/            → cross-module API: IdentityUtil + SessionLite (no entities)
├── identity_provider/        → UserSession, JWT, auth/logout/refresh, FCM-token rotation
│
├── notification-util/        → NotificationUtil + NotificationRequest + NotificationKind
├── notification/             → templates, providers, senders, dispatcher, retry/archive schedulers
│
├── integration-util/         → IntegrationUtil + IntegrationCallRequest + IntegrationCallResult
├── integrations/             → integration template CRUD, executor, auth providers, call logs
│
├── payment-util/             → cross-module shim (minimal)
├── payment/                  → methods, transactions, callback webhook, dashboard, check-status,
│                               recon, check-balance, charge-transactions
│
├── tariff/                   → VehicleType, Tariff entities + CRUD
│
└── parking_operations/       → ParkingLog, inspections, scheduling, defaults, bridges to all
                                 the above
```

**Dependency arrows run one way**: a module may depend on `*-util` interfaces of a peer, and
on `integrations`/`notification`/`tariff` when it owns the data (e.g. parking_operations
depends on `tariff` because it reads VehicleType). `utilities` and `database` are leaves —
everything depends on them.

### Why not microservices

Single-process is deliberate:
- The business is in one geography, one team, one deployment unit.
- The upstream legacy stack (KVCS) is slow; we do not want to pay HTTP hops internally on top.
- All cross-module communication is through either **method calls on `*-util` interfaces** or
  **in-process domain events** — both of which are trivial to refactor out later if a module
  grows enough to merit its own service.

---

## 2. Data model (write + read split)

### 2.1 Multi-datasource

Every module that owns tables defines TWO repository configurations:
- `*ReadRepositoriesConfig` wired to `parkingManagerReadDataSource` + `parkingManagerReadTransactionManager`
- `*WriteRepositoriesConfig` wired to `parkingManagerWriteDataSource` + `parkingManagerWriteTransactionManager`

In dev the two point at the same MariaDB; in prod they can diverge (writes to primary,
reads to replica). Spring Data proxies obey the transaction manager hint, so an
`@Transactional(readOnly=true, transactionManager="parkingManagerReadTransactionManager")`
method always goes to the read side regardless of what repository is called.

### 2.2 BaseEntity / soft-delete

Every entity extends `BaseEntity` which provides:
- `id` (UUID string, `@PrePersist` generates on save unless pre-set)
- `createdDate`, `updatedDate`, `createdBy`, `updatedBy`
- `deletedAt` + a class-level `@SQLRestriction("deleted_at is null")`

Soft deletes are the default. CRUD controllers stamp `deletedAt` instead of DELETE.
Seeders have a "revive if soft-deleted" fallback (native UPDATE to clear `deleted_at`)
because loading a soft-deleted row through JPA returns null (the SQLRestriction filter hides it).

### 2.3 Sensitive-field hiding on API responses

Every entity eventually serialises through Jackson. Some fields the backend genuinely needs
(user ids for scoping, JWT bodies for auth, service-account secrets for FCM) must **never**
leak to clients. We use `@JsonProperty(access = JsonProperty.Access.WRITE_ONLY)` at the
entity level so the field accepts input on POST/PATCH bodies but Jackson omits it when
serialising. Currently write-only:

- `BaseEntityField.createdBy` / `updatedBy` — every entity inherits the hiding
- `PaymentTransaction.userId`
- `NotificationMessageLog.userId`
- `UserSession.userId` / `sessionSecret` / `sessionTokens` / `firebaseToken`

`UserSession.sessionTokens` is particularly important: the field holds the JWT and refresh
token for the session; if it leaked through a transitively-serialised `ParkingLog.parkInSession`
relation, any caller could silently harvest another user's access token.

The authentication endpoint returns tokens through a dedicated `SessionBlock` DTO instead —
that's the single place tokens are in a response. If you add a new user-id field or new
credential-bearing JSON column on any entity, annotate it `WRITE_ONLY` before shipping.

### 2.4 JSON columns

MariaDB `JSON` is a `LONGTEXT` alias — there's no native JSON type. Hibernate 7's
`@JdbcTypeCode(SqlTypes.JSON)` handles the round-trip transparently. Specifics:

- `CAST(? AS JSON)` **does not work on MariaDB** — pass JSON strings bound as regular VARCHAR/TEXT; the server casts implicitly when the column type is JSON.
- Two `VARCHAR(8000)` columns in one row **overflow the 65535-byte row limit**. Use `@Column(columnDefinition = "TEXT")` for large JSON / text columns (we do this on `integration_call_logs.request_body`, `payment_transactions.raw_request`, etc.).
- `JSON_VALUE(col, '$.path')` + `JSON_EXTRACT` work the same as MySQL 8 — no changes needed.

### 2.5 Tables (complete inventory)

Table counts are the real database tables, not entity names:

| Table | Module | Purpose |
|---|---|---|
| `user_sessions` | identity_provider | JWT-backed session rows |
| `vehicle_types` | tariff | 9 canonical types, SVG icons under `config.icon` |
| `tariffs` | tariff | one row per vehicle type, `tariff_config` + `charge_cap_config` JSON |
| `plate_patterns` | parking_operations | country → regex[] for plate validation |
| `parking_logs` | parking_operations | one row per park-in; includes `existing_balance`, `billing_recorded`, `billing_upstream_ref`, `billing_last_error`, `billing_retry_count`, `balance_fetched_at`, `billing_recorded_at`, `actions` (JSON audit trail), `subscription` (JSON) + `subscription_fetched_at`, `park_in_location_id` + `park_out_location_id` (zone id snapshot from the session's deployment) |
| `pending_debt_recheck` | payment | outbox for the post-settle dues refresh — one row per log, deduped |
| `parking_logs_arch` | parking_operations | archive mirror, drained nightly |
| `parking_inspection_calls` | parking_operations | one row per inspection prompt |
| `parking_inspection_calls_arch` | parking_operations | archive mirror |
| `parking_defaults` | parking_operations | singleton runtime config: `vehicle_type_provenance`, `default_vehicle_type_name` |
| `vehicle_owner_contacts` | parking_operations | volatile cache of upstream owner-contact lookups (addresses as JSON array) |
| `auth_providers` | integrations | credential bundles for upstream auth (Basic/OAuth/HMAC shapes) |
| `integration_templates` | integrations | full HTTP contract per upstream endpoint (url, headers, body, auth, retry, success/error mapping) |
| `integration_call_logs` | integrations | one row per call, insert-only, redacted bodies |
| `integration_call_logs_arch` | integrations | archive mirror |
| `notification_templates` | notification | subject + body with `${…}` placeholders + `kinds[]` fan-out |
| `notification_providers` | notification | one row per sender config; `kind` MySQL ENUM |
| `notification_messages` | notification | one row per rendered + dispatched message |
| `notification_messages_arch` | notification | archive mirror |
| `payment_methods` | payment | shape of each payment option (form_config, response_mapping, callback_mapping, check_status_template, check_status_config) |
| `payment_transactions` | payment | one row per payment attempt (includes `raw_request`, `raw_response`, `next_check_status_at`, `last_check_status_at`, `check_retry_count`) |
| `app_releases` | marketplace | mobile version catalog; optional `support_id` FK to `app_support` |
| `app_check_logs` | marketplace | audit of every `checkUpdate` hit |
| `app_support` | marketplace | versioned rich-text help/support JSON per app |
| `shedlock` | shedlock lib | distributed lock rows for @SchedulerLock |

---

## 3. In-process event pipeline

Two coexisting styles:

### 3.1 Spring events (in-process typed)

Classic `@EventListener public void on(FooEvent event)` style. Used when the publisher and
consumer are in the same module or have a tight relationship.

Config in `utilities/.../AsynchronousSpringEventsConfig.java` replaces the default
`SimpleApplicationEventMulticaster` with one backed by a virtual-thread executor:

```java
SimpleApplicationEventMulticaster mc = new SimpleApplicationEventMulticaster();
ThreadPoolTaskScheduler sched = new ThreadPoolTaskScheduler();
sched.setThreadFactory(Thread.ofVirtual().factory());
mc.setTaskExecutor(sched);
```

Every Spring event therefore dispatches on a fresh virtual thread — handlers DO NOT block the
publisher. An exception on a listener does NOT propagate back to the publisher's transaction.

**`@TransactionalEventListener(AFTER_COMMIT)`** is used when the handler needs to see the
state written by the publisher. The publisher's `@Transactional` scope ends, commits, and
only then does the event fire. Handlers that touch lazy relations (`UserSession`,
`VehicleType`) MUST be `@TransactionalEventListener` + their own `@Transactional` + usually
`Hibernate.initialize(lazyProxy)` to force the proxy inside the new session.

### 3.2 DomainEvent (transport-agnostic envelope)

For events that cross module boundaries (or will someday cross process boundaries), we use
`utilities/.../DomainEvent<T>`:

```java
public record DomainEvent<T>(
    String id,              // UUID
    String type,            // "parking.ops.balance", "integration.call.result", ...
    String source,          // module name
    Instant time,
    String subject,         // aggregate id (parkingLogId, txnId, ...)
    String correlationId,
    String traceparent,
    String datacontenttype, // always "application/json"
    T data,                 // typed payload
    Map<String, String> extensions
) {}
```

Field names deliberately match CloudEvents v1.0 so adding a Kafka/CloudEvents exporter later
is a wiring change, not a re-serialization.

**Publishing** uses `DomainEventPublisher.publish(DomainEvent.of(type, source, subject, data))`.

**Consuming** has two shapes:

- **In-process generic listener**: anywhere with `@EventListener public void on(DomainEvent<FooPayload> e)` — Spring resolves the generic correctly.
- **Opt-in explicit handler**: implement `DomainEventHandler<T>` + declare `acceptedTypes()` (glob patterns like `"parking.ops.*"`, `"notification.**"`) + `payloadType()`. Register as a bean; `DomainEventRouter` picks it up at startup. This path is what we use for cross-module bridges because it survives a future shift to an out-of-process transport.

Glob matcher supports `*` (one dotted segment) and `**` (any number of segments).

### 3.3 Known event types in the system

| type | emitter | payload | consumed by |
|---|---|---|---|
| `notification.requested` | `NotificationUtil` (any module) | `NotificationRequest` | `NotificationRequestListener` (fan-out + persist + dispatch) |
| `integration.call.requested` | `IntegrationUtilImpl.invokeAsync` | `IntegrationCallRequest` | `IntegrationCallRequestListener` (runs executor, publishes result) |
| `integration.call.result` | `IntegrationCallRequestListener` + sync path | `IntegrationCallResult` | `PaymentResultListener`, `ParkingIntegrationResultBridge`, `VehicleContactResultListener` |
| `parking.ops.balance` | `ParkingIntegrationResultBridge` | `ParkingBalanceFetchedEvent` | `ParkingBalanceListener` |
| `parking.ops.billing` | `ParkingIntegrationResultBridge` | `ParkingBillingRecordedEvent` | `ParkingBillingListener` |
| `parking.ops.subscription` | `ParkingIntegrationResultBridge` | `ParkingSubscriptionFetchedEvent` | `ParkingSubscriptionListener` (stamps `subscription` JSON + `subscription_fetched_at` on the log) |
| `payment.request.processed` | `PaymentResultPublisher` | `PaymentRequested` (current `PaymentTransaction` + mapped response) | `PostSettleDebtRecheckEnqueuer` (on SUCCESS with a `parkingLogId`, queues a dues-refresh 40–60s out) |

And a few **Spring-event-only** types used inside parking_operations:

- `ParkInInitiatedEvent` → multiple bridges (balance fetch, **subscription inquiry**, contact fetch, SMS notify, tariff assignment, FCM push)
- `ParkOutInitiatedEvent` → `ChargeCalculationListener`
- `ChargeCalculatedEvent` → `ParkOutBillingBridge`, `VehicleContactFetchBridge`, `VehicleOwnerNotifyBridge`
- `InspectionCreatedEvent` → `InspectionNotificationBridge` (FCM push)
- `InspectionTimedOutEvent`, `InspectionActionedEvent`, `InspectionArchivedEvent` → bookkeeping
- `DuplicateActiveParkDetectedEvent` → `DuplicateParkVerificationListener`
- `TariffAssignedEvent`, `ParkingLogArchivedEvent` → auxiliary

---

## 4. Integration template system

The heart of the "declarative HTTP integration" approach lives in the `integrations` module.

### 4.1 The template row

`integration_templates` is the canonical description of one upstream endpoint:

| column | type | purpose |
|---|---|---|
| `name` | varchar(120) unique | stable id used by callers |
| `method` | varchar(16) | POST / GET / … |
| `url_template` | varchar(1000) | includes `${placeholders}` |
| `headers` | JSON | map of header → value (with placeholders) |
| `body_content_type` | varchar(120) | `application/json`, `text/plain`, `application/x-www-form-urlencoded` |
| `body_template` | JSON | tree or scalar; textual with placeholders |
| `auth_provider_name` | varchar(120) | FK-ish reference to `auth_providers.name`; nullable |
| `timeout_ms` | bigint | per-attempt client timeout |
| `retry` | JSON | `{ maxAttempts, initialBackoffMs, backoffMultiplier, maxBackoffMs, retryableStatusCodes[], retryOnIoError }` |
| `success_criteria` | JSON | `{ expectedStatus[], bodyConditions[{path, op, value}] }` |
| `response_mapping` | JSON | `{ "ourKey": "$.json.path" }` — applied to the response body on success |
| `error_mapping` | JSON | `[{path, value, code, message, permanent}]` — matched against the response body on failure |
| `redact_keys` | JSON | string[] — keys to redact in request/response bodies before logging |
| `enabled` | boolean | off → `invokeSync` returns `TEMPLATE_UNAVAILABLE` |

### 4.2 Executor flow (`IntegrationCallExecutor.execute`)

```
render(url, context)
render(headers, context)
render(body, context)  // if JSON object/array → serialize; if text node + text/plain → send raw
apply(authProvider)    // appends Authorization headers etc.

for attempt in 1..retry.maxAttempts:
    try:
        resp = HTTP(method, url, headers, body, timeout)
        statusCode = resp.status
        willRetry = statusCode in retry.retryableStatusCodes AND attempt < max
        if not willRetry: break
        sleep(retry.backoff(attempt))
    catch IO-or-other:
        willRetry = retry.retryOnIoError AND attempt < max
        if not willRetry: break
        sleep(...)

success = SuccessClassifier.isSuccess(statusCode, responseBody, success_criteria)
mapped = success ? ResponseMapper.apply(responseBody, response_mapping) : {}
error  = success ? null : ErrorMapper.map(statusCode, responseBody, error_mapping, rawError)

persistAudit(integration_call_logs)  // always, redacted + truncated to 8000 chars
return IntegrationCallResult(success, permanent, statusCode, body, mapped, errorCode, errorMessage, ...)
```

**Important**: `integration_call_logs` is **insert-only**. One row per `execute()` call, written
after the retry loop ends. No UPDATEs anywhere. If this becomes a volume problem, the short list of levers is:
- shorten `request_body` / `response_body` truncation
- enable sampling (not currently in code; would go here)
- drain to `_arch` more frequently

### 4.3 Two entry points

- `IntegrationUtil.invokeSync(templateName, context, correlationId)` — blocks the caller until done. Response matters NOW (OTP flows, balance checks).
- `IntegrationUtil.invokeAsync(templateName, context, correlationId)` — publishes `integration.call.requested` and returns immediately. `IntegrationCallRequestListener` runs the executor on a virtual thread and emits `integration.call.result` for consumers.

### 4.4 Catalog of seeded templates

Defined in seeders across modules:

| Template | Where defined | Method | Purpose |
|---|---|---|---|
| `misic-manual-payment` | `payment/PaymentDefaultsSeeder` | POST | CASH payment to KVCS |
| `misic-momo-initiate-payment` | `payment/PaymentDefaultsSeeder` | POST | MTN/Airtel initiate |
| `misic-payment-recon` | `payment/PaymentDefaultsSeeder` | POST | List of confirmed payments by `(userId, date range)` |
| `misic-payment-check-status` | `payment/PaymentDefaultsSeeder` | POST | Same endpoint filtered by `paymentRef` — **disabled by default** |
| `misic-get-vehicle-debt` | `parking_operations/ParkingIntegrationTemplatesSeeder` | POST | Plain-text POST of plate; response is a raw numeric string |
| `misic-record-parking-billing` | `parking_operations/ParkingIntegrationTemplatesSeeder` | POST | Ticket load to KVCS; code 100 = ok, 101 = idempotent dup |
| `misic-get-vehicle-contact` | `parking_operations/ParkingIntegrationTemplatesSeeder` | POST | Plate → owner contact array |
| `misic-subscription-inquiry` | `parking_operations/ParkingIntegrationTemplatesSeeder` | GET | Plate → active-subscription record (fired on park-in in parallel with debt) |
| `misic-send-sms` | `notification/NotificationIntegrationTemplatesSeeder` | POST | SMS gateway |

---

## 5. Notification pipeline

### 5.1 Lifecycle

```
NotificationUtil.sendTemplated(templateName, destination, userId, values)
  → publishes DomainEvent<NotificationRequest>(type="notification.requested")
     → NotificationRequestListener (handler)
        → loads NotificationTemplate
        → renders subject + body + metadata (${key} string-replace)
        → fans out: one notification_messages row per kind in template.kinds[]
        → calls NotificationDispatcher.deliver(row) for each
           → picks a NotificationSender from NotificationRegistry round-robin
           → attempts each sender in the pool on failure (cross-provider failover)
           → stampSuccess OR stampFailure
```

### 5.2 Kinds + senders

| Kind | Sender | Notes |
|---|---|---|
| `EMAIL` | `EmailNotificationSender` | log-only in v1 (swap to `JavaMailSender` backed when SMTP is wired) |
| `FIREBASE` | `FirebaseNotificationSender` | real Admin SDK; one `FirebaseApp` per provider |
| `KAFKA` | `KafkaNotificationSender` | log-only in v1 |
| `SMS` | `SmsNotificationSender` | delegates to `IntegrationUtil.invokeSync(misic-send-sms)` |

**Provider rows live in `notification_providers`**. One row per sender instance. Pool is
rebuilt by `NotificationProviderLoader` at startup and on a refresh tick (per
`NotificationProviderRefreshScheduler`). Multiple rows of the same kind participate in a
round-robin pool.

### 5.3 Retry + archive

- `NotificationRetryScheduler` ticks every `NOTIFICATION_RETRY_SCHEDULER_DELAY_MS` (60 s default); picks PENDING rows with `attempt_count < max`, re-dispatches.
- Max attempts: `NOTIFICATION_RETRY_MAX_ATTEMPTS` (12 default). Hitting max → `EXHAUSTED`.
- A sender returning `permanent=true` → row flips to `FAILED` immediately (no more retries).
- **No-provider-for-this-kind** → `FAILED` immediately (not transient — no amount of retrying creates a provider; operator must add one).
- Firebase ambiguous errors ("Not in GZIP format", etc.) → treated as **fire-and-forget success** (DELIVERED, logged at WARN). In practice FCM accepted the POST and the SDK just choked on the response.
- `NotificationArchiveScheduler` drains DELIVERED + EXHAUSTED rows older than `NOTIFICATION_ARCHIVE_OLDER_THAN_MINUTES` into `notification_messages_arch` on cron.

### 5.4 Template conventions

- Placeholders: `${fieldName}` in subject, body, and metadata-tree string values.
- SMS templates use language-prefixed naming: `RW_CAR_IN_ACTION`, `FR_CAR_OUT_ACTION`. The `VehicleOwnerNotifyBridge` resolves `<LANG>_<BASE>` from the owner contact row and config-driven base name.
- FCM metadata shape: `{priority: HIGH|NORMAL, ttl: "86400s", data: { key: "${placeholder}" }}` — `data` map lands on the Android `data` payload for deep linking.
- **`data.type` discriminator**: every FCM template carries `data.type` ∈ `{INSPECTION_CALL, PARK_IN_CONFIRMATION, PARK_OUT_COMPLETED, SESSION_LOGGED_OUT}` so the mobile router switches on it directly rather than parsing the title. `NotificationTemplateSeeder.backfillFcmDataType` back-fills older DB rows on boot via `JSON_SET(metadata, '$.data.type', ?)` — idempotent, only touches rows missing the key.

---

## 6. Payment pipeline

### 6.1 Models

- `PaymentMethod` — business variant (CASH_FIELD, MOMO_MTN, MOMO_AIRTEL). Holds `form_config` (what the client sends), `integration_template` (which endpoint), `response_mapping` (what to extract), `callback_mapping` (classifier for `/payment/callback/{ref}`), `check_status_template` + `check_status_config`.
- `PaymentTransaction` — one row per attempt. Status progression: `PENDING` → `PENDING_UPSTREAM` → terminal `SUCCESS` or `FAILED`. Carries `raw_request`, `raw_response`, `mapped_response`, `next_check_status_at`, `check_retry_count`, etc.

### 6.2 Correlation convention (post-refactor)

| Scenario | upstream `paymentRef` | upstream `id` (CASH) / `destChargeId` (MOMO) |
|---|---|---|
| Parking-log CASH | `ParkingLog.id` | `PaymentTransaction.id` |
| Parking-log MOMO | `PaymentTransaction.id` | `ParkingLog.id` (upstream `destChargeId`) |
| Field-only CASH | `PaymentTransaction.id` | `PaymentTransaction.id` |
| Field-only MOMO | `PaymentTransaction.id` | `PaymentTransaction.id` (upstream `destChargeId`) |

Implementation:
- `AutoGenerator.TXN_ID` returns the pre-generated transaction id (pinned in `PaymentInitiator` before calling the resolver).
- `ValueSource.FORM_OR_AUTO` resolves from a form field first, falls back to the generator. The form field inspected is `parkingLogId`.
- The mobile sends `parkingLogId` in the form when the payment is tied to a parking log; omits it for ad-hoc field collection.

### 6.3 Lifecycle

```
POST /payment/transaction   // body = { methodName, form } — no `mode` field
  → PaymentInitiator.initiate
     → require valid session (from X-Device-Id-pinned JWT)
     → validate form against form_config (visible FORM fields only)
     → pre-generate txnId
     → resolve context (FORM + TOKEN from session + STATIC + AUTO + FORM_OR_AUTO)
     → INSERT PaymentTransaction (id = pre-generated txnId, status=PENDING)
     → method.integrationTemplate == null → status=SUCCESS, return (internal-only methods)
     → dispatch = method.kind == CASH ? SYNC : ASYNC
         SYNC   → integration.invokeSync → applyResult inline, return terminal state
         ASYNC  → integration.invokeAsync, return status=PENDING
  → applyResult(txn, integrationCallResult, method)
     → updates raw_request, raw_response, mapped_response
     → if statusHint == "301" → PENDING_UPSTREAM, schedule next_check_status_at
     → else success/failed per integration_call_result.success

[async callback path]
POST /payment/callback/{txnId}
  → CallbackClassifier.classify(method.callback_mapping, statusCode, message)
  → applyResult → terminal

[async check-status path — disabled today]
PaymentStatusCheckScheduler.tick (ShedLock'd)
  → finds PENDING_UPSTREAM rows where next_check_status_at <= now
  → checks template.enabled → skips silently if off
  → invokeSync(method.checkStatusTemplate, {paymentRef, startDateTime, endDateTime, upstreamRef?})
  → applyResult; if still pending → exponential backoff; else terminal + publish
  → exhaustion (12 retries) → FAILED with CHECK_STATUS_EXHAUSTED
```

### 6.4 Form config value sources

| Source | Resolution |
|---|---|
| `FORM` | `submittedForm.get(fieldName)` — validated (regex, length, required, type) |
| `TOKEN` | from `SessionLite` by path (`userId`, `phoneNumber`, `names`, `sessionId`, `roleId`, `roleName`, `firebaseToken`, `active`) |
| `STATIC` | literal value from the form field definition |
| `AUTO` | per-call generator: `UUID`, `NOW_ISO`, `NOW_EPOCH_SECONDS`, `NOW_UPSTREAM_DATETIME` (`yyyy-MM-dd HH:mm:ss`), `TXN_ID` |
| `FORM_OR_AUTO` | `path` field from the form if present/non-blank, else fall through to `generator` |

### 6.5 Reconciliation

Two templates hit `/payments/paymentTransactions`:

- `misic-payment-recon` — filter by `(startDateTime, endDateTime, createdByUserId)`. Powers `GET /payment/chargeTransactions`. A future `PaymentReconciliationScheduler` will batch-reconcile PENDING_UPSTREAM rows via this.
- `misic-payment-check-status` — filter by `(startDateTime, endDateTime, paymentRef)`. Attached to MOMO methods but **disabled by default**. `PaymentStatusCheckScheduler` already skips when disabled (short-circuits before incrementing retries). To activate: `UPDATE integration_templates SET enabled=TRUE WHERE name='misic-payment-check-status';`.

### 6.6 Dashboard + filters

- `GET /payment/dashboard` — today's counters + breakdown by method + by status. Role 4 → scoped to self. Other roles → system-wide.
- `POST /payment/transaction/filter` — today's transactions (`createdDate >= start-of-today`). Role 4 scoping injected server-side.
- `POST /payment/transaction/archive/filter` — same, for older rows.

### 6.7 Balance + charge list (field worker tooling)

- `GET /payment/checkBalance?type=vehicle&account={plate}` — sync; calls `misic-get-vehicle-debt`; returns `{type, account, balance, checkedAt}` where **`balance` is signed** (negative = debt, positive = credit, zero = clean). Type is an enum so new kinds (bank, wallet, aggregator) plug in on the service side without reshaping the API.
- `GET /payment/chargeTransactions` — pass-through to `misic-payment-recon`. Default date window: yesterday 00:00 → today 23:59:59. Role-4 forced to self. Mobile uses this for the "confirmed from ledger" view that complements our local-view dashboard.

### 6.7b Payment idempotency (clientReference dedup)

Every `POST /payment/transaction` requires a `clientReference` field — a UUID the mobile
generates **once per intent** and reuses on every retry of that intent. The initiator
dedupes on the composite `(userId, methodName, clientReference)`:

- Unique → create the transaction, carry on.
- Already seen → **409 `PAYMENT_DUPLICATE_REQUEST`** with the existing `payment.id` in
  the message. The mobile loads the prior row via `GET /payment/transaction/{id}`
  instead of retrying.

The check runs BEFORE form validation + context resolution + the upstream call so a
double-tap costs one DB lookup — no wasted upstream traffic, no duplicate PIN prompts to
MoMo subscribers, no accidental double CASH debits. The dedup lookup is backed by
`ix_payment_transactions_dedup` on `(user_id, method_name, client_reference)`.

Different tuples → different intents → not deduped: re-using the same `clientReference`
with a *different* method is allowed (it's a legitimately different payment, e.g. CASH
after a MoMo PIN failed and the operator switched channel).

Missing / blank `clientReference` → `400 PAYMENT_CLIENT_REFERENCE_REQUIRED` (framework
validation). This is a hard requirement, not optional, so neither we nor the mobile can
ever accidentally skip the guard.

### 6.8 Payment-cap enforcement (prepayment flag)

`PaymentProperties.prepaymentEnabled` (env: `PAYMENT_PREPAYMENT_ENABLED`, default `false`)
guards against over-payment. `PaymentInitiator.enforcePaymentCap` runs after context
resolution and before persisting the transaction, in two phases:

**Phase 1 — basic sanity (always runs, regardless of the flag).**
`amount` must be a positive number; `null`, zero, or negative input rejects with
`PAYMENT_AMOUNT_INVALID`. This is a schema invariant, not a cap decision, so flipping
`prepayment-enabled=true` does **not** open a backdoor for zero / negative payments.

**Phase 2 — cap check (only when the flag is `false`).**
When `prepaymentEnabled=true` the method returns early after Phase 1 and any positive
amount is accepted. When `false` (production default):

- **Parking-log flow** (form carries `parkingLogId`): loads the `ParkingLog`, reads its
  computed `payableAmount` getter (`max(0, parkingCharges - existingBalance)`), rejects
  `amount > payableAmount` with `PAYMENT_OVERPAYMENT_NOT_ALLOWED`.
- **Casual flow** (no `parkingLogId`): calls `BalanceCheckService` synchronously for the
  plate on `destinationRef`. Reads the signed upstream balance:
  - negative (debt) → `amount ≤ |balance|` or rejected with `PAYMENT_OVERPAYMENT_NOT_ALLOWED`;
  - zero / positive (clean / credit) → rejected with the same code.

Upstream debt lookup failures are pessimistic — the guard refuses with
`PAYMENT_DUES_UNAVAILABLE` rather than fall back to permissive. The caller retries when
upstream recovers.

The `payableAmount` field itself is a `@Transient` computed getter on `ParkingLog` (not
persisted; recomputed on each serialisation). The sign-preserving change on
`existingBalance` + this getter are the two moving parts that make the whole scheme work.

**Verification matrix** (live-tested against the real upstream):

| Scenario | flag `false` | flag `true` |
|---|---|---|
| Casual over-dues amount | `PAYMENT_OVERPAYMENT_NOT_ALLOWED` | success (reaches upstream) |
| Parking-log over-`payableAmount` | `PAYMENT_OVERPAYMENT_NOT_ALLOWED` | success |
| Casual with positive balance (credit) | `PAYMENT_OVERPAYMENT_NOT_ALLOWED` | success |
| `amount = 0` | `PAYMENT_AMOUNT_INVALID` | `PAYMENT_AMOUNT_INVALID` |
| Upstream dues service down | `PAYMENT_DUES_UNAVAILABLE` | success (guard skipped entirely) |

### 6.9 Post-settle dues refresh

When a `PaymentTransaction` flips to SUCCESS and is tied to a parking log, the vehicle's
upstream debt has just dropped — but `parking_logs.existing_balance` still reflects the pre-
payment number. Rather than racing a synchronous re-fetch inline (would hold DB + HTTP during
user-facing settlement), we schedule a one-shot async refresh.

Shape:

1. `PostSettleDebtRecheckEnqueuer` subscribes to `payment.request.processed`. On SUCCESS, it
   reads `payment_transactions.request_context.parkingLogId` (keeping the `payment-util`
   event stable) and upserts a `pending_debt_recheck` row with `due_at = now + random(40-60s)`.
   Dedup is on `parking_log_id` — rapid repeat payments move the window forward rather than
   stack rows.
2. `PostSettleDebtRecheckScheduler` ticks every 10s under ShedLock. Each due row:
   loads the log, drops the row if the log isn't ONGOING, otherwise re-fires
   `misic-get-vehicle-debt` with `correlationId = parkingLogId`. The existing balance bridge
   + `ParkingBalanceListener` write the result back — no new wiring beyond the trigger.
3. Fire-and-forget: one attempt by default; failures are logged + the row is dropped (so a
   permanently dead upstream doesn't accumulate rows).

Env-gated by `PAYMENT_POST_SETTLE_RECHECK_ENABLED`; the enqueuer + scheduler disappear from
the context when off. Casual payments (no `parkingLogId` on the request_context) are skipped
entirely.

Durability note: we chose a DB-backed outbox over `TaskScheduler.schedule` because an
in-process timer loses its scheduled firings on restart. One extra `pending_debt_recheck`
table buys us "survives rolling deploys".

---

## 7. Parking operations

### 7.1 Park-in flow

```
POST /parking/park-in   // body = { vehicleNumberPlate, vehicleType?, countryCode? }
                       //   — NO parkInSessionId; session resolved from bearer token's sid
  → validate plate against PlatePattern for countryCode
  → resolve vehicleType: request.vehicleType ?: parking_defaults.defaultVehicleTypeName
    (future: BACKEND_PROVIDED mode ignores request.vehicleType in favour of an upstream lookup)
  → ONGOING existing? → status=VERIFICATION_REQUIRED; emit DuplicateActiveParkDetectedEvent
  → else → status=ONGOING, stamp next_inspection_due (+30 min configurable)
  → INSERT parking_logs, stamp createdBy = session.userId
  → publish ParkInInitiatedEvent

AFTER_COMMIT:
  → TariffAssignmentListener                    → find Tariff by vehicleType, attach
  → ParkInBalanceBridge (@TxEventListener)      → invokeAsync misic-get-vehicle-debt
  → ParkInSubscriptionBridge (@TxEventListener) → invokeAsync misic-subscription-inquiry
  → VehicleContactFetchBridge                   → invokeAsync misic-get-vehicle-contact
  → VehicleOwnerNotifyBridge                    → read vehicle_owner_contacts; SMS if MSISDN
  → InspectionNotificationBridge (eventually)   → FCM push for first inspection
```

Subscription-aware payable: `ParkingLog.getPayableAmount()` short-circuits to **0** when the
stored `subscription` JSON passes `hasActiveSubscription()` (plate match + `status == "ACTIVE"`
+ `expirationTime >= now()`). We recompute on every read — expired subscriptions naturally
flip to non-active without re-fetching. The park-out billing side (`misic-record-parking-billing`)
is deliberately **not** short-circuited today; charges still get posted upstream. `PaymentInitiator`
refuses settlement attempts on subscribed logs with `PAYMENT_SUBSCRIPTION_ACTIVE`.

### 7.2 Park-out flow

```
PATCH /parking/{parkingLogId}/park-out   // no body; session from bearer token
  → validate role-4 ownership (only park-out logs you parked-in)
  → load parking log via writeRepo (so lazy Tariff can init in this TX)
  → stamp parkOutTime, status=COMPLETED, updatedBy
  → chargeCalculator.applyIfMissing(pl)  // SYNCHRONOUS — stamps parkUnitSpent, parkingCharges, parkingChargeId
  → save, publish ParkOutInitiatedEvent + ChargeCalculatedEvent, return enriched entity

AFTER_COMMIT (downstream fan-out):
  → ChargeCalculationListener        → SAFETY NET for recon + inspection-resolution paths;
                                        short-circuits when parkingChargeId already set
  → ParkOutBillingBridge             → invokeAsync misic-record-parking-billing
  → VehicleContactFetchBridge        → refresh owner contact
  → VehicleOwnerNotifyBridge         → SMS park-out receipt
```

The response carries the fully enriched entity (parkUnitSpent / parkingCharges /
parkingChargeId already present). The `ChargeCalculator` component holds the shared
compute logic — `applyIfMissing` is idempotent so re-entry from the recon scheduler or
the inspection-resolution path is safe.

### 7.3 Inspection flow

- `InspectionDueScheduler` runs every 30 s; picks ONGOING parking_logs with `next_inspection_due <= now`.
- For each: INSERT `parking_inspection_calls` with `inspection_due = now + 5 min`, publish `InspectionCreatedEvent`.
- `InspectionNotificationBridge` sends FCM push (`INSPECTION_CALL` template) carrying `data.type=INSPECTION_CALL` + `event_id` + `parking_log_id` + `vehicle_plate`.
- User responds via one unified endpoint: `PATCH /api/v1/parkingManager/inspection?id={inspectionId}&isInParking=true|false` (no body). The controller routes to `stillInParking` (true) or `outOfParking` (false).
- Or `InspectionTimeoutScheduler` catches rows past their `inspection_due` with no response → `TIMED_OUT` → `InspectionTimeoutListener` treats it as "out of parking" and auto-closes the log.

### 7.3b Park-in idempotency (same-user double-tap)

Before the cross-user duplicate-plate check (§7.4) runs, `ParkingLogServiceImpl.parkIn`
looks for an ONGOING row that matches **both** the plate AND the current conductor's
userId (`createdBy`):

```java
findFirstByVehicleNumberPlateAndCreatedByAndStatusOrderByParkInTimeDesc(plate, createdBy, ONGOING)
```

If present → `409 PARKING_LOG_ALREADY_ACTIVE`. The response carries the existing log id
in the message so the mobile can load that row instead of retrying. This blocks the
double-tap scenario cleanly without polluting the DB with spurious `VERIFICATION_REQUIRED`
rows or firing verification inspections against the user's own freshly-parked vehicle.

Cross-user duplicates (a different conductor trying to park a vehicle already parked by
someone else) are *not* affected — they still fall into the verification flow below.

### 7.4 Duplicate-park verification

When a park-in finds an existing ONGOING log for the plate under a different user:
1. New log inserted as `VERIFICATION_REQUIRED`.
2. `DuplicateParkVerificationListener` creates a VERIFICATION inspection on the OLD log.
3. The old user's phone gets an inspection prompt.
4. If old user says "still in parking" → new VERIFICATION_REQUIRED row is archived; old stays ONGOING.
5. If old user says "out of parking" OR times out → old row gets a synthetic park-out; new row flips to ONGOING.

### 7.5 Billing retry

- `BillingRetryScheduler` runs 30 min before archive (`0 30 1 * * *` default).
- Finds COMPLETED logs with `billing_recorded = false AND parkingChargeId IS NOT NULL AND parkOutTime <= now - 10 min`.
- Re-invokes `misic-record-parking-billing` as a last-chance retry before the archive scheduler moves them.

### 7.6 Owner contact cache

- `vehicle_owner_contacts`: one row per plate; `addresses` is the raw JSON array from `misic-get-vehicle-contact`.
- Refreshed on every park-in AND park-out.
- `VehicleContactResultListener` only writes when the upstream returned a **non-empty** array. Empty responses leave the previous row intact — the cache doesn't lose data when the upstream temporarily returns nothing.
- `VehicleOwnerNotifyBridge` reads from this cache; if no row or first address isn't MSISDN → skip SMS silently.

### 7.7 End-of-day archive

- `EndOfDayArchiveScheduler` at `0 0 2 * * *` (configurable).
- Moves COMPLETED parking_logs + closed inspections older than N days (`parking-operations.archive.parking-log-age-days`, `.inspection-age-days`) into their `_arch` mirrors.
- `BillingRetryScheduler` runs 30 min before so last-chance billing attempts don't miss the archive.

---

## 8. Identity

### 8.1 Session model

`user_sessions` rows store:
- `id` (session id) + the full JWT shape under `session_tokens` JSON
- `user_id`, `username`
- `role` JSON (from upstream MISIC legacy)
- `profile` JSON (`phoneNumber`, `names`)
- `deployment` JSON (`zone.{id,name}`, `location.{id,name}`)
- `device` JSON (`id`, `appVersion`, `deviceOs`)
- `firebase_token` (write-only on API surface; used by FCM dispatchers)
- `session_starts`, `session_ends`, `is_active`, `session_secret`

### 8.2 Authentication

- `AuthenticationService.authenticate` delegates to the legacy MISIC auth upstream (two URLs configured via `INTEGRATIONS_MISICLEGACY_AUTHENTICATE_URL` + `INTEGRATIONS_MISICLEGACY_FIELD_AGENT_URL_TEMPLATE`).
- Legacy returns identity + zone + role. We build a session row and mint a JWT (HS256) with the full claim block under the `profile`, `role`, `deployment`, `supervisor` keys.
- Access token TTL: `IDENTITY_AUTH_ACCESS_TOKEN_TTL_MINUTES` (30 min default).
- Refresh token: random UUID stored in `session_tokens.refreshToken`. TTL: `IDENTITY_AUTH_REFRESH_TOKEN_TTL_MINUTES` (30 days).

### 8.3 Token validation (interceptor)

`TokenValidationInterceptor` (MVC interceptor) runs before any `@RequiresValidToken` handler:
1. Parse `Authorization: Bearer <jwt>`, validate signature (`IDENTITY_JWT_SERVER_KEY`) + exp claim.
2. Extract `sid` claim → look up the session.
3. Match the session's device id against `X-Device-Id` header → `DEVICE_MISMATCH` on fail.
4. Stash `sid` in `request.setAttribute(ATTR_SESSION_ID)` so handlers can grab it without re-parsing.

### 8.4 IdentityUtil (cross-module interface)

```java
public interface IdentityUtil {
    Optional<SessionLite> findSession(String sessionId);
    Optional<String> findFirebaseToken(String sessionId);
}
```

`SessionLite` is a JVM-local projection (not serialised over an API). Carries userId, roleId,
roleName, names, phoneNumber, active, firebaseToken. **Firebase token is included here** because
only in-JVM callers (notification pipeline) need it; it never leaves the process.

### 8.5 `@Lazy` circular-dependency trap

MVC auto-config → beans that implement `HandlerInterceptor` → `TokenValidationInterceptor` →
services that implement business logic. If a service holding `IdentityUtil` is pulled into the
interceptor's dependency tree, we get a circular bean dependency with the webmvc config.

**Fix**: inject the service into the interceptor with `@Lazy`. Don't enable
`allow-circular-references`. See `feedback_webmvc_interceptor_cycle.md` in the dev's memory.

---

## 9. Scheduler map

Every scheduler in the system, what it does, and how often.

| Scheduler | Default schedule | Purpose | Lock |
|---|---|---|---|
| `InspectionDueScheduler` | fixedDelay 30 s | Create inspections for ONGOING logs past `next_inspection_due` | `InspectionDueScheduler.tick` |
| `InspectionTimeoutScheduler` | fixedDelay 60 s | Timeout-close inspections past their `inspection_due` | `InspectionTimeoutScheduler.tick` |
| `ParkOutReconScheduler` | fixedDelay 5 min | Backfill charges for COMPLETED logs with missing `parking_charges` | `ParkOutReconScheduler.reconcile` |
| `EndOfDayArchiveScheduler` | cron `0 0 2 * * *` | Move closed logs + inspections to arch tables | `EndOfDayArchiveScheduler.runArchive` |
| `BillingRetryScheduler` | cron `0 30 1 * * *` | Retry failed billing one last time before archive | `BillingRetryScheduler.runRetry` |
| `ParkingDefaultsHealthScheduler` | cron `0 15 2 * * *` | Re-seed canonical vehicle_types / tariffs / parking_defaults if deleted | `ParkingDefaultsHealthScheduler.check` |
| `PaymentStatusCheckScheduler` | fixedDelay 30 s (via `payment.status-check.scheduler-fixed-delay-ms`) | Poll check-status template for PENDING_UPSTREAM MoMo rows. Skips silently if template disabled. | `PaymentStatusCheckScheduler.tick` |
| `NotificationRetryScheduler` | fixedDelay 60 s | Retry PENDING notification_messages | (no shedlock — per-instance idempotent) |
| `NotificationArchiveScheduler` | cron `0 0 2 * * *` | Move DELIVERED/EXHAUSTED notification_messages older than N min to arch | `NotificationArchiveScheduler.run` |
| `NotificationProviderRefreshScheduler` | fixedDelay 3 s (`NOTIFICATION_REFRESH_INTERVAL_MS`) | Rebuild NotificationRegistry pool from `notification_providers` | (none; local cache swap) |

ShedLock is backed by the `shedlock` table and the global `LockProvider` bean defined in
`parking_operations/config/SchedulingConfig.java`. One lock bean, all cron-locked schedulers
across modules share it.

---

## 10. Configuration surface

### 10.1 Env variables of interest

`dev.env` in the repo root. These are the most impactful knobs:

```
# Server
APPLICATION_SERVER_PORT=9099
APPLICATION_SERVICE_CONTEXT=/parkingManager
MANAGEMENT_SERVER_PORT=9199
REQUEST_BASE_DATA=X-Service-Authorization,Authorization,x-channel,x-app-version,x-api-version

# DB (two datasources, can diverge for prod)
WRITE_SPRING_DATASOURCE_URL=jdbc:mariadb://localhost:3307/parking_db
READ_SPRING_DATASOURCE_URL=jdbc:mariadb://localhost:3307/parking_db
# JPA auto-DDL on; prod should use `validate` + managed migrations
SPRING_JPA_HIBERNATE_DDL_AUTO=update

# Upstream MISIC legacy
INTEGRATIONS_MISICLEGACY_AUTHENTICATE_URL=http://.../UserManagementService/user/Authenticate
INTEGRATIONS_MISICLEGACY_FIELD_AGENT_URL_TEMPLATE=http://.../newFieldAgentByMsisdn/%s

# Identity
IDENTITY_AUTH_ALLOWED_ROLE_IDS=4
IDENTITY_AUTH_ACCESS_TOKEN_TTL_MINUTES=30
IDENTITY_AUTH_REFRESH_TOKEN_TTL_MINUTES=43200
IDENTITY_JWT_SERVER_KEY=<rotate in prod>

# Notification pipeline
NOTIFICATION_REFRESH_INTERVAL_MS=3000
NOTIFICATION_RETRY_LOOKBACK_MINUTES=30
NOTIFICATION_RETRY_MAX_ATTEMPTS=12
NOTIFICATION_RETRY_SCHEDULER_DELAY_MS=60000
NOTIFICATION_RETRY_BATCH_SIZE=100
NOTIFICATION_ARCHIVE_CRON=0 0 2 * * *
NOTIFICATION_ARCHIVE_OLDER_THAN_MINUTES=60
NOTIFICATION_DISPATCH_API_ENABLED=true

# Parking owner-notify (SMS)
PARKING_CONTACT_PARK_IN_TEMPLATE=CAR_IN_ACTION
PARKING_CONTACT_PARK_OUT_TEMPLATE=CAR_OUT_ACTION
```

### 10.2 Module-level yaml

Each module ships a `src/main/resources/<module>.yaml` that the parent `application.yaml`
imports via `spring.config.import`. Rebind under the parent's prefix:

- `parking-operations.inspection.*` — interval, due window, batch size
- `parking-operations.verification.timeout-minutes`
- `parking-operations.archive.*` — age days, cron
- `parking-operations.billing.*` — upstream parking id, fallback brand, pre-archive retry
- `parking-operations.contact.*` — SMS templates, lang, kill switches
- `parking-operations.defaults.scheduler-cron` — health check cron

### 10.3 Operator-tunable at runtime (no deploy needed)

Rows that can be edited through CRUD controllers without a restart:
- `integration_templates` — flip enabled, change URL, retry, body shape
- `notification_templates` — subject/body/metadata/kinds
- `notification_providers` — add/remove senders; registry refreshes every 3 s
- `payment_methods` — form_config, response_mapping, callback_mapping, check_status_template/config
- `plate_patterns` — per-country regex arrays
- `tariffs` — rate changes
- `parking_defaults` — flip provenance, change default vehicle type
- `vehicle_owner_contacts` — don't touch, it's volatile

### 10.4 Boot-time migrations

Several seeders run `ALTER TABLE` / `UPDATE` on startup to keep older DBs in sync with newer
code. All idempotent. Current migrations:

- `NotificationIntegrationTemplatesSeeder.widenKindEnumForSms` — `ALTER TABLE ... MODIFY COLUMN kind enum(...,'SMS')`
- `NotificationTemplateSeeder.backfillFcmDataType` — `JSON_SET(metadata, '$.data.type', ?)` on the four FCM templates (INSPECTION_CALL / PARK_IN_CONFIRMATION / PARK_OUT_COMPLETED / SESSION_LOGGED_OUT) for older rows that lack the discriminator
- `ParkingIntegrationTemplatesSeeder.migrateWildcardContentType` — `UPDATE integration_templates SET body_content_type='text/plain' WHERE ... = '*/*'`
- `PaymentDefaultsSeeder.refreshManualPaymentContract` — rewrites success/response/error mappings on `misic-manual-payment`
- `PaymentDefaultsSeeder.refreshCashFormConfig` / `refreshMomoFormConfigs` — rewrites `form_config` to post-correlation-refactor shape
- `PaymentDefaultsSeeder.refreshMomoCheckStatusWiring` — attaches `misic-payment-check-status` + check-status config to MOMO methods
- `ParkingDefaultsSeeder.backfillIconIfMissing` — adds `config.icon` to vehicle_types that predate the SVG seeding

### 10.5 Boot-time seed sources

Idempotent on name / country-code; revive-soft-deleted when present.

- `ParkingDefaultsSeeder` — 9 vehicle types + 9 tariffs + singleton `parking_defaults` row
- `PlatePatternDefaultsSeeder` — country plate-pattern catalog (`RW` + `OTHER` sentinel). Rwanda ships with 6 regex formats (RAA000X, RA[A-Z]{2}\d{3,4}, GR, UN, CD, IT); `OTHER` has empty patterns and acts as a pass-through sentinel the mobile sends when a foreign plate should skip server-side validation.
- `PaymentDefaultsSeeder` — 4 integration templates (`misic-manual-payment`, `misic-momo-initiate-payment`, `misic-payment-recon`, `misic-payment-check-status`) + 3 payment methods (`CASH_FIELD`, `MOMO_MTN`, `MOMO_AIRTEL`)
- `ParkingIntegrationTemplatesSeeder` — `misic-get-vehicle-debt`, `misic-record-parking-billing`, `misic-get-vehicle-contact`
- `NotificationIntegrationTemplatesSeeder` — `misic-send-sms` template + `misic-sms-primary` provider row
- `NotificationTemplateSeeder` — 10 notification templates (4 FCM, 6 SMS variants for CAR_IN/OUT)

### 10.6 Framework-level public endpoints (no auth)

- `GET /api/v1/utilities/filterOperators` — static catalog from `FilterOperatorInfo.catalog()`. Returns `{name, label, valueShape, fieldShape}` per operator so the mobile filter-builder renders the right-hand-side input (NONE / SCALAR / LIST / PAIR) and validates the left-hand-side field shape (PLAIN dotted path vs `column.json.dot.path` for JSON_* operators). Lives in the application module (webmvc), not utilities (which has no web dep).
- `GET /api/v1/payment/config` — reads `PaymentProperties.prepaymentEnabled` and returns `{prepaymentEnabled}`. The mobile uses this at app start to decide whether to allow the user to type an amount above the computed cap. Public because the flag itself is non-sensitive and the mobile needs it before auth to shape the login-screen's "upcoming payment" preview.

---

## 11. Known operational concerns + how we've mitigated them

| Concern | Mitigation |
|---|---|
| Spring MVC interceptor ↔ service circular dependency | `@Lazy` on service injection into interceptor (see §8.5 + `feedback_webmvc_interceptor_cycle.md`) |
| MariaDB row-size overflow with two wide TEXT columns | `columnDefinition = "TEXT"` on raw I/O columns |
| MariaDB has no native JSON type | Hibernate's `@JdbcTypeCode(SqlTypes.JSON)` handles it; no `CAST AS JSON` anywhere |
| Soft-delete + unique name constraint collision | Seeders detect soft-deleted rows and revive via native UPDATE (not through `save()` which would try INSERT) |
| Hibernate `LazyInitializationException` in async event handlers | Bridges that touch lazy relations use `@TransactionalEventListener(AFTER_COMMIT)` + `@Transactional(readOnly)` + `Hibernate.initialize(lazyProxy)` |
| Virtual-thread multicaster + REQUIRES_NEW TX race | `@TransactionalEventListener(AFTER_COMMIT)` means the handler never sees state the publisher's TX hasn't flushed yet |
| FCM "Not in GZIP format" causing retry spam | Firebase sender treats ambiguous errors as fire-and-forget success (one attempt, DELIVERED, logged at WARN) |
| Check-status template left disabled but wired to methods | Scheduler short-circuits on disabled templates (no retry bump, no FAILED) |
| MySQL ENUM frozen at DDL-create time | Boot-time `ALTER TABLE ... MODIFY COLUMN kind enum(...)` migration |
| Upstream requires `yyyy-MM-dd HH:mm:ss` dates | `AutoGenerator.NOW_UPSTREAM_DATETIME` + form config switch |
| Upstream manual-payment 5-min dup window (code 106) | Error-mapping classifies 106 as permanent; client shows "wait and retry"; recon scheduler will pick up any legitimate payment eventually |
| Spring RestClient rejects outgoing `Content-Type: */*` | Executor serialises text-nodes as raw when content-type is `text/*`; templates use `text/plain` for upstreams that are lenient on input |
| `integration_call_logs` growth | Insert-only (no UPDATEs), nightly archive drain; levers available: truncation, sampling, faster archive |
| Role-4 scoping | Enforced in `PaymentTransactionAccessGuard` + `PaymentDashboardService`; filter clamp injected server-side, ownership check on single-row GETs |

---

## 12. Testing surface

- **Live smoke scripts** live under `/tmp/` during dev (`/tmp/smoke_full.sh` is the main one). They exercise auth → park-in/out → CASH + MoMo payment → dashboard → logout → re-auth.
- **MariaDB** via Docker on `localhost:3307`; credentials in `dev.env`.
- **Upstream** (MISIC legacy) is real — tests hit the actual KVCS services; they can rate-limit (code 106 dup window for manual payments within 5 min).
- **Firebase** provider rows are live; running the full smoke will deliver real pushes. Use a disposable FCM token during dev.
- **SMS** provider is live; smoke runs send real SMS. Toggle off via `UPDATE notification_providers SET enabled=FALSE WHERE kind='SMS'` or `parking-operations.contact.notify-on-park-in/-out=false`.

---

## 13. Open design threads (tracked for future sessions)

- **Payment reconciliation loop.** `misic-payment-recon` template exists + the `/chargeTransactions` endpoint uses it, but there's no scheduler yet that matches recon results against PENDING_UPSTREAM rows. Design question: batch-per-user polling vs per-txn check-status (currently disabled). Lean: both. Per-txn for interactive UX speed, batch for a 5-min safety-net sweep.
- **Check-status activation.** `misic-payment-check-status` is disabled. Flip it when upstream confirms they honour `paymentRef` across all channels. Method wiring + scheduler is already in place.
- **Backend-provided vehicle type.** `ParkingDefaults.vehicleTypeProvenance` has a `BACKEND_PROVIDED` enum value that today falls through to the same default as `UI_PROVIDED`. Future wiring: a lookup integration that maps plate → type.
- **ValueSource `FORM_OR_AUTO` generality.** Works. If we get a third generator pattern we should generalise.
- **Notification channel: SMS retry policy.** Transient SMS gateway errors retry via the integration template's own retry (3 attempts) but we don't surface them as separately-tracked failures beyond `last_error`. Fine for now; revisit if volume grows.

---

## 14. Repo + build

- Java 25 + Maven. `./mvnw install -DskipTests` builds every module.
- Launch: `(set -a; source dev.env; set +a; ./mvnw -pl application spring-boot:run)`.
- Boot order is Spring-managed; seeders run via `@PostConstruct` so they fire after repos are ready.
- Lombok is used for entity boilerplate; records are used for value objects + event payloads.
- No CheckStyle / PMD yet; consistency enforced by convention.

---

## 15. Where to look when something breaks

| Symptom | First place to look |
|---|---|
| Payment stuck in PENDING_UPSTREAM | `integration_call_logs` for the txn id in correlationId; then `misic-momo-initiate-payment` success criteria + `CallbackClassifier` |
| MoMo marked FAILED unexpectedly | Payment method's `callback_mapping` vs the upstream's `statusCode`/`message` |
| CASH FAILED with MANUAL_PAYMENT_BAD_REQUEST | Request payload shape — probably a date format issue; check `NOW_UPSTREAM_DATETIME` is in use |
| CASH FAILED with MANUAL_PAYMENT_DUPLICATE_WINDOW | 5-min upstream rate limit — wait + retry with different amount |
| FCM push not landing | `notification_providers` has an enabled FIREBASE row with real service account JSON; check `notification_messages.status`; try `/notification/dispatch` for an isolated test |
| SMS not landing | `notification_providers` has an enabled SMS row (should auto-seed); `misic-send-sms` enabled; `integration_call_logs` for the recent SMS call |
| Park-in LazyInitializationException | Bridge using plain `@EventListener` + touching lazy relation — switch to `@TransactionalEventListener(AFTER_COMMIT)` |
| Device gets 401 on every call | `X-Device-Id` mismatch; after login the header must match `device.id` sent to `/authenticate` |
| Random 500 "internal error" during filter | Filter field name typo (`"property"` instead of `"field"`) — SpecificationBuilder throws `filter field is required` |
| Seeder refuses to write on boot | Soft-deleted row with the same unique name — seeder logs "revived soft-deleted …" if that's the case |

---

Last updated: 2026-12-04. Commit this doc with the code whenever you add a module / scheduler / seeded template.
