# Running the app and API reference

## Run it
```bash
# Backend (Spring Boot 4.1, Java 25). `java` is not linked system-wide on this machine, so point JAVA_HOME at the Homebrew JDK:
cd backend
JAVA_HOME=/opt/homebrew/opt/openjdk@25 mvn spring-boot:run     # http://localhost:8080
JAVA_HOME=/opt/homebrew/opt/openjdk@25 mvn test                # 140 tests

# Frontend (Vite + React + TypeScript)
cd frontend
npm install
npm run dev                                                      # http://localhost:5173
npm run build && npm run lint                                    # type-check, bundle, lint
```
By default the database is **in-memory H2**: every backend restart wipes users and preferences, and Flyway rebuilds the schema and seed data. The tests always use H2.

## Run on PostgreSQL (persistent data, pgvector)
```bash
# One-time setup on this Mac (no Docker Desktop): Colima is a small VM that runs the Docker engine
brew install colima docker docker-compose
colima start --cpu 2 --memory 2 --disk 20        # later: colima stop / colima start

# Database: PostgreSQL 17 + pgvector, localhost:5433, data kept in a Docker volume
docker-compose up -d                              # from the project root
docker-compose down                               # stop, data kept
docker-compose down -v                            # stop AND delete all data

# Backend on Postgres (the "postgres" profile)
cd backend
JAVA_HOME=/opt/homebrew/opt/openjdk@25 mvn spring-boot:run -Dspring-boot.run.profiles=postgres
```
Use the standalone `docker-compose` command (the `docker compose` plugin form needs an edit to `~/.docker/config.json`).

Things that behave differently once the data persists:
- **Users survive restarts**, so registering the same email again returns 409 until you run `docker-compose down -v`.
- **The generated admin password is shown only once**, on the first start (the seeded hash is replaced then). Later restarts print nothing. To get a stable password set `WELLNESS_ADMIN_PASSWORD`; the app re-applies it at every start.
- **Migration numbers are shared**: `db/migration` runs on H2 and Postgres, `db/migration-postgres` only on Postgres (V4 creates the `vector` extension). Never reuse a version number across the two folders.
- Dev database credentials (`wellness` / `wellness_dev`) are local-only defaults; override with `WELLNESS_DB_USER` and `WELLNESS_DB_PASSWORD`.

### Tests that need a real PostgreSQL (Testcontainers)

H2 has no vector type, so the guideline tables are tested on a throwaway `pgvector/pgvector:pg17` container. Testcontainers does not find Colima by itself:

```bash
colima start
export DOCKER_HOST="unix://$HOME/.colima/default/docker.sock"
export TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE=/var/run/docker.sock   # the socket path inside the VM
cd backend && JAVA_HOME=/opt/homebrew/opt/openjdk@25 mvn test
```

Without Docker (or without these variables) the build still succeeds and those tests are **skipped**, so check the `Skipped:` count. The development database on port 5433 is never used by tests.


## Configuration (environment variables)
| Variable | Default | Purpose |
|----------|---------|---------|
| `WELLNESS_JWT_SECRET` | random key per start | HS256 signing key, at least 32 characters. With the default, tokens stop working when the app restarts. |
| `WELLNESS_ADMIN_PASSWORD` | random, logged once at startup | Password of the seeded `admin@wellness.local`. Setting it also resets the password on every start. |
| `WELLNESS_DB_USER`, `WELLNESS_DB_PASSWORD` | `wellness`, `wellness_dev` | Postgres login (profile `postgres` and `docker-compose.yml`). |
| `GEMINI_API_KEY` | not set | Alternative to the key in `backend/config/secrets.yml` (the file wins if both exist). Without any key the app works and falls back to a summary written by code. |
| `GEMINI_MODEL` | `gemini-2.5-flash` | Which Gemini model to call. Override it if the default is ever retired. |
| `WELLNESS_CORS_ORIGINS` | `http://localhost:5173` | Browser origins allowed to call the API. |
| `VITE_API_URL` (frontend) | `http://localhost:8080` | Where the frontend sends requests. |

