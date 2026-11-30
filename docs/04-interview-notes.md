# Interview Notes (steps 0 to 5, patterns, admin screens, Postgres, health documents, facts, safety rules, LLM)

Format for every step: **concept → likely question → honest critique of the code**. In the interview you will see working but flawed code, so the critique is the main exercise.

## 1. Records: `HealthMetrics`, `AssessmentRequest`
A record is an immutable data carrier. The compiler generates the constructor, accessors, `equals`, `hashCode` and `toString`.
- **Likely question:** "Record vs. Lombok `@Value` vs. a plain class?"
- **Answer:** a record is final, cannot extend a class, and can implement interfaces. Lombok is a compile-time tool, a record is a language feature.
- **Senior trap:** a JPA `@Entity` cannot be a record. Hibernate needs a no-arg constructor and mutable fields. Records are for DTOs and value objects.

## 2. Enums with behavior: `BmiCategory`, `ActivityLevel`
`ActivityLevel` holds its own `factor`, so there is no `if (level == MODERATE) return 1.55`.
- **Smell:** Switch Statements. refactoring.guru fixes it with Replace Conditional with Polymorphism.
- **Critique:** `BmiCategory.of()` is still an if-chain. For numeric ranges that is fine. Over-engineering is also a defect.
- **Likely question:** "Rewrite this if/else without if/else." Options: enum with fields, Strategy map, polymorphism.

## 3. Switch expressions: `adviceFor`, `sexConstant`
A switch expression over an enum must be exhaustive. Adding `BmiCategory.SEVERE` breaks compilation until every switch handles it.
- **Why it matters:** the compiler finds every place to update, unlike an if/else chain that fails silently.
- **Trade-off:** adding a category means editing the switch (an OCP violation). Moving `advice` into the enum fixes that.

## 4. Dependency injection: `HealthController` → `HealthMetricsService`
- **Likely question:** "Why constructor injection over field `@Autowired`?"
- **Answer:** the dependency can be `final`, the object is never half-built, tests need no reflection, and a missing dependency fails at startup.
- **Critique (DIP):** the controller depends on the concrete class, not an interface. With one implementation it is acceptable. Introduce an interface when a second implementation appears or you need a mock.

## 5. Layering and DTOs
Controller (HTTP) → service (rules) → repository (data). `@Valid` on the DTO validates at the boundary.
- **Likely question:** "Why not expose entities directly?"
- **Answer:** it leaks the schema, risks mass assignment, and ties API versioning to the database.

## 6. Flaws in the current code (practice spotting these)
| Smell / principle | Where | Fix |
|-------------------|-------|-----|
| Long Parameter List | `calculate(sex, birthDate, heightCm, weightKg, level)` | Introduce Parameter Object |
| Primitive Obsession | `int heightCm`, `double weightKg` | `Height` / `Weight` value-object records |
| Hidden dependency | `LocalDate.now()` in the service; the test uses `minusYears(40)`, fragile around birthdays | inject a `java.time.Clock` |
| Misplaced types | `Sex`, `ActivityLevel` nested in the service, used by controller and DB | move to a domain package |
| Precision | `double` for BMI is fine; for money use `BigDecimal` | know why |

## 7. Database design
- **Reference tables vs. enums:** goals, diets and locations are tables because the admin configures them without redeploying (OCP applied to data). `role` and `sex` are fixed, so a CHECK constraint is enough.
- **Flaw:** `excluded_foods` is a comma-separated string, violating first normal form (1NF). Fix: a join table.
- **Flaw:** `app_user.weight_kg` holds only the current value. Progress tracking needs a `weight_log` history table.
- **`ddl-auto: validate`:** Flyway owns the schema, Hibernate only checks entities against it at startup.
- **Seed password:** a placeholder in V2, replaced at startup by `AdminBootstrap` (BCrypt). Never store plain text, and never commit a real hash.

