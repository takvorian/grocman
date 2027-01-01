# GrocMan (GMS – Grocery Management System)

Household stock management that replaces Grocy and will absorb the Cookbook app.
Monorepo: `backend/` (Spring Boot, Java 25), `web/` (Vue 3, TypeScript), `android/` (Kotlin, Jetpack Compose),
`e2e/` (Playwright end-to-end tests), `deploy/`, `docs/`, `schema/`, `scripts/`, `Planung/` (German
specification).

## Specification and identifiers

The specification is in `Planung/` (German). It is the source of truth; code, tests and reviews refer to its identifiers.

| File | Content | Identifiers |
|---|---|---|
| `Planung/Pflichtenheft.md` | decisions, architecture, cross-cutting requirements, milestones | `Q-…`, `E1`–`E16`, `M0`–`M9` |
| `Planung/Pflichtenheft-1-Fachmodell.md` | data model and business rules (most important) | `FM-…` |
| `Planung/Pflichtenheft-2-Web.md` | web dialogs, sketches `Planung/skizzen/W*.png` | `W00`–`W28` |
| `Planung/Pflichtenheft-3-Android.md` | app dialogs, sketches `Planung/skizzen/A*.png` | `A00`–`A08` |
| `Planung/Pflichtenheft-4-REST-API.md` | API conventions and scope | `API-…` |
| `Planung/Umsetzungsstand.md` | progress per milestone and work package | |
| `Planung/Abweichungen.md` | every deliberate deviation from the specification | |

- Sketches show structure and content, not the final design. If text and sketch disagree, the text wins.
- Never change the specification silently and never build something else silently. A deviation goes into
  `Planung/Abweichungen.md` (identifier, problem, chosen solution, reason).
- Every test of a business rule carries the identifier in its name or in a comment (`FM-BK-3`, `W12.4`, …).

## Rules for all code

- Source code is English throughout: identifiers, comments, logs, tables, columns, commit messages.
- Clean code: short functions, descriptive names, no magic values, no duplication. Compiler warnings are errors.
- **No user-facing text in code.** Texts live in the database (`ui_text`); the shipped defaults are the property files in
  `backend/src/main/resources/i18n/`. English is the fallback, German the translation. Every key exists in both.
- Package and application id: `de.tiktak.grocman`. Java in `src/main/java`, Kotlin in `src/main/kotlin` / `src/test/kotlin`.
- Package names are singular (`key`, `setting`, `file`, `component`), sub-packages too. The names of REST resources
  (`/api/v1/settings`), text-key areas (`web.settings.…`) and web folders (`features/users`) are not packages.
- No native SQL, no database-specific functions. JPQL/Criteria only. Schema only through Liquibase with abstract types.
- Coverage thresholds are enforced by the build (Q-QA-2) and are never lowered. Exclusions only as listed in Q-QA-2.
  Never weaken a test, comment out a check or add an exclusion to get green; report "not done" instead.
- The repository is public: no secrets, keystores, tokens, passwords or addresses of real systems. Use `example.org`.
- README and documentation exist in English and German with the same content.
- Docker: every service has a fixed `container_name` of the form `grocman-<service>`.

## Text keys (Q-I18N)

- Key = `<scope>.<area>.<element>[.<detail>]`, camelCase segments, e.g. `web.login.submit`, `server.error.VALIDATION_FAILED`.
- Scopes: `web.` (web UI), `android.` (app), `server.` (error messages, e-mails), `common.` (shared by web and app:
  enum labels `common.enum.<EnumName>.<VALUE>`, permission names, units of display).
- `GET /api/v1/i18n/{locale}?scope=web|android` returns the scope plus `common.`. Without login only
  `web.login.*`, `android.login.*` and `common.app.*` are delivered.
- Default texts are split per backend module so that parallel work does not collide:
  `i18n/<module>_en.properties` and `i18n/<module>_de.properties` (e.g. `i18n/security_en.properties`).
- Placeholders are `{0}`, `{1}` … and must be the same set in every language.
- A module adds texts by adding its file pair (UTF-8, read without a module list). At every start
  `i18n.domain.ShippedTextSynchronizer` copies them into `ui_text`: missing keys are added, unmodified texts follow a
  changed default, texts modified by the user are kept, keys no longer shipped are deleted (a deleted modified text
  is logged at WARN with key and language, never its content). A new language file creates the language. Renaming a
  key loses its edits. Reading, parsing and placeholders of text files exist once, in `common.text` (`ShippedTexts`,
  `PropertiesFormat`, `TextPattern`, `LanguageCode`).
- Texts are plain text for every consumer. The only syntax is the placeholder `{n}`, replaced literally (`{0}` →
  argument); no `MessageFormat` quoting, a `'` is an ordinary character, and so are `@`, `|`, `$`, `<`. A brace outside
  a placeholder is not allowed; texts are never blank. Clients render texts literally: no HTML interpretation, no
  vue-i18n linked messages (`@`), plurals (`|`) or other message syntax, no Android resource escapes; the web and app
  packages implement and test this.
- `TextKeyConsistencyTest` (Q-I18N-8) checks every `i18n/*_*.properties` (main and test): same keys in `en` and `de`,
  same placeholders, key pattern (an UPPER_SNAKE_CASE last segment for codes and enum values; `common.enum.<EnumName>`
  in PascalCase), valid patterns, no key in two files, no two keys differing only in case.