The generated admin password appears in the startup log: `Generated admin password for admin@wellness.local ...`. Log in with that account in the frontend to see the **Admin** link.

> **Tip:** do not run `mvn test` while the app is running. Both use `backend/target/classes`, and the live JVM can end up with a mix of old and new classes (it caused a confusing CHECK-constraint error once). Stop the app first.

## Endpoints
| Method and path | Who | What |
|-----------------|-----|------|
| `POST /api/auth/login` | public | email + password, returns a 1-hour JWT (`sub` = user id, `role` claim) |
| `POST /api/users` | public | register a USER (a client can never choose its role) |
| `GET /api/goals`, `/api/diet-types`, `/api/training-locations` | public | catalogs, sorted by name |
| `POST /api/health/assessment` | public | BMI, BMR, TDEE and advice for the given body data |
| `GET` / `PUT /api/users/{userId}/preferences` | that user or ADMIN | read / replace (upsert) preferences |
| `GET`, `PUT`, `DELETE /api/users/{userId}/health-consent` | that user only | read / give / withdraw permission to process health documents |
| `POST`, `GET /api/users/{userId}/health-documents` | that user only | upload (multipart field `file`, returns 202 and starts background extraction) / list |
| `GET`, `DELETE /api/users/{userId}/health-documents/{id}` | that user only | read the extracted text and status / delete one. `DELETE` on the collection deletes all |
| `GET`, `POST /api/users/{userId}/health-facts` | that user only | list facts (proposed, confirmed, rejected) / add one by hand (starts confirmed, needs consent) |
| `PUT`, `DELETE /api/users/{userId}/health-facts/{id}` | that user only | correct / delete a fact. `DELETE` on the collection deletes all |
| `POST /api/users/{userId}/health-facts/{id}/confirm` and `/reject` | that user only | the user's decision on a proposed fact (can be changed later) |
| `POST /api/users/{userId}/health-facts/confirm-all?documentId=` | that user only | confirm every still-proposed fact of one document |
| `POST /api/users/{userId}/health-facts/refresh?documentId=` | that user only | find facts again in a stored document; decisions already made are kept |
| `GET`, `PUT`, `DELETE /api/users/{userId}/ai-consent` | that user only | read / give / withdraw the SEPARATE permission to send a minimal description of the plan to an AI provider |
| `POST /api/users/{userId}/recommendation/explanation` | that user only | a short written explanation of the plan: `source` is `AI` (checked) or `TEMPLATE` (written by code). Needs AI permission, max 5 per hour |
| `GET /api/users/{userId}/recommendation` | that user only | metrics, workout (with unsafe exercises removed, and why), meal plan scaled to the target kcal, notes. Owner-only because it now carries health-derived details |
| `PUT` / `DELETE /api/admin/{goals,diet-types,training-locations}/{code}` | ADMIN | create-or-update / delete a catalog item (409 if still referenced) |
| `GET`, `POST /api/admin/workout-templates`, `GET`, `PUT`, `DELETE .../{id}` | ADMIN | full workout templates with days and exercises |
| `GET`, `POST /api/admin/meal-plans`, `GET`, `PUT`, `DELETE .../{id}` | ADMIN | full meal plans with meals (kcal are base weights, scaled per user) |

Send the token as `Authorization: Bearer <token>`. Everything not listed as public is denied by default.

## Nutrition guidelines (RAG ingestion, `postgres` profile only)

| Method and path | Who | What |
|-----------------|-----|------|
| `POST /api/admin/guidelines?title=...&dietType=...` | ADMIN | multipart `file` (PDF with text or UTF-8 .txt); no `dietType` = every diet. 201, 409 duplicate text, 503 no key or embedding failure |
| `GET /api/admin/guidelines` | ADMIN | list with chunk counts |
| `DELETE /api/admin/guidelines/{id}` | ADMIN | delete a document and its chunks |
| `GET /api/admin/guidelines/search?q=...&dietType=...` | ADMIN | top-k chunks with similarity scores, **including** those under the threshold (the query is sent to Gemini) |