## 8. JPA entities and mapping (`user/`, `workout/`, `meal/`, `catalog/`)
- **`@Enumerated(STRING)`**, never `ORDINAL`: reordering the enum would silently corrupt stored data.
- **`@ManyToOne` is EAGER by default.** We set `LAZY` everywhere. Consequence: with `open-in-view: false`, lazy fields can only be read inside a transaction, so services map to response records before returning (`LazyInitializationException` otherwise).
- **`equals`/`hashCode` on the id only**, with a constant `hashCode`: the hash must not change when `persist()` assigns the id, otherwise the entity is lost in a `HashSet`. Trade-off: every entity of a class shares one bucket.
- **`BigDecimal` for DECIMAL columns** (weight, hours). `double` gives binary rounding errors.
- **`@MapsId`** (shared primary key): `UserPreference`'s id is also its foreign key to `AppUser`, so a user can have at most one.
- **Rich entity vs. setters:** `UserPreference.change(...)` and `AppUser.changePasswordHash(...)` instead of generic setters. Constructors take every required field, so an object is never half-built.
- **N+1:** loading a template's days and then each day's exercises costs many queries. `JOIN FETCH` on two `List` collections throws `MultipleBagFetchException`. We used `@BatchSize(50)`; alternatives are `Set` collections or two separate queries.
- **Aggregates:** `cascade = ALL` + `orphanRemoval = true` on template -> days -> exercises. Clearing the list and re-adding replaces the children in one transaction.
- **Flaw:** three near-identical catalog classes (Duplicated Code). Abstracting them would hide that the three may diverge.

## 9. Spring Data, transactions and idempotency
- **Derived queries** (`findByGoalCodeAndLocationCodeOrderById`) are built from the method name and walk associations (`goal.code`).
- **`@Transactional(readOnly = true)`** skips dirty checking. A `@Transactional` method works through a proxy, so calling it from inside the same class bypasses the transaction (self-invocation).
- **`PUT` is idempotent**: preferences and catalog items are upserts. `POST` creates a new resource each time.
- **Check-then-insert is a race.** Two requests can both pass `existsByEmail`. The `UNIQUE` constraint is the real guard, and we flush inside a `try` to turn its violation into a 409. The same trick makes "delete a referenced row" a clear 409 instead of a 500 at commit time.

## 10. Validation and error handling (`web/ApiExceptionHandler`)
- **Bean Validation** at the boundary (`@Valid`), including nested lists (`days[0].exercises[0].name`). Cross-field rules (days must match `daysPerWeek`) cannot be expressed per field, so the service checks them.
- **`@RestControllerAdvice` + `ProblemDetail`** (RFC 9457): one error shape for the whole API.
- **Filters vs. MVC:** 401 and 403 come from servlet filters, before Spring MVC, so the advice never sees them. `JsonSecurityErrors` gives them the same shape.
- **Status codes:** 400 malformed or invalid, 401 not authenticated, 403 authenticated but not allowed, 404 missing, 409 conflicts with current state.
- **Mass assignment:** `RegisterUserRequest` has no `role` field, so a client cannot choose its role. Extra JSON properties are ignored.
- **Logging secrets:** a record's generated `toString` prints every field, so password-carrying records override it.

## 11. Security (`security/`)
- **Stateless JWT:** the token carries identity and role; the server checks signature, expiry and issuer on each request. HS256 = one shared secret (anyone who can verify can also mint tokens); RS256 separates the two.
- **CSRF disabled** is correct only because auth is a bearer header, not a cookie.
- **Deny by default** (`anyRequest().authenticated()`), plus a URL rule for `/api/admin/**` and `@OwnerOrAdmin` (a composed `@PreAuthorize`) for per-user data. URL rules and method security complement each other.
- **User enumeration:** same 401 for an unknown email and a wrong password, and one BCrypt comparison against a dummy hash even when the email is unknown, so response time does not give it away. Registration's 409 still reveals which emails exist (a common, deliberate trade-off).
- **BCrypt** ignores everything after 72 bytes, so passwords are capped at 72. Hash behind the `PasswordEncoder` interface so the algorithm can change.
- **Stale roles:** the role is frozen in the token until it expires. Fixes: short TTL, refresh tokens, or a revocation list.
- **CORS** is a browser rule. The preflight `OPTIONS` carries no token, so CORS must run before authentication. Use an explicit origin list, never `*` with credentials.
- **Flaws:** no rate limiting or lockout on login, no refresh tokens or logout revocation, the generated admin password is logged (acceptable for local dev only).

