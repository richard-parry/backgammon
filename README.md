# Backgammon

Simple Backgammon web application with a Spring Boot backend service, an authentication microservice, a CLI match importer, and **three interchangeable frontends** (React, Angular, and JSF / Spring Boot).

## Project Structure & Developer Guides

Every module includes a beginner-friendly `DEV_GUIDE.md` explaining the module's architecture, software stack, file layout, key flows, and common tasks:

| Module | Stack | Default Port | Purpose | Dev Guide |
|---|---|---:|---|---|
| `auth-service/` | Spring Boot 3, Java 21, Security, JPA, H2 | `8081` | User accounts, login/registration, HMAC-SHA256 JWT issuance | [auth-service/DEV_GUIDE.md](auth-service/DEV_GUIDE.md) |
| `backend/` | Spring Boot 3, Java 21, GNUbg NN, Gemini API, H2 | `8080` | Game rules engine, CPU AI, coaching, full-match analysis, study reports | [backend/DEV_GUIDE.md](backend/DEV_GUIDE.md) |
| `mat-importer/` | Java 21 CLI, Jackson, HttpClient | *(CLI)* | Imports Jellyfish `.mat` files via REST APIs under `ROLE_SYSTEM` | [mat-importer/DEV_GUIDE.md](mat-importer/DEV_GUIDE.md) |
| `frontend-react/` | React 18, TypeScript, Vite | `5173` | Original SPA web UI (default) | [frontend-react/DEV_GUIDE.md](frontend-react/DEV_GUIDE.md) |
| `frontend-angular/` | Angular 22 (standalone + Signals), TypeScript | `4200` | Angular SPA web UI with full feature parity | [frontend-angular/DEV_GUIDE.md](frontend-angular/DEV_GUIDE.md) |
| `frontend-jsf/` | Spring Boot 3.4.3, JoinFaces 5.4.5 (Jakarta Faces 4.0) | `8082` | Server-rendered JSF + AJAX web UI (no Node.js required) | [frontend-jsf/DEV_GUIDE.md](frontend-jsf/DEV_GUIDE.md) |

Root helper scripts:
- `start.ps1` / `start.sh` — Start `auth-service`, `backend`, and your chosen frontend (`react`, `angular`, or `jsf`) together
- `import-mat.ps1` / `import-mat.sh` — Convenience wrappers to run the `mat-importer` CLI

## Quick Start (All Services)

PowerShell (Windows):

```powershell
# Default (React frontend on http://localhost:5173)
.\start.ps1

# Choose a specific frontend: react | angular | jsf
.\start.ps1 -Frontend angular
.\start.ps1 -Frontend jsf

# Interactive selection menu
.\start.ps1 -Select

# Optional: specify a Spring profile for Java services (defaults to "local")
.\start.ps1 -Frontend angular -Profile prod
```

Bash (Git Bash / macOS / Linux):

```bash
# Default (React frontend on http://localhost:5173)
./start.sh

# Choose a specific frontend: react | angular | jsf
./start.sh --frontend angular
./start.sh --frontend jsf

# Interactive selection menu
./start.sh --select

# Optional: specify a Spring profile for Java services (defaults to "local")
./start.sh --frontend jsf --profile prod
```

The script checks for `mvn` (and `npm` only when starting `react` or `angular`), installs `node_modules` if missing, starts `auth-service`, `backend`, and the selected frontend, and stops all three cleanly on `Ctrl+C`.

## Running the Auth Service

Requirements: Java 21, Maven 3.9+

```bash
cd auth-service
mvn spring-boot:run
```

The auth API runs on `http://localhost:8081` and stores user accounts in an on-disk H2 database under `data/authdb.mv.db` in the project root (gitignored):

- `POST /api/auth/register` — Create a new user account (`{ "username": "alice", "password": "secret" }`) and return a Bearer JWT
- `POST /api/auth/login` — Authenticate an existing user and return a Bearer JWT
- `GET /api/auth/me` — Return the authenticated user's profile (`Authorization: Bearer <token>`)
- `GET /api/auth/validate` — Validate a Bearer JWT (`200` with `{ "valid": true, "user": ... }` or `401`)
- `POST /api/auth/logout` — Stateless logout acknowledgment (`204 No Content`)

