---
id: "001"
title: "SDKMAN State API"
status: draft
created: 2026-12-21
depends_on: []
---

# SDKMAN State API

JReleaser publishes to SDKMAN through the legacy vendor API at `vendors.sdkman.io`. It signs
every call with a `Consumer-Key` and `Consumer-Token` header and makes three calls:
`POST /versions` for each platform, `PUT /candidates/default` to move the default, and
`POST /announce/struct` to broadcast the release. SDKMAN has moved its version data to the
State API at `state.sdkman.io`. The vendor API is going away, and its announce endpoint is
already gone.

This feature moves JReleaser to the State API in one step. JReleaser logs in with a vendor's
username and password, receives a short-lived JWT, and sends it as a bearer token. It
publishes each platform row with `POST /versions` and sets the default by tagging the rows
`stable` in the same call. Prereleases are tagged `latest` instead. The broadcast is dropped.
Before writing anything, JReleaser checks every row against the public validation endpoint.

The SDKMAN announcer stays as JReleaser's project-level publisher. It no longer broadcasts.
JReleaser's other announcers, such as Mastodon and Bluesky, are unaffected.

*Reference: the State API contract is defined in
[`sdkman/sdkman-state`](https://github.com/sdkman/sdkman-state), chiefly
[`001-jwt_authentication.md`](https://github.com/sdkman/sdkman-state/blob/main/specs/001-jwt_authentication.md),
[`017-public_validation.md`](https://github.com/sdkman/sdkman-state/blob/main/specs/017-public_validation.md),
[`022-non_java_version_rules.md`](https://github.com/sdkman/sdkman-state/blob/main/specs/022-non_java_version_rules.md)
and
[`024-linux_x64_takes_over_default.md`](https://github.com/sdkman/sdkman-state/blob/main/specs/024-linux_x64_takes_over_default.md).
Where those specs and the State code disagree, this spec follows the code at `main`
`faca450f7edb`. Decisions settled with the SDKMAN maintainer on 2026-12-21.*

## Behaviour

**A hard cut-over.** JReleaser talks only to the State API. The vendor API client, its
`Consumer-Key`/`Consumer-Token` headers and its three endpoints are removed. Neither a
fallback nor a switch leads back to them.

**Log in with a username and password.** The SDKMAN announcer and packager each gain
`username` and `password`, holding the vendor's State login (`username` is the vendor's
email). They resolve like every other JReleaser secret. A scoped environment variable comes
first: `JRELEASER_ANNOUNCE_SDKMAN_USERNAME` for the announcer, or
`JRELEASER_DISTRIBUTIONS_<NAME>_SDKMAN_USERNAME` for a distribution's packager. The shared
`JRELEASER_SDKMAN_USERNAME` comes next, and `PASSWORD` resolves the same way. A distribution's
packager falls back to the `packagers.sdkman` values, and the announcer falls back to those
too, as the consumer credentials do today. `password` is a secret: it is sanitised in
`asMap` and never logged.

**`consumerKey` and `consumerToken` are deprecated, and setting them fails validation.**
Both setters stay so that existing YAML, TOML, JSON, Maven and Gradle configurations still
parse. Each one nags: *"sdkman.consumerKey is deprecated since 1.28.0 and will be removed in
2.0.0. Use sdkman.username and sdkman.password instead."* If either is set on the announcer,
the packager or a distribution, validation also fails with an error naming the new
properties. The old values could never work against the State API, so an error is better
than a silent switch.

**Log in once, and again once on a 401.** A run logs in with `POST /login` the first time it
needs a token. It reuses that token for every later call to the same API host with the same
username, across distributions and between the packager and the announcer. A State token
lasts about ten minutes. When a write is refused with `401`, JReleaser logs in again once and
retries that write once. A second `401` fails the write.

**Check every row before writing any.** JReleaser builds the full set of rows for a candidate
first. It sends each row to the public `POST /validate/versions` before logging in. If any
row is refused, nothing is logged in or written, and the error lists every refused row with
the State's `failures`. Only after every row validates does JReleaser log in and post the
rows.

**A dry run validates and writes nothing.** In dry-run mode JReleaser still validates every
row with `POST /validate/versions`, which needs no login. It does not log in and does not
write. Missing credentials are tolerated in a dry run, as they are today. So a dry run now
catches a bad version, a non-HTTPS URL or an unregistered candidate before the real release,
and JReleaser's own check catches a mixed platform shape.

**One `POST /versions` per platform row.** Each artifact becomes one row with:

- `candidate`
- `version`
- `platform`, from the mapping table below
- `url`, resolved as today
- `tags`, omitted when the row has no tag to send
- whichever checksums JReleaser has computed for that artifact

Before building rows, the announcer loads or computes the configured checksums for each
artifact, so `full-release` and a standalone `announce` send the same checksums.

`visible` and `distribution` are never sent, so State defaults the row to visible with no
distribution. A distribution with no platform-specific artifact is published as one
`UNIVERSAL` row.

**Prereleases are tagged `latest`; everything else is tagged `stable`.** The releaser's
prerelease flag decides the tag. If the release is a prerelease (an alpha, beta or RC), every
row is tagged `latest`, and the default does not move. Otherwise, with `command: MAJOR`,
every row is tagged `stable`, and the candidate's default moves to it. `latest` is State's
per-platform marker for the newest release, independent of `stable` (State spec 022). A
`MAJOR` final release also tags a row `latest` unless the version that holds `latest` on that
platform is newer than the one being released. So if `jpx 1.3.1-RC1` holds `latest`, releasing
`jpx 1.3.0` sends `["stable"]` and `latest` stays on the RC, while releasing `jpx 1.3.1` sends
`["stable", "latest"]` and the RC loses `latest`. A `stable` on `UNIVERSAL` or
`LINUX_X64` is what moves the default. Tagging every row keeps each platform's `stable` lookup
in step. Tags go in the `tags` field of each `POST /versions`. JReleaser makes no separate tag
call.

**The current `latest` holder is read before login.** For each platform row of a `MAJOR`
final release, JReleaser reads the current `latest` holder with
`GET /versions/{candidate}/tags/latest?platform=<P>` during pre-validation, before login, and
in a dry run too. A `404` means there is no holder. Any other failure fails the release before
anything is written. The row takes `latest` unless the holder is newer than the release under
the project's `versionPattern` (holder compared to release, never the reverse). If the holder
does not parse under that pattern, or the pattern is `CUSTOM`, the row takes `latest` and
JReleaser warns, naming the holder.

**`command` decides whether the default moves.** `MAJOR` (the default) tags non-prerelease
rows `stable`. `MINOR` rows omit `tags` entirely, so neither the default nor `latest` moves.
A prerelease is tagged `latest` whatever `command` says.

**The SDKMAN announcer publishes and never broadcasts.** `announce.sdkman` keeps its role. If
no SDKMAN packager is configured, it publishes the project's eligible artifacts as described
above. If packagers are configured, it publishes nothing of its own. It never calls a
broadcast endpoint, because none exists.

**Platforms map to the State's names, and unknown platforms are skipped.**

| JReleaser platform | State `platform` |
|---|---|
| *(none)* | `UNIVERSAL` |
| `osx-x86_64` | `MAC_X64` |
| `osx-aarch_64` | `MAC_ARM64` |
| `windows-x86_64` | `WINDOWS_X64` |
| `linux-x86_32` | `LINUX_X32` |
| `linux-x86_64` | `LINUX_X64` |
| `linux-arm_32` | `LINUX_ARM32HF` |
| `linux-aarch_64` | `LINUX_ARM64` |
| anything else | *skipped, with a warning* |

Today an unknown Linux architecture falls back to `LINUX_32`, and every Windows build maps to
`WINDOWS_64`. Both fallbacks go away. Artifacts on `linux_musl-*` and on OS-only platforms
(`osx`, `linux`, `windows`), which are published today, are no longer published. An artifact
on an unmapped platform is left out with a warning naming the artifact and its platform, as an
unsupported platform is today. If no
artifacts remain, the packager fails, and the announcer warns and skips, as today.

**Errors say what State said.** A failed call reports the HTTP status and State's answer. That
answer is `error` and `message` for an `ErrorResponse`, or each `field` and `message` for a
validation failure. A `401` from State has no body, so a failed login or a second `401` is
reported as an authentication failure, without any credential values.

**The API host is configurable.** The announcer and packager gain `apiHost`, defaulting to
`https://state.sdkman.io`. A distribution's packager inherits it from `packagers.sdkman`. It
lets maintainers and tests point at a local or staging State.

## API Contract

JReleaser now calls only these State routes. All bodies are JSON, and State rejects unknown
keys.

| Call | Auth | Body | Success |
|---|---|---|---|
| `POST /validate/versions` | none | as `POST /versions` | `204` |
| `GET /versions/{candidate}/tags/latest?platform=<P>` | none | - | `200` row, or `404` |
| `POST /login` | none | `{"email": "<username>", "password": "<password>"}` | `200` `{"token": "<jwt>"}` |
| `POST /versions` | `Authorization: Bearer <jwt>` | `{"candidate", "version", "platform", "url", "tags"?, "md5sum"?, "sha256sum"?, "sha512sum"?}` | `204` |

Every request carries `User-Agent: JReleaser/<version>`, `Content-Type: application/json` and
`Accept: application/json`.

Example row for a final release:

```json
{
  "candidate": "jreleaser",
  "version": "1.28.0",
  "platform": "LINUX_X64",
  "url": "https://github.com/jreleaser/jreleaser/releases/download/v1.28.0/jreleaser-1.28.0-linux-x86_64.zip",
  "tags": ["stable", "latest"],
  "sha256sum": "9f86d081884c7d659a2feaa0c55ad015a3bf4f1b2b0b822cd15d6c15b0f00a08"
}
```

Answers JReleaser handles:

| Status | From | Handling |
|---|---|---|
| `400` with `failures` | validate, versions | Fail; list every `field`/`message` |
| `404` | latest read | No holder; the row takes `latest` |
| `401`, no body | login | Fail as an authentication failure |
| `401`, no body | versions | Log in again once and retry once; on a second `401`, fail |
| `403` `ErrorResponse` | versions | Fail; the vendor is not authorised for the candidate |
| `413` | validate | Fail; the row is too large |
| `429` `ErrorResponse` | login | Fail; the login rate limit was reached |
| `5xx` | any | Fail with the status and body |

## Business Rules

1. **State only.** No call goes to `vendors.sdkman.io`. No `Consumer-Key` or `Consumer-Token`
   header is sent.
2. **Deprecated credentials fail.** If `consumerKey` or `consumerToken` is set anywhere, the
   setter nags and validation fails, naming `username` and `password`.
3. **Credentials resolve like other secrets.** Scoped environment variables come first, then
   `JRELEASER_SDKMAN_USERNAME`/`JRELEASER_SDKMAN_PASSWORD`, then the parent configuration.
   They are required unless the run is a dry run.
4. **Validate before login.** Every row of a candidate passes `POST /validate/versions` before
   JReleaser logs in or writes. One refused row means nothing is written.
5. **One login per host and username.** A token is reused for the rest of the run. A `401` on
   a write triggers at most one fresh login and one retry of that write.
6. **The prerelease flag and `command` decide the tag.** A prerelease is tagged `latest` on
   every row. Otherwise `MAJOR` tags every row `stable`, plus `latest` unless the current
   `latest` holder on that platform is a newer version under the project's `versionPattern`.
   A holder that cannot be compared does not block `latest`. `MINOR` omits `tags`.
7. **Platforms map by the table, or are skipped.** There is no fallback platform.
8. **Every computed checksum is sent.** `md5sum`, `sha256sum` and `sha512sum` are sent when
   the artifact has that hash. No other algorithm is sent.
9. **Dry runs never log in or write.** They validate and read the `latest` holder only.
10. **No broadcast.** Nothing in JReleaser calls an SDKMAN announce endpoint.

## Rollout

**One JReleaser release, 1.28.0.** Users must create State vendor credentials and replace
`consumerKey`/`consumerToken`, or `JRELEASER_SDKMAN_CONSUMER_KEY`/`_TOKEN`, with
`username`/`password`, or `JRELEASER_SDKMAN_USERNAME`/`_PASSWORD`, before upgrading. The
validation error and the release notes say so.

**JReleaser's own release changes with it.** `.github/workflows/release.yml` passes
`JRELEASER_SDKMAN_CONSUMER_KEY` and `JRELEASER_SDKMAN_CONSUMER_TOKEN` from repository secrets.
It must pass `JRELEASER_SDKMAN_USERNAME` and `JRELEASER_SDKMAN_PASSWORD` from new secrets
instead. An SDKMAN admin must first issue a State vendor login scoped to the `jreleaser`
candidate.

**Docs.** The SDKMAN announcer and packager pages on the JReleaser website (a separate
repository) document `username`, `password` and `apiHost`, the deprecations, the tagging rule
and the platform table.

**Rollback.** None. 1.27.x calls the removed announce endpoint on every SDKMAN publish and
never reaches the default call. Defects in 1.28.0 are fixed forward with a patch release.

## Findings

- **All auth sits in one place.** The Feign request interceptor in the SDKMAN SDK's `Sdkman`
  client sets the consumer headers on every call. Bearer auth and re-login belong there too.
- **The client hides State's answer.** The SDK overrides the shared error decoder with one that
  keeps only the reason phrase. The shared `ClientUtils` decoder already keeps the status and
  body, so the SDK should stop overriding it.
- **The validation key has a typo.** `validation_skdman_disable` is renamed to
  `validation_sdkman_disable` in `Messages.properties` and every translation.
- **A test is misnamed.** The happy-path test of the default-setting command is called
  `testStructuredAnnouncement`. That command goes away, and its replacement test is named for
  what it checks.
- **GitLab releasers never mark a prerelease.** Their validator disables `prerelease`, so a
  project released through GitLab always tags `stable`. That is consistent with how GitLab
  releases are treated elsewhere in JReleaser and needs no special case.
- **JReleaser enforces the platform shape.** A distribution can mix a platform-less
  artifact with platform artifacts, giving both a `UNIVERSAL` row and platform rows. State
  refuses that, but per-row pre-validation cannot see it. Before pre-validation, JReleaser
  fails a candidate whose rows mix `UNIVERSAL` with any platform row. It names the
  artifacts, suggests `skipSdkman`, and makes no call to State.
- **The login rate limit makes token reuse matter.** State allows five logins per minute per
  client IP. A project with several SDKMAN distributions that logged in once per distribution
  could reach that limit. Rule 5 prevents it.

## Examples

```gherkin
Feature: Publishing to the SDKMAN State API

  Scenario: A final release is published and becomes the default
    Given candidate "jpx" with artifacts for linux-x86_64 and osx-aarch_64
      And the release is not a prerelease
      And "jpx 1.1.0" holds latest on both platforms
    When JReleaser publishes "jpx 1.2.0"
    Then both rows are sent to POST /validate/versions before any login
      And the latest holder is read for both platforms before any login
      And JReleaser logs in once with POST /login
      And POST /versions is sent for LINUX_X64 and MAC_ARM64 with tags ["stable", "latest"]
      And each request carries "Authorization: Bearer <token>"

  Scenario: A prerelease is tagged latest and leaves the default alone
    Given the release is a prerelease
    When JReleaser publishes "jpx 1.3.0-RC1"
    Then every row is sent with tags ["latest"]

  Scenario: A final release takes latest from its own prerelease
    Given "jpx 1.3.1-RC1" holds latest
      And the release is not a prerelease
    When JReleaser publishes "jpx 1.3.1"
    Then every row is sent with tags ["stable", "latest"]

  Scenario: An older final release leaves latest on a newer prerelease
    Given "jpx 1.3.1-RC1" holds latest
      And the release is not a prerelease
    When JReleaser publishes "jpx 1.3.0"
    Then every row is sent with tags ["stable"]

  Scenario: A minor release leaves the default alone
    Given the release is not a prerelease
      And command is MINOR
    When JReleaser publishes "jpx 1.2.1"
    Then no row is sent with a "tags" field
      And no deprecation nag names sdkman.command

  Scenario: A refused row stops the release before login
    Given one row's url is "http://example.com/jpx.zip"
    When JReleaser publishes "jpx 1.2.0"
    Then POST /validate/versions answers 400 for that row
      And JReleaser never calls POST /login or POST /versions
      And the error shows the field "url" and State's message

  Scenario: An expired token is renewed once
    Given the token is refused with 401 on the second POST /versions
    When JReleaser publishes "jpx 1.2.0"
    Then JReleaser logs in again once
      And the second row is retried once and succeeds

  Scenario: A second 401 fails the release
    Given every POST /versions answers 401
    When JReleaser publishes "jpx 1.2.0"
    Then JReleaser logs in twice in total
      And the release fails with an authentication error

  Scenario: A dry run validates without credentials
    Given no username or password is configured
      And the run is a dry run
    When JReleaser publishes "jpx 1.2.0"
    Then every row is sent to POST /validate/versions
      And nothing is sent to POST /login or POST /versions

  Scenario: Legacy credentials fail validation
    Given announce.sdkman.consumerKey is set
    When JReleaser validates the configuration
    Then validation fails naming sdkman.username and sdkman.password

  Scenario: Checksums are sent when computed
    Given checksum algorithms SHA_256 and SHA_512
    When JReleaser publishes "jpx 1.2.0"
    Then each row carries sha256sum and sha512sum, and no md5sum

  Scenario: A standalone announce sends the same checksums
    Given checksum algorithm SHA_256
      And announce.sdkman is active and no SDKMAN packager is configured
    When JReleaser runs "jreleaser announce" on its own for "jpx 1.2.0"
    Then each row carries sha256sum

  Scenario Outline: Platforms map to State names
    Given an artifact for <jreleaser>
    When JReleaser publishes "jpx 1.2.0"
    Then <outcome>

    Examples:
      | jreleaser      | outcome                                  |
      | linux-arm_32   | the row's platform is LINUX_ARM32HF      |
      | linux-riscv64  | the artifact is skipped with a warning   |
      | windows-aarch_64 | the artifact is skipped with a warning |
      | osx-x86_64     | the row's platform is MAC_X64            |

  Scenario: The announcer never broadcasts
    Given announce.sdkman is active and no SDKMAN packager is configured
    When JReleaser announces
    Then the project's rows are published
      And no announce endpoint is called
```

## Known Limitations

The `latest` check relies on JReleaser's existing version comparators, which have two weak
spots. Neither is fixed here.

- **Prerelease labels compare as text.** `SemanticVersion.compareTo` orders the tag part
  lexically, so `1.3.0-RC10` sorts below `1.3.0-RC2`. Today's rule never meets this: a
  prerelease takes `latest` without a comparison, and a final release has no tag part, so a
  holder with the same core always compares as older. It becomes a defect if the rule is ever
  extended to compare two prereleases.
- **`CUSTOM` versions are never really compared.** `CustomVersion.compareTo` is a plain string
  comparison (`1.10.0` sorts below `1.9.0`), so a `CUSTOM` project's `MAJOR` final release
  always takes `latest`, with a warning, even when a newer version holds it.

## Out of Scope

- **Any route back to the vendor API.** There is no fallback, switch or dual mode.
- **Unpublishing.** `DELETE /versions` and `DELETE /versions/tags` are not used.
- **Hiding a version** (`visible: false`), and sending `distribution`.
- **java candidates.** They use `POST /versions/java` and are not published through JReleaser.
- **Atomic multi-platform releases.** Rows are written one by one. A failure partway through
  can leave a version partly published. Pre-validation and the local shape check make this
  unlikely, and re-running the release overwrites the rows.
- **Choosing hard- or soft-float arm32.** `linux-arm_32` is always `LINUX_ARM32HF`.
- **The Gradle packager's timeouts.** `SdkmanPackagerImpl` does not copy `connectTimeout` or
  `readTimeout` into the model. That is a separate fix.
- **The packager and announcer both publishing.** Today the packager publishes and broadcasts,
  and the announcer can then announce again. With the broadcast gone, any remaining overlap is
  left as it is.
- **Removing the deprecated `consumerKey` and `consumerToken` setters.** That
  happens in 2.0.0.

## Acceptance Criteria

- [ ] No code path calls `vendors.sdkman.io` or sends `Consumer-Key`/`Consumer-Token`
- [ ] The SDKMAN announcer and packager expose `username`, `password` and `apiHost` in the model, the Gradle DSL and the generated JSON schema; `password` is sanitised in `asMap`
- [ ] `username`/`password` resolve from the scoped environment variables, then `JRELEASER_SDKMAN_USERNAME`/`JRELEASER_SDKMAN_PASSWORD`, then the parent configuration
- [ ] Setting `consumerKey` or `consumerToken` nags (deprecated since 1.28.0, removed in 2.0.0) and fails validation naming the new properties
- [ ] `command: MINOR` rows omit `tags`; `MAJOR` tags `stable`; neither nags
- [ ] Every row of a candidate is sent to `POST /validate/versions` before any login or write; one refused row means nothing is written
- [ ] A run logs in at most once per API host and username, plus at most one fresh login and one retry per write refused with `401`
- [ ] A prerelease tags every row `latest`; any other `MAJOR` release tags every row `stable`, plus `latest` unless a newer version holds `latest` on that platform
- [ ] Platforms map per the table; unmapped platforms are skipped with a warning, with no fallback
- [ ] Every computed `md5sum`, `sha256sum` and `sha512sum` is sent; no other algorithm is
- [ ] A dry run validates every row and never logs in or writes
- [ ] A `MAJOR` final release reads `GET /versions/{candidate}/tags/latest?platform=<P>` before login; a `404` or an incomparable holder gives the row `latest`, a newer holder keeps it, and any other failure stops the release before a write
- [ ] Errors carry State's HTTP status and its `error`/`message` or `failures`, and never a credential
- [ ] `announce.sdkman` still publishes when no SDKMAN packager is configured, and never broadcasts
- [ ] `validation_skdman_disable` is renamed to `validation_sdkman_disable` in every message bundle
- [ ] The SDKMAN SDK's command tests are rewritten against WireMock to cover login, bearer auth, re-login, pre-validation, dry run, tags, checksums, platform names and error reporting; no test is named `testStructuredAnnouncement`
- [ ] Validator tests, following `BrewPackagerValidatorTest`, cover credential resolution, the deprecations, the tag rule and the platform mapping
- [ ] `.github/workflows/release.yml` passes `JRELEASER_SDKMAN_USERNAME` and `JRELEASER_SDKMAN_PASSWORD`
- [ ] All quality gates pass (`./gradlew build`)