## 12. Strategy and the recommendation engine (`plan/`)
- **Strategy:** `WorkoutMatchStrategy` has two implementations (`SameLocationWorkoutMatch`, `AnyLocationWorkoutMatch`). Spring injects `List<WorkoutMatchStrategy>` sorted by `@Order`, so a new rule is a new class and no existing code changes (Open/Closed). No `if/else` chain and no Factory needed.
- **Static method on an interface** (`bestFit`) shares logic between strategies without an abstract base class.
- **Hard vs. soft constraints:** location falls back (and says so in `matchedBy`), diet never does. A vegan getting a chicken plan is worse than getting nothing.
- **Domain correctness:** stored meal calories are proportions, scaled to each user's target so the plan adds up to it. Targets below 1200 kcal are raised, with a note.
- **Flaws:** the excluded-food check is a substring match (misses plurals and synonyms), so it only warns. Workouts reuse the same exercises per location and vary only sets and reps. Plank is stored as "4 x 8" although it should be a duration (`reps` is a string that mixes a number and a unit).

## 13. Flyway discipline
- Applied migrations are immutable: Flyway stores a checksum and refuses to start if one changes. New data means a new `V3__...`.
- `INSERT ... SELECT` over a cross join, with `NOT EXISTS` guards, generates 90 combinations of data without hard-coded ids.

## 14. Testing
- **Boot 4 split the test slices into separate starters**, so we use `@SpringBootTest`. A `@Transactional` test rolls back after each method (service and repository tests); a `JdbcTemplate` shares the same transaction, so SQL deletes used to set up edge cases roll back too.
- **Real HTTP tests** (`RANDOM_PORT`) exercise the whole filter chain (401/403, CORS preflight, admin rules). They commit data, so each class gets its own in-memory database name.
- **A matrix test** (5 goals x 6 diets x 3 locations) proves the seed data has no gaps.
- **Gap:** no frontend tests, and no tests for concurrency (the duplicate-email race is only reasoned about).

## 15. Frontend (React + TypeScript)
- **Effects order:** React runs child effects before the parent's. A token wired up in a parent effect would arrive after the first fetch of a child page, so the API client owns the token and it is set synchronously.
- **Derived state vs. effects:** the preferences form mounts only when its data exists and builds its state from props, instead of filling state in an effect (an extra render and a flash of an empty form).
- **Race conditions in fetching:** `useFetch` ignores a response that arrives after the component unmounted or the inputs changed (`cancelled` flag, the same idea as `AbortController`).
- **Route guards are UX, not security.** The server re-checks everything. Decoding the JWT in the browser only drives the UI.
- **Token storage:** `localStorage` is readable by any injected script (XSS). An httpOnly cookie hides it from scripts but brings CSRF back. There is no free lunch, and the answer depends on the threat model.
- **TypeScript:** string-literal unions instead of enums (`erasableSyntaxOnly` forbids enums); a union exists only at compile time. `fetch` rejects only on network errors, never on HTTP errors, so the client converts non-2xx answers into `ApiError`.
- **Accessibility:** labels linked with `useId`, `aria-invalid` and `aria-describedby` for errors, visible focus, 44px touch targets.

## 16. Template Method and Builder (`admin/AdminPlanService`, `AppUser.Builder`, test `Registrations`)
**Template Method.** `AdminWorkoutService` and `AdminMealPlanService` had the same flow (list, get, create, update, delete). `AdminPlanService<E, REQ, VIEW>` now owns that skeleton and each subclass supplies only the differing steps: `newEntity`, `replaceState`, `toView`, plus an optional `validate` hook.
- **Likely question:** "Template Method vs. Strategy?" Template Method varies steps through **inheritance** (compile time, one hierarchy, the base class calls the subclass: the Hollywood principle). Strategy varies them through **composition** (swappable at runtime). This repo has both: the recommendation engine is Strategy, the admin CRUD is Template Method.
- **Spring trap:** the skeleton methods are not `final`. `@Transactional` works through a CGLIB subclass proxy, and a `final` method cannot be overridden by it, so the transaction would be silently skipped.
- **Abstract step vs. hook:** an abstract method must be implemented; a hook has a default (`validate` does nothing) and is overridden only when needed.
- **Critique:** inheritance couples subclasses to the base class (fragile base class), and with only two subclasses the rule of three says this is borderline. Over-engineering is also a defect. Composition (a generic `PlanCrud<E>` helper) would work too.