Set `AUTH_JWT_SECRET` (at least 32 bytes) in the environment for **both** `auth-service` and `backend` in production. A local development default is configured automatically when unset.

## Running the Backend

Requirements: Java 21, Maven 3.9+

```bash
cd backend
mvn spring-boot:run
```

The API runs on `http://localhost:8080`. All endpoints require an `Authorization: Bearer <token>` header issued by `auth-service` (CORS preflight `OPTIONS` requests are permitted):

- `POST /api/games` — Create a new game (optional body: `{ "gameMode": "ONE_PLAYER" | "TWO_PLAYER", "cpuLevel": "BEGINNER" | "INTERMEDIATE" | "ADVANCED" | "EXPERT", "matchLength": 1 | 3 | 5 | 7 }`)
- `GET /api/games/{id}` — Fetch current game state
- `PUT /api/games/{id}/settings` — Update `gameMode`, `cpuLevel`, and/or `matchLength`
- `POST /api/games/{id}/roll` — Roll dice for the active player (human turn only in 1-player mode)
- `POST /api/games/{id}/move` — Make a move (`{ "fromPoint": 23, "toPoint": 20 }`, bar = `-1`, bear off = `24`)
- `POST /api/games/{id}/move-batch` — Make multiple moves atomically (2-checker point-make & combined dice moves)
- `POST /api/games/{id}/undo` / `confirm` / `redo-turn` — Turn lifecycle controls
- `POST /api/games/{id}/double` — Offer a double (multi-point matches when allowed)
- `POST /api/games/{id}/double/respond` — Accept or decline a pending double (`{ "accept": true | false }`)
- `POST /api/games/{id}/next-game` — Start the next game in a multi-point match after `GAME_OVER`
- `POST /api/games/{id}/cpu-step` / `cpu-turn` — Execute CPU turn step or full turn in 1-player mode
- `POST /api/games/{id}/reset` / `resign` — Reset match or resign current game
- `GET /api/games/{id}/export/mat` — Export current match in Jellyfish `.mat` format
- `POST /api/games/{id}/analyze` / `explain` / `suggest` / `suggest-double` — Live GNU Backgammon coaching
- `GET /api/games/gemini/status` — Check whether the Gemini API key is configured and list available models
- `POST /api/games/{id}/study-report` — Generate a Post-Match Study Report grounded on GNU Backgammon evaluations and the Jellyfish `.mat` transcript (uses Gemini 4 via the Interactions API when `GOOGLE_API_KEY` is set, with automatic local GNUbg fallback)
- `POST /api/games/{id}/study-report/ask` — Ask stateful follow-up coaching questions about the generated study report (`previousInteractionId`)
- `GET /api/matches` / `GET /api/matches/page` — List/paginate the logged-in user's saved matches
- `GET /api/matches/{matchId}` / `games` / `export/mat` / `analysis` / `analysis/turn` — Match detail & full GNUbg analysis
- `PATCH /api/matches/{matchId}/star` — Toggle starred status on a saved match
- `GET /api/results` — Fetch the logged-in user's overall results and breakdown by match length (`user_match_results`)
- `GET /api/imports/mat/exists` — Check whether a `.mat` file has already been imported (**requires `ROLE_SYSTEM`**)
- `POST /api/imports/mat` — Parse and import a Jellyfish `.mat` match (**requires `ROLE_SYSTEM`**; returns `409 Conflict` for duplicates)

## Running the Frontends Individually

Make sure `auth-service` (`:8081`) and `backend` (`:8080`) are running first.

### React Frontend (`frontend-react/`)

Requirements: Node.js 18+ and npm

```bash
cd frontend-react
npm install
npm run dev
```

Open `http://localhost:5173`. Vite proxies `/api/auth/*` to `http://localhost:8081` and `/api/*` to `http://localhost:8080`.