Retrieval settings are `app.rag.top-k` (4) and `app.rag.min-similarity` (0.60). On the samples, unrelated queries scored at most 0.54 and the best chunk of relevant ones at least 0.66. That is only 10 queries over 3 chunks: a first guess, not an evaluation.

In the UI: log in as admin → **Administration → Guidelines** (add, delete, test the search). The AI explanation card lists the guidelines given to the model.

Adding a guideline sends its text to Gemini (`gemini-embedding-2`), so never upload personal data here. Invented samples are in `docs/samples/guidelines/`:

```bash
TOKEN=$(curl -s localhost:8080/api/auth/login -H 'Content-Type: application/json' \
  -d '{"email":"admin@wellness.local","password":"YOUR_ADMIN_PASSWORD"}' | sed 's/.*"accessToken":"\([^"]*\)".*/\1/')
curl -s "localhost:8080/api/admin/guidelines?title=General%20eating" -H "Authorization: Bearer $TOKEN" -F file=@docs/samples/guidelines/general-eating.txt
curl -s "localhost:8080/api/admin/guidelines?title=Vegan%20protein&dietType=VEGAN" -H "Authorization: Bearer $TOKEN" -F file=@docs/samples/guidelines/vegan-protein.txt
```

With the `postgres` profile, `POST /api/users/{userId}/recommendation/explanation` also searches the guidelines (query: goal, diet and meal descriptions only), adds the matches to the prompt and returns their titles in `sources`. "Sources" means *given to the model*, not proven to be used.

## Error format
Every error is `application/problem+json` (RFC 9457): `status`, `title`, `detail`, `instance`, plus `errors: {field: message}` for validation problems (nested fields appear as `days[0].exercises[0].name`).