**Builder.** `AppUser` had a 9-argument public constructor (Long Parameter List / telescoping constructor: three Strings and two enums in a row are easy to swap). `AppUser.builder()` uses named steps and `build()` enforces that a user is never half-built. The role defaults to `USER`, so an admin must be asked for explicitly (least privilege).
- **Likely question:** "Builder vs. constructor vs. setters?" Setters allow a half-built, mutable object. A builder keeps the object immutable-ish and validated in one place.
- **Critique:** a lot of boilerplate (Lombok's `@Builder` generates it); a JPA entity still needs its protected no-arg constructor; a builder cannot make a compile-time check that every required field was set, only a runtime one. For pure data with many fields a record plus a Parameter Object is often enough.
- **Test Data Builder** (`Registrations.aRegistration().email(..).build()`): every test starts from a valid default and names only what matters. An *Object Mother* (static factories like `anAdultUser()`) grows one method per variant; a builder composes variants.
- **Related smell still open:** `HealthMetricsService.calculate(sex, birthDate, heightCm, weightKg, level)` (section 6). A Parameter Object (a record) is the fix there, not a Builder.

## 17. Admin screens and a bug worth remembering
**A bug I introduced (and what it teaches).** Registration caught `DataIntegrityViolationException` and always answered "email already registered". A CHECK-constraint failure then showed up as a fake duplicate email, and the real cause was only visible in the server log. Fix: look at the **SQLSTATE** (`23505` unique, `23503` foreign key; H2 and PostgreSQL share them) and rethrow anything else (`web/DbErrors`).
- **Likely question:** "How do you handle a unique-constraint race?" Let the database be the guard, catch the *specific* violation, and map only that to a 409.
- **Rule:** never catch a broad exception and assume its cause. A wrong, confident message is worse than a generic 500.
- **Operational lesson:** running `mvn test` while the app runs from the same `target/classes` mixed old and new classes in the live JVM and produced that CHECK failure. Stop the app first, or build to a different directory.

**Frontend (admin area).**
- **Role-gated routes are UX only:** `AdminLayout` shows "Admins only" to a normal user, but the server returns 403 on every `/api/admin/**` call without an ADMIN token (verified with a user token).
- **Controlled forms with nested lists:** state holds strings, updates are immutable (`map`/`filter`, never `push` on state), and numbers are converted once on submit. The number of day blocks *is* the "days per week" value, so the backend rule (exactly n days numbered 1..n) cannot be broken from the UI.
- **`key` to reset state:** `<WorkoutForm key={templateId ?? 'new'} />` makes React mount a fresh form when another template opens, instead of reusing stale state.
- **Server errors map back to inputs:** the backend's `days[0].exercises[1].name` keys match the form structure, so each message appears under its own field; the rest go to a summary.
- **Inline two-step delete instead of `window.confirm`:** the native dialog blocks the page, can't be styled, is worse for assistive tech and freezes automated browsers.
- **Flaws:** no optimistic updates or concurrency control (two admins editing the same template: last write wins, so a `version` column with optimistic locking would be the fix); lists are not paginated; the form has no unsaved-changes warning; none of this UI has automated tests.

## 18. Moving from H2 to PostgreSQL (what a real database shows)
- **Same migrations, two engines:** V1 to V3 ran unchanged on Postgres and Hibernate's `validate` passed, which is the payoff of writing standard SQL. But passing on H2 never proved it; only the real engine does. "H2 in PostgreSQL mode" is an approximation (types, locking, extensions, error codes can differ).
- **Engine-specific migrations in a separate folder** (`db/migration-postgres`): pgvector (`CREATE EXTENSION vector`) cannot run on H2. Flyway version numbers are global across `locations`, so numbers must never be reused; an unused number on one engine is fine. Trade-off: vector features can only be tested against a real Postgres (Testcontainers is the usual answer).
- **Profiles:** `application-postgres.yml` overrides the base config only when the profile is active, so tests and the default run keep using H2.
- **Persistence changes assumptions:** a generated password that is "shown once at startup" is fine on an in-memory DB and a trap on a persistent one (second start prints nothing). Duplicate-email 409s now survive restarts. Seed data in a persistent DB is applied once, never re-applied.
- **Operational:** dev credentials as defaults in `docker-compose.yml` are acceptable for localhost only (bound to `127.0.0.1`), never for anything shared. Named volumes keep data across `down`; `down -v` deletes it.
- **Why pgvector instead of a dedicated vector DB:** one database to run, back up and secure, SQL joins between embeddings and relational data, transactions. A dedicated store wins at very large scale or with specialised indexes.

## 19. Health documents: consent, upload and asynchronous extraction
- **Async with a status field:** upload answers `202 Accepted` at once with status `PROCESSING`; a background worker extracts the text and sets `TEXT_EXTRACTED` or `FAILED`; the client polls. 202 means "received, not done", unlike 201.
- **`@Async` self-invocation trap:** `@Async` (like `@Transactional`) works through a Spring proxy, so calling the method from inside its own class bypasses the proxy and runs synchronously. That is why `DocumentProcessor` is a separate bean from `HealthDocumentService`.
- **Commit before you hand off:** the upload method is deliberately not `@Transactional`. The row must be committed before the worker looks for it, otherwise the worker can run first and find nothing (a classic race).
- **Bounded executor = back-pressure:** 2 threads and a queue of 20. PDF parsing is CPU-bound, so extra threads (or virtual threads, which help with *waiting*, not computing) add nothing. When the queue is full the executor rejects the task and we mark the document failed ("server busy") instead of exhausting memory.
- **Short transaction around the result only:** extraction runs outside any transaction so no database connection is held while a PDF is parsed (`TransactionTemplate` for the final update).
- **Untrusted files:** the type is decided by the file's **magic bytes** (`%PDF-`, strict UTF-8 without control characters), never by the filename or `Content-Type`, which the client controls. Limits on size (5 MB, answered with 413; Tomcat's `max-swallow-size` is needed or the connection is just dropped), pages (50) and characters (100 000). Library error messages are not shown to users because they can quote parts of the file.
- **Strategy again:** `TextExtractor` implementations are injected as an ordered list. Order matters: `%PDF-` is also valid UTF-8, so a PDF extractor must be asked before the plain-text one (a test documents the overlap).
- **No OCR:** a scanned PDF is a picture, so text extraction returns nothing. We say so explicitly instead of failing silently.
- **Privacy by design:**
  - Consent before processing, revocable, purpose-specific (the UI says an AI step will ask again).
  - Data minimisation: only the text is kept, never the file.
  - `@OwnerOnly`: even an ADMIN gets 403. Administrators are not entitled to read medical data.
  - Someone else's document id gives 404, not 403, so its existence is not revealed.
  - The entity has no generated `toString` and nothing logs the text.
  - "Delete everything" removes all text.