### Angular Frontend (`frontend-angular/`)

Requirements: Node.js 22.22+ / 24.15+ / 26+ and npm

```bash
cd frontend-angular
npm install
npm start
```

Open `http://localhost:4200`. Angular's `proxy.conf.json` proxies `/api/auth/*` to `http://localhost:8081` and `/api/*` to `http://localhost:8080`.

### JSF Frontend (`frontend-jsf/`)

Requirements: Java 21, Maven 3.9+ *(no Node.js required)*

```bash
cd frontend-jsf
mvn spring-boot:run -Dspring-boot.run.profiles=local
```

Open `http://localhost:8082`. Server-side Spring `RestClient` calls `auth-service` (`BACKGAMMON_AUTH_URL`, default `http://127.0.0.1:8081`) and `backend` (`BACKGAMMON_BACKEND_URL`, default `http://127.0.0.1:8080`).

## Importing Jellyfish `.mat` Files

The `mat-importer` CLI module imports external or exported Jellyfish `.mat` files through the backend REST API (rather than writing directly to H2), authenticating with `auth-service` as a dedicated system account (`system-importer`, role `SYSTEM`).

1. Start `auth-service` and `backend` (for example with `.\start.ps1`).
2. Import a single file or an entire directory from the command line:

```powershell
# Single file
.\import-mat.ps1 external-games\daison_gior60_22122026_54076825.mat

# Directory (all .mat files, non-recursive; add -r for recursive)
.\import-mat.ps1 external-games

# Optional: assign imported matches to an existing user and set perspective player
.\import-mat.ps1 --target-user alice --player daison external-games

# Dry run (checks for duplicates without importing)
.\import-mat.ps1 --dry-run external-games
```

On Bash / macOS / Linux use `./import-mat.sh` with the same options, or run the packaged JAR directly:

```bash
java -jar mat-importer/target/backgammon-mat-importer-0.1.0-SNAPSHOT.jar external-games
```

## Inspecting the H2 Databases While Running

Both `backend` and `auth-service` open their on-disk H2 databases with `;AUTO_SERVER=TRUE`. Under the `local` Spring profile, both also expose the H2 web console (user `sa`, blank password):

- **Backend DB**: `http://localhost:8080/h2-console` — JDBC URL `jdbc:h2:file:<repo-root>/data/backgammondb;AUTO_SERVER=TRUE`
- **Auth Service DB**: `http://localhost:8081/h2-console` — JDBC URL `jdbc:h2:file:<repo-root>/data/authdb;AUTO_SERVER=TRUE`

## Post-Match Study Report (Gemini API)

Click **Study Report** in the controls bar, analysis panel, or **Options** menu to generate a full-match review powered by GNU Backgammon neural network evaluations and the **Gemini Interactions API** (`com.google.genai:google-genai:2.6.0`).

```powershell
$env:GOOGLE_API_KEY = "your-api-key"
.\start.ps1
```

If no API key is configured (or the Gemini API call fails), the backend automatically falls back to a deterministic GNU Backgammon local study report.

## Game Modes, Match Length & Doubling

- **2 Players** — Local pass-and-play (default).
- **1 Player** — Human plays **WHITE**; CPU plays **BLACK** automatically using the embedded **GNU Backgammon neural network engine** (`gnubg.wd`).
- **Game Length**: **1**, **3**, **5**, or **7** points to win the match. Multi-point matches enable the **doubling cube** (with single/gammon/backgammon scoring and the **Crawford rule**).
- **CPU Levels**: **Beginner**, **Intermediate**, **Advanced** (0-ply GNUbg), and **Expert** (1-ply GNUbg lookahead).
- **Match Logs**: One log file per match is written to `games/` in the project root (gitignored).

## Running Tests

Run tests for all Java modules (`auth-service`, `backend`, `mat-importer`, and `frontend-jsf`) from the project root:

```bash
mvn test
```

Build the frontends:

```bash
cd frontend-react && npm run build
cd frontend-angular && npm run build
```
