# Messagio Kotlin SDK (`msgmcp`)

[설치 안내 · Installation](../README.md)

An idiomatic Kotlin wrapper over the Java SDK ([source](https://github.com/autopus-ai/messagio-java), automatic module
`dev.msgmcp.sdk`). Every request is delegated to the Java classes, so origins, paths,
validation, bounds, strict parsing, redaction and the retry and no-redirect rules are exactly the
Java SDK's. The wrapper adds suspend functions (kotlinx-coroutines), data classes, a
`composition { }` builder and a sealed error hierarchy.

Requires JDK 21 (the Java SDK uses Java 21 records, sealed types and pattern matching). The
Gradle build (Kotlin DSL, wrapper pinned with a distribution checksum) compiles the Java SDK
sources unchanged in the `:java` subproject with `--release 21 -Xlint:all -Werror` and the
wrapper with `allWarningsAsErrors` and explicit API mode.

```kotlin
import dev.msgmcp.kotlin.*

val client = MsgmcpClient(publicOrigin, p5Origin, apiKey)
val input = composition {
    senderId = senderIdFromConsole
    recipient = "+821012341234"
    body = "Hello #{name}"
    variable("name", "Kim")
}
try {
    val message = client.send(input, persistedIdempotencyKey)
    // Persist message.messageId; delivery_unknown is a state, not a retry signal.
} catch (held: MsgmcpError.Http.PostApprovalPending) {
    // Nothing was sent; an OWNER or ADMIN approves held.approvalId in the console.
} catch (refused: MsgmcpError.Http) {
    // Branch on refused.code, for example send_auth_required or content_held.
} catch (unknown: MsgmcpError.Network) {
    // Outcome unknown: reconcile with the same key; a new key can duplicate the send.
}
```

## Retries

Retries are on by default and apply only to calls that are safe to repeat. The contract's
`x-msgmcp-retry` on each operation decides, so the SDK never works it out from the method or the
key:

| Call | Class | On a 429, a 5xx or a network failure |
|---|---|---|
| `GET` | `safe` | retried |
| `POST` whose `Idempotency-Key` the server deduplicates | `keyed` | retried with the same key and body bytes |
| any other `POST`, `PUT`, `PATCH`, `DELETE` | `never` | one attempt, whatever the settings say |

- Two retries by default (three attempts), 0-5 allowed. The wait before retry n is uniformly random
  in `[base/2, base]` with `base = min(8 s, 500 ms x 2^(n-1))`.
- `Retry-After` in delta-seconds raises the wait. A wait above 30 s, or past the deadline, is not
  taken: the failure returns at once with its Retry-After. An HTTP-date is ignored.
- A retried call has a total deadline from its first attempt: 60 s by default, 90 s at most. Each
  attempt gets at most what remains. With zero retries the deadline does not apply, so a single
  attempt longer than 90 s needs zero retries.
- A P1 guidance of `retryable: false` stops the retries; `retryable: true` widens nothing, so a
  409 `idempotency_in_progress` returns at once for you to read the state.
- The key is made once per call, the body is encoded once, and every failure reports the key and
  how many attempts the call started.

The idempotency key deduplicates acceptance of a request. It does not make delivery exactly-once.

Set it with `MsgmcpClient(public, p5, key, retryOptions = RetryOptions(n, d))` or
`ApiRuntime.builder().maxRetries(n)`, and per call with `api.withMaxRetries(0)`, a copy that wins.
`RetryOptions.NONE` restores one attempt per call. Cancelling the coroutine wakes a wait at once with
`CancellationException`.

The Java runtime performs the retries, so its notes on custom exchanges apply here too.

## Generated operations

Every OpenAPI operation is generated as suspend functions
in `src/main/kotlin/dev/msgmcp/sdk/kotlin/generated`: one `<Family>Api` per family wrapping the
generated Java `dev.msgmcp.sdk.generated.<Family>Api`, with the Java records as models and
optional query parameters defaulting to null. The method table is generated:
[`METHODS.md`](../src/main/kotlin/dev/msgmcp/sdk/kotlin/generated/METHODS.md) (continued in `METHODS_2.md`).

```kotlin
import dev.msgmcp.ApiRuntime
import dev.msgmcp.sdk.kotlin.generated.MsgmcpApi

val api = MsgmcpApi(ApiRuntime.builder().publicOrigin(publicOrigin).p5Origin(p5Origin)
    .apiKey(apiKey).workspaceId(workspaceId).build())
val endpoints = api.webhooks.listEndpoints()
```

`MsgmcpClient` above keeps its hand-written functions (send, preview, message reads, media,
senders, suppressions, wallet, pricing, quotes, exports); the Java client it wraps delegates
them to the same generated operations.

The remaining Java-only reads and writes (message detail, aggregates, sender registration and
history, suppression create/release, member and OAuth clients) stay reachable through the Java
classes, which are an `api` dependency of this module.

Calls run on `Dispatchers.IO` by default (any `CoroutineDispatcher` can be passed). Cancelling
the coroutine interrupts the blocking Java call, which cancels the pending HTTP exchange; the
caller sees the coroutine's own `CancellationException`.

## Errors

`MsgmcpError` is sealed: `Validation`, `Http` (itself sealed: `Refused`,
`PostApprovalPending` with `approvalId`/`expiresAt`, `BodySearchNotEnabled`), `Network`,
`Aborted` and `Protocol`. Each carries `status` and `code` as the Java exception states them and
never a cause, upstream text, URL or credential. It also carries the bounded identifiers the
server stated: `requestId`, `reason` (the `send_auth_required` reason, the foreign-access
reason), `envelope` (`p1`, `p2`, `error_string`; the flat `foreign_access_denied` envelope
arrives as `Refused` with that code), `retryAfter` and, on `Protocol`, `detail`.
`PostApprovalPending.replayed` states whether the hold was replayed.

`idempotencyKey` is the Idempotency-Key the failed call sent (the caller's, or the one the SDK
generated), or null. Message sends (SMS, 알림톡, RCS) and the other keyed writes still require a
caller-persisted key (1-128 visible ASCII). The customer email writes (`api.emails.send`,
`batch`, `update`, `cancel`, `api.domains.create`, `api.suppressions.create`,
`api.templates.create`, `createVersion`, `test`) take `idempotencyKey: String? = null`, as
Resend does: a supplied key (1-256 visible ASCII) is sent verbatim; an omitted one becomes one
random UUID v4 for that call, and every attempt repeats it; after an
ambiguous failure call again with `error.idempotencyKey` so the server replays the first answer
instead of sending twice, or supply your own key to know it up front.

## CRM ingest, identity tokens and webhooks

`CrmIngest(origin, secretKey, maxRetries = 0)` wraps `CrmIngestApi` (local precedence checks with
the contract code in `MsgmcpError.Validation.code`, 500-item / 512 KB batches, `unsent` plus
`error` on a request-level failure, opt-in retries). `IdentityTokens.sign(...)` and
`WebhookSignature.verify(...)` wrap the Java signers: anything that arrived with a webhook request
answers `false`, only a malformed secret or negative tolerance raises `Validation`.

## License

Apache License 2.0; see `LICENSE`. Copyright 2026 주식회사 메시지오 (Messagio Inc.).
