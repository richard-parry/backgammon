# Backgammon

Simple Backgammon web application with a Spring Boot backend service and a React frontend.

## Project Structure

- `auth-service/` — Spring Boot 3 (Java 21, Maven) user authentication API backed by an on-disk H2 database in `data/` (gitignored)
- `backend/` — Spring Boot 3 (Java 21, Maven) REST API and Backgammon rules engine backed by an on-disk H2 database in `data/backgammondb.mv.db` (requires a valid Bearer JWT from `auth-service` on all calls)
- `mat-importer/` — Standalone CLI Maven module that imports Jellyfish `.mat` match files into `backend` via REST APIs under a dedicated `SYSTEM` user
- `frontend/` — React + TypeScript + Vite web UI with sign-in and account creation flow
- `start.ps1` / `start.sh` — Start auth service, backend, and frontend services together
- `import-mat.ps1` / `import-mat.sh` — Convenience wrappers to run the `mat-importer` CLI

## Quick Start (Both Services)

PowerShell (Windows):

```powershell
.\start.ps1
# Optional: specify a Spring profile for the backend (defaults to "local")
.\start.ps1 -Profile prod
```

Bash (Git Bash / macOS / Linux):

```bash
./start.sh
# Optional: specify a Spring profile for the backend (defaults to "local")
./start.sh --profile prod
```

The script checks for `mvn` and `npm`, runs `npm install` in `frontend/` if needed, starts all three services (with `auth-service` and `backend` running under the `local` Spring profile by default), and stops all of them on `Ctrl+C`.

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
- `POST /api/games/{id}/double` — Offer a double (multi-point matches when allowed)
- `POST /api/games/{id}/double/respond` — Accept or decline a pending double (`{ "accept": true | false }`)
- `POST /api/games/{id}/next-game` — Start the next game in a multi-point match after `GAME_OVER`
- `POST /api/games/{id}/cpu-step` — Execute one step (double decision, roll, or single move) of the CPU turn in 1-player mode
- `POST /api/games/{id}/cpu-turn` — Execute the entire CPU turn in 1-player mode
- `POST /api/games/{id}/reset` — Reset the match/game to the starting position
- `GET /api/games/gemini/status` — Check whether the Gemini API key is configured and list available models
- `POST /api/games/{id}/study-report` — Generate a Post-Match Study Report grounded on GNU Backgammon evaluations and the Jellyfish `.mat` transcript (uses Gemini 4 via the Interactions API when `GOOGLE_API_KEY` is set, with automatic local GNUbg fallback)
- `POST /api/games/{id}/study-report/ask` — Ask stateful follow-up coaching questions about the generated study report (`previousInteractionId`)
- `GET /api/matches` — List the logged-in user's saved matches (optional filters: `matchLength`, `status`)
- `GET /api/matches/{matchId}` — Fetch a saved match detail including `.mat` transcript and games
- `GET /api/matches/{matchId}/games` — List saved games within a match owned by the logged-in user
- `GET /api/results` — Fetch the logged-in user's overall results and breakdown by match length (`user_match_results`)
- `GET /api/imports/mat/exists` — Check whether a `.mat` file has already been imported by `contentHash`, `sourceSite`, and/or `externalMatchId` (**requires `ROLE_SYSTEM`**)
- `POST /api/imports/mat` — Parse and import a Jellyfish `.mat` match into `matches`, `games`, and `user_match_results` (**requires `ROLE_SYSTEM`**; returns `409 Conflict` for duplicates)

## Importing Jellyfish `.mat` Files

The `mat-importer` CLI module imports external or exported Jellyfish `.mat` files through the backend REST API (rather than writing directly to H2), authenticating with `auth-service` as a dedicated system account (`system-importer`, role `SYSTEM`).

1. Start `auth-service` and `backend` (for example with `.\start.ps1`). On startup, `auth-service` initializes the system account configured by:
   - `AUTH_SYSTEM_USER_ENABLED` (default: `true`)
   - `AUTH_SYSTEM_USER_USERNAME` (default: `system-importer`)
   - `AUTH_SYSTEM_USER_PASSWORD` (default: local development password — override in production)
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