- Server code resolves texts only through `common.text.MessageResolver` (the i18n module's `DatabaseMessageResolver`):
  reads come from an in-memory snapshot. A change to texts or languages publishes `i18n.domain.TextsChanged` inside
  its transaction; after the commit (also when its answer was lost) the snapshot is outdated and the next read outside
  a transaction reloads
  it (no second connection; a failed load is retried by the next read). A read inside a transaction while the
  snapshot is outdated reads the texts once through that transaction (its connection) and keeps them bound to that
  transaction only, never published as the shared snapshot: one extra read per transaction while outdated, and a
  check inside a transaction (the language of a user) sees a change committed a moment ago. A failed read there
  resolves with the previous texts but leaves the transaction rollback-only. Single instance only: a second instance
  would not see changes.
- Tests that change texts change only keys of the test text files (`src/test/resources/i18n/i18ntest_*.properties`,
  `i18n/test_*.properties`) and restore them afterwards with `i18n.api.TextFixtures`, which restores exactly those keys.
- Enum values are never shown raw; the client builds the key `common.enum.<EnumName>.<VALUE>`.

## Backend conventions

- Modular monolith. Modules are packages under `de.tiktak.grocman`: `common`, `security`, `i18n`, `setting`, `file`,
  `key`, `masterdata`, `label`, `stock`, `inventory`, `shopping`, `recipe`, `mealplan`, `cooking`, `notification`,
  `barcode`, `importing`, `delivery`. Each has `api` (controllers, DTOs), `domain` (entities, services, rules) and
  `persistence` (repositories), optionally `config` (`*Config` classes with nothing but `@Bean` methods: no helpers of
  any visibility, no nested classes, no fields except `static final` constants, no declared constructor; dependencies
  come in as `@Bean` method parameters; they are excluded from coverage). No other sub-packages; the root package holds
  only `GrocmanApplication`. A module uses other modules only through their `domain` (services, value types), never
  through their `api`, `persistence` or `config`. ArchUnit enforces this (`ArchitectureTest`; a new module adds its name
  to `MODULES`). `common` holds the shared building blocks and may be used everywhere: `common.domain` (`BaseEntity`,
  `CurrentUserProvider`, `OptimisticLocking`, `TimePrecision`, `CommittedSnapshot`), `common.error` (`ErrorCodes`,
  `GrocmanException` and
  subclasses, `GlobalExceptionHandler`), `common.api` (`PageQuery`, `Paging`, `PageResponse`, `Ref`, `Patch`),
  `common.json` (`ExternalJson`), `common.text` (`MessageResolver`, `InstallationLanguage`, `UniqueNames`,
  `LanguageCode`, `ShippedTexts`, `PropertiesFormat`, `TextPattern`, `MessageNumbers`), `common.validation` (`@Amount`,
  `@Factor`, `@Price`). The current time only comes from the injected `java.time.Clock` (UTC): no `now()` without it, no
  `System.currentTimeMillis()`, `new Date()`, `new GregorianCalendar()` or `Calendar.getInstance()`.
- Entities extend `common.domain.BaseEntity`: `id` (BIGINT from a sequence `<table>_seq`, increment 50; the table name
  is the entity name in `snake_case`), `version` (optimistic lock), `created_at`, `created_by`, `updated_at`,
  `updated_by` (filled automatically; user id or `null` = system). Tables: English, `snake_case`, singular. Liquibase
  types: `BIGINT` ids, `DATETIME(6)` for `Instant`, `DATE` for `LocalDate`. Amounts `DECIMAL(15,4)`, factors
  `DECIMAL(18,6)`, prices `DECIMAL(12,4)`; `Instant` (UTC) for points in time, `LocalDate` for dates, `BigDecimal` for
  amounts and prices. Foreign keys and uniqueness are enforced in the database. Entities and mapped superclasses are
  never `final` and have no `final` methods except private and static ones (`ArchitectureTest`: Hibernate builds no
  proxy otherwise, `HHH000305`); the constructor of an entity calls private methods only. A list never loads per row:
  `masterdata.api.StatementCountsIT` counts the statements.
- Every free-text name is validated with `UniqueNames.requireValidName(field, name, maxLength)`: `REQUIRED` when
  empty after trimming, `NAME_INVALID_CHARACTER` for control, format (zero-width, bidirectional), private-use and
  unassigned characters, unpaired surrogates and line/paragraph separators, `NAME_TOO_LONG` beyond `maxLength`
  UTF-16 characters or a key longer than `UniqueNames.KEY_MAX_LENGTH`. Other free texts must at least reject NUL and
  unpaired surrogates: `@StorableText` (`common.validation`) on the request component. Names that are never
  compared (file names) use `UniqueNames.requireValidFreeName`: the same character rules, only `maxLength` counts.
- Names that must be unique (roles, master data): the entity stores the display name trimmed
  (`UniqueNames.displayName`; white space is every Unicode space separator plus tab, LF, VT, FF, CR) and the
  comparison key `UniqueNames.comparisonKey` (NFKD, lower case, `ß` → `ss`, `ς` → `σ`, accents U+0300–U+036F removed
  where they sit on a letter, white space collapsed, every other non-ASCII character escaped as `{hex}`) in a column
  `normalized_name` `VARCHAR(255)` (`UniqueNames.KEY_MAX_LENGTH`) with the unique constraint. Compatibility forms are
  folded on purpose (`ſ`, full-width letters, Roman-numeral characters, ligatures). Keys of code points that a later
  Unicode version assigns may differ between JDK versions; that is accepted. Keys are
  printable ASCII, so no collation can equate two different keys: never compare names through the collation, only
  by key. The service validates the name (above), checks the key before saving and throws
  `ConflictException.onField("name", ErrorCodes.FIELD_NAME_NOT_UNIQUE)` (409 that names the field in `errors`, so a
  form shows it there). The save itself goes through `common.domain.UniqueViolations.translate(write, constraintName,
  conflict)`, which turns the violation of that unique constraint (matched by its whole name) into the same answer
  when two requests race; tests pin a constraint with `testsupport.RejectedChanges.assertViolates`. The description
  of every name property with a `maxLength` ends with `common.api.NameLength.RULE`. User names use the
  same key (`normalized_username`), which must consist of `a-z 0-9 . _ - @` (`Usernames.isValid`).
- Records holding a secret (component named `*password*`, `*secret*`, `*token*`) override `toString` without it
  (`SecretRecordsTest`).
- Request records (`*Request` and every type reachable from them: nested records, elements of collections, maps,
  `Optional`, arrays) have no primitive components (wrapper type plus `@NotNull` where required), every `BigDecimal`,
  also as type argument (`List<@Amount BigDecimal>`), carries exactly one of `@Amount`, `@Factor`, `@Price`
  (`common.validation`): too many digits are a 400 field error, never rounded. Nested value types are marked
  `@Valid` (`List<@Valid Line>`). ArchUnit enforces all three. Every other
  column limit (length, not null) is validated in the request too; a value the database rejects is logged at ERROR
  as a validation gap and answered with 400 without field.
- Instants in JSON request bodies are truncated to microseconds (the stored precision) by the JSON deserializer;
  instants from other sources (query parameters, imports) go through `TimePrecision.toStored(field, …)` before saving.
  Instants and dates are limited to what every database stores unchanged: 1900-01-01 to 9999-12-31 (instants
  `1900-01-01T00:00:00Z` to `9999-12-31T23:59:59.999999Z`, `TimePrecision.MIN_…`/`MAX_…`); the JSON deserializers
  answer anything else with 400 `INVALID` on the field, `TimePrecision.toStored(field, …)` and
  `TimePrecision.requireStorable(field, date)` likewise; `toStored(instant)` (application's own instants) throws.
  Responses are built from the persisted state, so the client gets back exactly what is stored.
- No bulk updates: they bypass the audit columns and optimistic locking of `BaseEntity`. ArchUnit rejects
  `@Query("update …")` and any call of `executeUpdate`, `createCriteriaUpdate`, `createCriteriaDelete` or
  `createMutationQuery`. Load,
  change and save the entities instead. Bulk deletes of technical records go through a Spring Data
  `@Modifying @Query("delete …")`; access tokens count as technical records.
- JPQL/Criteria only, enforced by ArchUnit: no `JdbcTemplate`, `NamedParameterJdbcTemplate`, `JdbcClient` or JDBC
  statements, no native or stored-procedure queries and no `Session#doWork`, no `@Query(nativeQuery = true)`,
  `@NativeQuery`, `@NamedNativeQuery` or Hibernate SQL annotations (`@Formula`, `@Subselect`, `@SQLRestriction`, …).
  Only `setting.persistence.DatabaseInfoReader` opens a JDBC connection, and only to read its `DatabaseMetaData`.
- Liquibase: master `db/changelog/db.changelog-master.yaml` includes one file per change,
  `db/changelog/<module>/<nnn>-<name>.yaml`; changeSet id `<module>-<nnn>-<n>`, author `grocman`. Abstract types only.
  A changeSet that has been merged to `main` is never edited; add a new one.
- API: base `/api/v1`, JSON camelCase. DTOs are records named `…Request` / `…Response`; entities never leave the service
  layer boundary of the API. Mappers are hand-written classes named `…Mapper`. Lists return `{ content, page, size,
  totalElements }`. References are `{ id, name }`. The success status is declared with `@ResponseStatus` (default 200);
  a `ResponseEntity` builds the same one (`ArchitectureTest`), and the description documents exactly it
  (`OpenApiContractTest`; 206 added for `Resource` bodies, other answers such as 304 with `@ApiResponse`). JSON values
  must have their JSON type: no string ↔ number ↔ boolean coercion, empty strings and arrays never become `null`, no
  array unwrapping, enums only by exact name, dates only as `YYYY-MM-DD`, instants only as ISO-8601 strings; anything
  else is 400 `INVALID` on the field. A property name twice in one JSON object of a request body is 400
  `MALFORMED_REQUEST`. A response never contains a `null` property: an optional property is absent. `null` appears only
  in PATCH requests, to clear a value (the API `JsonMapper` omits `null` properties and `null` map values). In the
  OpenAPI description every record component is `required` unless annotated with JSpecify's `@Nullable`
  (`RequiredRecordComponentsConverter`); mark optional fields accordingly. External JSON (barcode services, imports) is
  read with `common.json.ExternalJson` (Jackson's default coercions, unknown properties ignored), never with the
  injected API `JsonMapper`; never declare a second `JsonMapper` bean. Outbound clients start from
  `ExternalJson.restClientBuilder()`: Spring Boot's `RestClient.Builder` and its client message converters use the
  strict API mapper. Requests to addresses a third party or a user chose (barcode services, their pictures) go only
  through `barcode.domain.WebRequests` (see the barcode lookup below), never through a `RestClient`.
- Errors: RFC 9457 problem details with a stable `code`, `detail` in the language of `Accept-Language`, and for
  validation `errors[{ field, code, message }]`. Business errors are exceptions carrying code, HTTP status and arguments
  (`NotFoundException` 404, `ConflictException` 409, `BusinessRuleException` 422, `ValidationException` 400); codes are
  constants in `ErrorCodes`; the text comes from `server.error.<CODE>`. Field errors have the code of the constant
  (`FIELD_…`) or, for bean validation, the annotation name in UPPER_SNAKE_CASE (`@NotBlank` → `NOT_BLANK`); their text
  is `server.validation.<CODE>`. Every constraint annotation used in main code needs a text (`ConstraintTextsTest`);
  otherwise the generic `server.validation.INVALID` text is shown. Exception arguments are shown in `detail`: never pass
  raw user input. A decimal number is passed as the `BigDecimal` itself, never as a formatted text:
  `common.text.MessageNumbers` writes it with the decimal separator of the answer's language (Q-I18N-3), in `detail` and
  in field messages. Errors outside Spring MVC (`/error`) are problem details too. The response language is the best
  `Accept-Language` match among `MessageResolver.supportedLocales()` (by q-value; exact, else the base language `de-AT`
  → `de`, else a regional variant `pt` → `pt-BR`), else `MessageResolver.defaultLocale()`: the default language of the
  installation if it is active, else English. A key without text in that language still falls back to English. Never
  return error bodies by hand. `/error` keeps the container's status; Tomcat's own HTML pages for requests it rejects
  before any servlet (undecodable URL, oversized header) are not problem details.
- Lists: `@ParameterObject PageQuery query`, `@SortableFields({…})` on the controller method (the sort properties,
  shown in the contract as `x-sortable-fields`) and `Paging.toPageable(query)`; return
  `PageResponse.of(page, mapper::toResponse)`; `id` is always appended as last sort criterion.
  `PUT`/`PATCH`/`DELETE` check the version with `OptimisticLocking` (body `version` or strong `If-Match`). Exception:
  records whose version changes without user action, such as an access token whenever its last use is recorded, are
  deleted without version (`DELETE /me/tokens/{id}`), or the delete would fail at random.
- PATCH (partial update): every changeable property of the `*Request` is a `common.api.Patch<T>`. Absent property =
  unchanged (`Patch.absent()`), JSON `null` = clear (`Patch.ofNull()`), a value = set (`Patch.of(…)`); `version` stays
  a plain `@Nullable Long`. Constraints go on the value type and apply only when the property is sent:
  `Patch<@NotNull @Size(max = 100) String> displayName` (`@NotNull` makes `null` a 400 `NOT_NULL`, i.e. the value
  cannot be cleared), `Patch<@Email String> email` (clearable). The value is read with the strict JSON rules of its
  type; ArchUnit checks it like a type argument (`Patch<@Amount BigDecimal>`, `Patch<@Valid Line>`). In OpenAPI a
  `Patch` property is its value type with the same constraints as a plain component (`maxLength`, `pattern`, `format`
  of `@Email`, `minimum`, …; `@Amount`/`@Factor`/`@Price` show up in neither), never required, and nullable unless
  `@NotNull`. Apply it in the domain service
  with `patch.ifPresent(entity::setX)`; rules that need the database (names, languages) are checked there and
  reported as field errors. Example: `PATCH /me` (`MeController`, `UserAccountService.updateOwnProfile`).
- Security: every controller method carries exactly one of the annotations in `security.domain`:
  `@RequiresPermission(Permission.STOCK_READ)` (the normal case; `@RequiresPermission({A, B})` means any of them, never
  empty or repeated; OpenAPI `x-required-permission` for one, `x-required-any-permission` for several),
  `@AuthenticatedEndpoint` (any signed-in user) or `@PublicEndpoint` (no sign-in). ArchUnit rejects endpoints with none
  or several; `@PublicEndpoint` and `@AuthenticatedEndpoint(allowPendingPasswordChange = true)` are only allowed on the
  short allow-lists in `ArchitectureTest`. The filter chain checks the same at runtime (`security.api.EndpointAccess`)
  for the application's own controllers: a method without exactly one annotation is denied, with one ERROR line per
  method and only for signed-in callers. Framework handlers (such as `OPTIONS`) follow the normal rule: signed in, no
  pending password change. A library controller mounted under `/api` would therefore be open to every signed-in user
  without a permission check: never add one without wrapping it in an own, annotated controller. A pending password
  change blocks everything but the allow-listed endpoints. Never use `@PreAuthorize`, `@Secured` or URL rules for single
  endpoints. Everything outside `/api`, `/actuator/health`, the API documentation, the APK download and the static files
  of the web UI (only `GET`/`HEAD`, only where no controller method answers, `ApiSecurity.webUiRequests`) is closed.
  Permissions are the fixed enum `security.domain.Permission`; the signed-in user comes from
  `security.domain.CurrentUser` (`get()`, `require()`), and the audit columns name that user. Sign-in checks go through
  `security.domain.CredentialService` (lock-out included, also for unknown user names); call it outside any transaction
  (it records attempts in transactions of its own and refuses to run inside one). Never call a `REQUIRES_NEW` method
  from inside a transaction: the request would hold two connections; only `CredentialService` checks this at runtime,
  elsewhere it is up to the caller. Personal access tokens (Q-SEC-3): the app and scripts send `Authorization: Bearer
  gms_…`; `AccessTokenService` stores only the SHA-256 hash and never logs a token. Bearer requests and the token
  sign-in `POST /auth/tokens` go through the stateless filter chain (`ApiSecurity`): no session (a session cookie that
  comes along is invisible), no CSRF token, no cookie; sign-in and sign-out of the web session answer 403
  `SESSION_REQUIRED` with a valid token (401 with an invalid one). A valid token authenticates as the same
  `AuthenticatedUser` as a session (permissions read per request); any other token leaves the request anonymous, so
  public endpoints stay public and all others answer 401 with `WWW-Authenticate: Bearer error="invalid_token"`.
  `CurrentUser.accessTokenId()` tells token requests apart; `sessionOnly = true` on `@AuthenticatedEndpoint` or
  `@RequiresPermission` closes an endpoint to tokens (403 `SESSION_REQUIRED`, checked by `EndpointAccess` in the filter
  chain, OpenAPI `x-session-only`). D15: every endpoint that creates a credential (token, pairing code, password of
  another user, user) needs a web session, so that a token cannot leave credentials or rights behind that outlive its
  revocation; users and roles are administered from a web session only, tokens may read (`ArchitectureTest`: every write
  under `/api/v1/users` and `/api/v1/roles`, plus the allow-list `SESSION_ONLY_ENDPOINTS`). A web session is valid only
  while its user is active, has a password and still has the session generation the session was signed in with
  (`UserAccountService.findSessionUser`; `WebSessions.start` stores the generation at sign-in). Setting or removing a
  password by an administrator, deactivating and the own password change raise it: every change that must end a user's
  sessions calls `UserAccount.endSessions()` inside a transaction that locks the user row first
  (`UserAccountRepository.findForUpdateById`), then the Administrator role row if needed, never the other way round, and
  deletes the user's pairing codes in the same transaction; `PairingService.create` locks the same row and checks the
  generation. The own password change keeps the changing session signed in: it stores the new generation
  (`WebSessions.renewAfterPasswordChange`). Deleting the session rows afterwards is clean-up only. `USER_ADMIN` amounts
  to all rights (its holder can assign the Administrator role and set passwords); there is deliberately no "grant only
  what you hold" rule, it would not stop such a holder (D22). QR sign-in of the app (A01.1): `POST /auth/pairing` (web
  session) returns a one-time code `gmp_…`, valid five minutes; the QR code holds
  `grocman:pair?code=<code>&server=<percent-encoded base URL of the server as the browser sees it>`; `POST
  /auth/pairing/redeem` is public and stateless like `POST /auth/tokens`. Users are deleted only by
  `UserAdministrationService.delete` (tokens, pairing codes, login state in one transaction); other modules reference
  users by id without foreign key, like the audit columns. The exception is data that belongs to one user alone and has
  no meaning without them (the print list of labels): it references `user_account(id)` with a foreign key that deletes
  it with the user (`deleteCascade`); a record that only mentions a user never does. W24.4: no change may leave the
  installation without an active user who has a password and the Administrator role
  (`UserAccount.isSignInAdministrator`); changes of users, their roles, active flag or password go through
  `UserAdministrationService`, which serialises them on a lock of the Administrator role (`AdministratorGuard`), which
  refuses to run in a transaction not started as `READ_COMMITTED` (a joined outer transaction would count from a stale
  snapshot). Tokens from the token sign-in have `created_by` `null` (nobody is signed in yet; the row names its user).
  Web sessions are cookies (`GROCMAN_SESSION`); state-changing requests need the CSRF header `X-XSRF-TOKEN` with the
  value of the cookie `XSRF-TOKEN` (renewed at sign-in and sign-out; names in `security.api.SessionCookies`). Errors:
  401 `UNAUTHENTICATED`, 403 `FORBIDDEN`, `CSRF_TOKEN_INVALID`, `PASSWORD_CHANGE_REQUIRED`, `SESSION_REQUIRED`. Shipped
  data is named with `common.text.InstallationLanguage.text(key)` (Q-I18N-7).
- Every user action that changes several records runs in one transaction: `@Transactional` (Spring) on the domain
  service method, never in `api`. Optimistic locking conflicts return 409. `GlobalExceptionHandler` answers every
  concurrency failure (optimistic or pessimistic lock, lock timeout, deadlock, serialisation or snapshot-isolation
  conflict) with 409 `CONCURRENT_MODIFICATION` (lock waits and deadlocks also logged at WARN; SQLState 40003 stays a
  500): save an entity with the version it was checked against instead of reloading it. A write that a concurrent change
  can refuse and that should name its entries throws `ConflictException.concurrentWrite(fields, cause)`; the cause keeps
  the WARN line for lock waits and deadlocks. Races are tested with `testsupport.ParallelRequests.run(…)`. A race in
  which the second transaction must run into a lock of the first: `testsupport.HeldTransactions.race(first, second)`
  (`readCommitted(…)` for products and barcodes, else `defaultIsolation(…)`); the first stays open until the database
  reports that the second waits for it (`LockWaits`), never for a fixed time. A check that must see what others
  committed while it waited for a lock runs in `@Transactional(isolation = READ_COMMITTED)` and calls
  `common.domain.ReadCommitted.require(purpose)`, which refuses (`IllegalStateException`) to run in a joined transaction
  of another isolation. Used by `AdministratorGuard`, `PairingService`, `ProductService.create` / `update` and
  `ProductBarcodeService`; a caller with an outer transaction (bulk change, import) starts it as `READ_COMMITTED`.
- Settings (FM-SET): a module declares each setting as a `@Bean` of `setting.domain.SettingDefinition` in its `config`
  (`SettingDefinition.global(key, codec, default)`, `.perUser(…)`, `.secret(key, maxLength)`; optional
  `.readableByAll()`, `.changeableWith(Permission)`; default permission `SETTINGS_ADMIN`). Key `<group>.<name>` in
  camelCase, group `view` is reserved; value types from `SettingCodecs` (text, integer, decimal, boolean, choice, enum,
  enum set, time of day, time zone, currency). Values are canonical strings in table `setting`; a value never changed
  needs no row. A reset keeps the row with value `null`, so its version keeps counting; rows disappear only with their
  user. Read them through `setting.domain.SettingsService` (`timeZone()`, `currency()`, `weekStart()`,
  `value(definition)`, `userValue(definition, userId)`, `secret(definition)`): an in-memory snapshot replaced after each
  committed change, so reading costs no query (single instance). Every call may see a newer state than the one
  before: settings that belong together, above all a secret and the settings it is `sentTo`, are read from one
  `SettingsService.view()` (`SettingsView.value` / `secret`; a test pins it with
  `testsupport.SettingsReplacedWhileRead`). Inside a transaction settings are not transactional data: it can see two
  values of a setting, and its own change only by chance; never rely on either. Never use a constant time zone or
  currency:
  `SettingsService.timeZone()` / `currency()` (Q-NF-5). Changes go only through `PUT /api/v1/settings` and `PUT
  /api/v1/me/settings` (version per entry, `null` = never changed). A stored value is compared in its canonical form, so
  another spelling of the same value is no change for a bound secret. The answer names the settings a bound secret is
  sent to (`destinationKeys`, from `.sentTo(…)`); a client keeps no table of its own.
- Secrets (Q-SEC-9): `SettingDefinition.secret` values are encrypted with AES-256-GCM under a key derived (HKDF-SHA-256)
  from `GROCMAN_SECRET_KEY` (at least 32 characters; the application does not start without it, except profile `dev`
  with its public development key). The API returns only `stored`; writing `null` deletes, an absent `value` keeps it.
  Never log, return or put a secret into an exception or `toString`. A secret that no longer decrypts counts as not
  set.
- Files (E6, API-C-10): binary content lives in table `stored_file` and is uploaded with `POST /api/v1/files`
  (multipart part `file`, at most `FileService.MAX_SIZE_BYTES` = 10 MiB, else 413; JPEG, PNG, WebP, GIF, PDF, audio
  MP4/Ogg/WebM/MP3/WAV recognised from the content, never SVG or HTML). Other records keep the file id (foreign key to
  `stored_file`); read metadata with `file.domain.FileService.metadata(id)` / `exists(id)`, never load the content
  for metadata, store imported content with `store(name, bytes)`, and call `delete(id)` when the referencing record
  drops the file. Clients show `GET /api/v1/files/{id}`. Binary columns: Liquibase `LONGBLOB` with
  `@JdbcTypeCode(SqlTypes.LONG32VARBINARY)` (`bytea` on PostgreSQL, never `@Lob`, which becomes `oid`); on MariaDB
  the application switches the driver to server-side prepared statements (`file.persistence.MariaDbBinaryUploads`),
  otherwise escaped content can exceed `max_allowed_packet`; it is the only class that may use a JDBC driver's own
  classes (`compileOnly`, ArchUnit). `delete(id)` flushes first, so clearing the reference and
  deleting the file in one transaction works.
- Delivery (E3, module `delivery`): the backend serves the built web UI from `GROCMAN_WEB_DIR` and the APK from
  `GROCMAN_APK_FILE`; the image sets both (`/app/web`, `/app/download/grocman.apk`), a backend without them answers
  404. `delivery.domain.WebUiDirectory` checks the directory at start (exists, has `index.html`, no file-system root;
  else one WARN and no web UI) and delivers only files whose real path lies inside it. Every path outside
  `delivery.domain.WebDelivery.EXCLUDED_PATTERNS` (`/api`, `/actuator`, API documentation, `/download`, `/error`; for
  the fallback in any case) is a file of the web UI or, if it does not look like a file, `index.html` (history
  mode; `/` too, through the same resource handler, never a forward); `/assets/**` is cached as immutable,
  everything else `no-cache`; the web UI gets `WebDelivery.CONTENT_SECURITY_POLICY` and the other headers of
  `ApiSecurity.webUiHeaders`. The APK download answers an unsatisfiable range with 416 without body. `GET /download/grocman.apk` is public (`@PublicEndpoint`), outside the
  OpenAPI contract. The backend's build and tests never need `web/dist` or an APK (fixtures in
  `src/test/resources/delivery`). Image: `scripts/build-image.sh` (build context: the repository root); CI:
  `.github/workflows/ci.yml` (actions pinned to a commit SHA, publishing only for `main` and `v*` tags).
- Shipped master data (Q-I18N-7) is created by a `*Bootstrap` in the module's `domain`, started from its `*Config`
  as `SmartInitializingSingleton`. "First installation" is read from the data itself (keys: no key type with a
  `shipped_key` exists; shipped rows that cannot be deleted prove it), so renamed or deleted shipped data never comes
  back. Instances starting at once are separated by unique constraints; a loser repeats its attempt in a new
  transaction, with growing random pauses, at most `common.domain.StartupAttempts.MAX_ATTEMPTS` times, then the start
  fails with an ERROR (`key.domain.KeysBootstrap`, `security.domain.SecurityBootstrap`). Shipped names are texts
  `common.<…>` in `i18n/<module>_*.properties`.
- Keys (`key`): booking types are the enum `common.domain.BookingType` (it lives in `common` so that shared answers can
  name it, like `common.domain.UnitKind`); a booking dialog reads `BookingTypeService.setup(type)` (key type, required,
  active keys, default). A module that uses keys (products, bookings) declares a bean implementing
  `key.domain.KeyUsageCounter`: the key module then refuses to delete used keys (FM-K-3, 409 `KEY_IN_USE`) and shows the
  counts; reference `booking_key(id)` with a foreign key as well and name that foreign key in
  `KeyUsageCounter.foreignKeys()`: a deletion it refuses because of a concurrent use is then `KEY_IN_USE` /
  `KEY_TYPE_IN_USE` too, not the generic `CONSTRAINT_VIOLATION`. A shipped key is found again, whatever it is called
  now, through the enum `key.domain.ShippedKey` (the bootstrap's source too):
  `BookingKeyService.findShipped(ShippedKey.INVENTORY_REASON_INITIAL_STOCK)` (or `PURCHASE_KIND_…`, FM-P-6); it may be
  inactive, and it is empty once the user deleted it. `GET /booking-types` marks shipped keys (`keys[].shippedKey`) and
  says for `INVENTORY` and `PURCHASE` what the creation of a product books its first stock with (`initialStockKey` with
  `state` `OFFERED`, `INACTIVE`, `OTHER_BOOKING_TYPE` or `DELETED`): in every state but `OFFERED` the creation takes no
  key in its place. A required key type always has an active key (422 otherwise).
- Units (`masterdata`, FM-U): amounts are converted only through `masterdata.domain.UnitConversionResolver`: `resolve`
  (422 `CONVERSION_NOT_FOUND` without a path, 422 `CONVERSION_OUT_OF_RANGE` beyond `DECIMAL(15,4)` or when an amount
  would round to 0), `tryResolve` and `tryResolveAll` for display (no exception, one load of the conversions per call
  however many amounts). Arithmetic is exact and rounded once, half up, to 4 places; there and back use the same path.
  Never convert by hand or assume 1:1. The one place that chooses between the levels (barcode, product, parent product,
  global) is `UnitConverter.chooseConversions`. A more specific conversion replaces a global one between measures
  (`UnitKind.isMeasure`) only for exactly the same pair; a global conversion with a COUNT or PACKAGE unit is only an
  assumption and goes as soon as the more specific conversions, together with the global ones between measures, already
  connect its two units (D32). Scope, product and barcode of a `UnitConversion` are set by its factory methods and never
  change. A request names a unit by id or abbreviation (API-C-9): `UnitService.requireReferenced(UnitReference)`;
  abbreviations are therefore unique by comparison key and never digits only. Responses show a unit as `UnitRef` (name,
  plural, abbreviation, decimals, kind). Which units an amount of a product can be entered in is decided only by
  `EnterableUnits` (`GET /products/{id}/units?productBarcodeId=`); `EnteredUnits` accepts by the same rule. A dialog
  asks once per product and package and never offers another unit; the order of that list proposes nothing: the unit a
  dialog proposes comes from its preview. A shipped unit is found again through the enum `ShippedUnit`
  (`UnitService.findShipped`); it is empty once the user deleted it. Shipped units can be deleted, so their first
  installation is recorded in table `shipped_data`.
- Master data with a name (`masterdata`, FM-L, FM-ST-1: locations, stores, product groups, states, actions): the
  services save and delete through `masterdata.domain.NamedRecords` (a taken name is 409 `NAME_NOT_UNIQUE` on
  `name`; a deletion refused by a foreign key is the record's `*_IN_USE`, or `CONCURRENT_MODIFICATION` if only a
  store's order row refers to it); lists sort names by the comparison key (`NamedRecords.sorted`) and search with
  `persistence.RecordFilters` / `LikePatterns`. `common.domain.UniqueViolations` is the only place that recognises a
  violated constraint by its name: `translate(write, name, conflict)` for unique constraints, `isViolated` also for a
  foreign key. A module that uses master records (units, container types, locations, stores, product groups, states,
  actions, products) declares one bean of `masterdata.domain.RecordUseCounter` per `RecordUse`
  (`RecordUseCounter.of(use, groupedQuery)`) and references the table with a foreign key as well; `RecordUses` sums
  the counters: a used record is not deleted (409 `UNIT_IN_USE`, `LOCATION_IN_USE`, `PRODUCT_IN_USE`, …) but
  deactivated, and responses show the counts. Counters run one grouped query in the caller's transaction and take no
  locks. Colours are `#RRGGBB`: requests validate them with
  `@Pattern(regexp = Colors.PATTERN)` (`common.validation.Colors`), entities store `Colors.normalize(color)` in a
  `VARCHAR(7)`.
- Order endpoints: `PUT …/order` takes the complete list with versions (`masterdata.domain.Reordering`): a record
  twice is 400 `DUPLICATE`, a list that does not name exactly the current records is 409 `ORDER_MISMATCH` (keys:
  `KEY_ORDER_MISMATCH`), a stale version is 409 `CONCURRENT_MODIFICATION`. `PUT /product-groups/order?storeId=` saves
  a store's own order, where groups not placed yet are sent without version; `DELETE /product-groups/order?storeId=`
  returns to the default order and needs no version.
- Query parameters (API-C-5, D67) are read by one rule for the whole API, in `common.api` (`QueryParameterCheck`,
  `QueryParameters`, `QueryParameterBinding`, `QueryValues`); never check their form in a controller or filter, never
  add an `@InitBinder`. Only the query is bound, never headers, cookies, path values or parts of a form. A known
  parameter that is empty, repeated although single-valued, written with an index, a dot or in another case, of the
  wrong type or with white space around its value (allowed only around a single free text) is 400 `INVALID` on its name.
  An unknown name is ignored by `GET` and `HEAD` and refused by every changing method (400 `UNKNOWN_PARAMETER`), so a
  client never sends an undeclared parameter with a change. The same holds for every part of a multipart form, with or
  without a file name: file parts are declared with `@RequestPart`, a part named like a query parameter is `INVALID`,
  any other is `UNKNOWN_PARAMETER`. "Any" is an absent parameter. Lists take a repeated name or one text with commas,
  not both (only `sort` may mix). An undecodable query, an empty name and whatever Spring Security's firewall rejects
  are 400 `MALFORMED_REQUEST`, inside Spring MVC (`SecurityExceptionHandler`, `GlobalExceptionHandler`) and in the
  filter chain (`RejectedRequests`), never logged with the raw text. The form is checked before the permission (400
  before 403 `FORBIDDEN`), after 401 and the 403 answers about the session. Query objects are records with
  `@ParameterObject`. `QueryParametersIT` walks every operation of the contract, so a new endpoint is covered by itself;
  what only a real Tomcat does is in `QueryParametersContainerIT`.
- Reference lists the stock page and the booking dialogs choose from are readable with
  `@RequiresPermission({Permission.MASTERDATA_READ, Permission.STOCK_READ})` (D63); `ReferenceListAccessIT` holds the
  complete list and fails when an endpoint is opened or closed without it. Price history, export, nutrition, labels and
  barcode lookup stay closed to `STOCK_READ`.
- Uploaded pictures (FM-L-2, FM-P-9): logos and product pictures go through
  `masterdata.domain.PictureImages.prepare(PictureUse, bytes)`: type, size, pixels and, for JPEG,
  segments and scans are checked before `javax.imageio` decodes anything (`JpegSegments` must walk the markers
  exactly as the JDK's decoder does; a JPEG the decoder keeps in memory as a whole may have at most 12.5 megapixels,
  400 `IMAGE_TOO_COMPLEX`), and the result is written anew without metadata, at most `PictureUse.maxEdge()` px:
  logos (256) always PNG, product pictures (1,024) JPEG, or PNG when the scaled picture has a pixel that is not fully
  opaque. `DecodingQueue` decodes, scales and encodes one picture at a time for all uses; with 4 uploads waiting, or
  after 20 s, the upload gets 409 `CONCURRENT_MODIFICATION`. Decoding happens outside any transaction. Never decode
  an uploaded picture another way.
- Products (`masterdata`, FM-P): a record chosen anew must be active (400 `REFERENCE_INACTIVE`), the one a product
  already has may be inactive. A referenced record deleted while the product is saved is 409 `CONCURRENT_MODIFICATION`:
  a new foreign key of `product` is added to `ProductService.REFERENCE_FOREIGN_KEYS`. The one-level parent rule (FM-P-2)
  locks parent and product in id order (`READ_COMMITTED`, see `ReadCommitted`). `neverExpires` (D35): the product has no
  due date; the four day fields must then be absent and the chill mode must not be `DAYS_BEFORE_DUE` (400
  `NEVER_EXPIRES` on the field). An empty due date means "never expires"; never store or return a far-off date instead.
  A picture is prepared with `ProductPictureService.prepare` outside any transaction, then stored with
  `ProductService.attachPicture`. Other modules read tags with `BookingKeyService.findTags`. Settings that name a record
  hold its id, 0 = none; a default that is missing or inactive counts as none, also the default nutrition unit. Barcodes
  (FM-P-4): `BarcodeCodes` alone decides what a barcode is (1 to 64 printable ASCII characters without `/ \ ; %`, at
  least one letter or digit, white space removed, never `grocman:…` or `grcy:…`) and when two are the same (`key`: case
  ignored, 12 to 14 digits compared as GTIN-14); check `isValid` before every lookup by `key`, and clients trim, check
  and percent-encode a scanned text before `GET /barcodes/{code}`. The conversion "1 purchase unit = content" belongs to
  its barcode and is written only by `BarcodeConversions`, at every save of the product or the barcode: for a purchase
  unit of kind COUNT or PACKAGE, without a purchase unit only for a stock unit of kind PACKAGE (D40);
  `/unit-conversions` shows it read-only (422 `BARCODE_CONVERSION_READ_ONLY`). Every change of a product, its barcodes
  or its conversions locks the product row first (`ProductRepository.findLockedByIdIn`) and runs in `READ_COMMITTED`.
  `NutritionService.ofAmounts` takes the `ConversionContext` of the same product (another one is an
  `IllegalArgumentException`), converts unrounded and reports an amount it cannot compute as a `NutritionGap`, not as an
  error.
- Several products at once (FM-P-7, W06.4, W06.5): `PATCH /products` (`ProductBulkService`) and the CSV import
  (`ProductImportService`) both go through `ProductBatch`, the rules of a single save (`ProductRules`) judged by what
  all rows make of the products together, all or nothing, at most 500 products per `PATCH` and 2,000 rows per CSV file;
  products and the parents chosen are locked in the order of their ids (`ProductRules.lock`), references are found
  together (`ProductReferenceFinder`: a fixed number of statements however many rows). Never write a second way to
  change many products. Errors are staged (JSON types, each value by itself, then ids, versions, names, references and
  rules between fields); nutrition problems are warnings that refuse nothing (`NutritionCheck`). CSV (`ProductCsv`,
  `ProductColumn`, `ProductCellReader`): the export is the format of the import; a row names its product by id or name
  (`ProductImportMatcher`), a parent as it is called after the import; an absent column leaves its field, an empty cell
  clears it; a product or parent renamed or deleted while the import waited for its lock is `CONCURRENT_MODIFICATION` at
  its cell. State transitions (FM-ST-1) are maintained per product by `ProductTransitionService`, which locks the
  product row and runs in `READ_COMMITTED`.
- Prices (`masterdata`, FM-PR, D44): an entry stores what was observed (price of a package, its amount and unit,
  optionally its barcode, store, date) and, frozen when it is recorded, how much of the stock unit the package held
  (`stock_amount`, `DECIMAL(21,10)`: a step of a calculation, no amount of the stock). Every price per unit comes from
  `PriceConversions`: the price of the package divided by that content in exact arithmetic (`Quotient`,
  `ExactConversion`), rounded once, half up, to 4 places; never calculate with a rounded price per unit, statistics
  included. Read in another unit, a barcode says only what its own package holds: an entry recorded in the package unit
  of its barcode becomes that content through the barcode's own conversion, everything else converts with the context of
  the product only. A `PATCH` freezes the content anew only when amount, unit or barcode change. Only entries of source
  `MANUAL` are changed or deleted (422 `PRICE_NOT_MANUAL`). Other modules read prices through
  `PriceHistoryService.lastPrice(productId, storeId)` / `lastPrices(productIds, storeId)` and
  `LastPrice.priceOf(amount)`, never the column `price_per_unit`.
- Prices of purchases (`masterdata`, FM-PR-2, FM-PR-5, FM-P-4, D62): a purchase records and withdraws its prices only
  through `PurchasePrices`, in its own transaction, by the number of the transaction, never through the stock entry (a
  merge can empty its barcode). `product_barcode.last_price` is derived, never set: `BarcodePrices.follow` takes the
  latest purchase that counts, unless the price typed in by hand (`TypedPrice`) is newer (typed on a later day, or the
  same day after that purchase was recorded); never recognise the origin of a price by its amount. Last prices from
  before the upgrade count as typed on 1900-01-01, so every purchase replaces them. A purchase with a price raises the
  version of its barcode: a test or a dialog that changes a barcode afterwards reads it again. `PriceProposals`
  proposes, in this order: barcode at the store, product at the store, last price of the barcode for whole packages,
  product anywhere; a proposal is never booked by itself.
- Names in requests of scripts (API-SCRIPT-2, D62): resolved by `RecordNames` before the locks (`LineNames` in
  `stock.api`); a line gives each record once, by id or by name (`@RecordsGivenOnce`); a name that cannot be resolved is
  422 `NAME_NOT_RESOLVED` with up to 10 `candidates`, and a correction reports it after closed entries and the shape of
  the lines. Similar names are found only by `NameSimilarity`, for the barcode lookup too; words written together count
  only when one name contains every word of the other exactly, with at most two linking letters left over. A constraint
  that judges several properties reports its codes with `common.validation.FieldCode`.
- Labels (`label`, FM-QR): `LabelCodes` alone decides what the code of a label is (`grocman:p:<id>`; `grcy:p:<number>`
  for labels printed by Grocy, found through the one bean of `label.domain.GrocyProductNumbers` that the import module
  declares) and reads it like a barcode; `ScanService` resolves any scanned text, label or barcode. `LabelGeometry` is
  the one source of the PDF, the preview and the check of a format (code with quiet zone and text must fit the label,
  the line width grows with the font size; nothing is ever drawn outside the label); sheets are drawn only by
  `LabelPdf`, in exact millimetres. Texts are measured only with `LabelFont` (the embedded font: characters and their
  ink) and put into drawing order by `VisualOrder`, so preview and PDF wrap alike; Arabic is not joined (D42). A label
  shows the stored label text of its product: an unsaved one is accepted by the preview only (400 `LABEL_TEXT_UNSAVED`
  on a print). The print list belongs to its user; its entries are technical records (emptied with one bulk delete) that
  go with their user and their product (`deleteCascade`), so they never count as a use of a product. Shipped formats
  (`ShippedLabelFormat`) are created once (marker `ShippedDataSet.LABEL_FORMATS` in `shipped_data`) and are ordinary
  formats afterwards: changeable, deletable, never looked up by code. The setting `LabelSettings.DEFAULT_FORMAT` holds
  the id of a format, 0 = none.
- Data of the database that all requests share in memory (settings, texts) is held only by
  `common.domain.CommittedSnapshot`, never by a field of its own: only a load that provably includes the commit is
  shared (outside any transaction, or right after a commit on the connection of the finished transaction), and a read
  inside a transaction while the copy is outdated gets that transaction's own view, kept until it ends and never
  shared. Whoever changes the data calls `changed()` inside the changing transaction, before its commit begins; the
  copy is outdated once a commit was attempted, also when its answer was lost or another synchronization failed after
  it. `Refresh.AFTER_COMMIT` is only for a loader that reads projections in one statement; one that reads entities
  uses `AT_NEXT_READ`. `load()`, and so `SettingsService.loadAtStart()` and `DatabaseMessageResolver.refresh()`,
  throws inside a transaction. Tests of a lost commit answer import `testsupport.LostCommitAnswers` (a context of
  its own). On this project's Windows machines a Gradle filter that matches a file name in `backend/` (`--tests
  '*Setting*'` → `settings.gradle.kts`) silently selects nothing: use package patterns
  (`'de.tiktak.grocman.setting.*'`) and check the number of tests that ran.
- Barcode lookup (`barcode`, FM-BC, FM-P-5, FM-P-9): a built-in service is one Spring component implementing
  `BarcodeLookupProvider`; its row in `barcode_provider` (active, order, time limit, key) is created at the next start
  (`BarcodeProvidersBootstrap`), shipped services are deactivated, never deleted or renamed; services configured by the
  administrator (address with the barcode placeholder, headers, one `JsonPath` per `LookupField`) are rows only
  (`ProviderRegistry` brings both together). `WebRequests` (`HttpWebRequests`, Apache HttpClient 5) is the only way to
  other servers: `http`/`https` only, the address checked by `AddressRules` on what the name resolves to when the
  connection opens (`NetworkScope.PUBLIC` for every address a third party chose, `HOME_NETWORK` only for a service an
  administrator configured), no redirects, cookies, proxy or repetition, one time limit and one size limit per request;
  never call it inside a transaction, and tests replace it by a server of their own, never a real service. The contact
  in the User-Agent is `ProviderRegistry.PROJECT_ADDRESS` unless the administrator names another (D34). Keys and all
  header values are encrypted per service and place (`ProviderSecrets`), never returned (`…Stored` flags only) and never
  logged; `SecretMask` hides them in everything that leaves the server (test answer, messages, log), and a result field
  that holds one is dropped; one that no longer decrypts counts as not set. A service that is asked comes only from
  `ProviderRegistry.active()` / `get(id)`: they read row, headers and paths in one `REPEATABLE_READ` view and refuse
  to join a transaction of another isolation, because a secret read in another statement than its destination could
  be sent to the old address (Q-SEC-9). Whoever stores a secret apart from the setting or column that says where it
  goes reads both in one statement or one such view. What a service sent is cleaned by
  `ServiceTexts` (anybody can edit these databases); the content of a package is read only by `ContentText`: the whole
  text must be understood, an ambiguous number or any other word gives no amount, never a guessed one (the conversion of
  the package is made from it). The services of one family share a `RequestBudget` in memory. `BarcodeLookupService`
  looks among the own products first, changes nothing but the cache and runs outside any transaction; picture and origin
  of the data are taken over by `LookupTakeoverService` from what the service itself said (cache, or asked again), never
  from an address a client sent; the origin (D34 b) is recorded by `LookupSourceService` and goes along when a product
  is copied.
- Stock (`stock`, FM-S, FM-BK): `StockLedger` is the only writer of stock entries, transactions and rows (exception:
  `StockEntryDetails` for note, container type and tare). Each booking type is a service of its own on top of it, in
  files of its own, in one `READ_COMMITTED` transaction: it locks the products, then the entries, each in the order of
  their ids (`RecordReferences.lockProducts`, `StockLedger.lock`, which also loads what the entries refer to, so nothing
  is loaded per line: `StockStatementCountsIT`), checks the head with `BookingHeads`, describes one `EntryChange` per
  entry, calls `StockLedger.book` and answers through `StockViews`. A new entry has an amount above 0; the amount 0
  closes an entry. Every row records the content of its entry before and after (`EntryContent`): a new field of an entry
  goes into `EntryContent` and its `restored` (`ReversalIT` fails otherwise), and `ReversalService` works from the rows
  alone, so a new booking type needs no code there. Container type and tare are restored together. New foreign keys of
  stock tables go into `StockLedger.REFERENCE_FOREIGN_KEYS`.
- Booking requests (FM-BK-6, D54): every booking `POST` requires `Idempotency-Key` (a UUID) and runs through
  `BookingRequests.once(key, operation, request, booking)` outside any transaction, returning its `BookingAnswer`: the
  first and every repeated answer are the same stored bytes, so the controller names the response class with
  `@ApiResponse`; the operation is part of the fingerprint; with `preview=true` nothing is booked and no key is needed;
  the answer is 200. The records go with their user (`deleteCascade`) and after 30 days (`IdempotencyCleanUp`, daily,
  user by user, taking `UserDirectory.lock(userId)` first as the deletion of a user does; whoever changes records in
  bulk that go with their user does the same, before any other lock). The app sends `X-Grocman-Client: ANDROID`; nothing
  but the display depends on it. Tests that book use a user that exists in the database: `TestUsers.existing(…)`, not
  `withPermissions(…)`.
- Amounts, times and prices of bookings: `occurredAt` up to `BookingHeads.CLOCK_TOLERANCE` ahead counts as now, later is
  400 `DATE_IN_FUTURE` (D52). The units of all lines are read once with `UnitService.findReferenced` and checked with
  `EnteredUnits.find`; an amount that does not convert is a field error of its line (`EnteredUnits.stockAmount`:
  `CONVERSION_NOT_FOUND` on `unit`, `CONVERSION_OUT_OF_RANGE` on `amount`), reported with all others. The price per
  stock unit of an entry has 16 decimals (`EntryPrice`, D50): never calculate with the `pricePerUnit` of a response, and
  a second amount comes only from `StockAmounts`. Changing the stock unit is the next bullet.
- Changing the stock unit (FM-U-6, D68): `masterdata.domain.StockUnitChanges` alone decides, for the single save, the
  bulk change and the CSV import; `stock.domain.StockUnitConversion` (hook `StockUnitFollower`) converts the open
  entries, each with its own barcode, exactly and rounded once, with their value kept, and one without a way refuses the
  change (`STOCK_UNIT_NOT_CONVERTIBLE`, `STOCK_UNIT_OUT_OF_RANGE` on `stockUnitId`). Used-up entries and bookings keep
  their unit, are never converted and refuse nothing beside open ones; a product with nothing but a history needs one
  way (a conversion of the product, or the barcode of one used-up entry). `StockLedger.restate` is the only change of an
  entry without a row and publishes no `StockBooked`. An amount of the product that is not sent is converted by the
  product's conversions or refuses the change (`CONVERSION_NOT_FOUND` on it); a new amount of the product in the stock
  unit goes into `StockUnitChanges` and `NamedAmounts`. The contents of barcodes are not lost by the change: the unit of
  the package stays (`PACKAGE_UNIT_REQUIRED` on `purchaseUnitId`), and another purchase unit alone is refused
  (`PACKAGE_CONTENT_IN_USE`, `PackageContents`, FM-U-3, D81) while a stock entry, a booking or a price is recorded in
  the package unit of a barcode, unless a conversion of the product, its parent or a global one gives exactly the same
  content (known limits: that conversion deleted afterwards, the parent removed afterwards, the kind of a unit changed).
  Never read the amount or price of a closed entry in the product's present unit: its `pricePerUnit` and `value` are
  absent while the units differ, and a reversal of a booking in another unit is 422 `REVERSAL_UNIT_CHANGED`. Initial
  stock (FM-P-6): `POST /products` books `initialStock` in its own transaction through the hook `InitialStockBooker`,
  planned and checked by `PurchasePlanner.review` before the product is saved; it needs `STOCK_BOOK` besides
  `MASTERDATA_WRITE`, and `initialStockBooking` without lines is 400 `NOT_APPLICABLE`. There is no `Idempotency-Key`:
  the unique name prevents a double booking only while a product has that name. The answer names the booking
  (`initialStockBooking`: id and type) and the product its `createdAt`. `POST /products/preview` (D81) runs the steps of
  the creation in a transaction of its own and takes it back (never inside another one: `IllegalStateException`). It
  only reads name and codes: what it saves claims neither (`claimNoName`, `claimNoCode`), so previews never make a
  creation fail (`ProductPreviewRacesIT`); whoever adds a unique key to what a creation saves does the same for the
  preview. It refuses what the creation refuses, except what is missing in a line, a missing key (`keyRequired`; never
  the default key), a missing freezer confirmation (`notFreezable`), and a line without unit whose purchase unit does
  not convert: it is shown in the stock unit, and the creation refuses it unless the unit is sent. The client of a
  booking is read through `common.api.ClientHeader` and `BookingSource.of`.
- Key figures of a product (W04.2, D73) come only from `ProductFiguresService` (`GET /stock/products/{id}`,
  `STOCK_READ`): stock from `ProductStockService`, the average from `PriceHistoryService` (the mean of the price history
  over its default period, absent without `MASTERDATA_READ`, D63), the last purchase from the journal (`LastPurchases`:
  latest effective day, a missing one being that of the booking, then the one recorded last), usage from `JournalPart`
  sums (`ProductUsages`, today and the 29 days before, of the installation). What cannot be computed is absent or in
  `notConverted`, also what all of a unit together would round to 0; an amount of 0 means that nothing was booked. Child
  products are not added. Entries of a product are added up only by `EntrySums`. `stockFigures` (open entries, opened
  amount, value and how far it is known) follow the totals of the stock overview (`StockValues`).
  `averagePrice.readable` is in the unit 1,000 times as large when prices are too small to tell apart, the first by name
  when there are several: `ReadablePriceUnits` and `web/src/features/products/priceUnit.ts` follow one rule, change both
  together. The first moment of a day comes from `InstallationCalendar.startOf`. Other modules show stock in their
  answers through `masterdata.domain.StockOfProducts` (`product.stock` at `GET /barcodes/{code}` and `GET /scan`), which
  is empty without `STOCK_READ`: the property is then absent, never a 403. A refusal for missing stock always carries
  `missing`; `BlockingRecord.type` is a `BookingType`; the journal can be asked for one transaction (`transactionId`),
  `GET /stock` for one product or entry.
- Dividing stock (`stock`, FM-BK-10 to FM-BK-13, D57): a part of an entry becomes an entry of its own only through
  `EntryDivision` (the whole amount changes the entry itself; a part inherits content, product, barcode, store, state
  and note, never `externalRef`; a content amount of 0 is an `IllegalArgumentException`, so a booking type whose result
  can round to 0 checks it itself and answers with a field error). A booking type that takes amounts from named entries
  runs through `EntryBookings` (lock, plan, book or preview) and reads its amounts with `EntryAmounts.take`, a thin
  layer over `RequestedAmounts`: amount and unit both absent mean everything there is, and refusals name the line. What
  changes about a part is a `PartChange`; opening has the same effect in every booking type (a split part marked opened
  gets what an opening gives, but is not moved to the consume location). A split names only the parts taken out; the
  rest has no amount.
- Dates of divided stock (D57): due dates of opened, frozen and thawed stock come only from `DueDates.proposal`, for
  purchases too, and whether something is frozen or thawed only from `FreezerPassage`. In a freezer opening changes no
  due date; what is open when it is thawed gets the earlier of the thawing limit and day of thawing +
  `dueDaysAfterOpen`. `chillFrom` follows a due date changed by the booking only with `DAYS_BEFORE_DUE`
  (`ChillDates.following`), else it stays. `useDefaults=false` leaves the due date of an existing entry as it is. The
  day is that of the installation (`BookingDayIT`). Stock that is not freezable gets into a freezer only with
  `confirmNotFreezable` (400 `NOT_FREEZABLE` on it). A preview refuses whatever the booking refuses, except this
  confirmation (shown as `notFreezable`), a missing key (`keyRequired`), for withdrawals only stock that is not there
  (shown as data, D58), and for found stock of a correction a missing amount, unit or location (it gets the proposals of
  a purchase, D59), and for a purchase or found stock a line without unit whose purchase unit does not convert (shown in
  the stock unit, D62): integration tests send refused requests through `DivisionClient.refused`, which checks both.
- Withdrawals (`stock`, FM-BK-8, FM-BK-9, D58): consumption and spoilage are one `WithdrawalService`. The order "use
  first" (FM-S-4) exists once, in `StockChoice.USE_FIRST` (an unknown purchase date comes last). A line for a product
  takes only stock without a state unless it names one, wherever it is stored; a line for an entry never goes on with
  the next entry and is served before the lines for products; all lines of a request share one `StockChoice`, so nothing
  is counted twice. The products are locked first, all at once in the order of their ids; only then are the open entries
  looked up and locked. An entry has one row per booking: entered amounts of one unit add up, different units give no
  entered amount. The value withdrawn is not stored: it follows from the row (D50).
- Amounts taken out of the stock, by whatever booking type, are read, converted, shared among the lines and checked only
  by `RequestedAmounts`. What is not there is a `StockShortageException`: 422 `INSUFFICIENT_STOCK` for a product
  (`INSUFFICIENT_STOCK_IN_STATE` on a line that names a state), `STOCK_AMOUNT_EXCEEDED` for an entry, always with
  `errors` and `shortages`, both from `Availability`, which the preview of a withdrawal uses too. `missing` is exact and
  in the stock unit; a client never computes it from `availableAsEntered` (rounded, for display). An entry used up is
  found only by `EntryBookings.requireNoneUsedUp` and is reported, in a preview too, before every other rule except the
  form of the single values and the `Idempotency-Key`. A test that counts the statements of bookings takes the smaller
  of two measurements: ids come in blocks of 50.
- Corrections (`stock`, FM-BK-16, D59): `CorrectionService` books the counted amount of an entry together with the
  `version` the count was made against (a stale one is 409 on `lines[i].version`); the row stores the difference.
  Amount, due date and `chillFrom` can be corrected, nothing else. Stock that was found is planned by `PurchasePlanner`
  like a line of a purchase (same rules, proposals and freezer confirmation) but writes no price entry. Refusals come in
  the order of every booking: `Idempotency-Key` and the form of the single values, then closed entries
  (`EntryBookings.requireNoneUsedUp`), then the shape of the lines, then everything else.
- What a booking request says beyond its values (D57, D62, D66, D72): a request that names entries may carry the
  `version` the user has seen: `EntryBookings` compares it (`requireUnchanged`: 409 on `….version`, after closed entries
  and before every other rule; absent: the entry is taken as it is). A correction uses the same comparison
  (`EntryBookings.outdated`) but reports it after its 400s (D59); never compare versions of entries by hand.
  `leaveEmpty` names the fields the user has left empty on purpose (`EmptyField`, `EmptyFields.check` with the fields
  possible at that place), never JSON `null` or a `clear…` flag: they get no proposal, absent ones do; a field that is
  given as well, or cannot be left empty there, is `NOT_APPLICABLE` on `leaveEmpty[i]`, a field named twice is accepted,
  and an empty list says nothing. What counts from an empty field is not proposed either (without `PURCHASED_ON` no date
  that counts from the purchase, without `DUE_DATE` no `chillFrom` counted back from it, without `CONTAINER_TYPE` no
  tare); opening and freezing have a day of their own, that of the booking, so their due dates are proposed without a
  purchase date too. Dates of divided, merged and changed stock are `EnteredDates`: a given `chillFrom` wins over
  `ChillDates.following`. The preview of a purchase or of found stock proposes the purchase unit only if it converts for
  the line (`PurchasePlanner.withUsableUnits`), else the stock unit; the booking of a line without unit is then
  `CONVERSION_NOT_FOUND` on `unit`, and an amount too large for the purchase unit stays `CONVERSION_OUT_OF_RANGE` in
  both (`DivisionClient.refused` is not for this case: such a test asks for each answer). Statuses of a content that is
  not booked yet come from `StatusRules.of(EntryContent, DueType)`. A client that went away while its answer was written
  is recognised only by `common.error.LostConnections`, by the types of the causes: one DEBUG line, no answer; other
  answers that cannot be written stay ERROR and 500.
- Several stock entries at once (`stock`, W06.6, FM-BK-11, FM-BK-16, D76): `PATCH /stock-entries`
  (`StockEntryBulkService`, at most `MAX_ENTRIES` = 500, all or nothing) changes entries by the rules of the single
  bookings, never by a second way: moves become one `TRANSFER` transaction, corrections of amounts and dates one
  `INVENTORY` transaction after it, and note, container type and tare go through `StockEntryDetails`. One save can so
  make two transactions, which are reversed separately, the correction first (422 `REVERSAL_BLOCKED` otherwise). The
  `Idempotency-Key` is required except for a preview, also when only a note or a container changes. The date rule of
  corrections is `DateCorrection`, for both ways; a named entry that is unknown, used up or named twice is refused alike
  everywhere (`EntryBookings.refusal`). `StockLedger` takes an entry it has itself written in this transaction as
  locked. A `Patch` is written to JSON only for the fingerprint of the `Idempotency-Key` (`common.api.PatchSerializer`:
  `[]`, `[null]`, `[value]`), never in an answer.
- A changed tare of a container type (W08.4, FM-CT-1, FM-CT-2, D76): `PUT /container-types/{id}` with
  `stockEntriesFollow` (which needs `STOCK_BOOK` besides `MASTERDATA_WRITE`: 403 and nothing changed otherwise) lets the
  open entries follow whose tare is the one the type had before; there is no stored mark, so a tare typed by hand that
  equals it follows too, and an entry with another tare or none keeps what it has (`GET /container-types/{id}/tare-use`
  counts both). The hook is `masterdata.domain.ContainerTareFollower`, implemented by `stock.domain.ContainerTares`, in
  one `READ_COMMITTED` transaction: the products are locked first, the entries looked up and locked only then, in the
  order of their ids, and the type is written last; an entry of a product that was not locked and turns up at the second
  look is 409 `CONCURRENT_MODIFICATION`. No journal row is written and the versions of the entries rise, so a correction
  made against an older version is answered with 409. Known limit: an entry committed after the look-up keeps the old
  tare, and a change of the tare alone locks nothing.
- Merging and state changes (`stock`, FM-BK-14, FM-BK-15, FM-ST-4, D61): what entries poured together become is decided
  only by `EntryMerge` (a date that an entry lacks never displaces one that another has; container type, tare, note and
  `externalRef` are the target's), what a transition makes of an entry only by `StateChange`; both run through
  `EntryBookings.book(command, planner, changes)` and `previewed`, with the head of every preview from
  `BookingHeads.preview`. Store and barcode of an entry belong to its `EntryContent`: a merge empties what its entries
  do not agree on, and a reversal restores it; read them from the content (`e.content.store`), never from columns of the
  entry. Prices of results come only from `EntryPrice`: `mean` (a share without price leaves the mixture without price,
  shown as `priceMissing`; the one place of that rule), `ofResult` (the value stays, FM-ST-4), `isStorable`, and
  `valueChange` for the `value` of a row, which is the value of the entry afterwards minus before and not amount times
  price. A state change names the action; its transitions are found with `ProductTransitionService.findForActions`, and
  the days of the transition win over the product's freezing and thawing days. Field paths of lines are built only with
  `FieldPaths`. Whoever saves a `StockEntry` outside a booking locks it with `StockLedger.lock` first. Merges and state
  changes refuse in an order of their own (D61): closed entries, then stale versions (merge) or a missing transition
  (state change), then the 400s together, then stock that is not there.
- Journal (`stock`, FM-BK-18, W21, D59): what a booking type counts as in the sums (inflow, consumption, spoilage,
  corrections up and down, nothing) is decided once, by `JournalPart`, in a `switch` without default, so a new
  `BookingType` does not compile until it is assigned; reversed transactions and their reversals count nowhere, rows
  without price are counted in `rowsWithoutPrice`, never valued with another price. List, `/totals` and `/export` share
  `JournalListFilter` (the parameters as sent; a form it cannot use is 400 `INVALID` on the parameter) and
  `JournalFilter`. Every row names the amount of its entry before and after (`amountOld`, `amountNew`). `enteredAmount`
  of a state change is what went in only at a row with `amountOld`; at the row that created its entry it is the entered
  result, and the web says "went in" only at the former. The columns of the CSV export are the enum `JournalColumn` with
  texts `server.stockJournal.column.<key>`; times are in the installation's time zone with seconds, and in UTC beside
  them; more than `JournalExportService.MAX_ROWS` rows are 422 `JOURNAL_EXPORT_TOO_LARGE`. The users of the filter come
  from `GET /stock-transactions/users`, readable like the journal with `STOCK_READ` or `JOURNAL_READ`.
- Status of stock (`stock`, FM-S-3, FM-S-6, FM-CH-2, D60): what a status is on a day is decided only by `StatusRules`
  (`StatusCalendar` makes them for the present day of the installation with the lead times of `StatusSettings`); an
  entry that has expired is not expiring any more, and without a due date nothing expires (D35). `StockAssessment` reads
  the whole stock in a fixed number of statements (`StockOverviewStatementsIT`) and is the only source of the overview
  (`GET /stock`, `/expiring`, `/leftovers`, `/summary`), the lists and the counters. Other modules (notifications,
  shopping, meal plan) ask `StockStatusService` (`entriesWith`, `expiring`, `leftovers`, `belowMinimum`, `summary`) and
  never compare dates or amounts themselves. The minimum stock is compared only by `MinimumStocks`: the stock of the
  product and of its child products is added exactly and rounded once (`UnitConversionResolver.sumEach`; `incomplete`
  when an amount has no conversion path), opened stock counts as the product with the minimum says, and stock past its
  use-by date never counts, while stock past a best-before date does. Only food has a minimum or can be out of stock
  (`StockedProduct.hasMinimum`, `canBeOutOfStock`; FM-CK-9); a dish as child still counts for its parent. `OUT_OF_STOCK`
  means that nothing is there at all: stock to be discarded is still stock. In `GET /stock` several statuses, tags or
  states mean any of them, a filter of entries leaves out products without stock, and the counters follow the other
  filters but not the chosen status. The totals say how far the value is known: `entriesAtLastPrice` (counted with the
  last price of the product) and `entriesWithoutPrice` (counted with 0); both come from `StockValues` together with the
  values.
- A race test never lets many requests queue for one product: its lock is waited for at most 3 s
  (`StoreRepository.LOCK_TIMEOUT_MILLIS`), which a slow machine reaches without any deadlock. Use
  `HeldTransactions.race`, at most two requests at once per product, or a product for each request; a test of the lock
  order must fail with a real deadlock on MariaDB and PostgreSQL when the order is wrong. `IdempotencyCleanUp` limits a
  run by the records it removes, gives every user a turn and starts with the oldest record.
- Scheduling is switched on in `GrocmanApplication`: a `@Scheduled` method takes the time from the `Clock` and works in
  transactions of its own, never in that of a request. Hibernate sends writes in JDBC batches, ordered by entity
  (`application.yaml`): a test that counts statements sees one per batch, not one per row; `common.domain.JdbcBatchIT`
  protects version checks and constraint names in batches and follows the configured batch size.
- Mails and notification settings (`notification`, FM-N, D56): other modules send mail only through
  `notification.domain.MailService.send(userId, MailContent)`: subject and paragraphs are `MailText`s (key + arguments:
  numbers as `BigDecimal`, dates as `LocalDate` in the installation's time zone, no other date or time type, never
  formatted beforehand), resolved in the recipient's language. Call it outside any transaction (it refuses to run inside
  one); it waits for the mail server, at most 25 s. What prevents a mail is a `MailResult`, never an exception:
  `isTemporary()` says whether trying again later can help (a mistyped host counts too, so limit the retries),
  `mayHaveArrived()` whether the mail server may have accepted the mail without answering; only a mail that failed
  temporarily and has certainly not arrived is sent again. Nothing the server said is logged or returned:
  `SmtpClient.SILENCED` drops the library's log at every level, and a newly used part of the library adds its logger
  there. Who gets a mail for an event is answered only by `NotificationRecipients` (`mailRecipients(type)`,
  `isEnabled(type, channel)`, `hasUnsubscribed(userId, type)`). Whether a mail about an event reaches a user, and if not
  why (`MailObstacle`), is answered there too (`mailReach`; one rule for the mails and for what the pages say). A new
  `NotificationType` needs its channel setting (`NotificationSettings`, bean in `NotificationConfig`), texts, and its
  entry in `dynamicKeys.ts`. The mail server may have any address (an administrator chose it); `MailHosts` checks only
  its text. `GROCMAN_SMTP_HOST` / `_PORT` / `_SECURITY` are only defaults of the settings,
  `GROCMAN_SMTP_TRUSTED_CERTIFICATES_FILE` adds trusted certificates for the mail server only; an invalid one stops the
  start and the message names the variable. Tests send only to GreenMail or `SmtpTestServer` on localhost.
- Notifications (`notification`, FM-N, D64): only `NotificationRun` creates and resolves notifications, always from
  `StockStatusService.statuses()` / `statusesOf(…)` read after `NotificationGuardRepository.lock()`; one open
  notification per type and subject is enforced by `open_key`. `notification` names product and stock entry by id
  **without foreign key** (deliberate exception: the check of a foreign key locks the row, and on MariaDB runs
  deadlocked with bookings): a run never locks or waits for a product or stock entry (`NotificationLocksIT`); never add
  such a key. An open notification whose product or entry is gone is shown, counted and mailed nowhere until the next
  full run resolves it; once resolved, `since` lists it without what is gone (`product` is optional). `StockLedger.book`
  publishes `StockBooked`; the listener runs after the commit in a thread of its own and never fails or delays the
  booking. Mails go only through `NotificationMailQueue` / `NotificationMails`, in one thread of their own (`run()`
  hands over, `sendDue()` is one round): the attempt is noted before sending, at most 5 attempts, a round ends when the
  server is down or the application stops, and `close()` interrupts the mail under way and waits for its note. Only a
  mail that may have arrived is final; every other failure, and an attempt that had nothing to send, gives the
  notifications back for the next daily mail (`giveUp`). A new producer extends `NotificationEvent.type`. Tests use
  `NotificationFixture` (`runAfterBookings()`, `runAll()`); schedules are off in profile `test`; `NotificationMailsIT`
  has a database of its own (`grocman_notification_mails`), because the daily mail looks at all stock, and it leaves
  reversed transactions in place (a transaction and its reversal refer to each other, so MariaDB deletes neither).
- More of the notifications (D69, D70, D77): the preview of the daily mail (`DailyMailPreviewService`, for the caller
  only) goes the way of the real one: `NotificationRun.openAfterwards`, `NotificationMailQueue.news`,
  `NotificationMailTexts`, `MailTexts`, read in one `REPEATABLE_READ` snapshot; whoever changes what a mail says or to
  whom it goes changes it there, never in the preview. Read marks are written only by `NotificationService`: first
  `UserDirectory.lockShared`, then the notifications in ascending id, the order in which `NotificationCleanUp` deletes
  them; several are marked by their ids (at most 500), never by a time. Requests of one user run side by side, so an
  attempt that another mark or a removal got in the way of is repeated, at most `MAX_ATTEMPTS` times, then 409
  `CONCURRENT_MODIFICATION`.
- Users for other modules: `security.domain.UserDirectory` (`displayNames(ids)`, `contact(id)` and `contacts(ids)` with
  language and address, `lock(id)`); never a repository of `security`. `lock(id)` is for changing in bulk what goes with
  a user; `lockShared(id)` is for a user's own request that adds such records: it waits for `lock` and for the deletion
  of the user, not for other requests of the same kind (on H2 it is exclusive among its holders, so test what depends on
  sharing on MariaDB and PostgreSQL). Both come before any other lock. `allContacts()` is for choosing among users; an
  endpoint passes on the display name and flags, never the address or the user name. A secret that is sent to a
  configurable server names the settings of its destination: `SettingDefinition.secret(…).sentTo(host, port, …)`.
  Changing one of them while the secret is stored is 400 `STORED_SECRET_BOUND`, unless the same request sets or deletes
  the secret; such a change always writes the row of the secret too (created without value, or its version raised), so
  that a secret stored at the same moment, or with the version of before, is answered with 409.
- Import (`importing`, FM-IMP, D84): Grocy is read only through `GrocyClient` (GET only, `WebRequests` with
  `NetworkScope.HOME_NETWORK`, paging by id), never inside a transaction, and every text of Grocy through `GrocyRow`,
  which masks the API key (`barcode.domain.SecretMask`); a text that contains the key is never stored. A further part of
  the import is one more `ImportStage` bean with `@Order`, an `ImportStageKey` and its `ImportEntity` values, in one
  `READ_COMMITTED` transaction per stage; named records go through `NamedRecordPlan` with a `NamedRecordAdapter`,
  conversions through `ConversionPlan`. A mapping (`import_mapping`, no foreign key) is never given up because of names,
  and a record the import did not create (`record_created` false) is only mapped, never changed, under UPDATE as under
  SKIP; whether an import created a record is asked only of `KnownOrigins.isCreatedByImport(internalId)`. Mappings are
  collected in `NewOrigins` and written once per stage; a stage adds no statement of its own per record, and no plan
  holds entities, because `ImportRunner` clears the session every 50 changes. A new row of Grocy with the name or
  abbreviation of a record that belongs to a row called otherwise now is mapped to that record too
  (`SHARED_WITH_RENAMED`), unless the import renames the record; rows that share a record are separated only under
  UPDATE, only if an import created the record, and only when their new name is free; `NAME_TAKEN` remains for an
  imported record that cannot get its new name and for a sharing row that cannot be separated, and no new row is left
  out because of a name. Questions are asked through `ImportAnswers.ask`, which remembers the answers (`import_answer`);
  a remembered answer counts only for the same subject (`ImportQuestion.subject()`: the comparison key of the record's
  name in Grocy, for a conversion those of both units in any order), because the number of a row can mean something else
  later or in another Grocy; a new kind of question names its subject, and the key sent to the client does not contain
  it. Messages are a code with arguments (`ImportMessageCode`, texts `server.import.message.<CODE>`), never a finished
  text. One run at a time (`uk_import_run_running_key`), progress from `ImportRunner.liveCounts`. The address of Grocy
  is stored without the default port of its scheme (`SettingCodecs.canonicalText` for a setting with one stored form);
  the warning about another address is in the preview and in the log of the run; only a completed run that includes
  the master data ends it (`origins_current`, D84 r), and once a run has saved mappings while it holds, it is said at
  every address, the old one too, until then (`origins_mixed`, `SOURCE_ADDRESSES_MIXED`, D84 s). Tests use
  `FakeGrocy`, `ImportRunFixture` and a database of their own
  (`grocman_importing`, `GrocyImportIT`); the only real Grocy is the local test container of `deploy/grocy-test`
  (`grocy.sh`), never a system of the owner.
- Products in the import (`importing`, FM-IMP-3, D84): products and their conversions are planned together and saved
  by `masterdata.domain.ProductSync.save`, which loads the keys of the locked products before the first flush; a mapped
  product is never given to another row. A record that is refused after part of its stage was saved makes the stage
  roll back and run again without it (`StageRepetition`: nothing of the abandoned attempt stays, counts and messages
  start anew), so a stage must be repeatable. The messages about a refused record are withdrawn with
  `StageReport.nothingChanged(ref)`, except the codes in `STAYS_TRUE`, which say something about Grocy that holds
  anyway. A value of Grocy that cannot be read is said and leaves what is there (`GrocyRow.isUnreadableReference` for
  a reference), never taken as empty or 0. A conversion that is only planned is judged by
  `UnitConversionResolver.resolvePlanned`, the same rules as `resolve`. Grocy's tare is in the stock unit and becomes
  grams through `TareWeights`. The preview cannot know a refusal of the run, so its counts may differ for the records
  that depend on a refused one. `GrocyImportProductsIT` pins the statements of a run: none per product.
- Barcodes, stock and pictures in the import (`importing`, FM-IMP-3, FM-P-4, FM-P-9, D84 to D87): the stages run in
  the order basic master data, products, barcodes, stock, pictures (`@Order`; the pictures last, because they take
  longest). What a stage leaves for the next ones of the same run or preview goes through `StageHandover`: a table of
  Grocy is read once per run (`rows(grocy, table)`), and a later stage goes by the planned products in a preview and
  by what is saved in a run. Barcodes are saved only by `masterdata.domain.BarcodeSync` (the rules of a single save, a
  fixed number of statements, not all or nothing: a refused barcode is left as it is and said; the last price is never
  touched), the present stock only by `stock.domain.StockSync`: one `INVENTORY` transaction per run with the source
  `BookingSource.IMPORT_STOCK`, one row per entry created, changed or closed, none when nothing changes. It counts
  nowhere (`JournalPart`), cannot be reversed (422 `REVERSAL_IMPORTED`), proposes nothing (an entry is exactly what
  Grocy says) and never touches an entry on which something was booked in GrocMan since (D86). A value of a stock row
  that cannot be read never closes or changes stock; while a row of a product is unsure (unreadable value, below 0),
  the entries of that product whose rows have vanished stay too, said once per product and run
  (`STOCK_KEPT_UNSURE`, D86 m, with the limits of D86 n). Negative rows are set off by `StockSetOff` (D86 f).
  Pictures are fetched one after the other by `PictureTransfer`, outside any transaction, each attached in a
  transaction of its own (the one stage that saves every record by itself): a picture that fails costs only itself,
  and the rest is given up only after `MAX_TIMEOUTS` pictures that did not come in time or
  `MAX_FAILURES_IN_A_ROW` failures in a row (`PICTURES_NOT_FETCHED`). The journal and the prices of Grocy are not
  imported (D87). A picture that did not come in time is marked in its mapping (`missed_turn`) and asked for after
  the unmarked ones next time; pictures refused with 408, 429 or 5xx, or without a complete answer, are asked for
  last in their run. What a record of Grocy is in GrocMan although its row is gone or left out this time is answered
  only by `KnownOrigins.idsAmong` (for a plan `NamedRecordPlan.idsAfterwards`), in a preview as in a run; a new kind
  of record the stock refers to goes the same way and into the test `stockOfABasicRecordGrocyHasNoMore`. No stage
  needs a statement per row: the import tests pin the counts with `ImportTestBase.statementsOf`, which leaves out
  the statements that fetch a block of ids (when they are due depends on earlier tests) and limits them itself, per
  table, to the new records / 50, rounded up, plus one, so ids drawn one by one fail (from three new records on).
- No test asks a name server or an outside address: connections go to a loopback address or `localhost`, other names
  appear only as stored values, and validation never resolves a name. Liquibase's usage analytics stay off
  (`spring.liquibase.analytics-enabled: false`); a new library is checked for calls home before it is added.
- The test JVMs of the backend run with 1.5 GB of heap (`backend/build.gradle.kts`: about 870 MB stay alive for the
  whole run, most of it the cached Spring contexts; measured there); a test that needs much memory of its own is wrong.
  They keep at most 12 Spring contexts (`spring.test.context.cache.maxSize`): a test that needs another clock imports
  `testsupport.MutableClockConfiguration` (one shared context; set the time absolutely before every test) instead of a
  nested configuration, which would be a context of its own.
- An in-memory H2 database of a test's own has `;DB_CLOSE_DELAY=-1` in its URL: an idle pool closes its connections, and
  H2 would drop the database with the last one.
- `backend/openapi/openapi.json` is the committed API contract. Whoever changes it runs `npm run generate:api` in `web/`
  and commits the result (`npm run check` fails otherwise). A test fails when it does not match the code; regenerate it
  with the Gradle task documented below. Web and app clients are generated from this file. A property whose type is an
  enum (or a list of enums) must not be named like a word the Kotlin generator escapes (`field`, `value`, `data`,
  `object`, …: `OpenApiContractTest.NO_NAMES_FOR_ENUMS`), or the app's client does not compile; a package that changes
  the contract also compiles the app's client (`./gradlew --no-build-cache clean :app:compileDebugKotlin` in `android/`,
  JDK 21). `OpenApiContractTest` is deliberately a `*Test`: it runs once, on H2, in `test`.
- Tests: unit tests `*Test`; integration tests `*IT` are annotated `@IntegrationTest` (`testsupport`) and run
  against H2, MariaDB and PostgreSQL (Testcontainers). They share one database per JVM: use unique values.
  Every endpoint needs a user. Module tests use the cheap variant
  `mvc.perform(post(…).with(TestUsers.withPermissions(Permission.STOCK_BOOK)))` (synthetic user, valid CSRF token,
  real filter chain and method security; for a whole class `TestUsers.mockMvc(context, TestUsers.withPermissions(…))`).
  Tests of sign-in, sessions or audit users autowire `TestUsers` and sign in for real
  (`users.loginWithPermissions(…)`, `loginAsAdministrator()`, `createUser(…)` + `login(…)`, `anonymous()`); the
  returned `TestSession` is applied with `.with(session)`. Token requests sign in like the app:
  `users.tokenWithPermissions(…)` or `users.signInWithToken(username, password)` return a `TestToken`, applied with
  `.with(token)` (only the `Authorization` header). Tests of container limits use
  `@IntegrationTest(webEnvironment = RANDOM_PORT)`. Integration tests that change global settings restore them
  (delete their rows and call `SettingsService.loadAtStart()`, outside any transaction: it throws inside one);
  test-only definitions are in `testsupport.TestSettings`.
  Never change the password of or lock the bootstrap
  administrator `admin` of the shared test database. Rules about the whole installation (the last administrator,
  W24.4) are tested with `@OwnDatabaseIntegrationTest` instead: a database of its own on the same database system,
  whose bootstrap administrator may be changed. `security.domain.SecurityFirstStartIT` uses a third database of its
  own (`grocman_first_start`), because it empties users and roles to race first starts; no other test uses it.
  `masterdata.domain.UnitsFirstStartIT` likewise has its own (`grocman_units_first_start`), because it deletes and
  re-creates the shipped units; no test of the shared database deletes or re-creates shipped units, other tests may
  reference them. H2 is the test and development database only: its foreign keys do not see a concurrent
  transaction's uncommitted rows, so a race that MariaDB and PostgreSQL refuse can pass there; a test of such a race
  is skipped on H2 through `TestDatabaseInitializer.DATABASE_PROPERTY`, never weakened.
  All test tasks run with JVM time zone `Europe/Berlin` to catch time-zone dependencies; IDE runs need
  `-Duser.timezone=Europe/Berlin`.

## Web conventions

- Vue 3 (`<script setup lang="ts">`), Pinia, Vue Router, vue-i18n, OpenVue (MIT fork of PrimeVue 4; never PrimeVue 5,
  which is proprietary); a pure REST client. Versions pinned exactly (`.npmrc` `save-exact`), lockfile committed;
  `check:dependencies` rejects `@primeui/*`, PrimeVue ≥ 5, a non-MIT package of the PrimeVue/OpenVue family and any
  licence that is not GPL-3.0-compatible (D10). No CDN at runtime; icons are bundled SVG files, no icon font.
- Layout: `src/app` (shell, router, navigation table, global stores, sign-in and password pages, error display),
  `src/features/<module>`, `src/shared` (`ui`, `i18n`, `format`, `composables`, `list`, `form`), `src/api` (generated
  client and wrapper), `src/test` (test support only). Types shared by features live in `src/shared`; API types come
  from `@/api`, never redeclared.
- A feature is `src/features/<name>/feature.ts` default-exporting `defineFeature({ name, routes })`, found
  automatically. Routes are child routes of the shell (path without leading `/`, lazy `component: () => import(…)`).
  Navigation entry, icon, breadcrumb, document title and permission come from `src/app/navigation/navigation.ts`
  (W00.2): an entry appears when its route exists and the user holds one of its `permissions`; without permission the
  URL shows "no access". Sub-pages add `meta: { permissions, titleKey }`. A sub-page of a navigation entry sets
  `meta.under: '<route name>'`: breadcrumb and navigation mark follow, and the page needs the permissions of that entry
  plus its own (`requiredPermissions`); never repeat the entry's permission in the route. Never hide only in the
  template what the route would still open. An entry that is a part of another page has a route of its own that
  redirects to the page with a hash, and names it with `partOf: { route, hash }`: mark, breadcrumb and document title
  follow the hash. The page leads to the part itself: `<RecordSection>` exposes its `heading`, which takes the focus
  through `revealHeading` (example `features/stores/StoresView.vue`, also for a second click on the entry).
- Server calls only through `@/api`: `await call(api.someOperation({ path, query, body }))` returns the data or throws
  `ApiError` (`status`, `code`, `detail`, `fieldErrors`/`errorsOf(field)`, `retryAfterSeconds`; client codes
  `NETWORK`, `TIMEOUT`, `ABORTED`, `UNEXPECTED_RESPONSE` for a 2xx without the expected JSON). The wrapper sends
  cookies, `Accept-Language`, the CSRF header (one automatic retry after `CSRF_TOKEN_INVALID`), sends 401 to the
  sign-in page (keeping the target) and 403 `PASSWORD_CHANGE_REQUIRED` to the password page, once however many
  requests fail. Every request gives up after `DEFAULT_REQUEST_TIMEOUT_MS` (30 s; uploads and other long calls pass
  `headers: requestTimeout(ms)`); a caller's `signal` still aborts. Send `version` in the body (or `ifMatch(version)`
  for `DELETE`). Never import `@/api/generated` or call `fetch` directly. Responses: an optional property is absent,
  never `null`; `null` appears only in PATCH requests to clear a value. Decimals travel as JSON numbers: amounts and
  prices always fit, a factor with more than 15 significant digits cannot be shown or edited exactly and is refused
  with `NOT_EXACT` (`toApiNumber`), never rounded.
- Loading and errors: a view shows its own loading state and handles the `ApiError`s it expects (field errors at the
  field, a message for its own action); everything else is thrown on to the global handler (`app/errors`), which shows
  one translated message in the notice area (own messages: `useNoticeStore().show(textKey('…'))`), ignores `ABORTED`
  and the session answers, and never leaves a blank page. A server unreachable at start shows the startup failure with
  retry.
- UI kit (D10): outside `src/shared/ui` (`src/app` included) only its own components and types (`UiButton`,
  `UiTextField`, `UiIcon` with the names in `icons.ts`, …), never `openvue`, `@openvue/*`, their types, props, slots or
  CSS classes (`p-…`, `oi-…`); ESLint and `boundary.spec.ts` check it. A component is wrapped when first needed, with
  small typed props, events and slots; keep wrappers thin. Design tokens: `src/shared/ui/theme.ts` and `tokens.css`
  (light and dark). Stacking: every layer above the page takes its z-index from `LAYER`
  (`src/shared/ui/layers.ts`: drawer < dialog < notices < popups; OpenVue gets the same numbers); inside the page only
  numbers below `PAGE_LAYER_LIMIT`, checked by `layers.spec.ts`. An own popup sets `zIndex: LAYER.popups`. The global
  notices stand at the bottom of the viewport; modal panels and the end of the page keep their strip free
  (`--app-notice-area-height`), so a notice never covers a control. Form actions inside a dialog carry
  `DIALOG_ACTIONS_CLASS` (they stay visible while the content scrolls).
- No literal text in templates or scripts: `const { t } = useText()` from `@/shared/i18n` (never vue-i18n or `$t`),
  `t('web.…', [arg])` with a literal key; a key in a table is `textKey('web.…')`, an enum label
  `enumKey('Permission', value)` (new enums in `src/shared/i18n/dynamicKeys.ts`); ESLint and the types reject
  computed keys and text in templates (except technical attributes, list in `eslint/grocman-plugin.js`), in `value` of
  inputs and buttons and in render functions. Text reaching the page through a variable (a returned string, a
  `computed`, a `.ts` constant under a property other than those listed in `eslint.config.js`) is not seen by ESLint:
  reviews reject it. Texts are plain text (D20): never `v-html` or vue-i18n message syntax. New texts go into
  `backend/src/main/resources/i18n/web-<area>_{en,de}.properties`; pages before sign-in use only `web.login.*` /
  `common.app.*` (`web.login.system.*` is also built into the bundle). `keyConsistency.spec.ts` checks used keys in
  both languages, the public pages and that no `web-*` text is unused; run the backend's `TextKeyConsistencyTest` too.
- Numbers, amounts, dates, date-times and durations only with `useFormat()` / `@/shared/format` (ESLint forbids
  `Intl` and `toLocale…` elsewhere). Instants in the installation's time zone (`installationTimeZone`, Q-NF-5),
  "today" is `format.today()`, `YYYY-MM-DD` dates never shift; never the browser's time zone. Prices:
  `format.price(value)` in `installationCurrency`. Time zone, currency and week start (`installationWeekStart`) come
  from `GET /api/v1/settings` with the session (`stores/preferences.ts`; defaults `Europe/Berlin`, `EUR`, `SATURDAY`
  while signed out). A page that changes settings passes the answer of `PUT /settings` to
  `usePreferencesStore().applySettings(…)` (`applyUserSettings` for `PUT /me/settings`).
- Colour scheme (Q-UX-6): `useColorScheme()` only. Signed in, the choice is stored at the user (`user.colorScheme`,
  `PUT /me/settings`; the last choice wins) and cached for the sign-in page; at start and sign-in the user's stored
  choice wins, else a choice made in this browser while signed out, else the installation default
  `general.colorScheme`. One user's choice never passes to the next. While a password change is pending, or the
  user's own settings cannot be read, `colorScheme` of `/me` applies (own choice, else installation default; a choice
  made in the browser while signed out is not considered, the contract cannot tell the two apart) and is not kept in
  the browser.
- Questions and dialogs (W00.7): `await confirm({ title, message, args, confirm, cancel, destructive })`
  (`@/shared/composables/confirmation`), never `window.confirm`; questions queue, an ended session answers "cancel".
  `UiDialog` (`open`, `title`, `closeLabel`, `size`; emits `close` on Escape and the close button; focus trap and
  return; never closed by a click beside it), slots default and `footer`. Deleting: `useDeletion().remove({ name,
  version, send: (headers) => call(api.deleteX({ path, headers })), done, refresh })` (`@/shared/composables/deletion`)
  asks with the name, sends `If-Match`, runs `done` (reload or navigate; also after a 404), and after a 409/422 puts the
  reason into `deletion.message` (show it in a `UiMessage`) and runs `refresh` (pass `list.reload`). After a lost answer
  (network, timeout, 5xx) `refresh` runs as well, once, and the error goes to the global handler. On an edit page
  `refresh` is a `useRecordRefresh` (`@/shared/form`), never the page's `load`: `load` discards input and can replace
  the page by "could not be loaded" (example `features/users/RoleEditView.vue`).
- Lists (W00.6, Q-UX-2): `useListView(options)` + `<DataTable :list>` from `@/shared/list`; never an own table (details
  in the doc comments of `DataTable.vue`, `useListView.ts`, `viewState.ts`, `csv.ts`). Columns
  (`listColumns<Row>()([...])`, or a getter for columns known at run time): `key`, `label` (text key), `value(row)`,
  `type` (`text`, `number`, `price`, `date`, `dateTime`, `boolean`: the table formats, never the page), `sortField` (the
  API's sort property), `hideable: false` for the column that names the row, `hiddenByDefault`. Filters: `textFilter`,
  `choiceFilter`, `multiChoiceFilter`, `booleanFilter`, `dateRangeFilter` (inclusive `YYYY-MM-DD`; for an endpoint that
  filters instants send `dayRangeInstants(installationTimeZone.value, from, to)`), `numberRangeFilter`; invalid ranges
  are shown at the control and not sent. `load(query, signal)` maps `query.filters` and `query.context` to the
  endpoint's parameters (`pageParams(query)` gives `page`, `size`, `sort`) and passes `signal` and `headers:
  listHeaders(query)` (export pages get a longer timeout). `context: () => ({ parentId })` holds parameters that are not
  filters (a parent record, a tab): a change goes to page 1, it is never remembered. `rowActions: (row) => MenuEntry[]`
  adds a menu column. `showRowActions: () => boolean` (reactive) takes that column away, e.g. without the permission to
  change. `list.reload()` after a change, `list.reload({ toFirstPage: true })` after creating; it is done when the list
  shows the current rows, also when a later load overtook it (`latestRun` in `@/shared/composables`), so await it before
  the focus returns to a row. Slots `#cell-<key>="{ row, value, text }"`, `#tools`. Endpoints without paging:
  `pageLocally(…)`. Remembered per user in `/me/views/{viewKey}`: sort, page size, visible columns, filters; not the
  page number, the search text or the context. The view key is `<feature>.<list>` in camelCase (`users.list`,
  `keys.bookingKeys`), a literal constant per list, never derived from data (the server limits the number per user). A
  stored part that no longer fits is dropped; a 400 of the list endpoint on remembered state falls back to the defaults
  once. CSV export: German `;` and decimal comma, English `,` and decimal point, UTF-8 with BOM, CRLF, formula cells
  neutralised, at most `EXPORT_ROW_LIMIT` rows. At 768 px the table scrolls inside its region with the first column
  sticky. The column chooser is an absolutely positioned popup: no ancestor of a list may clip or scroll in itself,
  except the table's own region. The tools (columns, export) stand beside the filters only if everything fits on one
  line; a choice filter is as wide as its longest choice, between 10 and 18 rem. Filters whose choices are loaded show a
  failure with one `<ReferenceFailure>` above the list (`features/products/productFilters.ts`).
- Forms (W00.7): `useForm({ id, initial, rules, labels, unordered, save, saved, reload })` from `@/shared/form`.
  `form.bind('path')` binds any field: `UiTextField`, `UiTextArea`, `UiSelectField`, `UiCheckbox`, `UiMultiSelect`
  (`string[]`), `UiDecimalField` (`fractionDigits`, `min`, `max`; value a canonical decimal string such as `'1234.5'`,
  typed in the user's language) and `UiDateField` (`YYYY-MM-DD`). Convert with `fromApiNumber` / `toApiNumber`
  (`@/shared/format`), never `Number(…)` on input. Paths as the server names them (`lines[2].amount`; rules and labels
  under `lines[].amount`; lint accepts only path-shaped literals); array fields through `form.rows('lines')` (`items`,
  `key(i)`, `add`, `remove`, `move`; errors move with their row). Rules: `required()`, `maxLength(n)`, `positive(key)`,
  `pattern(regex, key)`, `decimal({ fractionDigits, integerDigits, min, max })`, `wholeNumber({ min, max })`,
  `calendarDate()` or an own `(value, context) => ValidationMessage | undefined`. Only fields on the page are checked,
  when left and on save (focus goes to the first invalid one); a hidden conditional field never blocks saving. Server
  field errors land at their field and go when it changes; errors of fields not on the page (named by `labels`) and
  other failures are the form's message (`<FormStatus :form>`). `save(values, { version, changes })` returns the saved
  resource, `saved` turns it into `{ values, version }`. Dirty tracking is deep (`null`, absent and `''` are the same
  empty text). A PATCH body is `patchBody(changes, clearableFields)` plus `version`. 409 `CONCURRENT_MODIFICATION`
  offers "Reload", which calls `reload` and discards the input. `form.busy` blocks a second save. A newer state of the
  record that arrives while the user edits (the session user after a language switch, a password set beside the form)
  goes through `form.rebase(values, version)`, never `form.load` followed by `set`: changed fields keep input and
  messages. A value the page fills in for a single field (a proposal of the server, a default that arrives late) goes
  through `form.propose(path, value)`, also inside rows: it fills an untouched field, never replaces input, and never
  makes the form dirty or clean; adding, removing and moving a row are changes of the user until taken back, even if the
  values are equal, and `rows.add` copies the row it gets. While a form is dirty, leaving the route, reloading the tab
  and signing out ask first; an ended session and the sign-in and password pages never ask. A form in a dialog closes
  through `if (await form.confirmDiscard()) emit('close')`. Leaving waits for a running save before it asks (`useForm`
  and the setting entries register it); own `trackUnsavedChanges` callers with saves pass a `settle`.
- How to build a list page: a route, a view with `UiPageHeader` (title, primary action in `#actions`), `useListView`
  and `<DataTable :list>`; the naming column links to the edit page in `#cell-<key>`, edit and delete in
  `rowActions`. Example `src/test/demo/DemoListView.vue`, tests `src/shared/list/DataTable.spec.ts` (`server.views`
  holds the remembered views).
- A table whose cells are edited like a spreadsheet and saved together (W06, FM-P-7) is the editable table of
  `@/shared/list/grid` (apart from `@/shared/list`, so that ordinary lists do not load it; never a second one):
  `gridColumns<Row>()([...])`, the changes in `useGridEdits`, both joined by `useEditableTable`, drawn with
  `<EditableTable :grid>` and `<ColumnSets>` (named sets of columns, remembered with the view), `<SetFieldBar>` (a value
  for the selected rows) and `<GridProblems>` around it; saving is the page's. The rows hold what the server sent, the
  changes lie apart, so searching, sorting and paging lose none. A cell that depends on another is blocked by its
  column's `blocked` rule with the reason; a paste or a value set for a selection is judged by the state it produces as
  a whole. Nothing of another user is replaced or emptied without the question at saving: a cell is a conflict while
  saving would replace or empty a value read again that differs from the state the row's change was made against,
  whatever wrote the cell (undo included); a value of someone else that has stood against an input stays a conflict for
  that cell, also when they set it back to what it was at first, and only taking their value or a successful save ends
  it (D51); own input that such a value rules out is listed, never sent and never dropped silently. Copy and paste are
  exact inverses (multi-line texts and names with separators are quoted). Example
  `features/products/ProductBulkView.vue`, demo `src/test/demo/DemoGridView.vue`.
- In the editable table the active cell, the selection and an open editor belong to their row and column by key
  (`shared/list/grid/activeCell.ts`), never to a position: rows that arrive move no input to another record; when the
  row leaves the page no cell is active, keys go nowhere until the user chooses one, and what was typed in an open
  editor is named, not entered. The base of an input is the row state its cell showed when editing began, whatever was
  read meanwhile; an input equal to the value read again is done; a cell whose save got no answer and that does not hold
  the own value afterwards is a conflict with a wording of its own, which never claims that someone else changed it. The
  bulk page of the products (W06.5, D48) exports and imports through the server (`features/products/bulkTransfer.ts`,
  `callForFile`): the export asks for the query whose rows the table shows; the import reads the file once, checks it
  with `dryRun`, repeats the check right before importing, is refused while the table has open changes, and from the
  press of "Import" to its answer is one running save that leaving waits for. What a page the user has left reports goes
  through `showPageNotice(message, kind)`: `failure` (the default, an alert) or `information` (polite) for a success.
- Creating a product (W05, D45) is one page, `features/products/ProductCreation.vue` (route `products/new`, and as a
  dialog above any other page through `createProductInDialog({ name, barcode })` from
  `@/shared/composables/productCreation`: the caller keeps its state and gets the new product, an existing one the
  barcode belongs to, or `undefined`; never a route with a return address). What a barcode lookup gave belongs to its
  barcode and goes with it (`barcodeBound.ts`: untouched values, marks, result, origin; content, nutrition values and
  the choice of the picture also when corrected), and comes back exactly with the same barcode; a field is the user's
  while it is not empty and differs from what the page put there last (`givenValues.ts`), never by an input event. After
  a lost answer a product counts as created only if the server has it with every value sent and its `createdAt` lies
  within the tolerance (`creationRequest.ts`, `isNotBefore`); outside it nobody knows whose it is: it is named and
  linked, never reported as created, never treated as someone else's, and gets neither picture nor origin. While a
  creation is undecided, a taken name or barcode is said only after the page has looked for its own product
  (`recognise`); any other refusal says nothing about the lost request and keeps it undecided. The notice about a
  product of which nobody knows whose it is claims "everything you entered" only while the input is the one that was
  compared (`isSameRequest`). Picture and origin are requests after the product (`followUps.ts`): what is missing is
  named and can be tried again, by the same user only. Scans go through `scannerInput`; Enter never saves.
- The price tab (W04.9, D46, `features/products/PriceHistory.vue`): chart, key figures and table show one answer of
  `getProductPriceHistory` (`usePriceHistory`); nothing is calculated from prices in the client, and the request always
  names a first day ("everything" is 1900-01-01). Prices too small to tell apart (any shown price above 0 and below
  0.10) are read once per opening in the unit 1,000 times as large (`priceUnit.ts`); the user's choice of unit always
  wins. Values over time are drawn only with `UiTimeChart` (`@/shared/ui`, geometry in `timeChart.ts`): each series has
  a fixed `styleIndex` (marker shape and dashes besides its colour) that does not depend on filters, a mark that must
  show on any colour is drawn in the text colour, and the page shows the same values as a table and says so in
  `description`. A table that is the text version of something else on the page sets `rememberFilters: false` in
  `useListView` (sort, page size and columns are still remembered) and says when it is filtered. The tab reads again on
  every change of the stock (`useStockRevision`), in the background: a failure keeps what is shown and says that it may
  be out of date.
- How to build an edit page: load the resource in `onMounted` from the route parameter through `useRoutedRecord({
  reload, onGone })` (`@/shared/form`: `record.load(() => call(api.getX(…)))`, `record.guard(…)` in `save`,
  `record.run(…)` for other actions on the record) and show `<RecordUnavailable v-if="record.unavailable.value" :record
  :to>` in place of the page: a 404 (or a 400 for the id while loading) is "not found", any other failure "could not be
  loaded" with "try again", never an endless loading text or a global error; breadcrumb and document title follow
  (`showPageState`). Then `form.load(values, version)`, fields bound with `form.bind`, `<FormStatus :form>` and
  `<FormActions :form @cancel>` at the end, `form.submit()` in the submit handler (the saved resource or `undefined`),
  then navigate. A routed page belongs to its path: `/x/7` → `/x/8` creates it anew (a dirty form asks first, the focus
  moves to its `h1`), a change of the query keeps it, so a page with tabs keeps the tab in the query, not in a child
  route. Tabs inside a page are `UiTabs` (the tabs of the shell, which are links to pages, are `AppSectionTabs`); a tab
  of the product page is one entry in `features/products/productTabs.ts`. Its component gets the newest product the page
  has read (only the master data get the one their form was loaded with), calls `page.arrived(heading)` when mounted and
  `page.entriesChanged()` after a change of its entries, and guards an open dialog with `guardTabDialog`. Examples
  `src/test/demo/DemoEditView.vue`, dialog `DemoCreateDialog.vue`, all fields `DemoFieldsView.vue`, tests
  `src/shared/form/useForm.spec.ts`; the demo feature is test support only, never in the build.
- Settings tabs (W23.1): the tab table is `src/app/navigation/sectionTabs.ts` (`SETTINGS_SECTION`, route names fixed
  for all milestones: `settingsGeneral`, `settingsStock`, `settingsShopping`, `settingsCooking`,
  `settingsNotifications`, `settingsBarcode`, `settingsLabels`, `settingsUsers`, `settingsTexts`, `settingsImport`,
  `settingsSystem`). A feature fills a tab by registering a route with that name (path `settings/<tab>`); the shell
  draws the tab bar (`AppSectionTabs`) above every page whose route name is a tab name or a tab name followed by an
  upper-case letter (`settingsUsersRoles`: a sub-page, it needs the tab's permissions plus its own). A tab page has
  its own `h1`, no page title "Settings" (D28). Never draw a second tab bar.
- How to show settings of a group (FM-SET): `useSettingEntries({ include, texts, applied })` and `<SettingEntriesForm
  :settings :legend>` from `@/shared/settings` (fields by value type, secrets, reset to default, version per entry,
  conflict mark, unsaved-changes question). Choices come from the contract's `allowedValues`, and a setting with
  `changeable: false` is shown read-only: never derive either in the client. A 400, 409 or 422 that names an entry
  (`settings[i].…`) is shown at that entry. The feature exports `SETTING_TEXTS` from
  `src/features/<feature>/settingTexts.ts`: setting `<group>.<name>` ↔ texts `web.settings.<group>.<name>.label` and
  `.help` in `web-settings_*.properties` (checked by `shared/settings/settingTexts.spec.ts` and the backend's
  `SettingTextsIT`); a setting without texts is not shown. Pass `usePreferencesStore().applySettings` as `applied`.
  Example `features/settings/GeneralSettingsView.vue`. `<SettingEntriesForm>` itself shows that the settings are
  loading, or that this failed with "try again" (a page never repeats this; `waiting` while the choices of a setting are
  still loading), and nothing of the form, slots included, while the settings are not there. A page with several
  headings passes `groups` (`table`: sets of the same enum as one table, with a column for every value a row allows;
  slot `after-<id>`); a setting in no group is still shown, after them. Options of `useSettingEntries`: `source:
  OWN_SETTINGS` for the user's own settings (`applied` may then be a no-op when the page changes nothing the preferences
  hold), `choices` also for a TEXT setting that lists ids (labels from `recordOptions` for a single record), `inverted`
  for a set that names what is not wanted, What a secret is bound to (D56 b) comes from `destinationKeys` of the
  contract; the client keeps no table. Test servers: `test/settings/settingsServer.ts` (`installSettingsServer`, which
  follows the `destinationKeys` of its rows, `installOwnSettingsServer`), `test/settings/notificationSettings.ts`
  (settings and test mail) and `test/settings/notificationMails.ts` (`installMyMails`, `installDailyMailPreview`,
  `installMailRecipients`; installed after the settings servers); they answer like the backend, pinned in
  `settingsServer.spec.ts`. The test mail always uses the saved settings (D69).
- More shared pieces: `callForText(api.x(…))` for endpoints that answer text (exports; `{ text, response }`); list
  column `labelArgs` for a head with arguments; `useDeletion().remove({ …, question: { message, args } })` when deleting
  takes more with it than the name says; `trackUnsavedChanges(hasChanges, settle?)` (`@/shared/form`) for editing
  outside `useForm`: leaving and signing out wait for `settle` (running saves) before they ask;
  `useLanguageStore().refresh({ languages })` after texts or languages changed in this browser; `@/shared/account`
  (`<AccessTokens :source :view-key>` with a `TokenSource`, account limits, `sameAs`) for token lists of a user;
  `UiQrCode`, `UiBadge`, `UiProgress`, `UiFileField`, `UiComboField`, `UiTimeField`, `UiColorField`, `UiColorMarker`,
  `UiOrderableList` (order by drag and drop, keyboard and buttons; reading and saving through `useRecordOrder` from
  `@/shared/record`; example `features/keys/KeyTypePanel.vue`). Editing in table cells (W25.2, the label texts of W27.1)
  is `useInlineEditing` from `@/shared/list`. A file the server answers (a PDF) is read with `callForFile(api.x({ …,
  parseAs: 'blob' }), mediaType)` (`{ file, response }`; another media type is `UNEXPECTED_RESPONSE`); the QR code of a
  product is the picture `productQrCodeUrl(id)` from `@/api`. A setting whose value is the id of a record (0 = none) is
  shown as a choice through the option `choices` of `useSettingEntries` (`features/labels` for
  `labels.defaultFormatId`).
- Messages (Q-I18N-3): never keep a message as a finished string. Own texts are stored as key + arguments, server
  texts with the language their request was sent in (`StoredText`, `serverFieldMessage`), and drawn with
  `useStoredMessages()` (`@/shared/form`), so that they follow a language switch: a server field message in another
  language becomes "check this entry and save again", the mark stays. `useForm`, `useSettingEntries` and
  `useInlineEditing` do this already. Arguments of stored messages and of questions (`confirm`,
  `useDeletion().remove({ question })`) are never formatted beforehand: `{ number: n }`, `{ date: 'YYYY-MM-DD' }`,
  `{ key: textKey('…') }` or a plain name (`StoredArgument`); validators return them that way. Outside forms,
  `messages.text(stored, TRY_AGAIN)` stands in for a server text in another language.
- After saving, a page goes on with `navigateAfterSave(form, router, to)`, never `router.push`: a navigation the user
  started during the save wins. A dialog hands its form on with the saved record (`emit('created', record, form)`,
  type `LeaveRequests`). A page that shows what was saved reads it again in any case: the user's navigation may keep
  the page (another query, "keep editing"). While leaving waits for a running save the notice area says so; a
  `settle` of `trackUnsavedChanges` returns `undefined` when no save runs. Edit pages pass
  `idParam: route.params.id` to `useRoutedRecord` and use `record.id`, never `Number(route.params.id)`: an id
  that is not a canonical safe positive integer is "not found" without a request.
- How to build a master-data page with a list and a panel beside it: from `@/shared/record` (examples `features/units`,
  `features/locations` with two lists; every block in the demo page `src/test/record`). Never write these mechanisms
  again in a feature. `useChosenRecord(route, parameter, panel, { yieldsTo })` holds the record in the query
  (`?unit=7`); each list of a page has its own parameter and names those of the lists before it in `yieldsTo`, so one
  record is chosen at most (an empty parameter is absent, a repeated one its first value). A list that is a part of the
  page with a navigation entry passes `hash`, so that its links, and the address after creating and deleting, keep it.
  `useRecordSection({ chosen, reload })` holds what list, panel, order and create dialog share (`revision`, `changes`,
  `creating`, `ordering`, `refresh`, `created`, `orderSaved`). `useRecordPanel` + `<RecordPanel>` load, edit and follow
  the record; the panel takes `:changes="section.changes"`: while it saves, the order and the row menus are blocked, and
  its save waits for a running change of the list. Further parts: `<RecordSection>`, `<ListAndPanel>` (3 : 2; from 80rem
  the panel stays in view while its list scrolls, and one too tall for the window scrolls with the page; a page with two
  lists has one `<ListAndPanel>` per section, one below the other), `<RecordLink>`, `<RecordCreateDialog>`,
  `<PageNote>`. After creating, a list goes to page 1; a list shown in its own order reloads in place. Readers get a
  text of their own that does not speak of editing.
- Changes of listed records outside a form run through the section's `changes` (`useRecordChanges`): one at a time, a
  refusal is said in one `<RecordMessage>` above the list and runs `refresh`. Row menus (delete, activate, deactivate,
  "deactivate instead"): `useRecordActions`, with `rowActionsDisabled: () => section.changes.busy.value` on the list.
  After a lost answer (network, timeout, 5xx) nobody knows whether the change was saved: `useRecordChanges` and
  `useDeletion` read the records again, once, and throw the error on to the global handler (`readAgainAfterLostAnswer`
  in `@/shared/composables/lostAnswer`); a refusal, a session answer, an aborted request and a defect do not trigger it.
  Never write this again in a feature. Actions beside the form of an edit page (deactivate, delete) send the newest
  version the page has read, while a form with input keeps its own, so that saving it afterwards is answered with the
  409; the page clears the message of its `changes` in `loaded` of `useRecordPanel` (example
  `features/products/ProductDetailView.vue`).
- Order (W08.1, W10.3, D37): it concerns all records, so `<OrderToggle>` shows `<RecordOrderList>` in place of the
  table; never drag handles in a filtered or paged table. A list that is always shown whole in its order (product
  groups, D39) is a `<RecordOrderList>` permanently, with `:editable` for readers and the row's link and menu in the
  slot `item` (`index`, `busy`); its section waits for it with `reload: async () => order.value?.settled()`. `load`
  reads all records (`loadAllPages`), the row's content is the slot `item`; another source (a store) gets a `:key` of
  its own. `:saved="section.orderSaved"` only when the versions sent are those of the records, never for an order whose
  entries have versions of their own. A list drawn differently uses `useRecordOrder` with `UiOrderableList`
  (`features/keys/KeyTypePanel.vue`). If the source can be changed while a move is being saved, the list that was left
  calls `refresh` after the answer, because the one shown may have read the order before
  (`features/stores/GroupOrderList.vue`).
- A part of a record with a request of its own (a logo) goes into the slot `beside` of `RecordPanel` and is sent with
  `panel.change((record) => …)`, never through an own `useRecordChanges`: the form keeps its input and takes the new
  version, leaving waits for the answer, and the panel says a refusal, or the notice area if the user has left
  (`showPageNotice` from `@/shared/composables/pageNotices` is only for what a page the user has left can no longer
  say). Text for a conflict: option `conflict` of `useRecordPanel`. Block its controls with `panel.busy`. A refusal of
  the chosen value itself is shown at its field: pass a `FieldChange` as second argument. "Reload" of the form clears
  the message beside it. Files: `UiFileField` (setting `null` empties it), `requestTimeout(ms)` for the upload, pictures
  through `fileUrl(id)` from `@/api`.
- Choices of a form: `useReferenceList(loadAll)` with `<ReferenceFailure>`; units: `loadAllUnits` from `@/shared/units`.
  A list the API cannot search: `pageLocally` with `containsText`, which compares names by `comparisonKey`
  (`@/shared/list`), the same rules as the backend's `UniqueNames.comparisonKey`: change both together. Choices whose
  records are edited on the same page: the `useReferenceList` belongs to the page, not to the form; after a change call
  `refresh()` (it reads once more after a running read, `load()` would drop the call), and the form reads them again
  when it opens. A chosen record that is no longer available stays named ("x (inactive)", "x (deleted)") but is refused
  by a rule of the form; an inactive one is allowed only where the record already has it. When the server refuses the
  reference (`UNKNOWN_ID`, `REFERENCE_INACTIVE`), the choices and the list are read again and the input stays (example
  `features/states/offeredStates.ts`). Choices that may name inactive or deleted records are built with
  `useOfferedRecords`, a picture beside a record form with `usePictureUpload` (both `@/shared/record`). Defaults of a
  new record are applied once, when their data has loaded, never again when the choices are read again
  (`features/products/newProduct.ts`). A single reading that a newer one replaces (a result that follows the input) is
  `useReading` (`@/shared/composables`), shown with `<ReferenceFailure>` when it fails; `useReferenceList` is for
  choices, which wait for a running read.
- Two lists of one page that name or count each other (example `features/states/StatesView.vue`): each raises a
  revision when it changes, and the other list reads again on it, its open panel only if what it shows can have
  changed; never through the other's `section.refresh()`, which would answer back and loop.
- State transitions (W09.2, W09.3, W04.5, D47) are listed, edited and copied only with `@/shared/transitions` (the
  section of the states page and the tab of a product are the same list and dialog); label texts, the preview and the
  print list used outside the labels page come from `@/shared/labels`. A request that copies a record without naming its
  version (`copyProductTransition`) shows the record as read when the dialog opens and compares the version right before
  sending: if it changed, nothing is sent until the user has seen the current values (`TransitionCopyDialog`). A part of
  a product edited in another tab with a request of its own (the label text, `features/products/productLabelText.ts`)
  lives in the page, waits for running saves, sends the newest version and hands the answer to the form
  (`takeOwnChange`); a form without input is rebased, one with input keeps its version; after a lost answer the form
  takes the version found only if nothing but the own change differs. A page that shows one record names it with
  `useRecordTitle(() => name)` (`@/shared/composables/pageState`): the name replaces the page's title in breadcrumb and
  document title, a page state ("not found") comes first. An address that comes from a third party (barcode services,
  licences) is shown only with `UiExternalLink` (`@/shared/ui`, `webAddress.ts`): only an absolute `http:` / `https:`
  address without user information becomes a link, anything else is plain text. A create dialog given up after a lost
  answer reads its list again once (`RecordCreateDialog` through the section, `form.takeLostAnswer()`; dialogs of their
  own get a `refresh`); a component holds at most one `useRecordSection`, a second one throws. A list inside the tab of
  one record that would otherwise carry its filters to the next record sets `rememberFilters: false`.
- A choice among symbols is `UiIconChoice`; every value has a label. A symbol shown without its label beside it has
  `role="img"` and the label as its name. Missing symbols are drawn as `shared/ui/icons/<name>.svg` (24 × 24,
  stroke 1.5, one colour, no metadata); a test compares the pictures of an enum with the enum of the contract.
- Lists and panels of master data: the list marks the chosen row
  with `isSelected` and names its rows with `rowName`; it sets `compact: true`, and text columns that can hold long
  names get `width: { min, max }` (rem) and wrap. Numbers, prices and dates always stay on one line; a text column
  showing an amount with its unit sets `singleLine: true`. Once a record chosen on the page is shown, the panel calls
  `revealHeading(heading, focusBefore)` (`@/shared/composables/revealHeading`), never for the record the page was
  opened with. A refresh of the page (not the form's own "Reload") calls `form.rebase` only while the form is not
  dirty: a form with input keeps values and version, so that saving is answered with the 409. The server names the field
  of a taken name (409 with `errors`), so `useForm` shows it there without further code; `conflictAtField`
  (`@/shared/form`) is only for a 409 without `errors` (today `BOOKING_TYPE_ALREADY_ASSIGNED`, `features/keys/keysApi.ts`). A conversion factor is shown with
  `format.amount(factor, unit, 6)`.
- A dialog that edits different records is rendered with `v-if` and a new `:key` per opening, so that a late answer
  never reaches the next one; it opens at once, loads what it needs itself, cancels its reads when it closes and closes
  through `form.confirmDiscard()`, which answers `false` while a save runs, so no own `busy` check is needed (example
  `shared/units/ConversionDialog.vue`). Such a dialog is `useRecordDialog` with `<RecordDialog>`, opened through
  `useRecordEditing` (`@/shared/record`; example `features/products/BarcodeDialog.vue`): while it saves, nothing typed
  or pasted changes a field, and after a lost answer (network, timeout, 5xx) the page reads its records again once the
  user gives up. Conversions are listed and edited only with `ConversionList` and `ConversionDialog` from
  `@/shared/units`. A dialog whose input is no `useForm` (upload, download) uses `useDialogRequest({ messageId, refused,
  close, abortable })` from `@/shared/form`: `run((signal) => …)`, `busy`, and `close` for the close event and "cancel".
  It stays open until the answer; with `abortable: true`, only for requests that change nothing on the server, closing
  aborts the request (examples `features/texts/ExportDialog.vue`, `ImportDialog.vue`).
- Focus (Q-UX-1): after an action the focus is never on `body`. `useForm`, `useSettingEntries`, `useDialogRequest`,
  `useDeletion`, the list pager and `UiMessage` (when it is closed) see to it. Any other action that disables or removes
  its own control runs in `keepingFocus(action, messageId?)` (`@/shared/composables/focusReturn`; `rememberFocus()` is
  the part that returns the focus): afterwards the focus is where the user put it, else on the message of the refusal
  (`messageId` returns its id; the element has `tabindex="-1"` and scrolls into view), else back on the control, else on
  the enclosing element with `data-focus-home` and a `tabindex` (list, panel, section), else on the page's `h1`. The way
  back never scrolls. A popup that a control unfolds beside itself closes through `usePopupClosing({ root, isOpen,
  close, opener })` from `@/shared/ui`: Escape, a press beside it, the focus moving to a control outside. Scans of a
  hand scanner are the next bullet.
- Hand scanner (W04.4, D88): a scan presses nothing anywhere and never saves, and in a place that takes scans Enter in
  a field never saves either, only the button does. `scannerInput` (`@/shared/composables/scannerInput`) is the only
  rule for what a scan is: a key at most 50 ms after the character before it, or shortly after such a key, belongs to
  a possible scan, control combinations at that speed too; at a person's speed Escape, arrows and shortcuts end it, and
  an Enter or a space is held back once at most; an event without `key` is no key of a scan. It takes the whole scan
  or nothing, wherever the focus is, and a field gets back what it had (`contentOf`, `putBack`); `wouldPress(kind,
  event)` says which keys would press something. A page or dialog that takes scans is a place: `usePlaceScanner({
  place: () => placeAround(element), keyInPlace, … })` from `@/shared/scan`. Every key that no place takes goes to the
  guard of the frame (`useFrameScanGuard`, called by `NoticeArea.vue` alone; never a second one): on a page without a
  place, before sign-in, in a question or dialog above a place. It says once per scan that the scan was not used and
  never names the code (`sayNotUsed`): a program that fills in passwords types as fast as a scanner. A dialog or page
  that takes no scan beside one that does, and says so in words of its own, wraps its controls in `<ScanGuard>`.
  Fields of their own are search fields, password fields (Enter submits there) and fields marked `data-takes-scans`.
  While a password field can be reached in the layer of a place (`asksForPassword` in `scanPlace.ts`; a field below
  the dialog of the place does not count), the place neither takes nor names a scan; its key rules (`keyInPlace`) keep
  holding. Every scan is said, the same one again too: `saidAnew(…)` gives what is said a `count`, used as `key`;
  `useSaidAboveDrawer(place, message)` says it in the notice area while the drawer covers the page; a scan that came
  while keys were blocked is reported through `dropped`. `showPageNotice(message, kind, topic)` replaces the notice of
  the same topic in place. A new kind of control goes into the table "what presses the button with the focus" of
  `scannerInput.spec.ts`; tests type scans with `simulateKeys` and call its `likePerson()` before a person types. In a
  purchase one scanned package is proposed by `onePackage` (`features/bookings/purchasePackages.ts`, W19.4, D40): one
  purchase unit of kind COUNT or PACKAGE if it can be entered, else the content of the barcode; a content in the
  purchase unit itself stays that amount, and the same package scanned again adds one (`onePackageMore`).
- More of the hand scanner and of what stands around a list (W06.3, W26, W23.1, Q-UX-1, D88): an element whose parts
  take what is typed in turn (the editable table: a cell opens its editor with the first character) is one target of a
  scan: it is marked `data-keeps-content` and calls `keepsContent(element, keep)` (`scannerInput.ts`), where `keep`
  notes what it has and returns what brings that back; what is held back from a person who types fast still goes by
  the part that gets the key. The camera dialog is a place too (`usePlaceScanner` in `CameraScanDialog.vue`). A spec
  that types into a cell calls `likePerson()` first and types measured gaps with `withGaps`
  (`test/products/scannerKeys.ts`); an end-to-end test types into a cell key by key with a `delay` above 50 ms. A
  `UiMessage` that the page takes away while it has the focus hands the focus on itself, to the part of the page around
  it, else to the page's `h1`. What stands in place of the rows of a list (`ListState`) is read where the region that
  scrolls stands (class `list-state-region`). The tab bar of the settings scrolls only itself, and brings the selected
  tab into view only when the tab, the language or its width changes. Whether a run of the import that failed or was
  interrupted may have saved something is answered only by `mayHaveSaved` (`features/imports/runTexts.ts`).
- Buttons while an action runs (Q-UX-1): a button whose own action runs is `:busy` (`aria-busy`, `aria-disabled`; it
  takes no press, stays in the Tab order and keeps the focus), never `:disabled`: a disabled button loses the focus to
  the page. A button beside it that may have the focus when the other action starts (a shortcut such as Ctrl+Enter) is
  `:blocked`: the same without the sign of being busy. A page with several actions that exclude each other (saving a
  product, adding its barcode to another one) blocks with one computed state for all of them, and the action itself
  refuses as well, because Enter in a field reaches it without the button. A control that is disabled because of the
  action of another control stays `:disabled`; if it can hold the focus then, its component calls
  `returnFocusWhenDisabled(control, disabled)` (`@/shared/composables/focusReturn`) inside an element with
  `data-focus-home`. Tests check with `expectReady` and `expectBusyWithFocus` (`test/pageActions.ts`), because
  `toBeEnabled()` does not see a busy button.
- Further rules of the follow-ups of M1: products reach the print list only through `addToPrintList` of
  `@/shared/labels`. In the editable table a conflict that exists only because the answer to an own save was lost is
  never called someone else's change (`mayBeOwn`, `mayBeOwnSave` in `shared/list/grid/edits.ts`); what was sent without
  an answer is kept with the row's version until a newer state of the row is read, also across "Discard changes". Tests
  that wait for a navigation, a title or a state of the page use `routeIs`, `titleShown`, `onPage`, `pageHas` and
  `pageBecomes` (`test/events.ts`), never a deadline of their own.
- Scanning with the camera (W04.4, W05.1, W27.1, FM-QR-2, D49): only `<CameraScan :check @read>` from `@/shared/scan`,
  never a camera or a decoder of its own. `check` is the `CodeCheck` of the place (`barcodeCheck` where a barcode is
  asked for, `anyCode` where a label counts too), and `read` gets the code once the dialog has closed: hand it to what
  takes a scan of the hand scanner at that place. Without a secure context (https or localhost) there is no button.
  `camera.ts` is the only place that calls `getUserMedia`, and every way out of the dialog ends in `stop()` of
  `useCameraScan`. `decoder.ts` uses the `BarcodeDetector` of the browser only if it reads every format needed, else the
  lazily loaded `libraryDecoder.ts` (deep imports of `@zxing/library` only inside `shared/scan`, so that they stay in
  its chunk). Rather nothing than a wrong code: a code counts only when two frames in a row give the same, rows count
  only when their edges fit the number read (`barFit.ts`, `MAX_MISFIT` in `barsReader.ts`), ITF is read only with 14
  digits and a right check digit, and UPC-E is not read at all. Whoever changes the reader or its limits simulates
  damaged codes again, with a fresh seed. Tests use `installFakeCamera()` (`test/scan/fakeCamera.ts`) and drawn codes
  (`test/scan/drawnCodes.ts`). The licence check understands SPDX expressions (`OR`, `AND`;
  `web/scripts/dependencyRules.mjs`): never add an exception for one package.
- Stock pages and bookings (W03, W00.8): a page that shows stock calls `useStockBooking(reload)` from `@/shared/booking`
  in its setup and opens bookings only through its `book(request)`: `reload` runs once for every change of the stock,
  whoever made it, and `book` answers after it with the focus returned; never reload again after a booking. A `reload`
  that rejects is reported once by the global handler, and `book` still answers what was booked. Whoever changes stock
  without a booking dialog (an undone booking) calls `stockChanged()`. A booking dialog is registered in
  `features/<feature>/bookingDialogs.ts` with `defineBookingDialogs` (one dialog per kind, checked by the types; found
  by the shell by itself); it gets the read-only prop `request` (copy what is edited, field by field) and emits
  `booked(result)`, `changed` (the stock may differ: a lost answer, a conflict; the dialog stays open) and `close`. A
  request made while a dialog is open or loading is answered `undefined`: one booking dialog cannot open another. An
  action is offered only if `isBookingAvailable(kind)` and the permission in `BOOKING_KINDS` allow it, with label and
  pictogram (W00.9) from there; the names of bookings are `web.booking.*` (`web-booking_*.properties`). Tests register
  dialogs with `withBookings` (`test/booking`). The stock page (`features/stock/StockView.vue`) shows amounts, second
  units, statuses, counters and sums as the server sends them and computes none; the name of an entry for assistive
  technology tells it apart by everything the page shows apart (`stockTexts.ts`).
- More of the shared list (W03): rows below rows (`subRows`; they are not counted or exported), marks (`canMark`,
  `list.marks`, slot `marks`; marks exist only for rows that are shown and only while the list is ready), buttons in
  rows (`rowButtons`, each with an icon), a remembered choice of `arrangements` (with `count`: what the pager counts),
  sums of the server (slot `summary`), a column's `wordInstead` (a word for a missing value, also in the export), a
  filter's `offered`, `open` and `complete` (while it is `false`, chosen values that are not among the options stay,
  also when the user changes the choice). Demo `src/test/demo/DemoNestedView.vue`. A button that shows only its icon has
  an `aria-label` and `tooltip` (`UiTooltip`: shown under the mouse and at keyboard focus; the Escape that hides it is
  used up, so a dialog around it stays), never a `title`. A heading in a menu (`UiMenuButton`) is a named group
  (`role="group"`) that owns its entries through `aria-owns`. In the journal (`JournalList`) words widen a column only
  below 1280 px; from there on a word longer than its column breaks, so that the user and the button of a reversal stay
  in view (the arithmetic of the widths is in `JournalView.spec.ts`; an amount stays on one line), and a `UiColorMarker`
  in such a table sets `wraps`.
- Building a booking dialog (W19, W20): everything comes from `@/shared/booking/form`; example `features/bookings`
  (consumption, spoilage). `useProductBooking` (a booking about one product) or `useBookingForm`, the fields inside
  `<BookingFields>`, one form component shown by `<BookingDialog>` and by `<BookingPage>` (the route under "Buchen");
  never write a product choice (`<ProductChoice>`: search, typed code, hand scanner, camera), entry choice
  (`<EntryChoice>`), amount with unit (`<AmountFields>`), head (`<BookingHeadFields>`: key, note, time in the
  installation's zone) or preview of your own. Name `firstField` (where the focus goes once there is a product) and
  `entryField` (the rule "still in stock", which a repetition skips). Entries come from `known`, never from
  `start.entry`: what was handed over says nothing about another product. Pass `given` to `<BookingFields>`: a scan
  replaces a product handed over only after "choose another product". Values the form fills in go through
  `booking.propose(path, value)` (`lines[0].dueDate`), an amount of the server through `booking.takeAmount(line,
  amount)`; never `form.set` or `rebase` for that. Previews are read with `useBookingPreview({ subject, input, read })`,
  once per change and without key: while `pending` nothing is known yet, while `outdated` nothing of the old answer is
  shown unmarked; order, shares, shortages (`<ShortageNote :line>`) and values come from the server, never from the
  client.
- Sending a booking (FM-BK-6, D54): only through `createBookingSender` (`useBookingForm` does it). A key is made when an
  input is sent for the first time and is kept, with the very body, only while its answer is lost (network, timeout,
  5xx): the same input then repeats that request. It ends with an answered booking, a refusal by the booking itself
  (400, 404, 409, 422) or `forget()` when the user gives up the input (final, also for a request still running); 401,
  403, 429, 5xx and 409 `CONCURRENT_MODIFICATION` keep it, because they say nothing about the booking. Whatever books
  calls `bookingDone(kind, result, subject?)` once: `BookingHost` and `<BookingPage>` do it, a dialog only emits
  `booked`. The confirmation with "undo" (W00.8, Q-UX-5) exists once, in `app/errors` (`BookedNotices.vue`,
  `undoing.ts`): 10 seconds, held by pointer and focus; undo reads the setup of `REVERSAL` when pressed and sends its
  default key; where a key is required and none is the default it says so and names the journal only together with its
  link; a refused key can be tried again; after a lost answer the same request goes again. Its shortcut is recognised by
  the letter (`isUndoShortcut`), never by `event.code` alone, and is not named where Alt types characters. A new
  `BookingKind` needs its text `web.booking.done.<kind>`. Tests of booking forms start from `renderBooking` /
  `renderStockForBooking` and `installBookingServer` (`test/booking`), which answers like the backend
  (`bookingServer.spec.ts`); type into a dialog only after `openedDialog`, and call `likePerson()` of `simulateKeys`
  before a longer text followed by Enter, or it counts as a scan.
- Bookings with proposals (W19.4, W19.5, D62, D66): what is booked is what the form showed at the press.
  `request(values)` is built from its argument and from what `useProposals` answers about empty fields, never from the
  live form otherwise. A field left empty is named in `leaveEmpty` with `leftEmpty(fields, isEmpty)`: in a preview only
  what the user emptied (`isEmptied`), in a booking what `Proposals.isLeftEmpty(path)` says: emptied by the user, or
  shown empty by the answer to the present input (the latest preview, not outdated, not failed). Never keep a flag "a
  preview has answered" in the form values. A field that is empty because nobody knows (`Proposals.isUnknown(path)`) is
  not named, and its hint says that the booking sets it. Ask the preview with the entered fields only (`isEntered`;
  `isEmptied` for a field left empty on purpose) and with the same decisions the booking will send. Put its answer into
  the form only through `useProposals(booking, preview, { proposed, fields, demanded })`: `fields` names every field on
  the page a proposal can go into, `demanded` the confirmations asked for but not given
  (`useFreezerConfirmations(…).unconfirmed`). It checks at the press: a change nobody has seen books nothing and is
  named by `labels` (give every proposed field one); if the server cannot be asked, that is said once and the next press
  books what is shown. It takes a `ProposalTarget`, so a form that is no booking form (the first stock of a creation)
  uses it too. From the press to the answer, and while an input would repeat a lost request, the form does not change:
  `booking.propose` holds values back, `<BookingFields>` refuses keys, presses, choices and scans. Work begun before a
  press and finished later (a scan) takes `const isUnsent = booking.mark()` first and is dropped when `isUnsent()` is
  false. A notice of a press speaks of that press only ("This time nothing was booked"), never of earlier ones: while a
  booking without an answer can still be repeated, `booking.unanswered` says so and `<BookingFields>` shows the warning
  beside every other message; a booking form writes no text of its own about it. A scan is never dropped silently:
  `scannerInput({ dropped })` reports one that came while keys were blocked, and what became of a scan that arrived
  another way is said with `say` of `<BookingFields>`. The purchase and opening dialogs (`features/bookings`) are the
  examples; tests hold requests with `holdBookings` (`test/booking/heldBookings.ts`), and the fake of the stock-in
  endpoints is `installStockInServer` (`stockInServer.spec.ts` pins it against the backend).
- Bookings about one entry (W20.1, W20.2, W03.7, D72): `useEntryBooking` reads the entry by id with its version, and
  `<EntrySummary>` shows it with everything that tells it apart (a form that can repeat a booking passes
  `:unanswered="booking.hasUnanswered.value"`, so that nothing is claimed about an entry whose booking has no answer
  yet); what a booking does beyond the input is listed with `<EffectList>` in the words of `useChangeTexts`. A form
  whose booking can do more than was entered (a correction that closes the entry or takes "chill from" along) passes
  `mustBeSeen` to `useProposals`: the press stops once until the page has shown it, also after a preview that failed. A
  request about an entry sends the version shown as a form value (`lines[0].version`, for several entries `versions`)
  through `useSeenEntry(booking, { entry, entryField, versionField, refresh, changed })` after `useProposals` (D72,
  D82): nothing is read at the press, a refusal because of the entry reads it again, says so and keeps the input, and
  the preview is asked through `watched`; an entry a preview found changed is shown anew and said once, politely
  (`hasMoved`, not while a booking has no answer, gone with a press), and no press stops for it. What identifies an
  input is what the user entered: values named `version` and `versions` are left out (`inputOf` in `bookingForm.ts`), so
  after a lost answer the same input with a newer version is still the same booking; whatever else a page puts into the
  form without the user gets one of these names or stays out of the values. The exception is a correction
  (`useEntryBooking`, `isAgainstVersion`, D59): it always counts against the newest state of the entry the page has
  read, which the form takes at once, also beside input and while a booking has no answer, and it is a repetition only
  while that state is the one it was sent against. If that newer state came while the form held input, the next press
  books nothing, once, and says `entryChanged`, unless the user asked for the state with "Reload"; the press after it
  books what is shown. What the page says of a lost answer follows the input at every moment: "not booked twice" only
  while the input, proposals included, is the one that was sent, else that it would be booked in addition.
  `booking.hasUnanswered` (a repetition is still possible) is not `booking.unanswered` (the warning). A change of an
  entry that is no booking (container, note: `useEntryDetails`) is a record dialog registered as a booking kind: no
  confirmation with "undo", afterwards the stock page is told. Tests: `entryServer.ts`, `renderEntries`,
  `openFromButton`, `openFromMenu`, `tabTo`, `chooseWithKeys`, `deactivate`, `useUp` (`test/booking`).
- Merges and state changes (W20.3, W20.4, D61, D66, D75): a booking about several entries with versions uses
  `useEntrySelection` with `<EntriesChoice>`: it says why an entry cannot be chosen, sends the version shown last, keeps
  an entry that is gone until the user takes it out, and marks what a 409 names (`conflictText` of `useBookingForm`; for
  a refused preview `refused(error, sent)` gets the ids of the request that was sent). What tells an entry apart in a
  choice is drawn only by `<EntryFacts>`; a choice between earliest, latest and own due date is `useDueDateChoice` with
  `<DueDateChoice>`; several of a few records, each with details, are `UiCheckboxGroup`, where a box that goes or can no
  longer be used hands the focus on. Which fields a form shows or what they offer, when it follows from what was read
  (the entry, its actions, the product), goes through `whileOpen(booking, source)`: after a lost answer the entry is
  read again as the booking left it, and a field that went then would make the repetition another booking. It never
  depends on the latest preview alone, which is unknown after a refusal or a failure. What leaves the page is withdrawn:
  first `booking.propose(path, '')`, then `withdrawInput(form, path)`, and the focus is returned. A merge passes
  everything its effects say beyond the input through `mustBeSeen`. What the confirmation of a merge or a state change
  names is decided in `features/bookings/outcome.ts`, by the dialog, before it reports `booked`. A state change names
  the result with its state (`changedEntries`: the row that created the entry of a part, else the row of the entry
  itself). An action that cannot be booked is a disabled option of `UiRadioGroup` with its reason as the option's `note`
  (its description), from the `active` flags of the transition; a chosen option that becomes disabled stays chosen, only
  the focus goes on. A status is drawn only with `StatusBadge` (`@/shared/stock`). What a form offers for an entry that
  was sent (the actions of a state change, its fields) stays while a repetition is possible; another input is then
  booked only with the answer of the preview to exactly it on the page (`shownNow`, `undetermined` of
  `booking.beforeSending`), and the input that was sent is repeated without one (D82). Tests: `mergeServer.ts` and
  `stateChangeServer.ts` answer like the backend (`mixingServers.spec.ts`), and `confirmed()` is the whole text of the
  confirmation.
- The table of stock entries (W06.6, D51, D54, D66, D76, D78): `features/stock/entryTable`, on the editable table of
  `@/shared/list/grid`; at most 500 entries a save. Nothing is sent before `<SaveEntriesDialog>` has shown the preview
  of exactly this input; only the repetition of a request without an answer is exempt, and while it is possible the
  fields are fixed and the preview is not asked. A save makes up to two transactions, reported once as
  `bookingDone('entries', { transaction, later, detailsChanged })`; undo reverses the last one first, and "still booked"
  is said only when it is known. Each key is sent only with a booking of its kind. A save without an answer whose
  entries hold everything that was sent needs no repetition (`arrived`); the page says only that, never who did it,
  because somebody else may have made the same change. While it is sent again the view stays open and the table locked;
  a refused repetition ends the memory of the lost save. Only `isUndone` (`ownReversal.ts`) tells an undo of the user.
  More of the editable table: `type: 'date'` (typed in the user's language; outside 1900 to 9999 it is
  `DATE_OUT_OF_RANGE`), `readonly: true` for a column that is only shown, `goneTexts` for records that are used up,
  `detail(row)` of the naming column, which tells rows of the same name apart below the name, wraps and is never cut
  off. What the user changed in another way goes through `edits.follow(rows)`, never `rebase`, which would call it
  someone else's. A page that keeps input on stock entries listens with `onOwnReversal` (`@/shared/booking`), told
  before `stockChanged()`; `entries` is `undefined` when the answer was lost, and then no text names anybody.
  `useRecordPanel` with a question at saving: `form.ready` may ask before the request, `failureText` words a refusal
  that is no conflict of the form, together with `offersReload: () => false`; `stockEntriesFollow` of a container type
  is sent only through `useTareQuestion` (`features/locations/tareQuestion.ts`, W08.4, FM-CT-2; tests use
  `installContainerTares`). `<BookingFields>`: `foundOut` replaces the warning "nobody knows" once the page has found
  that the records hold everything that was sent; `booking.beforeSending` may also answer `shownNow` (the view has only
  now been determined) and `undetermined` (nothing is sent). Tests: `renderEntryTable`, `installEntriesServer`.
- Lists of the stock and the journal, and the tabs of a product (W04.1, W04.2, W04.6, D79): the lists live in
  `@/shared/stock` (`StockList`) and `@/shared/journal` (`JournalList`); the pages and the tabs of a product show the
  same component (`product` / `productId`; filters are then not remembered); never write a second one. Shared code knows
  neither session nor navigation: the page passes `usePageAccess()` as `access`. The `head` slot of `StockList` gives
  `actions`, `presetActive`, `filters` and `search` (what the list is narrowed by now). `sortFields.spec.ts` follows a
  conditional `defaultSort`; its fields stay literals. Units of an amount (FM-U-4, FM-U-5) come only from
  `useEnterableUnits` / `useUnitsOfEntry` (`@/shared/booking/form`): `choices(field)` for the field, `available` as its
  rule, `refused(error)` after a refusal, `:units-loading="units.isLoading(field)"` at `<AmountFields>`, and
  `<ReferenceFailure :list="units.list">` in every form. Until the list is known only the stock unit is offered. A
  repetition after a lost answer is excepted by `useBookingForm`, never by a rule. What was in stock when a code was
  scanned is `ChosenProduct.stock`; it goes with the next change of the stock. The number of the stock tab is
  `stockFigures.entries` of the key figures (`useProductFigures`, one reading for the page); an unfiltered answer of the
  list with another count reads the figures again, once per answer, and until then the tab shows no number; the number
  of the journal tab follows its list by the same rule (`useListedEntries` in `features/products/listedEntries.ts` for
  both: also after a reading that failed, and a reading the user did not ask for goes through `page.follow()` and shows
  no message); `usage.stockEntries` counts used-up entries too and never decides an action. How far a value is known is
  said only with `useValueKnown` (`shared/stock/valueKnown.ts`). A tab offers no booking the server would refuse and
  says why instead (not tracked, inactive; a dish can be bought). Key figures are shown only by `ProductKeyFigures.vue`.
- The first stock of a product and another stock unit (W05.4, W04.2, FM-P-6, FM-U-6, D68, D74): the first stock is part
  of the creation (`initialStock.ts`, `useInitialStock.ts`) and has no `Idempotency-Key`: after a lost answer
  `stockOfCreation.ts` says "booked" only when the first rows of the product's journal are this very request (user,
  type, key, note, every line sent, recorded at most 5 minutes before the press by the browser's clock) and "not booked"
  only for a product without any booking; everything else, a journal that cannot be read included, is "not known", and
  nothing is sent again by itself. A new field of a line that a journal row carries is compared there too. Units and
  proposals of the first stock come only from `useStockPreview` (`POST /products/preview`, asked with the request of the
  creation), never from the client: only fields on the page hold it up (`form.invalidFields`), and every rule of a field
  of the creation has a label in `creationForm.ts`, so that the section can name what does (`creationForm.spec.ts`). The
  key is a proposal like every other and comes from the preview; a press without a shown answer is "could not be
  checked", never a silent booking, and an empty field is booked empty (`useDefaults: false`). If neither the booking
  types nor the preview can be read, the key field says that the server chooses the key of the initial stock
  (`automaticKeyUnread`): nothing is booked with a key the page has neither shown nor described. From the press on the
  preview is held (`hold()`, `release()` after a refusal): a preview after the commit would be a 409 about the product
  itself. The confirmation calls `stockChanged()` first and reads the booking with a short time limit; `confirmBooking`
  with only a `transactionId` offers "undo" without its content. The head of a booking that is part of another form uses
  `useBookingHead(() => type)` and `<BookingHeadFields :booking :automatic-key>`; `automaticKey` says what no key means
  where the server chooses one. Another stock unit in the product form goes only through `useStockUnitChange`
  (`features/products/stockUnitChange.ts`): amounts are converted by the server or demanded again, and the package unit
  is proposed as the purchase unit; a new amount in the stock unit is added to `STOCK_UNIT_AMOUNTS`.
- Notifications, start page and journal (W02, W00.5, W21, D70, D71): open notifications come only from
  `app/notifications/source.ts` (`useNotifications()` for bell and start page, one source; never read `/notifications`
  elsewhere), their words from `words.ts`, their quick actions from `quickActions.ts`; a new `NotificationType` is added
  to both. "New" is judged by the report time of the server; what the user's own change of the stock causes is not
  announced, until the reading of its last follow-up ends; at most 100 are read, and one that is missing counts as
  settled only if the list is complete (`isKnownSettled`). Marking as read always names the ids shown and counted
  (`markNotificationsRead`, at most 500 per request), never "everything unread"; it ends with its session. Why no mail
  reaches a user is said only with `MailObstacle` from the server (W23.5), and recipients are named through
  `listMailRecipientChoices`, never through `/users`. The preview of the daily mail belongs to the saved settings and
  the user's language it was asked with (`savedState`, as for the test mail): when they change, a shown preview goes and
  the page says so, and a running one is read again; never a `:key`, which would take the button and the focus along. A
  quick action is a booking through `createBookingSender` and belongs to its session: a move without an answer keeps its
  notification (`source.keep`) until it is answered or given up. A request outside a form that leaving must wait for
  registers a `settle` with `trackUnsavedChanges`. Regular readings use `useRegularRefresh` / `startRegularRefresh`
  (`@/shared/composables/regularRefresh`), never a timer of their own, never in a hidden tab; a `useReading` read this
  way calls `load({ background: true })`: a failure keeps what is shown, and the page says politely that it is
  `outdated`. A tile of the start page is one entry in `features/home/homeTiles.ts`, its number comes from the server;
  `useReachable()` (`app/navigation/reachable.ts`) says whether a route exists and the user may open it. A list opened
  from a link reads its filters with `useListView({ preset: () => route.query, presetNames })` (`presetOf`: text,
  choice, multi-choice and record filters by their keys or by the names in `presetNames`, and `search`); never read
  filters from the address in a feature. While `presetActive`, the user's own filters wait unchanged and nothing about
  filters is remembered; `'unfiltered'` in place of the query: the address shows something that is no filter (one
  booking of the journal, `?transactionId=`). `recordFilter` is a filter by one record of many; a filter whose value is
  a record id says with `choosable` whether the user may read the records: without it nothing is requested, but a value
  from the address or the remembered view applies, is shown as "No. n" and can be removed (`offered` is for a filter
  that is not there at all). `exportFile` is for an endpoint that writes the file itself, `subRowsOnDemand` for rows
  read when a row unfolds. The reversal is a booking form (`kind: 'reversal'`) inside `<BookingFields>`; the bookings
  that block one are shown with `<BlockingBookings>` and lead to the journal through `journalOf(id)`. A dialog on a page
  that stays for another query asks before leaving with `onBeforeRouteUpdate` and `confirmLeave()`; what it reports
  after the user has gone elsewhere is said only to the same user, still signed in (`useLeftNotice`), and not once the
  user chose to stay (`stayCount()` from `@/shared/form`). Tests: `renderNotified`, `signOut`, `endSession`, `nextUser`
  (`test/notifications/notificationPages.ts`).
- Import (W26, FM-IMP-5, `features/imports`): the page shows what the server sends and knows no stage, question or
  message code; a new scope, stage, entity or status goes into `dynamicKeys.ts` (the type check fails until it does), a
  new scope also gets its description in `choices.ts`, a new connection status its text in `connectionTexts.ts`. An
  answer belongs to the question as it was asked: it is kept across previews only with the same key, record name and
  source address (`answers.ts`); a message of a run stands at a question only for the same record and Grocy, and as a
  field error only if the field held the answer the run was started with (`questionMessages.ts`). The start
  (`importStart.ts`) sends only what the page showed at the press: it is blocked while settings are saved or a preview
  is read, and after the question nothing is sent when the preview is no longer the one the question was about. A run
  after a lost start is called possibly the user's only if it is new, in their name and not before the press
  (`isNotBefore` from `@/shared/composables/recordedSince`, the one rule for whether a record can come from a lost
  request; its tolerance means that a text says "at about the time of the press or later", never "not before"); when the
  runs cannot be read the page offers to look again, never a second start. A run is followed only with `useFollowedRun`;
  counts, stages and messages of a run are shown only with `RunProgress`, `RunReport` and `RunMessages`, on the page and
  in the logs under "System". Progress of something that runs on the server is read with `startRegularRefresh(read,
  PROGRESS_REFRESH_MS)`. A field whose label or hint is a text the server sent in another language passes `labelLang`
  and marks its part in the slot `hint`; never `lang` on the element around a field. Tests: `openImports`,
  `useProgressClock`, `nextReading` and the fake server `importServer.ts` (`test/imports`).
- Texts only screen readers hear go through `useAnnouncer()` and `<UiLiveRegion :announcer politeness>`; never add
  marks to repeat a text. A visible message that reports a state, not a failure, is
  `<UiMessage politeness="polite">`.
- Build size: `web/package.json` declares the sources free of side effects (`sideEffects`); a module imported only
  for its effect must be listed there, or the build drops it (visible only in the production build). The theme
  carries the tokens of only the OpenVue components in use (`COMPONENT_TOKENS` in `shared/ui/theme.ts`); wrapping a
  new component adds its tokens there (`theme.spec.ts`). The build splits the generated SDK into one module per
  operation (`tools/apiOperationModules.ts`, build only; it fails on any shape it does not know and on source maps).
  `npm run check` fails when the JavaScript loaded at start exceeds the budget in `scripts/check-bundle.mjs`; raise
  it only for code the start really needs.
- Test servers of features (fakes of their endpoints for `FakeServer`) live in `src/test/<feature>…`, never in the
  feature folder, and answer like the backend (codes, statuses, order of checks). What all master-data servers answer
  alike is in `src/test/masterData`; an unchanged `PUT` keeps the version (`replaceProperties`). Table, menu and
  held-answer helpers: `src/test/pageActions.ts`. Fakes of master data start from `installNamedRecords`, with an order
  of their own from `installRecords` (`test/masterData/recordsServer.ts`); uploads need `enableUploads()`
  (`test/uploads.ts`). A test of an action nobody awaits (row menu) whose failure must reach the global handler calls
  `reportRejectionsToWindow()` (`test/rejections.ts`); do not use it widely, it can hide a defect. After a merge that
  changes prop types of shared components, run `npm ci` or `npx vitest --clearCache`: vitest's cache does not notice
  them.
- Tests: Vitest and Testing Library next to the source (`*.spec.ts`), identifier in the test name. Pages through the
  whole app: `renderApp(path, { user, features, storedLanguage, before })` (`@/test/app`) against `FakeServer` (real
  wrapper, router, stores, texts; `server.on(method, path, handler)`, also in `before`; `server.requestsTo(…)`);
  store tests `setUpApp()`; test-only features in `features`. Find elements by role and label. Lint rules are tested
  with snippets in `eslint/grocman-plugin.spec.ts`. Tests wait for the event itself (the end of a navigation,
  `aria-expanded` of the button), not for a lazy page or a closing transition within a deadline: `test/events.ts` (`attributeSet`, `arrivalAt`,
  `appeared(selector)` for a lazy component, `removed(element)` for one that leaves after its transition) waits
  for the event itself; these waits end only with the test's time limit, so a bare "Test timed out" there means the
  event never came. Menus are used only through `openMenu`, `closeMenu`, `chooseFrom` and `chooseAction`
  (`test/pageActions.ts`): they find the menu through its button and wait until it has left the page, because a
  closing menu still holds entries of the same names; `test/languageSwitch.ts` switches the language as the user does. The test setup takes the
  focus from a control that becomes disabled, as browsers do (`test/browserFocus.ts`). `shared/list/sortFields.spec.ts`
  checks every list's `sortField`s and `defaultSort` against `x-sortable-fields` of the contract; they are string
  literals written out in the column (no variable, no shorthand), and a list whose endpoint is handed in from outside
  is entered in its `INDIRECT` table.

## Android conventions

- Single activity (`MainActivity`, a `FragmentActivity` for `BiometricPrompt`), Compose, Material 3, Hilt, Navigation
  Compose with type-safe routes, Retrofit + kotlinx.serialization, Room, DataStore; WorkManager is added by the first
  package that schedules work. `minSdk` 26; sources in `src/main/kotlin`, tests in `src/test/kotlin`. No Google Play
  services, analytics, crash reporting or cloud calls; the only server is the user's own.
- Layout: `de.tiktak.grocman.core.*` — `network` (API layer), `storage` (DataStore, Room), `security` (keystore,
  unlock, lock logic), `session`, `i18n`, `navigation`, `shell`, `device`, `di`, `ui` (theme, components) — and
  `de.tiktak.grocman.feature.<name>` with the view model in the package and the composables in `<package>.ui`. Logic
  never lives in composables.
- A feature plugs in through `core.navigation.AppFeature` (`entry`, `startRoute`, `register(graph: FeatureGraph)`) and
  registers itself with Hilt (`@Provides @IntoSet fun feature(): AppFeature` in a `@Module` of its `ui` package). The
  navigation table is `TopLevelDestination` (Start · Cooking · Stock · Shopping · More, A00.2) plus `MoreEntry`, each
  with text key, icon and required permission; an entry is shown only when a feature fills it and the user holds the
  permission (A00.8). Screens are added only with `graph.screen<Route> { … }` (the graph builder and the navigation
  controller are private to `FeatureGraph`; features move only through `graph.navigator`, see below): it guards
  every screen with the permission of the feature's entry, the same rule as the bar and "More"
  (`Navigation.isPermitted`), so a forbidden destination shows "no access" also when opened by `navigate()` or a deep
  link, and a permission removed at the next `/me` refresh closes the open screen. Routes are `@Serializable` objects
  or classes. Deep links use the scheme `DeepLinks.SCHEME`
  (`grocman:`) and are declared with the screen (`graph.screen<Route>(deepLinks = listOf(navDeepLink { uriPattern =
  "grocman:p:{number}" }))`); the first feature with a link adds the intent filter to `MainActivity` in the manifest.
  Every link reaches the shell only through `core.shell.PendingLink`: `MainActivity` offers the link it was started
  with once (`onCreate` without saved state) and every link from `onNewIntent` (the activity is `singleTop`); the
  shell's navigation controller is built without the activity, so it never reads the activity's intent itself; the
  shell takes the link with `navController.handleDeepLink`, guarded like every other way in. While locked the latest
  link waits for the unlock, while signed out it is dropped (also the launch link, also after recreating). A link
  waiting while locked is lost when the process ends or the activity is recreated. Still to do by the first feature
  with a link: pass `handleDeepLink` a copy of the intent without the task flags (`FLAG_ACTIVITY_NEW_TASK` makes
  Navigation restart the task and lose the back stack), keep the waiting link across recreation, and test both.
- Navigation API (L2): `Navigator.navigate(route, NavigationOptions(popUpTo = PopUpTo(Route::class, inclusive),
  singleTop))`, `replace(route)` (the new screen takes the place of the current one; Back leads to the one before),
  `back()`, and `backWithResult(ResultKey<T>("feature.name"), value)`, which stores the value in the saved state of
  the screen below and goes back; that screen reads it with `entry.results().latest(key)` (a `StateFlow`) and calls
  `consume(key)` once it used it. Results survive locking and recreating; their type must fit a `Bundle`. The
  navigation controller never leaves `FeatureGraph`.
- Session scope (A01.2, A01.6): view models of the signed-in shell (`viewModel()` / `hiltViewModel()` in a screen)
  belong to the session: `core.shell.SessionViewModels` clears them and cancels their scopes when the session ends
  (sign-out, 401, invalid key, also while locked), so the next user gets new instances. Keep nothing of a user in
  singletons; data that must survive the end of a session registers a `SessionEndListener`.
- A screen that must not re-lock while shown calls `KeepUnlockedWhileShown()` (A00.11). The test feature
  `testing.TestCookingFeature` shows all of this (permission guard, link, top-bar action, keep unlocked, a result,
  `replace`, a session view model, a one-shot event).
- API: DTOs and Retrofit interfaces are generated at build time from `backend/openapi/openapi.json` (openapi-generator,
  `kotlin`/`jvm-retrofit2`, package `core.network.generated`, not committed). Features never call them directly:
  they use a service in `core` or their own repository that runs every call through `ApiCaller`
  (`call`, `callWithoutContent`, `callForResponse`), which returns `ApiResult` with one error type `ApiError`
  (`Problem(status, code, detail, fieldErrors, retryAfterSeconds)`, `NoConnection`, `ServerUnavailable` for 502–504
  without problem details, i.e. a proxy whose server is down, `InvalidResponse`; `ApiErrorMessages.general` turns any
  of them into a message), reports 401
  and 403 `PASSWORD_CHANGE_REQUIRED` to the session and never retries. `ApiClients.forServer(address)` builds the
  interfaces; bearer token and `Accept-Language` are added by the client. JSON is `ApiJson.json`. Never log requests,
  answers, tokens or passwords. A header the contract does not show (such as `If-None-Match`) gets a small hand-written
  Retrofit interface in `core.network` (`TextsApi`) and is reported as a contract gap.
- Session: `core.session.SessionManager` owns sign-in, token, unlock, re-lock and sign-out; screens follow its
  `SessionState`. Data that must survive a lost token registers a `SessionEndListener` (`@IntoSet`, A01.2). The token
  is stored only encrypted (`TokenVault`, keystore AES-GCM); the password never.
- Inside `SessionManager` an action belongs to the session it started in, compared by identity: `DeviceSession`
  (sign-in to end) or `OpenSession` (one unlocked stretch with its token). After a suspension, signed-in states are
  shown only through `show`, sessions end only through `endSession` (once; later callers and `signIn` wait), and
  stored data changes only under a condition checked inside the store's transaction. Check the session before every
  further request of an action: it would carry the next user's token. Work that needs the token runs in
  `OpenSession.work` (locking cancels it), other work of the session in `DeviceSession.work`. Steps that must not
  come apart run in `NonCancellable`: the app start, a sign-in from its request on, a password change, token +
  setting + key, the end of a session (every step runs, the first failure surfaces afterwards). A 401 or 403 counts
  only if its request was sent with the token in force; answers from before the last password change are ignored. A
  demanded password change is taken back only by a successful change or by an answer about the user to a request
  sent after the latest demand; while the password screen shows, the app asks on every return to the foreground.
  View models outside the shell
  (sign-in, password, unlock) outlive the session: they clear typed passwords when it ends.
- Device functions sit behind interfaces in `core.device` and `core.security` (`MonotonicClock`, `AppVisibility`,
  `DeviceInfo`, `KeyStoreGateway`, `DeviceAuthenticator`), bound in `core.di.DeviceModule`; their thin Android
  implementations are annotated `@DeviceAdapter`. Tests replace the module with `testing.FakeDeviceModule` (D7).
- Texts: no literal user-facing text in Kotlin. Keys are referenced only as `TextKeys.<CONSTANT>` (generated from the
  backend property files: a key that exists in no file does not compile) and resolved with `text(key, args…)` in
  composables or `Texts[key]` elsewhere; view models hand out `UiMessage` (key + arguments, resolved when drawn).
  New app texts go into `backend/src/main/resources/i18n/android-app_{en,de}.properties` (`android.<area>.<element>`);
  texts shown before sign-in must be `android.login.*` or `common.app.*`. The default texts `values/` and
  `values-de/` are generated at build time (`grocman.texts` plugin in `android/build-logic`, escaped so that every
  text comes out literally) and not committed. Lookup: server text of the chosen language → built-in of that
  language → server English → built-in English → key. Placeholders `{n}` are replaced by `Placeholders.fill`, never
  by `String.format` or resource formatting. The language is chosen in the app (`SessionManager.chooseLanguage`),
  never taken from a configuration change. Numbers, amounts and dates are formatted only with `core.i18n.Formats`
  (`formats()` in composables). `TextKeyConsistencyTest`, `TextResourceEscapingTest` and `NoLiteralTextTest` guard this.
- Top bar: the shell owns it; a screen declares title, back arrow and its actions with
  `TopBar(text(key), onBack = …, actions = listOf(TopBarAction(label, icon) { … }))` (the scanner icon of A00.4 and the
  notification bell come in this way). A screen without the call has no bar.
- Errors: view models turn an `ApiError` into what the user reads only with `core.network.ApiErrorMessages`
  (`general(error)`, `fields(error)` for form fields); never map codes or statuses by hand in a feature.
- Server enums are never shown raw: label them with `enumKey(EnumLabels.X, value)` (`common.enum.<EnumName>.<VALUE>`);
  a new enum is added to `EnumLabels.all`, and `TextKeyConsistencyTest` then fails for any value without a text.
- Time and money: dates, times and prices use the installation's time zone and currency from the server's settings,
  never the device's zone or locale currency (Q-NF-5); `Formats` only formats.
- PATCH: generated request models leave out `null` properties (absent = unchanged). A property that must be cleared
  (JSON `null`) needs a hand-written request DTO with an explicit `JsonNull` for it; never send the generated model
  for a clear.
- Network: plain HTTP is allowed for home networks (the sign-in screen warns), and https trusts the system and the
  user-installed certificate authorities (`res/xml/network_security_config.xml`, D23). Redirects between https and
  http are not followed; OkHttp drops the bearer token on a redirect to another host. Main code writes no log output
  at all (`NoSecretLoggingTest`), and own types carrying a token or password hide it in `toString`.
- Locking (A00.11): with unlocking on, the plain token leaves memory in the background, at once with "immediately",
  otherwise when the lock delay has passed (timer on the app scope, the check on return as safety net). While locked
  the shell is not composed at all, so none of its windows (dialogs, menus, sheets) or back handlers exist; its state
  lives in a `SaveableStateHolder`, so the back stack and everything kept with `rememberSaveable` survive unlocking
  (keep screen state that must survive in `rememberSaveable` or a view model). Back on the lock screen moves the app
  to the background. A system unlock dialog runs inside `AppLock.whilePrompting`: the background phase it causes
  (PIN screen on Android 11+) never counts for the lock. Lock settings that change in the background apply at once,
  measured from leaving; a dialog confirmed in the background (unlocking or switching unlocking on,
  `AppLock.onAuthenticated`) starts the count anew and locks after `AppLock.RETURN_GRACE_MILLIS` at the earliest.
  Every unlock and key decision lives in `UnlockPolicy` and `TokenVault`, not in
  the `@DeviceAdapter` classes.
- Effects and events (A00.11): every effect of a screen runs again after each unlock and after recreating the
  activity (the shell is composed anew). Loads and one-shot actions therefore belong in the view model (start them in
  `init` or on a user action), never in `LaunchedEffect(Unit)`. A one-shot event for the screen (a short message, "go
  on to the next screen") is sent with `core.event.EventQueue.send` and handled with `ConsumeEvents(queue) { … }`
  (`core.ui`), which consumes it, so it never repeats. Settings, More and the test feature follow this. The one
  deliberate exception is the lock screen outside the shell: it opens the system dialog each time it appears
  (`LaunchedEffect(Unit)`), and its view model ignores a second request while a dialog runs.
- Room: schemas are exported to `app/schemas` and committed. Once a database version has been merged to `main`, a
  change needs a new version, a `Migration` and a migration test (`MigrationTestHelper`) per version; destructive
  migration is never used. Version 1 is not yet on `main` and was changed in place.
- UI: components of `core.ui.component` (`ScreenColumn`, `PrimaryButton`, `LabeledTextField`, `ChoiceGroup`, …);
  touch targets ≥ 48 dp (`TouchTarget`), every icon button with a content description, portrait and landscape.
- Tests (JVM, `./gradlew check`): view models, repositories and logic with plain JUnit and the fakes of
  `src/test/kotlin/…/testing` (`SessionFixture` wires the whole session layer against `FakeServer`, a MockWebServer
  that answers like the backend); wait for asynchronous results with `eventually { … }`, never with a virtual
  timeout. JVM tests use `testing.InMemoryDataStore` (the file-based DataStore cannot replace its file on a Windows
  JVM); the Robolectric UI tests use the real one. `FakeClock.sleep` wakes when the test moves the clock. Race tests hold a caller with `Hold` / `HoldPoint`
  (`testing`) at a point of a fake, never with a delay; `launch` only queues, so a coroutine that must have reached
  its waiting point before the test goes on is awaited with `awaitArrival()` or started `UNDISPATCHED`;
  `FakeClock.awaitSettled()` proves that a timer has seen the new time, `awaitSleepers(n)` alone does not. Compose UI tests run on Robolectric with Hilt (`@HiltAndroidTest`, `@Config(application =
  HiltTestApplication::class)`, `AppDriver` drives the real app). Kover enforces ≥ 90 % lines (Q-QA-2) on everything
  except composables and the `ui` packages, generated code, Hilt modules, the entry points and `@DeviceAdapter`
  classes; never add other exclusions. Compiler warnings and Lint warnings fail the build; `MissingTranslation` is an
  error.

## End-to-end tests (Q-QA-5)

- The tests in `e2e/` (Playwright, Chromium only; a package of its own with its own lockfile, pinned versions and
  licence check) use the complete image in a real browser against a stack of their own: `deploy/docker-compose.e2e.yml`
  (`grocman-e2e-app`, `grocman-e2e-db`, `grocman-e2e-product-service`, `grocman-e2e-mailpit`, `grocman-e2e-gateway`; the
  database in memory, ports 18090 and, for the page of the mail catcher, 18091 on localhost only, project and names
  apart from the test stack). The stack has no way to the internet: application, database, the stand-in for a barcode
  service and the mail catcher are in a network marked `internal`, and only the gateway, which passes TCP on to the
  application and to the page of the mail catcher unchanged, publishes the ports. They cover the main flows of a
  milestone; rules and special cases are tested in `backend/` and `web/`.
- Only `scripts/e2e.sh [--keep] [image] [-- arguments of playwright test]` starts them: it never builds the image,
  starts the stack, waits until the application is healthy, runs the tests, removes the stack (also after a failure,
  Ctrl+C or a closed terminal) and ends with the exit code of the tests; `--stop` removes a stack that was kept or left
  behind. One run at a time per machine (the never-started container `grocman-e2e-lock` marks it). A failed run leaves
  trace, screenshot, video and `stack.log` in `e2e/test-results/`.
- One file `e2e/tests/<flow>.spec.ts` per flow, importing `test` and `expect` from `e2e/support/test.ts`; the name of a
  test starts with its identifiers (`Q-QA-5 W04.4: …`). Fixtures: `users` (`signedIn({ permissions, language })`: a user
  with a role of its own), `app` (the frame of every page; `app.in('de')`), `t` and `texts` (texts of the application by
  key, read from the running server), `masterData` (records created through the API), `administrator` (the API with the
  administrator's session). The administrator signs in only in `administrator.setup.ts`; no test changes this user.
- A test creates what it needs under names of its own (`e2e/support/unique.ts`) and never relies on other tests or an
  empty database; tests run in parallel and against a kept stack. Data the flow is not about comes from the API
  (`e2e/support/masterData.ts`).
- Barcodes are looked up only at the stand-in `grocman-e2e-product-service` (fixed, made-up answers in
  `e2e/product-service/`): the set-up project `barcodeServices.setup.ts` deactivates the shipped services and adds the
  stand-in before every flow, and no test activates a shipped service. Barcodes for a lookup come from
  `e2e/support/productService.ts` (`lentilsOfService`, `oatDrinkOfService`, `barcodeUnknownToService`). No test, and
  nobody working on the tests, opens a connection to an address outside the machine, not even to prove that none is
  possible: isolation is shown from the configuration of the network and the routes.
- Mails go only to the mail catcher `grocman-e2e-mailpit` (internal network, no relay, recipients at `example.org` only)
  and are read with the fixture `mails` (`mailsTo(user)` with `expect.poll`). `notifications.setup.ts` sets the sender
  and the time of the daily mail (23:59) once and takes users of killed runs out of the recipients; no test changes
  these settings. Who gets mails is one list of the installation: only the fixture `mailRecipients` changes it.
  Notifications are about the stock of all tests: a test looks only at its own product, and stock that is not about
  notifications gets a far-off due date or none. Whoever lets stock become due does it inside `withNotificationsAlone`
  (`exclusive.ts`; not nested), from the first booking until all of its own notifications are settled, because the bell
  shows only the 8 newest; such a test adds `NOTIFICATIONS_WAIT_MILLISECONDS` to its time limit.
- Stock is booked through the API with the fixture `stock`, on the pages with `BookingDialog`, `BookingPage` (under
  "Bookings") and `StockPage` (`expectEntries` names every entry of a product and reads its cells); `JournalPage`
  (`expectRow`, `expectSums`), `Notifications` and `csvRecords` read journal, bell / start page and exports. Days and
  times come from the fixture `clock` (time zone of the installation as the server names it); a day the server chooses
  is compared with the day read before and after it. A new helper that takes a text of the page or arguments of a key is
  entered in `FIRST_ARGUMENT` / `KEY_ARGUMENTS` of `e2e/eslint/no-written-text.js`. Dates in mails: `mailDateIn`.
- Helpers of `e2e/support`: a PDF is read with `readPdf` (`pdf.ts`: texts and drawn shapes of every page in millimetres
  from the top left corner; a sheet of labels is compared with the numbers of its format as the API gives them, never
  with other labels of the same sheet); a picture counts only when it has loaded (`app.expectPicture`); row menus are
  opened only through `app.chooseRowAction` (a scroll event of the table's own region right after the click closes the
  menu); expected prices come from `priceIn`. Whoever creates or orders product groups on a page does it inside
  `withProductGroupsAlone` (`exclusive.ts`; not nested): an order names every group there is. A new helper of
  `support/app.ts` that takes a text of the page as its first argument is entered in `FIRST_ARGUMENT` of
  `e2e/eslint/no-written-text.js`.
- More helpers of `e2e/support` (W06, W04, D78, D79): tables edited like a spreadsheet are driven with `EditableTable`
  (`editableTable.ts`: `cell(row, column)`, `edit(row, column, text)`), the table of stock entries with `EntryTable` and
  its `SaveView` (`entryTable.ts`: `expectPlanned` compares all that is said of an entry, `book` waits for the
  confirmation). A test narrows the stock page by a location of its own before "Edit as table", because the search text
  does not come along, and reads in this table, opened anew, that the server keeps a tare or a note, not only through
  the API. The page of a product is `ProductPage` (`productPage.ts`): `expectFigures` gets the answer of `GET
  /stock/products/{id}`, never numbers of the test; `StockPage` with `isInTab: true` reads the list in the tab, where no
  line names the product; `JournalPage.expectRows` compares several bookings of one type, each with an amount of its own
  (`key`, `isReversal` where they matter), and `expectReversed` reads the mark of a reversed booking. A record of the
  test in a list that other tests and earlier runs fill is searched for first: a list shows 25 rows per page, and a kept
  stack has more. A helper that takes texts of the page in another place than the first is entered in `TEXTS_AT` of the
  lint rule, one that takes them in a property in `OPTIONS`, each with a refused and an accepted snippet in
  `rules.test.js`. A confirmation (W00.8) that a test needs for longer than 10 s is hovered; other pages are meanwhile
  looked at in a second tab (`context.newPage()`). Never call `scripts/e2e.sh --stop` while a run of your own may still
  be going on in the background: it takes the stack away from it.
- Helpers of `e2e/support` for merges, state changes and the creation of a product (W20.3, W20.4, W05.4): entries that
  differ in price or state say so in `ShownEntry` (`priceOfOne`, `state`). Merges start with
  `StockPage.startMerge(entries)`, state changes with `startStateChange(entry, action)`; `openMenu(entry)` leaves the
  menu of a line open to look at what it offers; `expectNothing()` knows the words of the page and of the tab. States,
  actions and transitions come from `masterData.state` / `action` / `transition`, an entry in a state from
  `stock.changeState`. `JournalPage`: `states` (empty: none is shown), `wentIn` and `counted` of a row,
  `expectReversed(type, product, lines)` for a booking with several rows. A product is created on the page with
  `ProductCreation` (`productCreation.ts`): `addStock`, `input` (a field of the first stock), `expectProposed(key,
  value)` (the field holds it and is marked as proposed), `create(name)`, and `createWithStock(name, subject)`, which
  also gives the confirmation. `ProductPage.expectFigures` compares every figure of the region with the answer of the
  server (a new figure is added there), `followFigure('toStock' | 'last.booking')` follows a link below them,
  `expectShown(tab)` checks which tab is open. After a booking and before "undo", a flow reads the page that stayed
  open, not only a second tab: a page that does not follow would otherwise pass.
- Elements are found by role and accessible name, never by CSS class; names are texts of the application and are given
  by their key, never written out: only what the test types itself is written, made unique by `uniqueName` /
  `uniqueMark`. ESLint (`e2e/eslint/no-written-text.js`, tested with snippets in `rules.test.js`) refuses written texts
  where a text of the page is expected; a text arriving through a parameter, a loop, an object property or another file
  it cannot see: reviews reject it. The arguments of a key helper (`field`, `button`, `dialog`, `region`) are never
  written out either: `t(…)`, or the constant or property the test made them in. Expected numbers and dates come from
  `numberIn` / `dateIn` (`e2e/support/formats.ts`), never from `Intl`.
- The import (FM-IMP, W26) reads only from the stand-in `grocman-e2e-grocy` (`e2e/grocy/`: the recordings of the
  backend's tests, and households of a test's own under `/households/<mark>`, `…/later`, `…/empty`), never from a
  real Grocy. A flow that imports does it inside `withImportsAlone` (`exclusive.ts`), from saving the address until
  its last import has ended, and calls `leaveTimeForImports(own)` in `test.beforeEach`; the order of the locks is
  always imports, notifications, product groups. The fixture `grocy` (`grocy.ts`, `household.ts`: `Household`,
  `Situation`) imports through the API, checks that preview and run read the address just saved, compares counts with
  what was there before (`grocy.before()`), and settles what an import brings to the bell (`settledAfter` for
  several runs that belong together; never nest `withNotificationsAlone` in it). The page is driven with
  `ImportPage` (`importPage.ts`), imported stock is read with `importedStock.ts`, a hand scanner is typed with
  `scanner.ts`. In CI the whole run ends after 18 minutes (`globalTimeout`); a navigation may take a minute.
- Never wait for a time: wait for what the user sees. Lines have at most 120 characters (ESLint). No retries: a test
  that fails now and then has a defect, in the test or in the application; find it.

## Build and test

The commands are filled in by the work packages that create each part. Local machine settings (JDK paths, caches,
Android SDK) are not in git; if the main checkout has `.tools/env.ps1` / `.tools/env.sh`, load it first.

| Part | Command | Notes |
|---|---|---|
| Backend | in `backend/`: `./gradlew clean check` (all), `./gradlew test` (unit + `*IT` on H2), `./gradlew integrationTestMariadb integrationTestPostgres`, `./gradlew updateOpenApi`, `./gradlew bootRun --args='--spring.profiles.active=dev'` | JDK 25; Docker for Testcontainers; IDE test runs need `-Duser.timezone=Europe/Berlin`; profile `dev` signs in as `admin` / `development` (password change forced) |
| Web | in `web/`: `npm ci`, `npm run check` (generated client up to date, dependency licences, lint, type check, tests with coverage, build to `web/dist`, bundle check), `npm run dev` (proxies `/api` to `GROCMAN_BACKEND_URL`, default `http://localhost:8080`), `npm test`, `npm run generate:api` | Node 24; tests run in `Europe/Berlin` |
| Android | in `android/`: `./gradlew check` (compile with warnings as errors, Lint, unit + Robolectric/Compose UI tests, Kover ≥ 90 %, build-logic tests), `./gradlew assembleDebug` (APK in `app/build/outputs/apk/debug/`), `./gradlew :app:testDebugUnitTest --tests '*SessionManagerTest'` (one class), `./gradlew :app:contractSmokeTest -PgrocmanServer=http://localhost:<port>` (API layer against a backend started with profile `dev`; changes the password of `admin`) | JDK 21; Android SDK with platform 37.2 and build-tools 37.0.0 (`ANDROID_HOME` or `local.properties`, not in git); release signing only from the environment (`GROCMAN_KEYSTORE_FILE`, `GROCMAN_KEYSTORE_PASSWORD`, `GROCMAN_KEY_ALIAS`, `GROCMAN_KEY_PASSWORD`; `GROCMAN_VERSION_CODE`, `GROCMAN_VERSION_NAME`) |
| End-to-end | from the repository root, after `npm run build` in `web/` and `./gradlew bootJar` in `backend/`: `sh scripts/build-image.sh --apk none grocman:local`, then `sh scripts/e2e.sh` (another image: `sh scripts/e2e.sh grocman:mine`; one flow: `sh scripts/e2e.sh -- signIn --workers 1`; `--keep` leaves the stack running for `npx playwright test … --headed` in `e2e/`, `--stop` removes it); in `e2e/`: `npm ci`, `npm run check` (licences, lint and the tests of its rule, types, list of tests; needs no stack) | Node 24, Docker with Compose; http://127.0.0.1:18090 (`GROCMAN_E2E_HTTP_PORT`), caught mails at http://127.0.0.1:18091 (`GROCMAN_E2E_MAIL_PORT`), containers `grocman-e2e-app` / `grocman-e2e-db` / `grocman-e2e-product-service` / `grocman-e2e-mailpit` / `grocman-e2e-gateway` (the images `mariadb`, `nginx` and `axllent/mailpit` are pulled at the first run), beside the test stack; the image is never built by the script: build it again after a change |
| Stack | complete image from the repository root, after `npm run build` in `web/`, `./gradlew assembleDebug` in `android/` and `./gradlew bootJar` in `backend/`: `sh scripts/build-image.sh --apk debug grocman:local` (`--apk debug` needs the debug APK; without the Android build use `--apk none`, the download then answers 404; `--apk release` takes the signed APK; `docker build -f backend/Dockerfile .`), smoke test `bash scripts/smoke-test-image.sh grocman:local [apk]`; backup image from the repository root: `docker build -t grocman-backup:local deploy/backup`, its tests: `bash deploy/backup/test.sh` (runs inside that image, no database); test stack from the repository root: `docker compose -f deploy/docker-compose.dev.yml up -d --build` (after the same three builds), stop with `docker compose -f deploy/docker-compose.dev.yml down` (`-v` also deletes the data); docs check: `sh scripts/check-docs.sh`; workflow lint (Git Bash and Linux): `MSYS_NO_PATHCONV=1 docker run --rm -v "$(pwd -W 2>/dev/null || pwd):/repo" -w /repo rhysd/actionlint:1.7.12` | `deploy/docker-compose.dev.yml`: app http://localhost:18080 (web UI, `admin` / `admin-dev`), Adminer :18081, Mailpit :18025; same container names as production, so only one of the two stacks can run |

## Git

- One branch per milestone (`m0`, `m1`, …), one sub-branch or worktree per work package (`m0-b1-backend-skeleton`; not `m0/…`, git cannot hold both `m0` and `m0/x`).
- Small commits with English messages. Merge after the review has passed.
- Push, releases and repository settings only after the owner has confirmed.

## Workflows for Claude Code (recipe import, meal plan, shopping)

_To be written in M9 (Q-DOC-3, API-SCRIPT-4); successor of the workflows in the Cookbook repository._
