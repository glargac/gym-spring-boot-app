# Wellness App

A wellness app built with **Spring Boot 4**, **Java 25** and **React**. It creates a weekly workout and a daily meal plan from your profile and goals, takes your confirmed injuries into account, and can explain the plan with AI, grounded in nutrition guidelines (RAG).

> **A learning project.** It was built to refresh Java (from 8 to 25) and to practice Senior Java topics: SOLID, code smells, refactoring, design patterns, JPA and security. It is **not medical advice**. Use only invented health data with it.

## Features
- **Health metrics:** BMI, basal metabolic rate (Mifflin-St Jeor) and daily energy needs
- **Personalized plan:** workout chosen by goal, location and days; meals chosen by goal and diet, scaled to your calorie target
- **Health documents:** upload a PDF or text check-up (with consent), review the facts found in it, and confirm or reject them
- **Safety rules:** confirmed injuries and restrictions remove unsafe exercises, and the app says why
- **AI explanation (optional):** a short summary of your plan, validated before it is shown, with a code-written fallback
- **RAG (optional):** admins add nutrition guidelines; relevant passages are retrieved with pgvector and listed as sources
- **Admin screens:** catalogs, workout templates, meal plans and guidelines
- **Security:** JWT authentication, `USER` and `ADMIN` roles; health data is readable by its owner only

## Tech stack
| Area | Technology |
|------|------------|
| Language | Java 25 (LTS) |
| Backend | Spring Boot 4.1, Spring Data JPA, Bean Validation |
| Security | Spring Security, JWT, BCrypt |
| Database | PostgreSQL 17 + pgvector; H2 (in memory) by default |
| Migrations | Flyway |
| AI | Google Gemini (chat and embeddings) behind `LlmClient` and `EmbeddingClient` interfaces |
| Documents | Apache PDFBox |
| Frontend | React 19, TypeScript, Vite |
| Testing | JUnit 5, Spring Boot Test, Testcontainers |

## Design highlights
- **Rules decide, AI explains.** Calories, plan selection and exercise removal are plain code. The model only writes text, and its answer is checked.
- **Not everything goes through RAG.** Confirmed health facts are read in full from the database. Only general guidance is retrieved by similarity.
- **Data minimization.** The explanation prompt leaves out name, email, documents, measurements and fact wording, and needs its own consent.
- **Patterns in use:** Strategy (workout matching, text extraction, safety rules), Template Method (admin services), Builder (`AppUser`), Ports and Adapters (AI providers).

## Getting started

### Requirements
- JDK 25
- Maven
- Node.js and npm
- Optional: Docker, for PostgreSQL and RAG
- Optional: a Google AI Studio API key, for the AI features

On macOS with Homebrew's JDK, set `JAVA_HOME=/opt/homebrew/opt/openjdk@25` before running Maven.

### 1. Backend (http://localhost:8080)
```bash
cd backend
mvn spring-boot:run
```
This uses an in-memory H2 database, so data is lost on restart. The password for `admin@wellness.local` is generated and printed in the startup log. To choose it yourself, set `WELLNESS_ADMIN_PASSWORD`.

### 2. Frontend (http://localhost:5173)
```bash
cd frontend
npm install
npm run dev
```

### Optional: PostgreSQL and RAG
From the project root:
```bash
docker-compose up -d
```
Then start the backend with the `postgres` profile:
```bash
cd backend
mvn spring-boot:run -Dspring-boot.run.profiles=postgres
```
The database credentials in `docker-compose.yml` are local development defaults. Guideline search (RAG) works only with this profile and an API key.

### Optional: AI features
```bash
cp backend/config/secrets.example.yml backend/config/secrets.yml
```
Add your key to `secrets.yml`. The file is git-ignored; never commit a real key. Without a key the app still works and shows a standard summary.

### Tests
```bash
cd backend
mvn test
```
Tests that need PostgreSQL are skipped when Docker is not available. Stop the running app before testing.

## Project structure
```
backend/    Spring Boot API, packages by domain
frontend/   React + TypeScript client
docs/       Roadmap, study notes, API reference and invented sample data
```

## Limitations
- Health facts are found with keyword rules, so they can miss things. That is why you confirm them.
- Scanned PDFs are not supported (no OCR).
- The RAG similarity threshold was tuned on a very small sample.
- No frontend tests, refresh tokens or login rate limiting yet.

## Documentation
- [Roadmap](docs/00-roadmap.md)
- [Java 8 to 27](docs/01-java-8-to-27.md)
- [SOLID and code smells](docs/02-solid-and-code-smells.md)
- [Database](docs/03-database.md)
- [Interview notes](docs/04-interview-notes.md)
- [Running the app and API reference](docs/05-api-and-running.md)