Duplicate detection checks both the normalized SHA-256 content hash (`import_content_hash`) and `(source_site, external_match_id)` / existing `matches.id`, so re-running an import safely skips previously imported matches without changing `user_match_results`.

## Inspecting the H2 Databases While Running

Both services open their on-disk H2 databases with `;AUTO_SERVER=TRUE`, so external SQL clients (IntelliJ Database tool, DBeaver, H2 Shell) can connect while the services are running. Under the `local` Spring profile (used by `start.ps1` / `start.sh`), both services also expose the H2 web console (user `sa`, blank password):

- **Backend DB**: `http://localhost:8080/h2-console` — JDBC URL `jdbc:h2:file:<repo-root>/data/backgammondb;AUTO_SERVER=TRUE`
- **Auth Service DB**: `http://localhost:8081/h2-console` — JDBC URL `jdbc:h2:file:<repo-root>/data/authdb;AUTO_SERVER=TRUE`

## Post-Match Study Report (Gemini API)

Click **Study Report** in the controls bar, analysis panel, or **Options** menu to generate a full-match review powered by GNU Backgammon neural network evaluations and the **Gemini Interactions API** (`com.google.genai:google-genai:2.6.0`).

- **Models**: Choose between **Fast · Hydrogen** (`gemini-4-hydrogen`, default) and **Deep · Neon** (`gemini-4-neon`).
- **Match Ranges & Trends**: Analyze **Last Match**, **Previous 10 / 50 / 100 Matches**, or date ranges (**Last Day**, **Last Week**, **Fortnight**, **Last Month**, **Year to Date**, **Last Year**, or **From Selected Date**). Multi-match reports replay saved Jellyfish `.mat` history from `games/` (cached under `games/.study-cache`), plot PR over time, and compare earlier vs. recent halves to highlight areas **getting better** and **getting worse**.
- **Features**: Estimated PR & skill tier, win/loss record, position-type equity loss & trend breakdown, recurring leaks, interactive key moments (**Before / Played / Best** board preview), personalized study drills, Markdown export (`.md`), and stateful **Ask Coach** follow-up Q&A.
- **Configuration**: Set `GOOGLE_API_KEY` (or `GEMINI_API_KEY`) in your environment before starting the backend:

```powershell
$env:GOOGLE_API_KEY = "your-api-key"
.\start.ps1
```

If no API key is configured (or the Gemini API call fails), the backend automatically falls back to a deterministic GNU Backgammon local study report.

## Game Modes, Match Length & Doubling

- **2 Players** — Local pass-and-play (default).
- **1 Player** — Human plays **WHITE**; CPU plays **BLACK** automatically using the embedded **GNU Backgammon neural network engine** (`gnubg.wd`).
- **Game Length** (configurable in the **Options** menu): **1**, **3**, **5**, or **7** points to win the match. Multi-point matches enable the **doubling cube** (with single/gammon/backgammon scoring and the **Crawford rule**).
- **Board Controls**: The **`roll`** button appears on the right half of the board and the **`Double`** button (plus **Take / Drop**) appears on the left half of the board directly over the felt. Graphical animated dice appear on the active player's half. The **doubling cube** sits on the **center bar** (top for Black, bottom for White, center when unowned).
- **Match Logs**: One log file per match is written to `games/` in the project root (gitignored), recording all rolls, movements, doubles, game/match results, and any exceptions with stack traces.
- **CPU Levels** (configurable in the **Options** menu):
  - **Beginner** — GNU Backgammon neural net with heavy noise for relaxed beginner-friendly play.
  - **Intermediate** — GNU Backgammon neural net with moderate inaccuracies.
  - **Advanced** — Pure 0-ply GNU Backgammon neural net and cube decisions.
  - **Expert** — 1-ply GNU Backgammon neural net lookahead and cube decisions.

Run tests for all Java modules (`auth-service` and `backend`) from the project root:

```bash
mvn test
```

Or run backend tests only:

```bash
cd backend
mvn test
```

## Running the Frontend

Requirements: Node.js 18+ and npm

```bash
cd frontend
npm install
npm run dev
```

Open `http://localhost:5173`. Vite proxies `/api/auth/*` to `http://localhost:8081` and `/api/*` requests to `http://localhost:8080`.