- **`Clock` injection:** `LocalDateTime.now()` inside services is a hidden dependency; with an injected `Clock` a test can fix time. (The same smell is still open in `HealthMetricsService`.)
- **Bug found while testing:** the DB filled `uploaded_at` after the insert, so the 202 response showed `null`. Setting it in the application fixed it.
- **Frontend:** a `FormData` upload must not get a hand-written `Content-Type` (the browser adds the multipart boundary); a file input cannot be cleared through React state, only through its ref; polling runs only while something is `PROCESSING` and stops when everything has settled; extracted text is rendered inside `<pre>` as plain text so React escapes any markup in it.
- **Flaws:** the consent table keeps only the latest state (a compliance trail needs an append-only log); extraction has no timeout, so a pathological PDF can hold a worker; documents stay when consent is revoked until the user deletes them; the text is not encrypted at rest; no virus scanning; polling every 1.5 s is crude (server-sent events or WebSockets would push the change); the limit of 10 documents is hard-coded.

## 20. Health facts: human-in-the-loop extraction
- **The principle:** a machine only PROPOSES, a person decides. `PROPOSED` facts never reach a plan; only `CONFIRMED` ones do (`HealthFactService.confirmed(userId)` is the single door the rules engine will use). Extraction is unreliable, so the confirmation step is the safety mechanism, not a nicety.
- **Strategy for extraction:** `FactExtractor` is an interface with a rule-based implementation (`KeywordFactExtractor`); an LLM-based one can be added behind the same interface and the service merges all results. It is a pure function of the text (no DB, no network), so it is tested with plain unit tests.
- **Rule-based means honest limits:** keywords in English and Spanish, one sentence at a time, and a simple negation look-back (`no`, `not`, `without`, `sin`) so "no known food allergies" and "no ligament tear" do not become facts while "knee pain" in the same sentence still does. It will miss synonyms and can be wrong. Negation is a classic NLP problem: false positives (a denied injury reported as real) are worse than a miss here, which is why the look-back exists and why the user reviews everything.
- **Unicode in regexes:** `UNICODE_CHARACTER_CLASS` is needed for `\b` and `\w` to understand accented letters (lesión, rodilla, muñeca).
- **A small state machine:** PROPOSED to CONFIRMED or REJECTED, and either can be changed later (restore a rejected fact, withdraw a confirmation). Transitions are separate `POST .../confirm` and `.../reject` endpoints rather than a free-form PATCH of `status`, so only legal moves exist. Entity methods (`confirm()`, `reject()`, `edit()`) hold the rules; named static factories (`proposed(...)`, `manual(...)`) say how a fact is born and which status it starts in. A fact typed by the user starts CONFIRMED because nobody needs to double-check the user's own words.
- **Edit is not confirm:** correcting a wrong proposal keeps it PROPOSED; the user still has to agree.
- **Cross-field rule:** an INJURY must have a body area, otherwise it could never protect anything (choose GENERAL if unsure).
- **Idempotent refresh:** "find facts again" drops stale proposals, re-runs the extractors and skips anything the document already has in any status, so it never duplicates a fact or resurrects one the user rejected.
- **Two transactions on purpose:** the document is marked `TEXT_EXTRACTED` first and the facts are proposed in a second transaction. If fact extraction crashes, the (valuable) text is not rolled back with it.
- **Privacy rules carried over:** `@OwnerOnly` (not even an admin), 404 for someone else's id, adding a fact needs consent but viewing and deleting never do (withdrawing consent must not trap the user's data), deleting a document deletes the facts found in it (the UI says so), manual facts survive.
- **Shared vocabulary:** `BodyArea` is the enum the rules engine will use to tag exercises. It is duplicated in the database CHECK constraint and in the TypeScript union: three places to update when it grows (a known coupling).
- **Flaws:** keyword lists are hard-coded and tiny; no confidence score; no way to see WHERE in the document a fact came from beyond the evidence sentence; the confirmed fact keeps a copy of text even if the user later edits the source; polling/refresh is manual; `MAX_FACTS_PER_USER` is a magic number.

