# Changelog

All notable changes to this package are documented here. The format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/). This package has not been published.

## [0.1.0] - Unreleased

### Changed

- Retries are on by default for calls the contract marks safe: `GET`, and `POST` with an
  `Idempotency-Key` the server deduplicates. `maxRetries` defaults to 2, retries only 429, 5xx and network
  failures, honours `Retry-After` and stops at a total deadline. Calls that used to fail at once can
  now take up to 60 seconds by default before they fail.
- To restore one attempt per call, set `retryOptions = RetryOptions.NONE`, or `api.withMaxRetries(0)` per call.
- The idempotency key deduplicates acceptance of a request. It does not make delivery exactly-once.

### Added

- `retryOptions`, `withMaxRetries` and `MsgmcpError.attempts`.
