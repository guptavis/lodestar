# Lodestar

Lodestar turns RSS subscriptions into a ranked, AI-curated reading stream. It embeds every new
article locally with Ollama, retrieves candidates with pgvector, and asks DeepSeek to score,
explain, and summarize only the best candidates.

## Stack

- Spring Boot 3.5 / Java 21 / Maven, Spring JDBC, Flyway, Spring Security
- Postgres 16 + pgvector
- Ollama `nomic-embed-text-v1.5` (768 dimensions)
- DeepSeek `deepseek-flash`
- Next.js App Router, TypeScript, Tailwind

## Local development

Start Postgres and pull the embedding model:

```bash
docker compose up -d postgres
ollama pull nomic-embed-text-v1.5
```

Run the API with the dev profile. This uses a fixed local user and deterministic fake AI clients,
so no Google, DeepSeek, or Ollama keys are needed:

```bash
cd backend
mvn spring-boot:run -Dspring-boot.run.profiles=dev
```

Run the web app:

```bash
cd web
npm install
npm run dev
```

Open `http://localhost:3000`. The dev user is created automatically. For real Google login and
real AI calls, set the environment variables from `.env.example` and run the API without `dev`.

## Google OAuth

1. Create an OAuth 2.0 Web Application in Google Cloud Console.
2. Authorized JavaScript origin: `http://localhost:3000` (or your public URL).
3. Authorized redirect URI: `http://localhost:3000/login/oauth2/code/google`.
4. Set `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET`, and `APP_BASE_URL`.

## Full stack with Docker Compose

```bash
cp .env.example .env
# edit .env with OAuth and DeepSeek credentials
docker compose up --build
```

On macOS run Ollama natively; the API reaches it through `host.docker.internal`. On Linux you can
use the optional container instead:

```bash
OLLAMA_BASE_URL=http://ollama:11434 docker compose --profile ollama up --build
docker compose exec ollama ollama pull nomic-embed-text-v1.5
```

To run the whole stack with the fixed dev login instead:

```bash
SPRING_PROFILES_ACTIVE=dev docker compose up --build
```

## Tests

```bash
cd backend
mvn verify

cd ../web
npm ci
npm run lint
npm run typecheck
npm run build
npx playwright install chromium
npm run test:e2e
```

## Backup and restore

Backup:

```bash
docker compose exec -T postgres pg_dump -U lodestar lodestar > lodestar-backup.sql
```

Restore into a fresh database:

```bash
cat lodestar-backup.sql | docker compose exec -T postgres psql -U lodestar -d lodestar
```

Run backups nightly and store them outside the host. Articles older than `RETENTION_DAYS`
(default 90) are deleted automatically; completed jobs older than seven days are removed too.

## Configuration

All settings are environment variables; see `.env.example`. The main ones are:

- `DATABASE_URL`, `DATABASE_USER`, `DATABASE_PASSWORD`
- `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET`, `APP_BASE_URL`
- `DEEPSEEK_API_KEY`, `DEEPSEEK_BASE_URL`, `DEEPSEEK_MODEL`
- `OLLAMA_BASE_URL`, `EMBEDDING_MODEL`
- `ALLOW_PRIVATE_ADDRESSES` (development only)
- `SCORE_THRESHOLD`, `CANDIDATE_LIMIT`, `CANDIDATE_WINDOW_DAYS`
- `HOURLY_SCORE_LIMIT`, `DAILY_SCORE_LIMIT`, `RETENTION_DAYS`
- `SESSION_COOKIE_SECURE` (set `true` behind HTTPS)

Never enable the `dev` profile in production.