## 21. A deterministic safety rules engine
- **Why code and not the LLM:** an instruction to an LLM ("avoid deadlifts for this user") can be ignored or misread; a filter in code cannot be talked out of its decision, always gives the same answer for the same input, and can be unit-tested exhaustively. The LLM may later explain the plan, never decide what is safe.
- **Strategy again (third time):** `SafetyRule` implementations (`InjuryRule`, `RestrictionRule`) are injected as an ordered list into `SafetyEngine`; an exercise is removed as soon as one rule objects, and every objection becomes a reason shown to the user. A new rule (for a medical condition, say) is a new class. Rules receive plain values (`SafetyFact`, `ExerciseProfile`), not JPA entities, so they are pure functions tested without Spring or a database.
- **Tri-state, not boolean:** an exercise can be *allowed and checked*, *removed*, or *allowed but UNCHECKED* because nothing is known about it. Treating "unknown" as "fine" silently is how safety holes appear, so unknown exercises are kept but reported ("could not be checked against your health facts: ..."). Likewise a profile with no stress rows (known, harmless) is different from no profile at all.
- **Never fail silently:** facts with no specific body area cannot be matched, so the plan says "could not be applied automatically, check with a professional"; a day left empty is kept and explained instead of disappearing; the response lists every removed exercise with its reason.
- **Only CONFIRMED facts count:** proposed and rejected facts are never read (tested). The rest of the app can only reach health facts through `HealthFactService.confirmed(userId)`, one narrow door.
- **Data modelling:** body areas per exercise live in an `@ElementCollection` (a set of enum values in its own table, no entity class). An `@EntityGraph` loads all profiles with their sets in one query, avoiding N+1 while the plan is checked. A seeded-data guard test fails if any exercise has no profile.
- **A privacy consequence found while building:** the recommendation now says things like "removed because of your lower back injury", which is health information. The endpoint therefore became owner-only (admins get 403). When a feature starts to reveal sensitive data, re-check who can reach it.
- **A decision worth defending:** confirmed facts are still applied after the user withdraws consent for processing new documents. The facts are the user's own confirmed statements and ignoring them could recommend something harmful; the user can delete the facts at any time to stop it. The opposite choice (stop using them) is defensible too, which is why it is written down.
- **Conservative by design:** it does not judge severity ("any exercise loading the injured area goes"), so it can remove too much. That is the safe direction for a wellness app, and it is why a human-written alternative is the follow-up.
- **Flaws:** the tags are a developer's guess and need professional review; exercises are matched by NAME, so a new exercise from the admin editor has no profile until someone tags it (there is no admin screen for tags yet); no rule for conditions such as hypertension or for allergies against meals; no suggestion of alternatives; the engine is only as good as the facts the user confirmed.