| Status | Meaning |
|--------|---------|
| 400 | validation failed, unknown catalog code, malformed body |
| 401 | missing, invalid or expired token; wrong email or password (same message for both) |
| 403 | valid token, not allowed (someone else's data, or admin area) |
| 404 | user, template, plan or preferences not found |
| 409 | email already registered; catalog item still in use; health or AI consent missing; document limit reached; no plan to explain |
| 429 | more than 5 AI explanations in an hour |
| 413 | uploaded file larger than 5 MB |

Validation messages follow the server's locale (Spanish on this machine).

## Turning on the AI explanation (optional)
The key and the model live in a **local file that git never sees**, not on the command line:
```bash
cd backend
cp config/secrets.example.yml config/secrets.yml     # secrets.yml is git-ignored
chmod 600 config/secrets.yml                         # only you can read it
code config/secrets.yml                              # or any editor: paste the key between the quotes of api-key
```
```yaml
app:
  llm:
    gemini:
      api-key: "<your key>"
      model: gemini-3.8-flash       # check the exact id, see below
```
Then start the backend as usual (no key on the command line) and look for the startup line:
```
AI explanations: enabled (model gemini-3.8-flash)       # or: disabled (no API key configured)
```
In the app open **My plan**, press **I agree, allow AI explanations**, then **Explain my plan**. The page says whether the text was **written by AI** or is a **standard summary**.

**Which model ids can my key use?** Run this from the project root (it reads the key from the file, so you never paste it):
```bash
KEY=$(sed -n 's/^ *api-key: *"\(.*\)".*/\1/p' backend/config/secrets.yml)
curl -s -H "x-goog-api-key: $KEY" https://generativelanguage.googleapis.com/v1beta/models | grep '"name"'
```
Use the part after `models/` as `model:`. If the model name is wrong the explanation card shows the standard summary and the backend log says `HTTP status 404`.

How the settings are found, from strongest to weakest: `backend/config/secrets.yml`, then the `GEMINI_API_KEY` / `GEMINI_MODEL` environment variables, then the defaults in `application.yml` (no key, `gemini-2.5-flash`). The same file can also hold `app.admin.initial-password` and `app.jwt.secret` (see the template). Without the file the app starts normally and AI is off.

**If the card shows "Standard summary", read the backend log line `AI explanation failed: ...`** (it never contains the key or any plan text):

| Log line says | Meaning | What to do |
|---|---|---|
| `did not finish the answer (MAX_TOKENS)` | the answer hit the length limit; hidden thinking counts against it | raise `max-output-tokens` (default 4096) in `secrets.yml`, or set `thinking-budget: 0` if your model accepts it |
| `HTTP status 404` | no such model for your key | fix `model:` using the ListModels command above |
| `HTTP status 400`, `401` or `403` | key rejected, or a setting your model does not accept (for example `thinking-budget`) | create a new key; remove the optional settings |
| `HTTP status 429` | quota or rate limit at the provider | wait or check your plan |
| `could not be reached or took too long` | network problem or a slow model | raise `timeout` (default 20s) |
| `did not finish the answer (SAFETY)` | the provider's own safety filter blocked it | try again; the standard summary is the fallback |
| `The AI answer did not pass our safety checks` (card note) | the model broke a rule (named a removed exercise, added a link...) | nothing to fix; the standard summary is shown on purpose |

**Safety of the file:** it is in `.gitignore` (check with `git check-ignore -v backend/config/secrets.yml`), the key is never printed in logs, and `mvn test` never reads it (tests run under the `test` profile, and `SecretsFileGuardTest` fails if that ever changes). Never paste a real key in a chat or a commit; if one is exposed, delete it in Google AI Studio and create a new one.

What is sent to the provider: the plan's names, its kept exercises and meals, the calorie target, and the names of the body areas where exercises were adjusted. Never sent: name, email, id, documents, measurements, fact wording, removed exercise names.

## Trying the health documents feature
Use the **invented** sample `docs/samples/invented-checkup.txt` (never a real report). In the frontend open **Health data**, give permission, upload it and watch the status change from *Processing* to *Ready*. Only the owner can read it: an admin token gets 403. When the text is ready the server also proposes **facts** (injuries, measurements, restrictions...). Open **Facts to review**, confirm, correct or reject them; only confirmed facts will ever count. For a document uploaded earlier press **Find facts**. PDFs work if they have selectable text; scanned PDFs fail with a clear reason because there is no OCR.

## Code map
```
backend/src/main/java/com/wellness/
  health/    BMI/BMR/TDEE calculation + /api/health/assessment
  catalog/   Goal, DietType, TrainingLocation entities, repositories, public GET endpoints
  user/      AppUser, UserPreference, registration, preferences, @OwnerOrAdmin usage
  workout/   WorkoutTemplate -> WorkoutDay -> WorkoutExercise (aggregate)
  meal/      MealPlan -> Meal (aggregate)
  plan/      recommendation engine: Strategy interface + implementations, service, response views
  admin/     admin CRUD: AdminPlanService (Template Method) + workout/meal subclasses, controllers, request records
  healthdoc/ consent, health documents, async text extraction (Strategy: PdfTextExtractor, PlainTextExtractor)
  llm/       LlmClient interface (port), GeminiClient (adapter), UnavailableLlmClient, LlmProperties
  explain/   AI explanation: separate consent, minimal prompt, output validator, template fallback, rate limiter
  safety/    rules engine: ExerciseProfile (what each exercise loads), SafetyRule Strategy (InjuryRule, RestrictionRule), SafetyEngine
  healthfact/ facts proposed from document text (Strategy: KeywordFactExtractor), the confirm/reject/edit flow, BodyArea
  security/  SecurityConfig, JWT encode/decode, login, AdminBootstrap, 401/403 JSON handlers
  web/       ApiExceptionHandler + shared exceptions
frontend/src/
  api/       typed fetch client + DTO types
  auth/      AuthProvider, JWT decoding (UI only), useAuth
  pages/     Home, Login, Register, Preferences, Recommendation, HealthDocuments, HealthFacts
  pages/admin/ AdminLayout (role gate + tabs), catalogs, workout templates, meal plans (lists + editors)
  components/ Layout, ProtectedRoute, Field, ConfirmDelete, ErrorSummary
```