## 22. Calling an LLM safely (ports and adapters, privacy, validation)
- **Ports and adapters (Dependency Inversion):** the application depends on `LlmClient`; `GeminiClient` is the only class that knows Gemini's JSON. Swapping provider = one new adapter and a config line; tests use `FakeLlmClient` and an in-process HTTP server that pretends to be Gemini (`GeminiClientTest`), so nothing needs a key or the network. `UnavailableLlmClient` is the Null Object used when no key is set.
- **Four layers of defence, none of which trusts the model:**
  1. *Minimise what goes out.* `ExplanationInput` is the complete list: plan names, kept exercises, meals, calorie target, and only the body-area names where exercises were removed. No identity, no documents, no measurements, no fact wording, no removed-exercise names. A test asserts each of these is absent from the real prompt.
  2. *Separate instructions from data.* Rules live in the system instruction, plan data only in the user prompt, so text inside the data cannot pose as an instruction (a prompt-injection mitigation; the injection surface is also tiny because user documents never reach the prompt).
  3. *Validate the output with code.* Reject answers that are empty, too long, contain links/markup or medical wording, or mention a removed exercise (whole-word, case-insensitive). Problems are generic strings so the retry reminder never teaches the model the forbidden name.
  4. *Degrade, don't fail.* One retry, then a template written by code; a provider outage, a timeout or a missing key also lead to the template, and the UI says which one the user is reading.
- **The model writes, the code decides:** which exercises are in the plan was settled by the rules engine before the model is called. That is how you answer "how do you handle hallucinations": grounding in data you control, structured limits, validation, and a deterministic fallback.
- **Purpose limitation:** `ai_consent` is separate from `health_consent`; a test proves consent for documents does not unlock AI. The consent screen states exactly what is sent and is the user's only chance to see it, so it must stay in step with `ExplanationInput`.
- **Secrets:** the key comes only from the environment (`GEMINI_API_KEY`), is sent in a header (never in the URL, which ends up in logs), is masked in `toString`, and error messages never include the response body or the exception text. The Maven build blanks the variable for tests so a developer's real key can never be used (and billed) by `mvn test`.
- **Where secrets live:** a git-ignored local file (`backend/config/secrets.yml`) imported by Spring Boot with `spring.config.import: optional:file:...`, with a committed `secrets.example.yml` template and empty defaults. `optional:` means the app starts without it. Precedence: imported file over `application.yml`; environment variables are the alternative (12-factor style). A shared secrets manager (Vault, a cloud secret store) is the production answer; a local file is the developer-friendly one.
- **Keeping tests away from real secrets (a lesson from getting it wrong first):** overriding `spring.config.import` with a system property does NOT disable the import, because every config document's own import is still processed. What works is making the import conditional on a profile (`spring.config.activate.on-profile: "!test"`) and running tests under the `test` profile. A guard test (`SecretsFileGuardTest`) asserts no key is ever configured in a test run; it caught the first, broken attempt.
- **Cost and abuse control:** a per-user sliding-window limit (5 per hour, 429) that counts only calls that really reach the provider. Honest limit: it is in memory, so it resets on restart and is not shared across instances; a real deployment would use Redis or a gateway.
- **Not holding a connection while waiting:** the service is not `@Transactional`; the database is read in a short transaction, then the slow HTTP call happens without one. Connect and read timeouts are set so a slow provider cannot hold a request thread forever.
- **Gemini detail worth knowing, and it really happened:** `finishReason` other than `STOP` (SAFETY, MAX_TOKENS...) means the text is missing or cut mid-sentence, so it is treated as a failure, not shown. Newer models spend part of `maxOutputTokens` on hidden "thinking" before writing, so a 1024 limit that looked generous cut a 150-word answer off. The limit is now configurable (default 4096) with an opt-in `thinking-budget`; that one is opt-in because a setting the model does not know is rejected with a 400. Lesson: make provider limits configuration, not constants, and make the error message say which setting to change.
- **Why POST:** generating an explanation can trigger a paid external call, so it is neither safe to repeat nor cacheable; it is not a GET.
- **Flaws:** never tried against the real API in this repo (only a protocol-level fake), so the exact model name and response quirks are unverified; the template is plain; a validator cannot prove an answer is *true* (it could misdescribe a meal), only that it breaks no rule; the limiter and the duplicated consent code are weak spots; free-tier providers may use submitted content, which the consent text can only point to, not control.

## Coming next
1. Try it with a real `GEMINI_API_KEY` and check the model name and answer quality
2. Admin screen to tag exercises with body areas (so new exercises are not "unchecked")
3. Rules for conditions and allergies; suggest alternatives from exercises that are safe for the user
4. A second extractor behind `FactExtractor` that uses the LLM (the confirmation step stays)
5. RAG over guideline documents with pgvector (chunking, embeddings, retrieval), tested on a real Postgres
6. Frontend tests (Vitest + Testing Library), optimistic locking for admin editors, refresh tokens, login rate limiting

## RAG over nutrition guidelines (`guideline/`, `embedding/`, `explain/GuidanceFinder`)

| Question | Answer from this code |
|---|---|
| What is RAG here? | Find the guideline chunks closest to the plan and give them to the model as reference text. |
| Why are health facts not retrieved by similarity? | Safety facts must all be read; a ranking can miss one. They are read in full from the database. |
| Rules or similarity? | Diet and embedding model are SQL filters (rules). Similarity only orders what is allowed. |
| Why top-k and a threshold? | Top-k always returns something; the threshold rejects unrelated text. |
| Why cosine distance and HNSW? | Angle ignores vector length; HNSW is fast but approximate and filters after searching (`hnsw.iterative_scan`). |
| Why store the model name per vector? | Vectors of different models cannot be compared; changing model means re-embedding. |
| Why no transaction around ingestion? | No database connection is held during the HTTP call; one short transaction stores everything. |
| Prompt injection? | Guidance stays in the user prompt, delimited, with markers stripped, and the output is validated. Reduced, not solved. |
| Testing? | Fake model and stub server for logic; Testcontainers for real pgvector. Skipped silently without Docker. |

**Open flaws:** threshold based on 10 queries over 3 chunks, no recall evaluation, faithfulness unchecked, naive chunking, synchronous ingestion, no retry on HTTP 429, whole-word exercise filter, AI consent not versioned.
